package dev.dwe.server.service;

import dev.dwe.common.event.Event;
import dev.dwe.server.history.ExecutionState;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.NewTransferTask;
import dev.dwe.server.history.TransferTask;
import java.time.Instant;
import java.util.List;

/**
 * One pending workflow task per run (ADR-021). An event that wakes the workflow adds a task only if none
 * is pending; otherwise it is just appended and the pending task's completion schedules the next one.
 * The pending check is read before the append; the append's next_event_id condition makes it safe, since
 * a task completing in between moves next_event_id and the caller reloads.
 */
final class WorkflowTaskScheduling {

    private WorkflowTaskScheduling() {}

    /** Appends a WorkflowTaskScheduled event and its outbox row to the lists unless a task is pending. */
    static void scheduleUnlessPending(
            HistoryStore history, ExecutionState state, Instant now, long firstEventId, List<Event> events, List<NewTransferTask> tasks) {
        if (history.workflowTaskStatus(state.shardId(), state.workflowId(), state.runId()).pending()) {
            return;
        }
        long id = firstEventId + events.size();
        events.add(new Event.WorkflowTaskScheduled(id, now, state.taskQueue()));
        tasks.add(new NewTransferTask(TransferTask.WORKFLOW, id, state.taskQueue()));
    }
}
