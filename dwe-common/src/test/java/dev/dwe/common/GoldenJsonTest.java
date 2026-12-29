package dev.dwe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Golden files are hand-written JSON that committed histories would contain. A round trip alone
 * cannot catch a renamed field or a changed date format, because both sides change together.
 * These fixtures fail the moment the wire format moves.
 *
 * <p>If one fails, the format changed. That is a compatibility break for every stored history,
 * not a fixture to regenerate.
 */
class GoldenJsonTest {

    static Stream<Arguments> events() {
        return Stream.of(
                Arguments.of(Named.of("WorkflowExecutionStarted", "workflow-execution-started"), Samples.allEvents().get(0)),
                Arguments.of(Named.of("ActivityTaskScheduled", "activity-task-scheduled"), Samples.allEvents().get(11)),
                Arguments.of(Named.of("ActivityTaskFailed", "activity-task-failed"), Samples.allEvents().get(14)),
                Arguments.of(Named.of("TimerStarted", "timer-started"), Samples.allEvents().get(18)),
                Arguments.of(Named.of("WorkflowExecutionContinuedAsNew", "workflow-execution-continued-as-new"), Samples.allEvents().get(5)),
                Arguments.of(Named.of("MarkerRecorded", "marker-recorded"), Samples.allEvents().get(23)));
    }

    static Stream<Arguments> commands() {
        return Stream.of(
                Arguments.of(Named.of("ScheduleActivityTask", "schedule-activity-task"), Samples.allCommands().get(0)),
                Arguments.of(Named.of("ContinueAsNewWorkflowExecution", "continue-as-new-workflow-execution"), Samples.allCommands().get(7)));
    }

    @ParameterizedTest(name = "event {0}")
    @MethodSource("events")
    void anEventSerializesToExactlyTheCommittedJson(String fixture, Event event) throws Exception {
        assertEquals(golden("event-" + fixture), serialized(event));
    }

    @ParameterizedTest(name = "event {0}")
    @MethodSource("events")
    void theCommittedJsonDeserializesToTheExpectedEvent(String fixture, Event event) throws Exception {
        Event read = DweJson.mapper().readValue(goldenText("event-" + fixture), Event.class);

        assertEquals(event, read);
    }

    @ParameterizedTest(name = "command {0}")
    @MethodSource("commands")
    void aCommandSerializesToExactlyTheCommittedJson(String fixture, Command command) throws Exception {
        assertEquals(golden("command-" + fixture), serialized(command));
    }

    @ParameterizedTest(name = "command {0}")
    @MethodSource("commands")
    void theCommittedJsonDeserializesToTheExpectedCommand(String fixture, Command command) throws Exception {
        Command read = DweJson.mapper().readValue(goldenText("command-" + fixture), Command.class);

        assertEquals(command, read);
    }

    // Re-parse the written text so numeric node types match what a parsed fixture produces.
    private static JsonNode serialized(Object value) throws Exception {
        return DweJson.mapper().readTree(DweJson.mapper().writeValueAsString(value));
    }

    private static JsonNode golden(String name) throws Exception {
        return DweJson.mapper().readTree(goldenText(name));
    }

    private static String goldenText(String name) throws Exception {
        try (InputStream in = GoldenJsonTest.class.getResourceAsStream("/golden/" + name + ".json")) {
            if (in == null) {
                throw new IllegalStateException("missing golden fixture " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
