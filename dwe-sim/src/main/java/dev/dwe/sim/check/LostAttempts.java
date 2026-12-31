package dev.dwe.sim.check;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Attempts of an activity that a fault made the worker lose: the engine started the attempt (the commit applied) but the
 * worker never ran it or its answer never arrived, so the attempt ends by START_TO_CLOSE and counts. Recorded by the
 * fault layer at the moment of the fault (run id, the activity's scheduled event id, the attempt number; a workflow id can run twice and event ids repeat, so the run id is the key), never
 * derived from history. O1 uses it to recompute what the plan predicts for that activity, exactly.
 */
public final class LostAttempts {

    private final Map<UUID, Map<Long, Set<Integer>>> byWorkflow;

    public LostAttempts(Map<UUID, Map<Long, Set<Integer>>> byWorkflow) {
        Map<UUID, Map<Long, Set<Integer>>> copy = new TreeMap<>();
        byWorkflow.forEach((wf, m) -> {
            Map<Long, Set<Integer>> inner = new TreeMap<>();
            m.forEach((id, attempts) -> inner.put(id, new TreeSet<>(attempts)));
            copy.put(wf, inner);
        });
        this.byWorkflow = copy;
    }

    public static LostAttempts none() {
        return new LostAttempts(Map.of());
    }

    public static LostAttempts of(UUID runId, long scheduledEventId, Integer... attempts) {
        return new LostAttempts(Map.of(runId, Map.of(scheduledEventId, Set.of(attempts))));
    }

    public Map<Long, Set<Integer>> of(UUID runId) {
        return byWorkflow.getOrDefault(runId, Map.of());
    }

    public boolean isEmpty() {
        return byWorkflow.isEmpty();
    }

    @Override
    public String toString() {
        return byWorkflow.toString();
    }
}
