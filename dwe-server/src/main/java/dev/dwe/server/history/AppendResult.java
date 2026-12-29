package dev.dwe.server.history;

import java.util.List;

/** {@code tasks} are the outbox rows this write committed, to push to matching after the commit. */
public record AppendResult(long nextEventId, List<TransferTask> tasks) {}
