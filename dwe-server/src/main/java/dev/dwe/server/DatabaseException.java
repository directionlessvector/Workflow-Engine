package dev.dwe.server;

import java.sql.SQLException;

/** An unexpected database failure. Expected outcomes (fenced, conflict) have their own types. */
public class DatabaseException extends RuntimeException {

    public DatabaseException(String message, SQLException cause) {
        super(message, cause);
    }
}
