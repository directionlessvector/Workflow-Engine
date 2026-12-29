package dev.dwe.examples.order;

import dev.dwe.sdk.WorkflowMethod;

public interface OrderWorkflow {

    @WorkflowMethod
    OrderResult placeOrder(Order order);
}
