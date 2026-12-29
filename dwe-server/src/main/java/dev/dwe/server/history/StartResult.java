package dev.dwe.server.history;

import java.util.UUID;

/** {@code started} is false when the request id was seen before: the existing run is returned. */
public record StartResult(UUID runId, boolean started) {}
