package dev.dwe.examples.scenario;

import dev.dwe.common.RetryPolicy;
import dev.dwe.sdk.ActivityOptions;
import dev.dwe.sdk.Workflow;
import java.time.Duration;

/**
 * One workflow, several behaviours, chosen by the input (which is in history, so the choice is
 * deterministic). Each behaviour exists to demonstrate one Phase 2 guarantee end to end.
 * {@code broken} is a property of the worker's code, not of the run: the same run is replayed by a
 * broken worker and then by a fixed one.
 */
public class ScenarioWorkflowImpl implements ScenarioWorkflow {

    private final boolean broken;

    public ScenarioWorkflowImpl(boolean broken) {
        this.broken = broken;
    }

    @Override
    public String scenario(Scenario s) {
        Step step = new Step(s.name());
        return switch (s.name()) {
            case "nondeterministic" -> nondeterministic();
            case "alwaysFails" -> activities(retry(200, 3), 30).alwaysFails(step);
            case "sleep" -> {
                Workflow.sleep(Duration.ofSeconds(s.seconds()));
                yield "slept";
            }
            case "keyed" -> activities(retry(200, 5), 30).keyed(step);
            case "fixable" -> {
                if (broken) {
                    throw new IllegalStateException("workflow code is broken");
                }
                yield activities(retry(200, 3), 30).ping(step);
            }
            case "hold" -> activities(retry(300, 5), 3).hold(step); // startToClose 3 s: a dead worker is noticed
            case "markers" -> { // every way workflow code reads something that could differ on replay: each is in history
                java.time.Instant at = Workflow.now();
                java.util.UUID id = Workflow.randomUUID();
                long draw = Workflow.newRandom().nextInt(1000);
                String config = Workflow.sideEffect(String.class, () -> "config-v1");
                yield activities(retry(200, 3), 30).ping(new Step(config)) + ":" + at.getEpochSecond() + ":" + id + ":" + draw;
            }
            case "retryLater" -> activities(retry(s.seconds() * 1000L, 3), 30).failsOnce(step);
            default -> throw new IllegalArgumentException("unknown scenario " + s.name());
        };
    }

    /**
     * Branches on Math.random() and also puts the value in the activity input. The branch alone would
     * match a replay by luck half the time, and a lucky retry succeeds and starts a new failure series;
     * the random input differs on every replay, so the first replay always diverges.
     */
    private String nondeterministic() {
        ScenarioActivities a = activities(retry(200, 3), 30);
        Step step = new Step("n" + Math.random());
        String last = "";
        for (int i = 0; i < 12; i++) {
            last = Math.random() < 0.5 ? a.ping(step) : a.pong(step);
        }
        return last;
    }

    private static RetryPolicy retry(long initialMillis, int attempts) {
        return new RetryPolicy(Duration.ofMillis(initialMillis), 2.0, Duration.ofSeconds(30), attempts);
    }

    private static ScenarioActivities activities(RetryPolicy retry, int startToCloseSeconds) {
        return Workflow.newActivityStub(ScenarioActivities.class, ActivityOptions.defaults()
                .withRetryPolicy(retry)
                .withTimeouts(Duration.ofSeconds(60), Duration.ofSeconds(startToCloseSeconds)));
    }
}
