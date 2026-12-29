package dev.dwe.server.history;

/** Another run of this workflow id is live and the request id is not one that started it. */
public class AlreadyRunningException extends RuntimeException {

    public AlreadyRunningException(String workflowId) {
        super("workflow " + workflowId + " already has a running run");
    }
}
