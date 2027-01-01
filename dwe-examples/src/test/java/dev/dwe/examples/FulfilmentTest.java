package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.examples.fulfilment.FulfilmentActivitiesImpl;
import dev.dwe.examples.fulfilment.FulfilmentWorkflowImpl;
import dev.dwe.examples.order.Order;
import dev.dwe.sdk.Activity;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class FulfilmentTest {

    @Test
    void eachActivityPostsItsIdempotencyKeyAndAttemptToItsOwnPath() throws Exception {
        try (DemoDownstream d = new DemoDownstream(0, true)) {
            FulfilmentActivitiesImpl a = new FulfilmentActivitiesImpl(URI.create("http://127.0.0.1:" + d.port()));
            Order order = new Order("o-1", 100);
            Activity.runWith("run-1:5", 1, () -> a.takePayment(order));
            Activity.runWith("run-1:8", 2, () -> a.reserveStock(order));
            Activity.runWith("run-1:11", 1, () -> a.sendConfirmation(order));
            assertEquals("/take-payment run-1:5 1", d.calls("/take-payment").get(0));
            assertEquals("/reserve-stock run-1:8 2", d.calls("/reserve-stock").get(0));
            assertEquals("/send-confirmation run-1:11 1", d.calls("/send-confirmation").get(0));
        }
    }

    @Test
    void theInterruptedStepCanBeRetriedAndIsNoticedWithinSecondsOfTheWorkerDying() {
        var options = FulfilmentWorkflowImpl.OPTIONS;
        assertTrue(options.retryPolicy().maximumAttempts() >= 2, "a second attempt must be allowed");
        assertTrue(options.timeouts().startToClose().compareTo(Duration.ofSeconds(5)) <= 0);
    }
}
