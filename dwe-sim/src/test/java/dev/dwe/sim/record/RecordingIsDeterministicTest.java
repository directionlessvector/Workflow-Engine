package dev.dwe.sim.record;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Re-recording with the fixed seeds gives the committed files byte for byte, so a changed fixture in a diff always means a real change. Writes nothing. */
class RecordingIsDeterministicTest {

    @Test
    void aFreshRecordingEqualsTheCommittedFixtures() throws Exception {
        Path dir = Path.of("..").resolve("dwe-examples/src/test/resources/histories");
        var fresh = HistoryRecorder.recordAll();
        assertThat(fresh.keySet()).hasSize(5);
        for (var e : fresh.entrySet()) {
            assertThat(e.getValue()).as(e.getKey() + ".json differs from a fresh recording; run :dwe-sim:recordHistories if the change is intended")
                    .isEqualTo(Files.readString(dir.resolve(e.getKey() + ".json")));
        }
    }
}
