package dev.dwe.server.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.Failure;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.ErrorResponse;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.common.command.Command;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardManager;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

/**
 * The forwarder gives up with a 503 when it does not know whether the owner committed, and the caller sends the same
 * request again. This is what that second send does when the first one had in fact committed: nothing. For each of
 * start, workflow-task complete and fail, and activity fail, the whole stored state (history, outbox, timers,
 * activity rows) is identical before and after the repeat.
 */
class RetryAfterCommitTest extends DbTest {

    private static final RetryPolicy RETRY = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 5);
    private static final ActivityTimeouts TIMEOUTS = new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60));

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ShardManager shards;

    @BeforeEach
    void serverStarts() {
        shards.start();
    }

    /** Everything a repeated request could change, as comparable values. */
    private Map<String, Object> snapshot() {
        return Map.of(
                "history", jdbc.queryForList("SELECT * FROM history_events ORDER BY workflow_id, run_id, event_id").toString(),
                "execution", jdbc.queryForList("SELECT * FROM workflow_executions").toString(),
                "transfer", jdbc.queryForList("SELECT * FROM transfer_tasks ORDER BY 1, 2, 3").toString(),
                "timers", jdbc.queryForList("SELECT * FROM timer_tasks ORDER BY 1, 2, 3").toString(),
                "activities", jdbc.queryForList("SELECT * FROM activity_state ORDER BY 1, 2, 3").toString());
    }

    private StartWorkflowResponse start(String requestId) {
        return rest.postForEntity("/api/workflows",
                new StartWorkflowRequest("order-1", "placeOrder", "orders", TextNode.valueOf("in"), requestId, null),
                StartWorkflowResponse.class).getBody();
    }

    private PollWorkflowTaskResponse pollWorkflow() {
        return rest.postForEntity("/api/workflow-tasks/poll", new PollTaskRequest("orders", "w"), PollWorkflowTaskResponse.class).getBody();
    }

    private static Command schedule() {
        return new Command.ScheduleActivityTask("charge", TextNode.valueOf("in"), RETRY, TIMEOUTS, "payments");
    }

    private void assertStaleAndNothingChanged(String path, Object request) {
        var before = snapshot();
        var again = rest.postForEntity(path, request, ErrorResponse.class);
        assertEquals(HttpStatus.CONFLICT, again.getStatusCode(), path);
        assertEquals("STALE_TASK", again.getBody().code());
        assertEquals(before, snapshot(), "the repeat changed stored state");
    }

    @Test
    void aRepeatedStartWithTheSameRequestIdReturnsTheSameRunAndChangesNothing() {
        var first = start("req-1");
        var before = snapshot();

        var again = start("req-1");

        assertEquals(first.runId(), again.runId());
        assertEquals(false, again.started());
        assertEquals(before, snapshot());
    }

    @Test
    void aRepeatedWorkflowTaskCompleteIsStaleAndChangesNothing() {
        start("req-1");
        var task = pollWorkflow();
        var request = new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of(schedule()));
        assertEquals(HttpStatus.OK, rest.postForEntity("/api/workflow-tasks/complete", request, String.class).getStatusCode());

        assertStaleAndNothingChanged("/api/workflow-tasks/complete", request);
    }

    @Test
    void aRepeatedWorkflowTaskFailIsStaleAndChangesNothing() {
        start("req-1");
        var task = pollWorkflow();
        var request = new RespondWorkflowTaskFailedRequest(task.taskToken(), new Failure("T", "boom", null));
        assertEquals(HttpStatus.OK, rest.postForEntity("/api/workflow-tasks/fail", request, String.class).getStatusCode());

        assertStaleAndNothingChanged("/api/workflow-tasks/fail", request);
    }

    @Test
    void aRepeatedActivityFailIsStaleAndChangesNothing() {
        start("req-1");
        rest.postForEntity("/api/workflow-tasks/complete",
                new RespondWorkflowTaskCompletedRequest(pollWorkflow().taskToken(), List.of(schedule())), String.class);
        PollActivityTaskResponse activity = rest.postForEntity("/api/activity-tasks/poll", new PollTaskRequest("payments", "w"),
                PollActivityTaskResponse.class).getBody();
        var request = new RespondActivityTaskFailedRequest(activity.taskToken(), new Failure("T", "boom", null));
        assertEquals(HttpStatus.OK, rest.postForEntity("/api/activity-tasks/fail", request, String.class).getStatusCode());

        assertStaleAndNothingChanged("/api/activity-tasks/fail", request);
    }

    @Test
    void aRepeatedActivityCompleteIsStaleAndChangesNothing() {
        start("req-1");
        rest.postForEntity("/api/workflow-tasks/complete",
                new RespondWorkflowTaskCompletedRequest(pollWorkflow().taskToken(), List.of(schedule())), String.class);
        PollActivityTaskResponse activity = rest.postForEntity("/api/activity-tasks/poll", new PollTaskRequest("payments", "w"),
                PollActivityTaskResponse.class).getBody();
        var request = new dev.dwe.common.api.RespondActivityTaskCompletedRequest(activity.taskToken(), TextNode.valueOf("ok"));
        assertEquals(HttpStatus.OK, rest.postForEntity("/api/activity-tasks/complete", request, String.class).getStatusCode());

        assertStaleAndNothingChanged("/api/activity-tasks/complete", request);
    }
}
