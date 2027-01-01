package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.sim.check.Snapshot;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * S4.1: the incremental reader of the RUNNING runs must give, at every sample, exactly what a fresh full read gives. Read
 * on a different cadence from the driver's own (every 7 steps, so the cache sees runs that start, grow, close, and are
 * restarted under the same workflow id), across seeds and every fault.
 */
class IncrementalSnapshotTest {

    @Test
    void itEqualsAFreshFullReadAtEverySampleUnderEveryFault() {
        AtomicInteger samples = new AtomicInteger();
        AtomicInteger nonEmpty = new AtomicInteger();
        for (long s = 1; s <= 4; s++) {
            final long seed = s;
            try (SimCluster cluster = SimCluster.start(SimCluster.Options.of(seed).withServers(2).withShards(3))) {
                Snapshot.Running incremental = new Snapshot.Running(cluster.dataSource());
                var v = Driver.run(cluster, new Driver.Options(seed, 60).withFaults(Set.copyOf(Faults.ALL)).betweenSteps(step -> {
                    if (step % 7 != 0) {
                        return;
                    }
                    Snapshot fresh = Snapshot.loadRunning(cluster.dataSource());
                    assertThat(incremental.load()).as("seed " + seed + " step " + step).isEqualTo(fresh);
                    samples.incrementAndGet();
                    if (!fresh.runs().isEmpty()) {
                        nonEmpty.incrementAndGet();
                    }
                }));
                assertThat(v.violations()).as("seed " + seed).isEmpty();
            }
        }
        assertThat(samples.get()).isGreaterThan(200);
        assertThat(nonEmpty.get()).as("the samples had running runs to compare").isGreaterThan(150);
    }
}
