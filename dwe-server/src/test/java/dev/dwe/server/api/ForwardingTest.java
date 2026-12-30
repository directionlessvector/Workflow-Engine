package dev.dwe.server.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariDataSource;
import dev.dwe.common.Failure;
import dev.dwe.common.api.ErrorResponse;
import dev.dwe.common.api.GetHistoryResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.RespondWorkflowTaskFailedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.DbTest;
import dev.dwe.server.DweServerApplication;
import dev.dwe.server.shard.OwnerDirectory;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.shard.ShardRouter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

/**
 * Two real servers over one database, two shards. Server A is the test's own Spring context, B a second one on
 * another port. Neither fair share nor the background acquire loop is allowed to move shards behind the test's
 * back: ownership is set up by hand, then requests go to the wrong server on purpose.
 */
@TestPropertySource(properties = {
    "dwe.shard.count=2", "dwe.cluster.size=2", "dwe.shard.fair-share-window=0s", "dwe.shard.acquire-interval=1h",
    "dwe.directory.max-age=30s", "dwe.forward.deadline=1500ms"
})
class ForwardingTest extends DbTest {

    private static final ShardRouter ROUTER = new ShardRouter(2);

    @Autowired
    TestRestTemplate rest; // talks to A

    @Autowired
    ShardManager a;

    @Autowired
    OwnerDirectory directory; // A's, cached across tests: each test starts with a B on a new port

    private ConfigurableApplicationContext bContext;
    private ShardManager b;
    private String bUrl;
    private final TestRestTemplate toB = new TestRestTemplate();
    private HttpServer stub;

    @BeforeEach
    void twoServers() throws Exception {
        int port = freePort();
        bUrl = "http://localhost:" + port;
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        bContext = new SpringApplicationBuilder(DweServerApplication.class).run(
                "--server.port=" + port, "--dwe.server.address=" + bUrl,
                "--spring.datasource.url=" + pool.getJdbcUrl(), "--spring.datasource.username=" + pool.getUsername(),
                "--spring.datasource.password=" + pool.getPassword(), "--dwe.shard.auto-start=false",
                "--dwe.timer.dispatcher=false", "--dwe.matching.poll-timeout=500ms", "--dwe.shard.count=2",
                "--dwe.cluster.size=2", "--dwe.shard.fair-share-window=0s", "--dwe.shard.acquire-interval=1h",
                "--dwe.directory.max-age=30s", "--spring.main.banner-mode=off");
        b = bContext.getBean(ShardManager.class);
        // A takes both shards (no cap), then gives shard 1 to B: A owns {0}, B owns {1}
        a.start();
        a.relinquish(1, "test setup");
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 1");
        b.start();
        assertEquals(java.util.Set.of(0), a.ownedShardIds());
        assertEquals(java.util.Set.of(1), b.ownedShardIds());
        directory.invalidate(1);
    }

    @AfterEach
    void stop() {
        if (stub != null) {
            stub.stop(0);
        }
        if (bContext != null) {
            bContext.close();
        }
    }

    private static int freePort() throws Exception {
        try (var s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private static String idOn(int shard) {
        return idOn(shard, 0);
    }

    private static String idOn(int shard, int skip) {
        for (int i = 0; ; i++) {
            if (ROUTER.shardOf("wf-" + i) == shard && skip-- == 0) {
                return "wf-" + i;
            }
        }
    }

    private static StartWorkflowRequest request(String id, String requestId) {
        return new StartWorkflowRequest(id, "placeOrder", "orders", TextNode.valueOf("in"), requestId, null);
    }

    @Test
    void startOnTheWrongServerIsForwardedAndAnswersLikeTheOwner() {
        String id = idOn(1);

        var viaA = rest.postForEntity("/api/workflows", request(id, "req-1"), StartWorkflowResponse.class);

        assertEquals(HttpStatus.OK, viaA.getStatusCode());
        assertTrue(viaA.getBody().started());
        assertEquals(1, jdbc.queryForObject("SELECT shard_id FROM workflow_executions WHERE workflow_id = ?", Integer.class, id));
        var viaB = toB.postForEntity(bUrl + "/api/workflows", request(id, "req-1"), StartWorkflowResponse.class);
        assertEquals(viaA.getBody().runId(), viaB.getBody().runId(), "one run, however it was reached");
        assertEquals(false, viaB.getBody().started());
    }

    @Test
    void startOnTheOwnerIsHandledLocally() {
        var viaA = rest.postForEntity("/api/workflows", request(idOn(0), "req-0"), StartWorkflowResponse.class);

        assertEquals(HttpStatus.OK, viaA.getStatusCode());
        assertEquals(0, jdbc.queryForObject("SELECT shard_id FROM workflow_executions", Integer.class));
    }

    private PollWorkflowTaskResponse pollOnB() {
        var polled = toB.postForEntity(bUrl + "/api/workflow-tasks/poll", new PollTaskRequest("orders", "w"), PollWorkflowTaskResponse.class);
        assertEquals(HttpStatus.OK, polled.getStatusCode());
        return polled.getBody();
    }

    @Test
    void completeAndFailAreRoutedByTheTokensShard() {
        String done = idOn(1);
        var run = toB.postForEntity(bUrl + "/api/workflows", request(done, "r1"), StartWorkflowResponse.class).getBody();
        PollWorkflowTaskResponse task = pollOnB();
        assertEquals(1, task.taskToken().shardId());

        var completed = rest.postForEntity("/api/workflow-tasks/complete", // to A, which does not own shard 1
                new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of(new Command.CompleteWorkflowExecution(TextNode.valueOf("ok")))),
                String.class);

        assertEquals(HttpStatus.OK, completed.getStatusCode());
        assertTrue(history(done, run).stream().anyMatch(e -> e instanceof Event.WorkflowExecutionCompleted));

        String other = idOn(1, 1); // a second id on shard 1
        var run2 = toB.postForEntity(bUrl + "/api/workflows", request(other, "r2"), StartWorkflowResponse.class).getBody();
        PollWorkflowTaskResponse task2 = pollOnB();
        var failed = rest.postForEntity("/api/workflow-tasks/fail",
                new RespondWorkflowTaskFailedRequest(task2.taskToken(), new Failure("T", "boom", null)), String.class);
        assertEquals(HttpStatus.OK, failed.getStatusCode());
        assertTrue(history(other, run2).stream().anyMatch(e -> e instanceof Event.WorkflowTaskFailed));
    }

    private List<Event> history(String id, StartWorkflowResponse run) {
        return rest.getForObject("/api/workflows/" + id + "/runs/" + run.runId() + "/history", GetHistoryResponse.class).events();
    }

    @Test
    void getHistoryIsServedByAnyServerWithoutForwarding() {
        String id = idOn(1);
        var run = toB.postForEntity(bUrl + "/api/workflows", request(id, "r"), StartWorkflowResponse.class).getBody();
        bContext.close(); // the owner is gone: only a server that reads the database itself can answer
        bContext = null;

        var events = history(id, run);

        assertEquals("WorkflowExecutionStarted", events.get(0).getClass().getSimpleName());
    }

    @Test
    void aForwardedRequestToANonOwnerGets421AndIsNeverForwardedAgain() {
        String id = idOn(1); // A does not own shard 1
        var headers = new HttpHeaders();
        headers.add(ShardForwarder.FORWARDED, "1");
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);

        var response = rest.exchange("/api/workflows", org.springframework.http.HttpMethod.POST,
                new HttpEntity<>(request(id, "r"), headers), ErrorResponse.class);

        assertEquals(421, response.getStatusCode().value());
        assertEquals("NOT_SHARD_OWNER", response.getBody().code());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM workflow_executions", Integer.class), "nothing was written anywhere");
    }

    /** A stand-in for the owner that answers 421 and counts how often it was asked. */
    private AtomicInteger stubOwner421(Runnable onFirstRequest) throws Exception {
        var hits = new AtomicInteger();
        stub = HttpServer.create(new InetSocketAddress(0), 0);
        stub.createContext("/", exchange -> {
            if (hits.incrementAndGet() == 1) {
                onFirstRequest.run();
            }
            byte[] body = "{\"code\":\"NOT_SHARD_OWNER\",\"message\":\"stub\"}".getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(421, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        stub.start();
        jdbc.update("UPDATE shards SET owner_address = ? WHERE shard_id = 1", "http://localhost:" + stub.getAddress().getPort());
        return hits;
    }

    @Test
    void ownershipFlippingBetweenLookupAndForwardRetriesOnce() throws Exception {
        String id = idOn(1);
        // the directory says "the stub"; the stub refuses (it is no longer the owner) and, as it does, the table moves to B
        var hits = stubOwner421(() -> jdbc.update("UPDATE shards SET owner_address = ? WHERE shard_id = 1", bUrl));

        var response = rest.postForEntity("/api/workflows", request(id, "r"), StartWorkflowResponse.class);

        assertEquals(HttpStatus.OK, response.getStatusCode(), "one retry after re-reading the directory reaches the real owner");
        assertEquals(1, hits.get());
        assertEquals(1, jdbc.queryForObject("SELECT shard_id FROM workflow_executions WHERE workflow_id = ?", Integer.class, id));
    }

    @Test
    void anOwnerThatKeepsRefusingIsAskedWithBackoffAndThenAnswered503NotLoopedOn() throws Exception {
        var hits = stubOwner421(() -> {});

        var response = rest.postForEntity("/api/workflows", request(idOn(1), "r"), ErrorResponse.class);

        assertEquals(503, response.getStatusCode().value());
        assertEquals("SHARD_UNAVAILABLE", response.getBody().code());
        assertTrue(hits.get() >= 3 && hits.get() <= 7, "100, 200, 400, 800 ms backoff inside 1.5 s: asked " + hits.get() + " times");
    }

    @Test
    void withNoOwnerTheAnswerIs503WithinTheBound() {
        b.stop(); // B's renewals stop; its lease on shard 1 runs out. A's background acquire is parked for an hour.
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = 1");

        long start = System.nanoTime();
        var response = rest.postForEntity("/api/workflows", request(idOn(1), "r"), ErrorResponse.class);
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertEquals(503, response.getStatusCode().value());
        assertEquals("SHARD_UNAVAILABLE", response.getBody().code());
        assertNotNull(response.getHeaders().getFirst("Retry-After"));
        assertTrue(millis >= 1_400 && millis <= 2_200, "waits for a new owner until the 1.5 s deadline, then 503: " + millis + " ms");
    }

    @Test
    void anOwnerThatCannotBeReachedIsAnswered503() throws Exception {
        jdbc.update("UPDATE shards SET owner_address = ? WHERE shard_id = 1", "http://localhost:" + freePort()); // nothing listens

        var response = rest.postForEntity("/api/workflows", request(idOn(1), "r"), ErrorResponse.class);

        assertEquals(503, response.getStatusCode().value());
        assertEquals("SHARD_UNAVAILABLE", response.getBody().code());
    }

    @Test
    void anUnreachableOwnerIsForgottenSoTheNextRequestReReadsTheDirectory() throws Exception {
        jdbc.update("UPDATE shards SET owner_address = ? WHERE shard_id = 1", "http://localhost:" + freePort());
        directory.invalidate(1);
        var first = rest.postForEntity("/api/workflows", request(idOn(1), "r"), ErrorResponse.class);
        assertEquals(503, first.getStatusCode().value());

        jdbc.update("UPDATE shards SET owner_address = ? WHERE shard_id = 1", bUrl); // B is reachable again
        var second = rest.postForEntity("/api/workflows", request(idOn(1), "r"), StartWorkflowResponse.class);

        assertEquals(HttpStatus.OK, second.getStatusCode(), "the cached dead address (max-age 30 s) must not be reused");
    }
}
