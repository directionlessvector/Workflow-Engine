package dev.dwe.sim;

import dev.dwe.server.DweServerApplication;
import dev.dwe.server.config.IdSource;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * N real server contexts over one real Postgres, with no web server and no background thread: the
 * timer dispatcher, transfer scanner, lease renewer and acquirer are off, so the driver is the only
 * thread that moves anything (ADR-028). Each server has its own virtual clock; ids come from the seed.
 */
public final class SimCluster implements AutoCloseable {

    /** {@code clockWrapper} (applied to each server's virtual clock) and {@code idsOverride} exist so tests can plant nondeterminism and watch the fingerprint fail. */
    public record Options(long seed, int servers, int shards, java.util.function.UnaryOperator<Clock> clockWrapper, IdSource idsOverride) {

        public static Options of(long seed) {
            return new Options(seed, 1, 1, null, null);
        }

        public Options withClock(java.util.function.UnaryOperator<Clock> wrapper) {
            return new Options(seed, servers, shards, wrapper, idsOverride);
        }

        public Options withIds(IdSource ids) {
            return new Options(seed, servers, shards, clockWrapper, ids);
        }
    }

    /** One server: its Spring context and the entry points the driver calls. */
    public static final class Server {
        private final ConfigurableApplicationContext context;
        private final VirtualClock clock;

        Server(ConfigurableApplicationContext context, VirtualClock clock) {
            this.context = context;
            this.clock = clock;
        }

        public WorkflowService workflows() {
            return context.getBean(WorkflowService.class);
        }

        public TimerProcessor timers() {
            return context.getBean(TimerProcessor.class);
        }

        public ShardManager shards() {
            return context.getBean(ShardManager.class);
        }

        public VirtualClock clock() {
            return clock;
        }
    }

    private final List<Server> servers = new ArrayList<>();
    private final DataSource dataSource;

    private SimCluster(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static SimCluster start(Options options) {
        var pg = SimDatabase.get();
        IdSource ids = options.idsOverride() != null ? options.idsOverride() : new SeededIds(options.seed());
        SimCluster cluster = null;
        try {
            for (int i = 0; i < options.servers(); i++) {
                VirtualClock virtual = new VirtualClock();
                Clock engineClock = options.clockWrapper() != null ? options.clockWrapper().apply(virtual) : virtual;
                ConfigurableApplicationContext ctx = new SpringApplicationBuilder(DweServerApplication.class)
                        .web(WebApplicationType.NONE)
                        .registerShutdownHook(false)
                        .initializers((org.springframework.context.ApplicationContextInitializer<GenericApplicationContext>) c -> {
                            c.registerBean("clock", Clock.class, () -> engineClock);
                            c.registerBean("idSource", IdSource.class, () -> ids);
                        })
                        .run(args(properties(pg, options, i)));
                if (cluster == null) {
                    cluster = new SimCluster(ctx.getBean(DataSource.class));
                    new JdbcTemplate(cluster.dataSource).execute(SimDatabase.RESET);
                }
                Server server = new Server(ctx, virtual);
                cluster.servers.add(server);
                server.shards().start();
            }
            return cluster;
        } catch (RuntimeException e) {
            if (cluster != null) {
                cluster.close();
            }
            throw e;
        }
    }

    private static Map<String, Object> properties(org.testcontainers.containers.PostgreSQLContainer<?> pg, Options options, int index) {
        Map<String, Object> p = new java.util.LinkedHashMap<>();
        p.put("spring.datasource.url", pg.getJdbcUrl() + "&ApplicationName=sim-" + index);
        p.put("spring.datasource.username", pg.getUsername());
        p.put("spring.datasource.password", pg.getPassword());
        p.put("spring.jmx.enabled", "false");
        p.put("spring.main.banner-mode", "off");
        p.put("logging.level.dev.dwe", "WARN");
        p.put("dwe.shard.count", String.valueOf(options.shards()));
        p.put("dwe.cluster.size", String.valueOf(options.servers()));
        p.put("dwe.shard.auto-start", "false");
        p.put("dwe.shard.background", "false"); // no renewer, acquirer or dispatcher thread
        p.put("dwe.timer.dispatcher", "false");
        p.put("dwe.transfer.scan-enabled", "false");
        p.put("dwe.matching.poll-timeout", "50ms");
        return p;
    }

    /** Command-line arguments, not default properties: application.yml must not override them. */
    private static String[] args(Map<String, Object> properties) {
        return properties.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new);
    }

    public Server server(int index) {
        return servers.get(index);
    }

    public VirtualClock clock(int index) {
        return servers.get(index).clock();
    }

    public DataSource dataSource() {
        return dataSource;
    }

    @Override
    public void close() {
        for (Server s : servers) {
            s.shards().stop();
            s.context.close();
        }
        servers.clear();
    }
}
