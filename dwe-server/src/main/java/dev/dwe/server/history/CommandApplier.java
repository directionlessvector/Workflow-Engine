package dev.dwe.server.history;

import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.activity.RetryBackoff;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a worker's commands into the events and outbox rows to append. Pure: it either returns the
 * whole batch or throws, so a rejected command can never leave a partial write (invariant 5).
 *
 * <p>This is structural validation: is the command legal in the run's state and well formed. Whether a
 * command agrees with history (non-determinism) is decided by the SDK, the only party that holds the
 * workflow code, before the commands are ever sent (ADR-019).
 */
public final class CommandApplier {

    /** {@code newState} is null when the run stays as it is. */
    public record Applied(List<Event> events, List<NewTransferTask> newTasks, Integer newState, StateExtras extras) {}

    private CommandApplier() {}

    public static Applied apply(List<Command> commands, ExecutionState run, long firstEventId, Instant now) {
        return apply(commands, run, firstEventId, now, now);
    }

    /** {@code now} is the server's clock (timers are due at {@code now + delay}); {@code eventTime} is what the events record (ADR-030). */
    public static Applied apply(List<Command> commands, ExecutionState run, long firstEventId, Instant now, Instant eventTime) {
        if (run.state() != ExecutionState.RUNNING) {
            throw new InvalidCommandException("run " + run.runId() + " is closed (state " + run.state() + ")");
        }
        List<Event> events = new ArrayList<>();
        List<NewTransferTask> tasks = new ArrayList<>();
        List<NewActivity> activities = new ArrayList<>();
        List<NewTimer> timers = new ArrayList<>();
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
                    if (c.timeouts() == null || c.timeouts().startToClose() == null
                            || c.timeouts().startToClose().isZero() || c.timeouts().startToClose().isNegative()) {
                        throw new InvalidCommandException("command " + i
                                + ": startToClose is required (a positive duration), or a dead worker would strand the activity");
                    }
                    String queue = c.taskQueue() == null || c.taskQueue().isBlank() ? run.taskQueue() : c.taskQueue();
                    events.add(new Event.ActivityTaskScheduled(eventId, eventTime, c.activityType(), c.input(),
                            RetryBackoff.orDefault(c.retryPolicy()), c.timeouts(), queue));
                    tasks.add(new NewTransferTask(TransferTask.ACTIVITY, eventId, queue));
                    activities.add(new NewActivity(eventId));
                    if (c.timeouts().scheduleToStart() != null) {
                        timers.add(new NewTimer(TimerTask.ACTIVITY_SCHEDULE_TO_START, now.plus(c.timeouts().scheduleToStart()), eventId, 1));
                    }
                }
                case Command.StartTimer c -> {
                    if (c.timerId() == null || c.timerId().isBlank()) {
                        throw new InvalidCommandException("command " + i + ": timerId is required");
                    }
                    if (c.fireAfter() == null || c.fireAfter().isZero() || c.fireAfter().isNegative()) {
                        throw new InvalidCommandException("command " + i + ": fireAfter must be positive");
                    }
                    events.add(new Event.TimerStarted(eventId, eventTime, c.timerId(), c.fireAfter()));
                    timers.add(new NewTimer(TimerTask.USER_TIMER, now.plus(c.fireAfter()), eventId, 1));
                }
                case Command.RecordMarker c -> {
                    if (c.markerName() == null || c.markerName().isBlank()) {
                        throw new InvalidCommandException("command " + i + ": markerName is required");
                    }
                    events.add(new Event.MarkerRecorded(eventId, eventTime, c.markerName(), c.details()));
                }
                case Command.CompleteWorkflowExecution c -> {
                    events.add(new Event.WorkflowExecutionCompleted(eventId, eventTime, c.result()));
                    newState = ExecutionState.COMPLETED;
                }
                case Command.FailWorkflowExecution c -> {
                    events.add(new Event.WorkflowExecutionFailed(eventId, eventTime, c.failure()));
                    newState = ExecutionState.FAILED;
                }
                case Command.RequestCancelActivityTask c -> throw unsupported(i, c, 2);
                case Command.CancelTimer c -> throw unsupported(i, c, 5);
                case Command.ContinueAsNewWorkflowExecution c -> throw unsupported(i, c, 5);
            }
        }
        StateExtras extras = StateExtras.none()
                .withNewActivities(activities.toArray(new NewActivity[0]))
                .withNewTimers(timers.toArray(new NewTimer[0]));
        return new Applied(events, tasks, newState, extras);
    }

    private static InvalidCommandException unsupported(int index, Command command, int phase) {
        return new InvalidCommandException("command " + index + ": " + command.getClass().getSimpleName()
                + " is not supported until Phase " + phase);
    }
}
