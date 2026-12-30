package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.IdempotencyKey;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.order.Order;
import dev.dwe.examples.scenario.Scenario;
import dev.dwe.sdk.client.DweClient;
import dev.dwe.common.api.StartWorkflowRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Phase 3 exit 7 on two servers: SIGKILL one server (each in turn, including the worker's first seed) while workflows
 * are mid-flight, and the survivor, which takes the dead server's shards after the lease runs out, finishes them all.
 * The worker lists both servers as seeds, server 0 first.
 */
class FailoverCompletesWorkflowsTest {

    private static final Duration WAIT = Duration.ofSeconds(120);

    private E2eHarness harness;

    @AfterEach
    void stop() throws Exception {
        if (harness != null) {
            harness.close();
        }
    }

    @ParameterizedTest(name = "kill server {0}")
    @ValueSource(ints = {0, 1})
    @Timeout(420)
    void killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem(int victim) throws Exception {
        int survivor = 1 - victim;
        harness = new E2eHarness(Duration.ofSeconds(2), List.of("--dwe.shard.lease-ttl=8s"), 2);
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(0) + "'") == 2
                && harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(1) + "'") == 2,
                Duration.ofSeconds(60), "each server to own two shards");
        harness.startWorkerWithSeeds("w1", 0, List.of(0, 1));
        DweClient client = harness.clientFor(survivor); // starts and reads go to the server that stays up

        // a sleeping workflow (user timer), an activity that retries later (retry timer), keyed activities, and plain orders
        UUID sleeping = start(client, "sleep-1", "scenario", new Scenario("sleep", 6));
        UUID retrying = start(client, "retry-1", "scenario", new Scenario("retryLater", 6));
        Map<String, UUID> keyed = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            keyed.put("key-" + i, start(client, "key-" + i, "scenario", new Scenario("keyed", 0)));
        }
        Map<String, UUID> orders = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            orders.put("order-" + i, start(client, "order-" + i, "placeOrder", new Order("order-" + i, 4999)));
        }

        // the victim must hold real work, and a timer must be pending, or the kill proves nothing
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM timer_tasks WHERE kind IN (0, 3)") >= 2, WAIT,
                "a user timer and an activity retry timer to be pending");
        long victimRunning = harness.queryLong("SELECT count(*) FROM workflow_executions w JOIN shards s ON s.shard_id = w.shard_id"
                + " WHERE w.state = 0 AND s.owner_address = '" + harness.serverUri(victim) + "'");
        assertTrue(victimRunning >= 1, "the server about to die owns no running workflow");

        harness.killServer(victim); // SIGKILL: no shutdown hook, the leases are not released, memory is gone

        List<String> all = new ArrayList<>(List.of("sleep-1", "retry-1"));
        all.addAll(keyed.keySet());
        all.addAll(orders.keySet());
        for (String id : all) {
            E2eHarness.await(() -> harness.state(id) == 1, WAIT, id + " to complete on the survivor");
        }

        assertEquals(0, harness.queryLong("SELECT count(*) FROM shards WHERE owner_address = '" + harness.serverUri(victim) + "'"));
        assertEquals(1, history(client, "sleep-1", sleeping, Event.TimerFired.class).size(), "the sleep ended once");
        assertEquals(2, history(client, "retry-1", retrying, Event.ActivityTaskStarted.class).get(0).attempt(), "the retry ran as attempt 2, once");
        for (var e : orders.entrySet()) {
            var events = client.getHistory(e.getKey(), e.getValue()).events();
            for (int i = 0; i < events.size(); i++) {
                assertEquals(i + 1, events.get(i).eventId(), e.getKey() + ": event ids are dense");
            }
            // A workflow task that was in flight on the dead server loses its answer, times out and is redelivered: that adds
            // one WorkflowTaskTimedOut and nothing else, and how many orders are mid-flight at the kill depends on timing.
            // Without that one event the history is exactly the one a run with no failure produces.
            assertEquals(withoutIds(PlaceOrderEndToEndTest.EXPECTED_HISTORY),
                    withoutIds(PlaceOrderEndToEndTest.describe(events)).stream().filter(d -> !d.equals("WorkflowTaskTimedOut")).toList(),
                    e.getKey());
        }
        // one idempotency key per keyed activity, however many attempts ran and whichever server was serving them
        Set<String> keys = new TreeSet<>();
        for (String call : harness.downstream().calls()) {
            if (call.startsWith("/keyed ")) {
                keys.add(call.substring("/keyed ".length()).split(" ")[0]);
            }
        }
        Set<String> expected = new TreeSet<>();
        for (var e : keyed.entrySet()) {
            long scheduled = history(client, e.getKey(), e.getValue(), Event.ActivityTaskScheduled.class).get(0).eventId();
            expected.add(IdempotencyKey.of(e.getValue(), scheduled));
        }
        assertEquals(expected, keys, "exactly one key per keyed activity");
    }

    private static List<String> withoutIds(List<String> described) {
        return described.stream().map(d -> d.replaceFirst("^\\d+ ", "")).toList();
    }

    private static UUID start(DweClient client, String id, String type, Object input) {
        return client.startWorkflow(new StartWorkflowRequest(id, type, "orders", DweJson.mapper().valueToTree(input), "req-" + id, null)).runId();
    }

    private static <T extends Event> List<T> history(DweClient client, String id, UUID run, Class<T> type) {
        return client.getHistory(id, run).events().stream().filter(type::isInstance).map(type::cast).toList();
    }
}
