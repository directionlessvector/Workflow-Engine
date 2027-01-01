#!/usr/bin/env python3
"""Plants one engine bug, searches seeds for the first one a checker catches, and restores the file.

    python3 dwe-sim/tools/plant.py <name> [--seeds 1-40] [--workflows 100] [--servers 2] [--shards 3] [--faults COMMIT_EXC]
    python3 dwe-sim/tools/plant.py --list

S1 plants by editing source for the length of the run. S3 turns the catching seeds into regression tests with a
test-only switch. The edit is always undone, including on Ctrl-C.
"""
import atexit, re, signal, subprocess, sys

S = "dwe-server/src/main/java/dev/dwe/server/"
MUTATIONS = {
    # name: (file, [(old, new), ...], rules or None, what it breaks)
    "late-answer-applied": (S + "service/WorkflowService.java", [
        ("if (state.state() != ExecutionState.RUNNING || !status.pending() || !status.started()\n                || status.scheduledEventId() != token.scheduledEventId()) {",
         "if (false) {"),
        ("if (token.attempt() != state.wtFailures() + 1) {", "if (false) {"),
    ], ["I1"], "a stale or repeated workflow-task answer is applied instead of refused (invariant 5/6 guards removed)"),
    "timer-fired-without-start": (S + "service/WorkflowService.java", [
        ("new Event.TimerFired(next, at, ((Event.TimerStarted) started).timerId())", 'new Event.TimerFired(next, at, "bogus")'),
    ], ["I3"], "a TimerFired names a timer that was never started"),
    "workflow-task-row-skipped": (S + "service/WorkflowTaskScheduling.java", [
        ("tasks.add(new NewTransferTask(TransferTask.WORKFLOW, id, state.taskQueue()));", "// planted: no outbox row"),
    ], ["I4"], "a WorkflowTaskScheduled event with no outbox row (invariant 3)"),
    "running-index-dropped": ("dwe-server/src/main/resources/db/migration/V1__initial_schema.sql", [
        ("CREATE UNIQUE INDEX ux_exec_running\n    ON workflow_executions (shard_id, workflow_id)\n WHERE state = 0;", "-- planted: no ux_exec_running"),
    ], ["I7"], "nothing refuses a second RUNNING run of one workflow id"),
    "activity-row-skipped": (S + "history/CommandApplier.java", [
        ("tasks.add(new NewTransferTask(TransferTask.ACTIVITY, eventId, queue));", "// planted: no outbox row"),
    ], None, "an ActivityTaskScheduled event with no outbox row (invariant 3)"),
    # Defence in depth: this one alone is masked by the compare-and-set in HistoryStore (UPDATE ... AND attempt = ?), so it is NOT a bug the sim can see.
    # Invariant 4: the attempt folded into the key. The downstream sees a different key for each attempt of one activity.
    "attempt-folded-into-key": (S + "service/ActivityService.java", [
        ("IdempotencyKey.of(task.runId(), task.scheduledEventId()), attempt));", "IdempotencyKey.of(task.runId(), task.scheduledEventId() + attempt), attempt));"),
    ], ["I2"], "the idempotency key changes with the attempt (invariant 4)"),
    "attempt-check-removed": (S + "service/ActivityService.java", [
        ("if (row.state() != ActivityRow.STARTED || row.attempt() != token.attempt()) {", "if (row.state() != ActivityRow.STARTED) {"),
    ], None, "requireAttempt no longer compares the attempt (masked by the row compare-and-set)"),
    # Both layers gone: a completion trusts the row's current attempt instead of the token's, so a stale attempt's answer
    # closes whichever attempt is in flight. Reachable only when a late answer arrives while the next attempt is STARTED.
    "stale-attempt-accepted": (S + "service/ActivityService.java", [
        ("if (row.state() != ActivityRow.STARTED || row.attempt() != token.attempt()) {", "if (row.state() != ActivityRow.STARTED) {"),
        ("                                .withTransitions(close(token))\n",
         "                                .withTransitions(new ActivityTransition(token.scheduledEventId(), ActivityRow.STARTED, row.attempt(), ActivityRow.CLOSED, row.attempt(), null, null))\n"),
    ], None, "a late answer for an earlier attempt completes the attempt now in flight"),
    # ADR-031. Needs --faults COMMIT_EXC: a commit that then throws leaves timer rows the heap never got. Rescan off = the original bug.
    "timer-rescan-disabled": (S + "timer/TimerRescanner.java", [
        ("        Set<Integer> owned = ownedShards.get();\n        cursors",
         "        if (true) {\n            return 0;\n        }\n        Set<Integer> owned = ownedShards.get();\n        cursors"),
    ], None, "timer rows whose in-memory schedule was lost are never found again (needs --faults COMMIT_EXC)"),
    # Fault 6: a context captured before a takeover writes after it. With the compare gone the write commits under the old range id.
    "fence-compare-removed": (S + "history/HistoryStore.java", [
        ("if (current == null || current != shard.rangeId()) {", "if (current == null) {"),
    ], None, "a write under an old range id commits after a takeover (needs --faults STALE_CONTEXT)"),
    # ADR-030. Needs --faults CLOCK_SKEW: a run that moves to a server whose clock is behind gets an event time before its last event.
    "event-time-clamp-removed": (S + "history/ExecutionState.java", [
        ("return wallClock.isAfter(lastEventTime) ? wallClock : lastEventTime;", "return wallClock;"),
    ], ["I6"], "event time is the writer's clock with no clamp to the run's last event (needs --faults CLOCK_SKEW)"),
}


DEFAULTS = {"seeds": "1-40", "workflows": "100", "servers": "2", "shards": "3", "rules": "", "stop": "true", "hashes": "false", "faults": ""}


def parse_opts(args):
    """One value per flag, known flags only, numbers where numbers belong. Anything else stops the run (sys.exit with the reason)."""
    opts = dict(DEFAULTS)
    i = 0
    while i < len(args):
        flag = args[i]
        if not flag.startswith("--"):
            prev = args[i - 2] if i >= 2 and args[i - 2].startswith("--") else None
            sys.exit(f"flag {prev} takes exactly one value, but {flag!r} follows {args[i - 1]!r}" if prev else f"expected a flag (--name value) but found {flag!r}")
        name = flag[2:]
        if name not in DEFAULTS:
            sys.exit(f"unknown flag {flag}; known: {', '.join('--' + k for k in sorted(DEFAULTS))}")
        if i + 1 >= len(args) or args[i + 1].startswith("--"):
            sys.exit(f"flag {flag} has no value")
        opts[name] = args[i + 1]
        i += 2
    for name in ("workflows", "servers", "shards"):
        if not opts[name].isdigit() or int(opts[name]) < 1:
            sys.exit(f"--{name} must be a whole number of at least 1, got {opts[name]!r}")
    return opts


def main():
    a = sys.argv[1:]
    if not a or a[0] == "--list":
        for k, v in MUTATIONS.items():
            print(f"{k}: {v[3]}")
        return
    name = a[0]
    opts = parse_opts(a[1:])
    path, edits, rules, _ = MUTATIONS[name]
    # Never plant into a tree that is already modified or in use: a concurrent build would compile the bug.
    if subprocess.run(["git", "diff", "--quiet", "--", path]).returncode != 0:
        sys.exit(f"{path} has uncommitted changes; refusing to plant over them")
    original = open(path).read()
    patched = original
    for old, new in edits:
        assert patched.count(old) == 1, f"{name}: expected one match for {old[:60]!r}, found {patched.count(old)}"
        patched = patched.replace(old, new)
    args = f"--seeds {opts['seeds']} --workflows {opts['workflows']} --servers {opts['servers']} --shards {opts['shards']} --stop-at-first {opts['stop']} --hashes {opts['hashes']}"
    if opts["faults"]:
        args += " --faults " + opts["faults"]
    if opts["rules"]:
        rules = opts["rules"].split(",")  # one checker alone: which checker sees this bug?
    if rules:
        args += " --rules " + ",".join(rules)
    def restore(*_):
        open(path, "w").write(original)

    atexit.register(restore)
    for sig in (signal.SIGTERM, signal.SIGHUP):  # a killed run must not leave the bug in the source
        signal.signal(sig, lambda *_: (restore(), sys.exit(1)))
    try:
        open(path, "w").write(patched)
        r = subprocess.run(["./gradlew", ":dwe-sim:sim", f"--args={args}", "--no-daemon", "-q"], capture_output=True, text=True)
    finally:
        open(path, "w").write(original)
    out = r.stdout
    if r.returncode not in (0, 1) or "seed(s)" not in out:  # 1 = a seed failed, as planted; anything else is a crash
        print(f"{name}: RUN CRASHED (exit {r.returncode}) - not a miss")
        print((r.stderr or out)[-1500:])
        sys.exit(2)
    caught = re.search(r"seed=(\d+) .*FAILED", out)
    failing = re.findall(r"seed=(\d+) .*FAILED", out)
    if opts["stop"] != "true":
        print(f"{name}: workflows={opts['workflows']} seeds={opts['seeds']}: {len(failing)} failing seeds: {','.join(failing)}")
    seen = sorted({l.split()[0] for l in out.splitlines() if re.match(r"  (I\d|O1|SIM|STALE)", l)})
    print(f"{name}: " + (f"caught by seed {caught.group(1)} (rules seen: {','.join(seen)})" if caught else "NOT CAUGHT in " + opts["seeds"]))
    for line in out.splitlines():
        if re.match(r"  (I\d|O1|SIM|STALE)", line):
            print(line[:300])
            shown = locals().get("shown", 0) + 1
            if shown >= 3:
                break
    if opts["hashes"] == "true":
        for line in out.splitlines():
            if "fingerprint=" in line or re.match(r"  (I\d|O1|SIM|STALE) ", line) or line.startswith("seed="):
                print("PROOF " + re.sub(r" ms=\d+", "", line))
    print(out.splitlines()[-2] if len(out.splitlines()) > 1 else out)


if __name__ == "__main__":
    main()
