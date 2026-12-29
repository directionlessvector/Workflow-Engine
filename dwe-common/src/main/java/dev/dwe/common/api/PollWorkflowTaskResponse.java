package dev.dwe.common.api;

import dev.dwe.common.event.Event;
import java.util.List;

public record PollWorkflowTaskResponse(TaskToken taskToken, String workflowType, List<Event> history) {}
