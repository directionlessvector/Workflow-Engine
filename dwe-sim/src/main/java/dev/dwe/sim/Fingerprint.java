package dev.dwe.sim;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.util.HexFormat;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A hash of every history in the database: shard, workflow, run, event id, type, time and payload, in a fixed
 * order. Two runs of one seed must give the same hash (ADR-028). Database-stamped columns such as
 * {@code created_at} are deliberately not part of it.
 */
public final class Fingerprint {

    private Fingerprint() {}

    public static String of(DataSource dataSource) {
        MessageDigest sha = sha256();
        new JdbcTemplate(dataSource).query(
                "SELECT shard_id, workflow_id, run_id, event_id, event_type,"
                        + " (extract(epoch FROM event_time) * 1000000)::bigint AS micros, payload::text AS payload"
                        + " FROM history_events ORDER BY shard_id, workflow_id, run_id, event_id",
                (ResultSet rs) -> {
                    String row = rs.getInt("shard_id") + "|" + rs.getString("workflow_id") + "|" + rs.getString("run_id")
                            + "|" + rs.getLong("event_id") + "|" + rs.getInt("event_type") + "|" + rs.getLong("micros")
                            + "|" + rs.getString("payload") + "\n";
                    sha.update(row.getBytes(StandardCharsets.UTF_8));
                });
        return HexFormat.of().formatHex(sha.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
