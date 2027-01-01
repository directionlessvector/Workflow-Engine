# 06 — Decision records

Format: context, decision, rejected alternative, consequence. The rejected alternative
is the part interviewers probe, so it is never omitted.

Append new ADRs; never edit a committed one. Supersede with a new entry instead.

---

## ADR-001 — Replay-based durability over step-table checkpointing

**Context.** Two ways to make a process crash-safe: record an event history and replay
it, or store "current step" in a table and resume with a switch statement.

**Decision.** Event history plus replay.

**Rejected.** Step-table checkpointing. It forces the workflow to be written as an
explicit state machine, which does not express loops, conditionals, or parallel
branches naturally. Developers end up hand-rolling a program counter.

**Consequence.** Workflow code reads like ordinary sequential Java, which is the whole
selling point. The cost is the determinism constraint and O(history) replay — both of
which become their own design problems (see failure modes 1 and 4).

---

## ADR-002 — Postgres as source of truth, Kafka for transport only

**Context.** Need durable history, durable task delivery, and an atomic link between
them.

**Decision.** Postgres holds history, execution state, timers, and the task outbox.
Kafka carries task transfer and is never authoritative.

**Rejected.** Kafka as the log of record. It makes conditional writes (compare-and-set
on `next_event_id`) impossible, and point lookups of a single workflow's history
require either a compacted topic or an external index. The optimistic concurrency
check is non-negotiable, so the store must support it.

**Consequence.** Postgres is the scaling bottleneck and must be sharded by partitioning
the shard space. Accepted — correctness first.

---

## ADR-003 — Transactional outbox, not dual write

**Context.** The history append and the task notification must either both happen or
neither.

**Decision.** Write the task row into `transfer_tasks` in the same transaction as the
history events. A separate processor moves it to matching. Also push synchronously
after commit, as a latency optimisation only.

**Rejected.** Publishing to Kafka inside the transaction (it is not transactional with
Postgres), and publishing before commit (produces phantom tasks for rolled-back
transactions).

**Consequence.** Tasks are at-least-once, never at-most-once. Every consumer must be
idempotent. Debezium CDC was considered as an alternative relay and rejected for Phase
1–5 as operational weight that teaches nothing extra; the poller demonstrates the same
principle.

---

## ADR-004 — Fencing tokens over distributed locks

**Context.** Exactly one process may write to a shard at a time, and a paused process
must not resume and corrupt state.

**Decision.** A lease with a monotonically increasing `range_id`, checked in every
write's `WHERE` clause.

**Rejected.** A ZooKeeper or etcd lock. A lock tells you that you *had* ownership; it
cannot stop a process that paused while holding it from writing after it expired. The
check must be enforced at the store, not at the lock service. This is Martin
Kleppmann's fencing argument and it is the correct one.

**Consequence.** No external coordination service is needed — the database is the
arbiter. Fencing protects the log but not external side effects, which is why ADR-005
exists.

---

## ADR-005 — Stable idempotency keys excluding attempt number

**Context.** Activities will be delivered more than once. Something must make a
duplicate harmless.

**Decision.** `idempotency_key = run_id || ':' || scheduled_event_id`, handed to the
activity implementation, identical across all attempts.

**Rejected.** Including `attempt` in the key. It looks reasonable and passes any test
that never retries, while silently destroying the only guarantee the key exists to
provide.

**Consequence.** Correctness depends on the downstream honouring the key. The engine
guarantees a stable key, not exactly-once effects, and the docs say so plainly.

---

## ADR-006 — Workflow task failures retry forever; activity failures do not

**Context.** A bug in workflow code makes every replay throw. A failing activity means
the outside world said no.

**Decision.** Workflow task failures retry indefinitely with backoff and leave the run
stalled but alive. Activity failures exhaust their retry policy and then fail the run.

**Rejected.** Treating both as failures. A workflow bug is fixable — failing 10,000 live
business processes because of a null pointer is far worse than stalling them until a
patch ships.

**Consequence.** Stalled workflows accumulate silently without observability, so
`workflow_task_failures_total` by workflow type is a required metric plus a stuck-run
view, not an optional one.

---

## ADR-007 — Workflow time from history, not wall clock

**Context.** `Workflow.now()` must return the same value on every replay, across
workers with skewed clocks.

**Decision.** It returns the `event_time` of the event currently being replayed.

**Rejected.** Wall clock (diverges across workers), and an NTP requirement (reduces the
probability of skew without eliminating it; determinism cannot rest on a probability).

**Consequence.** Workflow time can lag real time during a fast replay. Documented as
expected behaviour, since users do get surprised by it.

---

## ADR-008 — Single-threaded deterministic executor per workflow

**Context.** Replay must be reproducible, but workflows want to express parallel
activities.

**Decision.** One cooperative scheduler thread per cached run. Parallelism is expressed
as multiple in-flight activity commands returned from one workflow task, not as Java
threads.

**Rejected.** Letting workflow code use real threads or a reactive scheduler. Thread
interleaving is not reproducible, so replay would diverge.

**Consequence.** Workflow authors cannot use `CompletableFuture` or parallel streams.
The SDK supplies `Workflow.allOf(...)` instead, and the restriction has to be
documented prominently because people will try.

---

## ADR-009 — Runtime determinism detection, not bytecode analysis

**Context.** Non-deterministic workflow code must be caught.

**Decision.** Detect at runtime by validating returned commands against recorded
history, and fail the workflow task on mismatch.

**Rejected.** Static bytecode restriction (what Temporal does). It catches more, earlier,
but is a project in itself and would consume the time budget for the chaos suite —
which is worth more here.

**Consequence.** Some non-determinism is caught only on the replay where it diverges.
This is a stated limitation in the README rather than a hidden gap.

---

## ADR-010 — Sticky cache with a tunable timeout

**Context.** O(history) replay on every workflow task is expensive.

**Decision.** Cache the live run on the worker, route follow-up tasks to it, and fall
back to the general queue after a timeout.

**Rejected.** Always replaying from scratch (simple but slow for long histories), and
caching with no timeout (a dead worker would strand its runs forever).

**Consequence.** A direct tradeoff between steady-state latency and failover latency,
tuned by one value. Measure the curve rather than picking a number — see Phase 5.

---

## ADR-011 — Versioning strategy deferred, not designed away

**Context.** Changing workflow code breaks in-flight runs.

**Decision.** Implement `MarkerRecorded` plumbing (which makes `getVersion` possible)
in Phase 2, but defer the full versioning story. Document all three strategies and
their costs.

**Rejected.** Pretending it is solved, or building build-ID pinning before the chaos
suite exists.

**Consequence.** An honest limitation, documented in the README's non-goals. Preferable
to a half-built versioning scheme that would collapse under the first question about
draining long-running workflows.

---

## ADR-012 — The server assigns the next run id on ContinueAsNew

**Context.** `ContinueAsNewWorkflowExecution` closes the current run and starts a new
one under the same `workflow_id`. The first draft of the command carried a `newRunId`
chosen by the worker.

**Decision.** The command carries only `input`. The server generates the new `run_id`
and records it on the `WorkflowExecutionContinuedAsNew` event.

**Rejected.** A worker-supplied `newRunId`. Workflow code is replayed, and a command
that must contain a fresh UUID forces the SDK to mint one through a marker to stay
deterministic (invariant 1) — machinery that buys nothing, because the worker never
needs the id before the server has committed. It also lets a buggy or malicious worker
collide with an existing run id.

**Consequence.** The id exists only after the append commits, and is read back from
history like any other recorded fact. The command stays a pure function of workflow
state, which keeps command validation against history (invariant 5) simple.

---

## ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids

**Context.** ADR-004 chose fencing tokens enforced at the store. The first design
enforced the token with one statement: `UPDATE workflow_executions ... FROM shards s
WHERE ... AND s.range_id = :my_range_id`. Under READ COMMITTED that is unsound. The join
reads the shard row as of the statement and takes no lock on it, but the transaction
commits later. A new owner's acquire can commit in that gap, and the stale owner's
transaction then commits with a `range_id` that is no longer current: two owners have
both written. That breaks invariant 2 and I5, the exact failure ADR-004 exists to
prevent. The same draft also let one statement both acquire and renew, and left task ids
to an unspecified "per-shard sequence".

**Decision.**
1. Every history write is one transaction, in this order: (a) `SELECT range_id FROM
   shards WHERE shard_id = ? FOR SHARE`, abort on mismatch; (b) compare-and-set on
   `workflow_executions.next_event_id`; (c) insert `history_events` and `transfer_tasks`.
   The share lock is held until commit.
2. Acquire and renew are separate statements. Acquire increments `range_id` and is
   allowed when the lease has expired, or when the current owner (matching `owner_id` and
   `range_id`) rolls its own range over. Renew only extends `lease_expires_at`, and only
   where `owner_id` and `range_id` both still match.
3. `task_id = (range_id << 24) + counter`, the counter in memory, reset to 0 on each
   acquisition. If the counter is exhausted (2^24 ids), the owner runs acquire to obtain
   a new `range_id`.

**Rejected.**
- *The single `UPDATE ... FROM shards` join.* Unsound, as above. It remains correct for
  the `next_event_id` check alone, which is why step (b) is kept as a compare-and-set.
- *Raising the isolation level.* Snapshot isolation makes the check staler, not fresher,
  and the stale write never writes the `shards` row, so there is no write-write conflict
  to detect.
- *`FOR UPDATE` instead of `FOR SHARE`.* Excludes more than needed. Writers must exclude
  acquire and renew, not each other.
- *Postgres advisory locks.* Equivalent exclusion, but the lock lives apart from the row
  that carries the token. The row lock keeps token and lock on one object, with nothing
  extra to forget.
- *A renew that also increments `range_id`.* Fences the owner's own in-flight writes on
  every interval and burns 2^24 task ids each time.
- *A database `SEQUENCE` for task ids, or a persisted counter.* A shared hot object, or an
  extra write per transaction. A sequence is also unrelated to ownership, so a stale owner
  could still mint ids.

**Consequence.**
- Acquire and renew wait behind in-flight history writes, so an owner frozen mid-transaction
  holds the lock. The timeouts that bound this are in ADR-015.
- The write path must run in a real transaction. In autocommit mode `FOR SHARE` releases
  immediately and fences nothing, and nothing in the code would look wrong. A two-connection
  test (`04-phases.md`, Phase 1) is the guard.
- Task ids have gaps and are not dense. Their commit order is enforced by a per-shard
  in-process lock (ADR-015).
- Invariant 2 now holds from the first write in Phase 1, not from Phase 3.
- **Correction (2026-12-29): `lock_timeout` does not protect acquire or renew from share-lock
  starvation.** This ADR (and ADR-015 as first written) bounded acquire's wait with
  `lock_timeout = 2s` and took the share lock before the in-process lock, so several writers
  could hold or wait with share locks at once. With eight writers running continuously, the
  owner's rollover `UPDATE` hung until the test's 60 s hard timeout; `lock_timeout` did not
  fire. Observed, not instrumented: the symptom is consistent with overlapping `FOR SHARE`
  holders keeping the row share-locked, so that the exclusive lock the UPDATE needs is never
  granted. The fix removing the overlap removes the hang (eight clean runs), which is the
  evidence; Postgres's lock queue was not inspected. Fix: take the in-process shard
  lock first, before the connection and the fence, in `start` and `append`. At most one write
  then holds the share lock, and the queued UPDATE gets in between writes. Order: in-process
  lock, shard row (share), execution row. `acquire` and `renew` must not run while holding
  the in-process lock. Test: `ShardLivenessTest`. Rejected: raising `lock_timeout`
  (it did not fire, so a larger value changes nothing observed) and retrying acquire in a
  tight loop (the same overlap would starve each attempt). Phase 3 adds
  renewal, failover and stale-owner shutdown on top.
- Supersedes the mechanism in ADR-004 ("checked in every write's `WHERE` clause"). The
  decision of ADR-004, fencing at the store instead of a lock service, stands.

---

## ADR-014 — Stable event codes and explicit JSON type names

**Context.** A history is stored forever and replayed by code that did not exist when it
was written. Two identifiers of every event end up in stored data: the SMALLINT in
`history_events.event_type`, and the JSON discriminator inside the serialized event. Both
default to things that change for reasons unrelated to the data: an enum's ordinal moves
when a constant is inserted, and Jackson's default type id is a class name.

**Decision.** Both are explicit and permanent.
- Each event has a hand-assigned SMALLINT code in `EventType`, grouped by tens (lifecycle
  1-6, workflow task 10-14, activity 20-26, timer 30-32, external 40-41, marker 50) with
  room to grow. `ordinal()` is never used. A code is never renumbered, reused or retired.
- The JSON `type` is an explicit string per event (`"WorkflowExecutionStarted"`), declared
  with `@JsonSubTypes`, never a class name. Commands follow the same rule.
- Both are pinned by tests that must not be "fixed" by editing the expected values:
  `EventTypeCodesTest` pins every code and name and checks codes are unique, and golden
  JSON fixtures pin the serialized shape (including ISO-8601 instants and durations).

**Rejected.**
- *`ordinal()` or declaration order as the code.* Inserting an event in the middle of the
  enum silently renumbers every event after it, and every stored row now means something
  else.
- *Jackson `Id.CLASS`, or names derived from the Java class.* Renaming or moving a class
  orphans every stored history. Refactoring should be free; it must not touch the format.
- *A round-trip test alone.* Both sides of a round trip change together, so a renamed
  field or a changed date format passes. Golden fixtures are what fail.

**Consequence.** Adding an event means a new constant with a new code, a new `@JsonSubTypes`
entry, and new rows in the pinning table. Changing an existing event's fields is a format
change for stored histories and needs its own decision, and Jackson currently rejects unknown
properties, so even adding a field breaks older readers. That policy is still open
(`07-progress.md`).

---

## ADR-015 — Start path, per-shard write lock, lease timings, shard bootstrap

**Context.** ADR-013 fixed the fencing protocol but left four things open: a new execution
has no `workflow_executions` row for step (b) to compare-and-set; task ids only commit in
order if writes to a shard are serialised, which was an assumption rather than a mechanism;
the timeout values were unchosen; and nothing created the shard rows.

**Decision.**
1. **Start path.** Fence, `INSERT` the execution row (`next_event_id = 3`), then append
   events 1 and 2 with the workflow transfer task. On a unique violation (`23505`), roll
   back and look up the execution by `(shard_id, start_request_id)`. Found: return that run
   (idempotent retry). Not found: it was `ux_exec_running`, so the answer is "already
   running". The violated constraint's name is not used to decide.
2. **One in-process lock per shard**, taken first in every write and released after commit
   or rollback. *Amended 2026-12-29:* this said "just before the first `task_id`, after the
   database share lock". That order let share locks overlap and starved acquire; see the
   correction under ADR-013. Lock order is the in-process lock, the shard row's share lock,
   then the execution row.
3. **Timings.** Lease TTL 30 s; renew every 10 s; `lock_timeout` 2 s on acquire;
   `idle_in_transaction_session_timeout` 10 s on the server's connections.
4. **Bootstrap.** The server creates shard rows at startup with `INSERT ... ON CONFLICT DO
   NOTHING`, in a transaction separate from the first acquire.

**Rejected.**
- *Deciding on the violated constraint's name.* A retry of a start whose run is still
  running violates both unique indexes, and which one Postgres reports first is not
  specified. Trusting `ux_exec_running` would reject an idempotent retry.
- *`INSERT ... ON CONFLICT DO NOTHING` for the start.* It cannot say which index conflicted.
- *Leaving commit order to "one writer per shard".* An untested assumption. The lock is
  explicit and has a failing-first test.
- *A database lock for commit order.* One owner holds a shard, so an in-process lock is
  enough, and a database lock would be held across round trips for nothing.
- *An idle-in-transaction timeout at or above the lease TTL.* A frozen owner's lock would
  outlive its lease and failover would wait on it.
- *Renewing every 30 s, or on the TTL itself.* No margin for a single missed renewal. Every
  10 s tolerates two.
- *Seeding shard rows in a migration.* The shard count is deployment configuration (4
  locally, 512 on AWS), so a migration cannot know it.

**Consequence.**
- A frozen owner's session is killed about 10 s after its last statement, before its lease
  can expire, so failover time is the lease TTL, not the lock.
- The idle timeout is set on the connection, not the database. Write transactions must not
  wait on anything but the shard lock, and must not make network calls.
- The tail of every write to a shard (allocation through commit) is serial. That is a
  throughput cost, accepted under invariant 8.
- A restarted server waits up to 30 s for the previous owner's lease before its acquire
  succeeds. The values are configurable, and tests shorten them.
- The "still open" and "not chosen" notes in the progress log for these four items are
  resolved by this decision.

---

## ADR-016 — Transfer task lifecycle: delete at Started, reload at startup

**Status.** Accepted (Phase 1).

**Context.** `02-data-model.md` said a `transfer_tasks` row is deleted "once pushed to matching
and acknowledged". Matching is in memory in Phase 1, and the Kafka scan that would re-find
unpushed rows is Phase 3. A server that crashes after committing a task but before a worker
polls it would lose the task: the row is gone or never re-read, and the run waits forever.

**Decision.**
1. A `transfer_tasks` row is deleted only inside the transaction that appends the task's
   Started event (`WorkflowTaskStarted` or `ActivityTaskStarted`).
2. Pushing to matching never deletes anything. Matching is a cache of the table.
3. At startup, after acquiring the shard, the owner loads every remaining row into matching
   in `task_id` order.
4. A task whose run is closed, missing or no longer at the matching `next_event_id` is
   dropped from memory when polled. Its row is left in place; cleaning those rows up is
   the transfer processor's job in Phase 3.

**Rejected.**
- *Delete on push.* Loses the task if the process dies between commit and poll.
- *Delete on ack from the worker.* The ack is a second write path with its own failure
  window, and a task would be delivered again after it had already started.
- *A periodic scan now.* It is the Phase 3 design (ack levels, Kafka) and would be built
  twice. Reloading at startup covers the restart case, the only one in Phase 1's exit tests.

**Consequence.**
- Committed-but-unpolled and handed-out-but-not-started tasks survive a restart
  (`TransferTaskRecoveryTest`).
- **Not covered:** a task handed out after its Started event committed. If the worker dies
  then, no row remains. Timeouts redeliver it in Phase 2: a workflow task that is started
  and never answered, and an activity that throws or is killed mid-run.
- Duplicate delivery is impossible within one process because loading happens before any
  poll is served; across owners the fence makes the old owner's writes fail.

---

**Amended by ADR-018 (Phase 2).** For activities the row is no longer deleted by an
`ActivityTaskStarted` append: the poll records the start in `activity_state` and deletes the row in that
same fenced transaction, and `ActivityTaskStarted` is appended with the final outcome. A worker that
dies after the poll is now recovered by the start-to-close timer, which closes the gap this ADR left.

---

## ADR-017 — SDK/server transport: HTTP/JSON long poll on the JDK HttpClient

**Status.** Accepted (Phase 1).

**Context.** The SDK and the server meet only over the types in `dwe-common` (CLAUDE.md §4).
Phase 1 needs a transport for start, long-poll for workflow and activity tasks, and the two
responses. The rule is no new dependency beyond Spring Boot, Flyway, Postgres, Jackson, JUnit
and Testcontainers without an ADR line saying what it replaced.

**Decision.** Plain HTTP with JSON bodies, serialized by the shared `DweJson` mapper.
The server exposes `/api/...` endpoints through Spring MVC (already present); the SDK calls
them with `java.net.http.HttpClient` (JDK). Polls are long polls: the server holds the request
up to `dwe.matching.poll-timeout` (default 30 s) and answers 204 when nothing arrived. The SDK's
request timeout must exceed that. **No dependency is added.**

**Rejected.**
- *gRPC.* A new dependency family plus code generation, for a wire format that would duplicate
  the records already in `dwe-common`.
- *Spring `RestClient` in the SDK.* It would pull Spring into the SDK and blur the module
  boundary the SDK exists to keep.
- *Kafka as the worker transport.* Kafka is for task transfer inside the server (ADR-002), and
  a worker poll needs request/response.
- *WebSocket or SSE.* Long poll gives the same behaviour for one request in flight per poller
  without connection-state handling.

**Consequence.**
- One server thread is held per waiting poller. Fine for Phase 1; the Phase 5 backpressure work
  revisits it.
- A client that dies leaves its poll waiting on the server until the poll timeout. A task handed
  to that dead poll, after its Started event has committed, has no row left to recover it. The
  worker-kill test waits the (shortened) timeout out before starting the new worker; Phase 2's
  timeouts are the real fix.
- Error bodies are `ErrorResponse(code, message)` with stable codes (`ALREADY_RUNNING`,
  `REQUEST_ID_CONFLICT`, `STALE_TASK`, `INVALID_COMMAND`, `SHARD_LOST`).
- The end-to-end tests launch the server's bootJar and workers as OS processes, so a worker can
  be `SIGKILL`ed; the build makes `dwe-examples` tests depend on `:dwe-server:bootJar`, but no
  server code is on the examples' classpath.

---

## ADR-018 — Activity state machine: retries live in `activity_state`, not in history

**Context.** Phase 2 adds activity retries and timeouts. Something durable must remember the attempt
number and when the next attempt is due, and it must survive a server or worker crash. Invariant 2
as first written ("every history write is doubly conditional on `range_id` and `next_event_id`")
cannot cover a retry decision that appends no event.

**Decision.**
1. Retry bookkeeping is server state in `activity_state` plus timers. Every transition
   (complete, fail, time out, retry fire) updates `activity_state` **conditionally on `attempt`
   and `state`**, in the same transaction as everything else it does, fenced on `range_id`, and
   rolls back on 0 rows. Two racing transitions (a completion and a start-to-close retry) are
   decided by that row: exactly one wins, proven with two real connections.
2. CLAUDE.md §1.2 is reworded: *every history append is conditional on `range_id` and
   `next_event_id`; every other state change is fenced on `range_id` and conditional on its own row.*
3. **`ActivityTaskStarted` is not appended at poll.** The poll records the start and the attempt in
   `activity_state` and deletes the transfer row in that same transaction (this amends ADR-016: the
   row is deleted by the transaction that marks the attempt started, which for activities is an
   `activity_state` update, for workflow tasks still the `WorkflowTaskStarted` append).
   `ActivityTaskStarted(attempt)` is appended together with the final outcome
   (`Completed`/`Failed`/`TimedOut`). Intermediate failed attempts are not events.
4. The idempotency key is `IdempotencyKey.of(runId, scheduledEventId)` and takes no attempt
   (invariant 4); the task token carries the attempt so a late report from an earlier attempt is
   refused with `STALE_TASK`.
5. `startToClose` is required (with a default) so no activity can strand.
6. A workflow task that keeps failing records only its **first** consecutive `WorkflowTaskFailed`; the
   consecutive-failure count lives in a column (V2 migration), so a failing run's history stops growing.

**Rejected.**
- *Append an event for every attempt and every retry decision.* Keeps invariant 2 literal, but puts
  retry noise in every history and needs a "final or not" flag on every failure event. A workflow
  that retries for an hour would replay thousands of events that mean nothing to it.
- *Retry in the worker.* A worker-side loop dies with the worker, which is exactly the crash this
  design exists to recover from.
- *Append `ActivityTaskStarted` at poll (as Phase 1 does).* Costs one history append, one CAS and one
  workflow-visible event per attempt for information no workflow code reads.

**Consequence.** Crash detection latency equals `startToClose` (no heartbeats in Phase 2). A
duplicate side effect stays possible; the downstream must honour the key. The state machine is
built in checkpoint B; checkpoint A (SDK) only fixes the wire shape (`TaskToken.attempt`,
`PollActivityTaskResponse.idempotencyKey/attempt`, the two `...Failed` requests).

**Note (2026-12-30, S2b): an answer past its deadline but before the timer fires is accepted.** The deadline is not checked anywhere; only the timer's firing changes the
activity row, and `requireAttempt` compares state and attempt, never the clock. So a worker that answers 11 s into a 10 s start-to-close, before the timeout timer has run, completes the
activity (and the completion cancels the timer); after the timer fired, the same answer is refused with `STALE_TASK`, and an answer for an earlier attempt is refused even while the next
attempt is in flight. Pinned by `AnswerAfterDeadlineTest` (characterised, unchanged).
*Why it is safe:* the answer is applied only if the row is still `(STARTED, this attempt)`, and the update is a compare-and-set on exactly that, so exactly one of {this answer, the
timeout} wins and the loser is refused; the work was done once by this attempt and nothing else can close the activity afterwards.
*What a worker must not assume:* that `startToClose` is a hard deadline for its answer (it is "the server will give up after about this long", the answer may still win), that an answer
which returned success means no timer fired (it means the timer did not fire first), or that a refusal means its side effect did not happen (it may have; the key is for the downstream to deduplicate).
No code change; a hard deadline would make acceptance depend on the server's clock, which is the skew question ADR-030 will address for event times.

---

## ADR-019 — Replay is an event loop over workflow tasks; time and determinism come from the log

**Decision.** `WorkflowReplayer` walks history one workflow task at a time. A task is a round if it
completed or is the last one; failed and timed-out tasks recorded nothing and are skipped. Per round:
the effects visible before that `WorkflowTaskStarted` (activity outcomes, fired timers) are applied,
`Workflow.now()` becomes that event's time (invariant 7), the **same** coroutine is resumed, and the
commands it produced are compared to the command events recorded after that task's
`WorkflowTaskCompleted`. Any difference is `NonDeterminismException` (invariant 5): no commands are
returned, nothing is appended. The last round's commands are the result.
`randomUUID`/`newRandom` are seeded from the run id and a call counter; `sideEffect` runs once and
records a `SideEffect` marker. A destroyed coroutine that swallows the unwind is parked after 16
re-blocks, counted and logged at WARN (`WorkflowReplayer.abandonedThreads()`), and cannot emit commands.

**Rejected.**
- *Match calls to history by lookup and replay once at the end (Phase 1).* Cannot give `now()` a
  per-task value and cannot see a divergence, only a missing result.
- *Detect divergence on the server.* The server has no workflow code; it can only check commands
  structurally. The SDK is the only party that can compare code with history.
- *Kill the workflow thread (`Thread.stop`/interrupt) when it swallows the unwind.* Not possible on
  Java 21 without `Thread.stop` (removed); parking is the only safe way to give the driver its thread back.

**Consequence.** A workflow that loops forever without ever blocking cannot be stopped; a per-task
deadline in the worker is future work. One thread leaks per swallowing workflow per replay.

---

## ADR-020 — Workflow-task failure, timeouts and the timer processor

**Decision.**
1. **A workflow task that fails or times out is retried forever and never fails the run** (invariant
   6). A failure comes from the worker (`/workflow-tasks/fail`: workflow code threw, unknown type,
   non-determinism) or from the server (an invalid command batch, or the WORKFLOW_TASK_TIMEOUT timer, 10 s,
   for a worker that went silent). Both go through one path: the retry delay is
   `initial * 2^(n-1)` (1 s, capped at 60 s, unlimited attempts), armed as a WORKFLOW_TASK_RETRY timer
   (kind 7).
2. **Only the first consecutive failure is appended** (`WorkflowTaskFailed`/`WorkflowTaskTimedOut`);
   `workflow_executions.wt_failures` counts the rest and sets the backoff. A retry re-delivers the
   same task: no new `WorkflowTaskScheduled` or `Started`, and the eventual `WorkflowTaskCompleted`
   carries the original scheduled id. The replayer pairs a task's start with its completion by that id,
   so `now()` for the round is the first attempt's `WorkflowTaskStarted` time. A failing run's
   history stops growing; the run stays `RUNNING`.
3. **Invalid commands fail the task** instead of leaving it started (HTTP 400 is still returned,
   nothing from the batch is appended).
4. **Timers are rows first.** `timer_tasks` is the authority; a handler deletes the row in the same
   fenced transaction as its effect, and a firing whose row is gone (`TimerGoneException`) does
   nothing. The in-memory `TimerProcessor` is a min-heap with one dispatcher thread, rebuilt from the
   table at startup (`ShardManager.start`). A timer fires at or after its time, never before; a
   handler that throws is retried after 1 s.

**Rejected.**
- *Append every failed attempt.* Unbounded history for a run with a bug in it, replayed on every
  later task; contradicts "stops growing".
- *A periodic scanner instead of per-timer rows in memory.* Latency tied to the scan period, and the
  scan would race the handlers. (The processor does reload the table, but only at startup.)
- *A hashed timing wheel.* The docs said wheel; at one shard and thousands of timers a heap has the
  same behaviour with less code. Revisit with a measurement in Phase 5, not before.
- *Retry the workflow task in the worker.* Dies with the worker, which is the case being recovered.

**Consequence.**
- ~~If an activity completes or a timer fires while a task is failing, the server schedules a second
  task.~~ Wrong, and worse than "not coalesced": it livelocked the run (the review found it). Fixed
  by ADR-021.
- A worker stuck in an infinite loop that never blocks holds its task until the timeout fires, then
  the task is retried by another worker with the same result. Detecting it needs a per-task deadline
  in the worker (not built).
- The task timeout (10 s) is not extended while the worker is still replaying; a very long replay
  would time out. Heartbeats for workflow tasks are future work.

---

## ADR-021 — At most one pending workflow task per run

**Context.** Review of checkpoint B found a livelock. An activity completion or a firing timer always
appended its event and scheduled a workflow task. If a task was failing or in flight at that moment, a
second task existed. Staleness was judged by "the last history event is this task's Started/Failed
event", which the new event had falsified, so every answer to the first task was refused as stale, its
timeout fired, and the run retried forever with no progress (invariant 6 turned against itself).

**Decision.**
- A task is **pending** from its `WorkflowTaskScheduled` until its `WorkflowTaskCompleted`; failures
  and timeouts do not end it. A run has at most one. `HistoryStore.workflowTaskStatus` reads this from the
  latest Scheduled/Started/Completed events (no new column, no migration).
- An event that wakes the workflow (activity outcome, user timer, schedule-to-start timeout) is appended
  and schedules a task **only if none is pending** (`WorkflowTaskScheduling.scheduleUnlessPending`).
- On `WorkflowTaskCompleted`, if events arrived after the task's `Started` event (excluding the
  task's own first `WorkflowTaskFailed/TimedOut` record) and the commands do not close the run, the same
  transaction appends `WorkflowTaskScheduled` and its outbox row. The successor therefore sees what the
  answering worker did not.
- "Is this the task in flight" is: it is the pending task, it has a Started event, and the token's
  attempt equals `wt_failures + 1`. It no longer looks at the last event, so events appended meanwhile do
  not make a live task look stale. Delivery uses the same pending test and retries on a conflicting
  append instead of calling it stale, because a conflict can now be a legitimate arrival.
- A workflow-task timeout timer is honoured only if its scheduled event id is the pending, started
  task and its attempt is `wt_failures + 1`; any other is discarded.

**Why this is safe for replay.** The SDK applies the effects that precede each `WorkflowTaskStarted`
(ADR-019). An event that arrived after Started and before `WorkflowTaskCompleted` is applied at the
successor's round, which is exactly when the worker first sees it, so live execution and replay agree.

**Rejected.**
- *Make `inFlight` tolerate later events and keep scheduling a task per event.* Several tasks race for one
  history; the second answer is stale by construction, so it wastes a round trip per event and amplifies
  retries under load.
- *Reject the completion when events arrived (Temporal's approach), forcing the worker to replay.* Costs
  a failed round trip and a worker retry for the common case; scheduling the successor in the completion
  transaction needs neither.
- *A `pending_wt` column on `workflow_executions`.* Cheaper to read, but a second copy of a fact the
  history already holds, and a migration to keep in step. The query is three index-ordered rows.

**Consequence.** No §1 invariant changes. Invariant 3 is preserved: the successor's Scheduled event and
outbox row are in the completion's transaction. Workflow-task timeout timers are cancelled by
(kind, scheduled event id); a leftover is now harmless instead of corrupting the failure count.
Cost: one extra indexed read per waking event.



## ADR-023 — Fence with `FOR KEY SHARE`, acquire with `FOR UPDATE`, renew stays a plain UPDATE

**Status:** accepted 2026-12-30 (Phase 3, checkpoint A1). Amends ADR-013 and ADR-015: the fence's lock mode
changes, the order of statements and the in-process lock do not.

**Problem.** With the Phase 1 fence (`FOR SHARE`), lease renewal is an `UPDATE` of the shard row and
needs `FOR NO KEY UPDATE`, which conflicts with `FOR SHARE`. A renewal therefore waits for every open
history write. Phase 3 renews on a timer; a slow write (a stalled client, a long commit) would make a
healthy owner miss its renewals and lose a shard it is using.

**Decision.**
- The fence is `SELECT range_id FROM shards WHERE shard_id = ? FOR KEY SHARE`. It conflicts with `FOR UPDATE`
  only (not with `FOR NO KEY UPDATE`), and the write still holds it to commit.
- Acquire runs `SELECT ... FOR UPDATE` on the shard row first, then the existing conditional `UPDATE`. `FOR UPDATE`
  conflicts with `FOR KEY SHARE`, so acquire still waits for every open write, and a write that arrives
  while an acquire is uncommitted waits and then reads the new `range_id`: the fencing argument of ADR-013 is
  unchanged.
- Renew stays a plain `UPDATE` (it does not change a key column, so it takes `FOR NO KEY UPDATE`).
  It no longer waits for writers. It runs with `lock_timeout` and reports `LeaseBusyException` rather than hanging.
- Acquire first reads expiry and ownership **without a lock**. A standby polling a live lease returns empty at once
  and never takes the exclusive lock, which would otherwise stall the owner's writers every poll. The conditional
  `UPDATE` repeats the test under the lock, so a race on the pre-check costs a wasted lock, never correctness.

**Tests.** `RenewNotBlockedByWriteTest`: renew returns while a write is open but acquire still waits;
a fence arriving during an uncommitted acquire blocks and reads the new `range_id`; an acquire against a live lease
does not wait. Each was made red by one mutation: removing `FOR UPDATE` from acquire, fence back to `FOR SHARE`,
and removing the pre-check. The Phase 1 negative controls in `ShardFencingTest` still fail their wrong implementations.

**Rejected.**
- *Keep `FOR SHARE`, renew on its own table.* Works, but adds a table and a second source of truth for liveness.
  Kept as the fallback if Postgres lock behaviour ever contradicts the above.
- *`FOR UPDATE` fence.* Serialises writers on the row with no gain (ADR-013).
- *Lengthen the TTL or retry renewals harder.* Hides the wait instead of removing it (invariant 8).

**Consequence.** No §1 invariant is weakened. Invariant 2 holds by the same mechanism with a narrower lock mode.

## ADR-022 — Routing by FNV-1a, a fixed shard count, and fair share for one TTL

**Status:** accepted 2026-12-30 (Phase 3, checkpoint A3).

**Routing.** `shard = Long.remainderUnsigned(fnv1a64(utf8(workflow_id)), N)`. The function is pinned by test vectors
computed independently of the Java code (N = 4 and 512, including a hash with the top bit set and a non-ASCII id).
`N` (`dwe.shard.count`) is fixed for the life of the data: a different `N` puts stored workflows on the wrong shard,
so `ShardBootstrap` refuses to start when the table already holds a different number of rows (`ShardCountMismatchException`).

**Fair share.** For one lease TTL after `ShardManager.start`, a server holds at most `ceil(N / dwe.cluster.size)`
shards, counting unowned *and* expired ones. After that window there is no cap, so a lone survivor takes everything.
The window is measured on the server's monotonic clock from its own start.
A full restart is the case this exists for: every lease has expired, every server sees every shard as acquirable, and without
the cap the quickest takes all of them. Tests: `twoFreshServersSplitTheShards`, `aFullRestartStillSplitsTheShards`,
`aLoneServerEndsUpOwningEverything`, `aSurvivorAbsorbsADeadPeersShardsAfterItsWindow`.

**Rejected.**
- *`String.hashCode() % N`.* Specified only for Java strings, weak low bits, and a negative remainder to remember.
- *Consistent hashing / virtual nodes for a changeable N.* Moving workflows between shards means moving history; out of scope
  for this project, and the fixed count makes the failure (a wrong `N`) loud instead of silent.
- *A cap on unowned shards only.* After a full restart every shard is expired, not unowned, so the cap would not apply
  at the moment it matters.
- *A permanent cap, with rebalancing when a peer returns.* Rebalancing needs a handoff protocol (release, then acquire)
  and is its own source of fencing bugs; a returning server simply takes what is free (no rebalancing).

**Consequence.** No §1 invariant changes. A server that is started alone in a cluster of two serves at most half the
shards for the first TTL; that is the cost of splitting correctly.

## ADR-025 — A server relinquishes a lost shard; it does not shut down

**Status:** accepted 2026-12-30 (Phase 3, checkpoint A4). Amends the wording in `01-architecture.md` and `03-failure-modes.md` §3
("shuts down its workers").

**Triggers.** (1) a write is rejected by the fence (`FencedException`: another owner holds a higher `range_id`);
(2) a renewal returns false; (3) the self-fence: `ttl - ttl/6` since the last successful renewal was **sent**
(not since it returned: the database extends the lease from when it ran the UPDATE, so timing from the return could
outlive the lease). An unreachable database is not a loss by itself, but the self-fence still applies.

**Action.** `ShardManager.relinquish` marks `ShardContext.lost` first, then drops the shard's tasks from `MatchingService` and
its timers from `TimerProcessor`, stops renewing it and forgets it. Consequences, each pinned by `RelinquishTest`:
- `HistoryStore` checks `lost` after taking the in-process write lock and before taking a connection, so a write queued
  behind one already past its fence is refused; the one already past the fence is not interrupted and commits, because its
  owner held the shard when it fenced (the fence is what makes that safe).
- `MatchingService` and `TimerProcessor` refuse late pushes for a dropped shard, so a task requeued after a failed start
  is not resurrected; a timer whose handler is fenced or not owned is dropped, not retried every second forever.
- A poll that draws a task of a shard lost in the meantime treats it as the new owner's, not as an error.
- Other shards are untouched.

**Rejected.**
- *Shut the whole process down.* One lost shard would take every shard the server holds with it, and a restart reloads them all.
- *Interrupt writes in flight.* A write past its fence is correct; aborting it could only lose work.
- *Requeue handed-out tasks and let the fence reject them.* Both owners would then hold the task.

**Consequence.** No §1 invariant changes. Invariant 2 still rests on the DB fence alone; relinquishing is the server's
courtesy to itself, not what makes writes safe.

## ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag

**Status:** accepted 2026-12-30 (Phase 3, checkpoint B2).

**Decision.**
- Acquire writes `shards.owner_address` in the same statement that takes the lease (V3). `OwnerDirectory` reads the live rows
  (lease not expired, address present) and caches them for `dwe.directory.max-age` (1 s) or until invalidated.
- Shard-keyed writes (`start`, and `complete`/`fail` of workflow and activity tasks, routed by the **token's** shard) are served by
  any server: the owner handles them, any other sends them one hop to the owner with header `X-DWE-Forwarded` and passes the
  owner's answer through. `getHistory` is a read of the database and is served by any server without forwarding. Polls are not forwarded
  (workers poll each owner directly, B3).
- **Forwarding is decided from the server's local ownership flag, never from the directory.** A server that still believes it owns a
  shard handles the request itself and lets the database fence decide (so a frozen owner that wakes up is rejected by the fence, not
  silently redirected).
- A forwarded request that reaches a non-owner is answered 421 `NOT_SHARD_OWNER` and never forwarded again (no loops).
  After a 421 from the owner, the directory entry is invalidated and the request is sent once more; a second refusal, no live owner,
  or an unreachable owner is 503 `SHARD_UNAVAILABLE` with `Retry-After: 1`. `FencedException` stays 503 `SHARD_LOST`.

**Rejected.**
- *Redirect (307) to the owner.* Clients would need to follow redirects with a body and keep the owner's address; workers and
  the SDK client are deliberately thin.
- *A service-discovery system or gossip.* A new dependency for a fact the database already holds, and a second source of truth for who owns what.
- *Forward whenever the directory names another server.* It would make a stale owner forward away a request it should have let the fence reject,
  hiding exactly the split-brain case Phase 3 exists to prove.
- *Forward by retrying until success.* Unbounded; the client already retries with the same request id.

**Consequence.** No §1 invariant changes: routing is a hint, and every write is still fenced on `range_id` and conditional on `next_event_id`.
Cost: one extra HTTP hop for requests that land on the wrong server; the address column is a hint that can be stale for up to the cache age.

**Amendment (Phase 3 checkpoint B review): the forward has a deadline.** The first version retried once after a 421 and failed at once on
no owner or a dead connection, with a 30 s send timeout. It is now one deadline, `dwe.forward.deadline` (default 5 s, plan Q1), covering
every lookup, send and wait. Inside it, outcomes that prove the owner did not process the request (no live owner, a refused connection or
connect timeout, a 421, a directory entry naming this server) are retried with backoff 100 ms doubling to 1 s, re-reading the directory
each time, so a failover that completes within the window is invisible to the caller. An outcome that may be a commit (a read timeout,
a reset connection) is not retried by the forwarder: it answers 503 `SHARD_UNAVAILABLE` + `Retry-After: 1` and the caller's retry is the
safe one. *Rejected: retrying ambiguous outcomes in the forwarder.* A start with no request id could then start a second run.
Safety of the caller's retry is pinned by `RetryAfterCommitTest`: a repeated start returns the same run, a repeated workflow-task
complete or fail and a repeated activity fail are 409 `STALE_TASK`, and the stored state is identical before and after.

## ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap

**Context.** A task is pushed to matching after commit and loaded when a shard is acquired. Nothing re-found an outbox row whose push
was lost while the process lived. Phase 3 also promised a reload time (exit 2) and needed a definition of it.

**Decision.**
1. `TransferScanner` runs per server over the shards it owns. Each pass reads the shard's remaining `transfer_tasks` rows older than
   `dwe.transfer.scan-age` (2 s, by the database's clock) and queues each one matching does not already hold: queued, or handed to a poller
   whose start write has not finished (`MatchingService` keeps a set of queued refs and a count of being-started refs; the poll loops
   release in `finally`). `shards.transfer_ack_level` stays unused. Rows are deleted by the transaction that appends the Started event
   (ADR-016), so what remains is what still needs delivering. A start that finds its row **stale** (run closed, task moved on) now deletes the
   row in a fenced one-row transaction; without that the scan would re-queue it every pass for the life of the run (found in review).
2. Reload time is the interval from the lease being ours to the shard being published as serving: outbox load, timer load, matching and
   heap rebuild, context swap. It is taken with `System.nanoTime` in `ShardManager.adopt`, kept as `ShardReload` (with the per-phase split),
   logged as `shard_reload_ms`, and measured by `ShardReloadBenchmark` over 200 reloads of a 1,000-execution shard built through the service API.
   It excludes failure detection and the lease wait; the failover time seen by a client (the TTL plus a tick) is a different number.

**Rejected.**
- *An ack level with a scan from it (Cadence-style).* A stored high-water mark must be advanced past rows that are still undelivered or
  re-scanned, and it adds a write on the hot path. The row's own deletion already says "delivered", so the mark has nothing to add.
- *Scanning every row with no age filter.* It would race a push that is about to happen and queue every fresh task twice.
- *Measuring reload from the failure or from the lease wait.* Those are the TTL, which is a configuration, and would hide the code under test.

**Consequence.** No §1 invariant changes. The scan only pushes in memory from rows that exist; it writes nothing, except the stale-row delete, which is
fenced on `range_id` like every other state change. Cost: one indexed read per owned shard per second.

## ADR-027 — Exit 3 is amended to its scan form; Kafka is deferred, not cut

**Context.** Phase 3 exit 3 read "killing the Kafka broker does not lose tasks, the outbox scan recovers them". With owner-local matching (ADR-024)
Kafka would mostly carry a task from an owner to itself, and the plan (`2026-12-30-phase-3.md`, question 5) already named the scan, not the broker, as the part
that makes delivery safe. The scan is built (ADR-026); Kafka needs two dependencies (`kafka-clients`, the Testcontainers Kafka module), each of which needs its own ADR.

**Decision.** Exit 3 now reads: *a lost delivery path loses no tasks; the outbox scan recovers them.* It is met by `TransferScannerTest` (a task whose push was lost
is found again; a queued or being-started task is not duplicated) and `FailoverCompletesWorkflowsTest` (tasks and timers held only in a killed server's memory are
rebuilt by the new owner, killing each server in turn). Kafka is **deferred, not cut**: README and `08-interview-notes.md` keep it marked planned, `04-phases.md` keeps the bullet
with a "deferred" note, and the broker-kill test returns with it. When it is built it needs ADRs for each new dependency and must publish only after commit, from the
transfer processor, never inside a transaction (invariant 3).

**Rejected.**
- *Cutting Kafka from the project.* It stays on the roadmap and in the README stack line as planned; the resume claim "task transfer through Kafka" must not be made until it ships.
- *Keeping exit 3 unchanged and leaving it unmet.* An exit criterion that cannot be met without a decision to build something should be amended by a decision, in the open.
- *Building Kafka now to satisfy the original wording.* It adds two dependencies and a broker to every test run to demonstrate a delivery path that the scan already makes safe.

**Consequence.** No §1 invariant changes. What the project can no longer claim until Kafka exists: that a broker outage was survived. What it can claim: the delivery path in
memory is a cache of the outbox, and losing it, by a dropped push or a killed process, is recovered.

## ADR-028 — What a simulation seed reproduces, and the seams that make it so

**Context.** Phase 4 needs failures that reproduce "exactly from a seed" (`04-phases.md`), but the engine runs on real Postgres, real threads and
the database's own clock. Full determinism of all of that is not available for free. The plan is `docs/superpowers/plans/2026-12-30-phase-4.md`.

**Decision.** `dwe-sim` drives the real service classes serially: one driver thread, a virtual clock per server, ids drawn from the seed, every
background thread off (`dwe.shard.background=false`, `dwe.timer.dispatcher=false`, `dwe.transfer.scan-enabled=false`), and a real Postgres reset between
runs. A seed fixes the workload, the fault schedule, the order of engine calls, virtual times and ids, therefore event ids, types, times and payloads. The proof is a
fingerprint (a hash of every history) that must be equal across two runs of one seed (`SeedReproducesTest`), shown able to fail by planting a wall clock, random ids, and
a `UUID.randomUUID()` in the engine itself.

A seed does **not** reproduce: thread interleavings inside the engine (matching, the scan against pollers, forwarder retries), Postgres lock waits and the moment a lease expires
relative to an open transaction, HTTP and the SDK worker's poll loops, wall-clock durations and database-stamped columns. Those are covered by named tests that already exist
(`TransferScannerTest`, `ForwardDeadlineTest`, `ShardFencingTest`, `SplitBrainTest`, `FrozenOwnerTest`, `TopologyPollingTest`). The owner id is not part of the fingerprint
(it is never written to history); it is seeded anyway so the shards table repeats.

The engine seams, each a no-op at production defaults and proved so by the full suite: `IdSource` (random in production, seeded in the sim) used for run ids and the owner id;
`dwe.shard.background` (default `true`; `false` starts no renewer, watchdog, acquirer or dispatcher, and the driver calls `acquirePass`, `renewNow`, `checkSelfFenceNow`);
the `Clock` and `IdSource` beans are `@ConditionalOnMissingBean` so a context can supply its own; `Event.terminalTypes()` / `Event.isTerminal`, the one list of closing events.

**Rejected.**
- *A simulated store and scheduler* (the store behind an interface, an in-memory model of the conditional writes and lock behaviour, virtual threads). About three weeks, and the sim would
  test a model of `FOR KEY SHARE`, transaction atomicity of append plus outbox (invariant 3) and the conditional `UPDATE` instead of the SQL. It breaks CLAUDE.md §5 (no mocked database on the history path).
- *A seeded schedule over real threads and HTTP.* The schedule repeats, the interleaving does not, so a failure reproduces only sometimes, and 10,000 workflows is not reachable in real processes.

**Consequence.** No §1 invariant changes. Cost: the sim cannot find a bug that needs two live connections at the same instant; the end-to-end layer and the named tests carry that.
A failure from a real-process run is scenario-reproducible, not seed-reproducible, and the report says so.

**Amendment (checkpoint S1): the sim does not depend on real time.** S0 left three wall-clock dependences; S1 removes them, each with a red-first test
(`RealTimeIndependenceTest`: two servers, one seed, a run with real pauses of 2.5 s and 31 s inserted must give the same fingerprint and trace; it failed on both the
scan count and an unforced takeover before the change).
- *Lease TTL and the fair-share window never lapse on real time.* The sim sets `dwe.shard.lease-ttl=3650d`, so `lease_expires_at` (stamped by the database clock) never passes by itself.
  A takeover happens only when the driver calls `SimCluster.expireLease(shard)`. The fair-share window is measured in `ShardManager` nanos.
- *Virtual nanos.* `ShardManager` takes a `Ticker` (`dev.dwe.server.config.Ticker`, `System::nanoTime` in production, bean replaceable) instead of calling `System::nanoTime` for the
  window and the renewer's self-fence clock. The sim's `VirtualTicker` moves only when the driver moves it (`Server.advance` moves the clock and the ticker together). The reload-timing
  diagnostics and the start-up wait for a lone server's predecessor still use real time, and are not part of any fingerprint.
- *The scan does not wait for rows to age.* The sim sets `dwe.transfer.scan-age=0s`, and `loadTransferTasksOlderThan` compares `created_at <= now() - age` (was `<`), so an age of zero
  is "every row", independent of how much real time passed since the row was written. At the production default of 2 s the comparison is unchanged in effect.
- *An empty poll returns at once* (`dwe.matching.poll-timeout=0ms`), so the driver never waits out a long-poll timeout.
Rejected: *patching the engine to read an injected clock for lease SQL (`now()`)*. The lease SQL runs in the database; moving it to the application clock would change what fencing
compares and is a §1 invariant 2 change. Setting a TTL that cannot lapse is the same effect with no engine change.
Cost: a fault that needs a lease to lapse on its own timing (a renew that arrives late) is not reachable in the sim; `ShardManagerTest`, `RenewUnderLoadTest` and `FrozenOwnerTest` cover it.

## ADR-029 — "Effect once per key" means one stable key and no effect without a schedule

**Context.** `04-phases.md` Phase 4 exit 1 said "every effect observed exactly once per key". Activities are delivered at least once (ADR-015); a downstream can see one key
more than once, and the engine cannot prevent that without a transactional downstream. The wording promised something the design does not give.

**Decision.** The exit and the checker (I2) say: every effect carries **one stable key per scheduled activity** (`(run_id, scheduled_event_id)`, attempt excluded, invariant 4); a repeated
delivery is the same key and is counted as a redelivery, not a violation; and **no effect exists without an `ActivityTaskScheduled` for its key**. `docs/04-phases.md` exit 1 is amended to that wording.

**Rejected.** *Requiring each key to reach the downstream exactly once.* Unachievable with at-least-once delivery; the key exists so the downstream can deduplicate, and the counting mock does exactly that.

**Consequence.** No §1 invariant changes. The project claims stable keys and an effect that can be made idempotent; it does not claim exactly-once effects (the same line as ADR-015).

## ADR-031 — A periodic timer rescan finds timer rows whose in-memory schedule was lost

(ADR-030 is reserved for the event-time clamp, S2c.)

**Context.** Found by the S2b simulation (fault `COMMIT_EXC`, directed repro `aCommitFollowedByAnExceptionLosesNothing`, seeded repro seed 1 of 20 workflows, 2 servers x 3 shards).
A store write commits and then `commit()` throws (a lost acknowledgement). Services push to memory only after the store call returns: `matching.push` for the outbox rows and `timers.schedule`
for the timer rows, inside `WorkflowService.push` and `ActivityService.push`. After a commit that threw, the rows are durable and the pushes were skipped. Outbox rows are re-found by the
transfer scan (ADR-026); **timer rows were re-found by nothing**: the heap is rebuilt only when a shard is adopted. Symptom: a workflow-task or activity poll whose response was lost left a
started task with its timeout row in `timer_tasks`, an empty heap and an empty outbox, so no worker had the task and nothing would ever time it out (12 of 20 runs stuck at seed 1, I1 and O1 red,
I4 green because the row exists). Production exposure: a connection that drops after PostgreSQL applied the commit.

**Audit of the same class (in-memory effects that run only after a store call returns normally).**
| Effect | If the commit succeeded but threw |
|---|---|
| `timers.schedule` (every `push(AppendResult/ChangeResult)`, 11 sites in the two services) | **no recovery until the shard is next adopted** (this ADR) |
| `matching.push` of new outbox rows (start, every append that schedules a task) | transfer scan re-queues rows older than `scan-age` (2 s) within one scan interval (1 s) |
| requeue `matching.push(task)` in a failed start (`startWorkflowTask`, `ActivityService.start`) | the row is already deleted: the next poll finds the task stale and deletes nothing (a fenced no-op); correct |
| `matching` queued/being-started sets | `release` runs in `finally`; no leak |
| timer handler that committed then threw, inside `runDue` | `runDue` re-adds the entry after `dwe.timer.retry-delay`; the handler then finds its row consumed (`TimerGoneException`) or state moved and discards |
| `TaskIdAllocator` counter | advanced before the commit, never reused; ids only skip |
| `ShardContext`, owned map, fence listener | changed only by a `FencedException`, never by a post-commit failure |
Nothing else is left without a recovery. The two paths that depend on a scan (`matching`, timers) now have one each.

**Decision.** `TimerRescanner` (package `dev.dwe.server.timer`), modelled on `TransferScanner`.
1. Per owned shard, one pass reads at most `dwe.timer.rescan-batch` (500) rows of `timer_tasks` with `fire_at <= clock.instant() - dwe.timer.rescan-grace` (default 2 s), ordered by `(fire_at, task_id)`
   after a per-shard keyset cursor, using `ix_timer_fire (shard_id, fire_at)`, and hands each to `TimerProcessor.scheduleIfAbsent`. "Due" is the injected `Clock`, never the database's `now()`,
   so the simulation does not depend on real time (ADR-028). The grace period lets the normal heap path win; a row the heap holds is skipped.
2. **No duplicate heap entries.** `TimerProcessor` keeps a map from `(shard_id, task_id)` to the heap entry, for everything in the heap or being fired. A finished handler forgets its key only if the map still holds *its* entry (compared by identity): a shard dropped and reloaded while the handler ran owns the key now, and a failed handler does not re-add a retry for a key another entry holds (found in review, tests `aShardDroppedAndReloaded…`, `aFailingHandlerWhoseShardWasReloaded…`). `schedule` and `scheduleIfAbsent` both add only what is not known; the key
   is removed when the handler finishes, kept when `runDue` re-adds a failed one, dropped with its shard. A shard this server lost (`dropShard`, or not in `ownedShardIds`) is refused.
3. **Firing a timer twice is harmless, for every kind**, because every handler does its work in one transaction that also deletes its own timer row (`withConsumedTimers`, `TimerGoneException`
   on 0 rows) and is guarded by the state it acts on; the second fire discards. Proven for the six kinds, sequentially and with two threads (`DoubleFireTest`). This is what makes the one remaining race
   (a row read, then fired normally, then scheduled by the rescan) safe.
4. **No starvation.** The cursor advances past what a pass examined; a pass that returns fewer than a batch ends the cycle and the next starts from the beginning. Rows that keep failing (re-added, still in the table,
   always overdue) therefore cannot hide newer overdue rows behind them: every row is examined once per cycle of `ceil(overdue / batch)` passes.
5. It runs on its own daemon thread every `dwe.timer.rescan-interval` (1 s) only if `dwe.timer.rescan-enabled` and `dwe.shard.background` are true. The sim sets `dwe.shard.background=false` and grace 0 and calls
   `rescanOnce()` from its SCAN step. It writes nothing; no conditional write or fence changes (CLAUDE.md section 1 unchanged).

**Rejected.** *Schedule from the committed rows after a failed call.* The caller of a store call that threw cannot know whether the commit applied (a lost ack and a rollback look the same), so it would have to read
back what the transaction wrote, at every one of the 11 call sites, and it only covers a failure the same process observes: a thread paused between commit and `schedule`, or any other lost push, stays lost. The rescan covers
all of them with one mechanism and mirrors ADR-026. *Scheduling before the commit* is the opposite error (a timer could fire for a row that is not yet visible) and breaks the rule that nothing is published before commit.

**Cost and worst-case delay.** One indexed range read per owned shard per `rescan-interval`; with a healthy heap it returns no rows. Memory: one key per heap entry. A timer whose push was lost fires at most
`grace + interval` after its fire time (3 s with the defaults) plus `(cycles - 1) x interval` when more than one batch is overdue, and plus the retry delay if its first fire fails. Those are bounds from the configuration, not
measurements; no timing of the query has been taken (TBD). Timers that were never lost are unaffected: they still fire from the heap on time.

## ADR-032 — graphify-out/ is generated and not committed

**Status:** accepted 2027-01-01.

**Context.** `graphify-out/graph.json` is rewritten whole on every build, so each code change produced a multi-thousand-line diff that hid the real change, and CLAUDE.md told reviewers to ignore it. The graph is a local navigation aid, derivable from the source with `graphify update .`.

**Decision.** `graphify-out/` is removed from the index (`git rm -r --cached`, files stay on disk) and listed in `.gitignore`. Each session rebuilds it locally. CLAUDE.md and README no longer say to commit it.

**Rejected.** Keeping it committed and asking reviewers to skip it: the diff noise still lands in every PR and the file goes stale in a fresh clone anyway.

**Consequence.** A fresh clone has no graph until `graphify update .` is run once.

## ADR-030 — Event time never decreases within a run

**Status:** accepted 2027-01-01 (decision D2 of the Phase 4 plan). Written after I6 was shown red on the unmodified engine.

**Context.** Every event carries `event_time`, the `clock.instant()` of whichever server wrote it, with no relation to the run's earlier events. A run moves between servers (a takeover), and server clocks differ. The simulation (`--faults CLOCK_SKEW`, two servers, one 5 s behind) shows it: the run's shard moves from the fast server to the slow one, and the next event is stamped 5 s before the previous one (`ClockSkewTest.aRunThatMovesToAServerFiveSecondsBehindKeepsItsEventTimesMonotonic`: event 4 at 00:00:05 is before event 3 at 00:00:10). On one server a backward clock jump does the same, with no move at all. Invariant 7 says workflow time is a property of the log; a log whose time goes backwards is not a usable clock. I6 (event time is non-decreasing over event ids) failed on all 10 seeds tried.

**Decision.** The time recorded on an event is `max(clock.instant(), last_event_time)`, where `last_event_time` is the column of the execution row read by the same `loadExecution` whose `next_event_id` the append is conditional on. No new write, no new condition, no change to the fence: the compare-and-set on `next_event_id` already guarantees that the row still has the `last_event_time` that was read. It applies to every event of an append (all are stamped with the same clamped instant; an `ActivityTaskStarted` event, whose time is the row's `started_at`, gets `max(started_at, last_event_time)`, and the outcome written with it is not earlier than it), and to every write path that appends (`WorkflowService.startWorkflowTask`, `completeWorkflowTask`, `recordFailure`, `fireUserTimer`; `ActivityService.complete`, `endAttempt`, `fireScheduleToStart`). `start` creates the run: its first events share one instant and there is no earlier event to clamp to.

Only recorded event times are clamped. Timer `fire_at` and every timeout deadline stay on the raw clock of the server that computed them.

**What the clamp does not do.**
- **It does not stop a skewed clock firing a timer early.** Timers fire on the firing server's clock. A server whose clock is ahead fires a `USER_TIMER` (or a timeout) early relative to real time, and a server that is behind fires it late. The clamp only keeps the times written to the log from going backwards. The simulation reports an early firing as an observation (`timerFiredEarlyBySkewIsObservedNotAsserted`), it does not assert it away.
- **One fast clock pulls a run's later event times forward until real clocks catch up.** If a server whose clock is 5 s ahead writes an event, the next event of that run, written by a server with a correct clock, is stamped with the fast server's time, not its own, until its clock passes it. Workflow time can therefore run ahead of real time by the largest skew a run has met, for as long as that skew lasts. Nothing is lost or reordered; the recorded time is an upper bound of the writers' clocks, not a reading of any one of them.

**Rejected.** *Document I6 as holding only with synchronised clocks.* Clocks on real hosts are never exactly synchronised, a backward step (NTP slew, VM pause) breaks it without any takeover, and the checker would then be an assertion about the environment, not about the engine. The engine can make the property true locally, for the price of the two effects above, so it does.

Also rejected: clamping in the store by rewriting event times inside `appendLocked`. It would hide the stamping from the callers that build timers from the same `now`, and it needs the event list to be rebuilt; reading the time with the state the caller already has changes nothing else.

**Consequences.** `ExecutionState` gains `lastEventTime`. `CommandApplier.apply` takes the event time separately from `now`, because the timers it creates (`USER_TIMER`, `ACTIVITY_SCHEDULE_TO_START`) are due at `now + delay` on the raw clock. The plant `event-time-clamp-removed` keeps the fix honest.

