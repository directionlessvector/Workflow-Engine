package dev.dwe.examples;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The seeded script of ChaosUnderCheckTest: which process gets which signal, in which order, with which pause. The seed
 * fixes the script and nothing else: what the processes do between the signals depends on the scheduler, so a run is NOT
 * reproducible from its seed, only the script is.
 *
 * <p>Rules: at least one server is running and un-frozen at every moment, and at least one worker is up; the script runs
 * until every kind of action has occurred (and at least {@code minSteps} steps), so no fault kind is ever missing from a run.
 */
final class ChaosScript {

    enum Kind { KILL_SERVER, FREEZE_SERVER, THAW_SERVER, RESTART_SERVER, KILL_WORKER, RESTART_WORKER }

    record Step(int index, long pauseBeforeMillis, Kind kind, int target) {
        @Override
        public String toString() {
            return "step " + index + " after " + pauseBeforeMillis + " ms: " + kind + " " + (kind.name().endsWith("WORKER") ? "worker " : "server ") + target;
        }
    }

    private enum S { UP, FROZEN, DEAD }

    static List<Step> generate(long seed, int servers, int workers, int minSteps) {
        Random r = new Random(seed);
        S[] server = new S[servers];
        java.util.Arrays.fill(server, S.UP);
        boolean[] workerUp = new boolean[workers];
        java.util.Arrays.fill(workerUp, true);
        java.util.EnumSet<Kind> seen = java.util.EnumSet.noneOf(Kind.class);
        List<Step> steps = new ArrayList<>();
        for (int i = 1; i <= 60 && (i <= minSteps || seen.size() < Kind.values().length); i++) {
            List<Step> options = new ArrayList<>();
            long pause = 500 + r.nextInt(1500); // short pauses keep the whole script well inside the anchor sleeps of ChaosUnderCheckTest
            for (int t = 0; t < servers; t++) {
                long others = 0;
                for (int o = 0; o < servers; o++) {
                    others += o != t && server[o] == S.UP ? 1 : 0;
                }
                if (server[t] == S.UP && others >= 1) {
                    options.add(new Step(i, pause, Kind.KILL_SERVER, t));
                    options.add(new Step(i, pause, Kind.FREEZE_SERVER, t));
                }
                if (server[t] == S.FROZEN) {
                    options.add(new Step(i, pause, Kind.THAW_SERVER, t));
                }
                if (server[t] == S.DEAD) {
                    options.add(new Step(i, pause, Kind.RESTART_SERVER, t));
                }
            }
            long workersUp = 0;
            for (boolean up : workerUp) {
                workersUp += up ? 1 : 0;
            }
            for (int w = 0; w < workers; w++) {
                if (workerUp[w] && workersUp >= 2) {
                    options.add(new Step(i, pause, Kind.KILL_WORKER, w));
                }
                if (!workerUp[w]) {
                    options.add(new Step(i, pause, Kind.RESTART_WORKER, w));
                }
            }
            // prefer a kind not yet seen, so the script covers every kind soon, but stay random among those
            List<Step> fresh = options.stream().filter(o -> !seen.contains(o.kind())).toList();
            List<Step> pool = !fresh.isEmpty() && r.nextInt(100) < 70 ? fresh : options;
            Step pick = pool.get(r.nextInt(pool.size()));
            steps.add(pick);
            seen.add(pick.kind());
            switch (pick.kind()) {
                case KILL_SERVER -> server[pick.target()] = S.DEAD;
                case FREEZE_SERVER -> server[pick.target()] = S.FROZEN;
                case THAW_SERVER, RESTART_SERVER -> server[pick.target()] = S.UP;
                case KILL_WORKER -> workerUp[pick.target()] = false;
                case RESTART_WORKER -> workerUp[pick.target()] = true;
            }
        }
        return List.copyOf(steps);
    }
}
