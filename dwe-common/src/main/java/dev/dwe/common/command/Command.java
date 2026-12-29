package dev.dwe.common.command;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.Failure;
import dev.dwe.common.Payloads;
import dev.dwe.common.RetryPolicy;
import java.time.Duration;

/**
 * What a worker returns after replaying a workflow task. The server validates each command against
 * history and only then appends the corresponding event; a mismatch fails the task and appends
 * nothing (invariant 5).
 *
 * <p>JSON {@code type} names are explicit strings, never class names.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Command.ScheduleActivityTask.class, name = "ScheduleActivityTask"),
    @JsonSubTypes.Type(value = Command.RequestCancelActivityTask.class, name = "RequestCancelActivityTask"),
    @JsonSubTypes.Type(value = Command.StartTimer.class, name = "StartTimer"),
    @JsonSubTypes.Type(value = Command.CancelTimer.class, name = "CancelTimer"),
    @JsonSubTypes.Type(value = Command.RecordMarker.class, name = "RecordMarker"),
    @JsonSubTypes.Type(value = Command.CompleteWorkflowExecution.class, name = "CompleteWorkflowExecution"),
    @JsonSubTypes.Type(value = Command.FailWorkflowExecution.class, name = "FailWorkflowExecution"),
    @JsonSubTypes.Type(
            value = Command.ContinueAsNewWorkflowExecution.class,
            name = "ContinueAsNewWorkflowExecution")
})
public sealed interface Command {

    record ScheduleActivityTask(
            String activityType, JsonNode input, RetryPolicy retryPolicy, ActivityTimeouts timeouts, String taskQueue)
            implements Command {
        public ScheduleActivityTask {
            input = Payloads.orNull(input);
        }
    }

    record RequestCancelActivityTask(long scheduledEventId) implements Command {}

    record StartTimer(String timerId, Duration fireAfter) implements Command {}

    record CancelTimer(String timerId) implements Command {}

    record RecordMarker(String markerName, JsonNode details) implements Command {
        public RecordMarker {
            details = Payloads.orNull(details);
        }
    }

    record CompleteWorkflowExecution(JsonNode result) implements Command {
        public CompleteWorkflowExecution {
            result = Payloads.orNull(result);
        }
    }

    record FailWorkflowExecution(Failure failure) implements Command {}

    /** Carries no run id: the server assigns the next run's id (ADR-012). */
    record ContinueAsNewWorkflowExecution(JsonNode input) implements Command {
        public ContinueAsNewWorkflowExecution {
            input = Payloads.orNull(input);
        }
    }
}
