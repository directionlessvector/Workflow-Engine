package dev.dwe.examples.order;

import java.net.URI;

public class InventoryActivitiesImpl implements InventoryActivities {

    private final Downstream downstream;

    public InventoryActivitiesImpl(URI downstream) {
        this.downstream = new Downstream(downstream);
    }

    @Override
    public Reservation reserve(Order order) {
        downstream.post("/reserve", order.orderId());
        return new Reservation("rs-" + order.orderId());
    }
}
