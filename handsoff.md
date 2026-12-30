# handsoff.md

Update this at the end of every working session, and before any stop for review. It is the
one-page answer to "where were we?". Longer history lives in `docs/07-progress.md`.

**Last updated:** 2026-12-30 (Phase 4 checkpoint S0 built, stopped at STOP S0 for review)

## What we are doing
Phase 4 plan approved with five changes (`7d5ac29`): poll and answer are separate seeded steps with tasks in flight; I4 needs work that will actually move a run
(transfer row or timer row, a scheduled event alone does not count; planted on the workflow-task transfer row); outcome check O1 against a seeded plan; D3 reading
of I2 (ADR-029, also corrects "exactly once per key" in `04-phases.md`); D2 clamp of `event_time`, to be done in S2 only after I6 is shown red, ADR-030, which must say the
clamp does not stop a skewed clock firing a timer early.
Checkpoint S0 is built: engine seams, the `dwe-sim` module, `SimCluster`, `Fingerprint`, `SeedReproducesTest`. ADR-028 and ADR-029 written.

## Code area in focus
- `dwe-server`: `IdSource` (run ids and owner id), `dwe.shard.background=false` (no renewer, acquirer or dispatcher), `Clock` and `IdSource` beans `@ConditionalOnMissingBean`.
- `dwe-common`: `Event.terminalTypes()` / `Event.isTerminal`. `dwe-sim`: `SimCluster`, `VirtualClock`, `SeededIds`, `Fingerprint`, `SimDatabase`.
- Next: your review of S0. Then S1 (workload with poll/answer steps and tasks in flight, driver, checkers I1 I3 I4 I6 I7 and O1) only after approval.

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
  `51c10af` C5, `afd5ee4` C6, `863afff` reviewer fixes, `3aa5b78` failover-test fix, `ae29d36` docs. Full suite 429 green; examples 5 of 5.

## Not done / open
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
Wait for the user to review S0. Do not start S1 unasked. Commits after `9b448ff` are not pushed.
