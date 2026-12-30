package dev.dwe.examples.scenario;

public interface ScenarioActivities {

    String ping(Step step);

    String pong(Step step);

    /** Calls the downstream, then throws every time. */
    String alwaysFails(Step step);

    /** Reports its idempotency key and attempt to the downstream; fails until the third attempt. */
    String keyed(Step step);

    /** Calls a downstream that may hold the call open; the worker running it can be killed meanwhile. */
    String hold(Step step);

    /** Fails its first attempt, succeeds on the second. */
    String failsOnce(Step step);
}
