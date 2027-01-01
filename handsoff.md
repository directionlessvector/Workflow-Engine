# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2027-01-01 (STOP S3)

## What we are doing
S1 was accepted with one gap. S2a is built and stopped at STOP S2a: O1 now checks attempts per activity, the driver plans LATE and DUPLICATE answers (accepted = `STALE` violation), I4 and I7 are sampled mid-run, I2 (CountingDownstream) exists, and a rare planted bug (`stale-attempt-accepted`, 23 of 100 seeds at 10 workflows) is recorded with a double-run proof. No engine code changed. Numbers: `docs/07-progress.md`. Plan: "S2a as built". S2b (faults, I5, clock skew, ADR-030 clamp) is NOT started.

## S2b progress (stopped on a finding, resume here)
- Done and committed: I4 per-activity timers, ADR-018 late-answer note, I5 + `WriteLog`/`RecordingHistoryStore`/`SimDataSource`, fault framework, fault 1 (DUP_TASK).
- **FINDING fixed** (ADR-031, `TimerRescanner`): a commit-then-exception no longer loses timers; seeded repro, 3 shapes x 30 seeds x 100 workflows clean; plant `timer-rescan-disabled` caught at seed 1. O1 is a one-directional bound for workflows a fault hit (see 07 entry 2026-12-31).
- Not started: faults WORKER_KILL, PARTITION, OWNER_DROP, STALE_CONTEXT (+ I5 plant with its seed), 30-seed fault run, review, matrix, full suite, plan "S2b as built".

## S2b finish, part 1 (2026-12-31)
- O1 under faults is exact, not a bound: the fault layer records each lost activity attempt (`Faults.recordLostAttempt`, `check/LostAttempts`; for COMMIT_EXC from the activity-starting commit's own `StateChange`), `Expected.underLosses` replays the plan skipping them; workflow-task faults change nothing.
- Failure where the plan completes is allowed only if an activity exhausted its attempts, and then its failure must come from that activity and later ones never ran. `activity-row-skipped` still caught at seed 1 with COMMIT_EXC,DUP_TASK on. Driver counts injections by kind (`Verdict.injected`, `Main`).
- Faults 3-6 built, one commit each (e227190 worker kill at five crash points; 9de2db4 partitioned worker; f01442a owner dropped between operations; 138377f stale context). Every kind is counted in `Verdict.injected`; a kind that never fires fails `Main`.
- Fault 6 finding (harness, not engine): an injection that found no taker left the old owner's lease expired, so a later takeover fenced it mid-poll and the FencedException escaped the driver. The injection now renews the lease it expired. Seeds 1-10 x 100 on 1x1/2x3/3x4: 0 failed.
- I5 plant `fence-compare-removed` (HistoryStore.fence compare gone) is caught by seed 1, rule I5, with `--faults STALE_CONTEXT`. Next: the 30-seed all-faults run, review, matrix, suite.

## STOP S2b (2026-12-31)
- S2b done: O1 exact, faults 3-6, I5 plant, 30 seeds x 100 x 3 shapes all faults clean, suite 584/0. dwe-server untouched. Numbers in docs/07-progress.md.
- Known: `timer-rescan-disabled` is masked when OWNER_DROP or STALE_CONTEXT is on (takeover reloads timers); `attempt-check-removed` masked as before.
- Next: S2c (clock skew, ADR-030, clamp). Not started.

## STOP S2c (2027-01-01)
- S2c done: CLOCK_SKEW fault, ADR-030 + event-time clamp (7 append paths, dwe-server), plant event-time-clamp-removed, O1 exact under skew, ADR-032 (graphify-out untracked). Suite 603/0. Numbers in docs/07-progress.md.
- Careful: in zsh, `set -- $sh` does not split; the S2b shape loops were mistyped and re-run (see progress log). Use /tmp-style bash scripts or explicit args.
- Next: S3 (reproduction, replay fixtures, CI smoke). Not started.

## Code area in focus
- `dwe-sim`: `Driver`, `Plan`, `SimWorkflowImpl`, `SimCluster` (reset, settle, expireLease), `check/Invariants`, `Main` (`./gradlew :dwe-sim:sim --args="--seeds 1-20 --workflows 100 --servers 2 --shards 3"`), `tools/plant.py`.
- `dwe-server` seams: `Ticker`, `IdSource`, `dwe.shard.background`; scan comparison `<=`.
- Findings for you: I4 cannot see a lost activity outbox row (a schedule-to-start timer always exists), only O1 can; I1's double-terminal form has no planted bug that reaches it; cost 17.6 ms per workflow measured.
- Next: your review of S2a. Then S2b (faults, I5 recorder, I6 red under clock skew, ADR-030 clamp) only after approval.

## Done
- Phase 0 and 1. CI workflow pushed; CI passed on `9b448ff`.
- Checkpoint A (`0ad9fc0`), numbers-by-value fix (`5d54641`), checkpoint B (`11e2288`), its fixes (`c54febc`, `650490c`), checkpoint C (`bd56e14`).
- Three checkpoint B bugs fixed with red-first tests (workflow-task attempt in the token, lost retry timer on
  conflict, task requeued if the start write fails); fencing audit clean.
- Review of 5d54641..HEAD: livelock fixed with one pending workflow task per run (ADR-021), stale timeout timers
  ignored, requeue only on a failed start write, Error no longer kills the timer dispatcher, conflict in the
  invalid-command path is a stale task. ADR-018 to 021.
- Checkpoint C: `Phase2ExitTest` exits 1 to 5 plus mid-activity worker kill and server kill; each broken once and seen red;
  5 of 5 consecutive full e2e runs green after fixing a flaky test (see the last 07 entry). 331 tests, 0 failures.

- Phase 3 checkpoint C and review fixes, head `ae29d36`: `7739832` multi-seed, `760e6ab` forward deadline, `7230bae` C1, `47619f8` C2, `0579b8d` C3, `99055e0` C4,
- Phase 3 closed in the docs (`e7004f0`, ADR-027). Phase 4 plan `acc242c`, approved changes `7d5ac29`.
- Phase 4 S0 `f6ddf58` (seams, `dwe-sim`, fingerprint, ADR-028/029). S1: `81acaf6` no wall-clock dependence, `d6efbba` driver and checkers, `b1e0c4e` review fixes, `2f5d746` docs.
  S2a `fee0ddd` O1 attempts, `71114e8` past-deadline characterisation, `21854f3` LATE/DUPLICATE, `ec9e83d` mid-run I4, `8f681b0` rare plant, `dfabd90` I2, then docs. Full suite 509 green (7 m 1 s); an earlier run failed on a Testcontainers Ryuk connection error (environment, not rerun away: server alone then passed, full run repeated).
  S1 suite: 487 green (common 88, server 244, sdk 84, examples 17, sim 54), one run. 17.6 ms per workflow measured at 1,000 workflows.

## Not done / open
- S2a open items: I4's timer check accepts any activity timer of the run for any open activity (needs `startedEventId` on `TimerRow`, edits existing tests); `Expected.completed(String)` has an empty activity list; `plant.py` SIGTERM can race a child Gradle; late-answer-applied is not caught by STALE (only a SIM finding); activity-row-skipped still not caught by I4. Ryuk failure cause unknown.
- S1 open items (I4 mid-run now done): planted-bug seeds are recorded in `07-progress.md` but are not regression tests until S3;
  `OwnerDirectory` still reads real nanos (the sim never reaches it); I1's double-terminal form has no planted bug; the 10,000-workflow run has not been done; no failover in the sim yet.
- S2 starts with I6 shown red under clock skew, then ADR-030 (clamp, and it must say the clamp does not stop a skewed clock firing a timer early).
- Checkpoint A e2e flake ("server did not become healthy", 1 run): probable cause found in C, a harness port that VS Code's helper already listened on (wildcard bind succeeds on macOS). Harness now probes ports. Not proven to be the A cause.
- Phase 3 is closed. Exit 3 is met in its amended scan form (ADR-027); Kafka is deferred, not cut, and the README still says planned.
- Failover test flake (root-caused, test fixed): a redelivered workflow task adds one `WorkflowTaskTimedOut` to an order history. See the last 07 entry.
- Not bounded by the forward deadline: `directory.ownerOf`. `DweClient` tries its own base first. Scan query has no LIMIT.
- `Phase2ExitTest` exit 7 is skipped on a two-server cluster (it is a failover case).
- `DbTest` now stops the Spring `ShardManager` before each test (a leftover server stole shards in a later class).
- Known and not fixed: an event landing between `completeWorkflowTask`'s in-flight check and its append drops the
  worker's answer and costs about 11 s (task timeout plus backoff). Pinned by `EventLandsDuringCompletionTest`.
- Not proven end to end: schedule-to-start expiry, `sideEffect` markers (SDK tests and the server command applier only; no real server and worker run).
- Deferred review findings: (7) activity retry write has no execution-row CAS. (4) is fixed: a start that finds its outbox row stale deletes it.
  Reasons are in the last 07 entry.
- Heartbeats, activity cancel, per-task deadline for non-blocking loops.
- No cap on leaked workflow threads (user: counter and WARN are enough for now).
- Commits after `9b448ff` are not pushed.

## Rules in force
TDD (watch red first; mutate to prove green tests). No new dependencies without an ADR. Do not invent
schema. Stop and ask before touching a section 1 invariant. Never commit an unmeasured benchmark number.
Update `docs/07-progress.md`, run `graphify update .`, commit with the Co-Authored-By trailer.
Subagent prompts carry the graphify rule.

## Next step
User review of STOP TIMER-FIX. Then, only if asked: S2b faults 3-6 (WORKER_KILL, PARTITION, OWNER_DROP, STALE_CONTEXT), I5 plant with its seed, the 30-seed all-faults run, S2b matrix; S2c later. Commits after `9b448ff` are not pushed.

## STOP S3 (2027-01-01)
- S3 done: strict args, test-only planted bug with a pinned reproducing seed, replay fixtures (`:dwe-sim:recordHistories` by hand; test in dwe-examples), CI smoke (5 seeds x 300). Suite 626/0/1 skipped, 10 m 29 s. dwe-server untouched. Numbers in docs/07-progress.md.
- Known: `timer-rescan-disabled` is masked by CLOCK_SKEW too; only `stale-attempt-accepted` is an in-test regression plant; other plants run from `plant.py`.
- Next: S4 (10,000-workflow run, real-process chaos, nightly). Not started. 

## STOP S4.1 (2027-01-01) — resolved below, kept for history
- Step 0 done: clean test 628/0/1 skipped, 10 m 29 s. **Push state:** origin/main is `32a45a3`; local `main` is 27+ commits ahead (the earlier "pushed up to 9b448ff" was wrong).
- S4.1 not run: 2,000 workflows cost 44.3 ms/run (30.7 at 500), so 10,000 would take about 20 min (> 15 min limit). Cause: `Driver.sampleMidRun` every 50 steps reads all RUNNING histories (quadratic); with it off, 25.6 ms/run, about 6.5 min for 10,000. Numbers and machine: docs/07-progress.md. Decision needed: make the sampler cost bounded (e.g. sample a bounded number of runs or less often as the running set grows) or accept the 20-minute run.
- S4.2, S4.3 not started.

## STOP S4 (2027-01-01)
- S4 done: incremental sampler (`Snapshot.Running`, equal to the full read at every sample, pinned seeds unchanged); four 10,000-workflow runs (seeds 1-3 all faults, seed 4 without skew and takeover faults), 0 violations, ~15 min each; `ChaosUnderCheckTest` (2 servers, 2 workers, seeded script, `Checks` over the container's DB; 5/5 green, skipping the timer reload is caught only with the rescan also off); `.github/workflows/chaos.yml` (NOT run anywhere yet); README and 08 with measured numbers. Suite 635/0/1 skipped, 12 m 11 s. dwe-server untouched.
- Open: the 10,000-run cost is still superlinear (85-91 ms/run; the unprofiled 64% is probably the checkers over the sample); the "10k workflows" box in 07 is unticked because a run, not a test, proves it. Push state: origin/main is `32a45a3`, local is many commits ahead; nothing pushed by me.
- Next: Phase 5 (sticky cache, ContinueAsNew, backpressure). Not started.

## Phase 4 close-out (2027-01-01) — pushed, GitHub green
- origin/main is still `32a45a3`; local is `a694491` plus this commit. CI for S0-S4 has not run and `chaos.yml` cannot be dispatched until the commits are on GitHub. Next: push, `gh run watch` the CI run, dispatch `chaos.yml` with workflows=500 then 10000, report durations and artifact sizes.
- Done locally: chaos test 5/5 on the committed version, trace cost measured (+1 %, 3 MB per 2,000 workflows), README and 08 stale statements fixed.
- **GitHub results (2027-01-01):** pushed `32a45a3..7830ba9`. CI green, 14 m 38 s of 30. chaos.yml green at workflows=500 (about 2 min) and at 10,000 (27 m 22 s whole run; the no-skew sim job alone 27 m 18 s, 157.7 ms/run on the runner). No artifacts (uploaded only on failure), no memory problems seen. Details: docs/07-progress.md "GitHub results". Phase 4 is closed; Phase 5 not started.

