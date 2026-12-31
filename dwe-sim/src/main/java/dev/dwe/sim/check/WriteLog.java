package dev.dwe.sim.check;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Every history-store write that COMMITTED, in commit order, with the range id its writer held. A write is announced
 * with {@link #begin} when the store is called and enters the log only when the connection's commit succeeds
 * ({@link #committed}); a rollback, a refusal or an exception before the commit leaves nothing behind.
 */
public final class WriteLog {

    /** {@code firstEventId}/{@code lastEventId} are -1 for a write that appends no event (a state change). */
    public record Write(long order, String kind, int shardId, long rangeId, String workflowId, UUID runId, long firstEventId, long lastEventId) {}

    private final List<Write> writes = new ArrayList<>();
    /** The write in flight starts this attempt of this activity (a poll's commit). Kept beside the write, not in it. */
    public record ActivityStart(long scheduledEventId, int attempt) {}

    private final ThreadLocal<Write> pending = new ThreadLocal<>();
    private final ThreadLocal<ActivityStart> starting = new ThreadLocal<>();
    private long order;

    public void begin(String kind, int shardId, long rangeId, String workflowId, UUID runId, long firstEventId, long lastEventId) {
        pending.set(new Write(0, kind, shardId, rangeId, workflowId, runId, firstEventId, lastEventId));
    }

    /** The store call is over, whatever its outcome. */
    public void end() {
        pending.remove();
        starting.remove();
    }

    /** The connection's commit just succeeded: the pending write, if any, is now durable. Returns it, or null if no store write was pending. */
    public synchronized Write committed() {
        Write w = pending.get();
        if (w == null) {
            return null;
        }
        Write logged = new Write(++order, w.kind(), w.shardId(), w.rangeId(), w.workflowId(), w.runId(), w.firstEventId(), w.lastEventId());
        writes.add(logged);
        pending.remove();
        return logged;
    }

    /** The write now in flight starts an activity attempt. */
    public void noteActivityStart(long scheduledEventId, int attempt) {
        starting.set(new ActivityStart(scheduledEventId, attempt));
    }

    /** The activity attempt the write that just committed started, or null. */
    public ActivityStart activityStart() {
        return starting.get();
    }

    public synchronized List<Write> writes() {
        return List.copyOf(writes);
    }

    public synchronized void clear() {
        writes.clear();
        order = 0;
        pending.remove();
    }
}
