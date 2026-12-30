package dev.dwe.server.shard;

import dev.dwe.server.DatabaseException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import javax.sql.DataSource;

/**
 * Creates the shard rows. Its own autocommit statement, never part of an acquire: {@code now()}
 * is the transaction's start time, so a row created in the same transaction as the acquire would
 * not yet look expired to it (ADR-015).
 */
public final class ShardBootstrap {

    private final DataSource dataSource;

    public ShardBootstrap(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Idempotent: existing rows keep their {@code range_id}, owner and lease.
     *
     * @throws ShardCountMismatchException the database already holds a different number of shards
     */
    public void bootstrap(int shardCount) {
        try (Connection c = dataSource.getConnection();
                PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO shards (shard_id) SELECT generate_series(0, ? - 1) ON CONFLICT DO NOTHING")) {
            try (var count = c.createStatement().executeQuery("SELECT count(*) FROM shards")) {
                count.next();
                int stored = count.getInt(1);
                if (stored != 0 && stored != shardCount) {
                    throw new ShardCountMismatchException(shardCount, stored);
                }
            }
            ps.setInt(1, shardCount);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("shard bootstrap failed", e);
        }
    }
}
