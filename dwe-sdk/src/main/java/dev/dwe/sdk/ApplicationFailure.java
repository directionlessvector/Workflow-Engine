package dev.dwe.sdk;

import dev.dwe.common.Failure;

/**
 * Thrown by workflow code to fail the workflow on purpose, with a type and message the caller can
 * read. Any other exception escaping workflow code is a bug in the code, not an outcome: it fails
 * the workflow task, which is retried until the code is fixed (invariant 6).
 */
public final class ApplicationFailure extends RuntimeException {

    private final String type;

    public ApplicationFailure(String type, String message) {
        super(message);
        this.type = type;
    }

    public String type() {
        return type;
    }

    public Failure toFailure() {
        return new Failure(type, getMessage(), "");
    }
}
