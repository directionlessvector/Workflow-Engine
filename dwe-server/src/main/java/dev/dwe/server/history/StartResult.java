package dev.dwe.server.history;

import java.util.List;
import java.util.UUID;

/**
 * {@code started} is false when the request id was seen before: the existing run is returned and
 * {@code tasks} is empty. {@code tasks} are the outbox rows this write committed, to be pushed to
 * matching only after the commit.
 */
public record StartResult(UUID runId, boolean started, List<TransferTask> tasks) {}
