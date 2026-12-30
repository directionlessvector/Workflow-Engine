package dev.dwe.sim.check;

import java.util.UUID;

/** One broken rule: which, where, and what was seen. */
public record Violation(String rule, String workflowId, UUID runId, String detail) {
    @Override
    public String toString() {
        return rule + " workflow=" + workflowId + " run=" + runId + ": " + detail;
    }
}
