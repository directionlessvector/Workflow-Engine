package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.Failure;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import dev.dwe.server.DbTest;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.timer.TimerProcessor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * Phase 3 exit 2: a shard with 1,000 running executions is reloaded by a new owner in under 500 ms at p99.
 *
 * <p>Reload time is the interval from the moment the new owner's acquire has won the lease to the moment the shard is
 * published as serving: the outbox and timer loads, the matching and timer-heap rebuild, the context swap
 * ({@link ShardManager#lastReload}). It excludes failure detection and the lease wait. The workload is built through
 * the real service API, never by raw inserts: 400 sleeping workflows (a user timer each), 300 with a workflow task
 * waiting, 200 with an activity waiting (and its schedule-to-start timer), 100 with an activity retry timer.
 *
 * <p>The test asserts the target as written. If the machine misses it the build is red, and the number goes into
 * docs/07-progress.md as MISS: neither the target nor this measurement is adjusted to pass.
 */
@Timeout(900)
@TestPropertySource(properties = {"dwe.shard.count=1", "dwe.transfer.scan-enabled=false"})
class ShardReloadBenchmark extends DbTest {

    private static final int SLEEPING = 400;
    private static final int PENDING_TASK = 300;
    private static final int PENDING_ACTIVITY = 200;
    private static final int RETRYING = 100;
    private static final int RELOADS = 200;
    private static final double TARGET_P99_MILLIS = 500;

    private static final RetryPolicy HOUR_RETRY = new RetryPolicy(Duration.ofHours(1), 2.0, Duration.ofHours(2), 5);
    private static final ActivityTimeouts LONG_TIMEOUTS = new ActivityTimeouts(Duration.ofHours(2), Duration.ofHours(3));

    @Autowired
    ShardLeaseRepository leases;

    @Autowired
    HistoryStore history;

    @Autowired
    ShardManager owner;

    @Autowired
    WorkflowService service;

    private void answerNextWorkflowTask(Command command) throws InterruptedException {
        var task = service.pollWorkflowTask(new PollTaskRequest("orders", "w")).orElseThrow();
        service.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of(command)));
    }

    private void buildWorkload() throws InterruptedException {
        int total = SLEEPING + PENDING_TASK + PENDING_ACTIVITY + RETRYING;
        for (int i = 0; i < total; i++) {
            service.start(new StartWorkflowRequest("wf-" + i, "placeOrder", "orders", TextNode.valueOf("in"), null, null));
        }
        // workflow tasks come out in start order: the first 100 get the activity that will retry, the next 200 the activity
        // that stays waiting, the next 400 a one-hour timer; the last 300 are never polled and keep their task row
        for (int i = 0; i < RETRYING + PENDING_ACTIVITY; i++) {
            answerNextWorkflowTask(new Command.ScheduleActivityTask("charge", TextNode.valueOf("in"), HOUR_RETRY, LONG_TIMEOUTS, "payments"));
        }
        for (int i = 0; i < SLEEPING; i++) {
            answerNextWorkflowTask(new Command.StartTimer("t", Duration.ofHours(1)));
        }
        for (int i = 0; i < RETRYING; i++) { // the first 100 activity tasks fail once and wait an hour to retry
            var activity = service.pollActivityTask(new PollTaskRequest("payments", "w")).orElseThrow();
            service.failActivityTask(new RespondActivityTaskFailedRequest(activity.taskToken(), new Failure("T", "retry me", null)));
        }
    }

    private static double percentile(List<Double> sortedMillis, double p) {
        int index = (int) Math.ceil(p / 100.0 * sortedMillis.size()) - 1;
        return sortedMillis.get(Math.max(0, Math.min(index, sortedMillis.size() - 1)));
    }

    @Test
    void aShardWithAThousandRunningExecutionsReloadsInUnderHalfASecondAtP99() throws Exception {
        owner.start();
        long buildStart = System.nanoTime();
        buildWorkload();
        long buildMillis = (System.nanoTime() - buildStart) / 1_000_000;
        owner.stop();

        long running = jdbc.queryForObject("SELECT count(*) FROM workflow_executions WHERE state = 0", Long.class);
        long transferRows = jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Long.class);
        long timerRows = jdbc.queryForObject("SELECT count(*) FROM timer_tasks", Long.class);
        assertEquals(1000, running);
        assertEquals(PENDING_TASK + PENDING_ACTIVITY, transferRows, "outbox rows");
        assertEquals(SLEEPING + PENDING_ACTIVITY + RETRYING, timerRows, "timer rows: user + schedule-to-start + activity retry");

        List<Double> total = new ArrayList<>();
        List<Double> transfer = new ArrayList<>();
        List<Double> timersLoad = new ArrayList<>();
        List<Double> reset = new ArrayList<>();
        for (int i = 0; i < RELOADS; i++) {
            jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 0");
            // a new process: empty matching and timer heap, its own manager; its loops are parked, the acquire is driven here
            MatchingService matching = new MatchingService();
            TimerProcessor heap = new TimerProcessor(Clock.systemUTC(), Duration.ofSeconds(1));
            ShardManager survivor = new ShardManager(new ShardBootstrap(dataSource), leases, history, matching,
                    heap, false, 1, 1, Duration.ofSeconds(30),
                    Duration.ofHours(1), Duration.ofHours(1), false, Duration.ofSeconds(5), System::nanoTime);
            survivor.start();
            ShardReload r = survivor.lastReload(0);
            assertTrue(survivor.owns(0), "reload " + i + " did not acquire the shard");
            // what was timed is the whole job: every row is back in memory
            assertEquals(PENDING_TASK, matching.pending(dev.dwe.server.history.TransferTask.WORKFLOW, "orders"), "reload " + i);
            assertEquals(PENDING_ACTIVITY, matching.pending(dev.dwe.server.history.TransferTask.ACTIVITY, "payments"), "reload " + i);
            assertEquals(timerRows, heap.pendingTaskIds(0).size(), "reload " + i);
            total.add(r.totalNanos() / 1e6);
            transfer.add(r.transferLoadNanos() / 1e6);
            timersLoad.add(r.timerLoadNanos() / 1e6);
            reset.add(r.resetNanos() / 1e6);
            survivor.stop();
        }
        List<Double> sorted = new ArrayList<>(total);
        Collections.sort(sorted);
        double p50 = percentile(sorted, 50);
        double p99 = percentile(sorted, 99);
        double max = sorted.get(sorted.size() - 1);

        String pg = jdbc.queryForObject("SELECT version()", String.class);
        String report = String.format(java.util.Locale.ROOT,
                "shard_reload over %d reloads: p50=%.1f ms p99=%.1f ms max=%.1f ms (target p99 < %.0f ms: %s)%n"
                        + "  phase means: transfer_load=%.1f ms timer_load=%.1f ms reset=%.1f ms; first reload %.1f ms%n"
                        + "  workload: %d running executions, %d outbox rows, %d timer rows (built in %d ms through the service API)%n"
                        + "  %s; %d cores; max heap %d MB; %s %s; java %s%n",
                RELOADS, p50, p99, max, TARGET_P99_MILLIS, p99 < TARGET_P99_MILLIS ? "MET" : "MISS",
                mean(transfer), mean(timersLoad), mean(reset), total.get(0),
                running, transferRows, timerRows, buildMillis,
                pg, Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() >> 20,
                System.getProperty("os.name"), System.getProperty("os.arch"), System.getProperty("java.version"));
        System.out.println(report);
        Path out = Path.of("build", "reports", "shard-reload.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report);

        assertTrue(p99 < TARGET_P99_MILLIS, "MISS: p99 " + p99 + " ms against a target of " + TARGET_P99_MILLIS + " ms\n" + report);
    }

    private static double mean(List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }
}
