package dev.dwe.server.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.matching.MatchingService;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardManager;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * ADR-016: an outbox row is deleted only by the transaction that appends the task's Started
 * event, and a restarted server reloads every row still present. "Restart" here discards all
 * in-memory state (matching queues, the shard's range and allocator) and runs the same startup
 * path the server runs; the database is the only thing that survives.
 */
class TransferTaskRecoveryTest extends DbTest {

    @Autowired
    ShardManager shards;

    @Autowired
    MatchingService matching;

    @Autowired
    WorkflowService service;

    @BeforeEach
    void serverStarts() {
        shards.start();
    }

    private void crashAndRestart() {
        matching.reset(List.of()); // the process died: nothing in memory survives
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second'"); // its lease runs out
        shards.start();
    }

    private void startWorkflow(String id) {
        service.start(new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("in"), null, null));
    }

    @Test
    void aTaskCommittedButNeverPolledSurvivesARestart() throws Exception {
        startWorkflow("order-1");
        crashAndRestart();

        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"), "reloaded from the outbox");
        var polled = service.pollWorkflowTask(new PollTaskRequest("orders", "worker-1")).orElseThrow();

        assertEquals("placeOrder", polled.workflowType());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));
    }

    @Test
    void aTaskHandedToMatchingButWhoseStartedEventNeverCommittedSurvivesARestart() throws Exception {
        startWorkflow("order-1");
        // Matching hands the task out, then the server dies before the Started append commits.
        assertTrue(matching.poll(TransferTask.WORKFLOW, "orders", Duration.ZERO).isPresent());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));

        crashAndRestart();

        assertEquals(1, matching.pending(TransferTask.WORKFLOW, "orders"));
    }

    @Test
    void restartedWritesGetATaskIdAboveEverythingThePreviousOwnerIssued() {
        startWorkflow("order-1");
        long before = jdbc.queryForObject("SELECT max(task_id) FROM transfer_tasks", Long.class);

        crashAndRestart();
        startWorkflow("order-2");

        long after = jdbc.queryForObject("SELECT max(task_id) FROM transfer_tasks", Long.class);
        assertEquals(2, jdbc.queryForObject("SELECT range_id FROM shards", Long.class));
        assertTrue(after > before);
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));
    }
}
