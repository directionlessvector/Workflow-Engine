package dev.dwe.examples;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.common.json.DweJson;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import dev.dwe.sdk.WorkflowMethod;
import dev.dwe.sdk.internal.NonDeterminismException;
import dev.dwe.sdk.internal.WorkflowDefinition;
import dev.dwe.sdk.internal.WorkflowReplayer;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * History is stored as jsonb and read back, so a number's Jackson node type changes on the way
 * (a long becomes an int, a float a double, a BigDecimal a double). Replay must compare numbers by
 * value, or a correct workflow is reported as non-deterministic after a restart.
 */
class JsonbReplayTest {

    public record Inner(long big, double ratio, BigDecimal amount) {}

    public record Payload(long id, float f, double d, BigDecimal money, Inner inner, List<Double> ratios, List<Inner> inners) {}

    public interface Steps {
        String work(Payload payload);
    }

    public interface Numeric {
        @WorkflowMethod
        Payload run(Payload in);
    }

    public static class NumericImpl implements Numeric {
        @Override
        public Payload run(Payload in) {
            Steps steps = Workflow.newActivityStub(Steps.class, ActivityOptions.defaults());
            steps.work(in);
            Payload recorded = Workflow.sideEffect(Payload.class, () -> in);
            Workflow.sleep(Duration.ofSeconds(1));
            return recorded;
        }
    }

    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    private static final Instant T = Instant.parse("2026-03-01T00:00:00Z");
    private static final UUID RUN = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private final WorkflowDefinition def = WorkflowDefinition.of(Numeric.class, NumericImpl::new);

    @BeforeAll
    static void start() throws Exception {
        postgres.start();
        try (Connection c = connect(); var st = c.createStatement()) {
            st.execute("CREATE TABLE ev (seq SERIAL PRIMARY KEY, body JSONB NOT NULL)");
        }
    }

    @AfterAll
    static void stop() {
        postgres.stop();
    }

    private static Connection connect() throws Exception {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private static Payload payload(double ratio) {
        var inner = new Inner(5_000_000_000L, ratio, new BigDecimal("19.90"));
        return new Payload(7L, 0.1f, 0.3d, new BigDecimal("123456.789"), inner,
                List.of(1.0, ratio, 2.5), List.of(inner, new Inner(3L, 4.0, new BigDecimal("0.10"))));
    }

    /** What the server does with events: store as jsonb, read back. */
    private static List<Event> throughPostgres(List<Event> events) throws Exception {
        try (Connection c = connect()) {
            c.createStatement().execute("TRUNCATE ev");
            for (Event e : events) {
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO ev(body) VALUES (?::jsonb)")) {
                    ps.setString(1, DweJson.mapper().writerFor(Event.class).writeValueAsString(e));
                    ps.executeUpdate();
                }
            }
            List<Event> back = new ArrayList<>();
            try (ResultSet rs = c.createStatement().executeQuery("SELECT body::text FROM ev ORDER BY seq")) {
                while (rs.next()) {
                    back.add(DweJson.mapper().readValue(rs.getString(1), Event.class));
                }
            }
            return back;
        }
    }

    /** History up to and including the task that recorded the activity, as the server would have written it. */
    private List<Event> history(Payload started, Payload scheduledInput) throws Exception {
        JsonNode in = DweJson.mapper().valueToTree(started);
        List<Event> h = new ArrayList<>(List.of(
                new Event.WorkflowExecutionStarted(1, T, "run", "q", in, null),
                new Event.WorkflowTaskScheduled(2, T, "q"),
                new Event.WorkflowTaskStarted(3, T, 2, "w"),
                new Event.WorkflowTaskCompleted(4, T, 2),
                new Event.ActivityTaskScheduled(5, T, "work", DweJson.mapper().valueToTree(scheduledInput),
                        new dev.dwe.common.RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), 3),
                        new dev.dwe.common.ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(60)), "q"),
                new Event.ActivityTaskStarted(6, T, 5, 1, "w"),
                new Event.ActivityTaskCompleted(7, T, 5, DweJson.mapper().valueToTree("ok")),
                new Event.WorkflowTaskScheduled(8, T, "q"),
                new Event.WorkflowTaskStarted(9, T, 8, "w")));
        return throughPostgres(h);
    }

    @Test
    void numbersThatChangeNodeTypeThroughJsonbAreStillTheSameActivityInput() throws Exception {
        Payload p = payload(0.5);

        var commands = assertDoesNotThrow(() -> WorkflowReplayer.replay(def, RUN, history(p, p)));

        assertEquals(2, commands.size(), "the marker and the timer of the second task");
        assertEquals("SideEffect", ((Command.RecordMarker) commands.get(0)).markerName());
    }

    @Test
    void aRealDifferenceInANestedNumberIsStillDetected() throws Exception {
        Payload recorded = payload(0.5);
        Payload different = payload(0.6); // the code would now schedule the activity with another ratio

        // The workflow input says 0.5 (what the code reads), history's scheduled input says 0.6.
        assertThrows(NonDeterminismException.class, () -> WorkflowReplayer.replay(def, RUN, history(recorded, different)));
    }
}
