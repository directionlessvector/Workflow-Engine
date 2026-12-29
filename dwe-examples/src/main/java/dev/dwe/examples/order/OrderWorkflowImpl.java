package dev.dwe.examples.order;

import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;

/**
 * Workflow code: deterministic, no I/O, replayed from the top on every task. Everything with a
 * side effect is an activity call; here, charge first and then reserve.
 */
public class OrderWorkflowImpl implements OrderWorkflow {

    @Override
    public OrderResult placeOrder(Order order) {
        ActivityOptions options = ActivityOptions.defaults();
        PaymentActivities payments = Workflow.newActivityStub(PaymentActivities.class, options);
        InventoryActivities inventory = Workflow.newActivityStub(InventoryActivities.class, options);

        Receipt receipt = payments.charge(order);
        Reservation reservation = inventory.reserve(order);

        return new OrderResult(order.orderId(), receipt.chargeId(), reservation.reservationId());
    }
}
