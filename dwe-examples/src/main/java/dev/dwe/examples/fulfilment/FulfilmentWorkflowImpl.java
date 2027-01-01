package dev.dwe.examples.fulfilment;

import dev.dwe.common.RetryPolicy;
import dev.dwe.examples.order.Order;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import java.time.Duration;

public class FulfilmentWorkflowImpl implements FulfilmentWorkflow {

    /** startToClose 5 s: a dead worker's activity is noticed within seconds (the order demo's 60 s would not be). */
    public static final ActivityOptions OPTIONS = ActivityOptions.defaults()
            .withRetryPolicy(new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(10), 3))
            .withTimeouts(Duration.ofSeconds(30), Duration.ofSeconds(5));

    @Override
    public String fulfil(Order order) {
        FulfilmentActivities steps = Workflow.newActivityStub(FulfilmentActivities.class, OPTIONS);
        String payment = steps.takePayment(order);
        String reservation = steps.reserveStock(order);
        String confirmation = steps.sendConfirmation(order);
        return payment + "," + reservation + "," + confirmation;
    }
}
