package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.sim.check.Checks;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** The database-only checkers (S4.2): quiet on a clean run, loud on a database a real deployment could leave behind. */
class ChecksTest {

    @Test
    void aCleanSettledDatabasePassesAndACorruptedOneDoesNot() {
        try (SimCluster cluster = SimCluster.start(SimCluster.Options.of(2).withServers(2).withShards(3))) {
            var v = Driver.run(cluster, new Driver.Options(2, 30));
            assertThat(v.violations()).isEmpty();
            assertThat(Checks.violations(cluster.dataSource())).isEmpty();

            var jdbc = new JdbcTemplate(cluster.dataSource());
            // a closed run that is marked RUNNING again (I1), and a timer-less running run with no task (I4 needs a live one, so I1 is the witness here)
            jdbc.update("UPDATE workflow_executions SET state = 0 WHERE run_id = (SELECT run_id FROM workflow_executions ORDER BY run_id LIMIT 1)");
            assertThat(Checks.violations(cluster.dataSource())).extracting(x -> x.rule()).contains("I1");
        }
    }
}
