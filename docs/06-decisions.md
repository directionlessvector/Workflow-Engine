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
