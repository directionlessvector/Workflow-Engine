package dev.dwe.common.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The worker and the server only ever meet over these types, so each must survive the wire. */
class ApiJsonTest {

    private static final UUID RUN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final Instant T = Instant.parse("2026-01-02T03:04:05.123Z");
    private static final TaskToken TOKEN = new TaskToken(3, "order-1", RUN, 5, 2);
    private static final JsonNode INPUT = TextNode.valueOf("order-1");

    private static <T> T roundTrip(T value, Class<T> type) throws Exception {
        String json = DweJson.mapper().writeValueAsString(value);
        return DweJson.mapper().readValue(json, type);
    }

    @Test
    void startRequestRoundTripsWithAndWithoutOptionalFields() throws Exception {
        var full = new StartWorkflowRequest("order-1", "placeOrder", "orders", INPUT, "req-1", Duration.ofHours(1));
        var bare = new StartWorkflowRequest("order-1", "placeOrder", "orders", INPUT, null, null);
        assertEquals(full, roundTrip(full, StartWorkflowRequest.class));
        assertEquals(bare, roundTrip(bare, StartWorkflowRequest.class));
    }

    @Test
    void startResponseRoundTrips() throws Exception {
        var response = new StartWorkflowResponse(RUN, false);
        assertEquals(response, roundTrip(response, StartWorkflowResponse.class));
    }

    @Test
    void workflowTaskCarriesItsHistoryWithTypeDiscriminators() throws Exception {
        var history = List.<Event>of(
                new Event.WorkflowExecutionStarted(1, T, "placeOrder", "orders", INPUT, null),
                new Event.WorkflowTaskScheduled(2, T, "orders"));
        var task = new PollWorkflowTaskResponse(TOKEN, "placeOrder", history);

        String json = DweJson.mapper().writeValueAsString(task);

        assertTrue(json.contains("\"type\":\"WorkflowExecutionStarted\""));
        assertEquals(task, DweJson.mapper().readValue(json, PollWorkflowTaskResponse.class));
    }

    @Test
    void workflowTaskCompletionCarriesItsCommandsWithTypeDiscriminators() throws Exception {
        var commands = List.<Command>of(new Command.CompleteWorkflowExecution(TextNode.valueOf("done")));
        var request = new RespondWorkflowTaskCompletedRequest(TOKEN, commands);

        String json = DweJson.mapper().writeValueAsString(request);

        assertTrue(json.contains("\"type\":\"CompleteWorkflowExecution\""));
        assertEquals(request, DweJson.mapper().readValue(json, RespondWorkflowTaskCompletedRequest.class));
    }

    @Test
    void activityTaskAndItsCompletionRoundTrip() throws Exception {
        var task = new PollActivityTaskResponse(TOKEN, "charge", INPUT, "run:5", 2);
        var done = new RespondActivityTaskCompletedRequest(TOKEN, TextNode.valueOf("ok"));
        assertEquals(task, roundTrip(task, PollActivityTaskResponse.class));
        assertEquals(done, roundTrip(done, RespondActivityTaskCompletedRequest.class));
    }

    @Test
    void pollRequestsRoundTrip() throws Exception {
        var workflowPoll = new PollTaskRequest("orders", "worker-1");
        assertEquals(workflowPoll, roundTrip(workflowPoll, PollTaskRequest.class));
    }

    @Test
    void historyResponseRoundTrips() throws Exception {
        var response = new GetHistoryResponse(List.of(new Event.WorkflowTaskScheduled(2, T, "orders")));
        assertEquals(response, roundTrip(response, GetHistoryResponse.class));
    }

    @Test
    void theTokenCarriesTheAttemptSoALateReportFromAnEarlierAttemptCanBeRefused() throws Exception {
        assertEquals(2, roundTrip(TOKEN, TaskToken.class).attempt());
        assertTrue(DweJson.mapper().writeValueAsString(TOKEN).contains("\"attempt\":2"));
    }

    @Test
    void theActivityTaskCarriesTheIdempotencyKeyAndTheAttempt() throws Exception {
        var task = new PollActivityTaskResponse(TOKEN, "charge", INPUT, "run:5", 2);
        var read = roundTrip(task, PollActivityTaskResponse.class);
        assertEquals("run:5", read.idempotencyKey());
        assertEquals(2, read.attempt());
    }

    @Test
    void failureReportsRoundTrip() throws Exception {
        var failure = new Failure("IllegalStateException", "card declined", "at X.y(X.java:1)");
        var activity = new RespondActivityTaskFailedRequest(TOKEN, failure);
        var workflow = new RespondWorkflowTaskFailedRequest(TOKEN, failure);
        assertEquals(activity, roundTrip(activity, RespondActivityTaskFailedRequest.class));
        assertEquals(workflow, roundTrip(workflow, RespondWorkflowTaskFailedRequest.class));
    }
}
