package dev.dwe.server.shard;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
class ShardStartup implements ApplicationRunner {

    private final ShardManager shards;
    private final boolean autoStart;

    ShardStartup(ShardManager shards, @Value("${dwe.shard.auto-start:true}") boolean autoStart) {
        this.shards = shards;
        this.autoStart = autoStart;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (autoStart) {
            shards.start();
        }
    }
}
