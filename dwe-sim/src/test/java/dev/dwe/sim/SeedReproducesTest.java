package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * ADR-028: what a seed reproduces. A fixed script of operations, run twice from the same seed on a
 * freshly reset database, leaves identical histories; the planted tests show the fingerprint can fail.
 */
class SeedReproducesTest {

    private static final PollTaskRequest POLL = new PollTaskRequest("orders", "sim-worker");

    /** Two workflows: one runs an activity, one sleeps; both complete. Nothing here is random. */
    static String scriptedRunFingerprint(SimCluster.Options options) throws Exception {
        try (SimCluster cluster = SimCluster.start(options)) {
            var wf = cluster.server(0).workflows();
            var timers = cluster.server(0).timers();
            wf.start(new StartWorkflowRequest("w-1", "placeOrder", "orders", TextNode.valueOf("a"), null, null));
            wf.start(new StartWorkflowRequest("w-2", "placeOrder", "orders", TextNode.valueOf("b"), null, null));

            var t1 = wf.pollWorkflowTask(POLL).orElseThrow();
            wf.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(t1.taskToken(), List.of(
                    new Command.ScheduleActivityTask("charge", TextNode.valueOf("x"),
                            new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3),
                            new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(5)), null))));
            var t2 = wf.pollWorkflowTask(POLL).orElseThrow();
            wf.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(t2.taskToken(),
                    List.of(new Command.StartTimer("nap", Duration.ofSeconds(5)))));

            var a = wf.pollActivityTask(POLL).orElseThrow();
            cluster.clock(0).advance(Duration.ofSeconds(2));
            wf.completeActivityTask(new RespondActivityTaskCompletedRequest(a.taskToken(), TextNode.valueOf("paid")));
            cluster.clock(0).advance(Duration.ofSeconds(5));
            timers.runDue();

            for (int i = 0; i < 2; i++) {
                var t = wf.pollWorkflowTask(POLL).orElseThrow();
                wf.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(t.taskToken(),
                        List.of(new Command.CompleteWorkflowExecution(TextNode.valueOf("done")))));
            }
            return Fingerprint.of(cluster.dataSource());
        }
    }

    @Test
    void aFixedScriptFromOneSeedGivesTheSameFingerprintTwice() throws Exception {
        String first = scriptedRunFingerprint(SimCluster.Options.of(42));
        String second = scriptedRunFingerprint(SimCluster.Options.of(42));

        assertThat(first).isEqualTo(second);
    }

    @Test
    void aDifferentSeedGivesADifferentFingerprint() throws Exception {
        assertThat(scriptedRunFingerprint(SimCluster.Options.of(42)))
                .isNotEqualTo(scriptedRunFingerprint(SimCluster.Options.of(43)));
    }

    @Test
    void aWallClockPlantedInTheEngineChangesTheFingerprint() throws Exception {
        // the engine reads virtual time plus a little of the real clock: what an accidental Instant.now() does
        var wall = SimCluster.Options.of(42).withClock(virtual -> new Clock() {
            public java.time.ZoneId getZone() { return virtual.getZone(); }
            public Clock withZone(java.time.ZoneId z) { return this; }
            public java.time.Instant instant() { return virtual.instant().plusNanos(System.nanoTime() % 1_000_000); }
        });
        String first = scriptedRunFingerprint(wall);
        String second = scriptedRunFingerprint(wall);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void randomIdsPlantedInTheEngineChangeTheFingerprint() throws Exception {
        var random = SimCluster.Options.of(42).withIds(UUID::randomUUID);

        assertThat(scriptedRunFingerprint(random)).isNotEqualTo(scriptedRunFingerprint(random));
    }
}
