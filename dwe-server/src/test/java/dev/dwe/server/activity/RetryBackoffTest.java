package dev.dwe.server.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.dwe.common.RetryPolicy;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RetryBackoffTest {

    private static final RetryPolicy POLICY = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(10), 4);

    @Test
    void theDelayAfterTheFirstFailureIsTheInitialIntervalAndGrowsByTheCoefficient() {
        assertEquals(Duration.ofSeconds(1), RetryBackoff.delayAfter(POLICY, 1));
        assertEquals(Duration.ofSeconds(2), RetryBackoff.delayAfter(POLICY, 2));
        assertEquals(Duration.ofSeconds(4), RetryBackoff.delayAfter(POLICY, 3));
    }

    @Test
    void theDelayIsCappedAtTheMaximumInterval() {
        assertEquals(Duration.ofSeconds(10), RetryBackoff.delayAfter(POLICY, 5));
        assertEquals(Duration.ofSeconds(10), RetryBackoff.delayAfter(POLICY, 500));
    }

    @Test
    void maximumAttemptsBoundsTheNumberOfAttempts() {
        assertTrue(RetryBackoff.hasAttemptsLeft(POLICY, 3));
        assertFalse(RetryBackoff.hasAttemptsLeft(POLICY, 4), "attempt 4 of 4 was the last");
        assertFalse(RetryBackoff.hasAttemptsLeft(POLICY, 5));
    }

    @Test
    void zeroMaximumAttemptsMeansUnlimited() {
        var unlimited = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(10), 0);
        assertTrue(RetryBackoff.hasAttemptsLeft(unlimited, 1_000_000));
    }

    @Test
    void aSingleAttemptPolicyNeverRetries() {
        var once = new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(10), 1);
        assertFalse(RetryBackoff.hasAttemptsLeft(once, 1));
    }

    @Test
    void aCoefficientOfOneGivesAConstantDelay() {
        var flat = new RetryPolicy(Duration.ofSeconds(3), 1.0, Duration.ofSeconds(30), 9);
        assertEquals(Duration.ofSeconds(3), RetryBackoff.delayAfter(flat, 6));
    }

    @Test
    void aMissingPolicyUsesTheDocumentedDefault() {
        assertEquals(RetryBackoff.DEFAULT, RetryBackoff.orDefault(null));
        assertEquals(3, RetryBackoff.DEFAULT.maximumAttempts());
        assertEquals(POLICY, RetryBackoff.orDefault(POLICY));
    }
}
