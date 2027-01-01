package dev.dwe.sim.plant;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.sim.Driver;
import dev.dwe.sim.Main;
import dev.dwe.sim.SimCluster;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * S3.1 (exit 2): a failing seed is a reproduction. The bug is planted from outside ({@link StaleAttemptAcceptedPlant}), a
 * late answer for an old attempt is accepted as the current one, and it is a rare bug: with 10 workflows on 2 servers x 3
 * shards and COMMIT_EXC + DUP_TASK, 26 of seeds 1-100 fail (measured with {@code PlantSweep}, 2027-01-01; at 100 workflows
 * 28 of 30 fail). Seed 5 is the pinned one: it fails, and it is not the first seed tried (seed 1 also fails, so a run that
 * stopped at the first failure would not have reached 5 by luck of being first in a list).
 */
class PlantedBugReproducesFromItsSeedTest {

    static final long SEED = 5;
    static final String LINE = "--seed " + SEED + " --workflows 10 --servers 2 --shards 3 --faults COMMIT_EXC,DUP_TASK";

    private static SimCluster.Options planted(Main.Config c) {
        return SimCluster.Options.of(c.from()).withBeanWrapper(new StaleAttemptAcceptedPlant());
    }

    private static Driver.Verdict verdict(SimCluster.Options base, Main.Config c) {
        try (SimCluster cluster = SimCluster.start(base.withServers(c.servers()).withShards(c.shards()))) {
            return Driver.run(cluster, new Driver.Options(SEED, c.workflows()).withFaults(c.faults()).withTrace());
        }
    }

    @Test
    void theSameSeedFailsTwiceWithTheSameViolationFingerprintAndTrace() {
        Main.Config c = Main.parse(LINE.split(" "));
        Driver.Verdict first = verdict(planted(c), c);
        Driver.Verdict second = verdict(planted(c), c);

        assertThat(first.violations()).isNotEmpty();
        assertThat(first.violations().stream().map(Object::toString).toList()).isEqualTo(second.violations().stream().map(Object::toString).toList());
        assertThat(first.fingerprint()).isEqualTo(second.fingerprint());
        assertThat(first.traceHash()).isEqualTo(second.traceHash());
    }

    @Test
    void theSameSeedWithoutTheSwitchPasses() {
        Main.Config c = Main.parse(LINE.split(" "));
        Driver.Verdict clean = verdict(SimCluster.Options.of(c.from()), c);
        assertThat(clean.violations()).isEmpty();
    }

    @Test
    void mainPrintsTheFailedBlockAndAReproduceLineWithEveryOption_andThatLineReproducesIt() {
        Main.Config c = Main.parse(LINE.split(" "));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int exit = Main.run(c, new PrintStream(bytes, true, StandardCharsets.UTF_8), planted(c));
        String out = bytes.toString(StandardCharsets.UTF_8);

        assertThat(exit).isEqualTo(1);
        assertThat(out).contains("FAILED");
        Matcher m = Pattern.compile("reproduce: \\./gradlew :dwe-sim:sim --args=\"([^\"]+)\"").matcher(out);
        assertThat(m.find()).as("a reproduce line in:\n" + out).isTrue();
        String printed = m.group(1);
        assertThat(printed).isEqualTo(LINE);
        assertThat(printed).contains("--seed 5", "--workflows 10", "--servers 2", "--shards 3", "--faults COMMIT_EXC,DUP_TASK");

        // Running the printed line, and nothing else, gives the same failure.
        Main.Config again = Main.parse(printed.split(" "));
        ByteArrayOutputStream bytes2 = new ByteArrayOutputStream();
        int exit2 = Main.run(again, new PrintStream(bytes2, true, StandardCharsets.UTF_8), planted(again));
        String out2 = bytes2.toString(StandardCharsets.UTF_8);
        assertThat(exit2).isEqualTo(1);
        assertThat(violationLines(out2)).isEqualTo(violationLines(out)).isNotEmpty();
    }

    private static java.util.List<String> violationLines(String out) {
        return out.lines().filter(l -> l.contains(" workflow=") && l.contains(" run=")).toList();
    }
}
