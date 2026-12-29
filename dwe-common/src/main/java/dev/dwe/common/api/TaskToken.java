package dev.dwe.common.api;

import java.util.UUID;

/** Opaque to workers: identifies the task being answered. Echoed back verbatim. */
public record TaskToken(int shardId, String workflowId, UUID runId, long scheduledEventId) {}
