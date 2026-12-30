# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (Phase 3 checkpoint B built; stopped for your review)

## What we are doing
Phase 3 (sharding, leases, failover). Plan: `docs/superpowers/plans/2026-12-30-phase-3.md`.
Checkpoints A and B are built; **C (failover, scan, split-brain test) has not started.** Optional D (Kafka) is deferred.

## Code area in focus
- Just finished: `OwnerDirectory`, `ShardForwarder`, `TopologyController` (server); topology-aware `Worker`, retrying `DweClient.startWorkflow` (SDK);
  N-server `E2eHarness`, `TwoServerTest` (ADR-024).
- Review fixes done first: `FOR SHARE NOWAIT` probe restored; self-fence timed from before the acquire.
- Next: nothing until the user reviews B. Then C1 (transfer scan), C2 (failover/reload timing), C3 (split-brain test).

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
- Phase 3 exit criteria are all still open (need checkpoint C); Kafka deferred to checkpoint D.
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
Wait for the user to review checkpoint B. Do not start checkpoint C unasked. Commits after `9b448ff` are not pushed.
