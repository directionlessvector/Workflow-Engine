package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StartWorkflowTest extends DbTest {

    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

    private HistoryStore store;
    private ShardContext shard;

    @BeforeEach
    void ownShardZero() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        shard = ShardContext.of(leases.acquire(0, "owner-a", null).orElseThrow());
        store = new HistoryStore(dataSource);
    }

    private static StartWorkflowRequest request(String workflowId, String requestId) {
        return new StartWorkflowRequest(
                workflowId, "placeOrder", "orders", TextNode.valueOf("in"), requestId, Duration.ofHours(1));
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    @Test
    void startWritesTheRowTheTwoEventsAndTheWorkflowTransferTask() throws Exception {
        UUID runId = UUID.randomUUID();

        StartResult result = store.start(shard, request("order-1", "req-1"), runId, NOW);

        assertEquals(new StartResult(runId, true, result.tasks()), result);
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM workflow_executions");
        assertEquals(0, ((Number) row.get("state")).intValue());
        assertEquals(3L, row.get("next_event_id"));
        assertEquals("orders", row.get("task_queue"));
        assertEquals("req-1", row.get("start_request_id"));

        List<String> payloads = jdbc.queryForList("SELECT payload::text FROM history_events ORDER BY event_id", String.class);
        assertEquals(2, payloads.size());
        assertEquals(
                new Event.WorkflowExecutionStarted(1, NOW, "placeOrder", "orders", TextNode.valueOf("in"), Duration.ofHours(1)),
                DweJson.mapper().readValue(payloads.get(0), Event.class));
        assertEquals(new Event.WorkflowTaskScheduled(2, NOW, "orders"), DweJson.mapper().readValue(payloads.get(1), Event.class));

        Map<String, Object> task = jdbc.queryForMap("SELECT * FROM transfer_tasks");
        assertEquals(0, ((Number) task.get("kind")).intValue());
        assertEquals(2L, task.get("scheduled_event_id"));
        assertEquals((shard.rangeId() << 24), task.get("task_id"));
        assertEquals(1, result.tasks().size());
        assertEquals((shard.rangeId() << 24), result.tasks().get(0).taskId());
    }

    @Test
    void aRepeatedRequestIdReturnsTheExistingRunWhileItIsStillRunning() {
        UUID first = UUID.randomUUID();
        store.start(shard, request("order-1", "req-1"), first, NOW);

        // The run is RUNNING, so this retry violates BOTH unique indexes. It must still be a retry.
        StartResult retry = store.start(shard, request("order-1", "req-1"), UUID.randomUUID(), NOW);

        assertEquals(first, retry.runId());
        assertFalse(retry.started());
        assertTrue(retry.tasks().isEmpty(), "a retry creates no task");
        assertEquals(1, count("workflow_executions"));
        assertEquals(2, count("history_events"));
        assertEquals(1, count("transfer_tasks"));
    }

    @Test
    void aRepeatedRequestIdAlsoReturnsARunThatHasAlreadyClosed() {
        UUID first = UUID.randomUUID();
        store.start(shard, request("order-1", "req-1"), first, NOW);
        jdbc.update("UPDATE workflow_executions SET state = 1");

        StartResult retry = store.start(shard, request("order-1", "req-1"), UUID.randomUUID(), NOW);

        assertEquals(first, retry.runId());
        assertFalse(retry.started());
    }

    @Test
    void aSecondLiveRunOfOneWorkflowIdIsRefusedAndLeavesNothingBehind() {
        store.start(shard, request("order-1", "req-1"), UUID.randomUUID(), NOW);

        assertThrows(AlreadyRunningException.class,
                () -> store.start(shard, request("order-1", "req-2"), UUID.randomUUID(), NOW));
        assertThrows(AlreadyRunningException.class,
                () -> store.start(shard, request("order-1", null), UUID.randomUUID(), NOW));

        assertEquals(1, count("workflow_executions"));
        assertEquals(2, count("history_events"));
        assertEquals(1, count("transfer_tasks"));
    }

    @Test
    void aWorkflowIdCanBeStartedAgainOnceItsPreviousRunIsClosed() {
        UUID first = UUID.randomUUID();
        store.start(shard, request("order-1", "req-1"), first, NOW);
        jdbc.update("UPDATE workflow_executions SET state = 1");

        StartResult second = store.start(shard, request("order-1", "req-2"), UUID.randomUUID(), NOW);

        assertTrue(second.started());
        assertNotEquals(first, second.runId());
        assertEquals(2, count("workflow_executions"));
    }

    @Test
    void aRequestIdThatStartedADifferentWorkflowIsAnErrorNotThatRun() {
        store.start(shard, request("order-1", "req-1"), UUID.randomUUID(), NOW);

        var e = assertThrows(RequestIdConflictException.class,
                () -> store.start(shard, request("order-2", "req-1"), UUID.randomUUID(), NOW));

        assertTrue(e.getMessage().contains("order-1") && e.getMessage().contains("order-2"), e.getMessage());
        assertEquals(1, count("workflow_executions"));
    }

    @Test
    void startsOfDifferentWorkflowIdsAreIndependent() {
        store.start(shard, request("order-1", "req-1"), UUID.randomUUID(), NOW);
        store.start(shard, request("order-2", "req-2"), UUID.randomUUID(), NOW.plus(1, ChronoUnit.SECONDS));

        assertEquals(2, count("workflow_executions"));
        assertEquals(2, count("transfer_tasks"));
    }
}
