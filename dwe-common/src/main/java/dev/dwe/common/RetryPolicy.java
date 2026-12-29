package dev.dwe.common;

import java.time.Duration;

/** Exponential backoff for activity attempts. Interpretation lives in the server, not here. */
public record RetryPolicy(
        Duration initialInterval, double backoffCoefficient, Duration maximumInterval, int maximumAttempts) {}
