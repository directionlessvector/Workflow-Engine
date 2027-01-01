package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.order.OrderWorkflow;
import dev.dwe.examples.order.OrderWorkflowImpl;
import dev.dwe.examples.scenario.ScenarioWorkflow;
import dev.dwe.examples.scenario.ScenarioWorkflowImpl;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * S3.2: a history a past build stored must still replay against the workflow classes as they are today, or a deploy strands
 * every running workflow. The fixtures in {@code src/test/resources/histories} were recorded from the real engine by
 * {@code ./gradlew :dwe-sim:recordHistories} (never by this test) and are committed. Each is replayed in full and at every
 * workflow-task boundary, as the engine would have replayed it when the task was handed out; a mismatch fails the test
 * named after the fixture. Changing a workflow in a way that is not replay-compatible makes this red; the fix is a version
 * marker, not re-recording.
 */
class ReplayCompatibilityTest {

    private static final Path DIR = Path.of("src/test/resources/histories");

    /** The workflow classes under test as they are today, by the class name a fixture records. */
    private static final Map<String, WorkflowDefinition> DEFINITIONS = Map.of(
            OrderWorkflowImpl.class.getName(), WorkflowDefinition.of(OrderWorkflow.class, OrderWorkflowImpl::new),
            ScenarioWorkflowImpl.class.getName(), WorkflowDefinition.of(ScenarioWorkflow.class, () -> new ScenarioWorkflowImpl(false)));

    private static List<Path> fixtures() throws IOException {
        try (Stream<Path> files = Files.list(DIR)) {
            return files.filter(f -> f.getFileName().toString().endsWith(".json")).sorted().toList();
        }
    }

    @Test
    void theFixtureSetIsTheOneTheIssueNames() throws IOException {
        assertEquals(List.of("activity-failure", "activity-retry-then-success", "markers", "order-happy-path", "sleep"),
                fixtures().stream().map(f -> f.getFileName().toString().replace(".json", "")).toList());
    }

    @TestFactory
    Stream<DynamicTest> everyCommittedHistoryStillReplays() throws IOException {
        return fixtures().stream().map(f -> DynamicTest.dynamicTest(f.getFileName().toString(), () -> replay(f)));
    }

    private static void replay(Path file) throws IOException {
        JsonNode doc = DweJson.mapper().readTree(Files.readString(file));
        String fixture = file.getFileName().toString();
        WorkflowDefinition definition = DEFINITIONS.get(doc.get("workflowClass").asText());
        assertNotNull(definition, fixture + ": no definition for " + doc.get("workflowClass").asText());
        List<Event> history = DweJson.mapper().readValue(doc.get("history").toString(), new TypeReference<List<Event>>() {});
        assertEquals(doc.get("ends").asText(), history.get(history.size() - 1).getClass().getSimpleName(), fixture + " ends");
        UUID run = UUID.fromString("00000000-0000-0000-0000-000000000001"); // the run id only seeds Workflow.randomUUID; replay reads the recorded values

        assertDoesNotThrow(() -> WorkflowReplayer.replay(definition, run, history), fixture + ": full history");
        for (int i = 0; i < history.size(); i++) {
            if (history.get(i) instanceof Event.WorkflowTaskStarted) {
                List<Event> prefix = history.subList(0, i + 1);
                int upTo = i + 1;
                assertDoesNotThrow(() -> WorkflowReplayer.replay(definition, run, prefix), fixture + ": history up to event " + upTo);
            }
        }
    }
}
