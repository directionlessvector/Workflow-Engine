package dev.dwe.sim;

import java.util.List;

/** What the workflow code sees: the shape of each step. It never sees how an activity will behave. */
public record SimInput(List<StepSpec> steps) {

    public record StepSpec(boolean sleep, int seconds, int maxAttempts, int startToCloseSeconds) {}
}
