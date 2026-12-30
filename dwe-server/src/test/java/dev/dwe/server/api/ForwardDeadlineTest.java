package dev.dwe.server.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.TextNode;
import com.sun.net.httpserver.HttpServer;
import dev.dwe.common.api.ErrorResponse;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.StartWorkflowResponse;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.OwnerDirectory;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.shard.ShardRouter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * The whole forward, every send and every retry, ends within the deadline (plan Q1: 5 s, the default here), and then
 * the answer is 503 {@code SHARD_UNAVAILABLE} with {@code Retry-After}. Server A owns shard 0; shard 1 belongs to a
 * lease held by "somebody else" whose address is whatever the test puts in the table.
 */
@Timeout(30)
@TestPropertySource(properties = {
    "dwe.shard.count=2", "dwe.cluster.size=2", "dwe.shard.fair-share-window=0s", "dwe.shard.acquire-interval=1h",
    "dwe.directory.max-age=30s"
})
class ForwardDeadlineTest extends DbTest {

    private static final ShardRouter ROUTER = new ShardRouter(2);

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ShardManager a;

    @Autowired
    OwnerDirectory directory;

    private HttpServer stub;
    private java.net.Socket hold;
    private ServerSocket silent;

    @BeforeEach
    void ownShardZeroOnly() {
        a.start();
        a.relinquish(1, "test setup");
        jdbc.update("UPDATE shards SET owner_id = 'somebody-else', range_id = range_id + 1,"
                + " lease_expires_at = now() + interval '1 hour' WHERE shard_id = 1");
        directory.invalidate(1);
    }

    @AfterEach
    void stop() throws Exception {
        if (stub != null) {
            stub.stop(0);
        }
        if (silent != null) {
            silent.close();
        }
        if (hold != null) {
            hold.close();
        }
    }

    private void ownerAt(String address) {
        jdbc.update("UPDATE shards SET owner_address = ? WHERE shard_id = 1", address);
        directory.invalidate(1);
    }

    private static int freePort() throws Exception {
        try (var s = new ServerSocket(0)) {
            return s.getLocalPort();
        }
    }

    private static String idOnShardOne() {
        for (int i = 0; ; i++) {
            if (ROUTER.shardOf("wf-" + i) == 1) {
                return "wf-" + i;
            }
        }
    }

    private static StartWorkflowRequest start() {
        return new StartWorkflowRequest(idOnShardOne(), "placeOrder", "orders", TextNode.valueOf("in"), "req", null);
    }

    @Test
    void anOwnerThatAcceptsTheConnectionAndNeverAnswersIsGivenUpOnWithinFiveSeconds() throws Exception {
        silent = new ServerSocket(0); // the OS completes the handshake; nobody ever reads or replies
        ownerAt("http://localhost:" + silent.getLocalPort());

        long begin = System.nanoTime();
        var response = rest.postForEntity("/api/workflows", start(), ErrorResponse.class);
        long millis = (System.nanoTime() - begin) / 1_000_000;

        assertEquals(503, response.getStatusCode().value());
        assertEquals("SHARD_UNAVAILABLE", response.getBody().code());
        assertNotNull(response.getHeaders().getFirst("Retry-After"));
        assertTrue(millis <= 5_500, "the forward took " + millis + " ms; the bound is 5 s");
        assertTrue(millis >= 4_000, "it gave up after " + millis + " ms, before the owner had its time");
    }

    @Test
    void anOwnerThatComesBackInsideTheDeadlineIsReachedByTheRetry() throws Exception {
        int port = freePort();
        ownerAt("http://localhost:" + port); // refuses connections for now
        var started = new Thread(() -> {
            try {
                Thread.sleep(700);
                stub = HttpServer.create(new InetSocketAddress(port), 0);
                stub.createContext("/", x -> {
                    byte[] body = ("{\"runId\":\"" + UUID.randomUUID() + "\",\"started\":true}").getBytes();
                    x.getResponseHeaders().add("Content-Type", "application/json");
                    x.sendResponseHeaders(200, body.length);
                    x.getResponseBody().write(body);
                    x.close();
                });
                stub.start();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        started.start();

        var response = rest.postForEntity("/api/workflows", start(), StartWorkflowResponse.class);

        started.join();
        assertEquals(HttpStatus.OK, response.getStatusCode(), "a refused connection is retried with backoff until the deadline");
    }

    @Test
    void anOwnerThatKeepsRefusingIsAskedWithBackoffThenGivenUpOnAtTheDeadline() throws Exception {
        var hits = new AtomicInteger();
        stub = HttpServer.create(new InetSocketAddress(0), 0);
        stub.createContext("/", x -> {
            hits.incrementAndGet();
            byte[] body = "{\"code\":\"NOT_SHARD_OWNER\",\"message\":\"stub\"}".getBytes();
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(421, body.length);
            x.getResponseBody().write(body);
            x.close();
        });
        stub.start();
        ownerAt("http://localhost:" + stub.getAddress().getPort());

        long begin = System.nanoTime();
        var response = rest.postForEntity("/api/workflows", start(), ErrorResponse.class);
        long millis = (System.nanoTime() - begin) / 1_000_000;

        assertEquals(503, response.getStatusCode().value());
        assertNotNull(response.getHeaders().getFirst("Retry-After"));
        assertTrue(millis >= 4_000 && millis <= 5_500, "gave up after " + millis + " ms");
        assertTrue(hits.get() >= 4 && hits.get() <= 12, "100 ms doubling to 1 s over 5 s is about 8 asks, got " + hits.get());
    }

    @Test
    void anOwnerThatDropsTheConnectionAfterReadingTheRequestIsNotAskedAgain() throws Exception {
        // It may have committed before the connection died, so the forwarder must not send the request a second time.
        silent = new ServerSocket(0);
        var accepted = new AtomicInteger();
        var acceptor = new Thread(() -> {
            try {
                while (true) {
                    var socket = silent.accept();
                    accepted.incrementAndGet();
                    socket.getInputStream().read(new byte[4096]);
                    socket.setSoLinger(true, 0); // reset, not a clean close
                    socket.close();
                }
            } catch (Exception closed) {
                // the test is over
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
        ownerAt("http://localhost:" + silent.getLocalPort());

        long begin = System.nanoTime();
        var response = rest.postForEntity("/api/workflows", start(), ErrorResponse.class);
        long millis = (System.nanoTime() - begin) / 1_000_000;

        assertEquals(503, response.getStatusCode().value());
        assertNotNull(response.getHeaders().getFirst("Retry-After"));
        assertEquals(1, accepted.get(), "an outcome that may be a commit is not retried by the forwarder");
        assertTrue(millis < 2_000, "answered after " + millis + " ms");
    }

    @Test
    void anOwnerThatSendsHeadersAndThenStallsTheBodyIsGivenUpOnWithinFiveSeconds() throws Exception {
        silent = new ServerSocket(0);
        var acceptor = new Thread(() -> {
            try {
                while (true) {
                    var socket = silent.accept();
                    socket.getInputStream().read(new byte[4096]);
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{".getBytes());
                    socket.getOutputStream().flush(); // ninety-nine bytes never come
                }
            } catch (Exception closed) {
                // the test is over
            }
        });
        acceptor.setDaemon(true);
        acceptor.start();
        ownerAt("http://localhost:" + silent.getLocalPort());

        long begin = System.nanoTime();
        var response = rest.postForEntity("/api/workflows", start(), ErrorResponse.class);
        long millis = (System.nanoTime() - begin) / 1_000_000;

        assertEquals(503, response.getStatusCode().value());
        assertNotNull(response.getHeaders().getFirst("Retry-After"));
        assertTrue(millis <= 5_500, "the forward took " + millis + " ms; the bound is 5 s");
    }
}
