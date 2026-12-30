package dev.dwe.server.service;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.ActivityTimeouts;
import dev.dwe.common.RetryPolicy;
import dev.dwe.common.api.PollActivityTaskResponse;
import dev.dwe.common.api.PollTaskRequest;
import dev.dwe.common.api.PollWorkflowTaskResponse;
import dev.dwe.common.api.RespondWorkflowTaskCompletedRequest;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.common.command.Command;
import dev.dwe.common.event.Event;
import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * Drives the service layer with a clock the test owns and a timer processor it fires by hand
 * ({@code dwe.timer.dispatcher=false}), against a real database.
 */
@Import(ServiceTest.ClockConfig.class)
abstract class ServiceTest extends DbTest {

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    protected static final PollTaskRequest POLL = new PollTaskRequest("orders", "worker-1");

    @Autowired
    protected WorkflowService service;

    @Autowired
    protected ShardManager shards;

    @Autowired
    protected TimerProcessor timers;

    @Autowired
    protected MutableClock clock;

    protected UUID runId;

    @BeforeEach
    void freshServerAndRun() {
        clock.reset();
        shards.start();
        runId = service.start(new StartWorkflowRequest("order-1", "placeOrder", "orders", TextNode.valueOf("in"), null, null)).runId();
    }

    protected PollWorkflowTaskResponse pollWorkflow() throws InterruptedException {
        return service.pollWorkflowTask(POLL).orElseThrow(() -> new AssertionError("no workflow task was available"));
    }

    protected PollActivityTaskResponse pollActivity() throws InterruptedException {
        return service.pollActivityTask(POLL).orElseThrow(() -> new AssertionError("no activity task was available"));
    }

    protected void completeWorkflow(PollWorkflowTaskResponse task, Command... commands) {
        service.completeWorkflowTask(new RespondWorkflowTaskCompletedRequest(task.taskToken(), List.of(commands)));
    }

    protected static Command schedule(String type, RetryPolicy retry, ActivityTimeouts timeouts) {
        return new Command.ScheduleActivityTask(type, TextNode.valueOf("x"), retry, timeouts, null);
    }

    protected static RetryPolicy retry(int maxAttempts) {
        return new RetryPolicy(Duration.ofSeconds(1), 2.0, Duration.ofSeconds(30), maxAttempts);
    }

    protected static ActivityTimeouts timeouts() {
        return new ActivityTimeouts(Duration.ofSeconds(10), Duration.ofSeconds(5));
    }

    /** Runs the first workflow task and leaves one scheduled activity behind. Returns its scheduled event id. */
    protected long scheduleActivity(RetryPolicy retry) throws InterruptedException {
        var task = pollWorkflow();
        completeWorkflow(task, schedule("charge", retry, timeouts()));
        return jdbc.queryForObject("SELECT scheduled_event_id FROM activity_state", Long.class);
    }

    protected List<Event> history() {
        return service.getHistory("order-1", runId).events();
    }

    protected <T extends Event> List<T> events(Class<T> type) {
        return history().stream().filter(type::isInstance).map(type::cast).toList();
    }

    protected int activityState() {
        return jdbc.queryForObject("SELECT state FROM activity_state", Integer.class);
    }

    protected int activityAttempt() {
        return jdbc.queryForObject("SELECT attempt FROM activity_state", Integer.class);
    }

    protected int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    protected void advance(Duration d) {
        clock.advance(d);
        timers.runDue();
    }
}
