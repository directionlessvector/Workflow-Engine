package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Part 2 of S2a. The driver plans, from the seed, activity answers that arrive after the deadline and after the
 * timeout timer fired (LATE), and answers sent twice (DUPLICATE). Every one must be refused with the engine's stale
 * refusal; an accepted one is a violation, and any other exception is a SIM finding.
 */
class LateAndDuplicateAnswersTest {

    private static Driver.Verdict run(long seed) {
        return Driver.run(FaultFreeRunTest.clusterFor(seed), new Driver.Options(seed, 100));
    }

    @Test
    void lateAndDuplicateAnswersAreSentAndEveryOneIsRefused() {
        int late = 0, lateDuringNext = 0, dup = 0, staleRefusals = 0;
        for (long seed = 1; seed <= 5; seed++) {
            var v = run(seed);
            assertThat(v.violations()).as("seed %d", seed).isEmpty();
            assertThat(v.quiescent()).isTrue();
            late += v.ops().getOrDefault("ANSWER_LATE", 0);
            lateDuringNext += v.ops().getOrDefault("ANSWER_LATE_VS_NEXT", 0);
            dup += v.ops().getOrDefault("ANSWER_DUP", 0);
            staleRefusals += v.rejected().getOrDefault("activity:StaleTaskException", 0);
        }
        assertThat(late).as("late answers sent").isGreaterThan(0);
        assertThat(lateDuringNext).as("late answers sent while the next attempt was already in flight").isGreaterThan(0);
        assertThat(dup).as("duplicate answers sent").isGreaterThan(0);
        assertThat(staleRefusals).as("each was refused as stale").isGreaterThanOrEqualTo(late + lateDuringNext + dup);
    }

    @Test
    void theSameSeedSendsTheSameLateAndDuplicateAnswers() {
        var a = run(2);
        var b = run(2);
        assertThat(b.traceHash()).isEqualTo(a.traceHash());
        assertThat(b.fingerprint()).isEqualTo(a.fingerprint());
    }
}
