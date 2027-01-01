package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * S3.3, the every-push smoke run: five fixed seeds x 300 workflows, faults on, 2 servers x 3 shards, every checker. Not a
 * search (the matrix and the long runs do that); it is the alarm that a change to the engine or the harness broke a
 * property the quiet seeds would not show.
 *
 * <p>Two of the five runs leave out the two faults that take a shard from a server (OWNER_DROP, STALE_CONTEXT). A takeover
 * rescans the shard's timers and so hides a lost timer; the bug {@code timer-rescan-disabled} is only visible when the
 * shard keeps its owner and a commit fails. The runs without takeover therefore keep COMMIT_EXC, and the test asserts it
 * was injected and the takeover faults were not (seed 17 also leaves out CLOCK_SKEW, see below).
 */
class SmokeRunTest {

    private static final int WORKFLOWS = 300;
    private static final Set<String> TAKEOVER = Set.of(Faults.OWNER_DROP, Faults.STALE_CONTEXT);
    private static final Set<String> NO_TAKEOVER = minus(Set.copyOf(Faults.ALL), TAKEOVER);

    private static Set<String> minus(Set<String> all, Set<String> drop) {
        Set<String> s = new HashSet<>(all);
        s.removeAll(drop);
        return s;
    }

    /** Also without CLOCK_SKEW: measured 2027-01-01, a skewed clock masks the lost timer too (plant timer-rescan-disabled, seeds 17-19 x 300: caught with COMMIT_EXC alone, with DUP_TASK, with PARTITION+WORKER_KILL; not caught with CLOCK_SKEW or with the full no-takeover set). */
    private static final Set<String> NO_TAKEOVER_NO_SKEW = minus(NO_TAKEOVER, Set.of(Faults.CLOCK_SKEW));

    private record Run(long seed, Set<String> faults) {}

    static final List<Run> RUNS = List.of(
            new Run(7, Set.copyOf(Faults.ALL)), new Run(11, Set.copyOf(Faults.ALL)), new Run(13, Set.copyOf(Faults.ALL)),
            new Run(17, NO_TAKEOVER_NO_SKEW), new Run(19, NO_TAKEOVER));

    @Test
    void fiveFixedSeedsWithFaultsOnHoldEveryInvariant() {
        StringBuilder report = new StringBuilder();
        for (Run r : RUNS) {
            try (SimCluster cluster = SimCluster.start(SimCluster.Options.of(r.seed()).withServers(2).withShards(3))) {
                Driver.Verdict v = Driver.run(cluster, new Driver.Options(r.seed(), WORKFLOWS).withFaults(r.faults()));
                report.append("seed ").append(r.seed()).append(": ").append(v.runs()).append(" runs, ").append(v.millis()).append(" ms, injected ").append(v.injected()).append('\n');
                assertThat(v.violations()).as("seed " + r.seed() + " violations").isEmpty();
                assertThat(v.quiescent()).as("seed " + r.seed() + " quiescent").isTrue();
                assertThat(v.runs()).as("seed " + r.seed() + " runs").isGreaterThanOrEqualTo(WORKFLOWS);
                assertThat(v.completed() + v.failed()).as("seed " + r.seed() + " every run closed").isEqualTo(v.runs());
                assertThat(v.completed()).as("seed " + r.seed() + " some workflows complete (a run that fails everything is not healthy)").isPositive();
                for (String kind : r.faults()) {
                    assertThat(v.injected().getOrDefault(kind, 0)).as("seed " + r.seed() + " " + kind + " injected").isPositive();
                }
                if (!r.faults().containsAll(TAKEOVER)) {
                    assertThat(v.injected().keySet()).as("seed " + r.seed() + " has no takeover").doesNotContainAnyElementsOf(TAKEOVER);
                }
            }
        }
        System.out.println("SMOKE\n" + report);
    }
}
