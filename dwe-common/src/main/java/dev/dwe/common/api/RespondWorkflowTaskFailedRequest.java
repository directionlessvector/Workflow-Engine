package dev.dwe.common.api;

import dev.dwe.common.Failure;

public record RespondWorkflowTaskFailedRequest(TaskToken taskToken, Failure failure) {}
