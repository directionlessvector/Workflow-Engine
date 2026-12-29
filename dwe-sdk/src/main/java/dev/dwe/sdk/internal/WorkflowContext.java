package dev.dwe.sdk.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.ActivityOptions;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The state of one replay: what history says has happened, and the commands the workflow code
 * asks for beyond it. Activity calls are matched to history by the order the code makes them.
 */
public final class WorkflowContext {

    private static final ThreadLocal<WorkflowContext> CURRENT = new ThreadLocal<>();

    private final JsonNode workflowInput;
    private final List<Event.ActivityTaskScheduled> scheduled = new ArrayList<>();
    private final Map<Long, JsonNode> completed = new HashMap<>();
    private final List<Command> commands = new ArrayList<>();
    private int nextActivityOrdinal;

    private WorkflowContext(JsonNode workflowInput) {
        this.workflowInput = workflowInput;
    }

    public static WorkflowContext fromHistory(List<Event> history) {
        JsonNode input = null;
        boolean started = false;
        WorkflowContext ctx = null;
        for (Event e : history) {
            if (e instanceof Event.WorkflowExecutionStarted s) {
                input = s.input();
                started = true;
            }
        }
        if (!started) {
            throw new IllegalArgumentException("history has no WorkflowExecutionStarted event");
        }
        ctx = new WorkflowContext(input == null ? NullNode.instance : input);
        for (Event e : history) {
            if (e instanceof Event.ActivityTaskScheduled s) {
                ctx.scheduled.add(s);
            } else if (e instanceof Event.ActivityTaskCompleted c) {
                ctx.completed.put(c.scheduledEventId(), c.result() == null ? NullNode.instance : c.result());
            }
        }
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

    /** Commands recorded so far, in the order the code produced them. */
    public List<Command> commands() {
        return commands;
    }

    void addCommand(Command command) {
        commands.add(command);
    }

    /**
     * Returns the activity's recorded result, or records the intent to run it and blocks. A call
     * is either answered from history or becomes a command, and in both cases never executes the
     * activity here: activities run in the activity worker, once, whatever the replay count.
     */
    <T> T executeActivity(String type, JsonNode input, ActivityOptions options, Type returnType) {
        int ordinal = nextActivityOrdinal++;
        if (ordinal < scheduled.size()) {
            JsonNode result = completed.get(scheduled.get(ordinal).eventId());
            if (result != null) {
                return convert(result, returnType);
            }
        } else {
            commands.add(new Command.ScheduleActivityTask(
                    type, input, options.retryPolicy(), options.timeouts(), options.taskQueue()));
        }
        while (true) {
            DeterministicExecutor.yieldNow(); // waits; a replay that is over destroys this thread here
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T convert(JsonNode node, Type type) {
        if (type == void.class || type == Void.class || node.isNull()) {
            return null;
        }
        return (T) DweJson.mapper().convertValue(node, DweJson.mapper().getTypeFactory().constructType(type));
    }
}
