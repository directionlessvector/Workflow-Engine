package dev.dwe.examples.fulfilment;

import dev.dwe.examples.order.Downstream;
import dev.dwe.examples.order.Order;
import dev.dwe.sdk.Activity;
import java.net.URI;

/** Each call tells the outside world its stable idempotency key (invariant 4) and the attempt number. */
public class FulfilmentActivitiesImpl implements FulfilmentActivities {

    private final Downstream downstream;

    public FulfilmentActivitiesImpl(URI downstream) {
        this.downstream = new Downstream(downstream);
    }

    @Override
    public String takePayment(Order order) {
        return call("/take-payment", "charge-" + order.orderId());
    }

    @Override
    public String reserveStock(Order order) {
        return call("/reserve-stock", "reservation-" + order.orderId());
    }

    @Override
    public String sendConfirmation(Order order) {
        return call("/send-confirmation", "confirmation-" + order.orderId());
    }

    private String call(String path, String result) {
        downstream.post(path, Activity.idempotencyKey() + " " + Activity.attempt());
        return result;
    }
}
