package dev.dwe.sdk.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.TaskToken;
import dev.dwe.common.api.TopologyResponse;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.client.DweApiException;
import dev.dwe.sdk.client.DweClient;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A worker against several in-process stub servers: it finds the owners from the topology and polls each one. */
@Timeout(60)
class TopologyPollingTest {

    private static final TaskToken TOKEN = new TaskToken(0, "order-1", UUID.fromString("11111111-2222-3333-4444-555555555555"), 2, 1);
    private static final WorkerOptions FAST = new WorkerOptions(0, Duration.ofMillis(50), Duration.ofMillis(200));

    /** One scripted server. Polls hold for 100 ms and answer 204, unless a task is on offer. */
    static final class Stub implements AutoCloseable {
        final HttpServer server;
        final AtomicInteger workflowPolls = new AtomicInteger();
        final AtomicInteger activityPolls = new AtomicInteger();
        final AtomicInteger topologyFetches = new AtomicInteger();
        final AtomicInteger failCalls = new AtomicInteger();
        final List<String> startBodies = new CopyOnWriteArrayList<>();
        volatile Supplier<TopologyResponse> topology = () -> new TopologyResponse(2, List.of());
        volatile boolean alwaysOfferATask;
        final AtomicInteger offers = new AtomicInteger();
        volatile boolean blockPolls;
        final CountDownLatch pollBlocked = new CountDownLatch(1);
        volatile int[] startStatuses = {200};
        final AtomicInteger starts = new AtomicInteger();

        Stub() throws IOException {
            server = HttpServer.create(new InetSocketAddress(0), 0);
            server.createContext("/internal/topology", x -> {
                topologyFetches.incrementAndGet();
                json(x, 200, topology.get());
            });
            server.createContext("/api/workflow-tasks/poll", x -> {
                workflowPolls.incrementAndGet();
                x.getRequestBody().readAllBytes();
                if (blockPolls) {
                    pollBlocked.countDown();
                    sleep(30_000);
                }
                if (alwaysOfferATask || offers.getAndDecrement() > 0) {
                    json(x, 200, new PollWorkflowTaskResponse(TOKEN, "NoSuchWorkflowType", List.of()));
                    return;
                }
                sleep(100);
                x.sendResponseHeaders(204, -1);
                x.close();
            });
            server.createContext("/api/activity-tasks/poll", x -> {
                activityPolls.incrementAndGet();
                x.getRequestBody().readAllBytes();
                sleep(100);
                x.sendResponseHeaders(204, -1);
                x.close();
            });
            server.createContext("/api/workflow-tasks/fail", x -> {
                failCalls.incrementAndGet();
                x.getRequestBody().readAllBytes();
                x.sendResponseHeaders(200, -1);
                x.close();
            });
            server.createContext("/api/workflows", x -> {
                startBodies.add(new String(x.getRequestBody().readAllBytes()));
                int status = startStatuses[Math.min(starts.getAndIncrement(), startStatuses.length - 1)];
                if (status == 200) {
                    json(x, 200, new dev.dwe.common.api.StartWorkflowResponse(UUID.randomUUID(), true));
                } else {
                    json(x, status, new dev.dwe.common.api.ErrorResponse(status == 503 ? "SHARD_UNAVAILABLE" : "ALREADY_RUNNING", "scripted"));
                }
            });
            server.start();
        }

        URI uri() {
            return URI.create("http://localhost:" + server.getAddress().getPort());
        }

        String address() {
            return uri().toString();
        }

        @Override
        public void close() {
            server.stop(0);
        }

        private static void json(HttpExchange x, int status, Object body) throws IOException {
            byte[] bytes = DweJson.mapper().writeValueAsBytes(body);
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(status, bytes.length);
            x.getResponseBody().write(bytes);
            x.close();
        }

        private static void sleep(long ms) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private final List<AutoCloseable> toClose = new CopyOnWriteArrayList<>();

    private Stub stub() throws IOException {
        Stub s = new Stub();
        toClose.add(s);
        return s;
    }

    private Worker worker(URI seed, WorkerOptions options) {
        Worker w = new Worker(new DweClient(seed, Duration.ofSeconds(5)), "orders", "w1", options);
        toClose.add(w);
        return w;
    }

    @AfterEach
    void close() throws Exception {
        for (AutoCloseable c : toClose) {
            c.close();
        }
    }

    private static void await(BooleanSupplier condition, String what) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out waiting for " + what);
            }
            Thread.sleep(20);
        }
    }

    @Test
    void aWorkerPollsEveryOwnerAndGetsTheTaskFromTheOneThatHasIt() throws Exception {
        Stub a = stub();
        Stub b = stub();
        a.topology = () -> new TopologyResponse(2, List.of(
                new TopologyResponse.Owner(a.address(), List.of(0)), new TopologyResponse.Owner(b.address(), List.of(1))));
        b.offers.set(1);

        worker(a.uri(), FAST).start();

        await(() -> b.failCalls.get() == 1, "the task from B to be answered");
        await(() -> a.workflowPolls.get() > 0 && b.workflowPolls.get() > 0, "both owners to be polled");
        await(() -> a.activityPolls.get() > 0 && b.activityPolls.get() > 0, "both owners to be polled for activities");
        assertEquals(0, a.failCalls.get(), "the answer goes to the owner the task came from");
    }

    @Test
    void aWorkerWhoseOwnerDiesMidPollRereadsTheTopology() throws Exception {
        Stub seed = stub();
        Stub dying = stub();
        Stub replacement = stub();
        dying.blockPolls = true; // its poll is in flight (a long poll) when it dies
        seed.topology = () -> new TopologyResponse(1, List.of(new TopologyResponse.Owner(dying.address(), List.of(0))));
        worker(seed.uri(), new WorkerOptions(0, Duration.ofMillis(50), Duration.ofHours(1))).start(); // no timed refresh: only an error can trigger one
        assertTrue(dying.pollBlocked.await(10, TimeUnit.SECONDS), "the worker never polled the first owner");
        int fetchesBefore = seed.topologyFetches.get();

        seed.topology = () -> new TopologyResponse(1, List.of(new TopologyResponse.Owner(replacement.address(), List.of(0))));
        dying.close(); // the connection drops under the poll

        await(() -> replacement.workflowPolls.get() > 0, "the worker to move to the replacement owner");
        assertTrue(seed.topologyFetches.get() > fetchesBefore, "it must have re-read the topology");
    }

    @Test
    void aWorkerFallsBackToTheServerItWasGivenWhenThereIsNoTopology() throws Exception {
        Stub only = stub();
        only.topology = () -> {
            throw new IllegalStateException("no topology endpoint"); // the stub answers 500
        };
        only.offers.set(1);

        worker(only.uri(), FAST).start();

        await(() -> only.failCalls.get() == 1, "the task to be answered by the only server");
    }

    /** An address nothing listens on: connecting is refused at once. */
    private static URI deadAddress() throws IOException {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return URI.create("http://localhost:" + socket.getLocalPort());
        }
    }

    private Worker workerWithSeeds(List<URI> seeds, WorkerOptions options) {
        Worker w = new Worker(new DweClient(seeds, Duration.ofSeconds(5)), "orders", "w1", options);
        toClose.add(w);
        return w;
    }

    @Test
    void aWorkerWhoseFirstSeedIsDeadReadsTheTopologyFromTheNextSeed() throws Exception {
        Stub live = stub();
        Stub other = stub();
        live.topology = () -> new TopologyResponse(2, List.of(
                new TopologyResponse.Owner(live.address(), List.of(0)), new TopologyResponse.Owner(other.address(), List.of(1))));

        workerWithSeeds(List.of(deadAddress(), live.uri()), FAST).start();

        await(() -> live.workflowPolls.get() > 0 && other.workflowPolls.get() > 0, "both owners to be polled");
    }

    @Test
    void aWorkerFindsAnOwnerItHasNeverPolledThroughAnOwnerItKnowsWhenEverySeedIsDead() throws Exception {
        Stub seed = stub();
        Stub known = stub();
        Stub moved = stub();
        seed.topology = () -> new TopologyResponse(2, List.of(
                new TopologyResponse.Owner(seed.address(), List.of(0)), new TopologyResponse.Owner(known.address(), List.of(1))));
        workerWithSeeds(List.of(deadAddress(), seed.uri()), new WorkerOptions(0, Duration.ofMillis(50), Duration.ofHours(1))).start();
        await(() -> seed.workflowPolls.get() > 0 && known.workflowPolls.get() > 0, "both owners to be polled");

        // The seed dies and its shard moves to a server the worker has never heard of; only an owner it has seen knows.
        known.topology = () -> new TopologyResponse(2, List.of(
                new TopologyResponse.Owner(known.address(), List.of(1)), new TopologyResponse.Owner(moved.address(), List.of(0))));
        seed.close();

        await(() -> moved.workflowPolls.get() > 0, "the worker to find the server that took the shard");
    }

    @Test
    void startWorkflowTriesTheNextSeedWhenTheFirstIsDead() throws Exception {
        Stub live = stub();
        var client = new DweClient(List.of(deadAddress(), live.uri()), Duration.ofSeconds(5)).withStartRetries(3, Duration.ofMillis(10));

        var response = client.startWorkflow(new StartWorkflowRequest("o", "t", "q", null, "r", null));

        assertNotNull(response.runId());
        assertEquals(1, live.startBodies.size());
    }

    @Test
    void startRetriesOn503UsingTheSameRequestId() throws Exception {
        Stub s = stub();
        s.startStatuses = new int[] {503, 503, 200};
        var client = new DweClient(s.uri(), Duration.ofSeconds(5)).withStartRetries(5, Duration.ofMillis(20));

        var response = client.startWorkflow(new StartWorkflowRequest("order-1", "placeOrder", "orders", TextNode.valueOf("in"), null, null));

        assertNotNull(response.runId());
        assertEquals(3, s.startBodies.size());
        JsonNode first = DweJson.mapper().readTree(s.startBodies.get(0));
        assertTrue(first.hasNonNull("requestId"), "the client supplies a request id so that a retry cannot start a second run");
        for (String body : s.startBodies) {
            assertEquals(first.get("requestId"), DweJson.mapper().readTree(body).get("requestId"));
        }
    }

    @Test
    void startGivesUpAfterTheConfiguredAttempts() throws Exception {
        Stub s = stub();
        s.startStatuses = new int[] {503};
        var client = new DweClient(s.uri(), Duration.ofSeconds(5)).withStartRetries(3, Duration.ofMillis(10));

        var e = assertThrows(DweApiException.class,
                () -> client.startWorkflow(new StartWorkflowRequest("o", "t", "q", null, "r", null)));

        assertEquals(503, e.status());
        assertEquals(3, s.startBodies.size());
    }

    @Test
    void aConflictIsNotRetried() throws Exception {
        Stub s = stub();
        s.startStatuses = new int[] {409};
        var client = new DweClient(s.uri(), Duration.ofSeconds(5)).withStartRetries(5, Duration.ofMillis(10));

        assertThrows(DweApiException.class, () -> client.startWorkflow(new StartWorkflowRequest("o", "t", "q", null, "r", null)));

        assertEquals(1, s.startBodies.size());
    }

    @Test
    void maxWorkflowTasksCountsAcrossAllLoops() throws Exception {
        Stub a = stub();
        Stub b = stub();
        a.alwaysOfferATask = true;
        b.alwaysOfferATask = true;
        a.topology = () -> new TopologyResponse(2, List.of(
                new TopologyResponse.Owner(a.address(), List.of(0)), new TopologyResponse.Owner(b.address(), List.of(1))));

        worker(a.uri(), new WorkerOptions(3, Duration.ofMillis(50), Duration.ofMillis(200))).start();

        await(() -> a.failCalls.get() + b.failCalls.get() >= 3, "three tasks to be taken");
        Thread.sleep(600);
        assertEquals(3, a.failCalls.get() + b.failCalls.get(), "the limit is for the worker, not for each owner");
        int polls = a.workflowPolls.get() + b.workflowPolls.get();
        Thread.sleep(400);
        assertEquals(polls, a.workflowPolls.get() + b.workflowPolls.get(), "no workflow polls after the limit");
    }
}
