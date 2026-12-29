package dev.dwe.sdk.internal;

/**
 * Thrown inside a workflow thread to unwind it when its replay is over. An {@link Error}, so
 * {@code catch (Exception e)} in workflow code cannot swallow it.
 */
final class DestroyedError extends Error {

    DestroyedError() {
        super("workflow thread destroyed", null, false, false);
    }
}
