# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (review findings 1, 2, 3, 5, 6 fixed; 4 and 7 deferred; waiting for your go on checkpoint C)

## What we are doing
Phase 2 (determinism detection, retries, timers, workflow-task failure). Plan:
`docs/superpowers/plans/2026-12-29-phase-2.md`. Three checkpoints, stop for review after each.
**Now: checkpoints A and B are built and reviewed; review findings are fixed or deferred. Checkpoint C has not started.**

## Code area in focus
- Just finished: `dwe-server` (`ActivityService`, `WorkflowService`, `TimerService`, `TimerProcessor`,
  `HistoryStore.change`/`StateExtras`, V2 migration), SDK worker failure reporting, `Activity` API.
- Next: `dwe-examples` end-to-end tests with real processes (checkpoint C).

## Done
- Phase 0 and 1. CI workflow pushed; CI passed on `9b448ff`.
- Checkpoint A (`0ad9fc0`), numbers-by-value fix (`5d54641`), checkpoint B (this commit).
- Three checkpoint B bugs fixed with red-first tests (workflow-task attempt in the token, lost retry timer on
  conflict, task requeued if the start write fails); fencing audit clean.
- Review of 5d54641..HEAD: livelock fixed with one pending workflow task per run (ADR-021), stale timeout timers
  ignored, requeue only on a failed start write, Error no longer kills the timer dispatcher, conflict in the
  invalid-command path is a stale task. 323 tests, 0 failures. ADR-018 to 021.

## Not done / open
- Checkpoint C (tests 14 to 19): non-determinism e2e, always-failing activity, sleep survives a worker
  kill (fired minus started >= 5s), same key on every attempt, broken-then-fixed worker (run `RUNNING`
  throughout, delays grow), kill mid-activity (>= 2 downstream calls, exactly 1 distinct key).
  Needs: a sleep workflow, a broken-workflow mode and a holding downstream in `dwe-examples`.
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
Wait for the user's go, then build checkpoint C and stop.
