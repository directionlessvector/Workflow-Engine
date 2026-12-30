# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (Phase 4 checkpoint S1 built, stopped at STOP S1 for review)

## What we are doing
Phase 4 checkpoint S1 is built: the sim no longer depends on real time (ADR-028 amendment), the seeded driver runs workflows with poll and answer as separate steps and tasks in flight,
checkers I1 I3 I4 I6 I7 and outcome check O1 are written and each was seen red, and the planted-bug seeds are recorded in `docs/07-progress.md`. Plan: `docs/superpowers/plans/2026-12-30-phase-4.md` ("S1 as built").

## Code area in focus
- `dwe-sim`: `Driver`, `Plan`, `SimWorkflowImpl`, `SimCluster` (reset, settle, expireLease), `check/Invariants`, `Main` (`./gradlew :dwe-sim:sim --args="--seeds 1-20 --workflows 100 --servers 2 --shards 3"`), `tools/plant.py`.
- `dwe-server` seams: `Ticker`, `IdSource`, `dwe.shard.background`; scan comparison `<=`.
- Findings for you: I4 cannot see a lost activity outbox row (a schedule-to-start timer always exists), only O1 can; I1's double-terminal form has no planted bug that reaches it; cost 17.6 ms per workflow measured.
- Next: your review of S1. Then S2 (faults, I2/I5 recorders, I6 red then ADR-030 clamp) only after approval.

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
  Full suite 487 green (common 88, server 244, sdk 84, examples 17, sim 54), one run. 17.6 ms per workflow measured at 1,000 workflows.

## Not done / open
- S1 open items: I4 is checked only on the final snapshot (sample it mid-run in S2); planted-bug seeds are recorded in `07-progress.md` but are not regression tests until S3;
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
Wait for the user to review S1. Do not start S2 unasked. Commits after `9b448ff` are not pushed.
