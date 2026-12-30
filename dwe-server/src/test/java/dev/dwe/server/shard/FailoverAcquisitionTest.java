package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import dev.dwe.server.DbTest;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.TimerTask;
import dev.dwe.server.history.TransferTask;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** The survivor of a dead owner: it takes the expired lease on its next acquire tick and rebuilds exactly what was committed. */
@TestPropertySource(properties = {"dwe.shard.count=1"})
class FailoverAcquisitionTest extends DbTest {

    private static final Duration TICK = Duration.ofMillis(200);

    @Autowired
    ShardLeaseRepository leases;

    @Autowired
    HistoryStore history;

    @Autowired
    MatchingService matching;

    @Autowired
    ShardManager first; // the Spring context's own server: "the owner that dies"

    @Autowired
    WorkflowService service;

    @Autowired
    TimerProcessor timers;

    /** A second server with its acquire loop running every {@link #TICK}. */
    private ShardManager survivor() {
        return new ShardManager(new ShardBootstrap(dataSource), leases, history, matching, timers, false, 1, 1,
                Duration.ofSeconds(30), Duration.ofSeconds(10), TICK, false, Duration.ofMillis(300), System::nanoTime);
    }

    private void awaitOwned(ShardManager s, Duration within) throws InterruptedException {
        long deadline = System.nanoTime() + within.toNanos();
        while (!s.owns(0)) {
            assertTrue(System.nanoTime() < deadline, "the survivor did not take the shard within " + within.toMillis() + " ms");
            Thread.sleep(10);
        }
    }

    @Test
    void anExpiredLeaseIsTakenByTheSurvivorWithinTheAcquireTick() throws Exception {
        first.start();
        long deadRange = jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class);
        ShardManager survivor = survivor();
        survivor.start(); // the lease is live: it holds nothing yet and keeps trying
        assertTrue(survivor.ownedShardIds().isEmpty());
        first.stop(); // the owner dies; its lease is left to run out
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");

        long begin = System.nanoTime();
        awaitOwned(survivor, TICK.multipliedBy(3));
        long millis = (System.nanoTime() - begin) / 1_000_000;

        assertEquals(deadRange + 1, jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class));
        assertTrue(survivor.ownedShardIds().contains(0), "took the shard after " + millis + " ms");
        survivor.stop();
    }

    private static Command schedule() {
        return new Command.ScheduleActivityTask("charge", TextNode.valueOf("in"),
                new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 5),
                new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60)), "payments");
    }

    private void start(String id) {
        service.start(new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("in"), null, null));
    }

    private void pollAndRespond(Command... commands) throws InterruptedException {
        var task = service.pollWorkflowTask(new PollTaskRequest("orders", "w")).orElseThrow();
        service.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of(commands)));
    }

    @Test
    void reloadRestoresMatchingAndTimersExactly() throws Exception {
        first.start();
        start("pending-task");                                  // a workflow task row waiting
        start("sleeper");
        pollAndRespond(new Command.StartTimer("t1", Duration.ofHours(1)));      // a user timer
        start("worker-bound");
        pollAndRespond(schedule());                             // an activity transfer row plus its schedule-to-start timer
        List<TransferTask> committedTransfer = history.loadTransferTasks(0);
        List<TimerTask> committedTimers = history.loadTimers(0);
        assertTrue(committedTransfer.size() >= 2 && committedTimers.size() >= 2, "the workload must leave rows to rebuild");

        first.stop();
        matching.dropShard(0); // the survivor is another process: it starts with empty memory
        timers.dropShard(0);
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
        ShardManager survivor = survivor();
        survivor.start();
        awaitOwned(survivor, Duration.ofSeconds(5));

        Set<Long> queued = new java.util.HashSet<>();
        for (var kindAndQueue : List.of(java.util.Map.entry(TransferTask.WORKFLOW, "orders"), java.util.Map.entry(TransferTask.ACTIVITY, "payments"))) {
            while (true) {
                var t = matching.poll(kindAndQueue.getKey(), kindAndQueue.getValue(), Duration.ZERO);
                if (t.isEmpty()) {
                    break;
                }
                queued.add(t.get().taskId());
            }
        }
        assertEquals(committedTransfer.stream().map(TransferTask::taskId).collect(Collectors.toSet()), queued,
                "matching holds exactly the committed outbox rows");
        assertEquals(committedTimers.stream().map(TimerTask::taskId).collect(Collectors.toList()), timers.pendingTaskIds(0),
                "the timer heap holds exactly the committed timer rows, in fire order");
        survivor.stop();
    }

    @Test
    void aReloadIsTimedAndItsBreakdownKept() throws Exception {
        first.start();
        start("a");
        first.stop();
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
        ShardManager survivor = survivor();
        survivor.start();
        awaitOwned(survivor, Duration.ofSeconds(5));

        ShardReload reload = survivor.lastReload(0);

        assertNotNull(reload);
        assertEquals(0, reload.shardId());
        assertEquals(jdbc.queryForObject("SELECT range_id FROM shards WHERE shard_id = 0", Long.class), reload.rangeId());
        assertTrue(reload.totalNanos() > 0);
        assertTrue(reload.totalNanos() >= reload.transferLoadNanos() + reload.timerLoadNanos() + reload.resetNanos(),
                "the total covers its parts");
        survivor.stop();
    }
}
