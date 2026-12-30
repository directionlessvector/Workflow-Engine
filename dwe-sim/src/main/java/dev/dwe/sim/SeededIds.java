package dev.dwe.sim;

import dev.dwe.server.config.IdSource;
import java.util.Random;
import java.util.UUID;

/** Run ids and owner ids drawn from the seed, so the same seed gives the same ids. Single-threaded by design. */
public final class SeededIds implements IdSource {

    private Random random;

    public SeededIds(long seed) {
        this.random = new Random(seed);
    }

    /** Starts the sequence again, as if the object were new: a reused cluster must behave like a fresh one. */
    public synchronized void reseed(long seed) {
        this.random = new Random(seed);
    }

    @Override
    public synchronized UUID next() {
        return new UUID(random.nextLong(), random.nextLong());
    }
}
