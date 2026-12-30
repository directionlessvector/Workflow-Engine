package dev.dwe.server.history;

import java.util.List;

/** What a {@link StateChange} committed that has to be pushed to the in-memory processors. */
public record ChangeResult(List<TransferTask> tasks, List<TimerTask> timers) {}
