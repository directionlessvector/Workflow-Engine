package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.Failure;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.ActivityFailure;
import dev.dwe.sdk.ActivityOptions;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The state of one replay. History feeds it task by task ({@link WorkflowReplayer}): resolutions
 * (activity outcomes, fired timers) become visible as rounds pass, and {@link #now()} is the time
 * of the current round's WorkflowTaskStarted. Each decision the code makes (activity, timer,
 * marker) takes the next ordinal, and the ordinal indexes the commands history already recorded.
 */
public final class WorkflowContext {

    static final String SIDE_EFFECT_MARKER = "SideEffect";

    private static final ThreadLocal<WorkflowContext> CURRENT = new ThreadLocal<>();

    /** An activity's recorded end: a result, or a failure to raise in workflow code. */
    private record Outcome(JsonNode result, ActivityFailure failure) {}

    private final UUID runId;
    private final JsonNode workflowInput;
    private final List<Event> recorded;
    private final Map<Long, Outcome> outcomes = new HashMap<>();
    private final Set<String> firedTimers = new HashSet<>();
    private final List<Command> roundCommands = new ArrayList<>();
    private Instant now;
    private int nextOrdinal;
    private int randomCalls;

    WorkflowContext(UUID runId, JsonNode workflowInput, List<Event> recordedCommandEvents) {
        this.runId = runId;
        this.workflowInput = workflowInput == null ? NullNode.instance : workflowInput;
        this.recorded = recordedCommandEvents;
    }

    /**
     * The state at the end of {@code history}: every recorded command is known and every outcome is
     * visible. {@link WorkflowReplayer} builds the same thing round by round; this is the one-shot
     * form, for driving workflow code directly.
     */
    public static WorkflowContext fromHistory(List<Event> history) {
        Event.WorkflowExecutionStarted started = null;
        List<Event> commandEvents = new ArrayList<>();
        Instant lastTaskStart = null;
        for (Event e : history) {
            if (e instanceof Event.WorkflowExecutionStarted s) {
                started = s;
            } else if (e instanceof Event.ActivityTaskScheduled || e instanceof Event.TimerStarted
                    || e instanceof Event.MarkerRecorded) {
                commandEvents.add(e);
            } else if (e instanceof Event.WorkflowTaskStarted w) {
                lastTaskStart = w.eventTime();
            }
        }
        if (started == null) {
            throw new IllegalArgumentException("history has no WorkflowExecutionStarted event");
        }
        WorkflowContext ctx = new WorkflowContext(new UUID(0, 0), started.input(), commandEvents);
        history.forEach(ctx::resolve);
        ctx.now = lastTaskStart;
        return ctx;
    }

    /** Binds {@code ctx} to the current (workflow) thread for the duration of {@code body}. */
    public static void runWith(WorkflowContext ctx, Runnable body) {
        CURRENT.set(ctx);
        try {
            body.run();
        } finally {
            CURRENT.remove();
        }
    }

    public static WorkflowContext current() {
        WorkflowContext ctx = CURRENT.get();
        if (ctx == null) {
            throw new IllegalStateException("not inside a workflow: this call is only valid in workflow code");
        }
        return ctx;
    }

    public JsonNode workflowInput() {
        return workflowInput;
    }

    /** Commands recorded in the current round so far, in the order the code produced them. */
    public List<Command> commands() {
        return roundCommands;
    }

    // ------------------------------------------------------------ driven by the replayer

    void beginRound(Instant roundTime) {
        this.now = roundTime;
        roundCommands.clear();
    }

    /** Makes an event's effect visible to the workflow: an activity ended, a timer fired. */
    void resolve(Event e) {
        if (e instanceof Event.ActivityTaskCompleted c) {
            outcomes.put(c.scheduledEventId(), new Outcome(c.result() == null ? NullNode.instance : c.result(), null));
        } else if (e instanceof Event.ActivityTaskFailed f) {
            outcomes.put(f.scheduledEventId(), new Outcome(null, new ActivityFailure(f.failure())));
        } else if (e instanceof Event.ActivityTaskTimedOut t) {
            outcomes.put(t.scheduledEventId(), new Outcome(null, new ActivityFailure(
                    new Failure("TimeoutFailure", t.timeoutType() + " timeout", ""))));
        } else if (e instanceof Event.TimerFired t) {
            firedTimers.add(t.timerId());
        }
    }

    void addCommand(Command command) {
        var co = DeterministicExecutor.current();
        if (co != null) {
            co.checkNotDestroyed(); // code in a finally or catch block is unwinding, not deciding
        }
        roundCommands.add(command);
    }

    void addCompletion(Command command) {
        roundCommands.add(command);
    }

    // ------------------------------------------------------------ workflow-visible

    public Instant now() {
        return now;
    }

    public UUID randomUuid() {
        return UUID.nameUUIDFromBytes((runId + ":uuid:" + randomCalls++).getBytes(StandardCharsets.UTF_8));
    }

    public Random newRandom() {
        long seed = UUID.nameUUIDFromBytes((runId + ":random:" + randomCalls++).getBytes(StandardCharsets.UTF_8))
                .getMostSignificantBits();
        return new Random(seed);
    }

    /**
     * Returns the activity's recorded result, or records the intent to run it and blocks. A call
     * is either answered from history or becomes a command, and in both cases never executes the
     * activity here: activities run in the activity worker, once, whatever the replay count.
     */
    <T> T executeActivity(String type, JsonNode input, ActivityOptions options, Type returnType) {
        int ordinal = nextOrdinal++;
        addCommand(new Command.ScheduleActivityTask(
                type, input, options.retryPolicy(), options.timeouts(), options.taskQueue()));
        while (true) {
            if (ordinal < recorded.size() && recorded.get(ordinal) instanceof Event.ActivityTaskScheduled s) {
                Outcome o = outcomes.get(s.eventId());
                if (o != null) {
                    if (o.failure() != null) {
                        throw o.failure();
                    }
                    return convert(o.result(), returnType);
                }
            }
            DeterministicExecutor.yieldNow(); // waits; a replay that is over destroys this thread here
        }
    }

    public void sleep(Duration duration) {
        int ordinal = nextOrdinal++;
        String timerId = "t" + ordinal;
        addCommand(new Command.StartTimer(timerId, duration));
        while (!(ordinal < recorded.size()
                && recorded.get(ordinal) instanceof Event.TimerStarted ts
                && firedTimers.contains(ts.timerId()))) {
            DeterministicExecutor.yieldNow();
        }
    }

    /**
     * Runs {@code supplier} once, the first time, and records its value as a marker. On every
     * replay the recorded value is returned and the supplier is not called.
     */
    public <T> T sideEffect(Class<T> type, Supplier<T> supplier) {
        int ordinal = nextOrdinal++;
        JsonNode value;
        if (ordinal < recorded.size()
                && recorded.get(ordinal) instanceof Event.MarkerRecorded m
                && SIDE_EFFECT_MARKER.equals(m.markerName())) {
            value = m.details() == null ? NullNode.instance : m.details();
        } else {
            value = DweJson.mapper().valueToTree(supplier.get());
        }
        addCommand(new Command.RecordMarker(SIDE_EFFECT_MARKER, value));
        return convert(value, type);
    }

    @SuppressWarnings("unchecked")
    private static <T> T convert(JsonNode node, Type type) {
        if (type == void.class || type == Void.class || node.isNull()) {
            return null;
        }
        return (T) DweJson.mapper().convertValue(node, DweJson.mapper().getTypeFactory().constructType(type));
    }
}
