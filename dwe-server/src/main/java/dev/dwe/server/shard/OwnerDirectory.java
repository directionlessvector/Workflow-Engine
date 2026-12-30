package dev.dwe.server.shard;

import dev.dwe.server.DatabaseException;
import java.net.URI;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import javax.sql.DataSource;

/**
 * Who serves each shard right now, read from the {@code shards} table (ADR-024). Only a live lease counts,
 * and only an owner that published an address. This is routing information, a hint: a stale answer sends a
 * request to a server that no longer owns the shard, which refuses it (421); the fence is what keeps writes
 * safe. Answers are cached for {@code maxAge}, or until {@link #invalidate}.
 */
public final class OwnerDirectory {

    private final DataSource dataSource;
    private final LongSupplier nanos;
    private final long maxAgeNanos;
    private volatile Map<Integer, URI> owners = Map.of();
    private volatile long refreshedAt;
    private volatile boolean loaded;

    public OwnerDirectory(DataSource dataSource, LongSupplier nanos, Duration maxAge) {
        this.dataSource = dataSource;
        this.nanos = nanos;
        this.maxAgeNanos = maxAge.toNanos();
    }

    public Optional<URI> ownerOf(int shardId) {
        if (!loaded || nanos.getAsLong() - refreshedAt >= maxAgeNanos) {
            refresh();
        }
        return Optional.ofNullable(owners.get(shardId));
    }

    /** The cached answer for this shard is known to be wrong: read the table again on the next lookup. */
    public void invalidate(int shardId) {
        loaded = false;
    }

    /** Live owners and their shards, read from the table now (never from the cache): ascending by address and shard. */
    public java.util.SortedMap<String, java.util.List<Integer>> liveOwners() {
        java.util.SortedMap<String, java.util.List<Integer>> out = new java.util.TreeMap<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT shard_id, owner_address FROM shards"
                        + " WHERE owner_address IS NOT NULL AND lease_expires_at > now() ORDER BY shard_id");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.computeIfAbsent(rs.getString(2), k -> new java.util.ArrayList<>()).add(rs.getInt(1));
            }
        } catch (SQLException e) {
            throw new DatabaseException("topology read failed", e);
        }
        return out;
    }

    public synchronized void refresh() {
        Map<Integer, URI> fresh = new HashMap<>();
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement("SELECT shard_id, owner_address FROM shards"
                        + " WHERE owner_address IS NOT NULL AND lease_expires_at > now()");
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                fresh.put(rs.getInt(1), URI.create(rs.getString(2)));
            }
        } catch (SQLException e) {
            throw new DatabaseException("owner directory refresh failed", e);
        }
        owners = Map.copyOf(fresh);
        refreshedAt = nanos.getAsLong();
        loaded = true;
    }
}
