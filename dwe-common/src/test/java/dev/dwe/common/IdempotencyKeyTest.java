package dev.dwe.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Invariant 4: the key is (run_id, scheduled_event_id) and is identical across every attempt. */
class IdempotencyKeyTest {

    private static final UUID RUN = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void theKeyIsTheRunIdAndTheScheduledEventId() {
        assertEquals("11111111-2222-3333-4444-555555555555:5", IdempotencyKey.of(RUN, 5));
    }

    @Test
    void differentActivitiesOfOneRunGetDifferentKeys() {
        assertNotEquals(IdempotencyKey.of(RUN, 5), IdempotencyKey.of(RUN, 9));
    }

    @Test
    void differentRunsGetDifferentKeysForTheSameEventId() {
        assertNotEquals(IdempotencyKey.of(RUN, 5), IdempotencyKey.of(UUID.randomUUID(), 5));
    }

    @Test
    void thereIsNoWayToPassAnAttemptIn() {
        List<List<Class<?>>> signatures = Arrays.stream(IdempotencyKey.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .map(Method::getParameterTypes)
                .map(Arrays::asList)
                .toList();

        assertEquals(List.of(List.<Class<?>>of(UUID.class, long.class)), signatures,
                "folding the attempt into the key would break idempotency across retries");
    }
}
