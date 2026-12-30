package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** ADR-028 for the driver: one seed gives one fingerprint and one operation trace, on a fresh or a reset cluster. */
class DriverSeedTest {

    @Test
    void theSameSeedTwiceGivesTheSameFingerprintAndTrace() {
        for (long seed = 1; seed <= 3; seed++) {
            var cluster = FaultFreeRunTest.clusterFor(seed);
            var a = Driver.run(cluster, new Driver.Options(seed, 60));
            var b = Driver.run(cluster, new Driver.Options(seed, 60));

            assertThat(b.fingerprint()).as("seed %d", seed).isEqualTo(a.fingerprint());
            assertThat(b.traceHash()).as("seed %d", seed).isEqualTo(a.traceHash());
        }
    }

    @Test
    void aResetClusterBehavesLikeAFreshOne() {
        var reused = Driver.run(FaultFreeRunTest.clusterFor(2), new Driver.Options(2, 60));
        try (SimCluster fresh = SimCluster.start(SimCluster.Options.of(2).withServers(3).withShards(4))) {
            var v = Driver.run(fresh, new Driver.Options(2, 60));

            assertThat(v.fingerprint()).isEqualTo(reused.fingerprint());
            assertThat(v.traceHash()).isEqualTo(reused.traceHash());
        }
    }

    @Test
    void differentSeedsDiffer() {
        var cluster = Clusters.get(1, 1);
        assertThat(Driver.run(cluster, new Driver.Options(3, 60)).fingerprint())
                .isNotEqualTo(Driver.run(cluster, new Driver.Options(6, 60)).fingerprint());
    }
}
