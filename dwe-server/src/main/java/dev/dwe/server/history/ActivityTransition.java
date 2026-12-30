package dev.dwe.server.history;

import java.time.Instant;

/**
 * One compare-and-set on an activity row: applies only if the row is at ({@code fromState},
 * {@code fromAttempt}). {@code startedAt} and {@code workerId} are written when non-null.
 */
public record ActivityTransition(
        long scheduledEventId, int fromState, int fromAttempt, int toState, int toAttempt, Instant startedAt, String workerId) {}
