package dev.dwe.sim.check;

import dev.dwe.common.api.TaskToken;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The downstream service an activity calls. It records every call as (key, workflow, run, activity, attempt): the key the
 * worker was handed, and the task it was handed for. An activity is at-least-once, so the same key may arrive several
 * times; that is a redelivery, counted, not a violation (decision D3). What the engine must guarantee is that the key is
 * one stable value per scheduled activity, whatever the attempt (invariant 4), which is what I2 checks.
 */
public final class CountingDownstream {

    public record Call(String key, String workflowId, UUID runId, long scheduledEventId, int attempt) {}

    private final List<Call> calls = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private int redeliveries;

    /** The worker runs an attempt: it calls the downstream with the key it was given. */
    public void effect(String key, TaskToken token, int attempt) {
        if (!seen.add(key)) {
            redeliveries++;
        }
        calls.add(new Call(key, token.workflowId(), token.runId(), token.scheduledEventId(), attempt));
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Calls whose key had already been seen: expected whenever an activity retries. */
    public int redeliveries() {
        return redeliveries;
    }
}
