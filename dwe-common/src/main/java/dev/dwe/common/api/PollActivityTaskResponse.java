package dev.dwe.common.api;

import com.fasterxml.jackson.databind.JsonNode;

public record PollActivityTaskResponse(TaskToken taskToken, String activityType, JsonNode input) {}
