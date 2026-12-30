package dev.dwe.server.config;

/**
 * Monotonic time for lease bookkeeping (the fair-share window, the renewer's self-fence clock). Production is
 * {@code System::nanoTime}; the simulation supplies virtual nanos so no lease logic depends on real time (ADR-028).
 */
@FunctionalInterface
public interface Ticker {

    long nanos();

    static Ticker system() {
        return System::nanoTime;
    }
}
