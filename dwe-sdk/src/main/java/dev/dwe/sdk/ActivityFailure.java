package dev.dwe.sdk;

import dev.dwe.common.Failure;

/**
 * Thrown in workflow code when an activity ended in failure after its retries, or timed out. Carries
 * the original cause as recorded in history. Not catching it fails the workflow with that cause.
 */
public final class ActivityFailure extends RuntimeException {

    private final Failure failure;

    public ActivityFailure(Failure failure) {
        super(failure.type() + ": " + failure.message());
        this.failure = failure;
    }

    public Failure failure() {
        return failure;
    }
}
