package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.sim.check.Invariants;
import dev.dwe.sim.check.Snapshot;
import dev.dwe.sim.check.WriteLog;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** Clock skew (S2c): each server's wall clock jumps on its own, and a run moves between servers. */
class ClockSkewTest {

    private static final PollTaskRequest POLL = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "w");

    private static Driver.Verdict run(long seed, int workflows, int servers, int shards, String... kinds) {
        var cluster = Clusters.get(servers, shards);
        return Driver.run(cluster, new Driver.Options(seed, workflows).withFaults(kinds).withTrace());
    }

    // ------------------------------------------------------------------ the fault fires

    @Test
    void theSkewFaultJumpsClocksAndAShardMovesUnderARunThatWasWritten() {
        var cluster = Clusters.get(2, 3);
        var v = Driver.run(cluster, new Driver.Options(3, 60).withFaults(Faults.CLOCK_SKEW).withTrace());
        var fired = v.trace().stream().filter(l -> l.contains("FAULT_CLOCK_SKEW")).toList();
        assertThat(fired).as("the trace records the jumps").isNotEmpty();
        assertThat(fired).as("both directions").anyMatch(l -> l.contains(" clock -")).anyMatch(l -> l.contains(" clock +"));
        assertThat(fired).as("a server restarted so shards moved").anyMatch(l -> l.contains("moved to the other servers"));
        // a run moved between servers: it has committed writes under two range ids of one shard
        Map<String, java.util.Set<Long>> rangesOfRun = new HashMap<>();
        for (WriteLog.Write w : cluster.writeLog().writes()) {
            rangesOfRun.computeIfAbsent(w.runId() + "@" + w.shardId(), k -> new TreeSet<>()).add(w.rangeId());
        }
        assertThat(rangesOfRun.values()).as("some run was written under two tenures of its shard").anyMatch(r -> r.size() >= 2);
        assertThat(v.injected().get(Faults.CLOCK_SKEW)).isGreaterThan(0);
    }

    @Test
    void theSkewsAreLimitedSoNoTaskTimesOutBecauseOfThem() {
        // O1 stays exact: every other checker is on, and only I6 is allowed to see the skew
        for (int[] shape : new int[][] {{1, 1}, {2, 3}, {3, 4}}) {
            for (long seed = 1; seed <= 6; seed++) {
                var v = run(seed, 60, shape[0], shape[1], Faults.CLOCK_SKEW);
                assertThat(v.violations().stream().filter(x -> !x.rule().equals("I6")).toList()).as(shape[0] + "x" + shape[1] + " seed " + seed).isEmpty();
                assertThat(v.quiescent()).isTrue();
            }
        }
    }

    @Test
    void theSameSeedSkewsTheSameClocksWithTheSameFingerprint() {
        var a = run(9, 60, 3, 4, Faults.CLOCK_SKEW);
        var b = run(9, 60, 3, 4, Faults.CLOCK_SKEW);
        assertThat(a.trace()).isEqualTo(b.trace());
        assertThat(a.fingerprint()).isEqualTo(b.fingerprint());
        assertThat(a.traceHash()).isEqualTo(b.traceHash());
    }

    /** ADR-030: the clamp does not stop a skewed clock firing a timer early. The run reports it; no checker asserts on it. */
    @Test
    void timerFiredEarlyBySkewIsObservedNotAsserted() {
        int early = 0;
        for (long seed = 1; seed <= 6; seed++) {
            var v = run(seed, 60, 2, 3, Faults.CLOCK_SKEW);
            early += v.observed().getOrDefault("timer_fired_early_by_skew", 0);
            assertThat(v.violations()).as("seed " + seed + ": observing is not a violation").isEmpty();
            assertThat(v.trace().stream().filter(l -> l.contains("timer_fired_early_by_skew")).count())
                    .as("each observation is in the trace").isEqualTo((long) v.observed().getOrDefault("timer_fired_early_by_skew", 0));
        }
        assertThat(early).as("a server that is ahead does fire a user timer before real time").isGreaterThan(0);
    }

    // ------------------------------------------------------------------ I6 under skew (S2c, decision D2)

    /** Two servers, one 5 s behind; the run's shard moves from the fast one to the slow one between two events. */
    @Test
    void aRunThatMovesToAServerFiveSecondsBehindKeepsItsEventTimesMonotonic() throws Exception {
        var c = Clusters.get(2, 3);
        c.reset(1);
        String id = "skewed";
        var fast = c.ownerOf(id);
        int slowIndex = fast == c.server(0) ? 1 : 0;
        var slow = c.server(slowIndex);
        fast.workflows().start(new StartWorkflowRequest(id, SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, null, null, null));
        c.advanceAll(Duration.ofSeconds(10));
        c.skewClock(slowIndex, Duration.ofSeconds(-5)); // the second server is 5 s behind
        var task = fast.workflows().pollWorkflowTask(POLL).orElseThrow(); // WorkflowTaskStarted, stamped by the fast clock
        int shard = fast.shards().shardIdOf(id);
        c.expireLease(shard);
        slow.shards().acquirePass();
        assertThat(slow.shards().owns(shard)).as("the run moved to the slow server").isTrue();
        slow.workflows().completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of())); // stamped by the slow clock

        var snapshot = Snapshot.load(c.dataSource());
        assertThat(Invariants.monotonicTime(snapshot)).as("I6: event time never decreases within a run").isEmpty();
    }

    @Test
    void clockSkewKeepsEventTimesMonotonic() {
        for (int[] shape : new int[][] {{1, 1}, {2, 3}, {3, 4}}) {
            for (long seed = 1; seed <= 5; seed++) {
                var v = run(seed, 60, shape[0], shape[1], Faults.CLOCK_SKEW);
                assertThat(v.violations()).as(shape[0] + "x" + shape[1] + " seed " + seed).isEmpty();
            }
        }
    }
}
