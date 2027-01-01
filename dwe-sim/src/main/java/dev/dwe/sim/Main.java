package dev.dwe.sim;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * {@code ./gradlew :dwe-sim:sim --args="--seeds 1-50 --workflows 100 --servers 2 --shards 3"}. Runs each seed,
 * prints one line per seed, and on a violation prints it with the last steps and the line that reproduces it.
 * Exit code 1 if any seed failed.
 */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        Map<String, String> a = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) {
            a.put(args[i].replaceFirst("^--", ""), args[i + 1]);
        }
        String[] range = a.getOrDefault("seeds", a.getOrDefault("seed", "1") + "-" + a.getOrDefault("seed", "1")).split("-");
        long from = Long.parseLong(range[0]);
        long to = Long.parseLong(range[range.length - 1]);
        int workflows = Integer.parseInt(a.getOrDefault("workflows", "100"));
        int servers = Integer.parseInt(a.getOrDefault("servers", "1"));
        int shards = Integer.parseInt(a.getOrDefault("shards", "1"));
        String[] rules = a.containsKey("rules") ? a.get("rules").split(",") : null;
        java.util.Set<String> faults = Faults.parse(a.get("faults"));
        boolean stopAtFirst = Boolean.parseBoolean(a.getOrDefault("stop-at-first", "false"));

        java.util.Map<String, Integer> totalInjected = new java.util.TreeMap<>();
        java.util.Map<String, Integer> totalObserved = new java.util.TreeMap<>();
        int failures = 0;
        long totalMillis = 0;
        long totalWorkflows = 0;
        long totalSteps = 0;
        try (SimCluster cluster = SimCluster.start(SimCluster.Options.of(from).withServers(servers).withShards(shards))) {
            for (long seed = from; seed <= to; seed++) {
                Driver.Options options = new Driver.Options(seed, workflows).withFaults(faults);
                if (Boolean.parseBoolean(a.getOrDefault("trace", "false"))) {
                    options = options.withTrace();
                }
                if (rules != null) {
                    options = options.onlyRules(rules);
                }
                Driver.Verdict v = Driver.run(cluster, options);
                totalMillis += v.millis();
                totalWorkflows += v.runs();
                totalSteps += v.steps();
                if (Boolean.parseBoolean(a.getOrDefault("profile", "false"))) {
                    System.out.println("  ms by step: " + v.opMillis() + "  counts: " + v.ops() + " rejected: " + v.rejected());
                }
                boolean ok = v.violations().isEmpty() && v.quiescent();
                System.out.printf("seed=%d runs=%d steps=%d ms=%d completed=%d failed=%d %s%n", seed, v.runs(), v.steps(),
                        v.millis(), v.completed(), v.failed(), ok ? "ok" : "FAILED");
                if (Boolean.parseBoolean(a.getOrDefault("profile", "false"))) {
                    System.out.println("  downstream: " + v.effects() + " calls, " + v.redeliveries() + " redeliveries (same key again)");
                }
                v.injected().forEach((k, n) -> totalInjected.merge(k, n, Integer::sum));
                v.observed().forEach((k, n) -> totalObserved.merge(k, n, Integer::sum));
                if (!v.observed().isEmpty()) {
                    System.out.println("  observed=" + v.observed());
                }
                if (!v.injected().isEmpty()) {
                    System.out.println("  injected=" + v.injected());
                }
                if (Boolean.parseBoolean(a.getOrDefault("trace", "false"))) {
                    v.trace().forEach(l -> System.out.println("  T " + l));
                }
                if (Boolean.parseBoolean(a.getOrDefault("hashes", "false"))) {
                    System.out.println("  fingerprint=" + v.fingerprint() + " trace=" + v.traceHash());
                }
                if (!ok) {
                    failures++;
                    System.out.println("  quiescent=" + v.quiescent());
                    v.violations().stream().limit(Boolean.parseBoolean(a.getOrDefault("hashes", "false")) ? 1000 : 10).forEach(x -> System.out.println("  " + x));
                    System.out.println("  last steps:");
                    v.traceTail().stream().skip(Math.max(0, v.traceTail().size() - 12)).forEach(l -> System.out.println("    " + l));
                    System.out.println("  reproduce: ./gradlew :dwe-sim:sim --args=\"--seed " + seed + " --workflows " + workflows
                            + " --servers " + servers + " --shards " + shards + "\"");
                    if (stopAtFirst) {
                        break;
                    }
                }
            }
        }
        System.out.printf("%d seed(s), %d failed; %d runs in %d ms = %.1f ms/run, %.1f steps/run%n", to - from + 1, failures,
                totalWorkflows, totalMillis, totalWorkflows == 0 ? 0 : (double) totalMillis / totalWorkflows,
                totalWorkflows == 0 ? 0 : (double) totalSteps / totalWorkflows);
        if (!faults.isEmpty()) {
            System.out.println("observed in total: " + totalObserved);
            System.out.println("injected in total: " + totalInjected + (faults.stream().allMatch(f -> totalInjected.containsKey(f)) ? "" : "  MISSING KIND: a fault that never fired is a harness failure"));
        }
        System.out.println(Arrays.toString(rules == null ? new String[] {"all rules"} : rules));
        boolean missingKind = !faults.isEmpty() && !totalInjected.keySet().containsAll(faults);
        System.exit(failures == 0 && !missingKind ? 0 : 1);
    }
}
