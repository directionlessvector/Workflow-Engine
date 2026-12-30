# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (Phase 3 checkpoint A built; stopped for your review)

## What we are doing
Phase 3 (sharding, leases, failover). Plan: `docs/superpowers/plans/2026-12-30-phase-3.md` (approved with five changes).
Checkpoints A, B, C, then optional D (Kafka). **Checkpoint A is built; B has not started.**

## Code area in focus
- Just finished: `ShardManager` (multi-shard, fair share), `ShardRouter`, `LeaseRenewer`, `LeasePool`, relinquish in
  `MatchingService`/`TimerProcessor`/`HistoryStore`; fence is `FOR KEY SHARE` (ADR-022, 023, 025).
- Tests: `RenewNotBlockedByWriteTest`, `LeaseRenewerTest`, `ShardRouterTest`, `ShardManagerTest`, `RelinquishTest`, `RenewUnderLoadTest`;
  e2e harness runs on 4 shards.
- Next: nothing until the user reviews A. Then B: two servers, `owner_address` (V3), forwarding, topology.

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
- Phase 3 exit criteria are all still open; Kafka deferred to checkpoint D.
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
Wait for the user to review checkpoint A. Do not start checkpoint B unasked. Commits after `9b448ff` are not pushed.
