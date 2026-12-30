package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.json.DweJson;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Phase 3 exit 1. Server A owns every shard and is then frozen with SIGSTOP; server B takes the shards over;
 * A is thawed and is asked to write. Neither the self-fence nor forwarding may handle the request first
 * (approved change 3): A runs with the self-fence off and a renew interval of an hour, so on thaw it still
 * believes it owns the shard, and forwarding is decided from that local belief, so it does not forward to B.
 * The request therefore reaches the database fence, and only the fence can reject it.
 */
class SplitBrainTest {

    private E2eHarness harness;

    @BeforeEach
    void startCluster() throws Exception {
        Assumptions.assumeTrue(!System.getProperty("os.name").toLowerCase().contains("win"), "needs kill -STOP");
        harness = new E2eHarness(Duration.ofSeconds(2),
                List.of("--dwe.shard.lease-ttl=20s", "--dwe.shard.count=2", "--dwe.cluster.size=1"),
                List.of(List.of("--dwe.shard.self-fence=false", "--dwe.shard.renew-interval=1h"), List.of()), 1);
    }

    @AfterEach
    void stopCluster() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    @Timeout(300)
    void exit1_aFrozenOwnerThatWakesUpIsRejectedByTheDatabaseFenceWithBothRangeIdsInTheLog() throws Exception {
        // A (server 0) holds both shards and never renews. Freeze it before its lease runs out, then bring up B.
        assertEquals(2, harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(0) + "'"));
        harness.freezeServer(0);
        harness.startServer(1);
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(1) + "'") == 2,
                Duration.ofSeconds(60), "B to take both shards over once A's lease ran out");

        // The request sits in A's socket while A is frozen; A wakes up still believing it owns the shard.
        String workflowId = "split-brain-1";
        var body = DweJson.mapper().writeValueAsBytes(new StartWorkflowRequest(workflowId, "placeOrder", "orders",
                DweJson.mapper().valueToTree("in"), "req-split-brain", null));
        CompletableFuture<HttpResponse<String>> response = HttpClient.newHttpClient().sendAsync(
                HttpRequest.newBuilder(harness.serverUri(0).resolve("/api/workflows")).timeout(Duration.ofSeconds(90))
                        .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        Thread.sleep(500);
        harness.thawServer(0);
        HttpResponse<String> answer = response.get(90, java.util.concurrent.TimeUnit.SECONDS);

        JsonNode error = DweJson.mapper().readTree(answer.body());
        assertEquals(503, answer.statusCode(), answer.body());
        assertEquals("SHARD_LOST", error.get("code").asText(),
                "the database fence must be what rejected it, not forwarding (NOT_SHARD_OWNER) and not a self-fence: " + answer.body());
        assertEquals(0, harness.queryLong("SELECT count(*) FROM workflow_executions WHERE workflow_id = '" + workflowId + "'"));
        assertEquals(0, harness.queryLong("SELECT count(*) FROM history_events WHERE workflow_id = '" + workflowId + "'"));

        String aLog = harness.serverLog(0);
        Matcher warn = Pattern.compile("WARN.*fencing rejection: shard (\\d+) fenced: own range_id=(\\d+), current range_id=(\\d+)").matcher(aLog);
        assertTrue(warn.find(), "A's log has no fencing rejection WARN:\n" + tail(aLog));
        int shard = Integer.parseInt(warn.group(1));
        long own = Long.parseLong(warn.group(2));
        long current = Long.parseLong(warn.group(3));
        assertEquals(own + 1, current, "the new owner's acquire is the very next range");
        assertEquals(current, harness.queryLong("SELECT range_id FROM shards WHERE shard_id = " + shard));

        Matcher bAcquired = Pattern.compile("shard acquired shard_id=" + shard + " range_id=" + current + " owner=(\\S+)").matcher(harness.serverLog(1));
        assertTrue(bAcquired.find(), "B's log does not show it acquiring shard " + shard + " at range " + current);
        assertEquals(1, harness.queryLong("SELECT count(*) FROM shards WHERE shard_id = " + shard + " AND owner_id = '" + bAcquired.group(1) + "'"),
                "shards.owner_id is still B's");
        assertNotNull(error.get("message"));
    }

    private static String tail(String log) {
        return log.length() > 3000 ? log.substring(log.length() - 3000) : log;
    }
}
