package dev.dwe.sdk.internal;

/**
 * The workflow code produced a command that history says it did not produce. The workflow task
 * must fail and nothing may be appended: a corrupt history is unrecoverable, a failed task is
 * retryable (invariant 5).
 */
public final class NonDeterminismException extends RuntimeException {

    public NonDeterminismException(String message) {
        super(message);
    }
}
