package dev.dwe.examples;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

/**
 * The outside world of the crash-recovery demo (a payment API, an inventory API), run as its own process so that
 * what it saw survives killing the worker or the server. A POST body is {@code "<idempotency key> <attempt>"}.
 * Every call is recorded; an <em>effect</em> is applied once per (path, key) when {@code dedupe} is on, and once
 * per call when it is off (the demo's deliberate break). Not part of the engine.
 *
 * <pre>
 * GET  /__calls             "path key attempt" per call, in arrival order
 * GET  /__effects           "path key" per applied effect
 * POST /__release/{path}    answers the held first call to /{path}
 * </pre>
 */
public final class DemoDownstream implements AutoCloseable {

    private final HttpServer server;
    private final boolean dedupe;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final Set<String> effects = java.util.Collections.synchronizedSet(new LinkedHashSet<>());
    private final List<String> effectLog = new CopyOnWriteArrayList<>();
    private final Map<String, CountDownLatch> holds = new ConcurrentHashMap<>();
    private final Set<String> waited = ConcurrentHashMap.newKeySet();

    public DemoDownstream(int port, boolean dedupe) throws IOException {
        this.dedupe = dedupe;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "demo-downstream");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handle);
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** The first call to {@code path} is answered only after {@code POST /__release/...}. */
    public void hold(String path) {
        holds.put(path, new CountDownLatch(1));
    }

    public List<String> calls(String path) {
        return calls.stream().filter(c -> c.startsWith(path + " ")).toList();
    }

    public int effects(String path) {
        return (int) effectLog.stream().filter(e -> e.startsWith(path + " ")).count();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).trim();
        String reply = "{\"ok\":true}";
        if (path.equals("/__calls")) {
            reply = String.join("", calls.stream().map(c -> c + "\n").toList());
        } else if (path.equals("/__effects")) {
            reply = String.join("", effectLog.stream().map(e -> e + "\n").toList());
        } else if (path.startsWith("/__release/")) {
            CountDownLatch latch = holds.get("/" + path.substring("/__release/".length()));
            if (latch != null) {
                latch.countDown();
            }
        } else {
            String[] parts = body.split(" ", 2);
            String key = parts[0];
            synchronized (this) {
                calls.add(path + " " + body);
                if (!dedupe || effects.add(path + " " + key)) {
                    effectLog.add(path + " " + key);
                }
            }
            CountDownLatch hold = holds.get(path);
            if (hold != null && waited.add(path)) { // only the first call to a held path waits
                try {
                    hold.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
        try {
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        } catch (IOException peerGone) {
            // the caller was killed while waiting: nothing to answer
        } finally {
            exchange.close();
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /** {@code --port=N --dedupe=false --hold=/path[,/path]}; prints its port and runs until killed. */
    public static void main(String[] args) throws Exception {
        int port = 0;
        boolean dedupe = true;
        List<String> holds = List.of();
        for (String arg : args) {
            if (arg.startsWith("--port=")) {
                port = Integer.parseInt(arg.substring(7));
            } else if (arg.startsWith("--dedupe=")) {
                dedupe = Boolean.parseBoolean(arg.substring(9));
            } else if (arg.startsWith("--hold=")) {
                holds = List.of(arg.substring(7).split(","));
            } else {
                throw new IllegalArgumentException("unknown argument " + arg);
            }
        }
        DemoDownstream d = new DemoDownstream(port, dedupe);
        holds.forEach(d::hold);
        System.out.println("downstream listening on " + d.port() + " dedupe=" + dedupe);
        Thread.currentThread().join();
    }
}
