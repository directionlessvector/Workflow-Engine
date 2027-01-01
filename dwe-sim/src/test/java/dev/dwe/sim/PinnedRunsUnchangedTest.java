package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.sim.plant.StaleAttemptAcceptedPlant;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * S4.1: the mid-run sampler was made incremental; a read-only change must not move anything a seed produces. The pinned
 * values were recorded from the code BEFORE the change (same seeds, same options) and must hold after it: a clean seed with
 * every fault, and the seed that fails under the planted stale-attempt bug.
 */
class PinnedRunsUnchangedTest {

    private static Driver.Verdict run(SimCluster.Options base, long seed, int workflows, Set<String> faults) {
        try (SimCluster cluster = SimCluster.start(base.withServers(2).withShards(3))) {
            return Driver.run(cluster, new Driver.Options(seed, workflows).withFaults(faults).withTrace());
        }
    }

    @Test
    void aCleanSeedWithEveryFaultIsUnchanged() {
        Driver.Verdict v = run(SimCluster.Options.of(3), 3, 200, Set.copyOf(Faults.ALL));
        assertThat(v.violations()).isEmpty();
        assertThat(v.fingerprint()).isEqualTo("b000baff5c9e3fcd02129149ce9c4e5bc84ad8e598e5d98e94859de00157c527");
        assertThat(v.traceHash()).isEqualTo("404d9eb3329a4b0b288ca522abcf2f186ede81034e852640d15bcae62286c053");
    }

    @Test
    void thePlantedSeedIsUnchanged() {
        Driver.Verdict v = run(SimCluster.Options.of(5).withBeanWrapper(new StaleAttemptAcceptedPlant()), 5, 10, Set.of("COMMIT_EXC", "DUP_TASK"));
        assertThat(v.violations().stream().map(Object::toString).toList()).containsExactly(
                "O1 workflow=wf-3 run=64938cc5-a8ce-5d80-fea6-c182aa3b81d9: activity 0 ended on attempt 2; planned attempt 3");
        assertThat(v.fingerprint()).isEqualTo("34d25a728d06cf43db60e08126557545e24c9d1bcad8a3942cba283cb0e9311d");
        assertThat(v.traceHash()).isEqualTo("822f409e1157ad0facbfaa9cd789058590a2ddd8e5b3d85fad18bf7f37e7ddc4");
    }
}
