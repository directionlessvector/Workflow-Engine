package dev.dwe.sim;

import java.io.PrintStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code ./gradlew :dwe-sim:sim --args="--seeds 1-50 --workflows 100 --servers 2 --shards 3"}. Runs each seed,
 * prints one line per seed, and on a violation prints it with the last steps and the line that reproduces it.
 * Exit code 1 if any seed failed.
 */
public final class Main {

    private Main() {}

    /** Everything a run is told on the command line. */
    public record Config(long from, long to, int workflows, int servers, int shards, List<String> rules, java.util.Set<String> faults,
            boolean stopAtFirst, boolean trace, boolean profile, boolean hashes) {

        /** The arguments that run exactly seed {@code seed} again with every other option as in this run. */
        public String reproduceArgs(long seed) {
            StringBuilder b = new StringBuilder("--seed " + seed + " --workflows " + workflows + " --servers " + servers + " --shards " + shards);
            if (!faults.isEmpty()) {
                b.append(" --faults ").append(String.join(",", new java.util.TreeSet<>(faults)));
            }
            if (rules != null) {
                b.append(" --rules ").append(String.join(",", rules));
            }
            return b.toString();
        }
    }

    private static final java.util.Set<String> FLAGS = java.util.Set.of("seeds", "seed", "workflows", "servers", "shards", "rules", "faults",
            "stop-at-first", "trace", "profile", "hashes");

    /** Reads the command line, or throws {@link IllegalArgumentException} saying what is wrong: a typo must never run a different shape. */
    public static Config parse(String[] args) {
        Map<String, String> a = new HashMap<>();
        int i = 0;
        while (i < args.length) {
            String flag = args[i];
            if (!flag.startsWith("--")) {
                throw new IllegalArgumentException(i >= 2 && args[i - 2].startsWith("--")
                        ? "flag " + args[i - 2] + " takes exactly one value, but \"" + flag + "\" follows \"" + args[i - 1] + "\""
                        : "expected a flag (--name value) but found \"" + flag + "\"");
            }
            String name = flag.substring(2);
            if (!FLAGS.contains(name)) {
                throw new IllegalArgumentException("unknown flag " + flag + "; known: " + FLAGS.stream().sorted().map(f -> "--" + f).toList());
            }
            if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                throw new IllegalArgumentException("flag " + flag + " has no value");
            }
            if (a.put(name, args[i + 1]) != null) {
                throw new IllegalArgumentException("flag " + flag + " given twice");
            }
            i += 2;
        }
        if (a.containsKey("seeds") && a.containsKey("seed")) {
            throw new IllegalArgumentException("give --seeds or --seed, not both");
        }
        long from;
        long to;
        String spec = a.containsKey("seeds") ? a.get("seeds") : a.getOrDefault("seed", "1");
        String flagName = a.containsKey("seeds") ? "--seeds" : "--seed";
        try {
            int dash = spec.indexOf('-', 1); // a range is from-to; the first character may not be the separator
            from = Long.parseLong(dash < 0 ? spec : spec.substring(0, dash));
            to = dash < 0 ? from : Long.parseLong(spec.substring(dash + 1));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(flagName + " must be a number or a range like 1-50, got \"" + spec + "\"");
        }
        if (to < from) {
            throw new IllegalArgumentException(flagName + " range is empty: " + spec);
        }
        int workflows = positive(a, "workflows", 100);
        int servers = positive(a, "servers", 1);
        int shards = positive(a, "shards", 1);
        List<String> rules = a.containsKey("rules") ? List.of(a.get("rules").split(",")) : null;
        java.util.Set<String> faults = Faults.parse(a.get("faults"));
        for (String f : faults) {
            if (!Faults.ALL.contains(f)) {
                throw new IllegalArgumentException("unknown fault " + f + "; known: " + Faults.ALL + ", all, none");
            }
        }
        return new Config(from, to, workflows, servers, shards, rules, faults, bool(a, "stop-at-first"), bool(a, "trace"), bool(a, "profile"), bool(a, "hashes"));
    }

    private static int positive(Map<String, String> a, String name, int dflt) {
        if (!a.containsKey(name)) {
            return dflt;
        }
        int n;
        try {
            n = Integer.parseInt(a.get(name));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("--" + name + " must be a whole number, got \"" + a.get(name) + "\"");
        }
        if (n < 1) {
            throw new IllegalArgumentException("--" + name + " must be at least 1, got " + n);
        }
        return n;
    }

    private static boolean bool(Map<String, String> a, String name) {
        String v = a.getOrDefault(name, "false");
        if (!v.equals("true") && !v.equals("false")) {
            throw new IllegalArgumentException("--" + name + " must be true or false, got \"" + v + "\"");
        }
        return v.equals("true");
    }

    public static void main(String[] args) {
        Config config;
        try {
            config = parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("dwe-sim: " + e.getMessage());
            System.err.println("usage: --seeds 1-50 --workflows 100 --servers 2 --shards 3 [--faults all|KIND,KIND] [--rules I6,O1] [--stop-at-first true] [--trace true] [--hashes true]");
            System.exit(2);
            return;
        }
        System.exit(run(config, System.out, null));
    }

    /**
     * Runs the seeds and prints what {@link #main} prints; returns the exit code. {@code base} lets a test start the
     * cluster with options of its own (a planted bug); null means the defaults for the shape in {@code c}.
     */
    public static int run(Config c, PrintStream out, SimCluster.Options base) {
        long from = c.from();
        long to = c.to();
        int workflows = c.workflows();
        int servers = c.servers();
        int shards = c.shards();
        java.util.Set<String> faults = c.faults();
        String[] rules = c.rules() == null ? null : c.rules().toArray(new String[0]);
        boolean stopAtFirst = c.stopAtFirst();
        SimCluster.Options clusterOptions = (base != null ? base : SimCluster.Options.of(from)).withServers(servers).withShards(shards);

        java.util.Map<String, Integer> totalInjected = new java.util.TreeMap<>();
        java.util.Map<String, Integer> totalObserved = new java.util.TreeMap<>();
        int failures = 0;
        long totalMillis = 0;
        long totalWorkflows = 0;
        long totalSteps = 0;
        try (SimCluster cluster = SimCluster.start(clusterOptions)) {
            for (long seed = from; seed <= to; seed++) {
                Driver.Options options = new Driver.Options(seed, workflows).withFaults(faults);
                if (c.trace()) {
                    options = options.withTrace();
                }
                if (rules != null) {
                    options = options.onlyRules(rules);
                }
                Driver.Verdict v = Driver.run(cluster, options);
                totalMillis += v.millis();
                totalWorkflows += v.runs();
                totalSteps += v.steps();
                if (c.profile()) {
                    out.println("  ms by step: " + v.opMillis() + "  counts: " + v.ops() + " rejected: " + v.rejected());
                }
                boolean ok = v.violations().isEmpty() && v.quiescent();
                out.printf("seed=%d runs=%d steps=%d ms=%d completed=%d failed=%d %s%n", seed, v.runs(), v.steps(),
                        v.millis(), v.completed(), v.failed(), ok ? "ok" : "FAILED");
                if (c.profile()) {
                    out.println("  downstream: " + v.effects() + " calls, " + v.redeliveries() + " redeliveries (same key again)");
                }
                v.injected().forEach((k, n) -> totalInjected.merge(k, n, Integer::sum));
                v.observed().forEach((k, n) -> totalObserved.merge(k, n, Integer::sum));
                if (!v.observed().isEmpty()) {
                    out.println("  observed=" + v.observed());
                }
                if (!v.injected().isEmpty()) {
                    out.println("  injected=" + v.injected());
                }
                if (c.trace()) {
                    v.trace().forEach(l -> out.println("  T " + l));
                }
                if (c.hashes()) {
                    out.println("  fingerprint=" + v.fingerprint() + " trace=" + v.traceHash());
                }
                if (!ok) {
                    failures++;
                    out.println("  quiescent=" + v.quiescent());
                    v.violations().stream().limit(c.hashes() ? 1000 : 10).forEach(x -> out.println("  " + x));
                    out.println("  last steps:");
                    v.traceTail().stream().skip(Math.max(0, v.traceTail().size() - 12)).forEach(l -> out.println("    " + l));
                    out.println("  reproduce: ./gradlew :dwe-sim:sim --args=\"" + c.reproduceArgs(seed) + "\"");
                    if (stopAtFirst) {
                        break;
                    }
                }
            }
        }
        out.printf("%d seed(s), %d failed; %d runs in %d ms = %.1f ms/run, %.1f steps/run%n", to - from + 1, failures,
                totalWorkflows, totalMillis, totalWorkflows == 0 ? 0 : (double) totalMillis / totalWorkflows,
                totalWorkflows == 0 ? 0 : (double) totalSteps / totalWorkflows);
        if (!faults.isEmpty()) {
            out.println("observed in total: " + totalObserved);
            out.println("injected in total: " + totalInjected + (faults.stream().allMatch(f -> totalInjected.containsKey(f)) ? "" : "  MISSING KIND: a fault that never fired is a harness failure"));
        }
        out.println(Arrays.toString(rules == null ? new String[] {"all rules"} : rules));
        boolean missingKind = !faults.isEmpty() && !totalInjected.keySet().containsAll(faults);
        return failures == 0 && !missingKind ? 0 : 1;
    }
}
