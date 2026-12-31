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
    private final java.util.Set<String> hit = new java.util.TreeSet<>();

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
    synchronized void afterStoreCommit(String what, String workflowId) throws InjectedFault {
        if (commitArmed && commitSkip > 0) {
            commitSkip--;
        } else if (commitArmed) {
            commitArmed = false;
            record(COMMIT_EXC, "exception after the commit of " + what);
            hit.add(workflowId);
            throw new InjectedFault("injected: connection lost after commit of " + what);
        }
    }

    /** Workflows a commit-then-exception landed on in this run: their outcome is checked against a bound (O1). */
    public synchronized Set<String> hitWorkflows() {
        return Set.copyOf(hit);
    }

    public synchronized void clear() {
        fired.clear();
        hit.clear();
        commitArmed = false;
    }
}
