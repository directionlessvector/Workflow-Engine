package dev.dwe.sim;

import java.sql.SQLException;

/** Thrown by the sim's DataSource after a commit that really happened: the caller sees a failure, the database kept the write. */
public final class InjectedFault extends SQLException {
    public InjectedFault(String message) {
        super(message, "08006"); // connection failure; deliberately not 23505, which the store reads as a unique violation
    }

    /** True if {@code e} or one of its causes is an injected fault. */
    public static boolean in(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof InjectedFault) {
                return true;
            }
        }
        return false;
    }
}
