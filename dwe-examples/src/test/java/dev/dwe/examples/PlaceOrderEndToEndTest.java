package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.examples.order.Order;
import dev.dwe.examples.order.OrderResult;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Phase 1, exit criterion 1: placeOrder runs to completion with exactly the expected history. */
class PlaceOrderEndToEndTest {

    /** 01-architecture.md, section 3: what a two-activity workflow writes, event by event. */
    static final List<String> EXPECTED_HISTORY = List.of(
            "1 WorkflowExecutionStarted",
            "2 WorkflowTaskScheduled",
            "3 WorkflowTaskStarted",
            "4 WorkflowTaskCompleted",
            "5 ActivityTaskScheduled charge",
            "6 ActivityTaskStarted",
            "7 ActivityTaskCompleted",
            "8 WorkflowTaskScheduled",
            "9 WorkflowTaskStarted",
            "10 WorkflowTaskCompleted",
            "11 ActivityTaskScheduled reserve",
            "12 ActivityTaskStarted",
            "13 ActivityTaskCompleted",
            "14 WorkflowTaskScheduled",
            "15 WorkflowTaskStarted",
            "16 WorkflowTaskCompleted",
            "17 WorkflowExecutionCompleted");

    static List<String> describe(List<Event> history) {
        return history.stream().map(e -> e.eventId() + " " + e.getClass().getSimpleName()
                + (e instanceof Event.ActivityTaskScheduled a ? " " + a.activityType() : "")).toList();
    }

    private E2eHarness harness;

    @BeforeEach
    void startDeployment() throws Exception {
        harness = new E2eHarness(Duration.ofSeconds(2));
    }

    @AfterEach
    void stopDeployment() throws Exception {
        harness.close();
    }

    @Test
    @Timeout(180)
    void placeOrderRunsBothActivitiesAndCompletesWithTheExactHistory() throws Exception {
        harness.startWorker("w1", 0);
        UUID run = harness.startOrder("order-1", new Order("order-1", 4999));

        E2eHarness.await(() -> harness.state("order-1") == 1, Duration.ofSeconds(60), "order-1 to complete");

        List<Event> history = harness.history("order-1", run);
        assertEquals(EXPECTED_HISTORY, describe(history));
        var completed = (Event.WorkflowExecutionCompleted) history.get(16);
        assertEquals(new OrderResult("order-1", "ch-order-1", "rs-order-1"),
                DweJson.mapper().treeToValue(completed.result(), OrderResult.class));
        assertEquals(1, harness.downstream().count("/charge"));
        assertEquals(1, harness.downstream().count("/reserve"));
    }
}
