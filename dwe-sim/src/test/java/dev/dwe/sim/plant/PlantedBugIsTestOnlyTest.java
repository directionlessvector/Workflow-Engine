package dev.dwe.sim.plant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * How S3.1 guarantees production code cannot read the planted-bug switch: there is no switch in production code to read.
 * The plant is a bean wrapper that exists only under {@code dwe-sim/src/test}, handed to the sim by a test; the four
 * production modules neither depend on dwe-sim nor mention anything in it. This test reads their sources and build files.
 */
class PlantedBugIsTestOnlyTest {

    private static final List<String> PRODUCTION = List.of("dwe-common", "dwe-server", "dwe-sdk", "dwe-examples");
    private static final List<String> FORBIDDEN = List.of("dev.dwe.sim", "BeanWrapper", "StaleAttemptAccepted", ":dwe-sim", "project(\"dwe-sim\")", "planted", "Planted");

    private static Path root() {
        Path p = Path.of("").toAbsolutePath();
        return Files.exists(p.resolve("dwe-server")) ? p : p.getParent();
    }

    @Test
    void noProductionModuleMentionsTheSimOrThePlant() throws IOException {
        for (String module : PRODUCTION) {
            Path dir = root().resolve(module);
            assertThat(dir).as(module).isDirectory();
            try (Stream<Path> files = Files.walk(dir)) {
                for (Path f : files.filter(Files::isRegularFile)
                        .filter(f -> !f.toString().contains("/build/"))
                        .filter(f -> f.toString().contains("/src/main/") || f.getFileName().toString().startsWith("build.gradle")).toList()) {
                    String text = Files.readString(f);
                    if (f.getFileName().toString().startsWith("build.gradle")) {
                        // the one allowed mention (approved at S4): dwe-examples' TESTS read a database with the sim's checkers; main scope never does
                        text = text.replaceAll("(?m)^\\s*testImplementation\\(project\\(\":dwe-sim\"\\)\\)\\s*$", "");
                    }
                    for (String word : FORBIDDEN) {
                        assertThat(text).as(f + " must not contain " + word).doesNotContain(word);
                    }
                }
            }
        }
    }

    @Test
    void thePlantClassIsUnderTestSourcesOnly() {
        Path main = root().resolve("dwe-sim/src/main");
        assertThat(main.resolve("java/dev/dwe/sim/plant")).doesNotExist();
        assertThat(root().resolve("dwe-sim/src/test/java/dev/dwe/sim/plant/StaleAttemptAcceptedPlant.java")).exists();
    }

    @Test
    void theSimDependsOnTheExamplesOnlyFromItsTests() throws IOException {
        String build = Files.readString(root().resolve("dwe-sim/build.gradle.kts"));
        assertThat(build).contains("testImplementation(project(\":dwe-examples\"))");
        assertThat(build).doesNotContainPattern("(?<![tT]est)[iI]mplementation\\(project\\(\":dwe-examples\"\\)\\)");
        assertThat(Files.readString(root().resolve("settings.gradle.kts"))).doesNotContain("planted");
    }
}
