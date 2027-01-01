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

    // ------------------------------------------------------------------ 5. owner dropped between two operations

    /** Healthy workers polling every server and answering at the server that owns the run's shard, until the run closes or the budget ends. */
    private static boolean driveCluster(SimCluster c, java.util.UUID runId) {
        for (int i = 0; i < 300; i++) {
            for (int s = 0; s < c.serverCount(); s++) {
                var server = c.server(s);
                tolerating(() -> {
                    try {
                        var wt = server.workflows().pollWorkflowTask(POLL);
                        if (wt.isPresent()) {
                            var t = wt.get();
                            c.ownerOf(t.taskToken().workflowId()).workflows().completeWorkflowTask(new dev.dwe.common.api.RespondWorkflowTaskCompletedRequest(
                                    t.taskToken(), dev.dwe.sdk.internal.WorkflowReplayer.replay(DEFINITION, t.taskToken().runId(), t.history())));
                        }
                        var act = server.workflows().pollActivityTask(POLL);
                        if (act.isPresent()) {
                            c.ownerOf(act.get().taskToken().workflowId()).workflows().completeActivityTask(new dev.dwe.common.api.RespondActivityTaskCompletedRequest(
                                    act.get().taskToken(), com.fasterxml.jackson.databind.node.TextNode.valueOf("r0")));
                        }
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    } catch (dev.dwe.server.service.StaleTaskException refused) {
                        // an answer for a task that already moved on
                    }
                });
            }
            c.advanceAll(java.time.Duration.ofSeconds(1));
            for (int s = 0; s < c.serverCount(); s++) {
                var server = c.server(s);
                tolerating(() -> server.timers().runDue());
                tolerating(() -> server.scanner().scanOnce());
                tolerating(() -> server.timerRescanner().rescanOnce());
            }
            var rows = new org.springframework.jdbc.core.JdbcTemplate(c.dataSource())
                    .queryForList("SELECT state FROM workflow_executions WHERE run_id = ?", Integer.class, runId);
            if (!rows.isEmpty() && rows.get(0) != 0) {
                return true;
            }
        }
        return false;
    }

    @Test
    void ownerDroppedBetweenTwoOperationsIsRebuiltByTheSurvivor() {
        SimCluster c = Clusters.get(2, 3);
        var plan = new Plan(List.of(new Plan.Step(false, 0, 3, 10, List.of(Plan.Behavior.OK, Plan.Behavior.OK, Plan.Behavior.OK))));
        int fired = 0;
        for (int k = 0; k < 10; k++) {
            c.reset(1);
            c.faults().armOwnerDropAfterCommit(k); // the (k+1)-th committed write is the owner's last: it commits, the process dies before its in-memory effects
            java.util.UUID[] run = new java.util.UUID[1];
            tolerating(() -> run[0] = c.ownerOf("owner-drop").workflows().start(new StartWorkflowRequest("owner-drop", SimWorkflow.TYPE,
                    SimWorkflow.TASK_QUEUE, dev.dwe.common.json.DweJson.mapper().valueToTree(plan.input()), null, null)).runId());
            // drive until the fault has fired (it may take several operations), then take over
            for (int guard = 0; guard < 40 && c.faults().peekPendingDrops() == 0 && run[0] != null; guard++) {
                driveOneRound(c);
            }
            if (run[0] == null) {
                run[0] = new org.springframework.jdbc.core.JdbcTemplate(c.dataSource())
                        .queryForObject("SELECT run_id FROM workflow_executions WHERE workflow_id = 'owner-drop'", java.util.UUID.class);
            }
            var drops = c.faults().takePendingDrops();
            boolean dropped = !drops.isEmpty();
            drops.forEach(d -> c.recover(d.server(), d.shards()));
            if (dropped) {
                fired++;
                assertThat(c.faults().drain()).as("k=%d: the trace records the drop", k).anyMatch(f -> f.kind().equals(Faults.OWNER_DROP));
                // the survivor rebuilt: each shard's heap equals the timer rows in the database, and a rescan finds nothing missing or duplicated
                for (int shard = 0; shard < c.shardCount(); shard++) {
                    final int sh = shard;
                    var owner = java.util.stream.IntStream.range(0, c.serverCount()).mapToObj(c::server).filter(s -> s.shards().owns(sh)).toList();
                    assertThat(owner).as("k=%d shard %d is served again", k, sh).hasSize(1);
                    var rows = owner.get(0).history().loadTimers(sh).stream().map(dev.dwe.server.history.TimerTask::taskId).sorted().toList();
                    assertThat(owner.get(0).timers().pendingTaskIds(sh)).as("k=%d shard %d: the heap is rebuilt from the rows", k, sh).containsExactlyElementsOf(rows);
                }
                for (int s = 0; s < c.serverCount(); s++) {
                    assertThat(c.server(s).timerRescanner().rescanOnce()).as("k=%d server %d: a rescan finds nothing the rebuild missed", k, s).isZero();
                }
            }
            assertThat(driveCluster(c, run[0])).as("k=%d: the run completes after the owner was dropped (dropped=%s)", k, dropped).isTrue();
        }
        assertThat(fired).as("the owner was dropped for most commit points").isGreaterThan(5);
    }

    private static void driveOneRound(SimCluster c) {
        for (int s = 0; s < c.serverCount(); s++) {
            var server = c.server(s);
            tolerating(() -> {
                try {
                    var wt = server.workflows().pollWorkflowTask(POLL);
                    if (wt.isPresent()) {
                        var t = wt.get();
                        c.ownerOf(t.taskToken().workflowId()).workflows().completeWorkflowTask(new dev.dwe.common.api.RespondWorkflowTaskCompletedRequest(
                                t.taskToken(), dev.dwe.sdk.internal.WorkflowReplayer.replay(DEFINITION, t.taskToken().runId(), t.history())));
                    }
                    var act = server.workflows().pollActivityTask(POLL);
                    if (act.isPresent()) {
                        c.ownerOf(act.get().taskToken().workflowId()).workflows().completeActivityTask(new dev.dwe.common.api.RespondActivityTaskCompletedRequest(
                                act.get().taskToken(), com.fasterxml.jackson.databind.node.TextNode.valueOf("r0")));
                    }
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                } catch (dev.dwe.server.service.StaleTaskException refused) {
                    // already moved on
                }
            });
        }
        c.advanceAll(java.time.Duration.ofSeconds(1));
    }

    @Test
    void theSeedDropsOwnersAndEveryInvariantHolds() {
        int dropped = 0;
        for (long seed = 1; seed <= 6; seed++) {
            var v = run(seed, 60, 2, 3, Faults.OWNER_DROP);
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d", seed).isTrue();
            dropped += (int) v.trace().stream().filter(l -> l.contains("FAULT_OWNER_DROP")).count();
        }
        assertThat(dropped).as("owners dropped").isGreaterThan(0);
    }

    @Test
    void theSameSeedDropsTheSameOwnerAtTheSamePointWithTheSameFingerprint() {
        var a = run(4, 60, 2, 3, Faults.OWNER_DROP);
        var b = run(4, 60, 2, 3, Faults.OWNER_DROP);
        assertThat(a.trace()).anyMatch(l -> l.contains("FAULT_OWNER_DROP"));
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }

    // ------------------------------------------------------------------ a fault that dropped nothing is not counted

    @Test
    void aKillOrDropThatTookNothingAwayIsReportedAsNotApplicableAndNotCounted() {
        int noKillsCounted = 0;
        int naKills = 0;
        int naDrops = 0;
        for (long seed = 1; seed <= 5; seed++) {
            var v = run(seed, 60, 2, 3, Faults.WORKER_KILL, Faults.OWNER_DROP);
            for (String line : v.trace()) {
                if (line.contains("FAULT_WORKER_KILL")) {
                    assertThat(line).as("a counted kill dropped something").doesNotContain("dropped 0 workflow task(s), 0 activity task(s), 0 repeat answer(s); attempts lost=0");
                }
                if (line.contains("FAULT_OWNER_DROP")) {
                    assertThat(line).as("a counted drop took shards away").doesNotContain("held shards []");
                }
                naKills += line.contains("FAULT_NA") && line.contains("WORKER_KILL") && line.contains("held nothing") ? 1 : 0;
                naDrops += line.contains("FAULT_NA") && line.contains("OWNER_DROP") && line.contains("held no shards") ? 1 : 0;
            }
            long kills = v.trace().stream().filter(l -> l.contains("FAULT_WORKER_KILL")).count();
            long drops = v.trace().stream().filter(l -> l.contains("FAULT_OWNER_DROP")).count();
            assertThat(v.injected().getOrDefault(Faults.WORKER_KILL, 0)).as("seed " + seed + ": counted kills are the traced ones").isEqualTo((int) kills);
            assertThat(v.injected().getOrDefault(Faults.OWNER_DROP, 0)).as("seed " + seed + ": counted drops are the traced ones").isEqualTo((int) drops);
            noKillsCounted += (int) kills;
        }
        assertThat(noKillsCounted).as("kills that did drop something still happen").isGreaterThan(0);
        assertThat(naKills).as("kills that held nothing happen and are reported").isGreaterThan(0);
        assertThat(naDrops).as("drops of a server that held no shards happen and are reported").isGreaterThan(0);
    }

    // ------------------------------------------------------------------ 6. stale context after takeover

    @Test
    void aStaleContextAfterTakeoverIsFencedAndRecorded() {
        for (int[] shape : new int[][] {{2, 3}, {1, 1}, {3, 4}}) {
            SimCluster c = Clusters.get(shape[0], shape[1]);
            c.reset(1);
            c.ownerOf("stale").workflows().start(new StartWorkflowRequest("stale", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, null, null, null));
            var outcome = StaleContext.inject(c, "stale");
            String where = shape[0] + "x" + shape[1];
            assertThat(outcome.applicable()).as(where + ": the fault fired").isTrue();
            assertThat(c.faults().drain()).as(where + ": the trace records it").anyMatch(f -> f.kind().equals(Faults.STALE_CONTEXT));
            assertThat(outcome.newRange()).as(where + ": a takeover raised the range id").isGreaterThan(outcome.oldRange());
            assertThat(outcome.fenced()).as(where + ": the stale write is refused").isTrue();
            assertThat(dev.dwe.sim.check.Invariants.fencingSound(c.writeLog().writes())).as(where + ": I5").isEmpty();
        }
    }

    @Test
    void afterTwoTakeoversTheLiveOwnerIsTheOneWithTheHighestRangeNotTheFirstThatStillListsTheShard() {
        SimCluster c = Clusters.get(2, 3);
        c.reset(1);
        c.ownerOf("stale").workflows().start(new StartWorkflowRequest("stale", SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, null, null, null));
        // a takeover nobody has written through yet: the old owner has not been fenced, so both servers list the shard
        var first = c.ownerOf("stale");
        var second = first == c.server(0) ? c.server(1) : c.server(0);
        int shard = first.shards().shardIdOf("stale");
        c.expireLease(shard);
        second.shards().acquirePass();
        assertThat(c.server(0).shards().owns(shard) && c.server(1).shards().owns(shard)).as("a stale owner still lists the shard").isTrue();
        long highest = Math.max(c.server(0).shards().shardFor("stale").rangeId(), c.server(1).shards().shardFor("stale").rangeId());
        assertThat(c.ownerOf("stale").shards().shardFor("stale").rangeId()).isEqualTo(highest);
    }

    @Test
    void whenNoServerMayTakeTheShardTheInjectionLeavesTheClusterAsItWas() {
        // 3 shards on 2 servers: one server holds two, and inside the fair-share window it may not take a third; the other holds one
        SimCluster c = Clusters.get(2, 3);
        c.reset(1);
        String id = null;
        for (int i = 0; i < 200 && id == null; i++) {
            String candidate = "probe-" + i;
            var owner = c.ownerOf(candidate);
            var other = owner == c.server(0) ? c.server(1) : c.server(0);
            if (other.shards().ownedShardIds().size() >= 2 && owner.shards().ownedShardIds().size() == 1) {
                id = candidate;
            }
        }
        assertThat(id).as("a workflow id on the lone shard").isNotNull();
        var owner = c.ownerOf(id);
        int shard = owner.shards().shardIdOf(id);
        var outcome = StaleContext.inject(c, id);
        assertThat(outcome.applicable()).as("nobody could take the shard: not injected").isFalse();
        for (int s = 0; s < c.serverCount(); s++) {
            c.server(s).shards().acquirePass(); // nothing may be stealable afterwards
        }
        assertThat(owner.shards().owns(shard)).as("the owner still holds the shard: no lease was left expired").isTrue();
        assertThat(java.util.stream.IntStream.range(0, 2).filter(i -> c.server(i).shards().owns(shard)).count()).isEqualTo(1);
    }

    @Test
    void theSeedInjectsStaleContextsAndEveryInvariantHolds() {
        int injected = 0;
        for (long seed = 1; seed <= 6; seed++) {
            var v = run(seed, 60, 2, 3, Faults.STALE_CONTEXT);
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).as("seed %d", seed).isTrue();
            injected += (int) v.trace().stream().filter(l -> l.contains("FAULT_STALE_CONTEXT") && l.contains("fenced")).count();
        }
        assertThat(injected).as("stale writes that the engine fenced").isGreaterThan(0);
    }

    @Test
    void theSameSeedInjectsTheSameStaleContextsWithTheSameFingerprint() {
        var a = run(7, 60, 2, 3, Faults.STALE_CONTEXT);
        var b = run(7, 60, 2, 3, Faults.STALE_CONTEXT);
        assertThat(a.trace()).anyMatch(l -> l.contains("FAULT_STALE_CONTEXT"));
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }
}
