# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (after commit `0ad9fc0`)

## What we are doing
Phase 2 (determinism detection, retries, timers, workflow-task failure). Plan:
`docs/superpowers/plans/2026-12-29-phase-2.md`. Three checkpoints, stop for review after each.
**Now: checkpoint A is done and waiting for review. Checkpoint B has not started.**

## Code area in focus
- Just finished: `dwe-sdk` (`internal/WorkflowReplayer`, `WorkflowContext`, `DeterministicExecutor`,
  `Workflow`) and the wire types in `dwe-common` (`TaskToken`, `PollActivityTaskResponse`,
  `IdempotencyKey`, the two `Respond...FailedRequest`).
- Next: `dwe-server` (V2 migration, activity state machine in `activity_state`, timers).

## Done
- Phase 0 and Phase 1 (exits 1 to 4 pass), CI workflow (`9b448ff`, pushed; CI passed there).
- Phase 2 checkpoint A (`0ad9fc0`): replay as event loop, `NonDeterminismException`, `now/sleep/
  randomUUID/newRandom/sideEffect`, `ActivityFailure`, destroy-safety fix for `catch (Throwable)`,
  new wire fields with golden fixtures. 237 tests, 0 failures.
- ADR-018, ADR-019. CLAUDE.md §1.2 reworded.

## Not done / open
- Checkpoint B: V2 migration (workflow-task failure count column), `RetryBackoff`, activity state
  machine with the two-connection completion-vs-retry race test, timer store and processor, failure
  endpoints, worker failure reporting, ADR-020.
- Checkpoint C: end-to-end tests 14 to 19 (non-determinism, retries, sleep survives kill, same key,
  broken-then-fixed worker, kill mid-activity with at least 2 calls and 1 distinct key).
- Worker leaves a throwing workflow, unknown type or failed activity unanswered until B.
- No cap on leaked workflow threads (counter and WARN only). Ask the user if wanted.
- `0ad9fc0` and later are not pushed yet; CI passed on `9b448ff`.

## Rules in force
TDD (watch red first; mutate to prove green tests). No new dependencies without an ADR. Do not invent
schema. Stop and ask before touching a §1 invariant. Never commit an unmeasured benchmark number.
Update `docs/07-progress.md`, run `graphify update .`, commit with the Co-Authored-By trailer.
Subagent prompts carry the graphify rule.

## Next step
Wait for the user's review of checkpoint A, then start checkpoint B with the V2 migration test.
