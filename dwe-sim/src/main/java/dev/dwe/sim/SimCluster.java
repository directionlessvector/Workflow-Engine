package dev.dwe.sim;

import dev.dwe.server.DweServerApplication;
import dev.dwe.server.config.IdSource;
import dev.dwe.server.service.WorkflowService;
import dev.dwe.server.shard.ShardManager;
import dev.dwe.server.timer.TimerProcessor;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import dev.dwe.sim.check.WriteLog;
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
    public record Options(long seed, int servers, int shards, java.util.function.UnaryOperator<Clock> clockWrapper, IdSource idsOverride,
            BeanWrapper beanWrapper) {

        public static Options of(long seed) {
            return new Options(seed, 1, 1, null, null, null);
        }

        public Options withClock(java.util.function.UnaryOperator<Clock> wrapper) {
            return new Options(seed, servers, shards, wrapper, idsOverride, beanWrapper);
        }

        public Options withServers(int n) {
            return new Options(seed, n, shards, clockWrapper, idsOverride, beanWrapper);
        }

        public Options withShards(int n) {
            return new Options(seed, servers, n, clockWrapper, idsOverride, beanWrapper);
        }

        public Options withIds(IdSource ids) {
            return new Options(seed, servers, shards, clockWrapper, ids, beanWrapper);
        }

        /** A planted bug (S3.1): the wrapper may replace any server bean. Only tests pass one; see {@link BeanWrapper}. */
        public Options withBeanWrapper(BeanWrapper wrapper) {
            return new Options(seed, servers, shards, clockWrapper, idsOverride, wrapper);
        }
    }

    /**
     * The test-only way to plant a bug in a server without touching server code: called for every bean of every server
     * context after the sim's own wrapping, it returns the bean or a replacement. The implementations live in
     * {@code dwe-sim/src/test}; this interface is the only thing in {@code src/main}, it is reachable only through
     * {@link Options}, and no server or SDK code can see it (they do not depend on dwe-sim; a test checks both).
     */
    @FunctionalInterface
    public interface BeanWrapper {
        Object wrap(Object bean, org.springframework.beans.factory.BeanFactory beans);
    }

    /** One server: its Spring context and the entry points the driver calls. */
    public static final class Server {
        private final ConfigurableApplicationContext context;
        private final VirtualClock clock;
        private final VirtualTicker ticker;

        Server(ConfigurableApplicationContext context, VirtualClock clock, VirtualTicker ticker) {
            this.context = context;
            this.clock = clock;
            this.ticker = ticker;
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

        public dev.dwe.server.history.HistoryStore history() {
            return context.getBean(dev.dwe.server.history.HistoryStore.class);
        }

        public dev.dwe.server.matching.MatchingService matching() {
            return context.getBean(dev.dwe.server.matching.MatchingService.class);
        }

        public dev.dwe.server.matching.TransferScanner scanner() {
            return context.getBean(dev.dwe.server.matching.TransferScanner.class);
        }

        public dev.dwe.server.service.TimerService timerService() {
            return context.getBean(dev.dwe.server.service.TimerService.class);
        }

        /** This server's virtual wall clock. */
        public java.time.Instant now() {
            return clock.instant();
        }

        public dev.dwe.server.timer.TimerRescanner timerRescanner() {
            return context.getBean(dev.dwe.server.timer.TimerRescanner.class);
        }

        /** Moves this server's wall clock and its monotonic nanos forward together. */
        public void advance(java.time.Duration d) {
            clock.advance(d);
            ticker.advance(d);
        }
    }

    private final List<Server> servers = new ArrayList<>();
    private final DataSource dataSource;
    private final Options options;
    private SeededIds seededIds;
    private WriteLog writeLog;
    private Faults faults;

    /** Wraps each server's DataSource (commit reporting) and replaces its HistoryStore with the recording one. */
    private static final class Wiring implements org.springframework.beans.factory.config.BeanPostProcessor,
            org.springframework.beans.factory.BeanFactoryAware {
        private final WriteLog log;
        private final Faults faults;
        private final int server;
        private final BeanWrapper planted;
        private org.springframework.beans.factory.BeanFactory beans;
        private DataSource wrapped;

        Wiring(WriteLog log, Faults faults, int server, BeanWrapper planted) {
            this.log = log;
            this.faults = faults;
            this.server = server;
            this.planted = planted;
        }

        @Override
        public void setBeanFactory(org.springframework.beans.factory.BeanFactory beanFactory) {
            this.beans = beanFactory;
        }

        @Override
        public Object postProcessAfterInitialization(Object bean, String name) {
            Object result = bean;
            if (bean instanceof DataSource ds && !(bean instanceof SimDataSource)) {
                wrapped = new SimDataSource(ds, log, faults, server);
                result = wrapped;
            } else if (bean != null && bean.getClass() == dev.dwe.server.history.HistoryStore.class) {
                result = new RecordingHistoryStore(wrapped, log);
            }
            return planted == null || result == null ? result : planted.wrap(result, beans);
        }
    }

    /** Every history write that committed since the last reset, in commit order, with the range id its writer held. */
    public WriteLog writeLog() {
        return writeLog;
    }

    public Faults faults() {
        return faults;
    }

    private SimCluster(DataSource dataSource, Options options) {
        this.dataSource = dataSource;
        this.options = options;
    }

    public static SimCluster start(Options options) {
        var pg = SimDatabase.get();
        SeededIds seeded = options.idsOverride() == null ? new SeededIds(options.seed()) : null;
        IdSource ids = seeded != null ? seeded : options.idsOverride();
        SimCluster cluster = null;
        WriteLog writeLog = new WriteLog();
        Faults faults = new Faults();
        try {
            for (int i = 0; i < options.servers(); i++) {
                VirtualClock virtual = new VirtualClock();
                VirtualTicker ticker = new VirtualTicker();
                final int index = i;
                Clock engineClock = options.clockWrapper() != null ? options.clockWrapper().apply(virtual) : virtual;
                ConfigurableApplicationContext ctx = new SpringApplicationBuilder(DweServerApplication.class)
                        .web(WebApplicationType.NONE)
                        .registerShutdownHook(false)
                        .initializers((org.springframework.context.ApplicationContextInitializer<GenericApplicationContext>) c -> {
                            c.registerBean("clock", Clock.class, () -> engineClock);
                            c.registerBean("idSource", IdSource.class, () -> ids);
                            c.registerBean("ticker", dev.dwe.server.config.Ticker.class, () -> ticker);
                            c.registerBean("simWiring", org.springframework.beans.factory.config.BeanPostProcessor.class,
                                    () -> new Wiring(writeLog, faults, index, options.beanWrapper()));
                        })
                        .run(args(properties(pg, options, i)));
                if (cluster == null) {
                    cluster = new SimCluster(ctx.getBean(DataSource.class), options);
                    cluster.writeLog = writeLog;
                    cluster.faults = faults;
                    faults.setDropper(cluster::drop);
                    cluster.seededIds = seeded;
                    new JdbcTemplate(cluster.dataSource).execute(SimDatabase.RESET);
                }
                Server server = new Server(ctx, virtual, ticker);
                cluster.servers.add(server);
                server.shards().start();
            }
            cluster.settle();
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
        p.put("dwe.timer.rescan-grace", "0s"); // a timer row the heap lacks is found by the next SCAN step (ADR-031)
        p.put("dwe.matching.poll-timeout", "0ms"); // an empty poll returns at once: the driver never waits
        // No lease or window lapses on real time (ADR-028): a takeover happens only when the driver forces expiry
        // (expireLease) and moves virtual nanos past the fair-share window (Server.advance).
        p.put("dwe.shard.lease-ttl", "3650d");
        p.put("dwe.shard.fair-share-window", "30s"); // virtual nanos, see VirtualTicker
        p.put("dwe.transfer.scan-age", "0s"); // the scan never waits for a row to age; the driver is the only thread
        return p;
    }

    /** Command-line arguments, not default properties: application.yml must not override them. */
    private static String[] args(Map<String, Object> properties) {
        return properties.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new);
    }

    public int serverCount() {
        return servers.size();
    }

    public int shardCount() {
        return options.shards();
    }

    /** Real (unskewed) time: the epoch plus every {@link #advanceAll}. The servers' own clocks are this plus their skew. */
    private java.time.Instant real = VirtualClock.EPOCH;

    public java.time.Instant realNow() {
        return real;
    }

    /** Clock skew: this server's wall clock jumps by {@code delta} (negative goes backwards). Its monotonic nanos do not move. */
    public void skewClock(int index, java.time.Duration delta) {
        servers.get(index).clock().advance(delta);
    }

    /** The latest wall-clock reading of any server. */
    public java.time.Instant latestClock() {
        return servers.stream().map(Server::now).max(java.util.Comparator.naturalOrder()).orElseThrow();
    }

    /** The wall clock of the server that owns the shard of this workflow id now. */
    public java.time.Instant nowOf(String workflowId) {
        return ownerOf(workflowId).now();
    }

    /** Moves every server's clock and nanos together (no skew). */
    public void advanceAll(java.time.Duration d) {
        real = real.plus(d);
        servers.forEach(s -> s.advance(d));
    }

    /**
     * After start-up each server holds only its fair share. Moves virtual nanos past the fair-share window and runs
     * acquire passes until every shard has an owner. Driver-controlled: no real time passes (ADR-028).
     */
    public void settle() {
        for (int round = 0; round < 20; round++) {
            java.util.Set<Integer> held = new java.util.HashSet<>();
            servers.forEach(s -> held.addAll(s.shards().ownedShardIds()));
            if (held.size() == options.shards()) {
                return;
            }
            advanceAll(java.time.Duration.ofSeconds(31));
            servers.forEach(s -> s.shards().acquirePass());
        }
        throw new IllegalStateException("shards were not all acquired after settling");
    }

    /**
     * Back to a fresh database and fresh virtual time, with ids restarted from {@code seed}. Cheaper than a new Spring
     * context per seed; {@code SeedReproducesTest} proves a reset cluster behaves like a new one.
     */
    public void reset(long seed) {
        servers.forEach(s -> s.shards().stop());
        new JdbcTemplate(dataSource).execute(SimDatabase.RESET);
        writeLog.clear();
        faults.clear();
        if (seededIds != null) {
            seededIds.reseed(seed);
        }
        servers.forEach(s -> {
            s.clock.reset();
            s.ticker.reset();
        });
        real = VirtualClock.EPOCH;
        servers.forEach(s -> s.shards().start());
        settle();
    }

    public Server server(int index) {
        return servers.get(index);
    }

    /** The server that owns the shard this workflow id routes to. */
    public Server ownerOf(String workflowId) {
        return servers.stream()
                .filter(s -> s.shards().owns(s.shards().shardIdOf(workflowId)))
                // a server that lost the shard without writing since (a stale owner, fault 6) still lists it: the live owner holds the highest range id
                .max(java.util.Comparator.comparingLong(s -> s.shards().shardFor(workflowId).rangeId()))
                .orElseThrow(() -> new IllegalStateException("no server owns the shard of " + workflowId));
    }

    /** The only way a lease ends in the sim: the driver forces it (ADR-028). */
    public void expireLease(int shardId) {
        new JdbcTemplate(dataSource).update(
                "UPDATE shards SET lease_expires_at = now() - interval '1 second' WHERE shard_id = ?", shardId);
    }

    /**
     * Process death of one server: its queues and timer heap are gone, its shards are forgotten, no lease is released.
     * Returns the shards it held.
     */
    public java.util.Set<Integer> drop(int index) {
        Server s = servers.get(index);
        java.util.Set<Integer> held = s.shards().ownedShardIds();
        for (int shardId : held) {
            s.matching().dropShard(shardId);
            s.timers().dropShard(shardId);
        }
        s.shards().stop();
        return held;
    }

    /**
     * The takeover after {@link #drop}: the dead server's leases are forced to expire (the only way a lease ends in the sim),
     * the other servers acquire what they can, and the dropped server comes back as a fresh process (empty memory) and
     * takes whatever is still free. Every shard is served again when this returns.
     */
    public void recover(int droppedIndex, java.util.Set<Integer> held) {
        held.forEach(this::expireLease);
        for (int i = 0; i < servers.size(); i++) {
            if (i != droppedIndex) {
                servers.get(i).shards().acquirePass();
            }
        }
        servers.get(droppedIndex).shards().start();
        servers.get(droppedIndex).shards().acquirePass();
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
