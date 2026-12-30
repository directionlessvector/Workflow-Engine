package dev.dwe.server.activity;

import dev.dwe.common.RetryPolicy;
import java.time.Duration;

/** Pure retry arithmetic. Attempts are numbered from 1; {@code maximumAttempts} 0 means unlimited. */
public final class RetryBackoff {

    /** Applied when a command carries no policy. */
    public static final RetryPolicy DEFAULT = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3);

    private RetryBackoff() {}

    public static RetryPolicy orDefault(RetryPolicy policy) {
        return policy == null ? DEFAULT : policy;
    }

    /** True if attempt {@code failedAttempt} may be followed by another. */
    public static boolean hasAttemptsLeft(RetryPolicy policy, int failedAttempt) {
        return policy.maximumAttempts() == 0 || failedAttempt < policy.maximumAttempts();
    }

    /** The wait after attempt {@code failedAttempt} failed: initial * coefficient^(n-1), capped. */
    public static Duration delayAfter(RetryPolicy policy, int failedAttempt) {
        double millis = policy.initialInterval().toMillis() * Math.pow(policy.backoffCoefficient(), failedAttempt - 1);
        double capped = Math.min(millis, (double) policy.maximumInterval().toMillis());
        return Duration.ofMillis((long) capped);
    }
}
