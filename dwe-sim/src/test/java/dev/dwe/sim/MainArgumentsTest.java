package dev.dwe.sim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** A typo must stop the run with a message, never run a different shape ("--servers 2 3" once ran 2 servers x 1 shard). */
class MainArgumentsTest {

    private static String[] args(String line) {
        return line.split(" ");
    }

    @Test
    void goodArgumentsParseEveryOption() {
        var c = Main.parse(args("--seeds 3-9 --workflows 50 --servers 2 --shards 3 --faults COMMIT_EXC,DUP_TASK --rules I6,O1 --stop-at-first true --trace true --hashes true --profile false"));
        assertThat(c.from()).isEqualTo(3);
        assertThat(c.to()).isEqualTo(9);
        assertThat(c.workflows()).isEqualTo(50);
        assertThat(c.servers()).isEqualTo(2);
        assertThat(c.shards()).isEqualTo(3);
        assertThat(c.faults()).containsExactlyInAnyOrder("COMMIT_EXC", "DUP_TASK");
        assertThat(c.rules()).containsExactly("I6", "O1");
        assertThat(c.stopAtFirst()).isTrue();
        assertThat(c.trace()).isTrue();
        assertThat(c.hashes()).isTrue();
        assertThat(c.profile()).isFalse();
    }

    @Test
    void aSingleSeedAndAnEmptyLineUseTheDefaults() {
        var c = Main.parse(args("--seed 42"));
        assertThat(c.from()).isEqualTo(42);
        assertThat(c.to()).isEqualTo(42);
        assertThat(c.servers()).isEqualTo(1);
        assertThat(c.shards()).isEqualTo(1);
        assertThat(c.faults()).isEmpty();
    }

    @Test
    void twoValuesAfterAFlagAreRefused() {
        assertThatThrownBy(() -> Main.parse(args("--servers 2 3")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--servers");
    }

    @Test
    void twoValuesAfterAFlagFollowedByAnotherFlagAreRefused() {
        assertThatThrownBy(() -> Main.parse(args("--servers 2 3 --shards 4 --faults all")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("3");
    }

    @Test
    void anUnknownFlagIsRefusedAndNamed() {
        assertThatThrownBy(() -> Main.parse(args("--seeds 1-2 --server 2")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--server").hasMessageContaining("unknown");
    }

    @Test
    void aFlagWithoutAValueIsRefused() {
        assertThatThrownBy(() -> Main.parse(args("--seeds 1-2 --workflows")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--workflows");
    }

    @Test
    void aValueThatIsNotANumberIsRefusedAndNamed() {
        assertThatThrownBy(() -> Main.parse(args("--workflows ten")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--workflows").hasMessageContaining("ten");
        assertThatThrownBy(() -> Main.parse(args("--seeds 1-x")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--seeds");
    }

    @Test
    void serversAndShardsBelowOneAreRefused() {
        assertThatThrownBy(() -> Main.parse(args("--servers 0"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--servers");
        assertThatThrownBy(() -> Main.parse(args("--shards 0"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--shards");
        assertThatThrownBy(() -> Main.parse(args("--servers -1"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--servers");
        assertThatThrownBy(() -> Main.parse(args("--workflows 0"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--workflows");
    }

    @Test
    void anEmptySeedRangeAndAnUnknownFaultAreRefused() {
        assertThatThrownBy(() -> Main.parse(args("--seeds 9-3"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--seeds");
        assertThatThrownBy(() -> Main.parse(args("--faults COMMIT_EXC,NOPE"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("NOPE");
    }

    @Test
    void aBooleanThatIsNeitherTrueNorFalseIsRefused() {
        assertThatThrownBy(() -> Main.parse(args("--trace yes"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("--trace");
    }
}
