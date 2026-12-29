package dev.dwe.common.api;

import com.fasterxml.jackson.databind.JsonNode;

public record RespondActivityTaskCompletedRequest(TaskToken taskToken, JsonNode result) {}
