package dev.dwe.server.history;

import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a worker's commands into the events and outbox rows to append. Pure: it either returns the
 * whole batch or throws, so a rejected command can never leave a partial write (invariant 5).
 *
 * <p>Phase 1 checks that each command is legal in the run's state. Checking that a command agrees
 * with history (non-determinism) arrives with replay matching in Phase 2.
 */
public final class CommandApplier {

    /** {@code newState} is null when the run stays as it is. */
    public record Applied(List<Event> events, List<NewTransferTask> newTasks, Integer newState) {}

    private CommandApplier() {}

    public static Applied apply(List<Command> commands, ExecutionState run, long firstEventId, Instant now) {
        if (run.state() != ExecutionState.RUNNING) {
            throw new InvalidCommandException("run " + run.runId() + " is closed (state " + run.state() + ")");
        }
        List<Event> events = new ArrayList<>();
        List<NewTransferTask> tasks = new ArrayList<>();
        Integer newState = null;
        for (int i = 0; i < commands.size(); i++) {
            if (newState != null) {
                throw new InvalidCommandException("command " + i + " follows a command that closes the run");
            }
            long eventId = firstEventId + events.size();
            switch (commands.get(i)) {
                case Command.ScheduleActivityTask c -> {
                    if (c.activityType() == null || c.activityType().isBlank()) {
                        throw new InvalidCommandException("command " + i + ": activityType is required");
                    }
                    String queue = c.taskQueue() == null || c.taskQueue().isBlank() ? run.taskQueue() : c.taskQueue();
                    events.add(new Event.ActivityTaskScheduled(
                            eventId, now, c.activityType(), c.input(), c.retryPolicy(), c.timeouts(), queue));
                    tasks.add(new NewTransferTask(TransferTask.ACTIVITY, eventId, queue));
                }
                case Command.CompleteWorkflowExecution c -> {
                    events.add(new Event.WorkflowExecutionCompleted(eventId, now, c.result()));
                    newState = ExecutionState.COMPLETED;
                }
                case Command.FailWorkflowExecution c -> {
                    events.add(new Event.WorkflowExecutionFailed(eventId, now, c.failure()));
                    newState = ExecutionState.FAILED;
                }
                case Command.RequestCancelActivityTask c -> throw unsupported(i, c, 2);
                case Command.StartTimer c -> throw unsupported(i, c, 5);
                case Command.CancelTimer c -> throw unsupported(i, c, 5);
                case Command.RecordMarker c -> throw unsupported(i, c, 2);
                case Command.ContinueAsNewWorkflowExecution c -> throw unsupported(i, c, 5);
            }
        }
        return new Applied(events, tasks, newState);
    }

    private static InvalidCommandException unsupported(int index, Command command, int phase) {
        return new InvalidCommandException("command " + index + ": " + command.getClass().getSimpleName()
                + " is not supported until Phase " + phase);
    }
}
