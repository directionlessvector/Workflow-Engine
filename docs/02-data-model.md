# 02 — Data model

PostgreSQL is the source of truth. Kafka carries task transfer only and is never
authoritative; if Kafka loses a message, the outbox scan recovers it.

---

## Tables

### `shards` — lease and fencing

```sql
CREATE TABLE shards (
    shard_id            INT PRIMARY KEY,
    range_id            BIGINT      NOT NULL DEFAULT 0,
    owner_id            TEXT,
    lease_expires_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    transfer_ack_level  BIGINT      NOT NULL DEFAULT 0,
    timer_ack_level     TIMESTAMPTZ NOT NULL DEFAULT now(),
    owner_address       TEXT                       -- V3 (ADR-024): where the owner serves requests
);
```

`owner_address` is written by acquire in the same statement that takes the lease, and is a routing hint
only: a stale value sends a request to a server that refuses it; the fence is what keeps writes safe.

`range_id` is the fencing token. It increments on every lease **acquisition** and never
decreases; **renewal does not touch it**. The ack levels let a new owner resume scanning
without rescanning history. The server creates every shard row at startup with
`INSERT INTO shards (shard_id) VALUES (:id) ON CONFLICT (shard_id) DO NOTHING`, so a
restart never resets a `range_id`. The column defaults make a fresh row immediately
acquirable. Bootstrap and the first acquire must be separate transactions: `now()` is the
transaction's start time, so inside one transaction `lease_expires_at < now()` is false.

### `workflow_executions` — mutable state

```sql
CREATE TABLE workflow_executions (
    shard_id            INT         NOT NULL,
    workflow_id         TEXT        NOT NULL,
    run_id              UUID        NOT NULL,
    workflow_type       TEXT        NOT NULL,
    task_queue          TEXT        NOT NULL,
    state               SMALLINT    NOT NULL,   -- see enum below
    next_event_id       BIGINT      NOT NULL,   -- optimistic concurrency token
    last_event_time     TIMESTAMPTZ NOT NULL,
    start_request_id    TEXT,                   -- idempotent StartWorkflow
    sticky_worker_id    TEXT,
    sticky_expires_at   TIMESTAMPTZ,
    search_run_started  TIMESTAMPTZ NOT NULL DEFAULT now(),
    wt_failures         INT         NOT NULL DEFAULT 0,   -- V2: consecutive failures of the pending workflow task
    PRIMARY KEY (shard_id, workflow_id, run_id)
);

-- at most one RUNNING run per workflow_id
CREATE UNIQUE INDEX ux_exec_running
    ON workflow_executions (shard_id, workflow_id)
 WHERE state = 0;

-- idempotent starts
CREATE UNIQUE INDEX ux_exec_request
    ON workflow_executions (shard_id, start_request_id)
 WHERE start_request_id IS NOT NULL;
```

State enum: `0 RUNNING`, `1 COMPLETED`, `2 FAILED`, `3 CANCELLED`, `4 TIMED_OUT`,
`5 CONTINUED_AS_NEW`, `6 TERMINATED`.

The partial unique index on `state = 0` is the database enforcing "one live run per
workflow id" rather than application logic. Cheap, and it turns a class of race
conditions into a constraint violation.

### `history_events` — the append-only log

```sql
CREATE TABLE history_events (
    shard_id     INT         NOT NULL,
    workflow_id  TEXT        NOT NULL,
    run_id       UUID        NOT NULL,
    event_id     BIGINT      NOT NULL,
    event_type   SMALLINT    NOT NULL,
    event_time   TIMESTAMPTZ NOT NULL,
    payload      JSONB       NOT NULL,
    PRIMARY KEY (shard_id, workflow_id, run_id, event_id)
);
```

Never updated, never deleted except by retention. `event_id` is dense and starts at 1.
`event_time` is what `Workflow.now()` returns during replay.

### `transfer_tasks` — the outbox

```sql
CREATE TABLE transfer_tasks (
    shard_id            INT     NOT NULL,
    task_id             BIGINT  NOT NULL,
    kind                SMALLINT NOT NULL,  -- 0 workflow, 1 activity, 2 close
    workflow_id         TEXT    NOT NULL,
    run_id              UUID    NOT NULL,
    scheduled_event_id  BIGINT,
    task_queue          TEXT    NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (shard_id, task_id)
);
```

Written in the same transaction as the history append that causes it. **A row is deleted
only by the transaction that appends that task's Started event** (`WorkflowTaskStarted` or
`ActivityTaskStarted`), never when it is pushed to matching and never on a timer. Matching is
an in-memory cache of these rows: at startup the new owner loads every remaining row, so a
task committed but not yet polled, or handed out but not yet marked Started, survives a
restart (ADR-016). What the row does *not* cover is a task handed out **after** its Started
event committed: if the worker then dies, nothing remains to retry it. Closing that gap is
the timeouts of Phase 2.

`task_id = (range_id << 24) + counter`, where the counter is held in
memory by the shard owner (see "Task ids" below), so ordering within a shard is
preserved across owners.

### `timer_tasks`

```sql
CREATE TABLE timer_tasks (
    shard_id            INT         NOT NULL,
    task_id             BIGINT      NOT NULL,
    fire_at             TIMESTAMPTZ NOT NULL,
    workflow_id         TEXT        NOT NULL,
    run_id              UUID        NOT NULL,
    kind                SMALLINT    NOT NULL,
    started_event_id    BIGINT,
    attempt             INT         NOT NULL DEFAULT 1,
    PRIMARY KEY (shard_id, task_id)
);

CREATE INDEX ix_timer_fire ON timer_tasks (shard_id, fire_at);
```

Timer kinds: `0 USER_TIMER`, `1 ACTIVITY_SCHEDULE_TO_START`,
`2 ACTIVITY_START_TO_CLOSE`, `3 ACTIVITY_RETRY`, `4 WORKFLOW_TASK_TIMEOUT`,
`5 STICKY_TIMEOUT`, `6 WORKFLOW_RUN_TIMEOUT`, `7 WORKFLOW_TASK_RETRY` (V2; the column is a plain
SMALLINT, so this needed no DDL). `started_event_id` is the activity's `ActivityTaskScheduled` id for
kinds 1 to 3, the `TimerStarted` id for kind 0, and the task's `WorkflowTaskScheduled` id for 4 and 7.
The in-memory processor is a min-heap with one dispatcher thread (not a timing wheel), seeded from this
table at startup. A timer row is the authority: it is deleted in the transaction that handles it, and a
firing whose row is already gone does nothing.

`task_id` comes from the same range-prefixed scheme as `transfer_tasks`.

### `activity_state` — attempts and the idempotency key

```sql
CREATE TABLE activity_state (
    shard_id            INT     NOT NULL,
    workflow_id         TEXT    NOT NULL,
    run_id              UUID    NOT NULL,
    scheduled_event_id  BIGINT  NOT NULL,
    attempt             INT     NOT NULL DEFAULT 1,
    idempotency_key     TEXT    NOT NULL,
    started_at          TIMESTAMPTZ,
    heartbeat_at        TIMESTAMPTZ,
    heartbeat_details   JSONB,
    state               SMALLINT NOT NULL DEFAULT 0,      -- V2: 0 SCHEDULED, 1 STARTED, 2 BACKOFF, 3 CLOSED
    worker_id           TEXT,                             -- V2: worker holding the current attempt
    PRIMARY KEY (shard_id, workflow_id, run_id, scheduled_event_id)
);
```

**V2 (Phase 2, ADR-018).** `state` and `worker_id` are added to `activity_state`, and `wt_failures` to
`workflow_executions`. Every change to an activity row is `UPDATE ... WHERE attempt = ? AND state = ?`
in the same transaction as the writes it belongs with, fenced on `range_id`; zero rows rolls the
transaction back. `ActivityTaskStarted(attempt)` is appended with the final outcome, not at poll.

`idempotency_key = run_id || ':' || scheduled_event_id`.

**It deliberately excludes `attempt`.** Every retry of the same logical activity
carries the same key, which is the only thing that makes a duplicate harmless
downstream. Folding `attempt` in would silently break the entire guarantee while
still looking correct in tests that never retry.

---

## Event types

Written by the server, read by the SDK during replay.

Every event carries `eventId` (dense, starts at 1) and `eventTime` (what `Workflow.now()`
returns while replaying it), followed by the fields below. `event_type` is the SMALLINT
written to `history_events.event_type`; the JSON `type` is the discriminator inside the
serialized event. **Both are permanent** (ADR-014): never renumber, rename or reuse.

| Group | Event (JSON `type`) | `event_type` | Fields |
|---|---|---|---|
| Lifecycle | `WorkflowExecutionStarted` | 1 | `workflowType`, `taskQueue`, `input`, `runTimeout` (optional) |
| | `WorkflowExecutionCompleted` | 2 | `result` |
| | `WorkflowExecutionFailed` | 3 | `failure` |
| | `WorkflowExecutionTimedOut` | 4 | none |
| | `WorkflowExecutionTerminated` | 5 | `reason` |
| | `WorkflowExecutionContinuedAsNew` | 6 | `newRunId`, `input` |
| Workflow task | `WorkflowTaskScheduled` | 10 | `taskQueue` |
| | `WorkflowTaskStarted` | 11 | `scheduledEventId`, `workerId` |
| | `WorkflowTaskCompleted` | 12 | `scheduledEventId` |
| | `WorkflowTaskFailed` | 13 | `scheduledEventId`, `failure` |
| | `WorkflowTaskTimedOut` | 14 | `scheduledEventId` |
| Activity | `ActivityTaskScheduled` | 20 | `activityType`, `input`, `retryPolicy`, `timeouts`, `taskQueue` |
| | `ActivityTaskStarted` | 21 | `scheduledEventId`, `attempt`, `workerId` |
| | `ActivityTaskCompleted` | 22 | `scheduledEventId`, `result` |
| | `ActivityTaskFailed` | 23 | `scheduledEventId`, `failure` |
| | `ActivityTaskTimedOut` | 24 | `scheduledEventId`, `timeoutType` |
| | `ActivityTaskCancelRequested` | 25 | `scheduledEventId` |
| | `ActivityTaskCanceled` | 26 | `scheduledEventId` |
| Timer | `TimerStarted` | 30 | `timerId`, `fireAfter` |
| | `TimerFired` | 31 | `timerId` |
| | `TimerCanceled` | 32 | `timerId` |
| External | `WorkflowExecutionSignaled` | 40 | `signalName`, `input` |
| | `WorkflowExecutionCancelRequested` | 41 | `reason` |
| Marker | `MarkerRecorded` | 50 | `markerName`, `details` |

Supporting types:

| Type | Fields |
|---|---|
| `Failure` | `type`, `message`, `stackTrace` |
| `RetryPolicy` | `initialInterval`, `backoffCoefficient`, `maximumInterval`, `maximumAttempts` |
| `ActivityTimeouts` | `scheduleToStart`, `startToClose` |
| `TimeoutType` | `SCHEDULE_TO_START` or `START_TO_CLOSE` |

Encoding rules:
- `input`, `result` and `details` are JSON of any shape. An absent payload is an explicit
  JSON `null`, never a missing field.
- Instants are ISO-8601 UTC text (`2026-01-02T03:04:05.123Z`); durations are ISO-8601
  (`PT5S`). Neither is ever a number.
- Optional fields are omitted when absent.
- `WorkflowExecutionStarted.runTimeout`, when present, arms a `WORKFLOW_RUN_TIMEOUT`
  timer; its expiry appends `WorkflowExecutionTimedOut`.
- `WorkflowExecutionContinuedAsNew.newRunId` is assigned by the server (ADR-012).
- If this section and `dwe-common` disagree, the golden fixtures in
  `dwe-common/src/test/resources/golden/` are the wire format; fix this document.

`MarkerRecorded` is the escape hatch that makes non-deterministic values safe. It
carries version markers (`Workflow.getVersion`) and side effects
(`Workflow.sideEffect`). On first execution the value is computed and written; on
replay it is read back. Without markers, versioning is impossible.

## Commands

Returned by the worker, validated against history, then appended as events.

```
ScheduleActivityTask(activityType, input, retryPolicy, timeouts, taskQueue)
RequestCancelActivityTask(scheduledEventId)
StartTimer(timerId, fireAfter)
CancelTimer(timerId)
RecordMarker(markerName, details)
CompleteWorkflowExecution(result)
FailWorkflowExecution(failure)
ContinueAsNewWorkflowExecution(input)
```

The worker does not choose the next run's id. `ContinueAsNewWorkflowExecution` carries
only the input; the server assigns the new `run_id` and records it on the
`WorkflowExecutionContinuedAsNew` event (see ADR-012).

---

## The conditional write

This is the correctness core. Every history mutation is **one transaction, in this
order**, under READ COMMITTED. The reasoning is in ADR-013. There are two shapes: an
**append** to an existing execution (this section) and a **start**, which has no
execution row yet (next subsection but one).

```sql
BEGIN;

-- (a) FENCE. Share-lock the shard row and check the token. The lock is held until COMMIT.
SELECT range_id FROM shards WHERE shard_id = :shard_id FOR KEY SHARE;
--     no row, or range_id <> :my_range_id  ->  ROLLBACK. This owner has lost the shard.

-- (b) COMPARE-AND-SET on the execution.
UPDATE workflow_executions
   SET next_event_id   = :expected_next + :appended_count,
       last_event_time = :now,
       state           = :new_state
 WHERE shard_id      = :shard_id
   AND workflow_id   = :workflow_id
   AND run_id        = :run_id
   AND next_event_id = :expected_next;
--     0 rows  ->  ROLLBACK. The history moved; reload it and replay.

-- (c) APPEND.
INSERT INTO history_events ...;
INSERT INTO transfer_tasks ...;   -- plus timer_tasks / activity_state rows the commands need

COMMIT;                           -- the shard lock is released here, and only here
```

Each step names its own failure, so nothing has to be re-read to tell them apart:

| Step | Failure | Meaning | Action |
|---|---|---|---|
| (a) | `range_id` differs, or no shard row | the lease moved to another owner | **shut down this shard owner**; log WARN with both range ids |
| (b) | zero rows affected | `next_event_id` moved: a signal or another task landed first | **reload history and replay** |

### Why (a) takes a lock

A fencing check that is only a *read* is not enough. The check and the commit are
separated in time, and under READ COMMITTED a new owner's acquire can commit in that gap.
The stale owner's transaction then commits too: two owners have both written to the
shard. An earlier draft did the check as a join inside one `UPDATE ... FROM shards`,
which has exactly this hole, because the join reads the shard row without locking it.

`FOR KEY SHARE` closes the gap (ADR-023; Phase 1 used `FOR SHARE`). Acquire first takes
`SELECT ... FOR UPDATE` on the row, which conflicts with it, so acquire waits until every
in-flight history write has committed or rolled back, and a write that arrives while an acquire
is uncommitted waits for it and then reads the new `range_id`. Renew is a plain `UPDATE` that
does not touch a key column; it takes `FOR NO KEY UPDATE`, which does not conflict with
`FOR KEY SHARE`, so renewal never waits for a write.
A write that starts after an acquire has committed reads the new `range_id` in (a) and
aborts. A write that committed did so while its owner still held the shard. Share rather
than exclusive, so history writes do not serialise against each other.

Rules that keep this true:
- (a) comes first and shares a transaction with (b) and (c). In autocommit mode a
  `SELECT ... FOR KEY SHARE` releases its lock immediately and fences nothing, so the write
  path must use a real transaction. The two-connection test in `04-phases.md` pins this.
- Never release the lock early and never reorder the steps.
- Acquire waits behind in-flight writes. `lock_timeout = 2s` bounds one wait and acquire
  retries, **but `lock_timeout` alone does not make acquire or renew live**: a lease UPDATE
  queued behind a stream of overlapping `FOR SHARE` holders (Phase 1 fence) was observed to hang for the
  whole 60 s of a test, with the timeout set, presumably because new share holders keep
  arriving while the old ones leave (the mechanism was inferred, not instrumented). Liveness comes from never letting share locks overlap: see "Liveness"
  below. The server's connections set `idle_in_transaction_session_timeout = 10s`
  (on the connection, not the database), well below the 30 s lease TTL, so a frozen owner
  holding an open transaction is killed by Postgres, its lock is released, and failover is
  not blocked. See "Timing" below.
- Keep write transactions short: no network call and no waiting on anything but the
  per-shard lock between `BEGIN` and `COMMIT`.

### Liveness: why the in-process lock comes first

`ShardLivenessTest` runs eight writers continuously and asks for the owner's own rollover
acquire. Against the first implementation, which took the share lock (step (a)) *before* the
in-process lock, the acquire never returned within the test's 60 s hard timeout, although
`lock_timeout` was 2 s. Eight writers overlapped on the share lock: while one waited on the
in-process lock it already held a share lock. The likely effect is that the row was never
free of share holders, so the UPDATE, which needs the exclusive lock, kept waiting. The fix
below removes the overlap and the hang with it; the lock queue itself was not inspected.

So the **in-process lock is taken first**, before the connection and before step (a), in
`start` and in `append`, and released after the commit or rollback. At most one write then
holds the share lock at a time, and the gap between two writes is when the queued UPDATE gets
in. Lock order, everywhere: **in-process lock, shard row (share), execution row**.

- `acquire` and `renew` must never be called while holding the in-process lock. They wait for
  the share lock; its holder waits for the in-process lock.
- The cost is the one ADR-015 already accepted: writes to a shard are serial from fence to
  commit, not just from id allocation to commit.
- This protects liveness only. Fencing correctness is the `FOR KEY SHARE` lock itself and does
  not depend on the in-process lock.

### Starting a workflow

A new execution has no `workflow_executions` row, so step (b) cannot be a compare-and-set
`UPDATE`. A start is the same transaction with (b) replaced by an `INSERT`:

```sql
BEGIN;

-- (a) FENCE: identical to an append.
SELECT range_id FROM shards WHERE shard_id = :shard_id FOR KEY SHARE;

-- (b) INSERT the execution row. Its two unique indexes do the idempotency and
--     one-live-run checks.
INSERT INTO workflow_executions
       (shard_id, workflow_id, run_id, workflow_type, task_queue, state,
        next_event_id, last_event_time, start_request_id)
VALUES (:shard_id, :workflow_id, :run_id, :workflow_type, :task_queue, 0,
        3, :now, :request_id);   -- 3 = the next id after the two events appended below

-- (c) APPEND WorkflowExecutionStarted (event 1) and WorkflowTaskScheduled (event 2),
--     plus the workflow transfer task.
INSERT INTO history_events ...;
INSERT INTO transfer_tasks ...;

COMMIT;
```

| Step | Failure | Action |
|---|---|---|
| (a) | `range_id` differs, or no shard row | as for an append: shut down this shard owner |
| (b) | unique violation, SQLSTATE `23505` | `ROLLBACK`, then decide by **looking**, below |

On a `23505`, roll back and look up the execution by `(shard_id, start_request_id)`:

- **Found, same `workflow_id`:** an idempotent retry. Return the existing run
  (`started = false`). This is the `ux_exec_request` case.
- **Found, different `workflow_id`:** an error (see the notes below), never that run.
- **Not found:** the violation was `ux_exec_running`. Another run of this `workflow_id` is
  live. Return "already running".

Do not decide from the violated constraint's name alone. A retry of a start whose run is
still `RUNNING` violates **both** indexes, and Postgres reports whichever it checks first,
which is not something to depend on. Treating `ux_exec_running` as "already running" would
turn an idempotent retry into an error. The lookup runs after the rollback, because an
aborted transaction cannot run statements, and needs no fence: it reads committed data.

Notes:
- A `request_id` is unique per shard, not per workflow. If the lookup finds a run of a
  **different** `workflow_id`, the start is an error (`RequestIdConflictException`, HTTP 409
  `REQUEST_ID_CONFLICT`), not that run: returning it would hand the caller someone else's
  workflow. The same `request_id` with the same `workflow_id` is the idempotent retry.
- The lookup runs on the connection the start used, after the rollback, so a start never
  holds two connections at once.
- `INSERT ... ON CONFLICT DO NOTHING` is not used: it cannot say which index was hit.
- A start with no `request_id` stores `NULL`, so only `ux_exec_running` applies.
- `ux_exec_request` does not look at `state`, so a repeated `request_id` also returns a run
  that has already finished. `ux_exec_running` covers only `state = 0`, so a `workflow_id`
  may be started again once its previous run is closed, with a new `run_id`.

## Leases

Acquire and renew are separate statements. Merging them (an earlier draft used
`owner_id = :me` inside one statement) means a renew would increment `range_id` and fence
the owner's own in-flight writes every interval.

```sql
-- ACQUIRE: increments range_id. Allowed when the lease has expired, or when the current
-- owner rolls its own range over (task-id exhaustion, below).
UPDATE shards
   SET range_id         = range_id + 1,
       owner_id         = :me,
       lease_expires_at = now() + interval '30 seconds'
 WHERE shard_id = :shard
   AND (lease_expires_at < now()
        OR (owner_id = :me AND range_id = :my_range_id))
RETURNING range_id;

-- RENEW: extends the lease only. Never changes range_id or owner_id.
UPDATE shards
   SET lease_expires_at = now() + interval '30 seconds'
 WHERE shard_id = :shard
   AND owner_id = :me
   AND range_id = :my_range_id;
```

Renew affecting zero rows means another owner has acquired the shard: stop writing and
shut the shard down. Renew can succeed after the lease has expired if nobody acquired it
in the meantime: `range_id` has not moved, so no one else can have written.

### Timing

| Setting | Value | Why |
|---|---|---|
| Lease TTL | 30 s | long enough that a GC pause does not cause a failover |
| Renew every | 10 s | a third of the TTL: two renewals can be missed before the lease lapses |
| `lock_timeout` on acquire | 2 s | bounds one wait behind an in-flight write so acquire retries instead of holding a connection. It is not what keeps acquire live: the in-process lock order is (see "Liveness") |
| `idle_in_transaction_session_timeout` | 10 s, on the server's connections | a frozen owner's session dies about 10 s after its last statement, before the lease can expire, so its shared lock never delays failover |

These are defaults and are configurable; tests may shorten them. A restarted server waits
for the previous owner's lease to expire (up to 30 s) before its acquire succeeds.

## Task ids

`task_id = (range_id << 24) + counter`, for both `transfer_tasks` and `timer_tasks`.

- The counter is in memory, starts at 0 on each acquisition, and increments per task.
  Nothing is persisted per task, and a restarted owner acquires a higher `range_id`, so
  ids are never reused.
- Ids increase across owners because `range_id` does, and are unique because the
  `(shard_id, task_id)` primary key is only written by the current range's owner.
- A range holds 2^24 (16,777,216) ids. When the counter is exhausted the owner pauses
  writes for the shard, runs **acquire** (the self-rollover case), adopts the new
  `range_id`, resets the counter and resumes. `range_id` must stay below 2^39 for the
  id to fit a positive `BIGINT`: far beyond reach.
- Ids have gaps (rolled-back transactions consume counter values) and are not dense.
  Consumers may rely on ordering only.
- Ordering is enforced by **one in-process lock per shard**, taken first in every write
  (before its connection and its fence, which is also what keeps acquire live) and released
  only after that write's transaction has committed or rolled back. Writes to a shard therefore commit in `task_id` order, which is
  what lets the transfer ack level advance over a contiguous prefix. Never allocate an id
  outside the lock, and never release it before `COMMIT` or `ROLLBACK` returns.
- Lock order is always: the in-process lock, then the shard row's share lock (step (a)),
  then the execution row (step (b)). No path takes them in another order, so they cannot
  deadlock. `acquire` and `renew` run outside the in-process lock.

---

## History size limits

| Limit | Value | Why |
|---|---|---|
| Max events per run | 50,000 | replay cost is O(events) |
| Warn threshold | 10,000 | emit a metric and a log line |
| Max single payload | 256 KB inline | larger goes to S3 as a pointer |
| Max total history bytes | 50 MB | hard stop |

On breach: force `ContinueAsNewWorkflowExecution` if the workflow supports it,
otherwise fail the run with a clear error. Silent degradation is the wrong failure
mode here — a workflow that gets slower forever is harder to debug than one that
stops.

---

## Retention

Completed executions keep their history for 7 days, then the row and its events are
deleted by a scheduled job per shard. Archival to S3 as newline-delimited JSON is a
Phase 6 nice-to-have, not a requirement.
