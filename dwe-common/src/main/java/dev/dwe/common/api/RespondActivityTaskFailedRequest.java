package dev.dwe.common.api;

import dev.dwe.common.Failure;

public record RespondActivityTaskFailedRequest(TaskToken taskToken, Failure failure) {}
