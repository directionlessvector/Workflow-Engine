package dev.dwe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.event.Event;
import dev.dwe.common.event.EventType;
import dev.dwe.common.json.DweJson;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Pins the stored identity of every event type. Both the SMALLINT written to
 * {@code history_events.event_type} and the JSON {@code type} discriminator written into the payload
 * live in committed histories, so changing either one corrupts every history already stored.
 *
 * <p>If this test fails, do not edit the expected values. Add a new event type instead.
 */
class EventTypeCodesTest {

    private record Pinned(String jsonName, int code, Class<? extends Event> type) {}

    private static final List<Pinned> PINNED = List.of(
            new Pinned("WorkflowExecutionStarted", 1, Event.WorkflowExecutionStarted.class),
            new Pinned("WorkflowExecutionCompleted", 2, Event.WorkflowExecutionCompleted.class),
            new Pinned("WorkflowExecutionFailed", 3, Event.WorkflowExecutionFailed.class),
            new Pinned("WorkflowExecutionTimedOut", 4, Event.WorkflowExecutionTimedOut.class),
            new Pinned("WorkflowExecutionTerminated", 5, Event.WorkflowExecutionTerminated.class),
            new Pinned("WorkflowExecutionContinuedAsNew", 6, Event.WorkflowExecutionContinuedAsNew.class),
            new Pinned("WorkflowTaskScheduled", 10, Event.WorkflowTaskScheduled.class),
            new Pinned("WorkflowTaskStarted", 11, Event.WorkflowTaskStarted.class),
            new Pinned("WorkflowTaskCompleted", 12, Event.WorkflowTaskCompleted.class),
            new Pinned("WorkflowTaskFailed", 13, Event.WorkflowTaskFailed.class),
            new Pinned("WorkflowTaskTimedOut", 14, Event.WorkflowTaskTimedOut.class),
            new Pinned("ActivityTaskScheduled", 20, Event.ActivityTaskScheduled.class),
            new Pinned("ActivityTaskStarted", 21, Event.ActivityTaskStarted.class),
            new Pinned("ActivityTaskCompleted", 22, Event.ActivityTaskCompleted.class),
            new Pinned("ActivityTaskFailed", 23, Event.ActivityTaskFailed.class),
            new Pinned("ActivityTaskTimedOut", 24, Event.ActivityTaskTimedOut.class),
            new Pinned("ActivityTaskCancelRequested", 25, Event.ActivityTaskCancelRequested.class),
            new Pinned("ActivityTaskCanceled", 26, Event.ActivityTaskCanceled.class),
            new Pinned("TimerStarted", 30, Event.TimerStarted.class),
            new Pinned("TimerFired", 31, Event.TimerFired.class),
            new Pinned("TimerCanceled", 32, Event.TimerCanceled.class),
            new Pinned("WorkflowExecutionSignaled", 40, Event.WorkflowExecutionSignaled.class),
            new Pinned("WorkflowExecutionCancelRequested", 41, Event.WorkflowExecutionCancelRequested.class),
            new Pinned("MarkerRecorded", 50, Event.MarkerRecorded.class));

    @Test
    void thePinnedTableCoversEveryPermittedEventExactlyOnce() {
        Set<Class<?>> permitted = Arrays.stream(Event.class.getPermittedSubclasses()).collect(Collectors.toSet());
        Set<Class<?>> pinned = PINNED.stream().map(Pinned::type).collect(Collectors.toSet());

        assertEquals(permitted, pinned);
        assertEquals(PINNED.size(), pinned.size(), "an event class is pinned twice");
    }

    @Test
    void everyEventTypeHasItsPinnedCode() {
        for (Pinned p : PINNED) {
            assertEquals(p.code(), EventType.of(p.type()).code(), p.jsonName() + " code changed");
        }
    }

    @Test
    void theCodesArePinnedWithNoUnpinnedEventTypeHiding() {
        assertEquals(PINNED.size(), EventType.values().length);
        for (EventType type : EventType.values()) {
            assertTrue(
                    PINNED.stream().anyMatch(p -> p.code() == type.code() && p.type() == type.eventClass()),
                    type + " is not in the pinned table");
        }
    }

    @Test
    void codesAreUniqueAndFitInASmallint() {
        Set<Integer> seen = new HashSet<>();
        for (EventType type : EventType.values()) {
            assertTrue(seen.add((int) type.code()), "duplicate code " + type.code());
            assertTrue(type.code() > 0, "codes start above zero so a defaulted 0 is never a valid type");
        }
    }

    @Test
    void aCodeLooksUpItsTypeAndAnUnknownCodeFails() {
        for (Pinned p : PINNED) {
            assertEquals(p.type(), EventType.fromCode((short) p.code()).eventClass());
        }
        assertThrows(IllegalArgumentException.class, () -> EventType.fromCode((short) 0));
        assertThrows(IllegalArgumentException.class, () -> EventType.fromCode((short) 999));
    }

    @Test
    void anEventReportsItsOwnType() {
        for (Event event : Samples.allEvents()) {
            assertEquals(event.getClass(), event.type().eventClass());
        }
    }

    @Test
    void theJsonTypeNameIsAnExplicitStringNotTheClassName() throws Exception {
        for (Event event : Samples.allEvents()) {
            JsonNode tree = DweJson.mapper().readTree(DweJson.mapper().writeValueAsString(event));
            Pinned pinned = PINNED.stream()
                    .filter(p -> p.type() == event.getClass())
                    .findFirst()
                    .orElseThrow();
            assertEquals(pinned.jsonName(), tree.get("type").asText());
        }
    }
}
