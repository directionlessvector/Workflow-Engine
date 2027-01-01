package dev.dwe.examples.fulfilment;

import dev.dwe.examples.order.Order;
import dev.dwe.sdk.WorkflowMethod;

/** The crash-recovery demo: take payment, reserve stock, send a confirmation. */
public interface FulfilmentWorkflow {

    @WorkflowMethod
    String fulfil(Order order);
}
