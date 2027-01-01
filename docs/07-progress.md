# 07 — Progress log

The project's working memory. One entry per session that changed anything. Newest
first.

**Entry template — copy this:**

```
## YYYY-MM-DD — <short title>

Built:
- …

Measured:
- …            (numbers only if a run actually produced them)

Broken / in flight:
- …

Next:
- …
```

Rules:
- A number appears here only if a real run produced it.
- "Broken / in flight" is mandatory. An entry with nothing in it is usually a lie, and
  future-you will lose an hour rediscovering what present-you knew.
- If a session produced a design decision, add the ADR to `06-decisions.md` and link it
  here rather than re-explaining it.

---

## Phase checklist

### Phase 0 — Skeleton and schema
- [x] Gradle multi-module skeleton
- [x] Spring Boot server + health endpoint
- [x] Flyway V1 with all tables and indexes
- [x] Testcontainers Postgres in the test source set
- [x] Sealed `Event` / `Command` hierarchies + serialization round-trip tests
- [x] docker-compose for Postgres

### Phase 1 — Single-shard core loop
- [x] `StartWorkflow`: fence, insert execution row, append; idempotent `request_id`, "already running", request id reused for another workflow is an error
- [x] Shard bootstrap at startup, acquire shard 0; lease 30 s, `lock_timeout` 2 s, idle-in-transaction timeout 10 s (no renewal loop: Phase 3)
- [x] In-process per-shard write lock from `task_id` allocation through commit
- [x] **Exit: concurrent writes to one shard commit in `task_id` order (written first, seen red without the lock)**
- [x] In-process matching with long-poll; rebuilt from the outbox at startup (ADR-016)
- [x] Deterministic single-threaded executor (`DeterministicExecutor`: a coroutine on its own thread, strict handoff)
- [x] Replay engine resolving completed activities from history (`WorkflowReplayer`)
- [ ] Command validation against history (structural checks done: `CommandApplier`; mismatch detection is Phase 2)
- [x] Activity worker: poll, execute, report (a failing activity sends nothing: Phase 2)
- [x] History write: shard `FOR SHARE` fence, compare-and-set on `next_event_id`, append, one transaction
- [x] **Exit: two-connection test, lease acquisition blocks while a history write is open (written first, seen red against the join and autocommit variants)**
- [x] `placeOrder` demo workflow
- [x] **Exit: worker killed between activities, workflow still completes, `charge` ran once** (kill lands with nothing in flight; mid-activity and mid-workflow-task kills need Phase 2 timeouts)

### Phase 2 — Determinism and idempotency
- [x] `Workflow.now/randomUUID/newRandom/sleep`
- [x] Timer processor (a min-heap with a dispatcher thread, reloaded from `timer_tasks`; ADR-020 says why not a wheel)
- [x] Activity retry policies + timeout timers
- [x] Stable idempotency key threaded to activities
- [x] Non-determinism detection fails the task, not the history
- [x] Workflow-task-failure semantics (infinite retry)
- [x] `MarkerRecorded` + `Workflow.sideEffect`
- [x] **Exit 1: non-deterministic workflow detected, history still valid** (`Phase2ExitTest.exit1`)
- [x] **Exit 2: always-failing activity retries per policy, then fails the run with its cause** (`exit2`)
- [x] **Exit 3: a 5 s sleep survives a worker kill, fired minus started >= 5 s** (`exit3`)
- [x] **Exit 4: all retries of one activity share one idempotency key** (`exit4`)
- [x] **Exit 5: failing workflow task retries with growing backoff, run stays RUNNING, completes after the fix** (`exit5`)
- [x] Beyond the exits: worker killed mid-activity (`exit6`), server killed with a retry and a timer pending (`exit7`)

### Phase 3 — Sharding, leases, fencing
- [x] Frontend shard routing (`ShardRouterTest` FNV-1a vectors and distribution; `ForwardingTest`; `TwoServerTest`)
- [x] Lease acquire (increments `range_id`) and renew (extends only) as separate statements, renew loop (`ShardLeaseTest`, `LeaseRenewerTest`, `RenewNotBlockedByWriteTest`; ADR-023)
- [x] Every write conditional on `range_id`, proven with two processes (`SplitBrainTest`: the write is rejected by the database fence, nothing appended)
- [x] Renew loop every 10 s (`ShardManagerTest` pins ttl/3 = 10 s at the default 30 s TTL; `RenewUnderLoadTest`: 117 renewals in 30 s under load, none rejected, slowest 35 ms)
- [x] **Exit: owner SIGSTOPped mid-write loses its session within the idle-in-transaction timeout, failover not blocked** (`FrozenOwnerTest`: session ended within 3 s + 1 s at the test's 3 s setting, B owns the shard by the TTL; `ConnectionSettingsTest` pins the default at 10 s)
- [x] Stale-owner self-shutdown, as relinquishing the shard rather than exiting the process (`RelinquishTest`, `FrozenOwnerTest.aThawedOwnerWithRenewalOnRelinquishesTheShardAndLogsIt`; ADR-025)
- [x] Shard reload: timer heap rebuilt from `timer_tasks` and matching from the outbox (`FailoverAcquisitionTest.reloadRestoresMatchingAndTimersExactly`); **no transfer ack level, the scan replaces it** (`TransferScannerTest`, ADR-026)
- [ ] Kafka task transfer keyed by shard: **deferred, not cut** (ADR-027). Not built.
- [x] **Exit: split-brain test, stale write rejected** (`SplitBrainTest`: `SHARD_LOST`, WARN with `own range_id=r, current range_id=r+1`, `owner_id` still B). The log line is asserted by the test; the excerpt is not yet captured in the README.
- [x] **Exit: shard reload p99 measured** (`ShardReloadBenchmark`: p99 3.0, 3.7 and 3.5 ms over 200 reloads of 1,000 executions, target 500 ms; local container, see the checkpoint C entry)
- [x] **Exit 3 as amended by ADR-027: a lost delivery path loses no tasks, the scan recovers them** (`TransferScannerTest.aTaskWhosePushWasLostIsFoundAgainByTheScan`; tasks held only in a killed server's memory are rebuilt by `FailoverCompletesWorkflowsTest`, both victims). Exit 3 as originally worded (broker kill) is **not** met.

### Phase 4 — Chaos and deterministic simulation
- [x] `dwe-sim` harness with seeded clock/scheduler/RNG (`SeedReproducesTest`, `DriverSeedTest`, `RealTimeIndependenceTest`)
- [x] Fault injection set (7 kinds) (`FaultInjectionTest`, `ClockSkewTest`; `SmokeRunTest` asserts every enabled kind fires)
- [x] Invariants I1-I7 asserted (`InvariantCheckersTest`, `I4PerActivityTest`, `RecorderCheckersTest`, `OutcomeAttemptsTest`: each with corrupt-data cases; the planted bugs in `dwe-sim/tools/plant.py` show each one catching a real break)
- [x] Counting downstream keyed by idempotency key (`InvariantCheckersTest` I2 cases; `ChaosUnderCheckTest` reads the same check over the real downstream)
- [x] Seed-reproducible failure output (`PlantedBugReproducesFromItsSeedTest`, `MainArgumentsTest`)
- [x] Replay-compatibility fixtures in CI (`ReplayCompatibilityTest`, `RecordingIsDeterministicTest`)
- [ ] **Exit: 10k workflows, random kills, 0 violations** — left unticked on purpose: a run proves it, not a named test. Measured runs beside it (2027-01-01, Apple M4, 2 servers x 3 shards, one JVM): seeds 1, 2, 3 with all faults: 10,092, 10,088 and 10,108 runs, 902.8, 922.5 and 915.0 s, 0 violations, quiescent; seed 4 without CLOCK_SKEW, OWNER_DROP and STALE_CONTEXT: 10,105 runs, 867.3 s, 0 violations, quiescent (entry "STOP S4")

### Phase 5 — Scale
- [ ] Sticky cache + sticky task queues
- [ ] Sticky timeout curve plotted
- [ ] `ContinueAsNew` + history size limits
- [ ] S3 payload offload
- [ ] Per-shard timer rate limit + jitter
- [ ] **Exit: same-instant timers respect the limit, none fires early**
- [ ] Rate limiting / admission control
- [ ] Full metric set exported
- [ ] **Exit: backpressure demonstrated at 2x saturation with 0 errors**

### Phase 6 — AWS and write-up
- [ ] Terraform: VPC, RDS, MSK, ECS, ALB, S3
- [ ] Grafana dashboard, 6 core metrics
- [ ] Load test results committed
- [ ] README with diagram + real numbers
- [ ] Demo GIF of split-brain + chaos passing

---

## Log

## 2027-01-01 — GitHub results for Phase 4 (CI and chaos.yml, runner: `ubuntu-latest`)

- **Push:** `32a45a3..7830ba9` (normal push, origin/main was still `32a45a3` as expected).
- **CI run 53135753290** (`./gradlew clean test --no-daemon`): **success**, job 14 m 38 s (Gradle 14 m 29 s) against the 30-minute limit, so about 15 minutes of margin. The same suite is 12 m 11 s on the M4, so the runner is about 1.2x slower. Test totals are not in the log (Gradle prints none on success and nothing is uploaded on success); the local totals of the same commit are 635 tests, 0 failed, 1 skipped.
- **chaos.yml, workflows=500** (run 53137376904, seeds 202701011 for the sim and the chaos script): **success**. Sim all faults 503 runs in 18.3 s, 0 failed, injected {CLOCK_SKEW 166, COMMIT_EXC 133, DUP_TASK 26, OWNER_DROP 123, PARTITION 347, STALE_CONTEXT 128, WORKER_KILL 133}; sim without skew and takeover 504 runs in 20.1 s, injected {COMMIT_EXC 298, DUP_TASK 21, PARTITION 656, WORKER_KILL 209}; chaos job green (12 workflows, 0 violations), 1 m 45 s. Whole run about 2 minutes.
- **chaos.yml, default 10,000** (run 53137647921, seed 202701012 for both): **success**, whole run 27 m 22 s. Job times: all-faults sim 17 m 10 s (10,086 runs in 991.7 s = 98.3 ms/run, 0 failed, injected {CLOCK_SKEW 2,839, COMMIT_EXC 3,283, DUP_TASK 35, OWNER_DROP 3,014, PARTITION 7,772, STALE_CONTEXT 2,836, WORKER_KILL 2,705}, observed timer_fired_early_by_skew 254); sim without skew and takeover **27 m 18 s** (10,121 runs in 1,595.8 s = 157.7 ms/run, 0 failed, injected {COMMIT_EXC 6,268, DUP_TASK 41, PARTITION 14,345, WORKER_KILL 4,402}); chaos job 1 m 40 s, 12 workflows, 0 violations.
- **Memory:** no out-of-memory or killed-process line in any log; the runner's memory was not otherwise measured. **Artifacts:** none were produced (the upload steps run only on failure), so there is no artifact size to report and the `--trace true` output was never uploaded; its size on a runner is not measured (locally about 15 MB at 10,000).
- **Note:** the no-skew job is the slow one: 157.7 ms/run on the runner against 85.8 on the M4 (1.8x). The workflow timeout is 90 minutes, so it has room, but at about 27 minutes it is the long pole of the nightly.
- The seeds differ between the two runs (derived from date and run number), as designed; a night's seeds are printed at the top of each job and in the job summary.

## 2027-01-01 — Phase 4 close-out (CI and nightly not yet run)

- **Push state:** asked to confirm origin/main equals local: it does not. `git ls-remote origin` says `refs/heads/main` is `32a45a3`; local `main` is `a694491`, 31 commits ahead. So no CI run exists for S0-S4 and `chaos.yml` is not on GitHub (it cannot be dispatched until it is). The last CI run on record (commit `32a45a3`, 2026-12-31) took 10 m 35 s. Nothing was pushed from here.
- **`ChaosUnderCheckTest`, five runs in a row on the committed version** (`a694491`, default seed 20270101, no retries): 5 of 5 green, 68.4, 66.2, 66.2, 66.4, 66.7 s (`gradlew` wall time, including the server jar and container start), 0 violations each; downstream calls 24, 24, 24, 23, 24 (the one-call difference is the timing that the seed does not fix).
- **What `--trace true` costs** (the nightly passes it; local 10,000 runs did not), seed 1, 2,014 runs, 2x3, all faults, Apple M4: 61.1 s without, 61.7 s with (+1 %); console output 0.30 MB without, 3.12 MB with (56,867 trace lines, one per step). At 10,000 workflows that is about 15 MB and about 285,000 retained strings: not a problem, so the flag stays. It is uploaded only on failure. Not measured on a GitHub runner.
- **Stale statements removed** from README and `docs/08-interview-notes.md`: "behaviour under random kills is Phase 4" (README), `dwe-sim` "planned, not created yet", the planned `--kill-rate` command, "Works today (Phases 0 to 2)", the Phase 3 and Phase 4 `[TARGET]` tags on the fence, the chaos-suite gap and two resume bullets (now measured numbers with the machine).
- The "10k workflows" box in Phase 4 stays unticked, with the four measured runs written beside it.

## 2027-01-01 — STOP S4: incremental sampler, the 10,000-workflow runs, real-process chaos, nightly workflow, docs

Machine for every number in this entry: Apple M4, 10 cores, 16 GB, macOS (Darwin 24.5), Java 21, PostgreSQL 16 in a Docker container, everything on one host.

- **S4.1, the sampler made incremental** (your decision at the previous stop). `Snapshot.Running` parses each RUNNING run's history once and then fetches only events after the last cached one (skipping a run whose `next_event_id` has not moved), inside the same REPEATABLE READ transaction, at the same cadence (every 50 steps), with the same checks; closed runs drop out of the cache; a new `Driver` means a new cache. The final full snapshot is unchanged. Proof: `IncrementalSnapshotTest` (incremental equals a fresh full read at every 7th step, seeds 1-4, 60 workflows, 2x3, all faults; red first against a stub, red again with the fetch condition broken); `PinnedRunsUnchangedTest` (fingerprint, trace hash and violations of a clean all-faults seed and of the planted stale-attempt seed, recorded from the code BEFORE the change, equal after); `MidRunI4Test` still green.
- **Cost per workflow after the change** (seed 1, 2x3, all faults, one JVM): 503 runs 13.8 s = 27.5 ms/run; 1,008 runs 28.9 s = 28.7 ms; 2,014 runs 62.2 s = 30.9 ms (was 30.7, 35.1, 44.3 before). My projection from those three points was about 8 minutes for 10,000; it was wrong: the actual cost kept growing (below).
- **10,000 workflows, 2 servers x 3 shards, `--faults all`, seeds 1-3, and seed 4 without CLOCK_SKEW, OWNER_DROP and STALE_CONTEXT** (`./gradlew :dwe-sim:sim --args="--seed S --workflows 10000 --servers 2 --shards 3 --faults ... --profile true"`), one run at a time:

| Seed | Faults | Runs | Steps | Wall time in the driver | Completed / failed-by-plan | Violations |
|---|---|---|---|---|---|---|
| 1 | all | 10,092 | 268,360 | 902.8 s (89.5 ms/run; `gradlew` 15 m 06 s) | 5,461 / 4,631 | 0 |
| 2 | all | 10,088 | 267,800 | 922.5 s (91.4 ms/run; 15 m 27 s) | 5,455 / 4,633 | 0 |
| 3 | all | 10,108 | 264,200 | 915.0 s (90.5 ms/run; 15 m 18 s) | 5,480 / 4,628 | 0 |
| 4 | COMMIT_EXC, DUP_TASK, PARTITION, WORKER_KILL | 10,105 | 297,200 | 867.3 s (85.8 ms/run; 14 m 31 s) | 4,897 / 5,208 | 0 |

  All four ended quiescent (`Main` prints `ok` only for no violation and quiescent). Injections by kind (from `Main`): seed 1 {CLOCK_SKEW 2,882, COMMIT_EXC 3,261, DUP_TASK 33, OWNER_DROP 2,923, PARTITION 8,228, STALE_CONTEXT 2,834, WORKER_KILL 2,697}; seed 2 {2,848; 3,266; 34; 3,050; 7,568; 2,850; 2,689}; seed 3 {2,832; 3,174; 31; 2,893; 7,617; 2,836; 2,663}; seed 4 {COMMIT_EXC 6,319, DUP_TASK 39, PARTITION 15,094, WORKER_KILL 4,516}. Observed, never asserted: `timer_fired_early_by_skew` 215, 199, 234 (seeds 1-3). Each run took about 15 minutes, over the 15-minute line you set, and was run anyway as you said (limit 25).
- **Where the time goes at 10,000 (measured, not yet fixed):** the per-step profile accounts for 320 s of seed 1's 903 s (FIRE 68 s, POLL_WT 61, ANSWER_WT 46, POLL_ACT 35, SCAN 33, ANSWER_ACT 27, TAKEOVER 21), so about 580 s (64 %) is outside the profiled steps. Candidates, not measured: `noLostWorkflow` and `singleLiveRun` over the sample (each filters all outbox and timer rows once per running run, so each sample is quadratic in the running set), and the per-sample full reads of the outbox and timer tables. Not optimised further, as you said.
- **S4.2, `ChaosUnderCheckTest`** (dwe-examples; two server processes, two worker processes, one Postgres container; 12 workflows: keyed, sleeping and always-failing, two of them sleeping 60 s so something is in flight at every step). A seeded script (`ChaosScript`: SIGKILL, SIGSTOP, SIGCONT and restart of servers, kill and restart of workers; at least 8 steps and every kind at least once; never fewer than one serving server or one worker) is printed and then run; each step checks its own effect (process gone, `ps` state T, state not T, healthy again) and that at least one workflow is running when it hits. Afterwards everything is brought back, the database settles, and `Checks` (dwe-sim, a JDBC URL in) runs I1, I3, I4, I6, I7 over the container's database; I2 runs over the calls the downstream saw (keyed activities only: the other activities do not send their key). **I5 is not available** (it needs the recorder of committed writes, which lives in the sim's process) and O1 is not (no plan). **The seed fixes the script, not the timing**: a failure reproduces as a script, not as a run.
  - Five runs in a row, default seed 20270101: 5 of 5 green, 51.85, 51.25, 51.21, 51.17, 51.61 s each (`gradlew`, including the server jar and container start), violations 0, 24 downstream calls each. No retries. Only that one seed was run five times; other seeds are what the nightly job is for.
  - Break it once: `ShardManager.adopt` loading no timers on a takeover, with the rescan left on: NOT caught (0 violations): the ADR-031 rescan finds the rows again, a second line of defence. With the rescan also off (`CHAOS_SERVER_ARGS=--dwe.timer.rescan-enabled=false`): 4 sleeping workflows never close, **I1 fires four times** (`still RUNNING at quiescence`) and the wait for quiescence times out after 3 m 20 s. Restored; `git status` of dwe-server clean.
  - Added to `clean test`: `ChaosUnderCheckTest` took 65.5 s in the final run (after review it uses 0.5 to 2 s pauses and 60 s anchor sleeps; the five runs above were with 0.5 to 4 s pauses and 45 s anchors, about 51 s each). Under the 2-minute line, so it stays in the push suite.
  - Final `./gradlew clean test`: **635 tests, 0 failed, 1 skipped (`PlantSweep`), 12 m 11 s** (dwe-common 88, dwe-server 270, dwe-sdk 84, dwe-examples 26, dwe-sim 167) against 10 m 29 s before S4: +1 m 42 s (chaos 65.5 s, `IncrementalSnapshotTest` 9.7 s, the rest noise and new tests). CI limit 30 min, runners slower: at 2x this machine it would be about 24 min, margin about 6 minutes; not measured on CI.
  - The first final run failed: `PlantedBugIsTestOnlyTest` (S3) caught the new `testImplementation(project(":dwe-sim"))` in dwe-examples. The test now allows exactly that test-scope line; changing it to `implementation` turns the test red again (shown).
- **S4.3:** `.github/workflows/chaos.yml` (schedule 02:00 UTC plus `workflow_dispatch`; seeds derived from the date and run number, printed in the job summary, and passed back in through the dispatch inputs; the sim job is a matrix of all faults and of the no-skew-no-takeover set; trace and logs uploaded on failure). **I could not run it here**: it has not run on GitHub. `README.md` and `docs/08-interview-notes.md` carry measured numbers with their machine, the "not reproduced" table, what is not built, and the lost-timer story.
- Review (read-only subagent): nothing blocking. Fixed: shorter script pauses and longer anchor sleeps (a slow seed could have left nothing in flight), `chaos.yml` seed inputs passed through `env:` and validated as numbers, summary grep cannot fail the step, README and interview notes say the 10,000-workflow exit was measured by runs, aliasing of the cached history lists documented. Not done: I5 in the real-process run, a worker freeze in the script.
- No dwe-server source changed (the timer-reload mutation was restored).

## 2027-01-01 — S4 stopped at S4.1: the 10,000-workflow run would take about 20 minutes, and the cause is the mid-run sampler

Machine for every number here: Apple M4, 10 cores, 16 GB, macOS (Darwin 24.5), Java 21, PostgreSQL 16 container; one JVM, `./gradlew :dwe-sim:sim --args="--seed 1 --workflows N --servers 2 --shards 3 --faults all"`.

- **Step 0:** `./gradlew clean test` after the S3 review fixes: 628 tests, 0 failed, 1 skipped (`PlantSweep`), 10 m 29 s. Per module: dwe-common 88, dwe-server 270, dwe-sdk 84, dwe-examples 23, dwe-sim 163 (1 skipped). `git status -sb` says `main...origin/main [ahead 27]`: origin/main is `32a45a3` (the timer-rescan review fixes); handsoff.md had said "pushed up to 9b448ff" and is corrected.
- **Cost per workflow is not flat, all faults on, seed 1:** 503 runs 15.4 s = 30.7 ms/run; 1,008 runs 35.4 s = 35.1 ms; 2,014 runs 89.3 s = **44.3 ms/run**, 0 violations, injected {CLOCK_SKEW 514, COMMIT_EXC 642, DUP_TASK 26, OWNER_DROP 584, PARTITION 1573, STALE_CONTEXT 548, WORKER_KILL 546}, observed {timer_fired_early_by_skew 54}.
- **Where the time goes:** the per-step profile (`--profile true`, step counts and ms per run are flat: FIRE about 6 ms/run, POLL_WT 5.3, ANSWER_WT 4, POLL_ACT 2.9, ANSWER_ACT 2.4, at 500, 1,000 and 2,000) accounts for 12.9 s, 26.0 s and 52 s of the totals; the unprofiled remainder is 2.5 s, 9.4 s, 37 s: it quadruples when the workflows double. That remainder is `Driver.sampleMidRun` (every 50 steps, `Snapshot.loadRunning` reads the full history of every RUNNING run, then I7 and I3 over it). With sampling switched off (`-Ddwe.sim.sampleEvery=100000000`, measurement only) 2,014 runs take **51.6 s = 25.6 ms/run**, the same cost per run as fault-free at 1,000.
- **Projection for 10,000 (an extrapolation, not a run):** profiled part about 260 s plus the quadratic part about 925 s = about 1,185 s = **about 20 minutes** with sampling as it is (about 6.5 minutes with it off). That is over the 15-minute limit, so the run was not started and nothing was trimmed. No memory problem seen up to 2,000 (default JVM heap).

## 2027-01-01 — STOP S3: reproduction, replay fixtures, CI smoke

No dwe-server, dwe-sdk or dwe-common source changed (diff is empty for all three). Suite: `./gradlew clean test` 626 tests, 0 failed, 1 skipped (`PlantSweep`, off unless `PLANT_SWEEP` is set), **10 m 29 s** against 10 m 05 s at S2c: +24 s in a noisy total; the smoke run alone is about 43 s of that. CI limit is 30 min on slower Linux runners: if they are 2x slower the suite is about 21 min, margin about 9 min; not measured on CI.

- **Step 0 (commit 2ba90ff):** `Main` and `plant.py` reject bad arguments (`--servers 2 3` is an error, not 2x1). S1 timings re-measured on the real shapes (correction note in the S1 entry). Skew limits written in 05-testing.md.
- **S3.1:** the planted `stale-attempt-accepted` is now a test-scope proxy (`StaleAttemptAcceptedPlant`) around `ActivityService`, given to the sim through `SimCluster.Options.withBeanWrapper`. Production cannot read a switch because there is none: `PlantedBugIsTestOnlyTest` scans the four production modules' sources and build files for the sim, the hook and the plant. Failure rate (`PlantSweep`, 2x3, COMMIT_EXC+DUP_TASK, 10 workflows): 26 of seeds 1-100 fail (23 of 100 with no faults); at 100 workflows 28 of 30 (29 of 30 without faults). Pinned seed 5 (seed 1 also fails; 5 is not the first tried). Tests: the seed fails twice with the same violation text, fingerprint and trace hash; without the plant it passes; `Main.run` prints FAILED and a `reproduce:` line with seed, workflows, servers, shards and faults, and running that printed line fails the same way. Each broken once: no-op plant, faults dropped from the line, a production file mentioning the sim: all red.
- **S3.2:** fixtures recorded from the real engine (`./gradlew :dwe-sim:recordHistories`, by hand, never in the test run): order happy path, activity retry then success, sleep, markers, activity failure. Location: the recorder is in dwe-sim test sources (it needs the engine), dwe-sim gained `testImplementation(project(":dwe-examples"))`; `ReplayCompatibilityTest` and the fixtures are in dwe-examples (it sees the workflow classes and the SDK, needs no Docker). Swapping `charge`/`reserve` in `OrderWorkflowImpl` fails `order-happy-path.json` with the NonDeterminismException naming both activities; restored. `RecordingIsDeterministicTest` re-records and compares with the committed files (it caught two stale `what` lines). Retries are not events: the retry and failure fixtures carry only the final outcome, because attempts live in the activity row. A `markers` case was added to `ScenarioWorkflowImpl`.
- **S3.3:** `SmokeRunTest`: seeds 7, 11, 13 all faults, 17 without OWNER_DROP/STALE_CONTEXT/CLOCK_SKEW, 19 without OWNER_DROP/STALE_CONTEXT; 300 workflows, 2x3, ~8.5 s each. **Finding:** `timer-rescan-disabled` is masked by CLOCK_SKEW as well as by the takeover faults (seeds 17-19 x 300: caught with COMMIT_EXC alone, +DUP_TASK, +PARTITION+WORKER_KILL; NOT caught with COMMIT_EXC+CLOCK_SKEW); seed 17 was set up to have none of them and catches it at 300 workflows.
- **Not done as the plan said:** only one planted bug can be a regression seed in the test run. The other plants patch server source (`plant.py`) and stay in the manual matrix.
- Review (read-only subagent): no invariant touched; fixed: re-record determinism test, smoke asserts completed > 0 and every enabled fault injected, reverse-direction build check. Not fixed: the isolation scan is a keyword scan, it would not see an indirect switch such as a system property (nothing in production reads one).
- Flake: one run of the new `PlantedBug*` tests hit `Could not connect to Ryuk` (Docker, 3 tests); the next run was green, not investigated further.

## 2027-01-01 — STOP S2c: clock skew, ADR-030 and the event-time clamp, graphify-out untracked

- **Step 0:** `graphify-out/` removed from the index and gitignored (ADR-032); CLAUDE.md §2/§7 and README no longer say to commit it. (CLAUDE.md §7 said not to gitignore it without an ADR; ADR-032 is that ADR.)
- **Skew fault** (`CLOCK_SKEW`): one server's wall clock jumps by -5..+5 s (seed), then another server restarts so its shards move: a run written under one clock is written under another. Proof it fired: `ClockSkewTest.theSkewFaultJumpsClocksAndAShardMovesUnderARunThatWasWritten` (trace has both directions and the move; a run has committed writes under two range ids of one shard).
- **Red first, unmodified engine:** `aRunThatMovesToAServerFiveSecondsBehindKeepsItsEventTimesMonotonic` (2 servers, one 5 s behind): I6 `event 4 at 00:00:05 is before event 3 at 00:00:10`. Seeded: `--faults CLOCK_SKEW --seeds 1-10 --servers 2 --shards 3` failed 10 of 10 seeds, 100 I6 lines shown; seed 1 (6 workflows): `wf-1 event 7 at 00:03:55.299 is before event 6 at 00:03:57.299`, trace `T 15 FAULT_CLOCK_SKEW server 0 clock -2s; server 1 restarted, its shards [2] moved`. It also failed on 1x1 (a backwards step on one server, no move). No committed failing test: the red tests were committed with the fix.
- **ADR-030** written before the fix (rejected: I6 only with synchronised clocks; the clamp does not stop a skewed clock firing a timer early; one fast clock pulls later event times forward).
- **Fix** (dwe-server, no new write, no new condition, no fence change): `ExecutionState.lastEventTime` read by the same `loadExecution` as `next_event_id`; event time = `max(clock, lastEventTime)` on all 7 appending paths (`startWorkflowTask`, `completeWorkflowTask`, `recordFailure`, `fireUserTimer`, `ActivityService.complete`, `endAttempt`, `fireScheduleToStart`); `start` needs none (a new run). `CommandApplier.apply` takes event time and `now` separately, timers stay on the raw clock. One test per path in `EventTimeClampTest` (11 tests, seven red before the fix). The sim found one path the unit tests did not: `ActivityTaskStarted` carries the row's `started_at`, so an activity started on a fast server and ended on a slow one wrote Completed before Started; fixed with `later(startedAt, eventTime)` and two tests.
- **Mutations:** clamp removed (`ExecutionState.eventTime` returns the wall clock): seven `EventTimeClampTest` tests and two `ClockSkewTest` tests red. `later()` removed: the two fast-start/slow-end tests red. Plant `event-time-clamp-removed` (I6, `--faults CLOCK_SKEW`): caught by seed 1 on 1x1, 2x3 and 3x4.
- **O1 stays exact with skew on**, no loosening. What it took, in the sim only: handle deadlines are the polling server's clock plus the timeout (as in the timer row); `advance` measures room on the latest clock of any server; skews are limited to +-5 s with a 5 s spread cap (under the 10 s timeouts) and a forward jump that would pass a held task's deadline is turned backwards. Seeds 1-10 x 100 on the three real shapes: 0 failed, I6 to O1 all on.
- **`timerFiredEarlyBySkewIsObservedNotAsserted`:** the run records, per user timer, real time and delay at creation, and reports a timer that fired before its delay had passed in real time (`timer_fired_early_by_skew`, trace `OBSERVED`, `Verdict.observed`, Main total). It is approximate (it looks at the timer row disappearing, not the TimerFired event) and never a violation.
- **Review items from S2b:** a WORKER_KILL or OWNER_DROP that took nothing away is now `FAULT_NA` and not counted (test red first: 54 kills and 34 drops in 5 seeds had dropped nothing); `failureComesFromTheExhaustedActivity` now also checks the activity that actually failed last before the workflow's failure (test red first).
- **All faults including skew, 30 seeds x 100 workflows, real shapes** (`--servers S --shards H`, explicit): 1x1: 0 failed, 3015 runs, injected {CLOCK_SKEW 882, COMMIT_EXC 908, DUP_TASK 385, OWNER_DROP 884, PARTITION 2089, STALE_CONTEXT 938, WORKER_KILL 725}, observed early timers 49. 2x3: 0 failed, 3011 runs, {969, 1020, 394, 945, 2501, 916, 815}, early 57. 3x4: 0 failed, 3004 runs, {1105, 1375, 350, 1146, 3116, 1408, 1000}, early 45. No kind at zero, no violations, no run that did not quiesce. Seed 7, 3x4, all faults, run twice: identical fingerprint `891d3c94f2eb...c6a5e` and trace hash `0557a72104...cf6aea9`.
- **Review** (read-only subagent): no findings on stamping coverage, the same-read guarantee, or raw-clock timers. Fixed: orphaned javadoc, skew-limit test widened to three shapes. Open, low: the early-timer count can include a timer that was discarded rather than fired; `timerFiredEarly...` and the kill/drop NA test depend on the seed stream.
- **Planted matrix** (2x3, seeds 1-10 x 100, `--faults all` unless noted): late-answer-applied seed 2 (SIM); timer-fired-without-start I3 seed 1; workflow-task-row-skipped I4; running-index-dropped I7; activity-row-skipped O1; attempt-folded-into-key I2; stale-attempt-accepted O1/STALE (all seed 1); timer-rescan-disabled (COMMIT_EXC) I1; fence-compare-removed (STALE_CONTEXT) I5; event-time-clamp-removed (CLOCK_SKEW) I6 seed 1. `attempt-check-removed` NOT caught (known, masked by the row compare-and-set). The plant `timer-fired-without-start` needed its pattern renamed (`now` became `at`).
- **Suite:** `./gradlew clean test` 603 tests, 0 failures, 0 skipped (common 88, server 270, sdk 84, examples 17, sim 144), 10 m 05 s. The first clean run failed on `AppendEventsTest.readHistoryReturnsEveryEventInOrderAndLoadExecutionReturnsTheRow` (the record it compares now carries `lastEventTime`); fixed, second run green.
- **Existing tests edited:** `AppendEventsTest.readHistory...` (now expects `lastEventTime` equal to the last event's time; loses nothing); `OutcomeAttemptsTest` (one test added, none changed); `FaultInjectionTest` (one test added); `ClockSkewTest` is new. Plant `timer-fired-without-start` edited (pattern only).

## 2026-12-31 — STOP S2b: O1 exact under faults, faults 3-6, I5 plant (dwe-sim only; dwe-server unchanged)

- **O1 under faults is exact, not a bound.** The fault layer records every activity attempt a fault costs (`Faults.recordLostAttempt`, keyed by run id); `Expected.underLosses` replays the plan skipping them. A workflow that fails where the plan completes is allowed only if an activity used its full attempts, the failure comes from it, and later activities were never scheduled. Workflow-task faults change nothing. `activity-row-skipped` still caught at seed 1 with COMMIT_EXC,DUP_TASK.
- **Faults 3-6** (one commit each): worker kill at five crash points; partitioned worker (worker-to-server only; server-to-database partition not built); owner dropped between two requests or between a commit and its in-memory effects (survivor rebuilds queues, heap, rescan checked); stale context after takeover (old owner's captured context writes after the new owner committed; must be fenced).
- **Findings in the harness, not the engine** (no write path touched): lost attempts must be keyed by run id (a restarted workflow id reuses event ids); a stale-context injection that found no taker left an expired lease, so a later takeover fenced a live server mid-poll; `ownerOf` now takes the highest range id among servers that still list a shard; a fenced request is logged and retried only after a takeover was injected. Shard left without an owner and two RUNNING rows (under the I7 plant) are now reported as violations instead of crashing the run.
- **Per-fault runs**, seeds 1-10 x 100 workflows, all 0 failed. **Correction (2027-01-01):** some of the shape loops run in S2b were mistyped in zsh (`set -- $sh` does not split), so `--servers 2 3` ran 2 servers x 1 shard and `--servers 3 4` ran 3 x 1; the numbers originally listed here for 2x3 and 3x4, and the all-faults 30-seed runs for 1x1/3x4, are not evidence for those shapes. Re-run on the real shapes in S2c (1x1 / 2x3 / 3x4): WORKER_KILL 1052/1081/1122; PARTITION 3734/4794/5316; OWNER_DROP 1628/1771/2008; STALE_CONTEXT 1647/1804/2369; all 0 failed. The all-faults 30-seed run on the real shapes is in the S2c entry.
- **All faults on, 30 seeds x 100 workflows** (run before the last review fixes, then 10 seeds re-run after): 1x1: 0 failed, 3017 runs, {COMMIT_EXC 1082, DUP_TASK 402, OWNER_DROP 1016, PARTITION 2507, STALE_CONTEXT 972, WORKER_KILL 889}. 2x3: 0 failed, 3007 runs, {1261, 411, 1265, 2967, 1100, 1042}. 3x4: 0 failed, 3002 runs, {2572, 399, 2670, 6296, 2359, 1767}. No kind had zero injections. No violations; all runs quiescent. After the review fixes 10 seeds per shape: 0 failed. Seed 7, 3x4, all faults, run twice: identical fingerprint `ad6f924a...84893b3` and trace hash `5896c30f...3ccafe`.
- **Planted matrix** (2x3, seeds 1-10 x 100): fence-compare-removed (new, `--faults STALE_CONTEXT`) caught seed 1 by I5 (under all faults caught seed 1 by I1/SIM, I5 not first); late-answer-applied seed 1 (SIM); timer-fired-without-start I3; workflow-task-row-skipped I4; running-index-dropped I7; activity-row-skipped O1; attempt-folded-into-key I2; stale-attempt-accepted O1/STALE, all seed 1. `attempt-check-removed` NOT caught (known, masked by the row compare-and-set). `timer-rescan-disabled` is caught with COMMIT_EXC alone or with DUP_TASK / WORKER_KILL / PARTITION, and **not caught** when OWNER_DROP or STALE_CONTEXT is on: both reload timers from rows on takeover and heal the lost heap entry.
- **Review** (read-only subagent): swallow of FencedException narrowed to after a takeover; injection write tolerates another armed fault; `disarm` clears the drop arm. Unfixed, low: a recorded OWNER_DROP/WORKER_KILL can have dropped nothing; `failureComesFromTheExhaustedActivity` checks only the last planned activity.
- **Suite:** `./gradlew clean test`: 584 tests, 0 failures, 0 skipped (common 88, server 259, sdk 84, examples 17, sim 136), 7 m 55 s.
- Existing tests edited: `OutcomeAttemptsTest` (loose under-fault bound replaced by exact-model tests), `FaultsTest` (rewritten for lost attempts by run id). Not started: clock skew, ADR-030, clamp (S2c).

## 2026-12-31 — STOP TIMER-FIX: periodic timer rescan (ADR-031) for the commit-then-exception finding

**How it was found.** S2b fault 2 (`COMMIT_EXC`: a store write commits, then the call throws, as a lost ack). Seed 1, 20 workflows, 2x3: 12 of 20 runs never finished, the run never quiesced. The directed test `aCommitFollowedByAnExceptionLosesNothing` failed at k=1.
**Symptom.** A workflow task (or activity) is started and its response lost; the run hangs forever: history has `WorkflowTaskStarted`, `timer_tasks` holds its timeout row, the in-memory heap is empty, nothing fires it.
**Cause.** `timers.schedule` runs only after the store call returns normally (11 sites in `WorkflowService.push`/`ActivityService.push`); the heap is rebuilt only in `ShardManager.adopt`. Outbox rows had a recovery (`TransferScanner`, ADR-026); timer rows had none. The audit of every other post-store in-memory effect (matching queues, task-id allocator, shard context, release) found none without recovery; table in ADR-031.
**Fix (ADR-031).** `TimerRescanner`: per owned shard, a bounded read (`dwe.timer.rescan-batch` 500) of timer rows overdue by `dwe.timer.rescan-grace` (2 s) by the injected clock, keyset cursor on `(fire_at, task_id)` over `ix_timer_fire`, handed to `TimerProcessor.scheduleIfAbsent`; own thread every `dwe.timer.rescan-interval` (1 s) only when `dwe.shard.background`; the sim sets grace 0 and calls it from the SCAN step. A pure read: no write path, fence or conditional write changed. Worst extra delay of a timer is `grace + interval` = 3 s with defaults plus one retry delay plus one cycle per full batch of backlog (bounds from configuration; query time not measured: TBD). Rejected: scheduling from committed rows after a failed call (cannot know whether the commit applied; 11 sites; only same-process failures).
**Evidence.** Red first: 6 of 10 new server tests failed against the skeleton; mutants (no cursor, real clock, owned-set ignored) each turn the matching tests red; `DoubleFireTest` (six timer kinds, sequential and two threads) shows a second firing changes nothing, and with the consumed-row check removed USER and WORKFLOW_TASK_RETRY double-fire visibly. Rescan off turns the directed test red at k=1 again. Seeded repro (`--seeds 1-1 --workflows 20 --servers 2 --shards 3 --faults COMMIT_EXC`): ok, quiescent. 30 seeds x 100 workflows with `COMMIT_EXC,DUP_TASK`: 1x1, 2x3, 3x4: 0 failed, all quiescent (3011, 3019, 3013 runs). Plant `timer-rescan-disabled` (`python3 dwe-sim/tools/plant.py timer-rescan-disabled --seeds 1-40 --workflows 20 --servers 2 --shards 3 --faults COMMIT_EXC`): caught by seed 1 (I1 "still RUNNING at quiescence", O1); 40 of 40 seeds fail.
**Two sim changes the matrix forced (not engine bugs).** (1) O1 under faults: a lost response costs an attempt and shifts the per-attempt script, so for a workflow a commit-then-exception landed on (`Faults.hitWorkflows`) O1 is a lower bound in one direction only: more attempts than planned and a failure where the plan completes are allowed; fewer attempts, a wrong result, a plan that fails but completes, a run left open stay violations; fault-free runs are exact. Known looseness (reviewer): a hit workflow's failure reason is not checked, and `cutShort` silences "no ActivityTaskStarted" for failed hit workflows, so `activity-row-skipped` could be masked on those workflows only. (2) `Driver.duplicateStart` did not handle a commit-then-exception (6 of 90 seeds before the fix, same signature: `duplicate start threw` plus "run exists but is not in the plan"); now treated like START.
**Review (subagent, read-only)** found no Critical. Fixed: Important 1 (`known` was a set; a finished handler could forget the key of a reloaded entry, and a failed one could add a second entry) now a map compared by identity; Important 2 (one failing shard stopped the pass) per-shard catch; sentinel floor `Instant.EPOCH`; rescanner thread catches `Throwable`. Not changed: O1 tightening above, cursor comment reworded.
**Full suite (one `./gradlew clean test`, after the review fixes):** 560 tests, 0 failed, 0 skipped (common 88, server 259, sdk 84, examples 17, sim 112), 6 m 50 s. Seeded repro and plant re-run on the final code.
**Also:** `TimerService.fire` is public (sim seam), `Main --trace true` prints the full trace, the O1 FAILED message includes the failure.
**Existing tests edited:** none changed to pass; `FaultInjectionTest`: the `@Disabled` on `aCommitFollowedByAnExceptionLosesNothing` removed and `driveToTheEnd` also calls the rescan (it can no longer pass by timing alone: it needs the rescan). Trace hash of every seed changed (the SCAN line now ends `timers=n`); no test pins a hash, fingerprints are unchanged.
**Not done (unchanged):** faults 3-6 (WORKER_KILL, PARTITION, OWNER_DROP, STALE_CONTEXT), the I5 plant, the S2b 30-seed all-faults run, S2b matrix, plan "S2b as built"; S2c (clock skew, ADR-030 clamp). Commits after `9b448ff` are not pushed.

## 2026-12-30 — Phase 4 checkpoint S2b (stopped early): I4 per activity, ADR-018 note, I5, fault 1, and an engine finding on fault 2

Built (dwe-sim, plus one engine modifier: `HistoryStore` is no longer `final`, so the sim can decorate it; no logic changed):
- **I4** matches an activity timer to its activity by `timer_tasks.started_event_id` (for activity timers it holds the activity's scheduled event id; `attempt` is the attempt the timer concerns, next attempt for a retry timer). `TimerRow` gained both. Red first with two open activities and a timer for one; two existing I4 lines edited (`timer(3)`, `timer(2)` now say which activity: `timer(3, 5)`, `timer(2, 5)`) and the helper's shape; the edited test fails under a "no timer ever covers" mutation for its original reason.
- **ADR-018 note**: an answer past its deadline and before the timer fires is accepted; why safe; what workers must not assume.
- **I5** (`Invariants.fencingSound`) over `WriteLog`, fed by `SimDataSource` only when a connection's `commit()` succeeds and by `RecordingHistoryStore` (which announces the writer's range id). A rolled-back write never appears (test; mutation "log at begin" turns it red).
- **Fault framework** (`Faults`, `InjectedFault`, `Options.withFaults`, `Main --faults`) and **fault 1, duplicated task** (an unstarted outbox row is armed, redelivered after its first start; 22-31 per seed over seeds 1-6 x 100 workflows, 2x3, 0 violations; engine mutation "a started task can be started again" turns `aDuplicatedTaskIsStartedOnce` and the driver test red).

**Engine finding (fault 2, commit then exception): STOPPED, nothing changed in a write path.** When a store write commits and then `commit()` throws (a lost ack), the timer rows written in that transaction are never put in the in-memory timer heap: `timers.schedule` runs only after `history.append/change` returns, and the heap is rebuilt only when a shard is adopted. Outbox rows survive (the scan requeues them); timer rows do not. Directed repro (`aCommitFollowedByAnExceptionLosesNothing`, now `@Disabled`, fails at k=1): the workflow-task poll commits `WorkflowTaskStarted` and a `WORKFLOW_TASK_TIMEOUT` row (task 16777217, kind 4, started_event_id 2), the poll throws, history has the Started event, `timer_tasks` has the row, the heap is `[]`, the outbox is empty, and 60 virtual seconds later `runDue` handles 0; the run stays RUNNING. I4 does not flag it (the row exists), I1 and O1 do at quiescence.
Seeded repro: `./gradlew :dwe-sim:sim --args="--seeds 1-1 --workflows 20 --servers 2 --shards 3 --faults COMMIT_EXC"` fails seed 1: 25 faults fired, 14 surfaced (POLL_WT 8, POLL_ACT 6: exactly the two calls that return a response and write a timer), 20 runs, 6 completed, 2 failed, 12 stuck, never quiescent (13,000 steps, cap). Trace head: `14 FAULT_ARMED COMMIT_EXC`, `15 FIRE`, `16 FAULT_SURFACED POLL_WT DatabaseException: append failed`, `17 FAULT_COMMIT_EXC exception after the commit of append wf-2`, later wf-8 and wf-15 starts committed then threw (these recover: the outbox row is requeued by the scan).
Faults 3-6, the I5 plant (needs fault 6), the 30-seed fault run, the review, the matrix and the full suite were not done.

## 2026-12-30 — Phase 4 checkpoint S2a: O1 attempts, late and duplicate answers, mid-run I4, a rare planted bug, I2

Built (all in `dwe-sim`; no engine code changed: `git diff c52ec72 HEAD -- dwe-server dwe-common dwe-sdk` is empty; no existing test edited):
- **O1 counts attempts.** `Expected` carries per-activity attempts (first OK-or-DUPLICATE attempt, else maxAttempts; nothing after the failing step). History records one `ActivityTaskStarted` per activity, appended with the outcome, carrying the attempt that ended it; retries append nothing. So history can show the attempt number, not a count of Started events. Corrupt-data tests red first: extra attempt, missing activity, activity after the failing step, double schedule.
- **What the engine does with an answer past its deadline but before the timer fired: it accepts it.** `ActivityService.requireAttempt` checks state and attempt, never the clock, and the completion cancels the timeout timer. After the timer fires the same answer is refused (`StaleTaskException`), also when the next attempt is already STARTED. Pinned by `AnswerAfterDeadlineTest`; not changed.
- **LATE and DUPLICATE behaviours** planned from the seed. LATE answers only after the deadline and after the engine row moved on; 60% of them wait until the next attempt is in flight (about 36 per 500 workflows, 2x3). DUPLICATE repeats an accepted answer later. An accepted late/duplicate answer is rule `STALE`; any non-stale exception is `SIM`. Held answers are drained after quiescence and must all be refused.
- **I4 and I7 sampled every 50 steps** from one read-only REPEATABLE READ snapshot of the RUNNING runs (`Snapshot.loadRunning`). Needed because at quiescence nothing is RUNNING, so a final-snapshot I4 is vacuous. Red first with a workflow-task row hidden for one step.
- **I2** (`CountingDownstream`, `Invariants.effectOncePerKey`): two keys for one scheduled activity; an effect for a key with no `ActivityTaskScheduled`; a completed activity whose key never reached the downstream. Repeats of one key are redeliveries (about 41-60 per 100 workflows), not violations.

Measured (Apple M4, Java 21, PostgreSQL 16 container, 2 servers x 3 shards, 100 workflows per seed):
- Cost per workflow: 18.5 ms before mid-run sampling (seeds 1-5, one run), 20.0 ms with sampling every 50 steps (same seeds, one run; a 30-seed run gave 18.6), 24.1 ms sampling every 10 steps. Differences of 1-2 ms are within run-to-run noise; I did not repeat them.
- Fault-free: seeds 1-30 x 100 workflows, 3,013 runs, 0 violations (I4 included, so no checker-or-engine question arose).
- **Rare planted bug** `stale-attempt-accepted` (completion trusts the row's current attempt: `requireAttempt` no longer compares it, and `complete` closes the row's attempt instead of the token's). Removing only the `requireAttempt` check (`attempt-check-removed`) is **not caught** in 10 seeds: the row update `WHERE state = ? AND attempt = ?` still refuses it (defence in depth). At 100 workflows per seed the two-layer bug fails seed 1 (and most seeds). Tuned workflows per seed, engine untouched: 10 workflows, seeds 1-100, **23 of 100 seeds fail, first failing seed 1** (seeds 1,8,11,17,19,27,36,40,42,43,46,47,52,55,57,59,60,63,69,74,75,87,92); 5 workflows: 24 of 100 (first 4). Seed 1, 10 workflows, run twice in two separate JVMs and containers: identical fingerprint `d728ce6b06a47e2a62833d631002df1e6187eb5252747596c027869b2f3c9604`, identical trace hash `86c7679824b126d9c5d3989b51869dbbf3adc0c0a6e12b582f285c1fa72093c7`, identical violations (2 STALE, 3 O1); only the timing line differed.
- Planted matrix (seeds 1-10, 100 workflows, one checker at a time): workflow-task-row-skipped I4 / I1 / O1 seed 1; activity-row-skipped O1 seed 1, **I4 not caught**; timer-fired-without-start I3 seed 1; running-index-dropped I7 seed 1; late-answer-applied I3 seed 3, STALE rule not caught (a SIM finding at seed 5 instead); stale-attempt-accepted STALE and O1 seed 1; attempt-folded-into-key I2 seed 1; attempt-check-removed STALE not caught (masked, see above).
- Full suite: **509 tests, 0 failed** (common 88, server 244, sdk 84, examples 17, sim 76), 7 m 1 s, one run. **An earlier full run failed**: 183 server tests errored with `Could not connect to Ryuk at localhost:65111` (Testcontainers reaper unreachable, an environment fault; the sim module then did not run). `:dwe-server:test` alone then passed (exit 0, 1 m 47 s) and the full run was repeated green. I did not find why Ryuk was unreachable; it happened once in this session, after the plant matrix had run many short JVMs.

Review (subagent, read-only): no Critical or Important findings. Minor, not fixed: I4's timer check accepts any activity timer of the run for any open activity (can miss, never false-positive; fixing it needs a `startedEventId` on `TimerRow`, which edits existing I4 tests); `Expected.completed(String)`/`failed()` carry an empty activity list (a trap if used for runs with activities); `plant.py` can race a child Gradle on SIGTERM. Two assumptions were written as comments.

Next: S2b (faults, I5, I6 red under clock skew, then ADR-030 and the clamp) only after review.

## 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs

Built:
- **No wall-clock dependence** (ADR-028 amendment, `81acaf6`): `Ticker` (virtual nanos) in `ShardManager`, lease TTL 3650d and takeover only through `SimCluster.expireLease`, scan age 0 with `created_at <= now() - age`, empty polls return at once.
  `RealTimeIndependenceTest`: two servers, one seed, one run with real pauses of 2.5 s and 31 s; same fingerprint and trace. Red first on two counts (scan 3 vs 0, an unforced takeover); mutating `ShardManager` back to `System::nanoTime` turns it red.
- **Driver** (`Driver`, `Plan`, `SimWorkflowImpl`, `SimCluster.reset/settle`, `Main`, `./gradlew :dwe-sim:sim`): poll and answer are separate seeded steps; tasks stay in flight; clock advances never push an answerable activity past its deadline;
  about 12% slow workflow-task workers answer after the timeout. One cluster is reused across seeds (`DriverSeedTest`: a reset cluster behaves like a fresh one; same seed gives the same fingerprint and trace).
- **Checkers** (`dev.dwe.sim.check`): I1, I3, I4 (a transfer row or an acting timer; a scheduled event alone does not count), I6, I7, and outcome check O1 against the seeded plan. 31 corrupt-data tests; each rule mutated once and seen red.
- `dwe-sim/tools/plant.py` plants an engine bug for the length of a seed search and restores it.
- Review of `f6ddf58..d6efbba` (subagent, read-only): no Critical. Fixed: I4 ignored the workflow-task retry timer (false positive once I4 is sampled mid-run), I3 did not flag a double close, the driver counted any exception as a "rejection",
  I1 did not compare state with the terminal kind, O1 ignored unplanned runs, `plant.py` could report a crash as a miss and was not signal-safe, a committed `.pyc`. Each fix has a test that was red first.
  Not fixed: I4 is only checked on the final snapshot (S2); `OwnerDirectory` still reads real nanos (never reached by the sim).

Measured (Apple M4, Java 21, PostgreSQL 16 container; engine in process, real SQL):
- Cost per workflow, final driver: 1,000 workflows x 3 seeds, 2 servers x 3 shards: 18.4 s, 17.6 s, 17.5 s = **17.6 ms per run** (about 21 steps per run). 100-workflow runs, 20 seeds per shape: 16.7 ms (1x1), 17.3 ms (2x3), 17.1 ms (3x4).
  **Correction (2027-01-01, S3):** the per-shape figures on the line above (16.7 / 17.3 / 17.1 ms) came from shell loops whose shape arguments were mistyped (word splitting: `--servers 2 3` ran 2 servers x 1 shard, so the 2x3 and 3x4 figures were not for those shapes; 1x1 was the one correct by luck). Measured again on the real shapes, explicit `--servers S --shards H`, 20 seeds x 100 workflows, fault-free, with the driver as it is now (S2c): **1x1 19.0 ms/run (19.9 steps/run), 2x3 19.6 ms (22.7), 3x4 20.1 ms (25.0)**, 0 failures in 60 seeds; 1,000 workflows x 3 seeds on 2x3: 29.1 s, 25.5 s, 24.9 s = **26.2 ms/run**, 22.3 steps/run (the driver does more per step than at S1: faults, observation). The fault-free 60-seed claim two lines down is re-established by the same run. An audit of the other entries found no other per-shape figure from those loops (S2b entries carry their own correction).
  The plan's estimate was 17 ms; the first driver version measured 43 ms because 78% of workflow-task answers were refused as stale (driver churn, not engine cost).
  Extrapolating linearly, 10,000 workflows is about 3 minutes plus checkers; not yet run.
- Fault-free, 60 seeds x 100 workflows (20 per shape): 0 violations, all quiescent. Also 3 seeds x 1,000.
- Full `./gradlew clean test`: common 88, server 244, sdk 84, examples 17, sim 54 = 487 tests, 0 failures, 6 m 44 s, one run.

Planted bugs, shape 2 servers x 3 shards, 100 workflows, seeds 1-60, one checker enabled at a time (`dwe-sim/tools/plant.py <plant> --rules <checker>`; the first failing seed is 1 wherever it is caught, because each plant breaks every run):
| plant | I1 | I3 | I4 | I6 | I7 | O1 |
|---|---|---|---|---|---|---|
| `workflow-task-row-skipped` (no outbox row for a WorkflowTaskScheduled) | seed 1 | | seed 1 | | | seed 1 |
| `activity-row-skipped` (no outbox row for an ActivityTaskScheduled) | **not caught** | | **not caught** | | | seed 1 |
| `timer-fired-without-start` | | seed 1 | | | | |
| `running-index-dropped` (nothing refuses a second RUNNING run) | | | | | seed 1 | |
| `late-answer-applied` (stale workflow-task answers applied) | not caught | seed 1 | | seed 1 | | not caught |
- `late-answer-applied` is also caught by the driver itself (`SIM`: the engine threw something other than a stale refusal) at seed 1. I1's double-terminal form is shown only by its corrupt-data test: no plant reached it.
- **I4 cannot see a lost activity outbox row** because every scheduled activity also has a schedule-to-start timer; the run then ends FAILED after a virtual day. Only O1 sees it. That is the case the outcome check was added for.
- I6 was not planted on purpose: it is expected to fail on the unmodified engine under clock skew (S2).

Broken / in flight:
- Existing tests edited: none. A real engine change: `loadTransferTasksOlderThan` compares `<=` instead of `<` (no effect at the 2 s default beyond an exact microsecond tie).
- Planted-bug seeds are recorded here, not yet regression tests; S3 turns them into test-only switches. The plants edit engine source for the duration of a run, never concurrently with another Gradle run.
- Two-server clusters are exercised only in the fault-free shapes and the pause test; no failover in the sim until S2.

Next:
- Your review of S1. Then S2: faults, I2 and I5 recorders, I6 shown red under clock skew, then ADR-030 and the clamp.

---

## 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint

Built:
- Plan updated and approved with changes (`7d5ac29`): poll and answer are separate seeded steps, tasks stay in flight; I4 counts only a transfer row or an acting timer row, planted on the workflow-task transfer row; outcome check O1 against a seeded plan, planted on a skipped activity transfer row; D3 wording; D2 clamp in S2 after I6 is shown red (ADR-030 will say the clamp does not stop a skewed clock firing a timer early).
- Engine seams, no behaviour change at defaults (ADR-028): `IdSource` (run ids, owner id), `dwe.shard.background` (default true; false = no renewer, acquirer or dispatcher thread, first acquire pass still runs), `Clock` and `IdSource` beans `@ConditionalOnMissingBean`, `Event.terminalTypes()` / `Event.isTerminal` (the one list of closing events: Completed, Failed, TimedOut, Terminated, ContinuedAsNew).
- `dwe-sim`: `SimCluster` (real server contexts, no web server, no background threads, one real Postgres reset per run), `VirtualClock`, `SeededIds`, `Fingerprint` (SHA-256 of every history row: shard, workflow, run, event id, type, time, payload).
- ADR-028 (what a seed reproduces, the "not reproduced" list) and ADR-029 (effect once per key; `04-phases.md` exit 1 reworded).

Tests, each seen red first:
- `ServerSeamsTest` x2 + `BackgroundDefaultTest` control (red on the old code: owner id random; threads started). Mutation: removing the `background` early return turns the thread test red.
- `TerminalEventsTest` (every `Event` subtype classified; red until `Event.terminalTypes()` existed).
- `SeedReproducesTest` x4: same seed twice gives one fingerprint; seed 43 differs from 42; a real-clock jitter plant and random-id plant each change the fingerprint. The same-seed test passed on first run, so it was mutation-checked: `UUID.randomUUID()` put back in `WorkflowService.start` turned it red on the fingerprint assertion, restored green.

Measured:
- Full `./gradlew clean test` (Apple M4): common 88, server 244, sdk 84, examples 17, sim 4 = 437 tests, 0 failures, 5 m 48 s, one run. Not a repeat-run result.
- The first full run had one failure: `ServerSeamsTest` scanned every thread in the JVM and saw `lease-renewer` threads of other cached test contexts. A bug in my test, not the engine. Fixed by comparing the thread set before and after `start()`; the control uses the same helper. Not retried away: re-run after the fix.

Broken / in flight:
- Existing tests edited: none. (`ServerConfig.clock()` became `@ConditionalOnMissingBean`; `ServiceTest`'s `@Primary` clock still wins.)
- S0 runs one server per cluster only; two-server clusters are not exercised yet (S2). The owner id is not in the fingerprint (never written to history). The fingerprint covers history only, not task or timer rows.
- Per-run cost of a `SimCluster` start (a Spring context) is not measured yet; S1 reuses contexts across workflows.

Next:
- Your review of S0. Then S1: workload and driver (poll and answer separate, tasks in flight), checkers I1, I3, I4, I6, I7 and O1.

---

## 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time

Built:
- Review fixes first, each red before the change. (1) `DweClient` and `Worker` take several seed addresses; topology reads and `startWorkflow` try the
  seeds, then every owner seen so far (`WorkerMain --server=a,b`). (2) `ShardForwarder`: the whole forward ends within `dwe.forward.deadline` (5 s) with
  backoff 100 ms to 1 s; outcomes that prove nothing was processed are retried, ones that may be a commit are not (ADR-024 amendment). `RetryAfterCommitTest`
  shows a repeated start (same request id), workflow-task complete and fail, and activity complete and fail change nothing.
- C1 `TransferScanner` (no ack level, ADR-026): re-queues outbox rows older than 2 s that matching does not hold; `MatchingService` tracks queued and being-started tasks.
- C2 reload timing in `ShardManager.adopt` (`ShardReload`, `shard_reload_ms` in the log, per-phase split); `FailoverAcquisitionTest`.
- C3 `SplitBrainTest` (exit 1): A frozen with SIGSTOP, self-fence off and no renewals, B takes the shards, A thawed and asked to write: 503 `SHARD_LOST`
  from the database fence, nothing appended, A's WARN carries `own range_id=<r>, current range_id=<r+1>`, `shards.owner_id` is B's.
- C4 `FrozenOwnerTest`: a write frozen inside a transaction never lands, the session is ended by `idle_in_transaction_session_timeout` (3 s in the test), and B owns
  the shard by the lease TTL, not the lock; a thawed owner with renewal on relinquishes the shard on its own and logs it.
- C5 `FailoverCompletesWorkflowsTest`: SIGKILL each server in turn (including the worker's first seed) with sleeping, retrying, keyed and plain workflows in flight;
  the survivor finishes all of them, one idempotency key per keyed activity.
- C6 `ShardReloadBenchmark` (exit 2).
- Harness: freeze/thaw, per-server args, deferred start, one value per `--flag`, port probing, close on failed startup.
- Review of the checkpoint diff (a fresh reviewer, read-only) found four things I fixed: stale outbox rows were re-queued by every scan (a stale start now deletes its row,
  fenced), the being-started mark was a flag (now a count), a stalled response body escaped the 5 s bound (the exchange is now bounded), and activity-complete retry was untested.

Measured (a real run of each; MacBook with Apple M4, 10 cores, 16 GB, macOS 15.5; Docker Desktop VM 10 CPUs and 7.75 GiB; PostgreSQL 16.16 in a Testcontainers container;
Java 21.0.10):
- Exit 2, shard reload, 1,000 running executions (400 sleeping, 300 with a workflow task waiting, 200 with an activity waiting, 100 with a retry timer; 500 outbox
  rows and 700 timer rows, not the 500 the plan estimated), 200 reloads per run, run twice in isolation (the first before I added the check that every reload restores all 500 and 700 entries) and once inside the full suite:
  p99 3.0 ms, 3.7 ms, 3.5 ms; p50 0.9 to 1.1 ms; max 5.0 to 7.4 ms; the first (cold) reload 5.0 to 7.4 ms. Target p99 < 500 ms: **MET**. Per phase (mean): outbox load 0.4 to
  0.5 ms, timer load 0.5 to 0.6 ms, rebuild 0.1 ms. Local container, no network: it says nothing about RDS (Phase 6).
- End-to-end failover (SIGKILL to the survivor finishing the workflows) was not measured as a separate number; the tests bound it by the lease TTL (8 s) and assert completion.
  `FailoverCompletesWorkflowsTest` took 13 to 36 s per case, which includes the workflows' own timers and retries.
- Verification: `./gradlew clean test` 429 tests, 0 failures (common 87, server 241, sdk 84, examples 17); then the examples module five times in a row, 5 of 5 green.
- Each new test was broken once and seen red: fence compare removed (split brain), idle timeout above the TTL (frozen write), lost lease ignored (thaw with renewal), timers not
  reloaded (failover; both victims), matching or timers not reloaded (reload tests), scan dedupe, being-started skip and age filter removed (scanner), no backoff / no
  deadline / ambiguous retry (forwarder), request-id lookup, in-flight check and attempt check removed (retry-after-commit).

Broken / in flight:
- A flake, found and root-caused, not retried away: after the review fixes the failover test failed in 3 of 5 runs on "order history is exactly the failure-free one". The captured
  history differed by one `WorkflowTaskTimedOut`: a workflow task in flight on the killed server loses its answer, times out and is redelivered, which is correct. How many orders are
  mid-flight at the kill depends on timing. The test now accepts that one event and nothing else. The same assertion had passed in several earlier cases, so that was luck, not a guarantee.
- Mutation survivors, said plainly: with `ActivityService.requireAttempt` disabled the repeated activity fail is still refused (the row-conditional write in `endAttempt`
  rejects it), so that check is covered by two layers and the test cannot tell them apart.
- The harness picked a port VS Code's helper already listened on (the wildcard bind succeeds on macOS), which looked like a server that never became healthy. That may or may not be
  the cause of the checkpoint A health flake; it is the only explanation found, and no run of the many since has repeated that failure.
- Not done: Kafka (checkpoint D, not started); the forwarder does not bound `directory.ownerOf` (a database read) by the deadline; `DweClient` always tries its own base first, so a dead first seed
  costs a refused connection per call (a hung host would cost the request timeout); the scan query has no LIMIT; exit 3 in its scan form is covered by C1 and C5, not by a broker-kill test.
- Commits after `9b448ff` are not pushed.

Next:
- Your review of checkpoint C; then decide whether to build D (Kafka, ADR-027) or amend exit 3 to its scan form by ADR.

## 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery

Built (commits `eb7ce42`, `0844299`, `13f6c19`, `9852b29`, `ccba255` and the B4 commit):
- Review fixes: the `theFenceIsASharedLock...` probe is `FOR SHARE NOWAIT` again (it was a no-op against a `FOR NO KEY UPDATE` fence;
  shown green before and red after); a new lease's self-fence is timed from before the acquire, not after the shard loaded
  (`aSlowLoadDoesNotPushTheSelfFencePastTheLeaseExpiry`).
- B1: `shards.owner_address` (V3), `acquire` records it, `OwnerDirectory` (live leases only, cached, invalidated on failure).
- B2: `ShardForwarder` (one hop, `X-DWE-Forwarded`, 421 `NOT_SHARD_OWNER`, one re-read and retry, 503 `SHARD_UNAVAILABLE` + `Retry-After`),
  routed by the token's shard for complete/fail, history read by any server. Decided on the local ownership flag. ADR-024. `ForwardingTest` (10, two
  real Spring contexts on one database).
- B3: `GET /internal/topology`; the worker reads it, polls every owner, answers each task to the owner it came from, re-reads on a failed poll, and falls
  back to its seed server when there is no topology; `maxWorkflowTasks` counts across all owners; `DweClient.startWorkflow` retries 503 with one
  request id (chosen by the client when the caller gave none). `TopologyTest` (2), `TopologyPollingTest` (7).
- B4: `E2eHarness` runs N server processes (`-Ddwe.test.servers`, default 1); `TwoServerTest`; `Phase2ExitTest` exits 1 to 6 on two servers
  (exit 7, a server kill, is skipped when there are two servers: that is failover, checkpoint C).

Measured:
- Full suite: common 87, server 218, sdk 81, examples 12; 0 failures, 0 skipped (the two-server exit run skips exit 7 by design).
- `Phase2ExitTest` + `TwoServerTest` with two servers: 5 of 5 consecutive runs green (8 tests, 1 skipped each). The logs show two servers with two shards each.
- Not measured: forwarding latency, throughput.

Broken / in flight:
- A flake in the full server suite, found and fixed: a Spring `ShardManager` started by one test class kept running its background loops and, once its renewal
  failed against the truncated table, re-acquired the freshly bootstrapped shard in a later class (`OwnerDirectoryTest` saw an empty acquire). `DbTest` now stops it
  before resetting. `DbTestIsolationTest` reproduces it (red without the stop). Edited test infrastructure, see the report.
- The e2e start-up health flake from checkpoint A did not recur in these runs (5 + 1 full e2e runs); its cause is still unknown.
- Forwarding and polls use `localhost`/`127.0.0.1` addresses; real addresses (service discovery, TLS) are not designed.
- `dwe.cluster.size` is configuration; a server started with the wrong size splits shards wrongly for one TTL.
- Failover, reload timing, the transfer scan and the split-brain test are checkpoint C and have not been started.

Next:
- Review checkpoint B. Then checkpoint C. Not started.

## 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process

Built (commits `d04e299`, `402be88`, `e88d25e`, `36a75aa` and the A5 commit; plan `2026-12-30-phase-3.md`):
- A1: fence is `FOR KEY SHARE`; acquire takes `SELECT ... FOR UPDATE` after an unlocked pre-check; renew is a plain
  UPDATE with a lock timeout (ADR-023). `RenewNotBlockedByWriteTest` (3 tests) plus the Phase 1 negative controls.
- A2: `LeaseRenewer` (renewal loop and a separate self-fence watchdog, timed from when the last successful renewal was sent),
  `LeasePool` (own 2-connection pool). `LeaseRenewerTest` (8).
- A3: `ShardRouter` (FNV-1a 64, vectors computed in Python), multi-shard `ShardManager`, fair share for one TTL after start,
  shard-count guard (ADR-022). `ShardRouterTest`, `ShardManagerTest` (7).
- A4: relinquish on fence rejection, rejected renewal or self-fence; per-shard drop in matching and timers; fenced timers are dropped,
  not retried; `HistoryStore` refuses a lost shard before taking a connection (ADR-025). `RelinquishTest` (12).
- A5: `RenewUnderLoadTest`; the e2e harness now starts the server with `--dwe.shard.count=4` (override `-Ddwe.test.shard-count`).
- Default renew interval is a third of the lease TTL (it was a fixed 10 s, which would have lapsed an 8 s lease).

Measured (this machine, one Testcontainers Postgres):
- `RenewUnderLoadTest`: 8 writers each holding the fence 200 ms, a renewal every 250 ms. Real fence: 117 renewals in 30 s, none rejected,
  slowest 35 ms on the first run and 9, 6, 25 ms on three more; limit set at 100 ms. Phase 1 fence (control): slowest 199 to 205 ms.
- Full suite: common 87, server 197, sdk 74, examples 11; 0 failures.
- `Phase2ExitTest` and the other e2e tests on four shards: 10 of 11 consecutive full e2e runs green, 1 failed (below).

Broken / in flight:
- One e2e run failed in `startDeployment`: the harness reported "server did not become healthy" after 90 s although the server log shows it
  started and acquired four shards 1 s after launch. Cause not found. I added the last health response to the failure message and made the harness
  kill a server whose start-up failed (before, it was left running). It did not recur in six further runs.
- The mutations that bite for A1 to A4 are recorded in the test commits' history only, not in a table.
- No exit criterion of Phase 3 is met yet; they need checkpoints B and C. Kafka is deferred to optional checkpoint D.
- A standby server in a cluster (cluster size above 1) does not wait for a shard at start-up; a lone server still does.
- `dwe.cluster.size` has no discovery: it is configuration.

Next:
- Review checkpoint A. Then checkpoint B (two servers, routing, owner discovery). Not started.

## 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes

Built `Phase2ExitTest` (7 tests) on the existing `E2eHarness`: the server's bootJar and the workers are OS
processes, Postgres is a container, `CountingDownstream` is in the test process. The harness gained a
restartable server (`killServer`/`restartServer`, same port and database, lease TTL 8 s), extra worker
flags, and a downstream that can hold one call open. `dwe-examples` gained a scenario workflow (one
workflow, behaviour chosen by its input) and its activities; `WorkerMain` registers them and takes
`--broken=true`. Every wait is on history or database state with a timeout. The one time-based wait, for a
killed worker's abandoned long poll to lapse (server poll timeout + 1.5 s), is a precondition.

| Test | Exit | What it asserts | Broken once, it went red because |
|---|---|---|---|
| `exit1` | 1 | `Math.random()` workflow: task fails with `NonDeterminism`, one `WorkflowTaskFailed`, it is the last event, ids dense, history does not grow over further retries, one scheduled activity per completed task, run `RUNNING` | divergence ignored: "timed out waiting for the workflow task to fail more than once" |
| `exit2` | 2 | three downstream calls, one `ActivityTaskStarted(attempt=3)`, `WorkflowExecutionFailed` carries "card declined", state FAILED | retries off: "maximumAttempts is 3 expected 3 but was 1" |
| `exit3` | 3 | worker SIGKILLed after `TimerStarted`, another finishes, fired minus started >= 5 s | timer fires at once: "still sleeping expected 0 but was 1" |
| `exit4` | 4 | attempts 1, 2, 3 at the downstream, one key equal to `(run id, scheduled event id)` | attempt folded into key: three distinct keys |
| `exit5` | 5 | `state` 0 at every sample, delays between failures 1 to 4 about 1, 2, 4 s (each >= 1.5x the last), one `WorkflowTaskFailed`, fixed worker completes | constant backoff: "1.10 s, 0.98 s, 1.08 s" |
| `exit6` | extra | worker SIGKILLed with the call in flight; >= 2 calls, exactly one distinct key | attempt folded into key: two distinct keys |
| `exit7` | extra | server SIGKILLed with kind-3 and kind-0 timer rows pending, restarted; both runs finish, retry ran as attempt 2 | no timer reload at start: both runs hang |

**Five consecutive runs of the whole e2e module** (`cleanTest test`, 11 tests): the first set had `exit1`
fail in 4 of 5 runs (the other ten passed all five). Not retried away. Cause, from the history printed in
a failing run (`...WTFailed, WTCompleted, ATScheduled... WTFailed...`): the workflow branched on
`Math.random()` only, so a replay re-rolled the same branch about half the time, the retry succeeded, the
failure counter reset and a later task failed again as a new series. The engine was right (each series is
recorded once, the history valid); the test assumed a random replay always diverges. Fix: the random value
is also in the activity input (compared by value), so the first replay always diverges. After the fix
`exit1` passed 8 of 8 alone and the full set passed **5 of 5**, no flakes. The detection mutant was re-run
against the new scenario and still goes red.

`completeWorkflowTask`, an event landing between the in-flight check and the append (asked to check, not to
fix): the answer is **dropped**. The append's `next_event_id` condition fails, the server returns 409
`STALE_TASK`, the worker logs a warning and moves on, and the task stays in flight with nothing pending to
pick the event up. Nothing is corrupted or lost: after the 10 s task timeout, a `WorkflowTaskTimedOut`, the
1 s backoff and a redelivery, the successor task (ADR-021) sees the event and the run finishes. The cost is
about 11 s of latency and an extra failure record per occurrence. Pinned by
`EventLandsDuringCompletionTest`, a characterisation test that must be changed deliberately if this is fixed.
The obvious fixes are to re-check and retry the append inside `completeWorkflowTask` while the task is
still in flight (the worker's commands were computed from an older history, so the server would have to
schedule the successor, as it already does when events arrive during a task), or to reject early with a
signal the worker answers by re-polling. Not done.

Not proven here: the schedule-to-start expiry end to end (service level only), and `Workflow.sideEffect` /
markers (SDK tests only).

Verified: `./gradlew clean test`: 331 tests, 0 failures, 0 skipped (common 87, server 159, sdk 74, examples 11).

## 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021)

A fresh reviewer read `5d54641..HEAD` and found eight things. Status of each, red first (a failing test
before the change, for the reason given) and green after:

| # | Finding | Status |
|---|---|---|
| 1 | **Critical.** A completion or timer firing during a failing or in-flight workflow task scheduled a second task; every answer was then stale and the run livelocked. | **Fixed (ADR-021).** Red: a second `WorkflowTaskScheduled` appeared ("expected 2 but was 3") for an event during backoff and one during flight, and the run could not finish. Green: `OnePendingWorkflowTaskTest` (5 tests, through the service API only; two activities in one batch). Mutants "always schedule a successor", "drop the failure-record correction" and "schedule although the run closed" were each killed. |
| 2 | `fireWorkflowTaskTimeout` did not check the timer belonged to the delivery in flight. | **Fixed.** Red: a leftover attempt-1 timer made `wt_failures` 2 ("expected 1 but was 2"). Green: `aLeftoverTimeoutTimerOfAnEarlierDeliveryIsIgnored`. Setup copies the real timer row back in (a cancel that missed), which is raw SQL because no API path can leave one behind. |
| 3 | A retry delivery whose later step threw after commit was requeued and handed out twice, arming a second timeout timer. | **Fixed.** Red: the second poll delivered it again. Green: `aRetryDeliveryWhoseLaterStepFailsAfterCommit...`. Requeue now happens only when the start write threw (workflow and activity polls). A delivery lost after commit is recovered by its persisted timeout timer. |
| 4 | Stale outbox rows are never deleted on the "stale, drop" paths, so they accumulate and reload at shard start. | **Deferred.** Not a correctness bug: a stale row is rejected the same way every time, and ADR-021's pending test makes a leftover workflow row harmless where the review feared it was read as a retry. The delete needs a fenced `change` per drop and a test per path; it belongs with the outbox sweeper, not here. |
| 5 | `recordFailure`'s `HistoryConflictException` in the invalid-command path surfaced as a 500. | **Fixed.** Red: `HistoryConflictException` escaped. Green: `aLostRaceWhileRecordingAnInvalidCommandFailure...` (a real conflict, injected by the spy running one raw `UPDATE` then the real method). |
| 6 | `TimerProcessor` caught only `RuntimeException`, so an `Error` silently ended the dispatcher. | **Fixed.** Red: after a handler threw `AssertionError`, nothing fired again. Green: `anErrorFromAHandlerDoesNotKillTheDispatcher...` (real dispatcher thread). Retried after the retry delay, logged at WARN. |
| 7 | The activity retry transition and timer are written without the execution-row CAS, so a retry timer can be created for a run that closed meanwhile. | **Deferred.** The activity row's own CAS and the fence still apply; the stray timer is discarded when it fires ("run is closed"). Adding the CAS would make every retry conflict with every concurrent append for no gain in correctness. |
| 8 | Missing tests: events during backoff, post-commit failure, artificial conflict setup. | **Addressed** by the tests under 1, 3 and 5. The conflict setup is still a raw `UPDATE` through the spy; every other outcome is decided by the real database. |

Also: ADR-020's "Known limitation: no coalescing" was wrong (it was a livelock, not a missed
optimisation) and is struck through with a pointer to ADR-021. No schema change, no §1 change.

Verified: `./gradlew clean test`: 323 tests, 0 failures, 0 skipped (common 87, server 158, sdk 74, examples 4). New: `OnePendingWorkflowTaskTest` 5,
`WorkflowTaskFailureTest` +1, `PollAndRetryFailureTest` +2, `TimerProcessorTest` +1.

## 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit

Found by reading checkpoint B, reproduced first (6 red tests), then fixed:
1. **Workflow tasks had no attempt number.** After a timeout and redelivery the old worker's completion or
   failure was accepted (tail event was `WorkflowTaskTimedOut`, `wt_failures > 0`), and so was any answer
   during backoff. The token now carries `wt_failures + 1`; `loadInFlight` refuses a mismatch. Red: token
   attempt was 0 and both stale answers were accepted. Green: 3 tests in `WorkflowTaskFailureTest`.
2. **`fireWorkflowTaskRetry` lost the retry on `HistoryConflictException`:** it deleted the timer row and
   rethrew, so the redelivery never happened. It now lets the exception propagate (the transaction already
   rolled back, the row is intact, the processor retries). Red: timer row count 0. Green:
   `aRetryThatLosesARaceKeepsItsTimerRowAndIsDeliveredOnTheNextAttempt` (real conflict from the real
   database; the spy only injects the interleaving).
3. **Polled tasks were lost if the start write threw:** the task had left matching but its Started was not
   written, so only a restart recovered it. Both polls now push the task back and rethrow. Requeueing puts
   it at the tail of its queue (FIFO position is not preserved). Red: "no task was available" for both.
   Green: two tests in `PollAndRetryFailureTest`.

Audit (CLAUDE.md 2a, with graphify): `callers HistoryStore.fence` shows exactly `startLocked`,
`appendLocked`, `changeLocked`; the 13 write statements in `HistoryStore` are reached only through those
three (`callers` on `insertExecution`, `appendEvent`, `insertTransferTask`, `applyExtras`). Every production
caller of `start`/`append`/`change` is in `WorkflowService` or `ActivityService`. Only `HistoryStore`,
`ShardBootstrap` and `ShardLeaseRepository` import `DataSource`; the latter two write `shards` only (create
the rows; the lease itself). Observation, not a bug: fencing is a convention of the three `*Locked` methods,
not enforced by structure; a new write path that skipped `fence()` would pass review only if someone noticed.

Verified: `./gradlew clean test`: 314 tests, 0 failures, 0 skipped (common 87, server 149, sdk 74, examples 4).

Next: code review of 5d54641..HEAD (findings below, not yet fixed), then checkpoint C on approval.

## 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure)

Also this session: replay compares payload numbers by value (`5d54641`). A long, float or BigDecimal
is a `LongNode`/`FloatNode`/`DecimalNode` when the code produces it and an `IntNode`/`DoubleNode` after
history went through Postgres `jsonb`, and `JsonNode.equals` made a correct workflow non-deterministic
after a restart. Red first through a real `jsonb` round trip, then `JsonValues.equalByValue` (activity
input, marker details, completion result). CI had passed on `9b448ff`; the earlier "never ran" notes
were wrong and are corrected.

Built (ADR-018, ADR-020):
- **V2 migration:** `activity_state.state`, `activity_state.worker_id`, `workflow_executions.wt_failures`.
  `docs/02-data-model.md` and `SchemaMigrationTest` updated; timer kind 7 added (no DDL).
- **Store:** `HistoryStore.change` (fenced writes with no history append), `StateExtras` (activity rows,
  timers, outbox rows to drop, failure count) shared by `append` and `change`, `loadActivity`,
  `loadTimers`, `readEvent`. Activity transitions are `UPDATE ... WHERE state = ? AND attempt = ?`, 0 rows
  rolls back (`ActivityConflictException`).
- **`ActivityService`:** poll marks STARTED and deletes the outbox row (no `Started` event); retries are
  BACKOFF plus a timer with no event; `Started(attempt)` is appended with the final outcome; late reports
  from an earlier attempt are `STALE_TASK`; schedule-to-start is terminal; start-to-close recovers a dead
  worker. `/activity-tasks/fail` added.
- **`WorkflowService`:** first-failure-only `WorkflowTaskFailed`, `wt_failures`, retry timers (1 s, 2 s,
  4 s ... capped at 60 s), workflow-task timeout, invalid command batches fail the task,
  `/workflow-tasks/fail` added. `TimerService` routes timers by kind; user timers append `TimerFired`.
- **`CommandApplier`:** `StartTimer`, `RecordMarker`; `startToClose` required; default retry policy recorded.
- **`TimerProcessor`:** heap plus dispatcher thread, reloaded at startup.
- **SDK:** the worker reports workflow and activity failures; `Activity.idempotencyKey()/attempt()`;
  uncaught `ActivityFailure`/`ApplicationFailure` become `FailWorkflowExecution` and `matches()` handles
  it; any other exception fails the task.

Verified:
- `./gradlew clean test`: 308 tests, 0 failures (common 87, server 143, sdk 74, examples 4).
- Two-connection race (completion vs retry for one attempt): exactly one winner, the loser leaves no
  timer or event. Mutations killed: CAS condition removed, zero-row check ignored (both red); attempt
  folded into the key; never retry; record every workflow-task failure; constant task backoff; timer
  processor early/no retry delay/no reset/unordered.
- One mutant survived and is equivalent: ignoring `attempt` in the service's pre-check
  (`requireAttempt`) changes nothing because the row's own compare-and-set still refuses the late report.

Not done / known:
- Checkpoint C (end-to-end with real processes) is not started: exits 1 to 5 are proven at the
  service level with a manual clock, not yet with killed processes.
- Heartbeats, activity cancel, coalescing of workflow tasks, a per-task deadline for workflow code
  that never blocks (see ADR-020 consequences).
- Written test-and-code together, not red first: `RetryBackoff` and `TimerProcessor` (killed by mutation
  afterwards, as above).

Next:
- Review checkpoint B. Then checkpoint C: the six end-to-end tests.

## 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape)

Plan: `docs/superpowers/plans/2026-12-29-phase-2.md` (approved with changes; ADR-018, ADR-019).
CLAUDE.md §1.2 reworded as approved.

Built (SDK and wire only; no server behaviour changed):
- **Phase 1 bug found and fixed:** workflow code with `catch (Throwable)` around a blocking call in a
  loop hung `destroy()` forever, spun a core, and grew `commands` until the heap ran out (every
  swallowed iteration added a command). Red first (timeouts, then `OutOfMemoryError`), now green.
  `Coroutine` parks an abandoned body after 16 re-blocks and reports `isAbandoned()`; the replayer
  counts and logs it; commands cannot be emitted while destroyed.
- `WorkflowReplayer` rewritten as an event loop over workflow tasks (ADR-019): `Workflow.now()` from
  `WorkflowTaskStarted`, one coroutine across rounds, failed tasks skipped, `NonDeterminismException`.
- New SDK API: `Workflow.now/sleep/randomUUID/newRandom/sideEffect`, `ActivityFailure`
  (a Failed or TimedOut activity event raises it in workflow code).
- Wire: `TaskToken.attempt`, `PollActivityTaskResponse.idempotencyKey/attempt`,
  `RespondActivityTaskFailedRequest`, `RespondWorkflowTaskFailedRequest`, `IdempotencyKey`
  (no attempt parameter, enforced by a reflection test). Three new golden fixtures.
  The server compiles against the new shapes and sends `attempt` 1 with the key; no retry logic yet.

Verified:
- `./gradlew clean test`: 237 tests, 0 failures (common 87, server 86, sdk 62, examples 2).
- Red first: catch-Throwable tests (3 levels) timed out / ran out of heap before the fix.
- Mutations, each killed: command guard removed (2 tests), comparison skipped (4), wall clock for
  `now()` (2), side effect always re-run (1), real random UUID (1), attempt-taking key overload (1).

Not done / known:
- The worker still leaves a throwing workflow, an unknown type or a failed activity unanswered:
  failure reporting needs the server endpoints (checkpoint B). No cap on leaked threads yet, only
  the counter and the WARN. A workflow that loops forever without blocking is not handled.
- The non-determinism e2e (exit 1), retries, timers and workflow-task failure are checkpoints B and C.

Next:
- Review checkpoint A. Then checkpoint B (server): V2 migration, activity state machine, timers.

## 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits

Built (tests first, each watched red; SDK 27 + 7 tests, examples 2):
- `dwe-sdk`: `DeterministicExecutor` (coroutine, strict handoff, `destroy` unwinds with an `Error`),
  `WorkflowContext` (history-derived replay state), `ActivityStubFactory` (proxy: answer from
  history or record the intent and block), `WorkflowDefinition`, `WorkflowReplayer`, `DweClient`
  (JDK `HttpClient`, ADR-017), `Worker` with a workflow poller and an activity poller.
- `dwe-examples`: `OrderWorkflow` (`charge` then `reserve`), activities calling a downstream over
  HTTP, `WorkerMain`.
- **Exit 1 passes:** `PlaceOrderEndToEndTest` runs the server bootJar and a worker as real processes
  against a Testcontainers Postgres; the history is exactly the 17 events in `01-architecture.md`.
- **Exit 2 passes:** `WorkerKillTest`. Worker A is started with `--max-workflow-tasks=1`; once
  `charge` has completed and the second workflow task is queued, A is `SIGKILL`ed, the test waits
  out the server's (shortened, 2 s) long-poll timeout so A's abandoned poll cannot take a task,
  checks the run has not moved, starts worker B, and B completes the run. `charge` and `reserve`
  were each seen once by the downstream, which runs in the test process so its counts survive the kill.
- Stable over five consecutive runs of the end-to-end tests; SDK tests five runs.

Where the worker-kill switch lives: `WorkerOptions.maxWorkflowTasks` in `dwe-sdk`
(`dev.dwe.sdk.worker`), set from `--max-workflow-tasks=N` in `dwe-examples` `WorkerMain`. It stops
only the workflow poller; the activity poller keeps going. It is a drain-style SDK option, not a
test hook, and `WorkerLoopTest` pins it.

Checks on the tests (mutations, each reverted): replaying `charge` again, matching the wrong
history entry, not advancing the call ordinal, and ignoring `maxWorkflowTasks` each turn specific
tests red; ignoring the switch makes `WorkerKillTest` fail (the worker runs on past the kill window).
Bug caught by a test on the way: `convertValue`'s generic return was inferred as `Object[]` by a
varargs reflection call; fixed by typing the argument as `Object`.

What this does NOT prove (stays in Phase 2+):
- A kill mid-activity or between receiving a workflow task and answering it. Those strand the task
  (no timeouts), as logged in the checkpoint 2 entry.
- Activities have no idempotency key: a retried `charge` would charge twice.
- Divergence detection: a command that disagrees with history is not detected, only matched by order.
- A workflow that throws, or an unknown workflow type, leaves its task unanswered.

## 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence

Found: a lease UPDATE queued on the shard row can be starved by overlapping `FOR SHARE` holders,
and `lock_timeout` did not fire. `HistoryStore` took the share lock before the in-process lock,
so several writers held or waited with share locks at once.

- `ShardLivenessTest`, written first: eight writers run continuously, the owner's rollover
  acquire must succeed within 5 s, hard 60 s test timeout. Against the old order it hung until
  the timeout at the acquire (`lock_timeout` 2 s did not fire). After the fix it passes in about
  0.4 s; eight consecutive runs, all green.
- Fix: the in-process shard lock is taken first in `start` and `append`, before the connection
  and the fence, and released after commit or rollback. Order: in-process lock, shard row
  (share), execution row. Appends without outbox rows take it too. `acquire` and `renew` never
  run while holding it.
- ADR-013 has a dated correction, ADR-015's lock-order sentence is amended, and
  `02-data-model.md` (new Liveness section), `01-architecture.md`, `03-failure-modes.md` and
  `04-phases.md` (exit criterion 5) say that `lock_timeout` alone does not protect acquire or
  renew. The Postgres mechanism is inferred from the symptom, not instrumented; the docs say so.
- Re-run after the change: `ShardFencingTest` (the real path passes; both negative controls
  still fail with "B never waited on a lock"), `TaskIdOrderTest`, `AppendEventsTest`,
  `StartWorkflowTest`. Full suite: 160 tests, 0 failures.

Unexplained: the first test run right after the fix failed once (34 s, message not captured),
while a leftover Gradle run from the repro loop may still have been alive on the same build
directory. It did not recur in eight further runs, and the full suite is green. If it ever
recurs, treat it as a real flake and capture the report.

## 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP

Built (each test written first):
- `StartWorkflowTest` (7 cases), `AppendEventsTest`, `TaskIdOrderTest`, `MatchingServiceTest`,
  `CommandApplierTest`, `WorkflowApiTest`, `TransferTaskRecoveryTest`. Suite: 159 tests, 0 failures
  (three clean runs in a row).
- `HistoryStore` is the only writer of history: `start`, `append`, plus reads. `ShardContext` carries
  the per-shard in-process lock. `WorkflowService` and a REST controller drive the loop; matching is
  in memory; `ShardManager.start()` is the startup path.

Evidence for exit criteria:
- **Exit 3 (the fence is a lock): passes.** `ShardFencingTest`. While a start is open at commit, a
  second connection's acquire is seen waiting on a `Lock` in `pg_stat_activity` and returns
  `range_id` 2 only after the commit. The same scenario fails against the first-draft single-`UPDATE`
  join and against the fence run in autocommit ("B never waited on a lock"); both are kept as tests
  that expect that exact failure. Step 6 pins `FOR SHARE` with a third connection's `FOR SHARE NOWAIT`.
  Not proven by this: that a *stale owner* shuts itself down. That stays Phase 3, exit 1.
- **Exit 4 (commit in task_id order): passes.** `TaskIdOrderTest`, seen red first with no lock
  (W2 allocated an id and committed ahead of W1; the 50-writer run showed a gap), green with it.
- Restart between commit and poll: `TransferTaskRecoveryTest`, seen red with the startup reload
  removed. "Restart" discards matching and the shard context and re-runs the startup path against
  the same database; it is not a process kill.

Checks on the tests themselves (mutations, each reverted):
- Start path: wrong `next_event_id`, missing or mis-pointed transfer task, no request-id lookup,
  lookup skipping running or closed runs, "already running" turned into success, and
  `ux_exec_running` covering closed runs each turn a specific `StartWorkflowTest` case red.
- Append: skipping the fence, never deleting the consumed row, and loosening the compare-and-set to
  `>=` each fail a test. The `>=` mutation first **survived**: the stale-id test only used an id
  ahead of the row. Added `ofTwoWritersThatReadTheSameNextEventIdOnlyTheFirstWins`.

Decided / changed:
- ADR-016: transfer rows are deleted only by the transaction that appends the Started event, and
  matching is rebuilt from them at startup. `02-data-model.md` and `01-architecture.md` (steps 2-n,
  now the exact 17-event `placeOrder` history) updated.
- A request id that matches a run of a different workflow id is an error (`REQUEST_ID_CONFLICT`).

Phase 2 work found here (stranded tasks, not handled in Phase 1):
- A worker that dies after a workflow task's `WorkflowTaskStarted` committed: no row is left, the run
  waits forever. Needs the workflow-task timeout.
- An activity that throws, or whose worker dies after `ActivityTaskStarted`: same. Needs the
  activity timeouts and retry.
- A long poll abandoned by a killed worker can still be handed a task by the server, which then
  commits Started for a worker that is gone. Same fix.
- An invalid command batch is rejected (HTTP 400) and nothing is appended, but the workflow task
  stays Started with no way forward until it times out. Phase 2 turns this into `WorkflowTaskFailed`
  plus a retry (exit 5).

Still true:
- Outbox rows for closed or missing runs are dropped from memory when polled but never deleted;
  harmless, to be cleaned by the Phase 3 transfer processor.
- No worker SDK, `placeOrder` or kill test yet (checkpoint 3).

## 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start

Built (tests first, each watched red):
- `dwe-common` `api/` wire DTOs with `ApiJsonTest` (type discriminators survive inside DTO lists).
- `ShardBootstrap`, `ShardLeaseRepository` (acquire, renew, `lock_timeout`), `TaskIdAllocator`,
  `ShardContext`, and the `idle_in_transaction_session_timeout = 10s` connection setting.
- `HistoryStore.start`: fence (`FOR SHARE`), INSERT execution row, events 1 and 2, workflow
  transfer task, one transaction.
- `ShardFencingTest` (exit criterion 3). Against the first-draft join fence and against the
  fence run in autocommit mode the scenario fails with "B never waited on a lock"; it passes
  for the real path. Both negative controls stay in the suite as tests that expect the failure.

Changed:
- Criterion 3 item 6 now pins `FOR SHARE` with a third connection's `FOR SHARE NOWAIT`. The
  old form (two starts, different workflow ids) cannot work once the per-shard in-process
  lock exists, since writers on one shard queue by design.

Not yet true:
- No in-process shard lock: `start` allocates a `task_id` unserialised until the `TaskIdOrderTest`.
- Start idempotency, already-running and the appends are written but have no tests of their own yet.

## 2026-12-29 — Docs: start path, shard lock, timings, phase gaps

Built:
- Nothing in code. Docs only, then committed.
- Start path (`02-data-model.md`, "Starting a workflow"): fence, `INSERT` the execution row,
  append. On `23505`, roll back and look the run up by `(shard_id, start_request_id)`: found is an
  idempotent retry, not found is "already running". The constraint name is not used to decide,
  because a retry of a still-running start violates both unique indexes.
- Phase 1: one in-process lock per shard from `task_id` allocation through commit, with a
  failing-first ordering test; the two-connection test now starts a workflow instead of appending.
- ADR-015 records the start path, the lock, the timings (lease 30 s, renew 10 s, `lock_timeout`
  2 s, idle-in-transaction timeout 10 s) and shard bootstrap (`INSERT ... ON CONFLICT DO NOTHING`
  at startup). The "still open" and "not chosen" notes for these are removed.
- Phase 2 exit 5 (a failing workflow task retries with backoff, stays `RUNNING`, completes after
  the fix). Phase 5 timer rate limit and jitter, with exit 4 (same-instant timers respect the
  limit, none fires early). Interview notes tags and ledger updated for both.
- `05-testing.md`: every number in the sample load report is now a placeholder.
- ADR-013 was edited in place to point at ADR-015. It had not been committed, so this is not a
  rewrite of history.

Measured:
- Nothing.

Broken / in flight:
- Still untested: the fencing protocol, the start path and the lock all wait for the Phase 1 tests.
- `01-architecture.md` step n of the control loop lists no `WorkflowTaskStarted` before the final
  `WorkflowTaskCompleted`, unlike step 3. The expected `placeOrder` history for Phase 1 exit 1
  must be settled before that test is written.
- The timer rate limit value L and the jitter bound are not chosen; Phase 5 decides them.

Next:
- Phase 1 plan: file list and failing-test order, reviewed before any code.

## 2026-12-29 — Docs: fencing redesign before Phase 1

Built:
- Nothing in code. Docs only: `02-data-model.md` (write protocol, leases, task ids, event
  field shapes and codes), `01-architecture.md` §2 and §4, `03-failure-modes.md` #3 and #9,
  `04-phases.md` Phases 1 and 3, the checklist below, `08-interview-notes.md` and `README.md`.
- `08-interview-notes.md` and `README.md` audited for unbuilt or unmeasured claims. Every such
  claim in 08 is now tagged `[TARGET · Phase N]` with a claims ledger, invented numbers are
  placeholders, and the resume bullet that said "guaranteed exactly-once effects" now says
  what ADR-005 allows. README: Phase 0 marked done, "0 duplicate effects, 0 lost workflows"
  replaced with `TBD`, planned modules and commands marked as not existing yet.
- ADR-013: the single `UPDATE ... FROM shards` fencing check was unsound under READ COMMITTED.
  Writes now share-lock the shard row first (`FOR SHARE`), then compare-and-set, then append;
  acquire and renew are separate statements; `task_id = (range_id << 24) + counter`.
- ADR-014: stable event codes and explicit JSON type names.
- Phase 1 now includes the full fenced write and a failing-first two-connection test.

Measured:
- Nothing. The two-connection test is specified, not written.

Broken / in flight:
- The fencing design is untested until Phase 1 writes the two-connection test.
- Acquire has a second case the brief did not spell out: the current owner (matching `owner_id`
  and `range_id`) may acquire before expiry, to roll its range over on counter exhaustion.
- An owner frozen mid-transaction holds the share lock until `idle_in_transaction_session_timeout`
  kills its session (values and reasoning: ADR-015).
- Task-id ordering needs a mechanism: the per-shard in-process lock (ADR-015).
- Correction to the entry below: shard rows are needed in Phase 1 for the single shard, not
  Phase 3 (the server creates them at startup, ADR-015).
- Invariant 2 in `CLAUDE.md` is unchanged and still accurate; the mechanism lives in ADR-013.
- Two gaps 08 flagged in the phase plan, now closed: the per-shard timer rate limit and jitter
  (Phase 5, exit 4) and workflow-task infinite retry (Phase 2, exit 5).
- Nothing is committed.

Next:
- Review this diff, then Phase 1, starting with the two-connection test.

## 2026-12-29 — Phase 0: skeleton and schema

Built:
- Gradle 8.14.3 multi-module build (`dwe-common`, `dwe-server`, `dwe-sdk`, `dwe-examples`), wrapper pinned
  with the distribution checksum. Java 21 toolchain; Spring Boot 3.5.16 used as a BOM.
- `dwe-server`: Spring Boot app, actuator `/actuator/health`, Flyway V1 with all six tables and the
  three non-PK indexes from `02-data-model.md`, including both partial unique indexes.
- `dwe-common`: sealed `Event` (24 records) and `Command` (8 records), Jackson with explicit type
  names, `EventType` with an explicit SMALLINT code per event, payloads as `JsonNode`.
- `docker-compose.yml` for Postgres 16. Testcontainers Postgres in the server test source set.
- Tests, all written first and watched fail for the right reason: schema read back from
  `information_schema` and `pg_indexes` (not from the migration file); the partial indexes exercised by
  real inserts; Jackson round trips for every event and command; pinned event codes and JSON names;
  golden JSON fixtures for 6 events and 2 commands.
- Doc changes made this session: ADR-012 (server assigns the next run id on ContinueAsNew);
  `ContinueAsNewWorkflowExecution(input)` in `02-data-model.md`; `CLAUDE.md` §8 corrected so the
  happy path is Phase 1. First `graphify update .` run (440 nodes, 24 communities).

Measured:
- `./gradlew clean test`: 83 tests, 0 failures, 0 skipped (67 in dwe-common, 16 in dwe-server).
- Mutation checks on the schema tests: adding a foreign key, removing `WHERE state = 0`, and removing
  `WHERE start_request_id IS NOT NULL` each make the intended tests fail.
- Compose Postgres + `bootRun`: `/actuator/health` returned `{"status":"UP"}`; the live database had
  every table and index.

Broken / in flight:
- Nothing is committed yet.
- Event field shapes are not documented in `02-data-model.md`, which lists event names only. The
  records in `Event.java` are the only source. Stable event codes and explicit JSON type names have no
  ADR yet.
- `RetryPolicy.maximumAttempts` has no defined "unlimited" value. Decide in Phase 2, with the retry code.
- Jackson is strict about unknown properties, so adding a field to a stored event type will break old
  readers. Revisit with the replay-compatibility fixtures in Phase 4.
- A bare `List<Event>` serializes without `type` ids (erased element type); use `writerFor`. Noted
  in `DweJson`. Events are stored one per row, so this does not affect history.
- `ux_exec_request`'s `WHERE ... IS NOT NULL` does not change behaviour in Postgres (NULLs are
  already distinct in unique indexes); only the catalog test pins it.
- No rows are inserted into `shards` yet. The server will create them at startup (ADR-015, Phase 1).
- Server tests print a JDK "Sharing is only supported for boot loader classes" warning (test-JVM agent).

Next:
- Phase 1, starting from its exit criteria as failing tests. Do not start before reviewing this.

## 2026-12-29 — Project defined

Built:
- Nothing yet. Documentation set created: architecture, data model, failure modes,
  phases, testing strategy, decision records.

Decided:
- ADR-001 through ADR-011 recorded in `06-decisions.md`.
- Scope fixed: single region, no child workflows, no static determinism analysis.
  Chaos suite prioritised over feature breadth.

Next:
- Phase 0: Gradle skeleton, Flyway V1, sealed event/command types.

## 2027-01-01 — Crash-recovery demo and README top

**Built (no engine change; no dwe-server source touched).** `demo/crash-recovery.sh` (bash, curl, jq; finds Java 21 itself; Postgres in a uniquely named container; every process started by PID and stopped by PID on exit; waits are conditions with deadlines; logs printed on failure). `DemoDownstream` (dwe-examples main; records calls and applies one effect per idempotency key; can hold the first call to a path; `--dedupe=false` breaks it on purpose), `FulfilmentWorkflow` (take payment, reserve stock, send confirmation; startToClose 5 s, 3 attempts), `WorkerMain` registers it, Gradle task `:dwe-examples:demoDist`. Tests written first: `DemoDownstreamTest` (3; red = the class did not exist, then one real bug found by the test: the hold latch was removed before release could find it), `FulfilmentTest` (2).

**Verified (Apple M4, 10 cores, 16 GB, macOS, Java 21, PostgreSQL 16 container).**
- Five runs, each from a fresh `git clone` in a temp directory (Gradle cache and image warm): 5 of 5 exit 0, 21 checks each, script-reported total 32, 32, 32, 33, 32 s; scenario 1 8 to 9 s, scenario 2 21 to 22 s. In scenario 2, step 2 ran twice in 5 of 5: worker C's report of attempt 1 was refused by the restarted server (503 SHARD_UNAVAILABLE, shard lease not yet taken over), startToClose expired, attempt 2 ran with the same key. The once-path was not observed.
- Break once: `DEMO_DOWNSTREAM_ARGS=--dedupe=false` exits 1 ("step 2 effects applied: expected 1, got 2"); `DEMO_COMPLETE_DEADLINE=2` exits 1 with server/worker/downstream logs; no demo process or container left behind in either case. A Java-21-not-found path exits 2 with the message (tested with a modified copy).
- One history artefact seen in every scenario-2 run: a `WorkflowTaskTimedOut` for a task that worker B's abandoned long poll was handed after B was killed. Expected (ADR-006 retries forever), not a bug.

**Not claimed.** Nothing about the once-path of scenario 2. The demo's idempotency is the downstream's deduplication, not an engine guarantee.

**Review fixes and final verification.** Reviewer (read-only subagent) found no invariant or write-path issue. Fixed: README now names `curl` and `jq`; empty history columns print `-` (columns misaligned otherwise); the failing line number in the EXIT trap; an empty `docker port` is a clear failure; scenario 1 now also asserts the two attempts are 1 and 2 (22 checks). After the fixes: 3 of 3 runs pass, 31 to 32 s (scenario 1: 8 to 9 s, scenario 2: 21 s). Final `./gradlew clean test --no-daemon`: 640 tests, 0 failed, 1 skipped (PlantSweep), BUILD SUCCESSFUL in 11 m 17 s. Possible flake noted, not seen: on a slow machine scenario 2 needs the restarted server and lease takeover within the completion deadline (120 s; measured 21 s).

## 2027-01-01 — README made visual (docs and assets only)

**Built.** `docs/assets/demo.gif` (real `asciinema` recording of `demo/crash-recovery.sh`; `trim-cast.py` drops whole output events and re-paces them, never edits text; `record-demo.sh` redoes everything; `raw.cast` is the untouched recording, `demo.cast` the trimmed one), `life-of-a-crash.svg` and `architecture.svg` (generated by `build-svgs.py`: self-contained CSS, no scripts or external fonts, `prefers-color-scheme` and `prefers-reduced-motion` handled inside the file, alt text in the README), `check-history.py` (compares the crash SVG's event ids, types and workers with scenario 1's history in `raw.cast`; shown red on a wrong row, green on the right one). README reordered: pitch, GIF, run it, life of a crash, architecture, results, decisions, limits. The long text moved to `docs/09-concepts.md` and `docs/05-testing.md`. Tools installed with brew at the user's instruction: `asciinema` 3.2.1, `agg` 1.9.0.

**Measured.** GIF: 1132 x 1148 px, 2.7 MB, 23.2 s of playback (limits: 5 MB, 30 s). CI run 53151481904 (640 tests): 13 m 7 s. SVGs were rendered in a browser at chosen animation times in light, dark and reduced-motion and looked at.

**Honest limits.** The GIF is readable at full size; on a phone the 92-column terminal is scaled down and small. The script's output was not changed to make it narrower (no demo changes allowed). ffmpeg on this machine is broken (missing libx265), so frames were inspected through the browser's image decoder. No engine, SDK or demo logic changed.
