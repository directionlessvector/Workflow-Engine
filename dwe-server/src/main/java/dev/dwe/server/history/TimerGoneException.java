package dev.dwe.server.history;

/** The timer row a handler meant to consume is already gone: someone else handled or cancelled it. */
public class TimerGoneException extends RuntimeException {

    public TimerGoneException(long taskId) {
        super("timer " + taskId + " is already consumed");
    }
}
