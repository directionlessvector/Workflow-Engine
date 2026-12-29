package dev.dwe.server.history;

/**
 * A start request id was already used by a different workflow id. Request ids are unique per
 * shard, not per workflow, so returning that run would silently hand back the wrong workflow.
 */
public class RequestIdConflictException extends RuntimeException {

    public RequestIdConflictException(String requestId, String existingWorkflowId, String requestedWorkflowId) {
        super("request id " + requestId + " already started workflow " + existingWorkflowId
                + ", not " + requestedWorkflowId);
    }
}
