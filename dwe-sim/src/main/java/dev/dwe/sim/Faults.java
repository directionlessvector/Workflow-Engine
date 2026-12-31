package dev.dwe.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The faults of S2b and the record of which ones fired. A fault is chosen by the driver from the seed; this class holds the
 * parts that live inside the engine's seams (the commit-time one) and the list of what fired, which the driver copies into
 * its trace so a seed shows every fault it injected.
 */
public final class Faults {

    public static final String DUP_TASK = "DUP_TASK";
    public static final String COMMIT_EXC = "COMMIT_EXC";
    public static final String WORKER_KILL = "WORKER_KILL";
    public static final String PARTITION = "PARTITION";
    public static final String OWNER_DROP = "OWNER_DROP";
    public static final String STALE_CONTEXT = "STALE_CONTEXT";
    public static final List<String> ALL = List.of(DUP_TASK, COMMIT_EXC, WORKER_KILL, PARTITION, OWNER_DROP, STALE_CONTEXT);

    public record Fired(String kind, String detail) {}

    private final List<Fired> fired = new ArrayList<>();
    private boolean commitArmed;
    private int commitSkip;
    private final java.util.Map<java.util.UUID, java.util.Map<Long, java.util.Set<Integer>>> lost = new java.util.TreeMap<>();

    public static Set<String> parse(String spec) {
        if (spec == null || spec.isBlank() || spec.equals("none")) {
            return Set.of();
        }
        return spec.equals("all") ? Set.copyOf(ALL) : Set.of(spec.split(","));
    }

    public synchronized void record(String kind, String detail) {
        fired.add(new Fired(kind, detail));
    }

    /** Faults that fired since the last call, oldest first. */
    public synchronized List<Fired> drain() {
        List<Fired> out = List.copyOf(fired);
        fired.clear();
        return out;
    }

    /** The next committed store write is followed by an {@link InjectedFault}. */
    public synchronized void armCommitException() {
        armCommitException(0);
    }

    /** The store write after the next {@code skip} committed ones is followed by an {@link InjectedFault}. */
    public synchronized void armCommitException(int skip) {
        commitArmed = true;
        commitSkip = skip;
    }

    public synchronized void disarm() {
        commitArmed = false;
    }

    /** Called by the DataSource right after a store write's commit succeeded. */
    synchronized void afterStoreCommit(String what, java.util.UUID runId, dev.dwe.sim.check.WriteLog.ActivityStart started) throws InjectedFault {
        if (commitArmed && commitSkip > 0) {
            commitSkip--;
        } else if (commitArmed) {
            commitArmed = false;
            record(COMMIT_EXC, "exception after the commit of " + what
                    + (started == null ? "" : " (attempt " + started.attempt() + " of activity " + started.scheduledEventId() + " lost)"));
            if (started != null) { // the commit that started an activity attempt: the worker never learns of it, the attempt is lost
                recordLostAttempt(runId, started.scheduledEventId(), started.attempt());
            }
            throw new InjectedFault("injected: connection lost after commit of " + what);
        }
    }

    /** Attempts a fault made a worker lose in this run (O1 recomputes the plan for those activities). */
    public synchronized dev.dwe.sim.check.LostAttempts lostAttempts() {
        return new dev.dwe.sim.check.LostAttempts(lost);
    }

    /** A fault cost {@code attempt} of the activity {@code scheduledEventId} of run {@code runId}: the engine started it, the worker never answered. */
    public synchronized void recordLostAttempt(java.util.UUID runId, long scheduledEventId, int attempt) {
        lost.computeIfAbsent(runId, k -> new java.util.TreeMap<>()).computeIfAbsent(scheduledEventId, k -> new java.util.TreeSet<>()).add(attempt);
    }

    public synchronized void clear() {
        fired.clear();
        lost.clear();
        commitArmed = false;
    }
}
