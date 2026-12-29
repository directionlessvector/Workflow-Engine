package dev.dwe.common.api;

import com.fasterxml.jackson.databind.JsonNode;

/** {@code idempotencyKey} is identical across every attempt of one activity; {@code attempt} starts at 1. */
public record PollActivityTaskResponse(
        TaskToken taskToken, String activityType, JsonNode input, String idempotencyKey, int attempt) {}
