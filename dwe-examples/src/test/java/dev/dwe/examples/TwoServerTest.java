package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.order.Order;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Phase 3 checkpoint B: two server processes, four shards, one database, one worker that finds both from the topology. */
class TwoServerTest {

    private E2eHarness harness;

    @BeforeEach
    void startCluster() throws Exception {
        harness = new E2eHarness(Duration.ofSeconds(2), List.of("--dwe.shard.lease-ttl=8s"), 2);
    }

    @AfterEach
    void stopCluster() throws Exception {
        harness.close();
    }

    @Test
    @Timeout(240)
    void anOrderRunsWhenTheRequestsAlternateBetweenServers() throws Exception {
        // Fair share has split the shards two and two before anything is asked of the cluster.
        E2eHarness.await(() -> harness.queryLong("SELECT count(DISTINCT owner_id) FROM shards") == 2
                && harness.queryLong("SELECT count(*) FROM shards WHERE owner_id IS NOT NULL") == 4,
                Duration.ofSeconds(60), "both servers to own shards");
        assertEquals(2, harness.queryLong("SELECT max(c) FROM (SELECT count(*) c FROM shards GROUP BY owner_id) t"));
        assertEquals(2, harness.queryLong("SELECT min(c) FROM (SELECT count(*) c FROM shards GROUP BY owner_id) t"));
        harness.startWorker("w1", 0);

        List<String> ids = new ArrayList<>();
        List<UUID> runs = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String id = "order-" + i;
            ids.add(id);
            runs.add(harness.clientFor(i % 2).startWorkflow(new StartWorkflowRequest(id, "placeOrder", "orders",
                    DweJson.mapper().valueToTree(new Order(id, 4999)), "req-" + id, null)).runId());
        }

        for (String id : ids) {
            E2eHarness.await(() -> harness.state(id) == 1, Duration.ofSeconds(90), id + " to complete");
        }
        for (int i = 0; i < ids.size(); i++) {
            // read through the *other* server than the one that was asked to start it
            var history = harness.clientFor((i + 1) % 2).getHistory(ids.get(i), runs.get(i)).events();
            assertEquals(PlaceOrderEndToEndTest.EXPECTED_HISTORY, PlaceOrderEndToEndTest.describe(history), ids.get(i));
        }
        assertEquals(8, harness.downstream().count("/charge"));
        assertEquals(8, harness.downstream().count("/reserve"));
        assertTrue(harness.queryLong("SELECT count(DISTINCT shard_id) FROM workflow_executions") >= 2,
                "the orders must have landed on more than one shard");
    }
}
