package dev.dwe.server.history;

import java.util.List;

/**
 * {@code tasks} and {@code timers} are the outbox and timer rows this write committed, to push to
 * matching and to the timer processor after the commit.
 */
public record AppendResult(long nextEventId, List<TransferTask> tasks, List<TimerTask> timers) {

    public AppendResult(long nextEventId, List<TransferTask> tasks) {
        this(nextEventId, tasks, List.of());
    }
}
