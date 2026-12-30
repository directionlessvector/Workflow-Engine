package dev.dwe.examples.scenario;

import dev.dwe.examples.order.Downstream;
import dev.dwe.sdk.Activity;
import java.net.URI;

public class ScenarioActivitiesImpl implements ScenarioActivities {

    private final Downstream downstream;

    public ScenarioActivitiesImpl(URI downstream) {
        this.downstream = new Downstream(downstream);
    }

    @Override
    public String ping(Step step) {
        return "ping";
    }

    @Override
    public String pong(Step step) {
        return "pong";
    }

    @Override
    public String alwaysFails(Step step) {
        downstream.post("/always-fails", step.label());
        throw new IllegalStateException("card declined");
    }

    @Override
    public String keyed(Step step) {
        int attempt = Activity.attempt();
        downstream.post("/keyed", Activity.idempotencyKey() + " " + attempt);
        if (attempt < 3) {
            throw new IllegalStateException("not yet, attempt " + attempt);
        }
        return Activity.idempotencyKey();
    }

    @Override
    public String hold(Step step) {
        downstream.post("/hold", Activity.idempotencyKey());
        return Activity.idempotencyKey();
    }

    @Override
    public String failsOnce(Step step) {
        if (Activity.attempt() < 2) {
            throw new IllegalStateException("first attempt fails");
        }
        return "ok";
    }
}
