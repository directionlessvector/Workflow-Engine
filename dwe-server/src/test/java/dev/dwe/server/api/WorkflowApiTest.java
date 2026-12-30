package dev.dwe.server.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.ErrorResponse;
import dev.dwe.common.api.GetHistoryResponse;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardManager;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** The whole server loop over HTTP against a real database. No worker SDK: the test is the worker. */
class WorkflowApiTest extends DbTest {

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

    private StartWorkflowResponse start(String workflowId, String requestId) {
        var response = rest.postForEntity("/api/workflows",
                new StartWorkflowRequest(workflowId, "placeOrder", "orders", TextNode.valueOf("in"), requestId, null),
                StartWorkflowResponse.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        return response.getBody();
    }

    private ResponseEntity<PollWorkflowTaskResponse> pollWorkflow() {
        return rest.postForEntity("/api/workflow-tasks/poll", new PollTaskRequest("orders", "worker-1"),
                PollWorkflowTaskResponse.class);
    }

    private ResponseEntity<PollActivityTaskResponse> pollActivity(String queue) {
        return rest.postForEntity("/api/activity-tasks/poll", new PollTaskRequest(queue, "worker-1"),
                PollActivityTaskResponse.class);
    }

    private ResponseEntity<String> respond(PollWorkflowTaskResponse task, Command... commands) {
        return rest.postForEntity("/api/workflow-tasks/complete",
                new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of(commands)), String.class);
    }

    private List<Event> history(String workflowId, StartWorkflowResponse run) {
        return rest.getForObject("/api/workflows/" + workflowId + "/runs/" + run.runId() + "/history",
                GetHistoryResponse.class).events();
    }

    private static List<String> names(List<Event> events) {
        return events.stream().map(e -> e.getClass().getSimpleName() + "#" + e.eventId()).toList();
    }

    private static Command schedule(String type, String queue) {
        return new Command.ScheduleActivityTask(type, TextNode.valueOf(type + "-in"), RETRY, TIMEOUTS, queue);
    }

    @Test
    void aStartedWorkflowIsPolledWithItsHistoryAndTheTaskRowIsConsumedByTheStartedEvent() {
        StartWorkflowResponse run = start("order-1", "req-1");
        assertTrue(run.started());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class),
                "the outbox row stays until the Started event is appended");

        var polled = pollWorkflow();

        assertEquals(HttpStatus.OK, polled.getStatusCode());
        PollWorkflowTaskResponse task = polled.getBody();
        assertEquals("placeOrder", task.workflowType());
        assertEquals(2, task.taskToken().scheduledEventId());
        assertEquals(List.of("WorkflowExecutionStarted#1", "WorkflowTaskScheduled#2", "WorkflowTaskStarted#3"),
                names(task.history()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));
        assertEquals(4L, jdbc.queryForObject("SELECT next_event_id FROM workflow_executions", Long.class));
    }

    @Test
    void aRepeatedRequestIdReturnsTheSameRunAndCreatesNoSecondTask() {
        StartWorkflowResponse first = start("order-1", "req-1");

        StartWorkflowResponse retry = start("order-1", "req-1");

        assertEquals(first.runId(), retry.runId());
        assertEquals(false, retry.started());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));
    }

    @Test
    void aSecondLiveRunIsAConflictAndSoIsARequestIdReusedForAnotherWorkflow() {
        start("order-1", "req-1");

        var running = rest.postForEntity("/api/workflows",
                new StartWorkflowRequest("order-1", "placeOrder", "orders", null, "req-2", null), ErrorResponse.class);
        var reused = rest.postForEntity("/api/workflows",
                new StartWorkflowRequest("order-2", "placeOrder", "orders", null, "req-1", null), ErrorResponse.class);

        assertEquals(HttpStatus.CONFLICT, running.getStatusCode());
        assertEquals("ALREADY_RUNNING", running.getBody().code());
        assertEquals(HttpStatus.CONFLICT, reused.getStatusCode());
        assertEquals("REQUEST_ID_CONFLICT", reused.getBody().code());
    }

    @Test
    void aPollWithNothingToDoLongPollsThenReturnsNoContent() {
        long start = System.nanoTime();

        var polled = pollWorkflow();

        assertEquals(HttpStatus.NO_CONTENT, polled.getStatusCode());
        assertTrue((System.nanoTime() - start) / 1_000_000 >= 400, "it must wait out the poll timeout");
    }

    @Test
    void aWorkflowWithOneActivityRunsToCompletionOverHttp() {
        StartWorkflowResponse run = start("order-1", "req-1");

        PollWorkflowTaskResponse wt1 = pollWorkflow().getBody();
        assertEquals(HttpStatus.OK, respond(wt1, schedule("charge", "payments")).getStatusCode());

        PollActivityTaskResponse activity = pollActivity("payments").getBody();
        assertEquals("charge", activity.activityType());
        assertEquals(TextNode.valueOf("charge-in"), activity.input());
        assertEquals(5, activity.taskToken().scheduledEventId());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));

        var completed = rest.postForEntity("/api/activity-tasks/complete",
                new RespondActivityTaskCompletedRequest(activity.taskToken(), TextNode.valueOf("charged")), String.class);
        assertEquals(HttpStatus.OK, completed.getStatusCode());

        PollWorkflowTaskResponse wt2 = pollWorkflow().getBody();
        assertEquals(List.of(
                "WorkflowExecutionStarted#1", "WorkflowTaskScheduled#2", "WorkflowTaskStarted#3", "WorkflowTaskCompleted#4",
                "ActivityTaskScheduled#5", "ActivityTaskStarted#6", "ActivityTaskCompleted#7", "WorkflowTaskScheduled#8",
                "WorkflowTaskStarted#9"), names(wt2.history()));

        assertEquals(HttpStatus.OK, respond(wt2, new Command.CompleteWorkflowExecution(TextNode.valueOf("done"))).getStatusCode());

        List<Event> full = history("order-1", run);
        assertEquals("WorkflowTaskCompleted#10", names(full).get(9));
        assertEquals("WorkflowExecutionCompleted#11", names(full).get(10));
        assertEquals(11, full.size());
        assertEquals(1, jdbc.queryForObject("SELECT state FROM workflow_executions", Integer.class));
    }

    @Test
    void anInvalidCommandIsRejectedAndNothingIsAppended() {
        StartWorkflowResponse run = start("order-1", "req-1");
        PollWorkflowTaskResponse wt = pollWorkflow().getBody();

        var response = rest.postForEntity("/api/workflow-tasks/complete",
                new RespondWorkflowTaskCompletedRequest(wt.taskToken(),
                        List.of(schedule("charge", "payments"), new Command.CancelTimer("t"))),
                ErrorResponse.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals("INVALID_COMMAND", response.getBody().code());
        var events = history("order-1", run);
        assertEquals(4, events.size(), "only the task failure: not even the valid first command was appended");
        assertTrue(events.get(3) instanceof Event.WorkflowTaskFailed, "the bad batch fails the task, which will be retried");
        assertEquals(5L, jdbc.queryForObject("SELECT next_event_id FROM workflow_executions", Long.class));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM transfer_tasks", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM timer_tasks WHERE kind = 7", Integer.class));
    }

    @Test
    void respondingTwiceToOneWorkflowTaskIsRefusedTheSecondTime() {
        StartWorkflowResponse run = start("order-1", "req-1");
        PollWorkflowTaskResponse wt = pollWorkflow().getBody();
        assertEquals(HttpStatus.OK, respond(wt, schedule("charge", "payments")).getStatusCode());

        var again = rest.postForEntity("/api/workflow-tasks/complete",
                new RespondWorkflowTaskCompletedRequest(wt.taskToken(), List.of(schedule("charge", "payments"))),
                ErrorResponse.class);

        assertEquals(HttpStatus.CONFLICT, again.getStatusCode());
        assertEquals("STALE_TASK", again.getBody().code());
        assertEquals(5, history("order-1", run).size());
    }

    @Test
    void completingAnActivityTwiceIsRefusedTheSecondTime() {
        start("order-1", "req-1");
        respond(pollWorkflow().getBody(), schedule("charge", "payments"));
        PollActivityTaskResponse activity = pollActivity("payments").getBody();
        var done = new RespondActivityTaskCompletedRequest(activity.taskToken(), TextNode.valueOf("ok"));
        assertEquals(HttpStatus.OK, rest.postForEntity("/api/activity-tasks/complete", done, String.class).getStatusCode());

        var again = rest.postForEntity("/api/activity-tasks/complete", done, ErrorResponse.class);

        assertEquals(HttpStatus.CONFLICT, again.getStatusCode());
        assertEquals("STALE_TASK", again.getBody().code());
        assertNotNull(again.getBody().message());
    }
}
