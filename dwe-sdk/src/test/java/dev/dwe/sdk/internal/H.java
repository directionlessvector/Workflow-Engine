package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Builds a dense, valid history one event at a time, the way the server would have written it. */
public final class H {

    private static final Instant T = Instant.parse("2026-01-02T03:04:05Z");
    private static final RetryPolicy RETRY = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3);
    private static final ActivityTimeouts TIMEOUTS = new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60));

    private final List<Event> events = new ArrayList<>();

    public static JsonNode json(Object value) {
        return DweJson.mapper().valueToTree(value);
    }

    private long nextId() {
        return events.size() + 1;
    }

    public H started(String workflowType, String taskQueue, JsonNode input) {
        events.add(new Event.WorkflowExecutionStarted(nextId(), T, workflowType, taskQueue, input, null));
        return this;
    }

    public H workflowTaskScheduled() {
        events.add(new Event.WorkflowTaskScheduled(nextId(), T, "orders"));
        return this;
    }

    public H workflowTaskStarted() {
        events.add(new Event.WorkflowTaskStarted(nextId(), T, lastScheduledWorkflowTask(), "worker"));
        return this;
    }

    public H workflowTaskCompleted() {
        events.add(new Event.WorkflowTaskCompleted(nextId(), T, lastScheduledWorkflowTask()));
        return this;
    }

    /** @return the id of the event just added, for use with {@link #activityCompleted}. */
    public long activityScheduled(String type, JsonNode input) {
        long id = nextId();
        events.add(new Event.ActivityTaskScheduled(id, T, type, input, RETRY, TIMEOUTS, "orders"));
        return id;
    }

    public H activityStarted(long scheduledId) {
        events.add(new Event.ActivityTaskStarted(nextId(), T, scheduledId, 1, "worker"));
        return this;
    }

    public H activityCompleted(long scheduledId, JsonNode result) {
        events.add(new Event.ActivityTaskCompleted(nextId(), T, scheduledId, result));
        return this;
    }

    public List<Event> build() {
        return List.copyOf(events);
    }

    private long lastScheduledWorkflowTask() {
        for (int i = events.size() - 1; i >= 0; i--) {
            if (events.get(i) instanceof Event.WorkflowTaskScheduled s) {
                return s.eventId();
            }
        }
        throw new IllegalStateException("no WorkflowTaskScheduled yet");
    }
}
