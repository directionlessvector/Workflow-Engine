# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (Phase 3 checkpoint C built and verified; stopped for your review, D not started)

## What we are doing
Phase 3 (sharding, leases, failover). Plan: `docs/superpowers/plans/2026-12-30-phase-3.md`.
Checkpoints A, B and C are built. C awaits review. **Optional D (Kafka) has not started and needs your approval and ADR-027.**

## Code area in focus
- Just finished: review fixes (multi-seed client, 5 s forward deadline); C1 `TransferScanner`; C2 reload timing; C3 `SplitBrainTest`; C4 `FrozenOwnerTest`;
  C5 `FailoverCompletesWorkflowsTest`; C6 `ShardReloadBenchmark`; reviewer findings fixed (stale outbox rows deleted, being-started count, body-bounded forward).
- Verification: `clean test` 429 tests green (87/241/84/17); examples module 5 of 5 green; exit 2 p99 3.0 to 3.7 ms (target 500, MET, local container).
- Next: nothing until the user reviews C. Then D (Kafka) only if approved, or amend exit 3 to its scan form by ADR.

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

## Not done / open
- Unexplained e2e flake (1 of 11 runs): harness "server did not become healthy" though the server had started. Diagnostics added; see the last 07 entry.
- Phase 3: exits 1 and 2 are met; exit 3 is in its scan form only (broker-kill test needs D).
- Failover test flake (root-caused, test fixed): a redelivered workflow task adds one `WorkflowTaskTimedOut` to an order history. See the last 07 entry.
- Not bounded by the forward deadline: `directory.ownerOf`. `DweClient` tries its own base first. Scan query has no LIMIT.
- `Phase2ExitTest` exit 7 is skipped on a two-server cluster (it is a failover case).
- `DbTest` now stops the Spring `ShardManager` before each test (a leftover server stole shards in a later class).
- Known and not fixed: an event landing between `completeWorkflowTask`'s in-flight check and its append drops the
  worker's answer and costs about 11 s (task timeout plus backoff). Pinned by `EventLandsDuringCompletionTest`.
- Not proven end to end: schedule-to-start expiry, `sideEffect` markers (SDK tests and the server command applier only; no real server and worker run).
- Deferred review findings: (4) stale outbox rows are never deleted, (7) activity retry write has no execution-row CAS.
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
Wait for the user to review checkpoint C. Do not start D unasked. Commits after `9b448ff` are not pushed.
