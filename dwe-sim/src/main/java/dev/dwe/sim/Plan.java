package dev.dwe.sim;

import dev.dwe.sim.check.Expected;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One workflow's seeded plan: its steps, and for every activity how each attempt behaves. The expected outcome is
 * computed from the plan alone, never from history, so a bug that loses work cannot also move the prediction.
 */
public record Plan(List<Step> steps) {

    public enum Behavior { OK, FAIL, HANG }

    public record Step(boolean sleep, int seconds, int maxAttempts, int startToCloseSeconds, List<Behavior> behaviors) {}

    public static Plan generate(Random r) {
        int n = 1 + r.nextInt(4);
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (r.nextInt(100) < 25) {
                steps.add(new Step(true, 1 + r.nextInt(5), 0, 0, List.of()));
                continue;
            }
            int attempts = 1 + r.nextInt(3);
            List<Behavior> behaviors = new ArrayList<>();
            for (int a = 0; a < attempts; a++) {
                int x = r.nextInt(100);
                behaviors.add(x < 60 ? Behavior.OK : x < 85 ? Behavior.FAIL : Behavior.HANG);
            }
            steps.add(new Step(false, 0, attempts, 10, behaviors));
        }
        return new Plan(steps);
    }

    public SimInput input() {
        return new SimInput(steps.stream()
                .map(s -> new SimInput.StepSpec(s.sleep(), s.seconds(), s.maxAttempts(), s.startToCloseSeconds()))
                .toList());
    }

    /** The behaviour of attempt {@code attempt} (1-based) of activity step {@code index}. */
    public Behavior behavior(int index, int attempt) {
        List<Behavior> b = steps.get(index).behaviors();
        return attempt <= b.size() ? b.get(attempt - 1) : Behavior.OK;
    }

    /** Completes iff every activity step has an OK attempt within its policy; each activity ends on its first OK attempt, or its last. Steps after a failing one never run. */
    public Expected expected() {
        List<String> results = new ArrayList<>();
        List<Expected.ActivityRun> ran = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            Step s = steps.get(i);
            if (s.sleep()) {
                continue;
            }
            int firstOk = s.behaviors().indexOf(Behavior.OK);
            if (firstOk < 0) {
                ran.add(new Expected.ActivityRun(i, s.maxAttempts()));
                return Expected.failed(ran); // every attempt fails or hangs: the policy is exhausted, and nothing after runs
            }
            ran.add(new Expected.ActivityRun(i, firstOk + 1));
            results.add("r" + i);
        }
        return Expected.completed(String.join(",", results), ran);
    }
}
