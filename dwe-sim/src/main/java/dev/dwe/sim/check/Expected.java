package dev.dwe.sim.check;

/** What a workflow's seeded plan predicts: completes with this result, or fails. Computed from the seed alone, never from history. */
public record Expected(boolean completes, String result) {
    public static Expected completed(String result) {
        return new Expected(true, result);
    }

    public static Expected failed() {
        return new Expected(false, null);
    }

    @Override
    public String toString() {
        return completes ? "COMPLETED with \"" + result + "\"" : "FAILED";
    }
}
