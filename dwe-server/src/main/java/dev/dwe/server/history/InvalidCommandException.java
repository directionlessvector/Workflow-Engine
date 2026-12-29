package dev.dwe.server.history;

/** A command the server will not append. The workflow task fails; nothing is written. */
public class InvalidCommandException extends RuntimeException {

    public InvalidCommandException(String message) {
        super(message);
    }
}
