package dev.dwe.common.api;

import java.util.UUID;

/**
 * Opaque to workers: identifies the task being answered. Echoed back verbatim. {@code attempt} is
 * the activity attempt the token was issued for (always 1 for the first; 0 on workflow tasks), so a
 * late report from an earlier attempt can be refused.
 */
public record TaskToken(int shardId, String workflowId, UUID runId, long scheduledEventId, int attempt) {}
