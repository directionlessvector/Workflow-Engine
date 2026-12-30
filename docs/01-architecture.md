# 01 — Architecture

## 1. The defining split

Everything in this engine follows from one decision: user code is divided into two
kinds, with different guarantees.

**Workflow code** is orchestration. It is deterministic, gets replayed many times,
and never performs I/O. Its only job is to decide what happens next.

**Activity code** is the side effect: charge a card, call an API, write a row. It
runs for real, exactly once per attempt, and is never replayed — only retried.

The contract is: *workflow code is a pure function of its event history*. Blur the
line and replay stops being safe.

---

## 2. Components

### Frontend API (stateless)

`StartWorkflow`, `SignalWorkflow`, `QueryWorkflow`, `CancelWorkflow`,
`DescribeWorkflow`, `GetHistory`. Routes by `hash(workflow_id) % num_shards` to the
owning history service instance. Behind an ALB; any instance can serve any request.

Carries a client-supplied `request_id` for idempotent starts: starting the same
workflow twice with the same `request_id` returns the existing run instead of
creating a second one.

### History service (sharded, stateful)

The heart of the system. Owns `N` shards (start at 4 locally, 512 in the AWS deploy).
Each shard has exactly one owner process at a time, holding a lease.

Per shard it owns:
- the append-only event log for every execution hashed to that shard
- mutable execution state (`next_event_id`, current `run_id`, state, sticky worker)
- the timer queue
- the transfer (outbox) queue

Writes to a shard are serialised by one in-process lock per shard, taken before the write's
connection and fence and held through commit or rollback. That keeps task ids committing in
order and keeps lease acquisition live (see §4). Fencing does not depend on it: fencing holds
even against a second, stale writer.

### Matching service

Task queues. Holds workflow tasks and activity tasks and hands them to long-polling
workers. Two delivery paths, deliberately:

- **Sync push** — the shard hands the task directly to matching after commit, for
  low latency.
- **Async transfer processor** — a loop that scans the `transfer_tasks` outbox and
  pushes anything the sync path missed.

The sync path is an optimisation; the outbox is the correctness guarantee. If the
process dies between commit and push, the transfer processor picks it up. This is
why tasks are at-least-once and never at-most-once.

### Worker (SDK + user code)

Two independent pollers in one process:

- **Workflow task poller** — fetches history, replays it inside the deterministic
  executor, collects the commands the code produced, returns them.
- **Activity task poller** — executes real side effects, heartbeats for long
  activities, reports completion or failure.

### Timer processor

Runs inside the shard owner. Keeps an in-memory timing wheel seeded from
`timer_tasks` up to a horizon (say the next 60 seconds), plus a periodic scan for
anything beyond it. On lease acquisition it reloads from the table.

---

## 3. The control loop in detail

Take `placeOrder` with two activities. Every numbered line is a real state transition.

```
 1. StartWorkflow(placeOrder, order-123)
      tx: fence (share-lock the shard row, check range_id)
          insert the workflow_executions row (next_event_id = 3)
          append [WorkflowExecutionStarted(e1), WorkflowTaskScheduled(e2)]
          insert transfer_task(workflow_task)
      commit → push to matching

 2. Worker polls. Matching hands out the workflow task
      tx: append [WorkflowTaskStarted(e3)]
          delete the transfer_task row   ← the only place a task row is deleted (ADR-016)
      commit → worker receives history [e1, e2, e3]
      replays placeOrder() from the top
      code calls charge() → SDK records intent, blocks the coroutine
      worker returns commands: [ScheduleActivityTask(charge)]

 3. Server validates commands against history
      tx: append [WorkflowTaskCompleted(e4), ActivityTaskScheduled(e5)]
          insert transfer_task(activity_task, scheduled_event_id=e5)
          (Phase 2 adds: insert activity_state(idempotency_key = run_id + ":" + e5))
      commit → push to matching

 4. Activity worker polls. Matching hands out the activity task
      tx: append [ActivityTaskStarted(e6)]
          delete the transfer_task row
      commit → worker receives charge + idempotency key (Phase 2)
      calls Stripe with that key as its idempotency header
      reports success

 5. tx: append [ActivityTaskCompleted(e7), WorkflowTaskScheduled(e8)]
          insert transfer_task(workflow_task, scheduled_event_id=e8)
      commit → push to matching

 6. Worker polls. tx: append [WorkflowTaskStarted(e9)], delete the task row
      worker receives history [e1..e9]
      replays placeOrder() FROM THE TOP again
      code calls charge() → SDK sees ActivityTaskCompleted(e7), returns stored result
                            WITHOUT calling Stripe
      code proceeds to reserve() → new intent
      worker returns commands: [ScheduleActivityTask(reserve)]
      tx: append [WorkflowTaskCompleted(e10), ActivityTaskScheduled(e11)] + transfer task

 ... reserve runs the same way: ActivityTaskStarted(e12), ActivityTaskCompleted(e13),
     WorkflowTaskScheduled(e14), WorkflowTaskStarted(e15) ...

 n. worker replays with both results recorded and returns [CompleteWorkflowExecution(result)]
      tx: append [WorkflowTaskCompleted(e16), WorkflowExecutionCompleted(e17)]
          update workflow_executions SET state = COMPLETED
      commit
```

Step 6 is the whole engine. Replay is not a recovery path — it is the **normal**
execution path. Recovery is simply replay after a crash, which is why recovery is
well-tested by construction: it runs on every single step.

---

## 4. Shard ownership and fencing

A shard owner holds a lease with a monotonically increasing `range_id`.

Acquire and renew are two statements. Acquire increments `range_id`; renew only extends
the lease, and only while `owner_id` and `range_id` both still match. (Canonical SQL is
in `02-data-model.md`.)

```sql
-- acquire: lease expired, or the current owner rolling its own range over
UPDATE shards
   SET range_id = range_id + 1,
       owner_id = :me,
       lease_expires_at = now() + interval '30 seconds'
 WHERE shard_id = :shard
   AND (lease_expires_at < now()
        OR (owner_id = :me AND range_id = :my_range_id))
RETURNING range_id;

-- renew: extends only
UPDATE shards
   SET lease_expires_at = now() + interval '30 seconds'
 WHERE shard_id = :shard AND owner_id = :me AND range_id = :my_range_id;
```

Every history write is one transaction that starts by share-locking the shard row and
checking its `range_id` (`SELECT range_id FROM shards WHERE shard_id = ? FOR KEY SHARE`),
then compare-and-sets `next_event_id`, then appends. The lock is held to commit.

That lock is what makes fencing real. Acquire needs an exclusive lock on the same row,
so it cannot commit between a write's check and the write's commit, and a write that
begins after an acquire sees the new `range_id` and aborts. A process that paused for a
long GC wakes up, fails the check in step (a), and kills itself. A check that was only a
read would let the stale write commit after the new owner took over (ADR-013).

Task ids carry the range: `task_id = (range_id << 24) + counter`, the counter held in
memory by the owner. A restarted or replacement owner acquires a higher `range_id`, so
ids are ordered across owners with nothing persisted per task. If the counter is
exhausted the owner acquires a new `range_id` itself.

Within a range, ids commit in order because each write holds the shard's in-process lock
from before its fence until its commit or rollback. The lock order is always: in-process
lock, then the shard row's share lock, then the execution row. Only one write at a time holds
the share lock, which is also what keeps a waiting lease UPDATE from being starved (ADR-013,
correction). `acquire` and `renew` never run while holding the in-process lock. Timings: lease 30 s, renewed every 10 s, `lock_timeout` 2 s on acquire,
`idle_in_transaction_session_timeout` 10 s on the server's connections (`02-data-model.md`,
Timing).

**The important nuance:** fencing protects the *log*, not the *world*. Before its
write failed, the zombie owner may already have pushed an activity task to matching,
and a worker may already have executed it. History stays correct; the side effect
ran twice. That is precisely why idempotency keys exist as a separate layer.

> Fencing tokens give you a correct state machine.
> Idempotency keys give you correct effects.
> You need both, and conflating them is the most common design error here.

---

## 5. Sticky execution cache

Replaying from scratch on every workflow task costs O(history). So workers cache the
live workflow object keyed by `run_id`, and the shard routes the next task for that
run to that specific worker via a **sticky task queue**. The worker then needs only
the new events since its last task, not the full history.

The cost: if that worker dies, the task sits until the sticky timeout expires before
falling back to the general queue. You are trading steady-state latency against
failover latency with a single timeout value.

This is worth measuring and plotting — see `05-testing.md`. A graph of sticky timeout
versus p99 recovery latency is a better interview artifact than a throughput number.

---

## 6. Timers

Three facts shape the design:

1. Timers are **late-but-never-early**. Firing early would break the workflow's
   notion of elapsed time; firing late is merely latency.
2. Workflow time comes from **history event timestamps**, not worker clocks. Two
   workers with skewed clocks must replay identically, so `Workflow.now()` reads the
   recorded timestamp of the event being replayed.
3. Firing is **rate-limited per shard**. Without it, 100k workflows sleeping until
   midnight all wake at once and flatten the system. Add jitter on fire, and cap
   dispatch rate.

Timer kinds: user timer, activity schedule-to-start / start-to-close timeout,
workflow task timeout, sticky queue timeout, workflow run timeout.

---

## 7. Deployment topology (AWS)

| Component | Service | Notes |
|---|---|---|
| Frontend | ECS Fargate, behind ALB | stateless, scale on RPS |
| History | ECS Fargate | stateful-ish; shard count fixed at deploy |
| Matching | ECS Fargate | long-poll connections; tune ALB idle timeout |
| Store | RDS Postgres (Multi-AZ) | source of truth |
| Task transfer | MSK | keyed by `shard_id` for per-shard ordering |
| Payload offload | S3 | payloads > 256 KB stored by pointer |
| Metrics | CloudWatch + Grafana | see metric list below |
| Infra | Terraform | `infra/` |

**Metrics that actually matter:**

- `schedule_to_start_latency` per task queue — the saturation signal. If this grows,
  you are worker-starved, not store-starved. This is the one to alert on.
- `replay_event_count` histogram — detects history bloat before it bites.
- `fencing_rejections_total` — should be near zero; a spike means lease flapping.
- `shard_reload_duration` — recovery time after a failover.
- `workflow_task_failures_total` by workflow type — detects poison tasks.
- `sticky_cache_hit_ratio` — tells you whether the cache is earning its complexity.
