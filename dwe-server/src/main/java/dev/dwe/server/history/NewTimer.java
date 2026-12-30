package dev.dwe.server.history;

import java.time.Instant;

/** A {@code timer_tasks} row to create. {@code kind} is one of the constants on {@link TimerTask}. */
public record NewTimer(int kind, Instant fireAt, long startedEventId, int attempt) {}
