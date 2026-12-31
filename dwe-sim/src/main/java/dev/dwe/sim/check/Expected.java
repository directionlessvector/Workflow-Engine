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
    public record ActivityRun(int step, int attempts, List<Boolean> accepts) {

        /** Without a model of each attempt: a fault that loses an attempt cannot be predicted for this activity. */
        public ActivityRun(int step, int attempts) {
            this(step, attempts, null);
        }

        // Identity is the step and the attempt it ends on; {@code accepts} is the model used to recompute it under losses.
        @Override
        public boolean equals(Object o) {
            return o instanceof ActivityRun r && r.step == step && r.attempts == attempts;
        }

        @Override
        public int hashCode() {
            return 31 * step + attempts;
        }
    }

    /**
     * The same plan when the given attempts were lost (step -> attempt numbers). Each activity is replayed: attempts run
     * 1..max in order, a lost one is skipped (it only costs its number), and the activity ends on the first attempt whose
     * answer is accepted, or on the last attempt (policy exhausted). The workflow then fails at the first exhausted
     * activity and nothing after it runs. Exact, not a bound.
     */
    public Expected underLosses(java.util.Map<Integer, java.util.Set<Integer>> lostByStep) {
        List<ActivityRun> ran = new java.util.ArrayList<>();
        for (ActivityRun a : activities) {
            java.util.Set<Integer> lost = lostByStep.getOrDefault(a.step(), java.util.Set.of());
            if (lost.isEmpty() || a.accepts() == null) {
                ran.add(a);
                if (!completes && a == activities.get(activities.size() - 1)) {
                    break;
                }
                continue;
            }
            int max = a.accepts().size();
            int end = -1;
            for (int k = 1; k <= max && end < 0; k++) {
                if (!lost.contains(k) && a.accepts().get(k - 1)) {
                    end = k;
                }
            }
            if (end < 0) { // exhausted: it ends on its last attempt and the workflow fails there
                ran.add(new ActivityRun(a.step(), max, a.accepts()));
                return failed(ran);
            }
            ran.add(new ActivityRun(a.step(), end, a.accepts()));
        }
        return new Expected(completes, result, ran);
    }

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
