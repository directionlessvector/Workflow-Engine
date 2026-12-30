package dev.dwe.server.shard;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.dwe.server.DbTest;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Who owns a shard right now, as published in the shards table (ADR-024). A hint: the fence is what makes it safe. */
class OwnerDirectoryTest extends DbTest {

    private static final long SECOND = 1_000_000_000L;
    private final AtomicLong nanos = new AtomicLong();

    private ShardLeaseRepository leases() {
        return new ShardLeaseRepository(dataSource, Duration.ofSeconds(30), Duration.ofSeconds(2));
    }

    private OwnerDirectory directory() {
        return new OwnerDirectory(dataSource, nanos::get, Duration.ofSeconds(5));
    }

    private void expire(int shard) {
        jdbc.update("UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = ?", shard);
    }

    @Test
    void theDirectoryNamesTheLiveOwnersAddress() {
        new ShardBootstrap(dataSource).bootstrap(2);
        leases().acquire(0, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();

        var dir = directory();

        assertEquals(Optional.of(URI.create("http://a:8080")), dir.ownerOf(0));
        assertEquals(Optional.empty(), dir.ownerOf(1), "nobody has acquired shard 1");
    }

    @Test
    void anExpiredLeaseHasNoOwnerEvenThoughTheRowStillNamesOne() {
        new ShardBootstrap(dataSource).bootstrap(1);
        leases().acquire(0, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        expire(0);

        assertEquals(Optional.empty(), directory().ownerOf(0));
    }

    @Test
    void anOwnerWithoutAnAddressCannotBeForwardedTo() {
        new ShardBootstrap(dataSource).bootstrap(1);
        leases().acquire(0, "a", null).orElseThrow();

        assertEquals(Optional.empty(), directory().ownerOf(0));
    }

    @Test
    void theDirectoryRefreshesAfterAnOwnerChange() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var repo = leases();
        repo.acquire(0, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        var dir = directory();
        assertEquals(Optional.of(URI.create("http://a:8080")), dir.ownerOf(0));

        expire(0);
        repo.acquire(0, "b", null, "http://b:8080", Duration.ofSeconds(2)).orElseThrow();
        assertEquals(Optional.of(URI.create("http://a:8080")), dir.ownerOf(0), "a cached answer is served until it is stale or invalidated");

        dir.invalidate(0);
        assertEquals(Optional.of(URI.create("http://b:8080")), dir.ownerOf(0));
    }

    @Test
    void aStaleCacheRefreshesByItself() {
        new ShardBootstrap(dataSource).bootstrap(1);
        var repo = leases();
        repo.acquire(0, "a", null, "http://a:8080", Duration.ofSeconds(2)).orElseThrow();
        var dir = directory();
        dir.ownerOf(0);
        expire(0);
        repo.acquire(0, "b", null, "http://b:8080", Duration.ofSeconds(2)).orElseThrow();

        nanos.set(6 * SECOND);

        assertEquals(Optional.of(URI.create("http://b:8080")), dir.ownerOf(0));
    }
}
