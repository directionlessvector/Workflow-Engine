package dev.dwe.common.api;

import java.util.UUID;

/** {@code started} is false when the request id was seen before and the existing run is returned. */
public record StartWorkflowResponse(UUID runId, boolean started) {}
