package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.history.TransferTask;
import dev.dwe.sim.check.Snapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * One test per fault. Each first proves the fault fired (the trace or the engine's own queue shows it), then that the
 * invariants hold.
 */
class FaultInjectionTest {

    private static final PollTaskRequest POLL = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");

    private static Driver.Verdict run(long seed, int workflows, int servers, int shards, String... kinds) {
        var cluster = Clusters.get(servers, shards);
        return Driver.run(cluster, new Driver.Options(seed, workflows).withFaults(kinds).withTrace());
    }

    // ------------------------------------------------------------------ 1. duplicated task

    @Test
    void aDuplicatedTaskIsStartedOnce() throws Exception {
        // the engine alone: the first delivery is taken, then the same outbox row is delivered again
        SimCluster c = Clusters.get(1, 1);
        c.reset(1);
        var server = c.server(0);
        var run = server.workflows().start(new StartWorkflowRequest("dup", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, null, null, null));
        TransferTask row = server.history().loadTransferTasks(0).get(0);
        assertThat(server.workflows().pollWorkflowTask(POLL)).isPresent(); // first delivery: started
        server.matching().push(row); // the duplicate
        assertThat(server.matching().pending(TransferTask.WORKFLOW, SimWorkflow.TASK_QUEUE)).as("the duplicate is queued: the fault fired").isEqualTo(1);
        assertThat(server.workflows().pollWorkflowTask(POLL)).as("a second delivery of a started task starts nothing").isEmpty();
        List<Event> history = Snapshot.load(c.dataSource()).eventsOf(run.runId());
        assertThat(history).filteredOn(e -> e instanceof Event.WorkflowTaskStarted).hasSize(1);
        assertThat(server.matching().pending(TransferTask.WORKFLOW, SimWorkflow.TASK_QUEUE)).isZero();
    }

    @Test
    void theSeedInjectsDuplicatedTasksAndEveryInvariantHolds() {
        int fired = 0;
        for (long seed = 1; seed <= 3; seed++) {
            var v = run(seed, 60, 2, 3, Faults.DUP_TASK);
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d", seed).isTrue();
            fired += v.ops().getOrDefault("FAULT_DUP_TASK", 0);
            assertThat(v.trace()).anyMatch(l -> l.contains("FAULT_DUP_TASK"));
        }
        assertThat(fired).as("duplicate deliveries injected").isGreaterThan(0);
    }

    @Test
    void theSameSeedInjectsTheSameFaultsAndGivesTheSameFingerprintAndTrace() {
        var a = run(2, 60, 2, 3, Faults.DUP_TASK);
        var b = run(2, 60, 2, 3, Faults.DUP_TASK);
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }

    @Test
    void theSeedLosesActivityAttemptsToCommitExceptionsAndO1StillHoldsExactly() {
        int lost = 0;
        for (long seed = 1; seed <= 3; seed++) {
            var v = run(seed, 60, 2, 3, Faults.COMMIT_EXC);
            assertThat(v.trace()).as("seed %d: the fault fired", seed).anyMatch(l -> l.contains("FAULT_COMMIT_EXC"));
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).isTrue();
            lost += (int) v.trace().stream().filter(l -> l.contains("FAULT_COMMIT_EXC") && l.contains(" lost)")).count();
        }
        assertThat(lost).as("activity attempts lost to a commit exception (each one shifted an activity's end exactly)").isGreaterThan(0);
    }

    // ------------------------------------------------------------------ 3. worker kill at every crash point

    @Test
    void workerKillAtEveryCrashPointStillCompletes() {
        java.util.Map<String, Integer> byPoint = new java.util.TreeMap<>();
        for (long seed = 1; seed <= 8; seed++) {
            var v = run(seed, 60, 2, 3, Faults.WORKER_KILL);
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d", seed).isTrue();
            v.trace().stream().filter(l -> l.contains("FAULT_WORKER_KILL")).forEach(l -> {
                for (String point : Driver.CRASH_POINTS) {
                    if (l.contains(point)) {
                        byPoint.merge(point, 1, Integer::sum);
                    }
                }
            });
        }
        assertThat(byPoint.keySet()).as("every crash point was hit in the trace: " + byPoint).containsExactlyInAnyOrderElementsOf(Driver.CRASH_POINTS);
    }

    @Test
    void aKilledWorkerThatHeldAnActivityCostsExactlyThatAttempt() {
        // ACT_BEFORE_EFFECT / ACT_AFTER_EFFECT lose the polled attempt; the run still ends where the recomputed plan says (O1 is exact)
        int lostByKill = 0;
        for (long seed = 1; seed <= 8; seed++) {
            var v = run(seed, 60, 2, 3, Faults.WORKER_KILL);
            lostByKill += (int) v.trace().stream().filter(l -> l.contains("FAULT_WORKER_KILL") && java.util.regex.Pattern.compile("attempts lost=[1-9]").matcher(l).find()).count();
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
        }
        assertThat(lostByKill).as("kills that dropped a live activity attempt").isGreaterThan(0);
    }

    @Test
    void theSameSeedKillsTheSameWorkerAtTheSamePointWithTheSameFingerprint() {
        var a = run(3, 60, 2, 3, Faults.WORKER_KILL);
        var b = run(3, 60, 2, 3, Faults.WORKER_KILL);
        assertThat(a.trace()).anyMatch(l -> l.contains("FAULT_WORKER_KILL"));
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }

    // ------------------------------------------------------------------ 4. partitioned worker

    @Test
    void aPartitionedWorkerIsRetriedWithoutDuplicateEffects() {
        java.util.Map<String, Integer> seen = new java.util.TreeMap<>();
        for (long seed = 1; seed <= 8; seed++) {
            var v = run(seed, 60, 2, 3, Faults.PARTITION);
            assertThat(v.violations()).as("seed %d (includes I2: no effect under two keys, no effect for an unscheduled activity)", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d", seed).isTrue();
            v.trace().stream().filter(l -> l.contains("FAULT_PARTITION")).forEach(l -> {
                for (String what : List.of("dropped before the server", "reply lost")) {
                    if (l.contains(what)) {
                        seen.merge(what + (l.contains("POLL_ACT") ? " POLL_ACT" : l.contains("ANSWER_ACT") ? " ANSWER_ACT"
                                : l.contains("POLL_WT") ? " POLL_WT" : " ANSWER_WT"), 1, Integer::sum);
                    }
                }
            });
        }
        assertThat(seen.keySet()).as("both ways to lose a call, on every worker call: " + seen).contains(
                "dropped before the server POLL_ACT", "dropped before the server ANSWER_ACT", "dropped before the server POLL_WT", "dropped before the server ANSWER_WT",
                "reply lost POLL_ACT", "reply lost ANSWER_ACT", "reply lost POLL_WT", "reply lost ANSWER_WT");
    }

    @Test
    void anAnswerWhoseReplyWasLostIsRetriedAndTheRetryIsRefusedAsStale() {
        int refusedRetries = 0;
        for (long seed = 1; seed <= 8; seed++) {
            var v = run(seed, 60, 2, 3, Faults.PARTITION);
            refusedRetries += v.trace().stream().filter(l -> l.contains("ANSWER_RETRY") && l.contains("rejected")).count();
            assertThat(v.violations()).as("seed %d: a retried answer must never be ACCEPTED (STALE)", seed).isEmpty();
        }
        assertThat(refusedRetries).as("retries of an applied answer that the engine refused").isGreaterThan(0);
    }

    @Test
    void theSameSeedPartitionsTheSameCallsWithTheSameFingerprint() {
        var a = run(5, 60, 2, 3, Faults.PARTITION);
        var b = run(5, 60, 2, 3, Faults.PARTITION);
        assertThat(a.trace()).anyMatch(l -> l.contains("FAULT_PARTITION"));
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }

    // ------------------------------------------------------------------ 2. commit, then an exception

    private static final dev.dwe.sdk.internal.WorkflowDefinition DEFINITION =
            dev.dwe.sdk.internal.WorkflowDefinition.of(SimWorkflow.class, SimWorkflowImpl::new);

    private static void tolerating(Runnable op) {
        try {
            op.run();
        } catch (RuntimeException e) {
            if (!InjectedFault.in(e)) {
                throw e;
            }
        }
    }

    /** Healthy workers, the scan and the timers, with a retry after every injected failure, until the run closes or the budget ends. */
    private static boolean driveToTheEnd(SimCluster c, java.util.UUID runId) {
        var server = c.server(0);
        for (int i = 0; i < 300; i++) {
            tolerating(() -> {
                try {
                    var wt = server.workflows().pollWorkflowTask(POLL);
                    if (wt.isPresent()) {
                        var t = wt.get();
                        server.workflows().completeWorkflowTask(new dev.dwe.common.api.RespondWorkflowTaskCompletedRequest(t.taskToken(),
                                dev.dwe.sdk.internal.WorkflowReplayer.replay(DEFINITION, t.taskToken().runId(), t.history())));
                    }
                    var act = server.workflows().pollActivityTask(POLL);
                    if (act.isPresent()) {
                        server.workflows().completeActivityTask(new dev.dwe.common.api.RespondActivityTaskCompletedRequest(
                                act.get().taskToken(), com.fasterxml.jackson.databind.node.TextNode.valueOf("r0")));
                    }
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                } catch (dev.dwe.server.service.StaleTaskException refused) {
                    // an answer for a task that already moved on: expected after a lost response
                }
            });
            c.advanceAll(java.time.Duration.ofSeconds(1));
            tolerating(() -> server.timers().runDue());
            tolerating(() -> server.scanner().scanOnce());
            tolerating(() -> server.timerRescanner().rescanOnce());
            var rows = new org.springframework.jdbc.core.JdbcTemplate(c.dataSource())
                    .queryForList("SELECT state FROM workflow_executions WHERE run_id = ?", Integer.class, runId);
            if (!rows.isEmpty() && rows.get(0) != 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * FINDING (S2b), reproduced here for every k >= 1: when the commit of a store write succeeds and then throws, the timer rows
     * written in that transaction are never put in the in-memory heap (WorkflowService/ActivityService call timers.schedule only
     * after history.append/change returns), and nothing reloads them until the shard is next adopted. At k=1 the workflow-task
     * poll commits WorkflowTaskStarted and its WORKFLOW_TASK_TIMEOUT row, the response is lost, and no worker has the task and
     * no timer will ever time it out. Disabled until the owner decides how to handle it; see docs/07-progress.md.
     */
    @Test
    void aCommitFollowedByAnExceptionLosesNothing() {
        // the k-th committed store write of one workflow's life succeeds and then reports failure; for every k the run must still complete
        SimCluster c = Clusters.get(1, 1);
        var plan = new Plan(List.of(new Plan.Step(false, 0, 3, 10, List.of(Plan.Behavior.OK, Plan.Behavior.OK, Plan.Behavior.OK))));
        int firedCount = 0;
        for (int k = 0; k < 12; k++) {
            c.reset(1);
            c.faults().armCommitException(k);
            java.util.UUID[] run = new java.util.UUID[1];
            tolerating(() -> run[0] = c.server(0).workflows().start(new StartWorkflowRequest("commit-exc", SimWorkflow.TYPE,
                    SimWorkflow.TASK_QUEUE, dev.dwe.common.json.DweJson.mapper().valueToTree(plan.input()), null, null)).runId());
            if (run[0] == null) { // the start itself was the faulted commit: the run exists, the response was lost
                run[0] = new org.springframework.jdbc.core.JdbcTemplate(c.dataSource())
                        .queryForObject("SELECT run_id FROM workflow_executions WHERE workflow_id = 'commit-exc'", java.util.UUID.class);
            }
            boolean closed = driveToTheEnd(c, run[0]);
            boolean fired = !c.faults().drain().isEmpty();
            firedCount += fired ? 1 : 0;
            assertThat(closed).as("k=%d: the run still completes after a commit followed by an exception (fault fired=%s)", k, fired).isTrue();
        }
        assertThat(firedCount).as("the fault fired for most commit points").isGreaterThan(6);
    }
}
