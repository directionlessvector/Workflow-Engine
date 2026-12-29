package dev.dwe.common;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One fixed, fully-populated instance of every event and command. Deterministic on purpose. */
final class Samples {

    static final Instant T = Instant.parse("2026-01-02T03:04:05.123Z");
    static final UUID RUN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    static final UUID NEXT_RUN = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");

    static final JsonNode INPUT = json("{\"orderId\":\"order-123\",\"amountCents\":4999}");
    static final JsonNode RESULT = json("{\"charged\":true}");
    static final Failure FAILURE = new Failure(
            "java.lang.IllegalStateException", "card declined", "at dev.dwe.Charge.run(Charge.java:42)");
    static final RetryPolicy RETRY = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 5);
    static final ActivityTimeouts TIMEOUTS = new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60));

    private Samples() {}

    static JsonNode json(String text) {
        try {
            return DweJson.mapper().readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    static List<Event> allEvents() {
        return List.of(
                new Event.WorkflowExecutionStarted(1, T, "placeOrder", "orders", INPUT, Duration.ofHours(1)),
                new Event.WorkflowExecutionCompleted(2, T, RESULT),
                new Event.WorkflowExecutionFailed(3, T, FAILURE),
                new Event.WorkflowExecutionTimedOut(4, T),
                new Event.WorkflowExecutionTerminated(5, T, "operator request"),
                new Event.WorkflowExecutionContinuedAsNew(6, T, NEXT_RUN, INPUT),
                new Event.WorkflowTaskScheduled(7, T, "orders"),
                new Event.WorkflowTaskStarted(8, T, 7, "worker-1"),
                new Event.WorkflowTaskCompleted(9, T, 7),
                new Event.WorkflowTaskFailed(10, T, 7, FAILURE),
                new Event.WorkflowTaskTimedOut(11, T, 7),
                new Event.ActivityTaskScheduled(12, T, "charge", INPUT, RETRY, TIMEOUTS, "payments"),
                new Event.ActivityTaskStarted(13, T, 12, 1, "worker-2"),
                new Event.ActivityTaskCompleted(14, T, 12, RESULT),
                new Event.ActivityTaskFailed(15, T, 12, FAILURE),
                new Event.ActivityTaskTimedOut(16, T, 12, TimeoutType.START_TO_CLOSE),
                new Event.ActivityTaskCancelRequested(17, T, 12),
                new Event.ActivityTaskCanceled(18, T, 12),
                new Event.TimerStarted(19, T, "timer-1", Duration.ofSeconds(5)),
                new Event.TimerFired(20, T, "timer-1"),
                new Event.TimerCanceled(21, T, "timer-1"),
                new Event.WorkflowExecutionSignaled(22, T, "addItem", INPUT),
                new Event.WorkflowExecutionCancelRequested(23, T, "customer cancelled"),
                new Event.MarkerRecorded(24, T, "Version", json("{\"changeId\":\"split-payment\",\"version\":2}")));
    }

    static List<Command> allCommands() {
        return List.of(
                new Command.ScheduleActivityTask("charge", INPUT, RETRY, TIMEOUTS, "payments"),
                new Command.RequestCancelActivityTask(12),
                new Command.StartTimer("timer-1", Duration.ofSeconds(5)),
                new Command.CancelTimer("timer-1"),
                new Command.RecordMarker("Version", json("{\"changeId\":\"split-payment\",\"version\":2}")),
                new Command.CompleteWorkflowExecution(RESULT),
                new Command.FailWorkflowExecution(FAILURE),
                new Command.ContinueAsNewWorkflowExecution(INPUT));
    }
}
