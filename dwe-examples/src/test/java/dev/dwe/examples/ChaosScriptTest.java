package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The script is a pure function of its seed, covers every kind of fault, and never takes the last server or worker down. */
class ChaosScriptTest {

    @Test
    void theSameSeedGivesTheSameScriptAndAnotherSeedAnotherOne() {
        assertEquals(ChaosScript.generate(7, 2, 2, 8), ChaosScript.generate(7, 2, 2, 8));
        assertNotEquals(ChaosScript.generate(7, 2, 2, 8), ChaosScript.generate(8, 2, 2, 8));
    }

    @Test
    void everySeedCoversEveryKindAndKeepsOneServerAndOneWorkerUp() {
        for (long seed = 1; seed <= 200; seed++) {
            List<ChaosScript.Step> script = ChaosScript.generate(seed, 2, 2, 8);
            assertTrue(script.size() >= 8, "seed " + seed + " has at least 8 steps");
            assertEquals(EnumSet.allOf(ChaosScript.Kind.class), EnumSet.copyOf(script.stream().map(ChaosScript.Step::kind).toList()), "seed " + seed);
            boolean[] serverUp = {true, true};
            boolean[] serverFrozen = {false, false};
            boolean[] workerUp = {true, true};
            for (ChaosScript.Step s : script) {
                switch (s.kind()) {
                    case KILL_SERVER -> serverUp[s.target()] = false;
                    case FREEZE_SERVER -> serverFrozen[s.target()] = true;
                    case THAW_SERVER -> serverFrozen[s.target()] = false;
                    case RESTART_SERVER -> serverUp[s.target()] = true;
                    case KILL_WORKER -> workerUp[s.target()] = false;
                    case RESTART_WORKER -> workerUp[s.target()] = true;
                }
                assertTrue((serverUp[0] && !serverFrozen[0]) || (serverUp[1] && !serverFrozen[1]), "seed " + seed + " " + s + ": no server is serving");
                assertTrue(workerUp[0] || workerUp[1], "seed " + seed + " " + s + ": no worker is up");
            }
        }
    }
}
