package dev.dwe.server.history;

import dev.dwe.common.event.Event;
import java.util.List;
import java.util.UUID;

/**
 * One conditional append. {@code events} must have dense ids starting at
 * {@code expectedNextEventId}. {@code consumedTaskIds} are outbox rows deleted in the same
 * transaction (the task whose Started event is being appended). {@code newState} is null to leave
 * the run's state alone.
 */
public record AppendRequest(
        String workflowId,
        UUID runId,
        long expectedNextEventId,
        List<Event> events,
        List<NewTransferTask> newTasks,
        List<Long> consumedTaskIds,
        Integer newState) {}
