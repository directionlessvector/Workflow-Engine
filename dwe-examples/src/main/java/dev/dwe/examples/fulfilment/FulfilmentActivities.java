package dev.dwe.examples.fulfilment;

import dev.dwe.examples.order.Order;

public interface FulfilmentActivities {

    String takePayment(Order order);

    String reserveStock(Order order);

    String sendConfirmation(Order order);
}
