-- Phase 0 schema. Transcribed from docs/02-data-model.md; SchemaMigrationTest checks the live
-- catalogs against that document. Never edit this file after commit: add a new migration.

-- shards: lease and fencing. range_id is the fencing token; it only ever increases.
CREATE TABLE shards (
    shard_id            INT PRIMARY KEY,
    range_id            BIGINT      NOT NULL DEFAULT 0,
    owner_id            TEXT,
    lease_expires_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    transfer_ack_level  BIGINT      NOT NULL DEFAULT 0,
    timer_ack_level     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- workflow_executions: mutable state. state: 0 RUNNING, 1 COMPLETED, 2 FAILED, 3 CANCELLED,
-- 4 TIMED_OUT, 5 CONTINUED_AS_NEW, 6 TERMINATED.
CREATE TABLE workflow_executions (
    shard_id            INT         NOT NULL,
    workflow_id         TEXT        NOT NULL,
    run_id              UUID        NOT NULL,
    workflow_type       TEXT        NOT NULL,
    task_queue          TEXT        NOT NULL,
    state               SMALLINT    NOT NULL,   -- see enum above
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

-- history_events: the append-only log. event_id is dense and starts at 1.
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

-- transfer_tasks: the outbox. kind: 0 workflow, 1 activity, 2 close.
CREATE TABLE transfer_tasks (
    shard_id            INT     NOT NULL,
    task_id             BIGINT  NOT NULL,
    kind                SMALLINT NOT NULL,
    workflow_id         TEXT    NOT NULL,
    run_id              UUID    NOT NULL,
    scheduled_event_id  BIGINT,
    task_queue          TEXT    NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (shard_id, task_id)
);

-- timer_tasks. kind: 0 USER_TIMER, 1 ACTIVITY_SCHEDULE_TO_START, 2 ACTIVITY_START_TO_CLOSE,
-- 3 ACTIVITY_RETRY, 4 WORKFLOW_TASK_TIMEOUT, 5 STICKY_TIMEOUT, 6 WORKFLOW_RUN_TIMEOUT.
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

-- activity_state: attempts and the idempotency key.
-- idempotency_key = run_id || ':' || scheduled_event_id. It deliberately excludes attempt.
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
