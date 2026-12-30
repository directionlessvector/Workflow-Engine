package dev.dwe.server.matching;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.history.HistoryStore;
import dev.dwe.server.history.TransferTask;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardManager;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The scan backstop (ADR-016, approved change 2): no ack level. Every remaining {@code transfer_tasks} row is a task
 * that still needs delivering, so the scan queues the ones older than a short age that matching does not already
 * hold, queued or being started.
 */
class TransferScannerTest extends DbTest {

    private static final Duration AGE = Duration.ofSeconds(2);

    @Autowired
    HistoryStore history;

    @Autowired
    MatchingService matching;

    @Autowired
    ShardManager shards;

    @Autowired
    WorkflowService service;

    private TransferScanner scanner;

    @BeforeEach
    void ownTheShard() {
        shards.start();
        scanner = new TransferScanner(history, matching, shards::ownedShardIds, AGE, Duration.ofHours(1));
    }

    /** A committed start whose task was never pushed: the push after commit was lost. */
    private TransferTask startWithoutPushing(String workflowId) {
        var request = new StartWorkflowRequest(workflowId, "placeOrder", "orders", TextNode.valueOf("in"), null, null);
        return history.start(shards.shardFor(workflowId), request, UUID.randomUUID(), Instant.now()).tasks().get(0);
    }

    private void backdate() {
        jdbc.update("UPDATE transfer_tasks SET created_at = now() - interval '1 minute'");
    }

    @Test
    void aTaskWhosePushWasLostIsFoundAgainByTheScan() {
        startWithoutPushing("order-1");
        backdate();
        assertEquals(0, matching.pending(TransferTask.WORKFLOW, "orders"));

        scanner.scanOnce();

        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"));
        scanner.scanOnce();
        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"), "a second scan must not queue a second copy");
    }

    @Test
    void theScanIgnoresRowsYoungerThanTheDelay() {
        startWithoutPushing("order-1"); // created now: its push may simply not have happened yet

        scanner.scanOnce();

        assertEquals(0, matching.pending(TransferTask.WORKFLOW, "orders"));
    }

    @Test
    void theScanSkipsATaskThatIsAlreadyQueued() {
        TransferTask task = startWithoutPushing("order-1");
        matching.push(task);
        backdate();

        scanner.scanOnce();

        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"));
    }

    @Test
    void theScanSkipsATaskWhoseStartWriteIsInFlightAndStillHasExactlyOneCopyAfterTheStartFails() throws Exception {
        startWithoutPushing("order-1");
        TransferTask task = history.loadTransferTasks(shards.shardIdOf("order-1")).get(0);
        matching.push(task);
        backdate();
        // Hold the execution row so the start write (a compare-and-set on it) waits: the task is "being started".
        try (Connection blocker = dataSource.getConnection()) {
            blocker.setAutoCommit(false);
            blocker.createStatement().execute("SELECT 1 FROM workflow_executions WHERE workflow_id = 'order-1' FOR UPDATE");
            CompletableFuture<?> poll = CompletableFuture.runAsync(() -> {
                try {
                    service.pollWorkflowTask(new PollTaskRequest("orders", "w"));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (matching.pending(TransferTask.WORKFLOW, "orders") > 0) { // handed to the poller
                assertTrue(System.nanoTime() < deadline, "the poller never took the task");
                Thread.sleep(10);
            }
            Thread.sleep(300); // let it reach the blocked write

            scanner.scanOnce();

            assertEquals(0, matching.pending(TransferTask.WORKFLOW, "orders"), "a task being started must not be queued a second time");
            blocker.rollback();
            poll.get(20, TimeUnit.SECONDS);
        }
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class), "the start consumed its row");
    }

    @Test
    void aTaskRequeuedAfterAFailedStartIsStillOneCopyWhenTheScanRuns() throws Exception {
        TransferTask task = startWithoutPushing("order-1");
        matching.push(task);
        backdate();
        matching.poll(TransferTask.WORKFLOW, "orders", Duration.ofSeconds(1)).orElseThrow(); // handed out ...
        matching.push(task);                                                                  // ... the start write failed: requeued
        matching.release(task);

        scanner.scanOnce();
        scanner.scanOnce();

        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"));
    }

    @Test
    void aStartedTaskIsNeverScannedBecauseItsRowIsGone() throws Exception {
        startWithoutPushing("order-1");
        matching.push(history.loadTransferTasks(shards.shardIdOf("order-1")).get(0));
        service.pollWorkflowTask(new PollTaskRequest("orders", "w")).orElseThrow(); // appends Started, deletes the row
        backdate();

        scanner.scanOnce();

        assertEquals(0, matching.pending(TransferTask.WORKFLOW, "orders"));
    }

    @Test
    void aWorkflowTaskRowThatIsStaleWhenPolledIsDeletedNotRequeuedByEveryScan() throws Exception {
        startWithoutPushing("order-1");
        matching.push(history.loadTransferTasks(shards.shardIdOf("order-1")).get(0));
        jdbc.update("UPDATE workflow_executions SET state = 1"); // the run closed before any worker polled
        backdate();

        assertTrue(service.pollWorkflowTask(new PollTaskRequest("orders", "w")).isEmpty(), "a stale task is not handed out");

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class), "the stale row was deleted");
        scanner.scanOnce();
        assertEquals(0, matching.pending(TransferTask.WORKFLOW, "orders"), "nothing left for the scan to find");
    }

    @Test
    void anActivityRowThatIsStaleWhenPolledIsDeletedNotRequeuedByEveryScan() throws Exception {
        startWithoutPushing("order-1");
        matching.push(history.loadTransferTasks(shards.shardIdOf("order-1")).get(0));
        var wt = service.pollWorkflowTask(new PollTaskRequest("orders", "w")).orElseThrow();
        service.completeWorkflowTask(new dev.dwe.common.api.RespondWorkflowTaskCompletedRequest(wt.taskToken(), java.util.List.of(
                new dev.dwe.common.command.Command.ScheduleActivityTask("charge", TextNode.valueOf("in"),
                        new dev.dwe.common.RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 5),
                        new dev.dwe.common.ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60)), "payments"))));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class), "the activity task row");
        jdbc.update("UPDATE workflow_executions SET state = 1");
        backdate();

        assertTrue(service.pollActivityTask(new PollTaskRequest("payments", "w")).isEmpty());

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class), "the stale row was deleted");
    }

    @Test
    void aTaskTakenByASecondPollerAfterARequeueStaysBeingStartedUntilBothHaveReleasedIt() throws Exception {
        TransferTask task = startWithoutPushing("order-1");
        matching.push(task);
        matching.poll(TransferTask.WORKFLOW, "orders", Duration.ofSeconds(1)).orElseThrow(); // poller A
        matching.push(task);                                                                  // A's start failed: requeued ...
        matching.poll(TransferTask.WORKFLOW, "orders", Duration.ofSeconds(1)).orElseThrow(); // ... and poller B took it
        matching.release(task);                                                               // A's finally runs

        assertEquals(false, matching.pushIfAbsent(task), "B is still starting it: the scan must not queue a third copy");
        matching.release(task);
        assertEquals(true, matching.pushIfAbsent(task), "once both are done it may be queued again");
    }
}
