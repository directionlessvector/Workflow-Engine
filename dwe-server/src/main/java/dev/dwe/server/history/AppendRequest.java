package dev.dwe.server.history;

import dev.dwe.common.event.Event;
import java.util.List;
import java.util.UUID;

/**
 * One conditional append. {@code events} must have dense ids starting at
 * {@code expectedNextEventId}. {@code consumedTaskIds} are outbox rows deleted in the same
 * transaction (the task whose Started event is being appended). {@code newState} is null to leave
 * the run's state alone. {@code extras} are the activity, timer and failure-count writes that
 * belong in the same transaction.
 */
public record AppendRequest(
        String workflowId,
        UUID runId,
        long expectedNextEventId,
        List<Event> events,
        List<NewTransferTask> newTasks,
        List<Long> consumedTaskIds,
        Integer newState,
        StateExtras extras) {

    public AppendRequest(
            String workflowId,
            UUID runId,
            long expectedNextEventId,
            List<Event> events,
            List<NewTransferTask> newTasks,
            List<Long> consumedTaskIds,
            Integer newState) {
        this(workflowId, runId, expectedNextEventId, events, newTasks, consumedTaskIds, newState, StateExtras.none());
    }
}
