package dev.dwe.sim.check;

import static dev.dwe.sim.check.InvariantCheckersTest.COMPLETED;
import static dev.dwe.sim.check.InvariantCheckersTest.FAILED;
import static dev.dwe.sim.check.InvariantCheckersTest.RUN;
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

    // ------------------------------------------------------------------ under faults (S2b, ADR-031 finding)
    // A commit that is followed by an exception loses a response the engine had already acted on: a polled activity
    // is started but never run (it ends by START_TO_CLOSE and retries), so attempts shift and a workflow the plan
    // completes can fail. Only for a workflow a fault hit, and only in that direction.

    private static final java.util.Set<String> HIT = java.util.Set.of("w");

    @Test
    void underAFaultMoreAttemptsThanPlannedAreAllowed() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 3), done(4, 2, "r0"), completed(5, 4, "r0"));
        var plan = Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1))));
        assertThat(Invariants.outcomes(s, plan, HIT)).isEmpty();
        assertThat(rules(Invariants.outcomes(s, plan))).containsExactly("O1"); // the same history without a fault is a violation
    }

    @Test
    void underAFaultFewerAttemptsThanPlannedAreStillReported() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "r0"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 2)))), HIT);
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("attempt");
    }

    @Test
    void underAFaultAWorkflowThePlanCompletesMayFailAndItsLaterActivitiesNeedNotRun() {
        var s = one(FAILED, started(1, 0), act(2, 0), ran(3, 2, 3), bad(4, 2), failed(5, 4));
        var plan = Map.of(RUN, Expected.completed("r0,r1", List.of(new ActivityRun(0, 1), new ActivityRun(1, 1))));
        assertThat(Invariants.outcomes(s, plan, HIT)).isEmpty();
        assertThat(rules(Invariants.outcomes(s, plan))).contains("O1");
    }

    @Test
    void underAFaultAnActivityNeverScheduledIsStillReportedIfTheWorkflowCompleted() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "r0,r1"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0,r1", List.of(new ActivityRun(0, 1), new ActivityRun(1, 1)))), HIT);
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("activity 1").contains("never scheduled");
    }

    @Test
    void underAFaultAWrongResultIsStillReported() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "WRONG"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1)))), HIT);
        assertThat(rules(v)).containsExactly("O1");
    }

    @Test
    void underAFaultAPlanThatFailsMustNotComplete() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 3), done(4, 2, "r0"), completed(5, 4, "r0"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.failed(List.of(new ActivityRun(0, 3)))), HIT);
        assertThat(rules(v)).contains("O1");
    }

    @Test
    void underAFaultAWorkflowThatIsStillRunningIsReported() {
        var s = one(RUNNING_STATE, started(1, 0), act(2, 0), ran(3, 2, 1));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1)))), HIT);
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("RUNNING");
    }

    @Test
    void aFaultOnAnotherWorkflowLoosensNothingHere() {
        var s = one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 3), done(4, 2, "r0"), completed(5, 4, "r0"));
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("r0", List.of(new ActivityRun(0, 1)))), java.util.Set.of("other"));
        assertThat(rules(v)).containsExactly("O1");
    }

    private static final int RUNNING_STATE = 0;
}
