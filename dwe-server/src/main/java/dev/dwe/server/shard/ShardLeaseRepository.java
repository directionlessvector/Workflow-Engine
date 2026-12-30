package dev.dwe.server.shard;

import dev.dwe.server.DatabaseException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Optional;
import javax.sql.DataSource;

/** Acquire and renew, as two statements (ADR-013): renew must never change {@code range_id}. */
public final class ShardLeaseRepository {

    private static final String LOCK_NOT_AVAILABLE = "55P03";

    /** No lock: decides whether an acquire can possibly succeed, so a standby never queues behind writers. */
    private static final String PEEK = """
            SELECT owner_id, range_id, lease_expires_at < now()
              FROM shards
             WHERE shard_id = ?""";

    /** ADR-023: conflicts with every fence, so the acquire waits for open writes and later writes wait for it. */
    private static final String LOCK = "SELECT range_id FROM shards WHERE shard_id = ? FOR UPDATE";

    private static final String ACQUIRE = """
            UPDATE shards
               SET range_id         = range_id + 1,
                   owner_id         = ?,
                   owner_address    = ?,
                   lease_expires_at = now() + make_interval(secs => ?)
             WHERE shard_id = ?
               AND (lease_expires_at < now() OR (owner_id = ? AND range_id = ?))
            RETURNING range_id""";

    private static final String RENEW = """
            UPDATE shards
               SET lease_expires_at = now() + make_interval(secs => ?)
             WHERE shard_id = ? AND owner_id = ? AND range_id = ?""";

    private final DataSource dataSource;
    private final Duration leaseTtl;
    private final Duration defaultLockTimeout;

    public ShardLeaseRepository(DataSource dataSource, Duration leaseTtl, Duration defaultLockTimeout) {
        this.dataSource = dataSource;
        this.leaseTtl = leaseTtl;
        this.defaultLockTimeout = defaultLockTimeout;
    }

    public Optional<ShardLease> acquire(int shardId, String ownerId, Long ownRangeId) {
        return acquire(shardId, ownerId, ownRangeId, null, defaultLockTimeout);
    }

    public Optional<ShardLease> acquire(int shardId, String ownerId, Long ownRangeId, String address) {
        return acquire(shardId, ownerId, ownRangeId, address, defaultLockTimeout);
    }

    /**
     * Takes the shard when its lease has expired, or, with {@code ownRangeId}, when the caller is
     * the current owner rolling its range over. Empty means someone else holds a live lease.
     *
     * @throws LeaseBusyException when an in-flight history write holds the shard's share lock for
     *     longer than {@code lockTimeout}
     */
    public Optional<ShardLease> acquire(int shardId, String ownerId, Long ownRangeId, Duration lockTimeout) {
        return acquire(shardId, ownerId, ownRangeId, null, lockTimeout);
    }

    /** As above, and records {@code address} (null for none) as where the owner serves requests (ADR-024). */
    public Optional<ShardLease> acquire(int shardId, String ownerId, Long ownRangeId, String address, Duration lockTimeout) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("SET LOCAL lock_timeout = " + lockTimeout.toMillis());
            }
            if (!couldSucceed(c, shardId, ownerId, ownRangeId)) {
                c.commit();
                return Optional.empty();
            }
            try (PreparedStatement lock = c.prepareStatement(LOCK)) {
                lock.setInt(1, shardId);
                lock.execute();
            } catch (SQLException e) {
                c.rollback();
                if (LOCK_NOT_AVAILABLE.equals(e.getSQLState())) {
                    throw new LeaseBusyException(shardId);
                }
                throw e;
            }
            try (PreparedStatement ps = c.prepareStatement(ACQUIRE)) {
                ps.setString(1, ownerId);
                ps.setString(2, address);
                ps.setDouble(3, leaseTtl.toMillis() / 1000.0);
                ps.setInt(4, shardId);
                ps.setString(5, ownerId);
                if (ownRangeId == null) {
                    ps.setNull(6, java.sql.Types.BIGINT);
                } else {
                    ps.setLong(6, ownRangeId);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    Optional<ShardLease> lease =
                            rs.next() ? Optional.of(new ShardLease(shardId, rs.getLong(1), ownerId)) : Optional.empty();
                    c.commit();
                    return lease;
                }
            } catch (SQLException e) {
                c.rollback();
                if (LOCK_NOT_AVAILABLE.equals(e.getSQLState())) {
                    throw new LeaseBusyException(shardId);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("shard acquire failed", e);
        }
    }

    /**
     * Without taking a lock: is the lease expired, or is the caller the owner rolling its range over?
     * The conditional UPDATE repeats the test under the lock, so a race here only costs a wasted lock.
     */
    private static boolean couldSucceed(Connection c, int shardId, String ownerId, Long ownRangeId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(PEEK)) {
            ps.setInt(1, shardId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                boolean expired = rs.getBoolean(3);
                boolean ownRollover = ownerId.equals(rs.getString(1)) && ownRangeId != null && ownRangeId == rs.getLong(2);
                return expired || ownRollover;
            }
        }
    }

    /**
     * False means another owner has acquired the shard: the caller must stop writing. A plain UPDATE takes
     * no lock that a write's {@code FOR KEY SHARE} fence conflicts with, so it does not wait for writers; the
     * lock timeout only bounds a wait behind an acquire.
     *
     * @throws LeaseBusyException the lock was not available within the lock timeout (retry; not a loss)
     */
    public boolean renew(ShardLease lease) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("SET LOCAL lock_timeout = " + defaultLockTimeout.toMillis());
            }
            try (PreparedStatement ps = c.prepareStatement(RENEW)) {
                ps.setDouble(1, leaseTtl.toMillis() / 1000.0);
                ps.setInt(2, lease.shardId());
                ps.setString(3, lease.ownerId());
                ps.setLong(4, lease.rangeId());
                boolean renewed = ps.executeUpdate() == 1;
                c.commit();
                return renewed;
            } catch (SQLException e) {
                c.rollback();
                if (LOCK_NOT_AVAILABLE.equals(e.getSQLState())) {
                    throw new LeaseBusyException(lease.shardId());
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("shard renew failed", e);
        }
    }
}
