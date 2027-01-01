package dev.dwe.sim.record;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.Failure;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondActivityTaskCompletedRequest;
import dev.dwe.common.api.RespondActivityTaskFailedRequest;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.order.OrderWorkflow;
import dev.dwe.examples.order.OrderWorkflowImpl;
import dev.dwe.examples.scenario.Scenario;
import dev.dwe.examples.scenario.ScenarioWorkflow;
import dev.dwe.examples.scenario.ScenarioWorkflowImpl;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import dev.dwe.sim.SimCluster;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Records the replay-compatibility fixtures (S3.2): real histories, written by the real engine services over real Postgres
 * (the simulation's cluster, virtual clock, seeded ids), with the example workflows run through the SDK's own replayer, so
 * a fixture is what a deployed engine would have stored for that workflow at the time of recording.
 *
 * <p>Run by hand, never by the test run: {@code ./gradlew :dwe-sim:recordHistories}. It rewrites
 * {@code dwe-examples/src/test/resources/histories/*.json}; the files are committed, and a changed fixture in a diff is
 * the event that says "the history format or the workflow changed". {@code ReplayCompatibilityTest} (dwe-examples) replays
 * them against the workflow classes as they are today. Fixed seeds make a re-recording byte-identical.
 */
public final class HistoryRecorder {

    private static final PollTaskRequest POLL = new PollTaskRequest("fixtures", "recorder");

    /** How the recorder's activity worker answers: a result, or a failure, per (activity type, attempt). */
    private interface Worker extends BiFunction<PollActivityTaskResponse, Integer, Object> {}

    private record Fixture(String name, long seed, String workflowClass, WorkflowDefinition definition, String input, Worker worker,
            String closes, String what) {}

    private static List<Fixture> fixtures() {
        WorkflowDefinition order = WorkflowDefinition.of(OrderWorkflow.class, OrderWorkflowImpl::new);
        WorkflowDefinition scenario = WorkflowDefinition.of(ScenarioWorkflow.class, () -> new ScenarioWorkflowImpl(false));
        Worker ok = (t, attempt) -> switch (t.activityType()) {
            case "charge" -> obj("chargeId", "ch-" + t.idempotencyKey().substring(0, 8));
            case "reserve" -> obj("reservationId", "rs-" + t.idempotencyKey().substring(0, 8));
            default -> TextNode.valueOf("ping");
        };
        Worker keyedThirdTime = (t, attempt) -> attempt < 3 ? new Failure("IllegalStateException", "not yet, attempt " + attempt, "") : TextNode.valueOf(t.idempotencyKey());
        Worker alwaysDeclines = (t, attempt) -> new Failure("IllegalStateException", "card declined", "");
        return List.of(
                new Fixture("order-happy-path", 101, OrderWorkflowImpl.class.getName(), order,
                        "{\"orderId\":\"o-1\",\"amountCents\":4200}", ok, "WorkflowExecutionCompleted", "charge, then reserve, then complete"),
                new Fixture("activity-retry-then-success", 102, ScenarioWorkflowImpl.class.getName(), scenario,
                        "{\"name\":\"keyed\",\"seconds\":0}", keyedThirdTime, "WorkflowExecutionCompleted", "an activity fails twice and succeeds on its third attempt (attempts live in the activity row, so the history carries only the outcome)"),
                new Fixture("sleep", 103, ScenarioWorkflowImpl.class.getName(), scenario,
                        "{\"name\":\"sleep\",\"seconds\":5}", ok, "WorkflowExecutionCompleted", "a user timer"),
                new Fixture("markers", 104, ScenarioWorkflowImpl.class.getName(), scenario,
                        "{\"name\":\"markers\",\"seconds\":0}", ok, "WorkflowExecutionCompleted", "Workflow.now, randomUUID, newRandom and sideEffect (a marker), then an activity"),
                new Fixture("activity-failure", 105, ScenarioWorkflowImpl.class.getName(), scenario,
                        "{\"name\":\"alwaysFails\",\"seconds\":0}", alwaysDeclines, "WorkflowExecutionFailed", "an activity fails all three attempts (the history carries only the final failure) and the workflow fails"));
    }

    private static ObjectNode obj(String key, String value) {
        return DweJson.mapper().createObjectNode().put(key, value);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("usage: HistoryRecorder <output directory>");
        }
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        for (var e : recordAll().entrySet()) {
            Files.writeString(out.resolve(e.getKey() + ".json"), e.getValue());
            System.out.println("recorded " + e.getKey());
        }
    }

    /** Every fixture's file content, by name, as {@code main} would write it. Writes nothing (used to check a re-recording is identical). */
    public static java.util.Map<String, String> recordAll() throws IOException, InterruptedException {
        java.util.Map<String, String> all = new java.util.TreeMap<>();
        for (Fixture f : fixtures()) {
            all.put(f.name(), record(f) + "\n");
        }
        return all;
    }

    static String record(Fixture f) throws IOException, InterruptedException {
        ObjectMapper m = DweJson.mapper();
        try (SimCluster cluster = SimCluster.start(SimCluster.Options.of(f.seed()))) {
            var server = cluster.server(0);
            String workflowId = "fixture-" + f.name();
            var started = server.workflows().start(new StartWorkflowRequest(workflowId, f.definition().name(), POLL.taskQueue(), m.readTree(f.input()), null, null));
            int shard = -1;
            List<Event> history = List.of();
            for (int guard = 0; guard < 400; guard++) {
                Optional<PollWorkflowTaskResponse> wt = server.workflows().pollWorkflowTask(POLL);
                if (wt.isPresent()) {
                    shard = wt.get().taskToken().shardId();
                    List<Command> commands = WorkflowReplayer.replay(f.definition(), started.runId(), wt.get().history());
                    server.workflows().completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(wt.get().taskToken(), commands));
                    history = server.history().readHistory(shard, workflowId, started.runId());
                    if (history.get(history.size() - 1).getClass().getSimpleName().equals(f.closes())) {
                        break;
                    }
                    continue;
                }
                Optional<PollActivityTaskResponse> act = server.workflows().pollActivityTask(POLL);
                if (act.isPresent()) {
                    Object answer = f.worker().apply(act.get(), act.get().attempt());
                    if (answer instanceof Failure failure) {
                        server.workflows().failActivityTask(new RespondActivityTaskFailedRequest(act.get().taskToken(), failure));
                    } else {
                        server.workflows().completeActivityTask(new RespondActivityTaskCompletedRequest(act.get().taskToken(), (JsonNode) answer));
                    }
                    continue;
                }
                cluster.advanceAll(Duration.ofSeconds(1));
                server.timers().runDue();
                server.scanner().scanOnce();
            }
            if (history.isEmpty() || !history.get(history.size() - 1).getClass().getSimpleName().equals(f.closes())) {
                throw new IllegalStateException(f.name() + " did not end in " + f.closes() + ": " + history);
            }
            ObjectNode doc = m.createObjectNode();
            doc.put("name", f.name());
            doc.put("what", f.what());
            doc.put("workflowClass", f.workflowClass());
            doc.put("workflowType", f.definition().name());
            doc.put("input", f.input());
            doc.put("ends", f.closes());
            doc.set("history", m.valueToTree(m.readValue(m.writerFor(new TypeReference<List<Event>>() {}).writeValueAsString(history), JsonNode.class)));
            return m.writerWithDefaultPrettyPrinter().writeValueAsString(doc);
        }
    }

    private HistoryRecorder() {}
}
