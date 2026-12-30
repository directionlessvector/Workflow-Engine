# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (Phase 2 complete; README and `docs/08` brought up to date in `d033ff7`; waiting for your review before Phase 3)

## What we are doing
Phase 2 (determinism detection, retries, timers, workflow-task failure), now complete. Plan:
`docs/superpowers/plans/2026-12-29-phase-2.md`. Three checkpoints, stop for review after each.
**Now: checkpoints A, B and C are built. Phase 2 is complete; Phase 3 has not been started.**

## Code area in focus
- Just finished: `dwe-server` (`ActivityService`, `WorkflowService`, `TimerService`, `TimerProcessor`,
  `HistoryStore.change`/`StateExtras`, V2 migration), SDK worker failure reporting, `Activity` API.
- Just finished: `dwe-examples` (`scenario/`, `WorkerMain --broken`), `E2eHarness` (restartable server), `Phase2ExitTest`.
- Docs: `README.md` and `docs/08-interview-notes.md` match the tests (pitch has only proven claims; marker answer says SDK and command-applier tests only; Kafka and AWS still planned).
- Next: nothing until the user decides; Phase 3 (sharding, leases, fencing) is the next phase.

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
Wait for the user. Do not start Phase 3 unasked.
