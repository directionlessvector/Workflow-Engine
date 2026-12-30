package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Phase 3 exit 1, the two ways a process can be frozen (plan question 3). Two servers, two shards, lease TTL 6 s.
 * Server 0 is "A", server 1 is "B". Each server's database connections carry {@code ApplicationName=dwe-<index>}.
 */
class FrozenOwnerTest {

    private static final int TTL_SECONDS = 6;
    /** The server's own limit on a session that sits idle inside a transaction; below the TTL on purpose. */
    private static final String IDLE_IN_TRANSACTION = "3s";

    private E2eHarness harness;

    @BeforeEach
    void startCluster() throws Exception {
        Assumptions.assumeTrue(!System.getProperty("os.name").toLowerCase().contains("win"), "needs kill -STOP");
        harness = new E2eHarness(Duration.ofSeconds(2), List.of("--dwe.shard.lease-ttl=" + TTL_SECONDS + "s", "--dwe.shard.count=2",
                "--dwe.db.idle-in-transaction-timeout=" + IDLE_IN_TRANSACTION), 2);
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(0) + "'") == 1
                && harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(1) + "'") == 1,
                Duration.ofSeconds(60), "each server to own one shard");
    }

    @AfterEach
    void stopCluster() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    private long dbNowMillis() {
        return harness.queryLong("SELECT (extract(epoch FROM clock_timestamp()) * 1000)::bigint");
    }

    private String backendState(String application) {
        // -1 would mean no backend; here we want the state text, so ask for a code instead
        return switch ((int) harness.queryLong("SELECT CASE (SELECT state FROM pg_stat_activity WHERE application_name = '" + application
                + "' AND state LIKE 'idle in transaction%' LIMIT 1) WHEN 'idle in transaction' THEN 1 ELSE 0 END")) {
            case 1 -> "idle in transaction";
            default -> "other";
        };
    }

    @Test
    @Timeout(300)
    void aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock() throws Exception {
        long aShard = harness.queryLong("SELECT shard_id FROM shards WHERE owner_address = '" + harness.serverUri(0) + "'");
        // one workflow on A's shard (any start lands on its owner, forwarded if need be); keep starting until one does
        String workflowId = null;
        for (int i = 0; workflowId == null; i++) {
            String id = "frozen-" + i;
            harness.clientFor(1).startWorkflow(new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("in"), "req-" + id, null));
            if (harness.queryLong("SELECT shard_id FROM workflow_executions WHERE workflow_id = '" + id + "'") == aShard) {
                workflowId = id;
            }
        }
        String target = workflowId;
        PollWorkflowTaskResponse task = harness.clientFor(0).pollWorkflowTask(new PollTaskRequest("orders", "test")).orElseThrow();
        assertEquals(target, task.taskToken().workflowId());
        long nextEventBefore = harness.nextEventId(target);

        // (1)-(3) hold the execution row, send the write to A, wait until A's backend is blocked on it holding the fence
        Connection rowLock = harness.holdLock("SELECT 1 FROM workflow_executions WHERE workflow_id = '" + target + "' FOR UPDATE");
        CompletableFuture<Object> write = CompletableFuture.supplyAsync(() -> {
            harness.clientFor(0).completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(
                    task.taskToken(), List.of(new Command.CompleteWorkflowExecution(TextNode.valueOf("done")))));
            return "completed";
        });
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM pg_stat_activity WHERE application_name = 'dwe-0'"
                + " AND state = 'active' AND wait_event_type = 'Lock'") >= 1, Duration.ofSeconds(30), "A's write to wait on the execution row");

        // (4) freeze A in the middle of its transaction; (5) let the statement finish, so its backend waits for a client that cannot speak
        long lastRenewalDeadline = harness.queryLong("SELECT (extract(epoch FROM lease_expires_at) * 1000)::bigint FROM shards WHERE shard_id = " + aShard);
        harness.freezeServer(0);
        rowLock.rollback();
        rowLock.close();

        // (6) the database ends that session on its own, within the idle-in-transaction timeout (+1 s)
        E2eHarness.await(() -> "idle in transaction".equals(backendState("dwe-0")), Duration.ofSeconds(10), "A's backend to go idle in transaction");
        long idleSince = dbNowMillis();
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM pg_stat_activity WHERE application_name = 'dwe-0'"
                + " AND state LIKE 'idle in transaction%'") == 0, Duration.ofSeconds(10), "A's idle-in-transaction backend to be terminated");
        long killedAfter = dbNowMillis() - idleSince;
        assertTrue(killedAfter <= 4_000, "the session was ended " + killedAfter + " ms after going idle; the limit is 3 s + 1 s");

        // B owns the shard by the TTL, not by the lock: before A's last lease would have expired plus one acquire tick and 2 s
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM shards WHERE shard_id = " + aShard + " AND owner_address = '"
                + harness.serverUri(1) + "'") == 1, Duration.ofSeconds(30), "B to take A's shard");
        long ownedAt = dbNowMillis();
        assertTrue(ownedAt <= lastRenewalDeadline + 1_000 + 2_000,
                "B owned the shard " + (ownedAt - lastRenewalDeadline) + " ms after A's lease was due to expire; the bound is 3 s");

        // thaw: the frozen write was in a rolled-back transaction, on a connection that no longer exists
        harness.thawServer(0);
        Object outcome;
        try {
            outcome = write.get(60, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException failed) {
            outcome = failed.getCause();
        }
        assertFalse("completed".equals(outcome), "the frozen write must not report success");
        assertEquals(nextEventBefore, harness.nextEventId(target), "nothing was appended");
        assertEquals(0, harness.state(target), "the workflow is still running");
    }

    @Test
    @Timeout(300)
    void aThawedOwnerWithRenewalOnRelinquishesTheShardAndLogsIt() throws Exception {
        long aShard = harness.queryLong("SELECT shard_id FROM shards WHERE owner_address = '" + harness.serverUri(0) + "'");
        long aRange = harness.queryLong("SELECT range_id FROM shards WHERE shard_id = " + aShard);

        harness.freezeServer(0); // idle between transactions: no lock held, renewals simply stop
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(1) + "'") == 2,
                Duration.ofSeconds(60), "B to take over A's shard");
        harness.thawServer(0);

        // A's own renewal loop notices (a rejected renew, or the self-fence) and gives the shard up without being asked to write
        E2eHarness.await(() -> {
            try {
                return harness.serverLog(0).contains("shard relinquished shard_id=" + aShard + " range_id=" + aRange);
            } catch (java.io.IOException e) {
                return false;
            }
        }, Duration.ofSeconds(30), "A to relinquish shard " + aShard);
        Matcher m = Pattern.compile("shard relinquished shard_id=" + aShard + " range_id=" + aRange + " reason=(\\w+)").matcher(harness.serverLog(0));
        assertTrue(m.find());
        assertTrue(List.of("RENEW_REJECTED", "SELF_FENCE").contains(m.group(1)), "reason was " + m.group(1));
        assertFalse(harness.serverLog(0).contains("fencing rejection"), "it gave the shard up before any write had to be fenced");

        // and it no longer serves it: a start sent to A is forwarded to B and succeeds
        for (int i = 0; i < 4; i++) {
            String id = "after-thaw-" + i;
            assertNotNull(harness.clientFor(0).startWorkflow(new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("in"), "req-" + id, null)).runId());
        }
        assertEquals(0, harness.queryLong("SELECT count(*) FROM shards WHERE shard_id = " + aShard + " AND owner_address = '" + harness.serverUri(0) + "'"),
                "A must not hold the shard it relinquished");
    }
}
