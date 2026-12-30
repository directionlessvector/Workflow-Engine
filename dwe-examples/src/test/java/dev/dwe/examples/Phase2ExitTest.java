package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.IdempotencyKey;
import dev.dwe.common.event.Event;
import dev.dwe.examples.scenario.Scenario;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Phase 2 exit criteria, 1 to 5, and the two crash tests, against real processes: the server's bootJar
 * and one or more workers are OS processes, Postgres is a container, the downstream is in this process.
 * Nothing waits on a sleep as proof: every wait is on history or database state with a timeout. The one
 * unavoidable wait, for a killed worker's abandoned long poll to lapse, is a precondition, never an assertion.
 */
class Phase2ExitTest {

    private static final Duration SERVER_POLL_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration WAIT = Duration.ofSeconds(60);

    private E2eHarness harness;

    @BeforeEach
    void startDeployment() throws Exception {
        harness = new E2eHarness(SERVER_POLL_TIMEOUT, List.of("--dwe.shard.lease-ttl=8s"));
    }

    @AfterEach
    void stopDeployment() throws Exception {
        harness.close();
    }

    private <T extends Event> List<T> events(String workflowId, UUID run, Class<T> type) {
        return harness.history(workflowId, run).stream().filter(type::isInstance).map(type::cast).toList();
    }

    private long wtFailures(String workflowId) {
        return harness.queryLong("SELECT wt_failures FROM workflow_executions WHERE workflow_id = '" + workflowId + "'");
    }

    private void kill(Process worker) throws InterruptedException {
        worker.destroyForcibly(); // SIGKILL
        worker.waitFor();
    }

    // ------------------------------------------------------------------ exit 1

    @Test
    @Timeout(180)
    void exit1_aNonDeterministicWorkflowFailsItsTaskAndNeverCorruptsHistory() throws Exception {
        harness.startWorker("w1", 0);
        UUID run = harness.startScenario("nd-1", new Scenario("nondeterministic", 0));

        E2eHarness.await(() -> wtFailures("nd-1") >= 2, WAIT, "the workflow task to fail more than once");
        List<Event> afterTwo = harness.history("nd-1", run);
        E2eHarness.await(() -> wtFailures("nd-1") >= 3, WAIT, "the failing task to be retried again");
        List<Event> afterThree = harness.history("nd-1", run);

        assertEquals(afterTwo, afterThree, "a failing task must not make the history grow");
        assertEquals(0, harness.state("nd-1"), "the run stays RUNNING");
        List<Event> history = afterThree;
        for (int i = 0; i < history.size(); i++) {
            assertEquals(i + 1, history.get(i).eventId(), "event ids are dense and ordered");
        }
        var failed = events("nd-1", run, Event.WorkflowTaskFailed.class);
        assertEquals(1, failed.size(), "only the first consecutive failure is recorded: " + history.stream().map(e -> e.getClass().getSimpleName().replace("WorkflowTask", "WT").replace("ActivityTask", "AT")).toList());
        assertTrue(failed.get(0).failure().type().contains("NonDeterminism"), failed.get(0).failure().type());
        assertEquals(failed.get(0), history.get(history.size() - 1), "the failure is the last event; nothing was appended after it");
        // Every completed task scheduled exactly one activity, so nothing from the diverging batch got in.
        assertEquals(events("nd-1", run, Event.WorkflowTaskCompleted.class).size(),
                events("nd-1", run, Event.ActivityTaskScheduled.class).size());
    }

    // ------------------------------------------------------------------ exit 2

    @Test
    @Timeout(180)
    void exit2_anAlwaysFailingActivityRetriesPerPolicyThenFailsTheWorkflowWithItsCause() throws Exception {
        harness.startWorker("w1", 0);
        UUID run = harness.startScenario("fail-1", new Scenario("alwaysFails", 0));

        E2eHarness.await(() -> harness.state("fail-1") == 2, WAIT, "the workflow to fail");

        assertEquals(3, harness.downstream().count("/always-fails"), "maximumAttempts is 3");
        var started = events("fail-1", run, Event.ActivityTaskStarted.class);
        assertEquals(1, started.size(), "intermediate attempts are not events");
        assertEquals(3, started.get(0).attempt());
        var activityFailed = events("fail-1", run, Event.ActivityTaskFailed.class);
        assertEquals(1, activityFailed.size());
        assertTrue(activityFailed.get(0).failure().message().contains("card declined"));
        var workflowFailed = events("fail-1", run, Event.WorkflowExecutionFailed.class);
        assertEquals(1, workflowFailed.size());
        assertTrue(workflowFailed.get(0).failure().message().contains("card declined"),
                "the original cause is attached: " + workflowFailed.get(0).failure());
    }

    // ------------------------------------------------------------------ exit 3

    @Test
    @Timeout(180)
    void exit3_aFiveSecondSleepSurvivesTheWorkerBeingKilledDuringIt() throws Exception {
        Process a = harness.startWorker("A", 0);
        UUID run = harness.startScenario("sleep-1", new Scenario("sleep", 5));
        E2eHarness.await(() -> !events("sleep-1", run, Event.TimerStarted.class).isEmpty(), WAIT, "the sleep to start");

        kill(a);
        harness.letAbandonedPollsExpire();
        assertEquals(0, harness.state("sleep-1"), "still sleeping");
        harness.startWorker("B", 0);
        E2eHarness.await(() -> harness.state("sleep-1") == 1, WAIT, "the workflow to complete on worker B");

        var startedAt = events("sleep-1", run, Event.TimerStarted.class).get(0).eventTime();
        var fired = events("sleep-1", run, Event.TimerFired.class);
        assertEquals(1, fired.size(), "the timer fired once");
        Duration slept = Duration.between(startedAt, fired.get(0).eventTime());
        assertTrue(slept.compareTo(Duration.ofSeconds(5)) >= 0, "fired " + slept + " after it started");
        assertEquals(1, events("sleep-1", run, Event.WorkflowExecutionCompleted.class).size());
    }

    // ------------------------------------------------------------------ exit 4

    @Test
    @Timeout(180)
    void exit4_everyAttemptOfOneActivityReceivesTheSameIdempotencyKey() throws Exception {
        harness.startWorker("w1", 0);
        UUID run = harness.startScenario("key-1", new Scenario("keyed", 0));

        E2eHarness.await(() -> harness.state("key-1") == 1, WAIT, "the workflow to complete on its third attempt");

        List<String> attempts = harness.downstream().calls().stream().filter(c -> c.startsWith("/keyed ")).toList();
        assertEquals(3, attempts.size());
        Set<String> keys = new TreeSet<>();
        List<Integer> numbers = new ArrayList<>();
        for (String call : attempts) {
            String[] parts = call.substring("/keyed ".length()).split(" ");
            keys.add(parts[0]);
            numbers.add(Integer.parseInt(parts[1]));
        }
        assertEquals(List.of(1, 2, 3), numbers);
        long scheduledEventId = events("key-1", run, Event.ActivityTaskScheduled.class).get(0).eventId();
        assertEquals(Set.of(IdempotencyKey.of(run, scheduledEventId)), keys,
                "one key, derived from (run id, scheduled event id), never from the attempt");
    }

    // ------------------------------------------------------------------ exit 5

    @Test
    @Timeout(240)
    void exit5_aBrokenWorkflowRetriesWithGrowingDelaysStaysRunningAndCompletesOnceFixed() throws Exception {
        Process broken = harness.startWorker("broken", 0, "--broken=true");
        UUID run = harness.startScenario("fix-1", new Scenario("fixable", 0));

        // Sample the failure counter and the run state until the fourth consecutive failure.
        Map<Long, Long> firstSeenAt = new LinkedHashMap<>();
        E2eHarness.await(() -> {
            assertEquals(0, harness.state("fix-1"), "the run must stay RUNNING while its task fails");
            long failures = wtFailures("fix-1");
            if (failures > 0) {
                firstSeenAt.putIfAbsent(failures, System.nanoTime());
            }
            return failures >= 4;
        }, WAIT, "four consecutive workflow task failures");
        kill(broken);

        double d1 = seconds(firstSeenAt.get(2L) - firstSeenAt.get(1L));
        double d2 = seconds(firstSeenAt.get(3L) - firstSeenAt.get(2L));
        double d3 = seconds(firstSeenAt.get(4L) - firstSeenAt.get(3L));
        assertTrue(d2 > d1 * 1.5 && d3 > d2 * 1.5, "retry delays must grow: " + d1 + "s, " + d2 + "s, " + d3 + "s");
        assertEquals(1, events("fix-1", run, Event.WorkflowTaskFailed.class).size(), "the history did not grow with the failures");

        harness.letAbandonedPollsExpire();
        harness.startWorker("fixed", 0);
        E2eHarness.await(() -> harness.state("fix-1") == 1, WAIT, "the run to complete once the code is fixed");

        assertEquals(1, events("fix-1", run, Event.WorkflowExecutionCompleted.class).size());
        assertEquals(0, wtFailures("fix-1"), "success resets the failure counter");
    }

    private static double seconds(long nanos) {
        return nanos / 1e9;
    }

    // ------------------------------------------------------------------ crash, worker

    @Test
    @Timeout(180)
    void exit6_killingTheWorkerMidActivityCallsTheDownstreamAgainWithTheSameKey() throws Exception {
        CountDownLatch release = harness.downstream().holdNextCall("/hold");
        Process a = harness.startWorker("A", 0);
        UUID run = harness.startScenario("hold-1", new Scenario("hold", 0));

        E2eHarness.await(() -> harness.downstream().count("/hold") == 1, WAIT, "the activity to be in its downstream call");
        kill(a); // the call is in flight and its answer will never be read
        release.countDown();
        harness.letAbandonedPollsExpire();
        harness.startWorker("B", 0);
        E2eHarness.await(() -> harness.state("hold-1") == 1, WAIT, "the activity to be retried on worker B and the run to complete");

        List<String> calls = harness.downstream().calls().stream().filter(c -> c.startsWith("/hold ")).toList();
        assertTrue(calls.size() >= 2, "the downstream was called at least twice: " + calls);
        assertEquals(1, new TreeSet<>(calls).size(), "with exactly one distinct key: " + calls);
        long scheduledEventId = events("hold-1", run, Event.ActivityTaskScheduled.class).get(0).eventId();
        assertEquals("/hold " + IdempotencyKey.of(run, scheduledEventId), calls.get(0));
    }

    // ------------------------------------------------------------------ crash, server

    @Test
    @Timeout(240)
    void exit7_killingTheServerWithAnActivityRetryAndAUserTimerPendingLosesNeitherAfterARestart() throws Exception {
        // With two servers a kill is a failover, not a restart: that is Phase 3 checkpoint C, tested there.
        org.junit.jupiter.api.Assumptions.assumeTrue(harness.servers() == 1, "single-server restart scenario");
        harness.startWorker("w1", 0);
        UUID retrying = harness.startScenario("retry-1", new Scenario("retryLater", 4));
        UUID sleeping = harness.startScenario("sleep-2", new Scenario("sleep", 4));

        // Both are now waiting on a timer row: kind 3 ACTIVITY_RETRY and kind 0 USER.
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM timer_tasks WHERE kind = 3") == 1
                && harness.queryLong("SELECT count(*) FROM timer_tasks WHERE kind = 0") == 1,
                WAIT, "an activity retry timer and a user timer to be pending");

        harness.killServer(); // SIGKILL: the in-memory timer heap, the matching queues and the lease holder are gone
        harness.restartServer(); // waits for the dead server's lease to lapse

        E2eHarness.await(() -> harness.state("retry-1") == 1 && harness.state("sleep-2") == 1, WAIT,
                "both runs to finish on the restarted server");
        assertEquals(1, events("sleep-2", sleeping, Event.TimerFired.class).size());
        var started = events("retry-1", retrying, Event.ActivityTaskStarted.class);
        assertEquals(2, started.get(0).attempt(), "the retry ran as attempt 2, once");
    }
}
