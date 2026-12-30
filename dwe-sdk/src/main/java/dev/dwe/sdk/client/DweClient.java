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
import dev.dwe.common.api.TopologyResponse;
import dev.dwe.common.json.DweJson;
import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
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

    /** Where to ask when a server does not answer: the seeds given, then every owner a topology has named. Shared by {@link #at} copies. */
    private static final class Endpoints {
        final List<URI> seeds;
        final Set<URI> learned = new CopyOnWriteArraySet<>();

        Endpoints(List<URI> seeds) {
            this.seeds = List.copyOf(seeds);
        }
    }

    private final HttpClient http = HttpClient.newHttpClient();
    private final Endpoints endpoints;
    private final URI base;
    private final Duration requestTimeout;
    private final int startAttempts;
    private final Duration startRetryDelay;

    public DweClient(URI base, Duration requestTimeout) {
        this(List.of(base), requestTimeout);
    }

    /** Several seed servers: any of them can answer a topology read or a start, so one dead seed is not the end of the worker. */
    public DweClient(List<URI> seeds, Duration requestTimeout) {
        this(new Endpoints(seeds), seeds.get(0), requestTimeout, 5, Duration.ofMillis(500));
    }

    private DweClient(Endpoints endpoints, URI base, Duration requestTimeout, int startAttempts, Duration startRetryDelay) {
        this.endpoints = endpoints;
        this.base = base;
        this.requestTimeout = requestTimeout;
        this.startAttempts = startAttempts;
        this.startRetryDelay = startRetryDelay;
    }

    /** The same client, talking to another server. */
    public DweClient at(URI other) {
        return new DweClient(endpoints, other, requestTimeout, startAttempts, startRetryDelay);
    }

    /** How often {@link #startWorkflow} sends the same request again after a 503, and how long it waits between sends. */
    public DweClient withStartRetries(int attempts, Duration delay) {
        return new DweClient(endpoints, base, requestTimeout, attempts, delay);
    }

    public URI base() {
        return base;
    }

    /** The servers to try, in order: this client's own, then the seeds, then every owner seen in a topology. */
    private List<URI> candidates() {
        Set<URI> all = new LinkedHashSet<>();
        all.add(base);
        all.addAll(endpoints.seeds);
        all.addAll(endpoints.learned);
        return List.copyOf(all);
    }

    /**
     * Which servers own which shards right now. Asks the seeds and every owner seen so far until one answers;
     * throws the last failure if none does (or if a server has no such endpoint).
     */
    public TopologyResponse topology() {
        RuntimeException last = null;
        for (URI server : candidates()) {
            try {
                HttpRequest request = HttpRequest.newBuilder(server.resolve("/internal/topology")).timeout(requestTimeout).GET().build();
                TopologyResponse response = send(request, TopologyResponse.class).orElseThrow();
                for (TopologyResponse.Owner owner : response.owners()) {
                    endpoints.learned.add(URI.create(owner.address()));
                }
                return response;
            } catch (RuntimeException e) {
                last = e;
            }
        }
        throw last;
    }

    /**
     * A 503 (no owner for the shard right now, or it was just lost) is retried with the same request id, so a
     * retry can never start a second run: when the caller gave none, one is chosen before the first send.
     */
    public StartWorkflowResponse startWorkflow(StartWorkflowRequest request) {
        StartWorkflowRequest idempotent = request.requestId() != null ? request : new StartWorkflowRequest(
                request.workflowId(), request.workflowType(), request.taskQueue(), request.input(),
                UUID.randomUUID().toString(), request.runTimeout());
        for (int attempt = 1; ; attempt++) {
            try {
                return sendToAnyServer("/api/workflows", idempotent, StartWorkflowResponse.class);
            } catch (DweApiException e) {
                if (e.status() != 503 || attempt >= startAttempts) {
                    throw e;
                }
                try {
                    Thread.sleep(startRetryDelay.toMillis());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    /** A server that cannot be reached is skipped; an answer, including an error status, is final for this attempt. */
    private <R> R sendToAnyServer(String path, Object body, Class<R> type) {
        IllegalStateException last = null;
        for (URI server : candidates()) {
            try {
                return send(post(server, path, body), type).orElseThrow();
            } catch (IllegalStateException unreachable) {
                if (Thread.currentThread().isInterrupted()) {
                    throw unreachable;
                }
                last = unreachable;
            }
        }
        throw last;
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
        return post(base, path, body);
    }

    private HttpRequest post(URI server, String path, Object body) {
        try {
            return HttpRequest.newBuilder(server.resolve(path))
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
