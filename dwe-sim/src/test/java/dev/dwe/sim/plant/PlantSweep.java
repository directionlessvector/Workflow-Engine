package dev.dwe.sim.plant;

import dev.dwe.sim.Driver;
import dev.dwe.sim.SimCluster;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Not a test of anything: the measurement behind the pinned seed of {@code PlantedBugReproducesFromItsSeedTest}. Runs seeds
 * {@code from-to} with the plant and prints which fail. Off unless the environment variable {@code PLANT_SWEEP=WORKFLOWS:FROM-TO[:FAULT,FAULT]} is set:
 * {@code PLANT_SWEEP=10:1-100 ./gradlew :dwe-sim:cleanTest :dwe-sim:test --tests '*PlantSweep' -i}.
 */
class PlantSweep {

    @Test
    @EnabledIfEnvironmentVariable(named = "PLANT_SWEEP", matches = ".+")
    void sweep() {
        String[] spec = System.getenv("PLANT_SWEEP").split(":");
        int workflows = Integer.parseInt(spec[0]);
        String[] range = spec[1].split("-");
        long from = Long.parseLong(range[0]);
        long to = Long.parseLong(range[1]);
        String[] faults = spec.length > 2 ? spec[2].split(",") : new String[0];
        List<Long> failing = new ArrayList<>();
        try (SimCluster cluster = SimCluster.start(SimCluster.Options.of(from).withServers(2).withShards(3).withBeanWrapper(new StaleAttemptAcceptedPlant()))) {
            for (long seed = from; seed <= to; seed++) {
                if (!Driver.run(cluster, new Driver.Options(seed, workflows).withFaults(faults)).violations().isEmpty()) {
                    failing.add(seed);
                }
            }
        }
        System.out.println("SWEEP workflows=" + workflows + " seeds " + from + "-" + to + ": " + failing.size() + " of " + (to - from + 1)
                + " fail; failing seeds " + failing);
    }
}
