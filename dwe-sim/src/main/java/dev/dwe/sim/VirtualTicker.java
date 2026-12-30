package dev.dwe.sim;

import dev.dwe.server.config.Ticker;
import java.time.Duration;

/** Monotonic nanos the driver owns: the fair-share window and self-fence read this, never the real clock. */
public final class VirtualTicker implements Ticker {

    private volatile long nanos = 1_000_000_000L;

    public void advance(Duration d) {
        nanos += d.toNanos();
    }

    public void reset() {
        nanos = 1_000_000_000L;
    }

    @Override
    public long nanos() {
        return nanos;
    }
}
