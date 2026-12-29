package dev.dwe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.json.DweJson;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class CommandJsonTest {

    static List<Command> commands() {
        return Samples.allCommands();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("commands")
    void everyCommandRoundTripsThroughJsonAsTheCommandInterface(Command original) throws Exception {
        String json = DweJson.mapper().writeValueAsString(original);

        Command restored = DweJson.mapper().readValue(json, Command.class);

        assertEquals(original, restored);
    }

    @Test
    void samplesCoverEveryPermittedCommandSoNewCommandsCannotSkipTheRoundTrip() {
        Set<Class<?>> permitted = Arrays.stream(Command.class.getPermittedSubclasses()).collect(Collectors.toSet());
        Set<Class<?>> sampled = Samples.allCommands().stream().map(Object::getClass).collect(Collectors.toSet());

        assertEquals(permitted, sampled);
        assertEquals(8, permitted.size());
    }

    @Test
    void aCommandListRoundTripsPolymorphically() throws Exception {
        List<Command> original = Samples.allCommands();
        var listType = new TypeReference<List<Command>>() {};

        // writerFor keeps the element type, so each command carries its "type" discriminator.
        String json = DweJson.mapper().writerFor(listType).writeValueAsString(original);
        List<Command> restored = DweJson.mapper().readValue(json, listType);

        assertEquals(original, restored);
    }

    @Test
    void anAbsentResultIsExplicitJsonNull() throws Exception {
        var complete = new Command.CompleteWorkflowExecution(null);

        assertEquals(NullNode.getInstance(), complete.result());
        Command restored = DweJson.mapper().readValue(DweJson.mapper().writeValueAsString(complete), Command.class);
        assertEquals(complete, restored);
    }

    @Test
    void continueAsNewCarriesNoRunIdBecauseTheServerAssignsIt() {
        var components = Arrays.stream(Command.ContinueAsNewWorkflowExecution.class.getRecordComponents())
                .map(c -> c.getName())
                .toList();

        assertEquals(List.of("input"), components);
    }

    @Test
    void anUnknownCommandTypeFailsLoudly() {
        assertThrows(
                JsonProcessingException.class,
                () -> DweJson.mapper().readValue("{\"type\":\"NoSuchCommand\"}", Command.class));
    }
}
