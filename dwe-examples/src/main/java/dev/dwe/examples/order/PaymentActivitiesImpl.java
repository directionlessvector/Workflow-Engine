package dev.dwe.examples.order;

import java.net.URI;

/**
 * Phase 1 sends no idempotency key: a retried charge would charge twice. The stable key
 * (run id + scheduled event id) arrives with Phase 2, invariant 4.
 */
public class PaymentActivitiesImpl implements PaymentActivities {

    private final Downstream downstream;

    public PaymentActivitiesImpl(URI downstream) {
        this.downstream = new Downstream(downstream);
    }

    @Override
    public Receipt charge(Order order) {
        downstream.post("/charge", order.orderId());
        return new Receipt("ch-" + order.orderId());
    }
}
