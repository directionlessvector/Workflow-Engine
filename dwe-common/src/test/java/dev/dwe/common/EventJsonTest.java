package dev.dwe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class EventJsonTest {

    static List<Event> events() {
        return Samples.allEvents();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("events")
    void everyEventRoundTripsThroughJsonAsTheEventInterface(Event original) throws Exception {
        String json = DweJson.mapper().writeValueAsString(original);

        Event restored = DweJson.mapper().readValue(json, Event.class);

        assertEquals(original, restored);
    }

    @Test
    void samplesCoverEveryPermittedEventSoNewEventsCannotSkipTheRoundTrip() {
        Set<Class<?>> permitted = Arrays.stream(Event.class.getPermittedSubclasses()).collect(Collectors.toSet());
        Set<Class<?>> sampled = Samples.allEvents().stream().map(Object::getClass).collect(Collectors.toSet());

        assertEquals(permitted, sampled);
        assertEquals(24, permitted.size());
    }

    @Test
    void anEventListRoundTripsPolymorphically() throws Exception {
        List<Event> original = Samples.allEvents();
        var listType = new TypeReference<List<Event>>() {};

        // writerFor, not writeValueAsString: a bare List erases its element type, and Jackson then
        // omits the "type" discriminator. Events are stored one per row, so this only bites lists.
        String json = DweJson.mapper().writerFor(listType).writeValueAsString(original);
        List<Event> restored = DweJson.mapper().readValue(json, listType);

        assertEquals(original, restored);
    }

    @Test
    void anAbsentPayloadIsExplicitJsonNullAndSurvivesTheRoundTrip() throws Exception {
        var started = new Event.WorkflowExecutionStarted(1, Samples.T, "placeOrder", "orders", null, null);

        assertEquals(NullNode.getInstance(), started.input());
        Event restored = DweJson.mapper().readValue(DweJson.mapper().writeValueAsString(started), Event.class);
        assertEquals(started, restored);
    }

    @Test
    void runTimeoutIsOptionalAndOmittedFromJsonWhenAbsent() throws Exception {
        var started = new Event.WorkflowExecutionStarted(1, Samples.T, "placeOrder", "orders", Samples.INPUT, null);

        JsonNode tree = DweJson.mapper().readTree(DweJson.mapper().writeValueAsString(started));
        assertFalse(tree.has("runTimeout"));

        Event restored = DweJson.mapper().readValue(tree.toString(), Event.class);
        var restoredStarted = assertInstanceOf(Event.WorkflowExecutionStarted.class, restored);
        assertEquals(null, restoredStarted.runTimeout());
    }

    @Test
    void timestampsAndDurationsAreIso8601TextNeverNumbers() throws Exception {
        JsonNode tree = DweJson.mapper().readTree(DweJson.mapper().writeValueAsString(Samples.allEvents().get(0)));

        assertTrue(tree.get("eventTime").isTextual());
        assertTrue(tree.get("runTimeout").isTextual());
    }

    @Test
    void anUnknownEventTypeFailsLoudlyRatherThanDeserializingToSomethingElse() {
        String json = "{\"type\":\"NoSuchEvent\",\"eventId\":1,\"eventTime\":\"2026-01-02T03:04:05.123Z\"}";

        assertThrows(JsonProcessingException.class, () -> DweJson.mapper().readValue(json, Event.class));
    }

    @Test
    void aMissingTypeDiscriminatorFailsLoudly() {
        String json = "{\"eventId\":1,\"eventTime\":\"2026-01-02T03:04:05.123Z\"}";

        assertThrows(JsonProcessingException.class, () -> DweJson.mapper().readValue(json, Event.class));
    }
}
