package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.server.service.StaleTaskException;
import org.junit.jupiter.api.Test;

/** The driver counts only legitimate refusals as "rejected"; anything else from the engine is a finding. */
class RefusalsTest {

    @Test
    void aStaleTaskIsALegitimateRefusal() {
        assertThat(Driver.isExpectedRefusal(new StaleTaskException("late"))).isTrue();
    }

    @Test
    void anythingElseIsNot() {
        assertThat(Driver.isExpectedRefusal(new NullPointerException())).isFalse();
        assertThat(Driver.isExpectedRefusal(new IllegalStateException("history kept moving"))).isFalse();
        assertThat(Driver.isExpectedRefusal(new org.springframework.dao.DataAccessResourceFailureException("db"))).isFalse();
    }
}
