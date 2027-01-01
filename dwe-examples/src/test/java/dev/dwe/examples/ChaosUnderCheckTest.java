package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.scenario.Scenario;
import dev.dwe.sim.check.Checks;
import dev.dwe.sim.check.CountingDownstream;
import dev.dwe.sim.check.Violation;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * S4.2: real processes under the checkers. Two server processes and two worker processes over one Postgres container; a
 * seeded, printed script of SIGKILL, SIGSTOP, SIGCONT and restart ({@link ChaosScript}) runs while twelve workflows are in
 * flight; when the script is over everything is brought back, the database settles, and the sim's checkers read it:
 * I1, I3, I4, I6, I7 over the container's database ({@link Checks}) and I2 over the calls the downstream saw.
 *
 * <p>Not available here: I5 (fencing needs the recorder of committed writes, which lives in the sim's process) and O1 (there
 * is no plan). The seed fixes the script, not the run: what the processes do between two signals depends on the scheduler, so
 * a failure is not reproducible from its seed, only the script that produced it is. The log of every step and the server and
 * worker logs (build/e2e-logs) are what a failure is diagnosed from.
 *
 * <p>The seed is {@code CHAOS_SEED} if set, else the fixed default; the nightly workflow passes a random one. Extra server
 * flags for a mutation check: {@code CHAOS_SERVER_ARGS} (comma separated).
 */
class ChaosUnderCheckTest {

    static final long DEFAULT_SEED = 20270101L;
    private static final int WORKFLOWS = 12;

    private E2eHarness harness;
    private final List<Process> workers = new ArrayList<>();

    @AfterEach
    void stop() throws Exception {
        for (Process w : workers) {
            if (w != null) {
                w.destroyForcibly();
            }
        }
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    @Timeout(420)
    void theCheckersHoldAfterKillsFreezesThawsAndRestartsOfRealProcesses() throws Exception {
        long seed = System.getenv("CHAOS_SEED") != null ? Long.parseLong(System.getenv("CHAOS_SEED")) : DEFAULT_SEED;
        List<ChaosScript.Step> script = ChaosScript.generate(seed, 2, 2, 8);
        System.out.println("CHAOS seed=" + seed + " (rerun with CHAOS_SEED=" + seed + "); the script is reproducible, the timing of the run is not");
        script.forEach(s -> System.out.println("CHAOS " + s));

        List<String> serverArgs = new ArrayList<>(List.of("--dwe.shard.lease-ttl=8s"));
        if (System.getenv("CHAOS_SERVER_ARGS") != null) {
            serverArgs.addAll(List.of(System.getenv("CHAOS_SERVER_ARGS").split(",")));
        }
        harness = new E2eHarness(Duration.ofSeconds(2), serverArgs, 2);
        E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM shards WHERE owner_address IS NOT NULL") >= 4, Duration.ofSeconds(60), "both servers to own shards");
        workers.clear();
        workers.add(harness.startWorkerWithSeeds("w0", 0, List.of(0, 1)));
        workers.add(harness.startWorkerWithSeeds("w1", 0, List.of(1, 0)));

        for (int i = 0; i < WORKFLOWS; i++) {
            Scenario scenario = switch (i % 3) {
                case 0 -> new Scenario("keyed", 0);
                case 1 -> new Scenario("sleep", i == 1 || i == 4 ? 60 : 8 + i % 5); // two long sleeps are in flight for the whole script
                default -> new Scenario("alwaysFails", 0);
            };
            String id = "chaos-" + i;
            harness.client().startWorkflow(new StartWorkflowRequest(id, "scenario", "orders", DweJson.mapper().valueToTree(scenario), "req-" + id, null));
        }

        Map<ChaosScript.Kind, Integer> happened = new EnumMap<>(ChaosScript.Kind.class);
        boolean[] frozen = new boolean[2];
        for (ChaosScript.Step step : script) {
            Thread.sleep(step.pauseBeforeMillis());
            long running = harness.queryLong("SELECT count(*) FROM workflow_executions WHERE state = 0");
            assertTrue(running >= 1, step + ": no workflow was in flight, so the fault would prove nothing");
            String evidence = apply(step, frozen);
            System.out.println("CHAOS done " + step + " -> " + evidence + " (" + running + " workflows running when it hit)");
            happened.merge(step.kind(), 1, Integer::sum);
        }
        // bring everything back: the checkers read a settled database, not a degraded cluster
        for (int s = 0; s < 2; s++) {
            if (frozen[s]) {
                harness.thawServer(s);
            } else if (!harness.serverAlive(s)) {
                harness.restartServer(s);
            }
        }
        for (int w = 0; w < 2; w++) {
            if (!workers.get(w).isAlive()) {
                workers.set(w, harness.startWorkerWithSeeds("w" + w, 0, w == 0 ? List.of(0, 1) : List.of(1, 0)));
            }
        }

        // Every kind of fault happened (each step verified its own effect in apply()).
        for (ChaosScript.Kind kind : ChaosScript.Kind.values()) {
            assertTrue(happened.getOrDefault(kind, 0) >= 1, "fault kind never happened: " + kind);
        }

        String timeout = null;
        try {
            E2eHarness.await(() -> harness.queryLong("SELECT count(*) FROM workflow_executions WHERE state = 0") == 0, Duration.ofSeconds(200), "every workflow to close");
        } catch (AssertionError e) {
            timeout = e.getMessage();
        }

        List<Violation> violations = new ArrayList<>(Checks.violations(harness.jdbcUrl(), harness.dbUser(), harness.dbPassword()));
        violations.addAll(Checks.effectOncePerKey(harness.jdbcUrl(), harness.dbUser(), harness.dbPassword(), keyedCalls()));
        System.out.println("CHAOS workflows=" + harness.queryLong("SELECT count(*) FROM workflow_executions") + " downstream calls=" + harness.downstream().calls().size()
                + " violations=" + violations.size());
        assertTrue(violations.isEmpty() && timeout == null,
                "seed " + seed + (timeout == null ? "" : " [" + timeout + "]") + " violations: " + violations + "\nscript:\n" + script.stream().map(Object::toString).reduce("", (a, b) -> a + b + "\n"));
        assertEquals(WORKFLOWS, harness.queryLong("SELECT count(*) FROM workflow_executions"), "every workflow has a run");
        assertTrue(harness.queryLong("SELECT count(*) FROM history_events WHERE payload->>'type' = 'ActivityTaskCompleted'") >= 1, "the workload did real work");
    }

    /** Performs one step and returns the evidence that it took effect; throws if it did not. */
    private String apply(ChaosScript.Step step, boolean[] frozen) throws Exception {
        int t = step.target();
        switch (step.kind()) {
            case KILL_SERVER -> {
                harness.killServer(t);
                assertTrue(!harness.serverAlive(t), "server " + t + " is still alive after SIGKILL");
                return "process gone";
            }
            case FREEZE_SERVER -> {
                harness.freezeServer(t);
                String state = awaitState(t, true);
                frozen[t] = true;
                return "ps state " + state;
            }
            case THAW_SERVER -> {
                harness.thawServer(t);
                String state = awaitState(t, false);
                frozen[t] = false;
                return "ps state " + state;
            }
            case RESTART_SERVER -> {
                harness.restartServer(t);
                assertTrue(harness.serverAlive(t), "server " + t + " is not running after the restart");
                return "healthy again";
            }
            case KILL_WORKER -> {
                workers.get(t).destroyForcibly();
                workers.get(t).waitFor();
                assertTrue(!workers.get(t).isAlive(), "worker " + t + " survived SIGKILL");
                return "process gone";
            }
            case RESTART_WORKER -> {
                workers.set(t, harness.startWorkerWithSeeds("w" + t, 0, t == 0 ? List.of(0, 1) : List.of(1, 0)));
                assertTrue(workers.get(t).isAlive(), "worker " + t + " did not start");
                return "running";
            }
        }
        throw new IllegalStateException();
    }

    /** SIGSTOP and SIGCONT are delivered asynchronously: wait (briefly) for the process state to show it. */
    private String awaitState(int server, boolean stopped) throws Exception {
        String state = "";
        for (int i = 0; i < 100; i++) {
            state = harness.serverProcessState(server);
            if (state.startsWith("T") == stopped) {
                return state;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("server " + server + " process state is '" + state + "', expected " + (stopped ? "stopped (T)" : "not stopped"));
    }

    /** The keyed activity's downstream calls ("/keyed <run>:<scheduledEventId> <attempt>") as I2's input. */
    private List<CountingDownstream.Call> keyedCalls() {
        List<CountingDownstream.Call> calls = new ArrayList<>();
        for (String c : harness.downstream().calls()) {
            if (!c.startsWith("/keyed ")) {
                continue;
            }
            String[] parts = c.substring("/keyed ".length()).split(" ");
            String key = parts[0];
            int cut = key.lastIndexOf(':');
            calls.add(new CountingDownstream.Call(key, "?", UUID.fromString(key.substring(0, cut)), Long.parseLong(key.substring(cut + 1)), Integer.parseInt(parts[1])));
        }
        return calls;
    }
}
