package dev.dwe.sim;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Time the driver owns: it moves only when {@link #advance} is called, and may be moved backwards (clock skew). */
public final class VirtualClock extends Clock {

    public static final Instant EPOCH = Instant.parse("2026-01-01T00:00:00Z");

    private volatile Instant now = EPOCH;

    public void advance(Duration d) {
        now = now.plus(d);
    }

    public void reset() {
        now = EPOCH;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return now;
    }
}
