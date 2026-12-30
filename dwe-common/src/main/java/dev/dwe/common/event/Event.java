package dev.dwe.common.event;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.Failure;
import dev.dwe.common.Payloads;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.TimeoutType;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Everything that can be appended to a run's history. Written by the server, read by the SDK during
 * replay. {@code eventTime} is what {@code Workflow.now()} returns while replaying this event.
 *
 * <p>The JSON {@code type} names below are explicit strings, not class names, so renaming a Java class
 * cannot break stored history. Each event's SMALLINT code lives in {@link EventType}. Neither may ever
 * change for an existing event.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Event.WorkflowExecutionStarted.class, name = "WorkflowExecutionStarted"),
    @JsonSubTypes.Type(value = Event.WorkflowExecutionCompleted.class, name = "WorkflowExecutionCompleted"),
    @JsonSubTypes.Type(value = Event.WorkflowExecutionFailed.class, name = "WorkflowExecutionFailed"),
    @JsonSubTypes.Type(value = Event.WorkflowExecutionTimedOut.class, name = "WorkflowExecutionTimedOut"),
    @JsonSubTypes.Type(value = Event.WorkflowExecutionTerminated.class, name = "WorkflowExecutionTerminated"),
    @JsonSubTypes.Type(
            value = Event.WorkflowExecutionContinuedAsNew.class,
            name = "WorkflowExecutionContinuedAsNew"),
    @JsonSubTypes.Type(value = Event.WorkflowTaskScheduled.class, name = "WorkflowTaskScheduled"),
    @JsonSubTypes.Type(value = Event.WorkflowTaskStarted.class, name = "WorkflowTaskStarted"),
    @JsonSubTypes.Type(value = Event.WorkflowTaskCompleted.class, name = "WorkflowTaskCompleted"),
    @JsonSubTypes.Type(value = Event.WorkflowTaskFailed.class, name = "WorkflowTaskFailed"),
    @JsonSubTypes.Type(value = Event.WorkflowTaskTimedOut.class, name = "WorkflowTaskTimedOut"),
    @JsonSubTypes.Type(value = Event.ActivityTaskScheduled.class, name = "ActivityTaskScheduled"),
    @JsonSubTypes.Type(value = Event.ActivityTaskStarted.class, name = "ActivityTaskStarted"),
    @JsonSubTypes.Type(value = Event.ActivityTaskCompleted.class, name = "ActivityTaskCompleted"),
    @JsonSubTypes.Type(value = Event.ActivityTaskFailed.class, name = "ActivityTaskFailed"),
    @JsonSubTypes.Type(value = Event.ActivityTaskTimedOut.class, name = "ActivityTaskTimedOut"),
    @JsonSubTypes.Type(value = Event.ActivityTaskCancelRequested.class, name = "ActivityTaskCancelRequested"),
    @JsonSubTypes.Type(value = Event.ActivityTaskCanceled.class, name = "ActivityTaskCanceled"),
    @JsonSubTypes.Type(value = Event.TimerStarted.class, name = "TimerStarted"),
    @JsonSubTypes.Type(value = Event.TimerFired.class, name = "TimerFired"),
    @JsonSubTypes.Type(value = Event.TimerCanceled.class, name = "TimerCanceled"),
    @JsonSubTypes.Type(value = Event.WorkflowExecutionSignaled.class, name = "WorkflowExecutionSignaled"),
    @JsonSubTypes.Type(
            value = Event.WorkflowExecutionCancelRequested.class,
            name = "WorkflowExecutionCancelRequested"),
    @JsonSubTypes.Type(value = Event.MarkerRecorded.class, name = "MarkerRecorded")
})
public sealed interface Event {

    long eventId();

    Instant eventTime();

    /** The one list of events that close a run. The simulation's terminal-once check (I1) reads this and nothing else. */
    static java.util.Set<Class<? extends Event>> terminalTypes() {
        return java.util.Set.of(
                WorkflowExecutionCompleted.class,
                WorkflowExecutionFailed.class,
                WorkflowExecutionTimedOut.class,
                WorkflowExecutionTerminated.class,
                WorkflowExecutionContinuedAsNew.class);
    }

    static boolean isTerminal(Event e) {
        return terminalTypes().contains(e.getClass());
    }

    /** The stable identity written to {@code history_events.event_type}. */
    default EventType type() {
        return EventType.of(getClass());
    }

    // ---------------------------------------------------------------- lifecycle

    /** {@code runTimeout} is optional; when present it arms a WORKFLOW_RUN_TIMEOUT timer. */
    record WorkflowExecutionStarted(
            long eventId, Instant eventTime, String workflowType, String taskQueue, JsonNode input, Duration runTimeout)
            implements Event {
        public WorkflowExecutionStarted {
            input = Payloads.orNull(input);
        }
    }

    record WorkflowExecutionCompleted(long eventId, Instant eventTime, JsonNode result) implements Event {
        public WorkflowExecutionCompleted {
            result = Payloads.orNull(result);
        }
    }

    record WorkflowExecutionFailed(long eventId, Instant eventTime, Failure failure) implements Event {}

    record WorkflowExecutionTimedOut(long eventId, Instant eventTime) implements Event {}

    record WorkflowExecutionTerminated(long eventId, Instant eventTime, String reason) implements Event {}

    /** The server, not the worker, assigns {@code newRunId} (ADR-012). */
    record WorkflowExecutionContinuedAsNew(long eventId, Instant eventTime, UUID newRunId, JsonNode input)
            implements Event {
        public WorkflowExecutionContinuedAsNew {
            input = Payloads.orNull(input);
        }
    }

    // ------------------------------------------------------------ workflow task

    record WorkflowTaskScheduled(long eventId, Instant eventTime, String taskQueue) implements Event {}

    record WorkflowTaskStarted(long eventId, Instant eventTime, long scheduledEventId, String workerId)
            implements Event {}

    record WorkflowTaskCompleted(long eventId, Instant eventTime, long scheduledEventId) implements Event {}

    record WorkflowTaskFailed(long eventId, Instant eventTime, long scheduledEventId, Failure failure)
            implements Event {}

    record WorkflowTaskTimedOut(long eventId, Instant eventTime, long scheduledEventId) implements Event {}

    // ----------------------------------------------------------------- activity

    record ActivityTaskScheduled(
            long eventId,
            Instant eventTime,
            String activityType,
            JsonNode input,
            RetryPolicy retryPolicy,
            ActivityTimeouts timeouts,
            String taskQueue)
            implements Event {
        public ActivityTaskScheduled {
            input = Payloads.orNull(input);
        }
    }

    record ActivityTaskStarted(long eventId, Instant eventTime, long scheduledEventId, int attempt, String workerId)
            implements Event {}

    record ActivityTaskCompleted(long eventId, Instant eventTime, long scheduledEventId, JsonNode result)
            implements Event {
        public ActivityTaskCompleted {
            result = Payloads.orNull(result);
        }
    }

    record ActivityTaskFailed(long eventId, Instant eventTime, long scheduledEventId, Failure failure)
            implements Event {}

    record ActivityTaskTimedOut(long eventId, Instant eventTime, long scheduledEventId, TimeoutType timeoutType)
            implements Event {}

    record ActivityTaskCancelRequested(long eventId, Instant eventTime, long scheduledEventId) implements Event {}

    record ActivityTaskCanceled(long eventId, Instant eventTime, long scheduledEventId) implements Event {}

    // -------------------------------------------------------------------- timer

    record TimerStarted(long eventId, Instant eventTime, String timerId, Duration fireAfter) implements Event {}

    record TimerFired(long eventId, Instant eventTime, String timerId) implements Event {}

    record TimerCanceled(long eventId, Instant eventTime, String timerId) implements Event {}

    // ----------------------------------------------------------------- external

    record WorkflowExecutionSignaled(long eventId, Instant eventTime, String signalName, JsonNode input)
            implements Event {
        public WorkflowExecutionSignaled {
            input = Payloads.orNull(input);
        }
    }

    record WorkflowExecutionCancelRequested(long eventId, Instant eventTime, String reason) implements Event {}

    // ------------------------------------------------------------------- marker

    /** Carries version markers and side effects: the escape hatch that makes non-determinism safe. */
    record MarkerRecorded(long eventId, Instant eventTime, String markerName, JsonNode details) implements Event {
        public MarkerRecorded {
            details = Payloads.orNull(details);
        }
    }
}
