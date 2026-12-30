package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.sdk.ActivityFailure;
import dev.dwe.sdk.ApplicationFailure;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Replays a workflow against its history, one workflow task at a time, and returns the commands it
 * wants beyond that history. Pure in the sense that matters: the same history always gives the same
 * commands, because the only inputs are the history and the code (invariant 1).
 *
 * <p>Each workflow task that completed is a round. Before a round, the effects history shows up to
 * its WorkflowTaskStarted become visible and the workflow's clock is set to that event's time
 * (invariant 7). The one coroutine is resumed, runs until it blocks or ends, and the commands it
 * produced are compared to the command events history recorded after that task's
 * WorkflowTaskCompleted. Any difference is a {@link NonDeterminismException} (invariant 5). The
 * last task has no completion yet; its commands are the result.
 */
public final class WorkflowReplayer {

    private static final System.Logger LOG = System.getLogger(WorkflowReplayer.class.getName());
    private static final AtomicInteger ABANDONED = new AtomicInteger();
    private static final UUID NO_RUN = new UUID(0, 0);

    private WorkflowReplayer() {}

    /** Workflow threads that ignored their destroy and are parked for good since this JVM started. */
    public static int abandonedThreads() {
        return ABANDONED.get();
    }

    public static List<Command> replay(WorkflowDefinition definition, List<Event> history) {
        return replay(definition, NO_RUN, history);
    }

    public static List<Command> replay(WorkflowDefinition definition, UUID runId, List<Event> history) {
        Event.WorkflowExecutionStarted started = null;
        for (Event e : history) {
            if (e instanceof Event.WorkflowExecutionStarted s) {
                started = s;
                break;
            }
        }
        if (started == null) {
            throw new IllegalArgumentException("history has no WorkflowExecutionStarted event");
        }
        List<Round> rounds = rounds(history);
        if (rounds.isEmpty()) {
            throw new IllegalArgumentException("history has no WorkflowTaskStarted event to replay");
        }

        List<Event> recorded = new ArrayList<>();
        for (Round r : rounds) {
            recorded.addAll(r.recordedCommands);
        }
        WorkflowContext ctx = new WorkflowContext(runId, started.input(), List.copyOf(recorded));
        AtomicReference<JsonNode> result = new AtomicReference<>();
        var coroutine = DeterministicExecutor.spawn(definition.name(), () -> WorkflowContext.runWith(
                ctx, () -> result.set(definition.invoke(ctx.workflowInput()))));
        try {
            List<Command> last = List.of();
            int applied = 0;
            for (int i = 0; i < rounds.size(); i++) {
                Round round = rounds.get(i);
                boolean isLast = i == rounds.size() - 1;
                if (coroutine.isDone()) {
                    throw new NonDeterminismException("workflow task " + round.startedEventId
                            + " exists in history but the workflow had already finished");
                }
                for (; applied < round.startedIndex; applied++) {
                    ctx.resolve(history.get(applied));
                }
                ctx.beginRound(round.time);
                coroutine.resume();
                if (coroutine.isDone()) {
                    Throwable failure = coroutine.failure();
                    if (failure instanceof ActivityFailure af) {
                        ctx.addCompletion(new Command.FailWorkflowExecution(af.failure()));
                    } else if (failure instanceof ApplicationFailure app) {
                        ctx.addCompletion(new Command.FailWorkflowExecution(app.toFailure()));
                    } else if (failure != null) {
                        throw new WorkflowCodeException(failure);
                    } else {
                        ctx.addCompletion(new Command.CompleteWorkflowExecution(result.get()));
                    }
                }
                List<Command> produced = List.copyOf(ctx.commands());
                if (isLast) {
                    last = produced;
                } else {
                    compare(round, produced);
                }
            }
            return last;
        } finally {
            coroutine.destroy(); // a blocked workflow thread must not outlive its replay
            if (coroutine.isAbandoned()) {
                int leaked = ABANDONED.incrementAndGet();
                LOG.log(System.Logger.Level.WARNING, "workflow " + definition.name()
                        + " swallowed the end of its replay (catch of Throwable around a blocking call?); its thread is"
                        + " parked and leaked. Leaked so far: " + leaked);
            }
        }
    }

    // ------------------------------------------------------------------ rounds

    /** One workflow task the worker saw: when it started and what history recorded as its commands. */
    private record Round(int startedIndex, long startedEventId, java.time.Instant time, List<Event> recordedCommands) {}

    /**
     * A workflow task is a round if it completed (its commands are in history) or is the last one
     * (its commands are what to return). A task that failed or timed out never recorded anything.
     */
    private static List<Round> rounds(List<Event> history) {
        int lastStarted = -1;
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i) instanceof Event.WorkflowTaskStarted) {
                lastStarted = i;
            }
        }
        List<Round> rounds = new ArrayList<>();
        for (int i = 0; i < history.size(); i++) {
            if (!(history.get(i) instanceof Event.WorkflowTaskStarted ws)) {
                continue;
            }
            int completedAt = -1;
            for (int j = i + 1; j < history.size(); j++) {
                if (history.get(j) instanceof Event.WorkflowTaskCompleted c && c.scheduledEventId() == ws.scheduledEventId()) {
                    completedAt = j;
                    break;
                }
            }
            if (completedAt >= 0) {
                List<Event> cmds = new ArrayList<>();
                for (int j = completedAt + 1; j < history.size() && isCommandEvent(history.get(j)); j++) {
                    cmds.add(history.get(j));
                }
                rounds.add(new Round(i, ws.eventId(), ws.eventTime(), cmds));
            } else if (i == lastStarted) {
                rounds.add(new Round(i, ws.eventId(), ws.eventTime(), List.of()));
            }
        }
        return rounds;
    }

    private static boolean isCommandEvent(Event e) {
        return e instanceof Event.ActivityTaskScheduled
                || e instanceof Event.TimerStarted
                || e instanceof Event.MarkerRecorded
                || e instanceof Event.WorkflowExecutionCompleted
                || e instanceof Event.WorkflowExecutionFailed;
    }

    // ------------------------------------------------------- non-determinism check

    private static void compare(Round round, List<Command> produced) {
        List<Event> recorded = round.recordedCommands;
        for (int i = 0; i < Math.max(produced.size(), recorded.size()); i++) {
            if (i >= produced.size()) {
                throw mismatch(round, i, "nothing", describe(recorded.get(i)));
            }
            if (i >= recorded.size()) {
                throw mismatch(round, i, describe(produced.get(i)), "nothing");
            }
            if (!matches(produced.get(i), recorded.get(i))) {
                throw mismatch(round, i, describe(produced.get(i)), describe(recorded.get(i)));
            }
        }
    }

    private static NonDeterminismException mismatch(Round round, int index, String code, String history) {
        return new NonDeterminismException("non-deterministic workflow: in the task started at event "
                + round.startedEventId + ", command " + index + " is " + code + " but history recorded " + history);
    }

    private static boolean matches(Command c, Event e) {
        return switch (c) {
            case Command.ScheduleActivityTask s -> e instanceof Event.ActivityTaskScheduled a
                    && s.activityType().equals(a.activityType())
                    && JsonValues.equalByValue(s.input(), a.input());
            case Command.StartTimer t -> e instanceof Event.TimerStarted ts
                    && t.timerId().equals(ts.timerId())
                    && t.fireAfter().equals(ts.fireAfter());
            case Command.RecordMarker m -> e instanceof Event.MarkerRecorded mr
                    && m.markerName().equals(mr.markerName())
                    && JsonValues.equalByValue(m.details(), mr.details());
            case Command.CompleteWorkflowExecution done -> e instanceof Event.WorkflowExecutionCompleted wc
                    && JsonValues.equalByValue(done.result(), wc.result());
            case Command.FailWorkflowExecution fail -> e instanceof Event.WorkflowExecutionFailed wf
                    && java.util.Objects.equals(fail.failure().type(), wf.failure().type())
                    && java.util.Objects.equals(fail.failure().message(), wf.failure().message());
            default -> false;
        };
    }

    private static String describe(Command c) {
        return switch (c) {
            case Command.ScheduleActivityTask s -> "activity '" + s.activityType() + "' with input " + s.input();
            case Command.StartTimer t -> "timer " + t.timerId() + " for " + t.fireAfter();
            case Command.RecordMarker m -> "marker '" + m.markerName() + "'";
            case Command.CompleteWorkflowExecution done -> "workflow completion";
            case Command.FailWorkflowExecution f -> "workflow failure " + f.failure().type() + ": " + f.failure().message();
            default -> c.getClass().getSimpleName();
        };
    }

    private static String describe(Event e) {
        return switch (e) {
            case Event.ActivityTaskScheduled a -> "activity '" + a.activityType() + "' with input " + a.input();
            case Event.TimerStarted t -> "timer " + t.timerId() + " for " + t.fireAfter();
            case Event.MarkerRecorded m -> "marker '" + m.markerName() + "'";
            case Event.WorkflowExecutionCompleted c -> "workflow completion";
            case Event.WorkflowExecutionFailed f -> "workflow failure " + f.failure().type() + ": " + f.failure().message();
            default -> e.getClass().getSimpleName();
        };
    }
}
