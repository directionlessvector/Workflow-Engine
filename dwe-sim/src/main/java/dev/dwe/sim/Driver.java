package dev.dwe.sim;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.api.TaskToken;
import dev.dwe.common.command.Command;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import dev.dwe.server.history.AlreadyRunningException;
import dev.dwe.server.history.TransferTask;
import dev.dwe.sim.check.Expected;
import dev.dwe.sim.check.Invariants;
import dev.dwe.sim.check.Snapshot;
import dev.dwe.sim.check.Violation;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The seeded loop (ADR-028). One thread, one random number generator: every iteration picks one step, and the
 * sequence of engine calls is a pure function of the seed. Polling and answering are separate steps, for workflow
 * and activity tasks, so a polled task stays in flight, held by its worker, while other workers poll, timers fire,
 * the scan runs and the clock advances. An answer may arrive after the task's timeout, or never.
 */
public final class Driver {

    /**
     * {@code rules} limits which rules are reported (null = all); used to show one check catching a bug alone.
     * {@code betweenSteps}, if set, is called with the step count after every step and before any sampling: a test seam
     * for tampering with the database for exactly one step.
     */
    public record Options(long seed, int workflows, boolean keepTrace, Set<String> rules, java.util.function.IntConsumer betweenSteps,
            Set<String> faults) {

        public Options(long seed, int workflows) {
            this(seed, workflows, false, null, null, Set.of());
        }

        /** Which faults (see {@link Faults}) the seed may inject. None by default: a run without faults is unchanged. */
        public Options withFaults(String... kinds) {
            return new Options(seed, workflows, keepTrace, rules, betweenSteps, Set.of(kinds));
        }

        public Options withFaults(Set<String> kinds) {
            return new Options(seed, workflows, keepTrace, rules, betweenSteps, kinds);
        }

        public Options withTrace() {
            return new Options(seed, workflows, true, rules, betweenSteps, faults);
        }

        public Options onlyRules(String... names) {
            return new Options(seed, workflows, keepTrace, Set.of(names), betweenSteps, faults);
        }

        public Options betweenSteps(java.util.function.IntConsumer hook) {
            return new Options(seed, workflows, keepTrace, rules, hook, faults);
        }
    }

    public record Verdict(long seed, int workflows, String fingerprint, String traceHash, List<Violation> violations,
            Map<String, Integer> ops, Map<String, Integer> rejected, int steps, int runs, int completed, int failed,
            boolean quiescent, long millis, Map<String, Long> opMillis, List<String> trace, List<String> traceTail, int effects, int redeliveries,
            Map<String, Integer> injected, Map<String, Integer> observed) {}

    /** A slow worker answers only after the task's timeout, so its answer is late: refused as stale, or applied to a task already redelivered. */
    private record WtHandle(TaskToken token, List<Command> commands, java.time.Instant deadline, boolean slow) {}

    /** {@code waitForNext}: a LATE worker that answers only once the next attempt of its activity is in flight (or the activity closed). */
    private record ActHandle(TaskToken token, int index, Plan.Behavior behavior, java.time.Instant deadline, boolean waitForNext) {}

    /** The second copy of an answer the engine already accepted: sent some steps later, and it must be refused. */
    private record RepeatAnswer(TaskToken token, int index, int readyAtStep, String op) {}

    /** A workflow-task answer the engine applied but whose reply a partition lost: the worker sends it again, and it must be refused. */
    private record RepeatWt(TaskToken token, List<Command> commands, int readyAtStep) {}

    private static final Duration WORKFLOW_TASK_TIMEOUT = Duration.ofSeconds(10); // dwe.workflow-task.timeout default
    private static final int SLOW_WORKER_PERCENT = 12;
    /** Mid-run sampling cadence (steps); read-only, so it does not change a run. */
    private static final int SAMPLE_EVERY = Integer.getInteger("dwe.sim.sampleEvery", 50);
    private static final PollTaskRequest POLL = new PollTaskRequest(SimWorkflow.TASK_QUEUE, "sim-worker");
    private static final Duration[] ADVANCES = {
        Duration.ofMillis(100), Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofSeconds(3), Duration.ofSeconds(10),
        Duration.ofSeconds(20), Duration.ofSeconds(60)
    };

    private final SimCluster cluster;
    private final Options options;
    private final Random rnd;
    private final Random planRnd;
    private final WorkflowDefinition definition = WorkflowDefinition.of(SimWorkflow.class, SimWorkflowImpl::new);

    private final Map<UUID, Plan> plans = new HashMap<>();
    private final Map<UUID, Expected> expected = new LinkedHashMap<>();
    private final List<String> workflowIds = new ArrayList<>();
    private final List<WtHandle> workflowTasks = new ArrayList<>();
    private final List<ActHandle> activityTasks = new ArrayList<>();
    private final List<RepeatAnswer> repeatAnswers = new ArrayList<>();
    private final List<RepeatWt> repeatWts = new ArrayList<>();
    private int partitionLeft; // worker calls still cut off (fault 4)
    private final dev.dwe.sim.check.CountingDownstream downstream = new dev.dwe.sim.check.CountingDownstream();
    private final Map<String, Integer> ops = new TreeMap<>();
    private final Map<String, Integer> rejected = new TreeMap<>();
    private final List<Violation> violations = new ArrayList<>();
    private final Map<String, Violation> sampled = new LinkedHashMap<>(); // mid-run findings: first sighting only
    private final MessageDigest traceDigest = sha256();
    private final List<String> trace = new ArrayList<>();
    private final Deque<String> tail = new ArrayDeque<>();
    private final Map<String, Long> opNanos = new TreeMap<>();
    private String lastOp = "";
    private String attempting = "";
    private final Map<String, Integer> injected = new java.util.TreeMap<>(); // faults that fired, by kind
    /** Things the run saw that no checker asserts on (ADR-030): reported, never a violation. */
    private final Map<String, Integer> observed = new java.util.TreeMap<>();
    private int started;
    private int duplicates;
    private int steps;

    private Driver(SimCluster cluster, Options options) {
        this.cluster = cluster;
        this.running = new Snapshot.Running(cluster.dataSource());
        this.options = options;
        this.rnd = new Random(options.seed() * 31 + 7);
        this.planRnd = new Random(options.seed() * 17 + 3);
    }

    public static Verdict run(SimCluster cluster, Options options) {
        cluster.reset(options.seed());
        Driver driver = new Driver(cluster, options);
        try {
            return driver.loop();
        } catch (RuntimeException | Error e) { // an escaping exception names the seed and the steps that led to it
            e.addSuppressed(new IllegalStateException("seed " + options.seed() + ", last steps: " + String.join(" | ", driver.tail)));
            throw e;
        }
    }

    // ----------------------------------------------------------------------------------- the loop

    private Verdict loop() {
        long begin = System.nanoTime();
        int cap = 400 * options.workflows() + 5_000;
        boolean quiescent = false;
        while (steps < cap) {
            if (started == options.workflows() && steps % 20 == 0 && runningCount() == 0) {
                quiescent = true;
                break;
            }
            long t0 = System.nanoTime();
            try {
                step();
            } catch (IllegalStateException e) {
                if (e.getMessage() == null || !e.getMessage().startsWith("no server owns the shard")) {
                    throw e;
                }
                // a takeover left a shard with no owner (only a broken fence or lease gets here): a finding, not a crash of the harness
                violations.add(new Violation("SIM", null, null, e.getMessage()));
                log("SHARD_UNOWNED", e.getMessage());
                break;
            }
            opNanos.merge(lastOp, System.nanoTime() - t0, Long::sum);
            steps++;
            flushFaults();
            if (options.betweenSteps() != null) {
                options.betweenSteps().accept(steps);
            }
            if (steps % SAMPLE_EVERY == 0) {
                sampleMidRun();
            }
        }
        cluster.faults().disarm();
        if (quiescent) {
            drainHeldAnswers();
        }
        Snapshot snapshot = Snapshot.load(cluster.dataSource());
        List<Violation> all = new ArrayList<>(violations);
        all.addAll(sampled.values());
        all.addAll(Invariants.all(snapshot, expected, cluster.faults().lostAttempts()));
        all.addAll(Invariants.effectOncePerKey(snapshot, downstream.calls()));
        all.addAll(Invariants.fencingSound(cluster.writeLog().writes()));
        if (options.rules() != null) {
            all.removeIf(v -> !options.rules().contains(v.rule()) && !v.rule().equals("SIM"));
        }
        int completed = 0;
        int failed = 0;
        for (Snapshot.RunRow r : snapshot.runs()) {
            if (r.state() == 1) {
                completed++;
            } else if (r.state() == 2) {
                failed++;
            }
        }
        String fingerprint = Fingerprint.of(cluster.dataSource());
        return new Verdict(options.seed(), options.workflows(), fingerprint, HexFormat.of().formatHex(traceDigest.digest()),
                dedupe(all), ops, rejected, steps, expected.size(), completed, failed, quiescent, (System.nanoTime() - begin) / 1_000_000, opMillis(),
                options.keepTrace() ? trace : List.of(), List.copyOf(tail), downstream.calls().size(), downstream.redeliveries(), new java.util.TreeMap<>(injected), new java.util.TreeMap<>(observed));
    }

    /** The same I7 violation sampled many times is one finding. */
    private static List<Violation> dedupe(List<Violation> v) {
        return new ArrayList<>(new LinkedHashMap<String, Violation>() {
            {
                v.forEach(x -> putIfAbsent(x.rule() + "|" + x.workflowId() + "|" + x.detail(), x));
            }
        }.values());
    }

    private void step() {
        int startW = started < options.workflows() ? 12 : 0;
        int answerWt = workflowTasks.isEmpty() && repeatWts.isEmpty() ? 0 : 14;
        int answerAct = activityTasks.isEmpty() && repeatAnswers.isEmpty() ? 0 : 12;
        int dup = started == 0 || duplicates >= Math.max(2, options.workflows() / 10) ? 0 : 2; // restarts spawn runs: bounded
        int fault = options.faults().isEmpty() || started == 0 ? 0 : 6;
        int total = startW + 14 + answerWt + 12 + answerAct + 8 + 8 + 2 + dup + fault;
        int x = rnd.nextInt(total);
        try {
            if ((x -= startW) < 0) {
                attempting = "START";
                start();
            } else if ((x -= 14) < 0) {
                attempting = "POLL_WT";
                pollWorkflowTask();
            } else if ((x -= answerWt) < 0) {
                attempting = "ANSWER_WT";
                answerWorkflowTask();
            } else if ((x -= 12) < 0) {
                attempting = "POLL_ACT";
                pollActivityTask();
            } else if ((x -= answerAct) < 0) {
                attempting = "ANSWER_ACT";
                answerActivityTask();
            } else if ((x -= 8) < 0) {
                attempting = "ADVANCE";
                advance();
            } else if ((x -= 8) < 0) {
                attempting = "FIRE";
                fireTimers();
            } else if ((x -= 2) < 0) {
                attempting = "SCAN";
                scan();
            } else if ((x -= dup) < 0) {
                attempting = "DUP_START";
                duplicateStart();
            } else {
                attempting = "FAULT";
                faultStep();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (dev.dwe.server.history.FencedException e) {
            if (!options.faults().contains(Faults.STALE_CONTEXT) || !staleOwnersExist) {
                throw e; // no takeover has been injected yet, so no server can be stale: this is a real fence on a live owner
            }
            // a request reached a server that lost the shard without knowing: the fence refused the write, nothing was committed,
            // and the worker retries (the server relinquishes the shard as it does on any fenced write)
            log("FENCED_REQUEST", attempting + " refused by the fence: " + e.getMessage());
        } catch (RuntimeException e) {
            if (!InjectedFault.in(e)) {
                throw e;
            }
            // the engine committed and then reported a failure: the caller does not know what happened, and carries on
            log("FAULT_SURFACED", attempting + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        recoverDrops();
        if (options.faults().contains(Faults.CLOCK_SKEW)) {
            trackUserTimers();
        }
    }

    /** A server process died inside a request: the leases are forced to expire and the others (or the restarted server) take over before the next step. */
    private void recoverDrops() {
        for (Faults.Dropped d : cluster.faults().takePendingDrops()) {
            cluster.recover(d.server(), d.shards());
            log("TAKEOVER", "server " + d.server() + " restarted, shards " + d.shards() + " taken over from their rows");
        }
    }

    // ----------------------------------------------------------------------------------- faults

    private TransferTask dupArmed;

    /** Where a worker process can die (fault 3). A kill drops everything that process holds. */
    static final List<String> CRASH_POINTS = List.of("WT_AFTER_POLL", "WT_AFTER_ANSWER", "ACT_BEFORE_EFFECT", "ACT_AFTER_EFFECT", "ACT_AFTER_REPORT");

    private String killArmed; // a crash point, or null

    /** How a partition cuts one worker call: the request never arrives, or it is processed and the reply never comes back. */
    private enum Cut { DROP, LOST_REPLY }

    /** If the worker is cut off, consumes one call and says how it is cut (and records it); otherwise null. */
    private Cut partitioned(String op, String what) {
        if (partitionLeft == 0) {
            return null;
        }
        partitionLeft--;
        Cut cut = rnd.nextBoolean() ? Cut.DROP : Cut.LOST_REPLY;
        cluster.faults().record(Faults.PARTITION, op + " " + what + (cut == Cut.DROP ? " dropped before the server" : " reply lost") + "; " + partitionLeft + " more call(s) cut");
        return cut;
    }

    /**
     * The worker process dies at {@code point}: everything it holds is gone (workflow tasks polled and not answered, activity
     * attempts polled and not answered, repeat answers not yet sent). Each dropped activity attempt the engine still has in
     * flight is lost to the worker: it ends by START_TO_CLOSE and counts, so it is recorded for O1. A held LATE attempt was
     * going to miss its deadline anyway and is not recorded. {@code polled} is the attempt being polled when the worker dies, if any.
     */
    private void killWorker(String point, String where, TaskToken polled, boolean inHand) {
        int lost = 0;
        for (ActHandle h : activityTasks) {
            if (h.behavior() != Plan.Behavior.LATE) {
                cluster.faults().recordLostAttempt(h.token().runId(), h.token().scheduledEventId(), h.token().attempt());
                lost++;
            }
        }
        if (polled != null) {
            cluster.faults().recordLostAttempt(polled.runId(), polled.scheduledEventId(), polled.attempt());
            lost++;
        }
        String dropped = workflowTasks.size() + " workflow task(s), " + activityTasks.size() + " activity task(s), " + repeatAnswers.size() + " repeat answer(s)";
        if (inHand && polled == null) {
            dropped += " and the workflow task in hand";
        }
        boolean tookSomething = lost > 0 || !workflowTasks.isEmpty() || !activityTasks.isEmpty() || !repeatAnswers.isEmpty() || inHand;
        workflowTasks.clear();
        activityTasks.clear();
        repeatAnswers.clear();
        repeatWts.clear();
        killArmed = null;
        if (!tookSomething) { // the worker died holding nothing: not a fault that happened
            cluster.faults().record(Faults.NOT_APPLICABLE, Faults.WORKER_KILL + " " + point + " at " + where + ": the worker held nothing");
            return;
        }
        cluster.faults().record(Faults.WORKER_KILL, point + " at " + where + "; dropped " + dropped + "; attempts lost=" + lost);
    }

    /** Jumps a clock can take, and the widest spread allowed between the fastest and slowest clock: under the 10 s task timeouts, so a task started on the slowest server is never past its deadline on the fastest. */
    private static final long[] SKEW_SECONDS = {-5, -3, -2, -1, 1, 2, 3, 5};
    private static final Duration MAX_SPREAD = Duration.ofSeconds(5);

    /**
     * Fault: one server's wall clock jumps (size and direction from the seed), then another server restarts so its shards
     * move to the others: a run that was written under one clock is now written under another. A forward jump never takes a
     * clock past the deadline of a task the worker means to answer in time (that would cost an attempt the plan cannot
     * predict, see {@link #advance}); a jump that would is turned into the same jump backwards.
     */
    private void skewStep() {
        int victim = rnd.nextInt(cluster.serverCount());
        Duration delta = Duration.ofSeconds(SKEW_SECONDS[rnd.nextInt(SKEW_SECONDS.length)]);
        int mover = rnd.nextInt(cluster.serverCount());
        if (!delta.isNegative()) {
            java.time.Instant earliest = null;
            for (ActHandle h : activityTasks) {
                if (h.behavior() != Plan.Behavior.LATE && (earliest == null || h.deadline().isBefore(earliest))) {
                    earliest = h.deadline();
                }
            }
            for (WtHandle h : workflowTasks) {
                if (!h.slow() && (earliest == null || h.deadline().isBefore(earliest))) {
                    earliest = h.deadline();
                }
            }
            java.time.Instant after = cluster.server(victim).now().plus(delta);
            if (earliest != null && after.isAfter(cluster.latestClock()) && !after.isBefore(earliest.minusMillis(1))) {
                delta = delta.negated();
            }
        }
        // keep the clocks within MAX_SPREAD of each other: shorten the jump so the spread is exactly the limit, or skip it
        java.time.Instant target = cluster.server(victim).now().plus(delta);
        java.time.Instant hi = target;
        java.time.Instant lo = target;
        for (int i = 0; i < cluster.serverCount(); i++) {
            if (i != victim) {
                java.time.Instant t = cluster.server(i).now();
                hi = t.isAfter(hi) ? t : hi;
                lo = t.isBefore(lo) ? t : lo;
            }
        }
        if (Duration.between(lo, hi).compareTo(MAX_SPREAD) > 0) {
            Duration over = Duration.between(lo, hi).minus(MAX_SPREAD);
            Duration shorter = delta.isNegative() ? delta.plus(over) : delta.minus(over);
            delta = shorter.isNegative() == delta.isNegative() && !shorter.isZero() ? shorter : Duration.ZERO;
        }
        if (delta.isZero()) {
            log("FAULT_NA", Faults.CLOCK_SKEW + " the clocks are already as far apart as allowed");
            return;
        }
        cluster.skewClock(victim, delta);
        String moved = "";
        if (cluster.serverCount() > 1) {
            var held = cluster.drop(mover);
            cluster.recover(mover, held);
            moved = "; server " + mover + " restarted, its shards " + held + " moved to the other servers";
        }
        cluster.faults().record(Faults.CLOCK_SKEW, "server " + victim + " clock " + (delta.isNegative() ? "" : "+") + delta.toSeconds() + "s" + moved);
    }

    /** A takeover was injected: from here a server may still list a shard it lost, and a fence on it is the engine working. */
    private boolean staleOwnersExist;

    /** Picks, from the seed, one of the enabled faults and injects it now (or says it was not applicable). */
    private void faultStep() {
        List<String> kinds = Faults.ALL.stream().filter(options.faults()::contains).toList();
        if (kinds.isEmpty()) {
            return;
        }
        String kind = kinds.get(rnd.nextInt(kinds.size()));
        switch (kind) {
            case Faults.DUP_TASK -> armDuplicate();
            case Faults.COMMIT_EXC -> {
                cluster.faults().armCommitException();
                log("FAULT_ARMED", Faults.COMMIT_EXC + " the next store write will commit and then throw");
            }
            case Faults.STALE_CONTEXT -> {
                staleOwnersExist = true;
                var outcome = StaleContext.inject(cluster, workflowIds.get(rnd.nextInt(workflowIds.size())));
                if (!outcome.applicable()) {
                    log("FAULT_NA", Faults.STALE_CONTEXT + " no other server could take the shard");
                }
            }
            case Faults.CLOCK_SKEW -> skewStep();
            case Faults.OWNER_DROP -> {
                if (rnd.nextBoolean()) { // between two requests: the process dies now
                    int victim = rnd.nextInt(cluster.serverCount());
                    var held = cluster.drop(victim);
                    cluster.faults().record(held.isEmpty() ? Faults.NOT_APPLICABLE : Faults.OWNER_DROP, (held.isEmpty() ? Faults.OWNER_DROP + " server " + victim + " held no shards" : "server " + victim + " died between requests; it held shards " + held));
                    cluster.recover(victim, held);
                    log("TAKEOVER", "server " + victim + " restarted, shards " + held + " taken over from their rows");
                } else { // between two operations of one request: the next committed write is the server's last
                    cluster.faults().armOwnerDropAfterCommit(rnd.nextInt(3));
                    log("FAULT_ARMED", Faults.OWNER_DROP + " the server that commits a write soon dies before that request's in-memory effects");
                }
            }
            case Faults.PARTITION -> {
                if (partitionLeft > 0) {
                    log("FAULT_NA", Faults.PARTITION + " the worker is already cut off");
                } else {
                    partitionLeft = 1 + rnd.nextInt(4);
                    log("FAULT_ARMED", Faults.PARTITION + " the next " + partitionLeft + " worker call(s) are cut off");
                }
            }
            case Faults.WORKER_KILL -> {
                String point = CRASH_POINTS.get(rnd.nextInt(CRASH_POINTS.size()));
                if (killArmed != null) {
                    log("FAULT_NA", Faults.WORKER_KILL + " one is already armed at " + killArmed);
                } else {
                    killArmed = point;
                    log("FAULT_ARMED", Faults.WORKER_KILL + " the worker dies at " + point);
                }
            }
            default -> log("FAULT_SKIPPED", kind + " is not implemented yet");
        }
    }

    /** Copies the fault list the engine seams recorded into the trace, in order. */
    private void flushFaults() {
        for (Faults.Fired f : cluster.faults().drain()) {
            if (f.kind().equals(Faults.NOT_APPLICABLE)) { // a fault that took nothing away: logged, never counted as injected
                log("FAULT_NA", f.detail());
                continue;
            }
            injected.merge(f.kind(), 1, Integer::sum);
            log("FAULT_" + f.kind(), f.detail());
        }
    }

    /** Arms an unstarted outbox row: the next time that task is polled, the same row is delivered again. */
    private void armDuplicate() {
        if (dupArmed != null) {
            log("FAULT_NA", Faults.DUP_TASK + " one is already armed");
            return;
        }
        var rows = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource()).query(
                "SELECT shard_id, task_id, kind, workflow_id, run_id, scheduled_event_id, task_queue FROM transfer_tasks"
                        + " WHERE kind IN (0, 1) ORDER BY shard_id, task_id",
                (rs, i) -> new TransferTask(rs.getInt(1), rs.getLong(2), rs.getInt(3), rs.getString(4),
                        rs.getObject(5, UUID.class), rs.getLong(6), rs.getString(7)));
        if (rows.isEmpty()) {
            log("FAULT_NA", Faults.DUP_TASK + " no unstarted task to duplicate");
            return;
        }
        dupArmed = rows.get(rnd.nextInt(rows.size()));
        log("FAULT_ARMED", Faults.DUP_TASK + " " + describe(dupArmed));
    }

    /** A task was just taken by a poll: if it is the armed one, deliver the same row again. */
    private void redeliverIfArmed(SimCluster.Server server, TaskToken token, int kind) {
        if (dupArmed != null && dupArmed.kind() == kind && dupArmed.runId().equals(token.runId())
                && dupArmed.scheduledEventId() == token.scheduledEventId()) {
            server.matching().push(dupArmed);
            cluster.faults().record(Faults.DUP_TASK, "task " + dupArmed.taskId() + " of " + describe(token) + " delivered a second time after its first start");
            dupArmed = null;
        }
    }

    private static String describe(TransferTask t) {
        return "kind=" + t.kind() + " " + t.workflowId() + "/" + t.runId().toString().substring(0, 8) + "@" + t.scheduledEventId() + " task=" + t.taskId();
    }

    // ----------------------------------------------------------------------------------- steps

    private void start() {
        String id = "wf-" + started;
        Plan plan = Plan.generate(planRnd);
        started++;
        workflowIds.add(id);
        try {
            var response = cluster.ownerOf(id).workflows().start(new StartWorkflowRequest(
                    id, SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, DweJson.mapper().valueToTree(plan.input()), null, null));
            plans.put(response.runId(), plan);
            expected.put(response.runId(), plan.expected());
            log("START", id + " run=" + response.runId());
        } catch (RuntimeException e) {
            if (InjectedFault.in(e)) { // committed, response lost: find the run it made, as a client retrying with the id would
                UUID run = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource()).queryForObject(
                        "SELECT run_id FROM workflow_executions WHERE workflow_id = ? AND state = 0 ORDER BY run_id DESC LIMIT 1", UUID.class, id); // two RUNNING rows exist only when I7 is already broken
                plans.put(run, plan);
                expected.put(run, plan.expected());
                log("START", id + " committed, then threw; run=" + run);
                return;
            }
            violations.add(new Violation("SIM", id, null, "start threw " + e));
            log("START", id + " threw " + e.getClass().getSimpleName());
        }
    }

    private void pollWorkflowTask() throws InterruptedException {
        var server = cluster.server(rnd.nextInt(cluster.serverCount()));
        Cut cut = partitioned("POLL_WT", "");
        if (cut == Cut.DROP) {
            log("POLL_WT", "dropped");
            return;
        }
        Optional<PollWorkflowTaskResponse> polled = server.workflows().pollWorkflowTask(POLL);
        if (polled.isEmpty()) {
            log("POLL_WT", "empty");
            return;
        }
        PollWorkflowTaskResponse task = polled.get();
        TaskToken token = task.taskToken();
        if (cut == Cut.LOST_REPLY) { // the task is started at the server; the worker never hears; the task timeout recovers it
            log("POLL_WT", "-> " + describe(token) + " started, reply lost");
            return;
        }
        redeliverIfArmed(server, token, TransferTask.WORKFLOW);
        if ("WT_AFTER_POLL".equals(killArmed)) {
            killWorker("WT_AFTER_POLL", describe(token), null, true); // the task it just polled is in its hand
            log("POLL_WT", "-> " + describe(token) + " worker died holding it");
            return;
        }
        try {
            List<Command> commands = WorkflowReplayer.replay(definition, token.runId(), task.history());
            boolean slow = rnd.nextInt(100) < SLOW_WORKER_PERCENT;
            workflowTasks.add(new WtHandle(token, commands, server.clock().instant().plus(WORKFLOW_TASK_TIMEOUT), slow));
            log("POLL_WT", "-> " + describe(token) + " commands=" + commands.size());
        } catch (RuntimeException e) {
            violations.add(new Violation("SIM", token.workflowId(), token.runId(), "the sim worker could not replay: " + e));
            log("POLL_WT", "-> " + describe(token) + " replay threw");
        }
    }

    private void answerWorkflowTask() {
        List<RepeatWt> due = repeatWts.stream().filter(r -> steps >= r.readyAtStep()).toList();
        if (!due.isEmpty() && (workflowTasks.isEmpty() || rnd.nextBoolean())) {
            RepeatWt r = due.get(0);
            repeatWts.remove(r);
            sendWtMustBeRefused(r);
            return;
        }
        if (workflowTasks.isEmpty()) {
            log("ANSWER_WT", "none due");
            return;
        }
        List<WtHandle> eligible = workflowTasks.stream().filter(t -> !t.slow() || cluster.nowOf(t.token().workflowId()).isAfter(t.deadline())).toList();
        if (eligible.isEmpty()) {
            log("ANSWER_WT", "none eligible: only slow workers hold tasks");
            return;
        }
        WtHandle h = eligible.get(rnd.nextInt(eligible.size()));
        Cut cut = partitioned("ANSWER_WT", describe(h.token()));
        if (cut == Cut.DROP) { // the worker keeps the task and sends the answer again later
            log("ANSWER_WT", describe(h.token()) + " dropped, kept for a retry");
            return;
        }
        workflowTasks.remove(h);
        try {
            cluster.ownerOf(h.token().workflowId()).workflows()
                    .completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(h.token(), h.commands()));
            if (cut == Cut.LOST_REPLY) { // applied; the worker thinks it failed and will send it again
                repeatWts.add(new RepeatWt(h.token(), h.commands(), steps + 1 + rnd.nextInt(30)));
                log("ANSWER_WT", describe(h.token()) + " applied, reply lost");
                return;
            }
            log("ANSWER_WT", describe(h.token()) + " accepted");
            if ("WT_AFTER_ANSWER".equals(killArmed)) {
                killWorker("WT_AFTER_ANSWER", describe(h.token()), null, false);
            }
        } catch (RuntimeException e) {
            refused("workflow-task", h.token(), e, "ANSWER_WT");
        }
    }

    private void pollActivityTask() throws InterruptedException {
        var server = cluster.server(rnd.nextInt(cluster.serverCount()));
        Cut cut = partitioned("POLL_ACT", "");
        if (cut == Cut.DROP) {
            log("POLL_ACT", "dropped");
            return;
        }
        Optional<PollActivityTaskResponse> polled = server.workflows().pollActivityTask(POLL);
        if (polled.isEmpty()) {
            log("POLL_ACT", "empty");
            return;
        }
        PollActivityTaskResponse task = polled.get();
        TaskToken token = task.taskToken();
        redeliverIfArmed(server, token, TransferTask.ACTIVITY);
        if (cut == Cut.LOST_REPLY) { // the attempt is started at the server; the worker never hears, so it never runs: lost
            cluster.faults().recordLostAttempt(token.runId(), token.scheduledEventId(), token.attempt());
            log("POLL_ACT", "-> " + describe(token) + " attempt=" + task.attempt() + " started, reply lost (attempt lost)");
            return;
        }
        Plan plan = plans.get(token.runId());
        int index = task.input().asInt();
        Plan.Behavior behavior = plan == null ? Plan.Behavior.OK : plan.behavior(index, task.attempt());
        if ("ACT_BEFORE_EFFECT".equals(killArmed)) {
            killWorker("ACT_BEFORE_EFFECT", describe(token) + " attempt=" + task.attempt(), token, true);
            log("POLL_ACT", "-> " + describe(token) + " attempt=" + task.attempt() + " worker died before the effect");
            return;
        }
        downstream.effect(task.idempotencyKey(), token, task.attempt()); // the worker runs the attempt, whatever it then reports
        if ("ACT_AFTER_EFFECT".equals(killArmed)) {
            killWorker("ACT_AFTER_EFFECT", describe(token) + " attempt=" + task.attempt(), token, true);
            log("POLL_ACT", "-> " + describe(token) + " attempt=" + task.attempt() + " worker died after the effect, before reporting");
            return;
        }
        if (behavior == Plan.Behavior.HANG) {
            log("POLL_ACT", "-> " + describe(token) + " attempt=" + task.attempt() + " HANG (never answered)");
            return;
        }
        java.time.Instant polledAt = server.clock().instant(); // the deadline is the starting server's clock plus the timeout, as in the timer row
        activityTasks.add(new ActHandle(token, index, behavior, polledAt.plusSeconds(plan == null ? 10 : plan.steps().get(index).startToCloseSeconds()),
                behavior == Plan.Behavior.LATE && rnd.nextInt(100) < 60));
        log("POLL_ACT", "-> " + describe(token) + " attempt=" + task.attempt() + " " + behavior);
    }

    private void answerActivityTask() {
        // Eligible: an in-time answer at any time; a LATE one only once its deadline has passed AND the timeout timer has
        // acted on the attempt; the repeat of an accepted answer once its delay is over.
        List<Object> eligible = new ArrayList<>();
        for (ActHandle h : activityTasks) {
            if (h.behavior() != Plan.Behavior.LATE || (cluster.nowOf(h.token().workflowId()).isAfter(h.deadline()) && attemptOver(h.token()) && (!h.waitForNext() || nextAttemptReached(h.token())))) {
                eligible.add(h);
            }
        }
        for (RepeatAnswer r : repeatAnswers) {
            if (steps >= r.readyAtStep()) {
                eligible.add(r);
            }
        }
        if (eligible.isEmpty()) {
            log("ANSWER_ACT", "none eligible");
            return;
        }
        Object picked = eligible.get(rnd.nextInt(eligible.size()));
        if (picked instanceof RepeatAnswer r) {
            repeatAnswers.remove(r);
            sendMustBeRefused(r.token(), r.index(), true, r.op(), "a repeated answer");
            return;
        }
        ActHandle h = (ActHandle) picked;
        activityTasks.remove(h);
        if (h.behavior() == Plan.Behavior.LATE) {
            boolean next = isStartedAtAnotherAttempt(h.token());
            sendMustBeRefused(h.token(), h.index(), rnd.nextBoolean(), next ? "ANSWER_LATE_VS_NEXT" : "ANSWER_LATE", "a late answer");
            return;
        }
        Cut cut = partitioned("ANSWER_ACT", describe(h.token()));
        if (cut == Cut.DROP) { // the worker keeps the result and sends it again later, still inside the deadline (the clock waits for it)
            activityTasks.add(h);
            log("ANSWER_ACT", describe(h.token()) + " dropped, kept for a retry");
            return;
        }
        var workflows = cluster.ownerOf(h.token().workflowId()).workflows();
        try {
            if (h.behavior() == Plan.Behavior.FAIL) {
                workflows.failActivityTask(new RespondActivityTaskFailedRequest(h.token(), new Failure("SimFailure", "planned", "")));
            } else {
                workflows.completeActivityTask(new RespondActivityTaskCompletedRequest(h.token(), TextNode.valueOf("r" + h.index())));
            }
            if (cut == Cut.LOST_REPLY) { // applied; the worker thinks it failed and will send it again
                repeatAnswers.add(new RepeatAnswer(h.token(), h.index(), steps + 1 + rnd.nextInt(30), "ANSWER_RETRY"));
                log("ANSWER_ACT", describe(h.token()) + " " + h.behavior() + " applied, reply lost");
            } else {
                log("ANSWER_ACT", describe(h.token()) + " " + h.behavior() + " accepted");
            }
            if (h.behavior() == Plan.Behavior.DUPLICATE) {
                repeatAnswers.add(new RepeatAnswer(h.token(), h.index(), steps + 1 + rnd.nextInt(40), "ANSWER_DUP"));
            }
            if ("ACT_AFTER_REPORT".equals(killArmed)) {
                killWorker("ACT_AFTER_REPORT", describe(h.token()), null, false);
            }
        } catch (RuntimeException e) {
            refused("activity", h.token(), e, "ANSWER_ACT");
        }
    }

    /** The retry of a workflow-task answer the engine already applied: it must be refused. Accepted is a violation (STALE). */
    private void sendWtMustBeRefused(RepeatWt r) {
        try {
            cluster.ownerOf(r.token().workflowId()).workflows().completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(r.token(), r.commands()));
            violations.add(new Violation("STALE", r.token().workflowId(), r.token().runId(),
                    "a retried workflow-task answer for " + describe(r.token()) + " was ACCEPTED by the engine"));
            log("ANSWER_RETRY", describe(r.token()) + " ACCEPTED");
        } catch (RuntimeException e) {
            refused("workflow-task", r.token(), e, "ANSWER_RETRY");
        }
    }

    /** Sends an answer the engine must refuse as stale. Accepted is a violation (STALE); any other exception is a SIM finding. */
    private void sendMustBeRefused(TaskToken token, int index, boolean complete, String op, String what) {
        var workflows = cluster.ownerOf(token.workflowId()).workflows();
        try {
            if (complete) {
                workflows.completeActivityTask(new RespondActivityTaskCompletedRequest(token, TextNode.valueOf("r" + index)));
            } else {
                workflows.failActivityTask(new RespondActivityTaskFailedRequest(token, new Failure("SimFailure", "late", "")));
            }
            violations.add(new Violation("STALE", token.workflowId(), token.runId(),
                    what + " for " + describe(token) + " was ACCEPTED by the engine"));
            log(op, describe(token) + " ACCEPTED");
        } catch (RuntimeException e) {
            refused("activity", token, e, op);
        }
    }

    /** True once the engine no longer has this attempt in flight: its timeout fired, or the activity closed. */
    private boolean attemptOver(TaskToken token) {
        int[] row = activityRow(token);
        return row == null || row[0] != dev.dwe.server.history.ActivityRow.STARTED || row[1] != token.attempt();
    }

    /** The next attempt of this activity is in flight, or there will be no next attempt. */
    private boolean nextAttemptReached(TaskToken token) {
        int[] row = activityRow(token);
        return row == null || row[0] == dev.dwe.server.history.ActivityRow.CLOSED || isStartedAtAnotherAttempt(token);
    }

    private boolean isStartedAtAnotherAttempt(TaskToken token) {
        int[] row = activityRow(token);
        return row != null && row[0] == dev.dwe.server.history.ActivityRow.STARTED && row[1] != token.attempt();
    }

    private int[] activityRow(TaskToken token) {
        var rows = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource()).query(
                "SELECT state, attempt FROM activity_state WHERE shard_id = ? AND workflow_id = ? AND run_id = ? AND scheduled_event_id = ?",
                (rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)}, token.shardId(), token.workflowId(), token.runId(), token.scheduledEventId());
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** After quiescence every answer still held is for a closed run: send them all, each must be refused. */
    // Assumes quiescence means no RUNNING run: an in-time answer still held would otherwise be answered late and misreported as ACCEPTED.
    private void drainHeldAnswers() {
        for (ActHandle h : List.copyOf(activityTasks)) {
            activityTasks.remove(h);
            sendMustBeRefused(h.token(), h.index(), true, "ANSWER_DRAIN", "an answer after the run closed");
        }
        for (RepeatAnswer r : List.copyOf(repeatAnswers)) {
            repeatAnswers.remove(r);
            sendMustBeRefused(r.token(), r.index(), true, r.op(), "a repeated answer");
        }
        for (RepeatWt r : List.copyOf(repeatWts)) {
            repeatWts.remove(r);
            sendWtMustBeRefused(r);
        }
    }

    private void advance() {
        Duration d = ADVANCES[rnd.nextInt(ADVANCES.length)];
        // An answer that arrives after its start-to-close timeout is rightly rejected and costs an attempt, which the
        // plan cannot predict. So the clock never passes the deadline of an activity task the worker means to answer:
        // only a planned HANG times out. A slow workflow-task worker (about 12%) answers only after the timeout; that answer is refused as stale and the task is redelivered.
        // A deadline is an instant on the clock of the server that started the task; the timer fires on whichever server owns
        // the shard when it is due, which a takeover can change, so the room is measured on the latest clock of any server.
        for (ActHandle h : activityTasks) {
            if (h.behavior() == Plan.Behavior.LATE) {
                continue; // a late worker is meant to miss its deadline
            }
            Duration room = Duration.between(cluster.latestClock(), h.deadline()).minusMillis(1);
            if (room.compareTo(d) < 0) {
                d = room;
            }
        }
        for (WtHandle h : workflowTasks) {
            if (!h.slow()) {
                Duration room = Duration.between(cluster.latestClock(), h.deadline()).minusMillis(1);
                if (room.compareTo(d) < 0) {
                    d = room;
                }
            }
        }
        if (d.compareTo(Duration.ofMillis(1)) < 0) {
            log("ADVANCE", "blocked by an in-flight task");
            return;
        }
        cluster.advanceAll(d);
        log("ADVANCE", d.toString());
    }

    /** A user timer as first seen: real time then, and its delay on the clock of the server that owned it then. */
    private record TimerSeen(java.time.Instant real, Duration delay) {}

    private final Map<Long, TimerSeen> userTimers = new java.util.TreeMap<>();

    /**
     * Notes each new user timer row with the real time it appeared at and its delay (due minus the owner's clock), so a firing
     * can be compared with real time however the clocks of the servers have drifted. Observation only (ADR-030).
     */
    private void trackUserTimers() {
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource());
        jdbc.query("SELECT task_id, workflow_id, fire_at FROM timer_tasks WHERE kind = 0", rs -> {
            long id = rs.getLong(1);
            if (!userTimers.containsKey(id)) {
                java.time.Instant due = rs.getTimestamp(3).toInstant();
                userTimers.put(id, new TimerSeen(cluster.realNow(), Duration.between(cluster.nowOf(rs.getString(2)), due)));
            }
        });
    }

    private void fireTimers() {
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource());
        var before = new java.util.TreeSet<>(jdbc.queryForList("SELECT task_id FROM timer_tasks WHERE kind = 0", Long.class));
        for (int i = 0; i < cluster.serverCount(); i++) {
            cluster.server(i).timers().runDue();
        }
        log("FIRE", "all servers");
        if (!before.isEmpty()) {
            var after = new java.util.HashSet<Long>(jdbc.queryForList("SELECT task_id FROM timer_tasks WHERE kind = 0", Long.class));
            for (long id : before) {
                TimerSeen seen = userTimers.get(id);
                if (after.contains(id) || seen == null) {
                    continue;
                }
                // observed, never asserted (ADR-030): the firing server's clock was ahead of the one that started the timer, so it fired before its delay had passed in real time
                Duration elapsed = Duration.between(seen.real(), cluster.realNow());
                if (elapsed.compareTo(seen.delay().minusMillis(1)) < 0) {
                    observed.merge("timer_fired_early_by_skew", 1, Integer::sum);
                    log("OBSERVED", "timer_fired_early_by_skew timer " + id + " fired " + seen.delay().minus(elapsed).toMillis() + " ms before its delay had passed");
                }
            }
        }
    }

    private void scan() {
        int queued = 0;
        int timers = 0;
        for (int i = 0; i < cluster.serverCount(); i++) {
            queued += cluster.server(i).scanner().scanOnce();
            timers += cluster.server(i).timerRescanner().rescanOnce();
        }
        log("SCAN", "requeued=" + queued + " timers=" + timers);
    }

    /** Starting a workflow id that is RUNNING must be refused; once its run is closed the id may be started again. */
    private void duplicateStart() {
        duplicates++;
        String id = workflowIds.get(rnd.nextInt(workflowIds.size()));
        boolean running = Boolean.TRUE.equals(new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource()).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM workflow_executions WHERE workflow_id = ? AND state = 0)", Boolean.class, id));
        Plan plan = Plan.generate(planRnd);
        try {
            var response = cluster.ownerOf(id).workflows().start(new StartWorkflowRequest(
                    id, SimWorkflow.TYPE, SimWorkflow.TASK_QUEUE, DweJson.mapper().valueToTree(plan.input()), null, null));
            if (running) {
                violations.add(new Violation("I7", id, response.runId(), "a second start of a RUNNING workflow id was accepted"));
            } else {
                plans.put(response.runId(), plan);
                expected.put(response.runId(), plan.expected());
            }
            log("DUP_START", id + " accepted run=" + response.runId());
        } catch (AlreadyRunningException e) {
            if (!running) {
                violations.add(new Violation("SIM", id, null, "start refused as already running, but no run is RUNNING"));
            }
            log("DUP_START", id + " refused");
        } catch (RuntimeException e) {
            if (InjectedFault.in(e)) { // committed, response lost: the start was accepted, as in START
                UUID run = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource()).queryForObject(
                        "SELECT run_id FROM workflow_executions WHERE workflow_id = ? AND state = 0 ORDER BY run_id DESC LIMIT 1", UUID.class, id); // two RUNNING rows exist only when I7 is already broken
                if (running) { // a refusal commits nothing, so a commit that then threw means the engine accepted it
                    violations.add(new Violation("I7", id, run, "a second start of a RUNNING workflow id was accepted"));
                } else {
                    plans.put(run, plan);
                    expected.put(run, plan.expected());
                }
                log("DUP_START", id + " committed, then threw; run=" + run);
                return;
            }
            violations.add(new Violation("SIM", id, null, "duplicate start threw " + e));
            log("DUP_START", id + " threw " + e.getClass().getSimpleName());
        }
    }

    // ----------------------------------------------------------------------------------- helpers

    /** Refusals the engine is meant to give a late or repeated answer. Any other exception is a finding, not a rejection. */
    static boolean isExpectedRefusal(RuntimeException e) {
        return e instanceof dev.dwe.server.service.StaleTaskException;
    }

    private void refused(String kind, TaskToken token, RuntimeException e, String op) {
        if (InjectedFault.in(e)) {
            log(op, describe(token) + " outcome unknown: " + e.getClass().getSimpleName() + " after commit");
        } else if (isExpectedRefusal(e)) {
            rejected.merge(kind + ":" + e.getClass().getSimpleName(), 1, Integer::sum);
            log(op, describe(token) + " rejected " + e.getClass().getSimpleName());
        } else {
            violations.add(new Violation("SIM", token.workflowId(), token.runId(),
                    "engine threw " + e + " answering " + describe(token) + " (not a legitimate refusal)"));
            log(op, describe(token) + " THREW " + e.getClass().getSimpleName());
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private int runningCount() {
        Integer n = new org.springframework.jdbc.core.JdbcTemplate(cluster.dataSource())
                .queryForObject("SELECT count(*) FROM workflow_executions WHERE state = 0", Integer.class);
        return n == null ? 0 : n;
    }

    /**
     * I7 and I4 can be true only for an instant, and at quiescence no run is RUNNING, so both are read between steps:
     * one consistent snapshot of the RUNNING runs. Reads only: it never changes what the run does.
     */
    private final Snapshot.Running running;

    private void sampleMidRun() {
        Snapshot live = running.load();
        violations.addAll(Invariants.singleLiveRun(live));
        for (Violation x : Invariants.noLostWorkflow(live)) {
            sampled.putIfAbsent(x.rule() + "|" + x.workflowId() + "|" + x.runId() + "|" + x.detail(),
                    new Violation(x.rule(), x.workflowId(), x.runId(), x.detail() + " [seen at step " + steps + "]"));
        }
    }

    private static String describe(TaskToken t) {
        return t.workflowId() + "/" + t.runId().toString().substring(0, 8) + "@" + t.scheduledEventId() + "#" + t.attempt();
    }

    private Map<String, Long> opMillis() {
        Map<String, Long> m = new TreeMap<>();
        opNanos.forEach((k, v) -> m.put(k, v / 1_000_000));
        return m;
    }

    private void log(String op, String detail) {
        lastOp = op;
        ops.merge(op, 1, Integer::sum);
        String line = steps + " " + op + " " + detail;
        traceDigest.update(line.getBytes(StandardCharsets.UTF_8));
        if (options.keepTrace()) {
            trace.add(line);
        }
        tail.addLast(line);
        if (tail.size() > 60) {
            tail.removeFirst();
        }
    }
}
