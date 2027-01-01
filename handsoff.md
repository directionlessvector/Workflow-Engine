# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2027-01-01 (Phase 4 closed, everything pushed, GitHub green)

## Where we are
Phases 0 to 4 are built and accepted. Phase 5 (sticky cache, `ContinueAsNew`, backpressure) and Phase 6 (AWS, load results) have not started; Kafka is deferred, not cut (ADR-027).

- **Repo state:** `main` == `origin/main` at `9a5337f` (plus whatever this file's own commit adds). `graphify-out/` is gitignored (ADR-032); rebuild with `graphify update .`.
- **CI** (`.github/workflows/ci.yml`, `./gradlew clean test`, 30 min limit): green, 14 m 38 s on `ubuntu-latest` (commit `7830ba9`). Locally 635 tests, 0 failed, 1 skipped (`PlantSweep`, off unless `PLANT_SWEEP` is set), 12 m 11 s on the M4.
- **Nightly** (`.github/workflows/chaos.yml`, 02:00 UTC plus `workflow_dispatch`, inputs `seed`, `chaos_seed`, `workflows`): dispatched twice and green. `workflows=500`: about 2 min. Default 10,000: 27 m 22 s whole run (all-faults sim 17 m 10 s, no-skew-no-takeover sim 27 m 18 s at 157.7 ms/run on the runner against 85.8 on the M4, chaos job 1 m 40 s). No artifacts (uploaded only on failure), no memory problem seen. The schedule itself has not fired yet.
- **10,000-workflow runs (local, Apple M4, 2 servers x 3 shards):** seeds 1 to 3 all faults and seed 4 without CLOCK_SKEW, OWNER_DROP, STALE_CONTEXT: 0 violations, quiescent, about 15 min each. The "10k workflows" box in `docs/07-progress.md` stays **unticked on purpose**: a run proves it, not a named test; the runs are cited beside it.

## What Phase 4 built (pointers)
- `dwe-sim`: `Driver` (seeded, one thread, virtual clocks), `Plan`, `SimCluster` (real services over Postgres; `Options.withBeanWrapper` is the test-only plant hook), `Faults` (7 kinds), `check/Invariants` (I1 to I7, O1), `check/Checks` (database-only checkers for real processes), `check/Snapshot` (full read, and `Snapshot.Running`, the incremental mid-run reader), `Main` (strict arguments; prints `reproduce:` lines), `tools/plant.py` (source-patch plants, strict arguments).
- Sim run: `./gradlew :dwe-sim:sim --args="--seed 1 --workflows 1000 --servers 2 --shards 3 --faults all"`. Always give servers and shards explicitly; in zsh `set -- $var` does not word-split, which once ran the wrong shapes.
- Replay fixtures: `dwe-examples/src/test/resources/histories/*.json`, recorded by hand with `./gradlew :dwe-sim:recordHistories` (never in the test run), replayed by `ReplayCompatibilityTest`; `RecordingIsDeterministicTest` checks a re-recording is byte-identical.
- Real processes: `ChaosUnderCheckTest` (2 servers, 2 workers, `ChaosScript` seeded by `CHAOS_SEED`, default 20270101). The seed fixes the script, not the timing. I5 and O1 are not available there.
- ADRs from this phase: 028, 029 (sim), 030 (event-time clamp), 031 (timer rescan, the lost-timer bug), 032 (graphify-out untracked).

## Crash-recovery demo (2027-01-01, committed, not pushed)

`./demo/crash-recovery.sh` (Docker + JDK 21): kills a worker, then the server, mid-workflow (`FulfilmentWorkflow`, `DemoDownstream`); asserts completion, steps 1 and 3 once, step 2 same key and one effect. 5 of 5 fresh-clone runs pass, about 32 s each; scenario 2 always took the two-call path (restarted server refused the late report, 503). Break-once and deadline paths verified to exit 1. README top rewritten (demo, Mermaid, measured results, not built). Details: `docs/07-progress.md`, plan `docs/superpowers/plans/2027-01-01-crash-recovery-demo.md`.

## Known, not fixed
- The 10,000-run cost is still superlinear (85 to 91 ms/run locally against 27 to 31 at 500 to 2,000). About 64 % of the time is outside the profiled steps; the probable cause is the checkers over each mid-run sample (`noLostWorkflow`, `singleLiveRun` filter all outbox and timer rows once per running run). Not measured, not optimised.
- `timer-rescan-disabled` is masked by CLOCK_SKEW, OWNER_DROP and STALE_CONTEXT; `attempt-check-removed` is masked by another check and never caught. Only `stale-attempt-accepted` is an in-test regression plant; the other plants run from `plant.py`.
- Skipping the timer reload on takeover is caught by the real-process test only if the rescan is also off (the rescan recovers the timers: a second line of defence).
- Not tested: a server-to-database partition, a skew that times out a held task early, skew over 5 s, a stopped clock.
- S2a leftovers: I4's timer check accepts any activity timer of the run for any open activity; `plant.py` SIGTERM can race a child Gradle; `activity-row-skipped` is not caught by I4 (only O1 sees a lost activity outbox row). A Testcontainers "Could not connect to Ryuk" failure was seen twice (environment; the next run was green; cause unknown).
- Engine: an event landing between `completeWorkflowTask`'s in-flight check and its append drops the worker's answer and costs about 11 s (pinned by `EventLandsDuringCompletionTest`). Activity retry write has no execution-row CAS (deferred review finding). `directory.ownerOf` is not bounded by the forward deadline; the scan query has no LIMIT. No cap on leaked workflow threads (counter and WARN). Heartbeats, activity cancel and a per-task deadline for non-blocking loops are not built. `sideEffect` markers and schedule-to-start expiry are not proven against a real server and worker.
- `Phase2ExitTest` exit 7 is skipped on a two-server cluster (it is a failover case). `DbTest` stops the Spring `ShardManager` before each test.

## Next
Nothing is in flight. If asked: Phase 5 per `docs/04-phases.md` (brainstorm before coding), or, smaller, find the quadratic cost in the checkers and make the 10,000 run cheaper without thinning the checks. Watch the first scheduled nightly run and the chaos job's seed in its summary.

## Rules in force
TDD (watch red first; mutate to prove green tests). No new dependencies without an ADR. Do not invent schema. Stop and ask before touching a section 1 invariant; no change to dwe-server write paths without asking. A violation found by a checker means: reproducing seed, explanation, stop. Never commit an unmeasured benchmark number; every number carries its machine. Update `docs/07-progress.md`, run `graphify update .`, commit with the Co-Authored-By trailer. Subagent prompts carry the graphify rule and the invariants they touch. Long commands in the background, never two Gradle builds at once. Tell the user before pushing.
