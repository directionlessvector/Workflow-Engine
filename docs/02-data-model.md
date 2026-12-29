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
    timer_ack_level     TIMESTAMPTZ NOT NULL DEFAULT now()
);
```

`range_id` is the fencing token. It increments on every lease acquisition and never
decreases. The ack levels let a new owner resume scanning without rescanning history.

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

Written in the same transaction as the history append. Deleted once pushed to matching
and acknowledged. `task_id` comes from a per-shard sequence held by the owner, so
ordering within a shard is preserved.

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
`5 STICKY_TIMEOUT`, `6 WORKFLOW_RUN_TIMEOUT`.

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
    PRIMARY KEY (shard_id, workflow_id, run_id, scheduled_event_id)
);
```

`idempotency_key = run_id || ':' || scheduled_event_id`.

**It deliberately excludes `attempt`.** Every retry of the same logical activity
carries the same key, which is the only thing that makes a duplicate harmless
downstream. Folding `attempt` in would silently break the entire guarantee while
still looking correct in tests that never retry.

---

## Event types

Written by the server, read by the SDK during replay.

| Group | Events |
|---|---|
| Lifecycle | `WorkflowExecutionStarted`, `WorkflowExecutionCompleted`, `WorkflowExecutionFailed`, `WorkflowExecutionTimedOut`, `WorkflowExecutionTerminated`, `WorkflowExecutionContinuedAsNew` |
| Workflow task | `WorkflowTaskScheduled`, `WorkflowTaskStarted`, `WorkflowTaskCompleted`, `WorkflowTaskFailed`, `WorkflowTaskTimedOut` |
| Activity | `ActivityTaskScheduled`, `ActivityTaskStarted`, `ActivityTaskCompleted`, `ActivityTaskFailed`, `ActivityTaskTimedOut`, `ActivityTaskCancelRequested`, `ActivityTaskCanceled` |
| Timer | `TimerStarted`, `TimerFired`, `TimerCanceled` |
| External | `WorkflowExecutionSignaled`, `WorkflowExecutionCancelRequested` |
| Marker | `MarkerRecorded` |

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

This single statement is the correctness core. Every history mutation uses it.

```sql
-- inside one transaction, after inserting history_events and transfer_tasks rows
UPDATE workflow_executions e
   SET next_event_id  = :expected_next + :appended_count,
       last_event_time = :now,
       state          = :new_state
  FROM shards s
 WHERE e.shard_id    = :shard_id
   AND e.workflow_id = :workflow_id
   AND e.run_id      = :run_id
   AND e.next_event_id = :expected_next     -- optimistic concurrency
   AND s.shard_id    = :shard_id
   AND s.range_id    = :my_range_id;        -- fencing
```

Zero rows affected means one of two things, and the handling differs:

| Cause | Detection | Action |
|---|---|---|
| `range_id` moved | re-read `shards` | **shut down this shard owner**; it has lost the lease |
| `next_event_id` moved | re-read execution | **reload history and replay**; a signal or another task landed first |

Rolling both checks into one statement is what makes split-brain and the
signal-versus-completion race fall out of the same mechanism rather than needing two
designs. That is worth saying out loud in an interview.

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
