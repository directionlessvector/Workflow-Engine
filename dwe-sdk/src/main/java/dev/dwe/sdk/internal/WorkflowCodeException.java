package dev.dwe.sdk.internal;

/** The workflow method itself threw. Phase 1 reports it; failing the run is a later phase. */
public class WorkflowCodeException extends RuntimeException {

    public WorkflowCodeException(Throwable cause) {
        super("workflow code threw " + cause, cause);
    }
}
