package dev.dwe.common;

import java.util.UUID;

/**
 * The key an activity can hand to a downstream service so a retry is harmless (invariant 4):
 * derived from {@code (run_id, scheduled_event_id)} and nothing else. There is deliberately no
 * parameter for the attempt: the key must be identical across every attempt of the activity.
 */
public final class IdempotencyKey {

    private IdempotencyKey() {}

    public static String of(UUID runId, long scheduledEventId) {
        return runId + ":" + scheduledEventId;
    }
}
