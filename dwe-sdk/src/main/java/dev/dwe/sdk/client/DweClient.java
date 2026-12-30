package dev.dwe.sdk.client;

import dev.dwe.common.api.ErrorResponse;
import dev.dwe.common.api.GetHistoryResponse;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.common.json.DweJson;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * The SDK's whole view of the server: HTTP/JSON over the types in dwe-common (ADR-017), using
 * only the JDK's HttpClient. Polls are long polls, so {@code requestTimeout} must exceed the
 * server's poll timeout.
 */
public final class DweClient {

    private final HttpClient http = HttpClient.newHttpClient();
    private final URI base;
    private final Duration requestTimeout;

    public DweClient(URI base, Duration requestTimeout) {
        this.base = base;
        this.requestTimeout = requestTimeout;
    }

    public StartWorkflowResponse startWorkflow(StartWorkflowRequest request) {
        return send(post("/api/workflows", request), StartWorkflowResponse.class).orElseThrow();
    }

    public GetHistoryResponse getHistory(String workflowId, UUID runId) {
        HttpRequest request = HttpRequest.newBuilder(base.resolve("/api/workflows/" + workflowId + "/runs/" + runId + "/history"))
                .timeout(requestTimeout).GET().build();
        return send(request, GetHistoryResponse.class).orElseThrow();
    }

    /** Empty when the long poll timed out with nothing to do. */
    public Optional<PollWorkflowTaskResponse> pollWorkflowTask(PollTaskRequest request) {
        return send(post("/api/workflow-tasks/poll", request), PollWorkflowTaskResponse.class);
    }

    public void completeWorkflowTask(RespondWorkflowTaskCompletedRequest request) {
        send(post("/api/workflow-tasks/complete", request), Void.class);
    }

    public void failWorkflowTask(RespondWorkflowTaskFailedRequest request) {
        send(post("/api/workflow-tasks/fail", request), Void.class);
    }

    public void failActivityTask(RespondActivityTaskFailedRequest request) {
        send(post("/api/activity-tasks/fail", request), Void.class);
    }

    public Optional<PollActivityTaskResponse> pollActivityTask(PollTaskRequest request) {
        return send(post("/api/activity-tasks/poll", request), PollActivityTaskResponse.class);
    }

    public void completeActivityTask(RespondActivityTaskCompletedRequest request) {
        send(post("/api/activity-tasks/complete", request), Void.class);
    }

    private HttpRequest post(String path, Object body) {
        try {
            return HttpRequest.newBuilder(base.resolve(path))
                    .timeout(requestTimeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(DweJson.mapper().writeValueAsBytes(body)))
                    .build();
        } catch (IOException e) {
            throw new IllegalStateException("cannot serialize request", e);
        }
    }

    private <R> Optional<R> send(HttpRequest request, Class<R> type) {
        try {
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 204) {
                return Optional.empty();
            }
            if (status >= 400) {
                throw error(status, response.body());
            }
            if (type == Void.class || response.body().length == 0) {
                return Optional.empty();
            }
            return Optional.of(DweJson.mapper().readValue(response.body(), type));
        } catch (IOException e) {
            throw new IllegalStateException("request to " + request.uri() + " failed: " + e, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }

    private static DweApiException error(int status, byte[] body) {
        try {
            ErrorResponse error = DweJson.mapper().readValue(body, ErrorResponse.class);
            return new DweApiException(status, error.code(), error.message());
        } catch (IOException notJson) {
            return new DweApiException(status, null, new String(body));
        }
    }
}
