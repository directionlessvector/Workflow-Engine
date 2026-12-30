package dev.dwe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.event.Event;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The one list of events that close a run (invariant check I1 reads it). Adding an event type fails
 * this test until the new type is classified here, so the checker cannot silently miss a terminal type.
 */
class TerminalEventsTest {

    private static final Set<String> TERMINAL = Set.of(
            "WorkflowExecutionCompleted", "WorkflowExecutionFailed", "WorkflowExecutionTimedOut",
            "WorkflowExecutionTerminated", "WorkflowExecutionContinuedAsNew");

    @Test
    void everyEventTypeIsClassifiedAndOnlyTheClosingOnesAreTerminal() {
        Map<String, Boolean> byType = new TreeMap<>();
        for (Class<?> c : Event.class.getPermittedSubclasses()) {
            byType.put(c.getSimpleName(), Event.terminalTypes().contains(c));
        }

        assertTrue(byType.size() > 20, "every permitted Event subtype: " + byType.keySet());
        TERMINAL.forEach(n -> assertTrue(byType.containsKey(n), n + " is not an event type"));
        byType.forEach((name, terminal) -> assertEquals(TERMINAL.contains(name), terminal, name));
    }
}
