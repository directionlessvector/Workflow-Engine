package dev.dwe.server.shard;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;

/**
 * A connection pool used only for acquire and renew (ADR-023). Renewal must never queue for a
 * connection behind history writes, and two connections are all the lease traffic needs.
 * Held in a wrapper rather than exposed as a {@link DataSource} bean, because a second DataSource
 * bean would switch off Spring Boot's auto-configured one that the history path uses.
 */
public final class LeasePool implements AutoCloseable {

    private final HikariDataSource dataSource;

    public LeasePool(String url, String user, String password, String initSql) {
        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName("dwe-lease");
        cfg.setJdbcUrl(url);
        cfg.setUsername(user);
        cfg.setPassword(password);
        cfg.setMaximumPoolSize(2);
        cfg.setMinimumIdle(1);
        cfg.setConnectionInitSql(initSql);
        this.dataSource = new HikariDataSource(cfg);
    }

    public DataSource dataSource() {
        return dataSource;
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
