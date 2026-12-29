package dev.dwe.sdk.client;

/** The server answered with an error status. {@code code} is the server's stable error code, when it sent one. */
public class DweApiException extends RuntimeException {

    private final int status;
    private final String code;

    public DweApiException(int status, String code, String message) {
        super("HTTP " + status + (code == null ? "" : " " + code) + (message == null ? "" : ": " + message));
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
