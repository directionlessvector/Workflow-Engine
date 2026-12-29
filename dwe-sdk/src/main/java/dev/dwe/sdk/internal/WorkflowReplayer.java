package dev.dwe.sdk.internal;

import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Replays a workflow from the top against its history and returns the commands it wants beyond
 * that history. Pure in the sense that matters: the same history always gives the same commands,
 * because the only inputs are the history and the code (invariant 1).
 */
public final class WorkflowReplayer {

    private WorkflowReplayer() {}

    public static List<Command> replay(WorkflowDefinition definition, List<Event> history) {
        WorkflowContext ctx = WorkflowContext.fromHistory(history);
        AtomicReference<com.fasterxml.jackson.databind.JsonNode> result = new AtomicReference<>();
        var coroutine = DeterministicExecutor.spawn(definition.name(), () -> WorkflowContext.runWith(
                ctx, () -> result.set(definition.invoke(ctx.workflowInput()))));
        try {
            coroutine.resume();
            if (coroutine.isDone()) {
                if (coroutine.failure() != null) {
                    throw new WorkflowCodeException(coroutine.failure());
                }
                List<Command> commands = new ArrayList<>(ctx.commands());
                commands.add(new Command.CompleteWorkflowExecution(result.get()));
                return commands;
            }
            return List.copyOf(ctx.commands());
        } finally {
            coroutine.destroy(); // a blocked workflow thread must not outlive its replay
        }
    }
}
