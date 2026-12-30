package dev.dwe.server.history;

import java.time.Instant;

/** One {@code activity_state} row. States: 0 SCHEDULED, 1 STARTED, 2 BACKOFF, 3 CLOSED. */
public record ActivityRow(
        long scheduledEventId, int attempt, int state, String idempotencyKey, Instant startedAt, String workerId) {

    public static final int SCHEDULED = 0;
    public static final int STARTED = 1;
    public static final int BACKOFF = 2;
    public static final int CLOSED = 3;
}
