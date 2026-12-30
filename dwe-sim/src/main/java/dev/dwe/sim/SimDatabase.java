package dev.dwe.sim;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** One real Postgres for the whole JVM (the history path is never simulated). Reset between runs, not restarted. */
final class SimDatabase {

    /** Keep in step with docker-compose.yml. */
    private static final DockerImageName IMAGE = DockerImageName.parse("postgres:16");

    private static PostgreSQLContainer<?> container;

    private SimDatabase() {}

    static synchronized PostgreSQLContainer<?> get() {
        if (container == null) {
            container = new PostgreSQLContainer<>(IMAGE);
            container.start();
        }
        return container;
    }

    static final String RESET = "TRUNCATE history_events, transfer_tasks, timer_tasks, activity_state,"
            + " workflow_executions, shards";
}
