package dev.dwe.sim.check;

import static dev.dwe.sim.check.InvariantCheckersTest.COMPLETED;
import static dev.dwe.sim.check.InvariantCheckersTest.FAILED;
import static dev.dwe.sim.check.InvariantCheckersTest.RUN;
import static dev.dwe.sim.check.InvariantCheckersTest.RUNNING;
import static dev.dwe.sim.check.InvariantCheckersTest.completed;
import static dev.dwe.sim.check.InvariantCheckersTest.failed;
import static dev.dwe.sim.check.InvariantCheckersTest.one;
import static dev.dwe.sim.check.InvariantCheckersTest.rules;
import static dev.dwe.sim.check.InvariantCheckersTest.started;
import static dev.dwe.sim.check.InvariantCheckersTest.t;
import static dev.dwe.sim.check.InvariantCheckersTest.wtScheduled;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.IntNode;
import dev.dwe.common.event.Event;
import dev.dwe.sim.Plan;
import dev.dwe.sim.Plan.Behavior;
import dev.dwe.sim.check.Expected.ActivityRun;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * O1 checks attempts per activity, not just the final status. What history can show: the engine appends one
 * ActivityTaskStarted per activity, together with the outcome, carrying the number of the attempt that ended it
 * (ActivityService, "Retries append no history"). So the attempt count is that field, not a count of Started events.
 */
class OutcomeAttemptsTest {

    static Event.ActivityTaskScheduled act(long id, int step) {
        return new Event.ActivityTaskScheduled(id, t(1), "step", IntNode.valueOf(step),
                new dev.dwe.common.RetryPolicy(java.time.Duration.ofSeconds(1), 2.0, java.time.Duration.ofSeconds(30), 3),
                new dev.dwe.common.ActivityTimeouts(java.time.Duration.ofDays(1), java.time.Duration.ofSeconds(10)), "sim");
    }

    static Event.ActivityTaskStarted ran(long id, long scheduled, int attempt) {
        return new Event.ActivityTaskStarted(id, t(2), scheduled, attempt, "w");
    }

    static Event.ActivityTaskCompleted done(long id, long scheduled, String r) {
        return new Event.ActivityTaskCompleted(id, t(3), scheduled, com.fasterxml.jackson.databind.node.TextNode.valueOf(r));
    }

    static Event.ActivityTaskFailed bad(long id, long scheduled) {
        return new Event.ActivityTaskFailed(id, t(3), scheduled, new dev.dwe.common.Failure("SimFailure", "planned", ""));
    }

    // ------------------------------------------------------------------ the check, on corrupt data

    @Test
    void anExtraAttemptIsReported() {
        // the plan says activity 0 succeeds on attempt 1; history shows it ended on attempt 2
        var s = one(COMPLETED, started(1, 0), wtScheduled(2, 0), act(3, 0), ran(4, 3, 2), done(5, 3, "r0"), completed(6, 4, "r0"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1)))));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 0").contains("attempt").contains("2").contains("1");
    }

    @Test
    void aMissingActivityIsReported() {
        // the plan runs activities 0 and 1; history has only 0
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "r0,r1"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0,r1", List.of(new ActivityRun(0, 1), new ActivityRun(1, 1)))));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 1").contains("never scheduled");
    }

    @Test
    void anActivityScheduledAfterTheFailingStepIsReported() {
        // the plan fails at activity 0 after 3 attempts; history goes on to schedule activity 1
        var s = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 3), bad(4, 2), act(5, 1), failed(6, 5));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.failed(List.of(new ActivityRun(0, 3)))));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 1").contains("not in the plan");
    }

    @Test
    void anActivityScheduledTwiceIsReported() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), act(3, 0), ran(4, 2, 1), done(5, 2, "r0"), completed(6, 4, "r0"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1)))));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 0").contains("scheduled 2 times");
    }

    @Test
    void matchingAttemptsAreNotReported() {
        var ok = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 2), done(4, 2, "r0"), completed(5, 4, "r0"));
        assertThat(Invariants.outcomes(ok, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 2)))))).isEmpty();
        var bad = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 3), bad(4, 2), failed(5, 4));
        assertThat(Invariants.outcomes(bad, Map.of(RUN, Expected.failed(List.of(new ActivityRun(0, 3)))))).isEmpty();
    }

    // ------------------------------------------------------------------ the plan's prediction

    private static Plan plan(Plan.Step... steps) {
        return new Plan(List.of(steps));
    }

    private static Plan.Step act(int max, Behavior... b) {
        return new Plan.Step(false, 0, max, 10, List.of(b));
    }

    @Test
    void anActivityEndsOnItsFirstOkAttempt() {
        var e = plan(act(3, Behavior.FAIL, Behavior.HANG, Behavior.OK)).expected();
        assertThat(e.activities()).containsExactly(new ActivityRun(0, 3));
        assertThat(plan(act(3, Behavior.OK, Behavior.FAIL, Behavior.FAIL)).expected().activities()).containsExactly(new ActivityRun(0, 1));
    }

    @Test
    void anExhaustedActivityRunsMaxAttemptsAndNothingAfterIt() {
        var e = plan(act(1, Behavior.OK), act(2, Behavior.FAIL, Behavior.HANG), act(1, Behavior.OK)).expected();
        assertThat(e.completes()).isFalse();
        assertThat(e.activities()).containsExactly(new ActivityRun(0, 1), new ActivityRun(1, 2));
    }

    @Test
    void sleepsAreNotActivities() {
        var e = plan(new Plan.Step(true, 3, 0, 0, List.of()), act(1, Behavior.OK)).expected();
        assertThat(e.activities()).containsExactly(new ActivityRun(1, 1));
        assertThat(e.result()).isEqualTo("r1");
    }

    @Test
    void aLateAnswerCountsAsAFailedAttempt() {
        var e = plan(act(3, Behavior.LATE, Behavior.LATE, Behavior.OK)).expected();
        assertThat(e.completes()).isTrue();
        assertThat(e.activities()).containsExactly(new ActivityRun(0, 3));
        var exhausted = plan(act(2, Behavior.LATE, Behavior.LATE)).expected();
        assertThat(exhausted.completes()).isFalse();
        assertThat(exhausted.activities()).containsExactly(new ActivityRun(0, 2));
    }

    @Test
    void aDuplicatedAnswerIsAnAcceptedFirstAnswer() {
        var e = plan(act(3, Behavior.FAIL, Behavior.DUPLICATE, Behavior.OK)).expected();
        assertThat(e.completes()).isTrue();
        assertThat(e.activities()).containsExactly(new ActivityRun(0, 2));
    }

    // ------------------------------------------------------------------ under faults (S2b)
    // An attempt a fault made the worker lose (recorded by the fault layer, not read from history) is skipped when the plan
    // is replayed: the activity ends on the first accepted attempt that was not lost, or is exhausted. The result is exact.
    // Nothing is loosened for a workflow-task fault, for an activity no fault touched, or for another workflow.

    private static final List<Boolean> OK3 = List.of(true, true, true);

    private static Map<java.util.UUID, Expected> completes(String result, ActivityRun... runs) {
        return Map.of(RUN, Expected.completed(result, List.of(runs)));
    }

    static Event.ActivityTaskTimedOut timedOut(long id, long scheduled) {
        return new Event.ActivityTaskTimedOut(id, t(3), scheduled, dev.dwe.common.TimeoutType.START_TO_CLOSE);
    }

    @Test
    void aLostAttemptMovesTheEndByExactlyTheLostAttempt() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 2), done(4, 2, "r0"), completed(5, 4, "r0"));
        var plan = completes("r0", new ActivityRun(0, 1, OK3));
        assertThat(Invariants.outcomes(s, plan, LostAttempts.of(RUN, 2, 1))).isEmpty();
        assertThat(rules(Invariants.outcomes(s, plan))).containsExactly("O1"); // the same history with no fault recorded is a violation
    }

    @Test
    void moreAttemptsThanTheLossExplainsAreReported() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 3), done(4, 2, "r0"), completed(5, 4, "r0"));
        var v = Invariants.outcomes(s, completes("r0", new ActivityRun(0, 1, OK3)), LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 0").contains("ended on attempt 3").contains("planned attempt 2");
    }

    @Test
    void fewerAttemptsThanThePlanReachesAreStillReported() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "r0"));
        var v = Invariants.outcomes(s, completes("r0", new ActivityRun(0, 1, OK3)), LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("ended on attempt 1").contains("planned attempt 2");
    }

    @Test
    void aLossRecordedOnAnotherActivityOrWorkflowLoosensNothing() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), act(3, 1), ran(4, 2, 2), done(5, 2, "r0"), ran(6, 3, 1), done(7, 3, "r1"), completed(8, 4, "r0,r1"));
        var plan = completes("r0,r1", new ActivityRun(0, 1, OK3), new ActivityRun(1, 1, OK3));
        assertThat(rules(Invariants.outcomes(s, plan, LostAttempts.of(RUN, 99, 1)))).containsExactly("O1"); // a loss on an activity this run never scheduled: activity 0 ran twice, unexplained
        assertThat(rules(Invariants.outcomes(s, plan, LostAttempts.of(new java.util.UUID(0, 99), 2, 1)))).containsExactly("O1");
    }

    @Test
    void aWorkflowTheLossExhaustedMayFailAndItsLaterActivitiesMustNotRun() {
        var plan = completes("r0,r1", new ActivityRun(0, 1, List.of(true)), new ActivityRun(1, 1, List.of(true)));
        var failedOnce = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 1), timedOut(4, 2), failed(5, 4));
        assertThat(Invariants.outcomes(failedOnce, plan, LostAttempts.of(RUN, 2, 1))).isEmpty();
        assertThat(rules(Invariants.outcomes(failedOnce, plan))).contains("O1"); // no fault recorded: a failure the plan does not predict
        var wentOn = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 1), timedOut(4, 2), act(5, 1), failed(6, 4));
        var v = Invariants.outcomes(wentOn, plan, LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 1").contains("not in the plan");
    }

    @Test
    void aFailureWhileAttemptsRemainedIsReported() {
        var s = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 2), timedOut(4, 2), failed(5, 4));
        var v = Invariants.outcomes(s, completes("r0", new ActivityRun(0, 1, OK3)), LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).contains("O1");
        assertThat(v.stream().map(Violation::detail).collect(java.util.stream.Collectors.joining("|"))).contains("FAILED");
    }

    @Test
    void aFailureThatDoesNotComeFromTheExhaustedActivityIsReported() {
        // the only activity completed, yet the workflow failed: the loss cannot explain that
        var s = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), failed(5, 4));
        var v = Invariants.outcomes(s, completes("r0", new ActivityRun(0, 1, List.of(true))), LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("failure").contains("activity 0");
    }

    @Test
    void theFailureMustComeFromTheActivityThatActuallyFailedLastNotJustFromTheLastPlannedOne() {
        // the loss exhausts activity 1, the last planned. History shows activity 1 ending in a timeout (as it should), but the
        // failure the workflow then recorded follows a failure of activity 0, which the plan says is accepted.
        var plan = completes("r0,r1", new ActivityRun(0, 1, List.of(true)), new ActivityRun(1, 1, List.of(true)));
        var s = one(FAILED, started(1, 0), act(2, 0), act(3, 1), ran(4, 3, 1), timedOut(5, 3), ran(6, 2, 1), bad(7, 2), failed(8, 7));
        var v = Invariants.outcomes(s, plan, LostAttempts.of(RUN, 3, 1));
        assertThat(rules(v)).contains("O1");
        assertThat(v.stream().map(Violation::detail).collect(java.util.stream.Collectors.joining("|"))).contains("activity 0").contains("failed");
    }

    @Test
    void aPlanThatFailsMustNotCompleteWhateverWasLost() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 3), done(4, 2, "r0"), completed(5, 4, "r0"));
        var plan = Map.of(RUN, Expected.failed(List.of(new ActivityRun(0, 3, List.of(false, false, false)))));
        assertThat(rules(Invariants.outcomes(s, plan, LostAttempts.of(RUN, 2, 1)))).contains("O1");
    }

    @Test
    void aLossInTheSecondRunOfAWorkflowIdDoesNotExplainTheFirstRun() {
        // seed 6, 2x3: wf-6 ran twice, both runs scheduled their activity at event 5; only the second lost an attempt
        var runB = new java.util.UUID(0, 2);
        var done1 = List.<Event>of(started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "r0"));
        var snap = InvariantCheckersTest.snap(List.of(InvariantCheckersTest.run(RUN, "w", COMPLETED), InvariantCheckersTest.run(runB, "w", COMPLETED)),
                Map.of(RUN, done1, runB, List.of(started(1, 0), act(2, 0), ran(3, 2, 2), done(4, 2, "r0"), completed(5, 4, "r0"))), List.of(), List.of());
        var plan = Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1, OK3))), runB, Expected.completed("r0", List.of(new ActivityRun(0, 1, OK3))));
        assertThat(Invariants.outcomes(snap, plan, LostAttempts.of(runB, 2, 1))).isEmpty();
        assertThat(rules(Invariants.outcomes(snap, plan, LostAttempts.of(RUN, 2, 1)))).as("the loss moved to the other run: both are now wrong").hasSize(2);
    }

    @Test
    void aWrongResultIsStillReportedUnderALoss() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 2), done(4, 2, "r0"), completed(5, 4, "WRONG"));
        var v = Invariants.outcomes(s, completes("r0", new ActivityRun(0, 1, OK3)), LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).containsExactly("O1");
    }

    @Test
    void aWorkflowStillRunningIsReportedUnderALoss() {
        var s = one(RUNNING, started(1, 0), act(2, 0));
        var v = Invariants.outcomes(s, completes("r0", new ActivityRun(0, 1, OK3)), LostAttempts.of(RUN, 2, 1));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("RUNNING");
    }

    @Test
    void theSeededPlanSaysWhichAttemptsItAccepts() {
        var run = plan(act(3, Behavior.FAIL, Behavior.DUPLICATE, Behavior.OK)).expected().activities().get(0);
        assertThat(run.accepts()).containsExactly(false, true, true);
        var late = plan(act(3, Behavior.LATE, Behavior.HANG, Behavior.FAIL)).expected().activities().get(0);
        assertThat(late.accepts()).containsExactly(false, false, false);
    }

    @Test
    void theRecomputedPlanSkipsLostAttemptsAndKeepsTheScript() {
        // attempts: 1 fails, 2 would be accepted but is lost, 3 is accepted: ends on 3
        var plan = Expected.completed("r0", List.of(new ActivityRun(0, 2, List.of(false, true, true))));
        assertThat(plan.underLosses(Map.of(0, java.util.Set.of(2))).activities()).containsExactly(new ActivityRun(0, 3, List.of(false, true, true)));
        // every accepting attempt lost: exhausted, and the plan now fails
        var exhausted = plan.underLosses(Map.of(0, java.util.Set.of(2, 3)));
        assertThat(exhausted.completes()).isFalse();
        assertThat(exhausted.activities()).containsExactly(new ActivityRun(0, 3, List.of(false, true, true)));
    }
}
