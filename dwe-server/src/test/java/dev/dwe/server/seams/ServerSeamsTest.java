package dev.dwe.server.seams;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import dev.dwe.common.api.StartWorkflowRequest;
import dev.dwe.server.DbTest;
import dev.dwe.server.config.IdSource;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardManager;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

/** ADR-028: the seams the simulation needs, each a no-op at production defaults. */
@Import(ServerSeamsTest.Ids.class)
@TestPropertySource(properties = "dwe.shard.background=false")
class ServerSeamsTest extends DbTest {

    static UUID id(long n) {
        return new UUID(0, n);
    }

    private static final AtomicLong NEXT = new AtomicLong();

    @TestConfiguration
    static class Ids {
        @Bean
        @Primary
        IdSource seededIds() {
            return () -> id(NEXT.incrementAndGet());
        }
    }

    @BeforeEach
    void restartTheSequence() {
        NEXT.set(0);
    }

    @Autowired
    WorkflowService service;

    @Autowired
    ShardManager shards;

    @Test
    void aServerWithAnIdSourceUsesItForItsOwnerIdAndForRunIds() {
        shards.start();
        String owner = jdbc.queryForObject("SELECT owner_id FROM shards WHERE shard_id = 0", String.class);
        var started = service.start(new StartWorkflowRequest("w-1", "placeOrder", "orders", TextNode.valueOf("in"), null, null));

        assertThat(owner).isEqualTo("server-" + id(1));
        assertThat(started.runId()).isEqualTo(id(2));
    }

    @Test
    void withBackgroundOffStartingAServerCreatesNoLeaseAcquireOrDispatcherThread() {
        var before = Thread.getAllStackTraces().keySet();

        shards.start();

        assertThat(BackgroundDefaultTest.newThreadNames(before))
                .doesNotContain("lease-renewer", "shard-acquirer", "dwe-timer-dispatcher");
        // and the shard is still held: the first acquire pass ran
        assertThat(shards.ownedShardIds()).containsExactly(0);
    }
}
