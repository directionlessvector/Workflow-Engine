package dev.dwe.sim.check;

import java.util.List;

/**
 * What a workflow's seeded plan predicts: completes with this result, or fails; and which activity steps run, with how
 * many attempts each. Computed from the seed alone, never from history.
 *
 * <p>{@code activities} lists every activity step the plan says will be scheduled, in order. A step that is not in the
 * list must have no {@code ActivityTaskScheduled} (the steps after the one that fails the workflow).
 */
public record Expected(boolean completes, String result, List<ActivityRun> activities) {

    /** Activity step {@code step} (its index in the plan) ends on its {@code attempts}-th attempt: the first OK one, or the policy's last. */
    public record ActivityRun(int step, int attempts) {}

    public Expected {
        activities = List.copyOf(activities);
    }

    public static Expected completed(String result) {
        return new Expected(true, result, List.of());
    }

    public static Expected completed(String result, List<ActivityRun> activities) {
        return new Expected(true, result, activities);
    }

    public static Expected failed() {
        return new Expected(false, null, List.of());
    }

    public static Expected failed(List<ActivityRun> activities) {
        return new Expected(false, null, activities);
    }

    @Override
    public String toString() {
        return (completes ? "COMPLETED with \"" + result + "\"" : "FAILED") + " activities=" + activities;
    }
}
