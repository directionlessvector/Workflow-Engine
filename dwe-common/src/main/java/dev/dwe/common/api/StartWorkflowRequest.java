package dev.dwe.common.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;

/** {@code requestId} makes the start idempotent; {@code runTimeout} may be null. */
public record StartWorkflowRequest(
        String workflowId, String workflowType, String taskQueue, JsonNode input, String requestId, Duration runTimeout) {}
