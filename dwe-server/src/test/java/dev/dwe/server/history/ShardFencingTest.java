package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLease;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Exit criterion 3: the fence is a lock, not a read. Two real connections, no mocks. The scenario
 * is run against every start path; it must hold for the real one and fail for the wrong ones.
 */
class ShardFencingTest extends DbTest {

    /** Longer than the 2 s production lock_timeout: B has to block, not give up. */
    private static final Duration B_LOCK_TIMEOUT = Duration.ofSeconds(30);

    private final ExecutorService threads = Executors.newCachedThreadPool();
    private ShardLeaseRepository leases;
    private ShardContext shardAtRangeOne;

    @BeforeEach
    void ownerAHoldsRangeOneButItsLeaseHasLapsed() {
        new ShardBootstrap(dataSource).bootstrap(1);
        leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        ShardLease a = leases.acquire(0, "owner-a", null).orElseThrow();
        shardAtRangeOne = ShardContext.of(a);
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
    }

    @AfterEach
    void stopThreads() {
        threads.shutdownNow();
    }

    private StartPath realPath() {
        return (ds, shard, request, runId, now) -> new HistoryStore(ds).start(shard, request, runId, now);
    }

    private static StartWorkflowRequest request(String workflowId) {
        return new StartWorkflowRequest(workflowId, "placeOrder", "orders", TextNode.valueOf("in"), null, null);
    }

    private boolean aBackendIsWaitingOnALock() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                        + " AND (query LIKE 'UPDATE shards%' OR query LIKE 'SELECT range_id FROM shards%FOR UPDATE')",
                Integer.class) > 0;
    }

    /** The scenario must hold for the real path... */
    @Test
    void aLeaseAcquisitionBlocksWhileAStartIsOpen() throws Exception {
        leaseAcquisitionBlocksWhileAStartIsOpen(realPath());
    }

    /** ...and must fail for each wrong one, or it proves nothing. */
    @Test
    void theScenarioFailsAgainstTheFirstDraftJoinFence() {
        assertFailsBecauseBNeverBlocked(new BrokenJoinStartPath());
    }

    @Test
    void theScenarioFailsAgainstAFenceRunInAutocommit() {
        assertFailsBecauseBNeverBlocked(new AutocommitStartPath());
    }

    /** The exact reason, not just the type: any other AssertionError would mean the test is broken. */
    private void assertFailsBecauseBNeverBlocked(StartPath wrongPath) {
        AssertionError failure = assertThrows(
                AssertionError.class, () -> leaseAcquisitionBlocksWhileAStartIsOpen(wrongPath));
        assertTrue(
                failure.getMessage().startsWith("B never waited on a lock"),
                "failed for the wrong reason: " + failure.getMessage());
    }

    @Test
    void aStartThatBeginsAfterTheShardMovedFailsInTheFenceAndLeavesNothing() throws Exception {
        leases.acquire(0, "owner-b", null).orElseThrow();

        assertThrows(FencedException.class, () -> realPath()
                .start(dataSource, shardAtRangeOne, request("order-1"), UUID.randomUUID(), Instant.now()));

        for (String table : new String[] {"workflow_executions", "history_events", "transfer_tasks"}) {
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class), table);
        }
    }

    /** Pins the fence at FOR KEY SHARE (ADR-023): any stronger mode (FOR NO KEY UPDATE, FOR UPDATE) blocks this FOR SHARE probe. */
    @Test
    void theFenceIsASharedLockSoOtherSharersAreNotBlocked() throws Exception {
        var gate = new PausableDataSource(dataSource);
        var pause = gate.pauseNextCommit();
        CompletableFuture<StartResult> a = CompletableFuture.supplyAsync(() -> {
            try {
                return realPath().start(gate, shardAtRangeOne, request("order-1"), UUID.randomUUID(), Instant.now());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, threads);
        pause.awaitReached();
        try (var c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            // FOR SHARE conflicts with FOR NO KEY UPDATE and FOR UPDATE but not with FOR KEY SHARE, so NOWAIT
            // throws at once if A holds anything stronger than the key-share fence (ADR-023).
            assertTrue(c.createStatement()
                    .executeQuery("SELECT range_id FROM shards WHERE shard_id = 0 FOR SHARE NOWAIT")
                    .next());
            c.rollback();
        } finally {
            pause.release();
        }
        a.get(10, TimeUnit.SECONDS);
    }

    private void leaseAcquisitionBlocksWhileAStartIsOpen(StartPath path) throws Exception {
        var gate = new PausableDataSource(dataSource);
        var pause = gate.pauseNextCommit();

        // Step 1: A runs the whole start except the commit, and stops there.
        CompletableFuture<StartResult> a = CompletableFuture.supplyAsync(() -> {
            try {
                return path.start(gate, shardAtRangeOne, request("order-1"), UUID.randomUUID(), Instant.now());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, threads);
        pause.awaitReached();

        // Step 2: B, on its own connection, tries to take the shard.
        CompletableFuture<ShardLease> b = CompletableFuture.supplyAsync(
                () -> leases.acquire(0, "owner-b", null, B_LOCK_TIMEOUT).orElseThrow(), threads);

        // Step 3: prove from the database that B is waiting on a lock, then that it has not returned.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!aBackendIsWaitingOnALock() && !b.isDone() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        try {
            assertTrue(aBackendIsWaitingOnALock(), "B never waited on a lock: the open start does not fence the shard");
            assertFalse(b.isDone(), "B returned while A's write was still open");
        } finally {
            pause.release();
        }

        // Step 4: A commits, and only then does B get the shard, at range 2.
        a.get(10, TimeUnit.SECONDS);
        assertEquals(2, b.get(10, TimeUnit.SECONDS).rangeId());
    }
}
