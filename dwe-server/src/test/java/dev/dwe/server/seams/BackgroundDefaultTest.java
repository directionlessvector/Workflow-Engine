package dev.dwe.server.seams;

import static org.assertj.core.api.Assertions.assertThat;

import dev.dwe.server.DbTest;
import dev.dwe.server.shard.ShardManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The control for {@link ServerSeamsTest}: by default the threads do run, so the thread-name check is not vacuous. */
class BackgroundDefaultTest extends DbTest {

    @Autowired
    ShardManager shards;

    /** Threads that exist now and did not before: other cached test contexts keep their own threads alive in this JVM. */
    static java.util.List<String> newThreadNames(java.util.Set<Thread> before) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(t -> t.isAlive() && !before.contains(t))
                .map(Thread::getName)
                .toList();
    }

    @Test
    void byDefaultStartingAServerCreatesTheRenewerAndTheAcquirerThreads() {
        var before = Thread.getAllStackTraces().keySet();

        shards.start();

        assertThat(newThreadNames(before)).contains("lease-renewer", "shard-acquirer");
    }
}
