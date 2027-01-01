package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardBootstrap;
import dev.dwe.server.shard.ShardContext;
import dev.dwe.server.shard.ShardLeaseRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Invariant 2: every append is conditional on range_id (step a) and next_event_id (step b). */
class AppendEventsTest extends DbTest {

    private static final Instant T = Instant.parse("2026-01-02T03:04:05Z");

    private ShardLeaseRepository leases;
    private HistoryStore store;
    private ShardContext shard;
    private UUID runId;
    private long startTaskId;

    @BeforeEach
    void aStartedWorkflowAtNextEventIdThree() {
        new ShardBootstrap(dataSource).bootstrap(1);
        leases = new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
        shard = ShardContext.of(leases.acquire(0, "owner-a", null).orElseThrow());
        store = new HistoryStore(dataSource);
        runId = UUID.randomUUID();
        var started = store.start(shard,
                new StartWorkflowRequest("order-1", "placeOrder", "orders", TextNode.valueOf("in"), null, null), runId, T);
        startTaskId = started.tasks().get(0).taskId();
    }

    private AppendRequest append(long expectedNext, List<Event> events, List<NewTransferTask> tasks, List<Long> consumed, Integer state) {
        return new AppendRequest("order-1", runId, expectedNext, events, tasks, consumed, state);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private long nextEventId() {
        return jdbc.queryForObject("SELECT next_event_id FROM workflow_executions", Long.class);
    }

    private List<Event> workflowTaskStarted() {
        return List.of(new Event.WorkflowTaskStarted(3, T, 2, "worker-1"));
    }

    @Test
    void anAppendStoresTheEventsAdvancesNextEventIdAndDeletesTheConsumedTask() {
        AppendResult result = store.append(shard, append(3, workflowTaskStarted(), List.of(), List.of(startTaskId), null));

        assertEquals(4, result.nextEventId());
        assertEquals(4, nextEventId());
        assertEquals(3, count("SELECT count(*) FROM history_events"));
        assertEquals(0, count("SELECT count(*) FROM transfer_tasks"), "the consumed task is gone, in the same transaction");
    }

    @Test
    void newTransferTasksGetIdsAboveEveryEarlierOneAndComeBackForPushing() {
        var events = List.<Event>of(
                new Event.WorkflowTaskCompleted(4, T, 2),
                new Event.ActivityTaskScheduled(5, T, "charge", TextNode.valueOf("x"),
                        new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 5),
                        new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60)), "payments"));
        store.append(shard, append(3, workflowTaskStarted(), List.of(), List.of(startTaskId), null));

        AppendResult result = store.append(shard, append(4, events,
                List.of(new NewTransferTask(TransferTask.ACTIVITY, 5, "payments")), List.of(), null));

        assertEquals(1, result.tasks().size());
        TransferTask task = result.tasks().get(0);
        assertTrue(task.taskId() > startTaskId);
        assertEquals(TransferTask.ACTIVITY, task.kind());
        assertEquals(5, task.scheduledEventId());
        assertEquals("payments", task.taskQueue());
        assertEquals(1, count("SELECT count(*) FROM transfer_tasks WHERE task_id = ? AND kind = 1", task.taskId()));
    }

    @Test
    void aNewStateIsWrittenWithTheEventsThatCauseIt() {
        store.append(shard, append(3,
                List.of(new Event.WorkflowExecutionCompleted(3, T, TextNode.valueOf("done"))),
                List.of(), List.of(), ExecutionState.COMPLETED));

        assertEquals(ExecutionState.COMPLETED, count("SELECT state FROM workflow_executions"));
    }

    @Test
    void aStaleNextEventIdIsRejectedAndEverythingRollsBack() {
        var stale = append(5, List.of(new Event.WorkflowTaskStarted(5, T, 2, "w")),
                List.of(new NewTransferTask(TransferTask.ACTIVITY, 5, "payments")), List.of(startTaskId), ExecutionState.FAILED);

        assertThrows(HistoryConflictException.class, () -> store.append(shard, stale));

        assertEquals(3, nextEventId());
        assertEquals(2, count("SELECT count(*) FROM history_events"));
        assertEquals(1, count("SELECT count(*) FROM transfer_tasks"), "the consumed task row survives a rejected append");
        assertEquals(ExecutionState.RUNNING, count("SELECT state FROM workflow_executions"));
    }

    /** The real race: both writers loaded next_event_id 3; the loser's id is BEHIND the row, not ahead. */
    @Test
    void ofTwoWritersThatReadTheSameNextEventIdOnlyTheFirstWins() {
        store.append(shard, append(3, workflowTaskStarted(), List.of(), List.of(), null));

        assertThrows(HistoryConflictException.class, () -> store.append(shard,
                append(3, List.of(new Event.WorkflowExecutionSignaled(3, T, "s", TextNode.valueOf("late"))),
                        List.of(), List.of(), null)));

        assertEquals(4, nextEventId());
        assertEquals(3, count("SELECT count(*) FROM history_events"));
    }

    @Test
    void anAppendToARunThatDoesNotExistIsAConflict() {
        var missing = new AppendRequest("order-1", UUID.randomUUID(), 3, workflowTaskStarted(), List.of(), List.of(), null);

        assertThrows(HistoryConflictException.class, () -> store.append(shard, missing));
        assertEquals(2, count("SELECT count(*) FROM history_events"));
    }

    @Test
    void anAppendFromAnOwnerThatLostTheShardIsFencedAndWritesNothing() {
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second'");
        leases.acquire(0, "owner-b", null).orElseThrow();

        assertThrows(FencedException.class,
                () -> store.append(shard, append(3, workflowTaskStarted(), List.of(), List.of(startTaskId), null)));

        assertEquals(3, nextEventId());
        assertEquals(2, count("SELECT count(*) FROM history_events"));
        assertEquals(1, count("SELECT count(*) FROM transfer_tasks"));
    }

    @Test
    void eventIdsThatAreNotDenseFromTheExpectedNextIdAreRefusedBeforeAnyWrite() {
        assertThrows(IllegalArgumentException.class, () -> store.append(shard,
                append(3, List.of(new Event.WorkflowTaskStarted(4, T, 2, "w")), List.of(), List.of(), null)));
        assertThrows(IllegalArgumentException.class, () -> store.append(shard,
                append(3, List.of(new Event.WorkflowTaskStarted(3, T, 2, "w"), new Event.WorkflowTaskCompleted(5, T, 2)),
                        List.of(), List.of(), null)));
        assertEquals(3, nextEventId());
    }

    @Test
    void readHistoryReturnsEveryEventInOrderAndLoadExecutionReturnsTheRow() {
        store.append(shard, append(3, workflowTaskStarted(), List.of(), List.of(startTaskId), null));

        List<Event> history = store.readHistory(0, "order-1", runId);

        assertEquals(List.of(1L, 2L, 3L), history.stream().map(Event::eventId).toList());
        assertTrue(history.get(0) instanceof Event.WorkflowExecutionStarted);
        assertEquals(Optional.of(new ExecutionState(0, "order-1", runId, "placeOrder", "orders", 0, 4, 0,
                history.get(history.size() - 1).eventTime())), store.loadExecution(0, "order-1", runId)); // last_event_time is the last event's time
        assertEquals(Optional.empty(), store.loadExecution(0, "order-1", UUID.randomUUID()));
    }
}
