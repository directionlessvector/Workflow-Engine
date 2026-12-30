package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The sim must not depend on how much real time passes (ADR-028): no lease lapses, no fair-share window ends and
 * no scan age is crossed except through the driver. Two servers, one seed; one run has real pauses inserted,
 * longer than the scan age (2 s) and the default lease TTL (30 s). Fingerprint and trace must be equal.
 */
class RealTimeIndependenceTest {

    record Result(String fingerprint, List<String> trace) {}

    static Result run(boolean withRealPauses) throws Exception {
        List<String> trace = new ArrayList<>();
        var options = SimCluster.Options.of(7).withServers(2).withShards(2);
        try (SimCluster c = SimCluster.start(options)) {
            var s0 = c.server(0);
            var s1 = c.server(1);
            trace.add("start " + s0.shards().ownedShardIds() + " " + s1.shards().ownedShardIds());

            for (int i = 1; i <= 6; i++) {
                String id = "w-" + i;
                c.ownerOf(id).workflows().start(
                        new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("x"), null, null));
            }
            if (withRealPauses) {
                Thread.sleep(2_500); // longer than the 2 s scan age
            }
            // a lost push: matching forgets what the outbox still holds
            for (var s : List.of(s0, s1)) {
                s.shards().ownedShardIds().forEach(id -> s.matching().loadShard(id, List.of()));
            }
            trace.add("scan " + s0.scanner().scanOnce() + " " + s1.scanner().scanOnce());

            if (withRealPauses) {
                Thread.sleep(31_000); // longer than the default 30 s lease TTL and fair-share window
            }
            s1.shards().acquirePass();
            trace.add("unforced acquire " + s0.shards().ownedShardIds() + " " + s1.shards().ownedShardIds());

            c.expireLease(0); // the driver forces the takeover, but virtual time is still inside the fair-share window
            s1.shards().acquirePass();
            trace.add("forced, inside window " + s0.shards().ownedShardIds() + " " + s1.shards().ownedShardIds());

            s1.advance(Duration.ofMinutes(1)); // the driver moves virtual nanos past the window
            s1.shards().acquirePass();
            trace.add("forced, after window " + s0.shards().ownedShardIds() + " " + s1.shards().ownedShardIds());
            return new Result(Fingerprint.of(c.dataSource()), trace);
        }
    }

    @Test
    void twoServersGiveTheSameFingerprintAndTraceWithRealPausesInserted() throws Exception {
        Result quick = run(false);
        Result paused = run(true);

        assertThat(paused.trace()).isEqualTo(quick.trace());
        assertThat(paused.fingerprint()).isEqualTo(quick.fingerprint());
    }
}
