package dev.dwe.examples;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.order.Order;
import dev.dwe.examples.scenario.Scenario;
import dev.dwe.sdk.client.DweClient;
import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * A real deployment in miniature: a Postgres container, the server's bootJar as one OS process,
 * workers as more OS processes, and the downstream in this one. Nothing is mocked.
 */
final class E2eHarness implements AutoCloseable {

    private final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");
    private final CountingDownstream downstream;
    private final List<Process> processes = new ArrayList<>();
    private final Path logDir;
    private final DweClient client;
    private final List<URI> serverUris = new ArrayList<>();
    private final List<List<String>> serverCommands = new ArrayList<>();
    private final List<Process> serverProcesses = new ArrayList<>();
    private final Duration serverPollTimeout;
    private int serverStarts;

    E2eHarness(Duration serverPollTimeout) throws Exception {
        this(serverPollTimeout, List.of());
    }

    /** {@code extraServerArgs} are Spring properties such as {@code --dwe.shard.lease-ttl=8s}. */
    E2eHarness(Duration serverPollTimeout, List<String> extraServerArgs) throws Exception {
        this(serverPollTimeout, extraServerArgs, Integer.getInteger("dwe.test.servers", 1));
    }

    /** {@code servers} server processes over one database; workers and {@link #client()} start from server 0. */
    E2eHarness(Duration serverPollTimeout, List<String> extraServerArgs, int servers) throws Exception {
        this(serverPollTimeout, extraServerArgs, java.util.Collections.nCopies(servers, List.<String>of()), servers);
    }

    /**
     * One server per entry of {@code perServerArgs} (arguments for that server only, after {@code extraServerArgs}).
     * Only the first {@code startNow} are launched; {@link #startServer} launches the others when the test wants them.
     * Each server's database connections carry {@code ApplicationName=dwe-<index>}, so a test can find its backends.
     */
    E2eHarness(Duration serverPollTimeout, List<String> extraServerArgs, List<List<String>> perServerArgs, int startNow) throws Exception {
        this.serverPollTimeout = serverPollTimeout;
        int servers = perServerArgs.size();
        postgres.start();
        downstream = new CountingDownstream();
        logDir = Files.createDirectories(Path.of("build", "e2e-logs"));
        for (int i = 0; i < servers; i++) {
            int port = freePort();
            URI uri = URI.create("http://127.0.0.1:" + port);
            String url = postgres.getJdbcUrl() + (postgres.getJdbcUrl().contains("?") ? "&" : "?") + "ApplicationName=dwe-" + i;
            List<String> command = new ArrayList<>(List.of(java(), "-Xmx256m", "-jar", serverJar(),
                    "--server.port=" + port,
                    "--dwe.server.address=" + uri,
                    "--spring.datasource.url=" + url,
                    "--spring.datasource.username=" + postgres.getUsername(),
                    "--spring.datasource.password=" + postgres.getPassword(),
                    "--dwe.matching.poll-timeout=" + serverPollTimeout.toMillis() + "ms",
                    // Phase 3: every end-to-end test runs on several shards unless the run says otherwise
                    "--dwe.shard.count=" + System.getProperty("dwe.test.shard-count", "4"),
                    "--dwe.cluster.size=" + servers));
            command.addAll(extraServerArgs);
            command.addAll(perServerArgs.get(i));
            serverUris.add(uri);
            serverCommands.add(overridden(command));
            serverProcesses.add(null);
        }
        try {
            for (int i = 0; i < startNow; i++) {
                launchServer(i);
            }
            for (int i = 0; i < startNow; i++) {
                awaitHealthy(i);
            }
        } catch (Exception | Error failed) {
            close(); // the caller never got a harness: do not leave the servers that did start running
            throw failed;
        }
        client = new DweClient(serverUris.get(0), Duration.ofSeconds(30));
    }

    /**
     * Spring joins a repeated {@code --key=value} into a comma list instead of letting the last one win, so a flag given
     * twice (a default here, an override from the test) is reduced to its last value before the server sees it.
     */
    private static List<String> overridden(List<String> command) {
        java.util.LinkedHashMap<String, String> flags = new java.util.LinkedHashMap<>();
        List<String> out = new ArrayList<>();
        for (String arg : command) {
            if (arg.startsWith("--") && arg.contains("=")) {
                String key = arg.substring(0, arg.indexOf('='));
                flags.remove(key); // moves a re-set flag to the end, which is harmless
                flags.put(key, arg);
            } else {
                out.add(arg);
            }
        }
        out.addAll(flags.values());
        return List.copyOf(out);
    }

    /** Launches a server that was held back, and waits for it to be healthy. */
    void startServer(int index) throws Exception {
        launchServer(index);
        awaitHealthy(index);
    }

    private final java.util.Map<Integer, Integer> lastLaunch = new java.util.HashMap<>();

    private void launchServer(int index) throws IOException {
        lastLaunch.put(index, ++serverStarts);
        serverProcesses.set(index, launch("server-" + serverUris.get(index).getPort() + "-" + serverStarts, serverCommands.get(index)));
    }

    int servers() {
        return serverUris.size();
    }

    /** SIGKILL of server 0: no shutdown hook runs, the lease is not released, in-memory state is gone. */
    void killServer() throws InterruptedException {
        killServer(0);
    }

    void killServer(int index) throws InterruptedException {
        serverProcesses.get(index).destroyForcibly();
        serverProcesses.get(index).waitFor();
    }

    /** Whether server {@code index}'s process is running (a killed or never-started one is not). */
    boolean serverAlive(int index) {
        Process p = serverProcesses.get(index);
        return p != null && p.isAlive();
    }

    /** The OS state letters of server {@code index}'s process, from {@code ps -o stat=} ("T" is stopped by SIGSTOP). Empty if it is gone. */
    String serverProcessState(int index) throws Exception {
        Process p = new ProcessBuilder("ps", "-o", "stat=", "-p", Long.toString(serverProcesses.get(index).pid())).start();
        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
        p.waitFor();
        return out;
    }

    /** The container's database, for checkers that read it directly. */
    String jdbcUrl() {
        return postgres.getJdbcUrl();
    }

    String dbUser() {
        return postgres.getUsername();
    }

    String dbPassword() {
        return postgres.getPassword();
    }

    /** SIGSTOP: the process is frozen exactly where it is, sockets and database connections open. */
    void freezeServer(int index) throws Exception {
        signal("STOP", serverProcesses.get(index).pid());
    }

    void thawServer(int index) throws Exception {
        signal("CONT", serverProcesses.get(index).pid());
    }

    private static void signal(String name, long pid) throws Exception {
        Process kill = new ProcessBuilder("kill", "-" + name, Long.toString(pid)).inheritIO().start();
        if (kill.waitFor() != 0) {
            throw new IllegalStateException("kill -" + name + " " + pid + " failed");
        }
    }

    URI serverUri(int index) {
        return serverUris.get(index);
    }

    /** The log of the server's most recent launch. */
    String serverLog(int index) throws IOException {
        return Files.readString(logDir.resolve("server-" + serverUris.get(index).getPort() + "-" + lastLaunch.get(index) + ".log"));
    }

    /** A client whose seed server is {@code index}. */
    DweClient clientFor(int index) {
        return new DweClient(serverUris.get(index), Duration.ofSeconds(30));
    }

    /** A new server process on the same port and database. It may wait for the dead one's lease to lapse. */
    void restartServer() throws Exception {
        restartServer(0);
    }

    void restartServer(int index) throws Exception {
        launchServer(index);
        awaitHealthy(index);
    }

    /** How long a killed process's abandoned long poll can still be registered with the server. */
    void letAbandonedPollsExpire() throws InterruptedException {
        Thread.sleep(serverPollTimeout.toMillis() + 1500);
    }

    DweClient client() {
        return client;
    }

    CountingDownstream downstream() {
        return downstream;
    }

    /** Starts a worker process. {@code maxWorkflowTasks} 0 means unlimited. */
    Process startWorker(String workerId, int maxWorkflowTasks, String... extraFlags) throws IOException {
        return startWorkerWithSeeds(workerId, maxWorkflowTasks, List.of(0), extraFlags);
    }

    /** A worker whose seed list is the given servers, in that order (a dead first seed is the interesting case). */
    Process startWorkerWithSeeds(String workerId, int maxWorkflowTasks, List<Integer> seedIndexes, String... extraFlags) throws IOException {
        String seeds = seedIndexes.stream().map(i -> serverUris.get(i).toString()).collect(java.util.stream.Collectors.joining(","));
        List<String> command = new ArrayList<>(List.of(java(), "-Xmx128m",
                "-cp", System.getProperty("dwe.worker.classpath"),
                "dev.dwe.examples.WorkerMain",
                "--server=" + seeds,
                "--downstream=" + downstream.uri(),
                "--task-queue=orders",
                "--worker-id=" + workerId,
                "--max-workflow-tasks=" + maxWorkflowTasks));
        command.addAll(List.of(extraFlags));
        return launch("worker-" + workerId, command);
    }

    UUID startScenario(String workflowId, Scenario scenario) {
        return client.startWorkflow(new StartWorkflowRequest(
                workflowId, "scenario", "orders", DweJson.mapper().valueToTree(scenario), "req-" + workflowId, null)).runId();
    }

    UUID startOrder(String workflowId, Order order) {
        return client.startWorkflow(new StartWorkflowRequest(
                workflowId, "placeOrder", "orders", DweJson.mapper().valueToTree(order), "req-" + workflowId, null)).runId();
    }

    List<Event> history(String workflowId, UUID runId) {
        return client.getHistory(workflowId, runId).events();
    }

    /** A column of the run's row, read straight from the database the server writes to. */
    long nextEventId(String workflowId) {
        return queryLong("SELECT next_event_id FROM workflow_executions WHERE workflow_id = '" + workflowId + "'");
    }

    int state(String workflowId) {
        return (int) queryLong("SELECT state FROM workflow_executions WHERE workflow_id = '" + workflowId + "'");
    }

    /** A scalar from the database the server writes to; -1 if there is no row. */
    long queryLong(String sql) {
        try (Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                ResultSet rs = c.createStatement().executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : -1;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An open transaction that has run {@code lockingSql} (a {@code SELECT ... FOR UPDATE}); closing it releases the lock. */
    Connection holdLock(String lockingSql) throws SQLException {
        Connection c = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        c.setAutoCommit(false);
        c.createStatement().execute(lockingSql);
        return c;
    }

    static void await(BooleanSupplier condition, Duration timeout, String what) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out after " + timeout + " waiting for " + what);
            }
            Thread.sleep(50);
        }
    }

    private Process launch(String name, List<String> command) throws IOException {
        File log = logDir.resolve(name + ".log").toFile();
        Process p = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start();
        processes.add(p);
        return p;
    }

    private void awaitHealthy(int index) throws Exception {
        URI serverUri = serverUris.get(index);
        Process server = serverProcesses.get(index);
        HttpClient http = HttpClient.newHttpClient();
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        String last = "no response";
        while (System.nanoTime() < deadline) {
            try {
                var response = http.send(HttpRequest.newBuilder(serverUri.resolve("/actuator/health"))
                        .timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200 && response.body().contains("UP")) {
                    return;
                }
                last = "HTTP " + response.statusCode() + " " + response.body();
            } catch (IOException notYet) {
                last = notYet.toString(); // still starting, or something worse: kept for the failure message
            }
            Thread.sleep(250);
        }
        server.destroyForcibly(); // the caller never got a harness to close
        throw new AssertionError("the server at " + serverUri + " did not become healthy (last: " + last + "); see " + logDir.toAbsolutePath());
    }

    private static String java() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private static String serverJar() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("dwe.server.libs")))) {
            return files.filter(f -> f.toString().endsWith(".jar") && !f.toString().endsWith("-plain.jar"))
                    .findFirst().orElseThrow(() -> new IllegalStateException("no server bootJar built")).toString();
        }
    }

    /**
     * A port nothing listens on. {@code ServerSocket(0)} alone is not enough on macOS: it binds the wildcard address,
     * which succeeds even when another process (an IDE helper, say) already listens on 127.0.0.1 at that port, and
     * then connections to 127.0.0.1 go to that process instead of ours. So a candidate is also probed with a connect.
     */
    private static int freePort() throws IOException {
        while (true) {
            int port;
            try (ServerSocket s = new ServerSocket(0)) {
                port = s.getLocalPort();
            }
            try (java.net.Socket probe = new java.net.Socket()) {
                probe.connect(new java.net.InetSocketAddress("127.0.0.1", port), 200);
            } catch (IOException nobodyListens) {
                return port;
            }
        }
    }

    @Override
    public void close() throws Exception {
        for (Process p : processes) {
            p.destroyForcibly();
        }
        for (Process p : processes) {
            p.waitFor();
        }
        downstream.close();
        postgres.stop();
    }
}
