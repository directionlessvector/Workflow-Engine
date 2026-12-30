package dev.dwe.sim.check;

import static dev.dwe.sim.check.InvariantCheckersTest.COMPLETED;
import static dev.dwe.sim.check.InvariantCheckersTest.RUN;
import static dev.dwe.sim.check.InvariantCheckersTest.completed;
import static dev.dwe.sim.check.InvariantCheckersTest.one;
import static dev.dwe.sim.check.InvariantCheckersTest.rules;
import static dev.dwe.sim.check.InvariantCheckersTest.started;
import static dev.dwe.sim.check.OutcomeAttemptsTest.act;
import static dev.dwe.sim.check.OutcomeAttemptsTest.done;
import static dev.dwe.sim.check.OutcomeAttemptsTest.ran;
import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.common.IdempotencyKey;
import dev.dwe.sim.check.CountingDownstream.Call;
import java.util.List;
import org.junit.jupiter.api.Test;

/** I2, effect once per key, on corrupt recordings. (I5 joins this class in S2b.) */
class RecorderCheckersTest {

    static String key(long scheduled) {
        return IdempotencyKey.of(RUN, scheduled);
    }

    static Call call(String key, long scheduled, int attempt) {
        return new Call(key, "w", RUN, scheduled, attempt);
    }

    /** A run with one activity, scheduled at event 2 and completed. */
    static Snapshot completedActivity() {
        return one(COMPLETED, started(1, 0), act(2, 0), ran(3, 2, 1), done(4, 2, "r0"), completed(5, 4, "r0"));
    }

    @Test
    void twoKeysForOneScheduledActivityAreReported() {
        // attempt 2 was handed a different key than attempt 1: invariant 4 broken
        var calls = List.of(call(key(2), 2, 1), call(IdempotencyKey.of(RUN, 3), 2, 2));
        var v = Invariants.effectOncePerKey(completedActivity(), calls);
        assertThat(rules(v)).contains("I2");
        assertThat(v).anyMatch(x -> x.detail().contains("two keys") || x.detail().contains("2 different keys"));
    }

    @Test
    void anEffectForAKeyWithNoScheduledActivityIsReported() {
        // a call for scheduled event 9, which history never scheduled
        var calls = List.of(call(key(2), 2, 1), call(key(9), 9, 1));
        var v = Invariants.effectOncePerKey(completedActivity(), calls);
        assertThat(rules(v)).contains("I2");
        assertThat(v).anyMatch(x -> x.detail().contains("no ActivityTaskScheduled"));
    }

    @Test
    void aCompletedActivityWhoseKeyNeverReachedTheDownstreamIsReported() {
        var v = Invariants.effectOncePerKey(completedActivity(), List.of());
        assertThat(rules(v)).containsExactly("I2");
        assertThat(v.get(0).detail()).contains("never reached the downstream");
    }

    @Test
    void aRepeatCallWithTheSameKeyIsARedeliveryNotAViolation() {
        var calls = List.of(call(key(2), 2, 1), call(key(2), 2, 2), call(key(2), 2, 3));
        assertThat(Invariants.effectOncePerKey(completedActivity(), calls)).isEmpty();
    }

    @Test
    void oneKeyPerScheduledActivityAndACallBeforeAFailureAreFine() {
        // an activity that failed after calling the downstream: the call stands, the run has no ActivityTaskCompleted
        var failedRun = one(2, started(1, 0), act(2, 0), ran(3, 2, 3), OutcomeAttemptsTest.bad(4, 2), InvariantCheckersTest.failed(5, 4));
        assertThat(Invariants.effectOncePerKey(failedRun, List.of(call(key(2), 2, 1), call(key(2), 2, 2), call(key(2), 2, 3)))).isEmpty();
    }

    // ------------------------------------------------------------------ I5

    static WriteLog.Write w(long order, int shard, long range, String wf, long first, long last) {
        return new WriteLog.Write(order, "append", shard, range, wf, new java.util.UUID(0, wf.hashCode()), first, last);
    }

    @Test
    void i5ADecreasingRangeIdOnOneShardIsReported() {
        // range 2 committed, then a write that still held range 1 committed on the same shard: a fenced-out owner got through
        var v = Invariants.fencingSound(List.of(w(1, 0, 1, "a", 1, 2), w(2, 0, 2, "b", 1, 2), w(3, 0, 1, "c", 1, 2)));
        assertThat(rules(v)).containsExactly("I5");
        assertThat(v.get(0).detail()).contains("range 1").contains("range 2");
    }

    @Test
    void i5TwoRangeIdsWritingTheSameEventIdsOfOneRunAreReported() {
        var v = Invariants.fencingSound(List.of(w(1, 0, 1, "a", 3, 4), w(2, 0, 2, "a", 4, 5)));
        assertThat(rules(v)).contains("I5");
        assertThat(v).anyMatch(x -> x.detail().contains("overlap"));
    }

    @Test
    void i5RisingEqualAndPerShardRangeIdsAreFine() {
        assertThat(Invariants.fencingSound(List.of(w(1, 0, 1, "a", 1, 2), w(2, 0, 1, "a", 3, 4), w(3, 0, 2, "a", 5, 6),
                w(4, 1, 1, "b", 1, 2), w(5, 0, 2, "c", 1, 2)))).isEmpty();
    }

    @Test
    void i5AWriteThatAppendsNoEventStillCountsForTheRangeCheck() {
        var v = Invariants.fencingSound(List.of(w(1, 0, 2, "a", 1, 2), w(2, 0, 1, "a", -1, -1)));
        assertThat(rules(v)).containsExactly("I5");
    }
}
