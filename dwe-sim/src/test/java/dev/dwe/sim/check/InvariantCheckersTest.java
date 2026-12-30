package dev.dwe.sim.check;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.Failure;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.event.Event;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Each rule of docs/05-testing.md I1, I3, I4, I6, I7 and the outcome check O1, shown to fail on hand-corrupted data. */
class InvariantCheckersTest {

    static final UUID RUN = new UUID(0, 1);
    static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    static final int RUNNING = 0, COMPLETED = 1, FAILED = 2;

    static Instant t(int s) {
        return T0.plusSeconds(s);
    }

    static Event.WorkflowExecutionStarted started(long id, int s) {
        return new Event.WorkflowExecutionStarted(id, t(s), "simWorkflow", "orders", null, null);
    }

    static Event.WorkflowTaskScheduled wtScheduled(long id, int s) {
        return new Event.WorkflowTaskScheduled(id, t(s), "orders");
    }

    static Event.WorkflowTaskStarted wtStarted(long id, int s, long scheduled) {
        return new Event.WorkflowTaskStarted(id, t(s), scheduled, "w");
    }

    static Event.WorkflowTaskCompleted wtCompleted(long id, int s, long scheduled) {
        return new Event.WorkflowTaskCompleted(id, t(s), scheduled);
    }

    static Event.ActivityTaskScheduled actScheduled(long id, int s) {
        return new Event.ActivityTaskScheduled(id, t(s), "step", null,
                new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3),
                new ActivityTimeouts(Duration.ofDays(1), Duration.ofSeconds(10)), "orders");
    }

    static Event.WorkflowExecutionCompleted completed(long id, int s, String result) {
        return new Event.WorkflowExecutionCompleted(id, t(s), TextNode.valueOf(result));
    }

    static Event.WorkflowExecutionFailed failed(long id, int s) {
        return new Event.WorkflowExecutionFailed(id, t(s), new Failure("x", "y", ""));
    }

    static Snapshot.RunRow run(UUID id, String wf, int state) {
        return new Snapshot.RunRow(0, wf, id, state);
    }

    static Snapshot snap(List<Snapshot.RunRow> runs, Map<UUID, List<Event>> history,
            List<Snapshot.TransferRow> transfers, List<Snapshot.TimerRow> timers) {
        return new Snapshot(runs, history, transfers, timers);
    }

    static Snapshot one(int state, Event... events) {
        return snap(List.of(run(RUN, "w", state)), Map.of(RUN, List.of(events)), List.of(), List.of());
    }

    static List<String> rules(List<Violation> v) {
        return v.stream().map(Violation::rule).toList();
    }

    // ------------------------------------------------------------------ I1

    @Test
    void i1AClosedRunWithNoTerminalEventIsReported() {
        var v = Invariants.terminalOnce(one(COMPLETED, started(1, 0), wtScheduled(2, 0)));
        assertThat(rules(v)).containsExactly("I1");
        assertThat(v.get(0).detail()).contains("no terminal event");
    }

    @Test
    void i1TwoTerminalEventsAreReported() {
        var v = Invariants.terminalOnce(one(COMPLETED, started(1, 0), completed(2, 1, "a"), failed(3, 2)));
        assertThat(rules(v)).containsExactly("I1");
        assertThat(v.get(0).detail()).contains("2 terminal events");
    }

    @Test
    void i1ARunningRowThatHasATerminalEventIsReported() {
        var v = Invariants.terminalOnce(one(RUNNING, started(1, 0), completed(2, 1, "a")));
        assertThat(rules(v)).containsExactly("I1");
    }

    @Test
    void i1ARunningRunAtQuiescenceIsReportedAsNeverTerminal() {
        var v = Invariants.terminalAtQuiescence(one(RUNNING, started(1, 0), wtScheduled(2, 0)));
        assertThat(rules(v)).containsExactly("I1");
        assertThat(v.get(0).detail()).contains("still RUNNING at quiescence");
    }

    @Test
    void i1AWellFormedCompletedRunHasNoViolation() {
        assertThat(Invariants.terminalOnce(one(COMPLETED, started(1, 0), completed(2, 1, "a")))).isEmpty();
        assertThat(Invariants.terminalAtQuiescence(one(COMPLETED, started(1, 0), completed(2, 1, "a")))).isEmpty();
    }

    // ------------------------------------------------------------------ I3

    @Test
    void i3AGapInEventIdsIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0), wtScheduled(3, 0)));
        assertThat(v.get(0).detail()).contains("event ids are not dense");
    }

    @Test
    void i3TwoStartedEventsAreReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0), started(2, 0)));
        assertThat(v).anyMatch(x -> x.detail().contains("WorkflowExecutionStarted"));
    }

    @Test
    void i3AStartedEventThatIsNotFirstIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, wtScheduled(1, 0), started(2, 0)));
        assertThat(v).anyMatch(x -> x.detail().contains("WorkflowExecutionStarted"));
    }

    @Test
    void i3AnActivityCompletedWithNoScheduleIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0),
                new Event.ActivityTaskCompleted(2, t(1), 7, TextNode.valueOf("r"))));
        assertThat(v).anyMatch(x -> x.detail().contains("scheduled_event_id 7"));
    }

    @Test
    void i3ATimerFiredWithNoTimerStartedIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0), new Event.TimerFired(2, t(1), "t-9")));
        assertThat(v).anyMatch(x -> x.detail().contains("timer t-9"));
    }

    @Test
    void i3AnEventAfterATerminalEventIsReported() {
        var v = Invariants.wellFormed(one(COMPLETED, started(1, 0), completed(2, 1, "a"), wtScheduled(3, 2)));
        assertThat(v).anyMatch(x -> x.detail().contains("after the terminal event"));
    }

    @Test
    void i3AWorkflowTaskStartedWithNoScheduleIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0), wtStarted(2, 0, 9)));
        assertThat(v).anyMatch(x -> x.detail().contains("WorkflowTaskStarted") && x.detail().contains("9"));
    }

    @Test
    void i3AWellFormedHistoryHasNoViolation() {
        assertThat(Invariants.wellFormed(one(COMPLETED, started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2),
                wtCompleted(4, 0, 2), actScheduled(5, 0),
                new Event.ActivityTaskCompleted(6, t(1), 5, TextNode.valueOf("r")),
                new Event.TimerStarted(7, t(1), "t-1", Duration.ofSeconds(1)), new Event.TimerFired(8, t(2), "t-1"),
                completed(9, 2, "r")))).isEmpty();
    }

    // ------------------------------------------------------------------ I4

    static Snapshot.TransferRow transfer(int kind, long scheduledEventId) {
        return new Snapshot.TransferRow(0, 100 + scheduledEventId, kind, "w", RUN, scheduledEventId);
    }

    static Snapshot.TimerRow timer(int kind) {
        return new Snapshot.TimerRow(0, 200 + kind, t(5), "w", RUN, kind, null, 1);
    }

    /** An activity timer: {@code started} is the activity's scheduled event id (what timer_tasks.started_event_id holds). */
    static Snapshot.TimerRow timer(int kind, long started) {
        return new Snapshot.TimerRow(0, 200 + kind, t(5), "w", RUN, kind, started, 1);
    }

    static Snapshot withRows(List<Event> events, List<Snapshot.TransferRow> tr, List<Snapshot.TimerRow> ti) {
        return snap(List.of(run(RUN, "w", RUNNING)), Map.of(RUN, events), tr, ti);
    }

    @Test
    void i4AScheduledWorkflowTaskWithNoTransferRowIsLostEvenThoughHistoryShowsIt() {
        var s = withRows(List.of(started(1, 0), wtScheduled(2, 0)), List.of(), List.of());
        assertThat(Invariants.noLostWorkflow(s)).extracting(Violation::rule).containsExactly("I4");
    }

    @Test
    void i4AScheduledWorkflowTaskWithItsTransferRowIsFine() {
        var s = withRows(List.of(started(1, 0), wtScheduled(2, 0)), List.of(transfer(0, 2)), List.of());
        assertThat(Invariants.noLostWorkflow(s)).isEmpty();
    }

    @Test
    void i4ATransferRowForAnotherTaskDoesNotCoverTheScheduledWorkflowTask() {
        var s = withRows(List.of(started(1, 0), wtScheduled(2, 0)), List.of(transfer(0, 99)), List.of());
        assertThat(Invariants.noLostWorkflow(s)).hasSize(1);
    }

    @Test
    void i4AStartedWorkflowTaskNeedsItsTimeoutTimer() {
        var events = List.<Event>of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2));
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of()))).hasSize(1);
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of(timer(4))))).isEmpty();
    }

    @Test
    void i4AnOpenActivityNeedsATransferRowOrAnActingTimer() {
        var events = List.<Event>of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2), wtCompleted(4, 0, 2), actScheduled(5, 0));
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of()))).hasSize(1);
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(transfer(1, 5)), List.of()))).isEmpty();
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of(timer(3, 5))))).isEmpty(); // retry
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of(timer(2, 5))))).isEmpty(); // start-to-close
    }

    @Test
    void i4AnOpenTimerNeedsItsUserTimerRow() {
        var events = List.<Event>of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2), wtCompleted(4, 0, 2),
                new Event.TimerStarted(5, t(0), "t-1", Duration.ofSeconds(3)));
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of()))).hasSize(1);
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of(timer(0))))).isEmpty();
    }

    @Test
    void i4ARunWithNothingInFlightAndNoTerminalEventIsLost() {
        var events = List.<Event>of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2), wtCompleted(4, 0, 2));
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of()))).hasSize(1);
    }

    @Test
    void i4AClosedRunNeedsNothing() {
        var s = snap(List.of(run(RUN, "w", COMPLETED)), Map.of(RUN, List.of(started(1, 0), completed(2, 0, "a"))), List.of(), List.of());
        assertThat(Invariants.noLostWorkflow(s)).isEmpty();
    }

    // ------------------------------------------------------------------ I6

    @Test
    void i6AnEventTimeThatGoesBackwardsIsReported() {
        var v = Invariants.monotonicTime(one(RUNNING, started(1, 10), wtScheduled(2, 5)));
        assertThat(rules(v)).containsExactly("I6");
        assertThat(v.get(0).detail()).contains("event 2");
    }

    @Test
    void i6EqualTimesAreFine() {
        assertThat(Invariants.monotonicTime(one(RUNNING, started(1, 5), wtScheduled(2, 5)))).isEmpty();
    }

    // ------------------------------------------------------------------ I7

    @Test
    void i7TwoRunningRowsForOneWorkflowIdAreReported() {
        var s = snap(List.of(run(RUN, "w", RUNNING), run(new UUID(0, 2), "w", RUNNING)), Map.of(), List.of(), List.of());
        var v = Invariants.singleLiveRun(s);
        assertThat(rules(v)).containsExactly("I7");
    }

    @Test
    void i7OneRunningAndOneClosedRowIsFine() {
        var s = snap(List.of(run(RUN, "w", RUNNING), run(new UUID(0, 2), "w", COMPLETED)), Map.of(), List.of(), List.of());
        assertThat(Invariants.singleLiveRun(s)).isEmpty();
    }

    // ------------------------------------------------------------------ O1

    @Test
    void o1AWrongResultIsReported() {
        var expected = Map.of(RUN, Expected.completed("r0,r1"));
        var v = Invariants.outcomes(one(COMPLETED, started(1, 0), completed(2, 1, "r0")), expected);
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("r0,r1").contains("r0");
    }

    @Test
    void o1AFailureWhereCompletionWasPlannedIsReported() {
        var v = Invariants.outcomes(one(FAILED, started(1, 0), failed(2, 1)), Map.of(RUN, Expected.completed("r0")));
        assertThat(rules(v)).containsExactly("O1");
    }

    @Test
    void o1ARunStillRunningWherePlannedToCompleteIsReported() {
        var v = Invariants.outcomes(one(RUNNING, started(1, 0)), Map.of(RUN, Expected.completed("r0")));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("RUNNING");
    }

    @Test
    void o1AnExhaustedActivityIsAPlannedFailureNotAViolation() {
        assertThat(Invariants.outcomes(one(FAILED, started(1, 0), failed(2, 1)), Map.of(RUN, Expected.failed()))).isEmpty();
    }

    @Test
    void o1AMissingRunIsReported() {
        var v = Invariants.outcomes(snap(List.of(), Map.of(), List.of(), List.of()), Map.of(RUN, Expected.completed("r0")));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("no run");
    }

    // ---- review findings: retry timers, double closes, state/terminal mismatch, unplanned runs

    @Test
    void i4AWorkflowTaskInBackoffIsCoveredByItsRetryTimer() {
        var events = List.<Event>of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2),
                new Event.WorkflowTaskTimedOut(4, t(1), 2));
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of()))).hasSize(1);
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(), List.of(timer(7))))).isEmpty();
    }

    @Test
    void i4ARedeliveredWorkflowTaskWithItsTransferRowIsFineEvenThoughAStartedEventIsInHistory() {
        var events = List.<Event>of(started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2),
                new Event.WorkflowTaskTimedOut(4, t(1), 2));
        assertThat(Invariants.noLostWorkflow(withRows(events, List.of(transfer(0, 2)), List.of()))).isEmpty();
    }

    @Test
    void i3AnActivityClosedTwiceIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0), actScheduled(2, 0),
                new Event.ActivityTaskTimedOut(3, t(1), 2, dev.dwe.common.TimeoutType.START_TO_CLOSE),
                new Event.ActivityTaskCompleted(4, t(2), 2, TextNode.valueOf("r"))));
        assertThat(v).anyMatch(x -> x.detail().contains("closed twice") && x.detail().contains("2"));
    }

    @Test
    void i3ATimerFiredTwiceIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0),
                new Event.TimerStarted(2, t(0), "t-1", Duration.ofSeconds(1)),
                new Event.TimerFired(3, t(1), "t-1"), new Event.TimerFired(4, t(2), "t-1")));
        assertThat(v).anyMatch(x -> x.detail().contains("timer t-1") && x.detail().contains("closed twice"));
    }

    @Test
    void i3AWorkflowTaskCompletedTwiceIsReported() {
        var v = Invariants.wellFormed(one(RUNNING, started(1, 0), wtScheduled(2, 0), wtStarted(3, 0, 2),
                wtCompleted(4, 0, 2), wtCompleted(5, 0, 2)));
        assertThat(v).anyMatch(x -> x.detail().contains("workflow task 2") && x.detail().contains("closed twice"));
    }

    @Test
    void i1AStateThatDisagreesWithTheTerminalEventIsReported() {
        var v = Invariants.terminalOnce(one(FAILED, started(1, 0), completed(2, 1, "a")));
        assertThat(rules(v)).containsExactly("I1");
        assertThat(v.get(0).detail()).contains("state");
    }

    @Test
    void o1ARunThePlanNeverMadeIsReported() {
        var s = snap(List.of(run(RUN, "w", COMPLETED), run(new UUID(0, 9), "w", COMPLETED)),
                Map.of(RUN, List.of(started(1, 0), completed(2, 1, "a"))), List.of(), List.of());
        var v = Invariants.outcomes(s, Map.of(RUN, Expected.completed("a")));
        assertThat(rules(v)).containsExactly("O1");
        assertThat(v.get(0).detail()).contains("not in the plan");
    }
}
