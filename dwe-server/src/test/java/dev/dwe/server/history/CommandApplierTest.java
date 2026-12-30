package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.Failure;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Phase 1 validation is structural: is this command legal in this state. Detecting a command that
 * disagrees with history is Phase 2. Nothing here touches a database: a rejected batch must
 * produce no events at all.
 */
class CommandApplierTest {

    private static final Instant T = Instant.parse("2026-01-02T03:04:05Z");
    private static final RetryPolicy RETRY = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 5);
    private static final ActivityTimeouts TIMEOUTS = new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60));
    private static final ExecutionState RUNNING =
            new ExecutionState(0, "order-1", UUID.randomUUID(), "placeOrder", "orders", ExecutionState.RUNNING, 5);

    private static Command schedule(String type, String queue) {
        return new Command.ScheduleActivityTask(type, TextNode.valueOf("x"), RETRY, TIMEOUTS, queue);
    }

    @Test
    void scheduleActivityBecomesAnActivityTaskScheduledEventAndAnActivityTransferTask() {
        var applied = CommandApplier.apply(List.of(schedule("charge", "payments")), RUNNING, 6, T);

        assertEquals(List.<Event>of(new Event.ActivityTaskScheduled(
                6, T, "charge", TextNode.valueOf("x"), RETRY, TIMEOUTS, "payments")), applied.events());
        assertEquals(List.of(new NewTransferTask(TransferTask.ACTIVITY, 6, "payments")), applied.newTasks());
        assertEquals(null, applied.newState());
    }

    @Test
    void anActivityWithNoTaskQueueRunsOnTheWorkflowsQueue() {
        var applied = CommandApplier.apply(List.of(schedule("charge", null)), RUNNING, 6, T);

        assertEquals("orders", ((Event.ActivityTaskScheduled) applied.events().get(0)).taskQueue());
        assertEquals("orders", applied.newTasks().get(0).taskQueue());
    }

    @Test
    void eventIdsAreDenseFromTheFirstEventId() {
        var applied = CommandApplier.apply(
                List.of(schedule("charge", "payments"), schedule("reserve", "inventory")), RUNNING, 6, T);

        assertEquals(List.of(6L, 7L), applied.events().stream().map(Event::eventId).toList());
        assertEquals(List.of(6L, 7L), applied.newTasks().stream().map(NewTransferTask::scheduledEventId).toList());
    }

    @Test
    void completeWorkflowBecomesTheCompletedEventAndClosesTheRun() {
        var applied = CommandApplier.apply(List.of(new Command.CompleteWorkflowExecution(TextNode.valueOf("ok"))), RUNNING, 6, T);

        assertEquals(List.<Event>of(new Event.WorkflowExecutionCompleted(6, T, TextNode.valueOf("ok"))), applied.events());
        assertEquals(ExecutionState.COMPLETED, applied.newState());
        assertTrue(applied.newTasks().isEmpty());
    }

    @Test
    void failWorkflowBecomesTheFailedEventAndClosesTheRun() {
        var failure = new Failure("java.lang.IllegalStateException", "boom", "");
        var applied = CommandApplier.apply(List.of(new Command.FailWorkflowExecution(failure)), RUNNING, 6, T);

        assertEquals(List.<Event>of(new Event.WorkflowExecutionFailed(6, T, failure)), applied.events());
        assertEquals(ExecutionState.FAILED, applied.newState());
    }

    @Test
    void noCommandsIsLegal() {
        var applied = CommandApplier.apply(List.of(), RUNNING, 6, T);

        assertTrue(applied.events().isEmpty());
        assertTrue(applied.newTasks().isEmpty());
    }

    @Test
    void nothingMayFollowACommandThatClosesTheRun() {
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(
                List.of(new Command.CompleteWorkflowExecution(null), schedule("charge", "payments")), RUNNING, 6, T));
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(
                List.of(new Command.CompleteWorkflowExecution(null), new Command.CompleteWorkflowExecution(null)), RUNNING, 6, T));
    }

    @Test
    void aClosedRunAcceptsNoCommandsAtAll() {
        var closed = new ExecutionState(0, "order-1", UUID.randomUUID(), "placeOrder", "orders", ExecutionState.COMPLETED, 9);

        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(List.of(schedule("charge", "p")), closed, 9, T));
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(List.of(), closed, 9, T));
    }

    @Test
    void anActivityWithoutATypeIsRejected() {
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(List.of(schedule(" ", "payments")), RUNNING, 6, T));
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(List.of(schedule(null, "payments")), RUNNING, 6, T));
    }

    @Test
    void aBadCommandRejectsTheWholeBatchSoNoEarlierCommandLeaksThrough() {
        var e = assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(
                List.of(schedule("charge", "payments"), schedule("", "payments")), RUNNING, 6, T));

        assertTrue(e.getMessage().contains("command 1"), e.getMessage());
    }

    @Test
    void commandsThatArriveInLaterPhasesAreRejectedNotSilentlyDropped() {
        for (Command unsupported : List.<Command>of(
                new Command.CancelTimer("t"),
                new Command.RequestCancelActivityTask(5),
                new Command.ContinueAsNewWorkflowExecution(null))) {
            assertThrows(InvalidCommandException.class,
                    () -> CommandApplier.apply(List.of(unsupported), RUNNING, 6, T), unsupported.toString());
        }
    }

    // ---------------------------------------------------------------- Phase 2

    @Test
    void schedulingAnActivityAlsoCreatesItsActivityRowAndScheduleToStartTimer() {
        var applied = CommandApplier.apply(List.of(schedule("charge", "payments")), RUNNING, 6, T);

        assertEquals(List.of(new NewActivity(6)), applied.extras().newActivities());
        assertEquals(List.of(new NewTimer(TimerTask.ACTIVITY_SCHEDULE_TO_START, T.plusSeconds(10), 6, 1)),
                applied.extras().newTimers());
    }

    @Test
    void withNoScheduleToStartThereIsNoSuchTimer() {
        var command = new Command.ScheduleActivityTask("charge", null, RETRY, new ActivityTimeouts(null, Duration.ofSeconds(60)), null);

        var applied = CommandApplier.apply(List.of(command), RUNNING, 6, T);

        assertTrue(applied.extras().newTimers().isEmpty());
    }

    @Test
    void startToCloseIsRequiredSoNoActivityCanStrand() {
        for (ActivityTimeouts bad : new ActivityTimeouts[] {
            null, new ActivityTimeouts(Duration.ofSeconds(1), null), new ActivityTimeouts(null, Duration.ZERO)}) {
            var command = new Command.ScheduleActivityTask("charge", null, RETRY, bad, null);
            var e = assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(List.of(command), RUNNING, 6, T));
            assertTrue(e.getMessage().contains("startToClose"), e.getMessage());
        }
    }

    @Test
    void aMissingRetryPolicyIsRecordedAsTheDefaultSoHistoryStatesWhatWasApplied() {
        var command = new Command.ScheduleActivityTask("charge", null, null, TIMEOUTS, null);

        var applied = CommandApplier.apply(List.of(command), RUNNING, 6, T);

        assertEquals(3, ((Event.ActivityTaskScheduled) applied.events().get(0)).retryPolicy().maximumAttempts());
    }

    @Test
    void startTimerBecomesATimerStartedEventAndAUserTimerFiringAfterTheDelay() {
        var applied = CommandApplier.apply(List.of(new Command.StartTimer("t0", Duration.ofSeconds(5))), RUNNING, 6, T);

        assertEquals(List.<Event>of(new Event.TimerStarted(6, T, "t0", Duration.ofSeconds(5))), applied.events());
        assertEquals(List.of(new NewTimer(TimerTask.USER_TIMER, T.plusSeconds(5), 6, 1)), applied.extras().newTimers());
        assertTrue(applied.newTasks().isEmpty(), "a timer needs no worker task until it fires");
    }

    @Test
    void aTimerNeedsAnIdAndAPositiveDelay() {
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(
                List.of(new Command.StartTimer(" ", Duration.ofSeconds(1))), RUNNING, 6, T));
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(
                List.of(new Command.StartTimer("t", Duration.ZERO)), RUNNING, 6, T));
        assertThrows(InvalidCommandException.class, () -> CommandApplier.apply(
                List.of(new Command.StartTimer("t", null)), RUNNING, 6, T));
    }

    @Test
    void recordMarkerBecomesAMarkerRecordedEvent() {
        var applied = CommandApplier.apply(List.of(new Command.RecordMarker("SideEffect", TextNode.valueOf("v"))), RUNNING, 6, T);

        assertEquals(List.<Event>of(new Event.MarkerRecorded(6, T, "SideEffect", TextNode.valueOf("v"))), applied.events());
        assertTrue(applied.newTasks().isEmpty());
    }
}
