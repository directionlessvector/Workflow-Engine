package dev.dwe.server.service;

/** The task answered is no longer the one in flight (already answered, or the run moved on). */
public class StaleTaskException extends RuntimeException {

    public StaleTaskException(String message) {
        super(message);
    }
}
