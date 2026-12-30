# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (checkpoint B fixes and audit done; code review findings pending your decision)

## What we are doing
Phase 2 (determinism detection, retries, timers, workflow-task failure). Plan:
`docs/superpowers/plans/2026-12-29-phase-2.md`. Three checkpoints, stop for review after each.
**Now: checkpoint A and B are built; B is waiting for review. Checkpoint C has not started.**

## Code area in focus
- Just finished: `dwe-server` (`ActivityService`, `WorkflowService`, `TimerService`, `TimerProcessor`,
  `HistoryStore.change`/`StateExtras`, V2 migration), SDK worker failure reporting, `Activity` API.
- Next: `dwe-examples` end-to-end tests with real processes (checkpoint C).

## Done
- Phase 0 and 1. CI workflow pushed; CI passed on `9b448ff`.
- Checkpoint A (`0ad9fc0`), numbers-by-value fix (`5d54641`), checkpoint B (this commit).
- Three checkpoint B bugs fixed with red-first tests (workflow-task attempt in the token, lost retry timer on
  conflict, task requeued if the start write fails); fencing audit clean. 314 tests, 0 failures. ADR-018, 019, 020.

## Not done / open
- Checkpoint C (tests 14 to 19): non-determinism e2e, always-failing activity, sleep survives a worker
  kill (fired minus started >= 5s), same key on every attempt, broken-then-fixed worker (run `RUNNING`
  throughout, delays grow), kill mid-activity (>= 2 downstream calls, exactly 1 distinct key).
  Needs: a sleep workflow, a broken-workflow mode and a holding downstream in `dwe-examples`.
- Heartbeats, activity cancel, workflow-task coalescing, per-task deadline for non-blocking loops.
- No cap on leaked workflow threads (user: counter and WARN are enough for now).
- Commits after `9b448ff` are not pushed.

## Rules in force
TDD (watch red first; mutate to prove green tests). No new dependencies without an ADR. Do not invent
schema. Stop and ask before touching a section 1 invariant. Never commit an unmeasured benchmark number.
Update `docs/07-progress.md`, run `graphify update .`, commit with the Co-Authored-By trailer.
Subagent prompts carry the graphify rule.

## Next step
Decide what to do with the code review findings (see the last 07 entry / the session report), then build checkpoint C and stop.
