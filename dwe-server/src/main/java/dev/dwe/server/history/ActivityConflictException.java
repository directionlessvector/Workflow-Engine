package dev.dwe.server.history;

/** An activity row was not at the (attempt, state) the transition expected: another transition won. */
public class ActivityConflictException extends RuntimeException {

    public ActivityConflictException(long scheduledEventId, int state, int attempt) {
        super("activity " + scheduledEventId + " is no longer at state " + state + ", attempt " + attempt);
    }
}
