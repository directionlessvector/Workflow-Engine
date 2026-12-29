package dev.dwe.common.api;

import dev.dwe.common.command.Command;
import java.util.List;

public record RespondWorkflowTaskCompletedRequest(TaskToken taskToken, List<Command> commands) {}
