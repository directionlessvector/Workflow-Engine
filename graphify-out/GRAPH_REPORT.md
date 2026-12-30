# Graph Report - repo  (2026-12-30)

## Corpus Check
- 189 files · ~66,198 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1691 nodes · 5556 edges · 82 communities (42 shown, 40 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 1143 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `11e22880`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- duration
- 03 — Failure modes
- EventType
- ServiceTest
- Durable Workflow Engine (DWE)
- DweJson.java
- 02 — Data model
- HealthEndpointTest.java
- postgres
- spring
- 01 — Architecture
- .now
- V1__initial_schema.sql
- DweServerApplication.java
- .newActivityStub
- with
- .spawn
- javax.sql.DataSource
- org.springframework.http.ResponseEntity
- 04 — Build phases
- .mapper
- GoldenJsonTest
- PartialIndexesEnforceTheirRules
- AlreadyRunningException
- FencedException
- LeaseBusyException
- RangeExhaustedException
- Coroutine
- TimerProcessor
- Command
- Order
- org.junit.jupiter.api.Test
- WorkerLoopTest.java
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- WorkflowReplayerTest
- .history
- .of
- TaskIdAllocatorTest
- dev.dwe.common.Failure
- E2eHarness
- .aCatchBlockCannotEmitACommandWhileTheCoroutineIsBeingDestroyed
- .run
- dev.dwe.common.RetryPolicy
- dev.dwe.common.event.Event
- .run
- Uncaught
- WorkerLoopTest
- Phase 2 plan (approved 2026-12-29)
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- DweClient
- PausableDataSource
- WorkflowService
- WorkflowReplayer
- HistoryStore
- ShardContext
- .start
- TaskIdOrderTest
- JsonbReplayTest.java
- Phase checklist
- CLAUDE.md — agent context for this repo
- uuid
- JsonValuesTest.java
- .bootstrap
- GoldenJsonTest.java
- Activity
- .equalByValue
- handsoff.md

## God Nodes (most connected - your core abstractions)
1. `Event` - 71 edges
2. `H` - 49 edges
3. `HistoryStore` - 37 edges
4. `WorkflowService` - 35 edges
5. `WorkerLoopTest` - 34 edges
6. `EventType` - 33 edges
7. `DbTest` - 32 edges
8. `Event types` - 31 edges
9. `ServiceTest` - 28 edges
10. `Command` - 27 edges

## Surprising Connections (you probably didn't know these)
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `Liveness: why the in-process lock comes first` --references--> `ShardLivenessTest`  [INFERRED]
  docs/02-data-model.md → dwe-server/src/test/java/dev/dwe/server/history/ShardLivenessTest.java
- `Phase 0 — Skeleton and schema (2–3 days)` --references--> `Event`  [INFERRED]
  docs/04-phases.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `2026-12-29 — Phase 0: skeleton and schema` --references--> `Event`  [INFERRED]
  docs/07-progress.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Phase 0 — Skeleton and schema` --references--> `Event`  [INFERRED]
  docs/07-progress.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java

## Import Cycles
- None detected.

## Communities (82 total, 40 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (22): Event types, `timer_tasks`, Phase 1 — Single-shard core loop (1 week), Event, ActivityTaskCanceled, ActivityTaskCancelRequested, ActivityTaskCompleted, ActivityTaskFailed (+14 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.28
Nodes (4): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 3 - "03 — Failure modes"
Cohesion: 0.09
Nodes (24): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+16 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.12
Nodes (9): PollWorkflowTaskResponse, RespondActivityTaskFailedRequest, CompleteWorkflowExecution, ActivityRecoveryTest, MutableClock, PollAndRetryFailureTest, ServiceTest, SleepTest (+1 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.18
Nodes (11): Architecture at a glance, Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status (+3 more)

### Community 8 - "02 — Data model"
Cohesion: 0.11
Nodes (19): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Liveness: why the in-process lock comes first, Retention (+11 more)

### Community 9 - "HealthEndpointTest.java"
Cohesion: 0.18
Nodes (3): ServerConfig, PostgresContainerConfig, ClockConfig

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.14
Nodes (13): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS) (+5 more)

### Community 13 - ".now"
Cohesion: 0.15
Nodes (6): 1. Invariants — never violate these, ADR-007 — Workflow time from history, not wall clock, Rolling, RollingImpl, Sleeper, SleeperImpl

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - ".newActivityStub"
Cohesion: 0.19
Nodes (4): ActivityOptions, ActivityStubFactory, Catcher, CatcherImpl

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 26 - "org.springframework.http.ResponseEntity"
Cohesion: 0.15
Nodes (6): ErrorResponse, ApiExceptionHandler, CommandApplier, InvalidCommandException, RequestIdConflictException, StaleTaskException

### Community 27 - "04 — Build phases"
Cohesion: 0.10
Nodes (14): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like (+6 more)

### Community 36 - "TimerProcessor"
Cohesion: 0.06
Nodes (15): AppendResult, ChangeResult, TimerTask, TransferTask, MatchingService, Key, Queue, ShardManager (+7 more)

### Community 37 - "Command"
Cohesion: 0.09
Nodes (12): The threads they will pull, and the answers, Out of scope, Command, CancelTimer, FailWorkflowExecution, RecordMarker, RequestCancelActivityTask, WorkflowExecutionFailed (+4 more)

### Community 38 - "Order"
Cohesion: 0.31
Nodes (6): Order, OrderWorkflow, OrderWorkflowImpl, Outcome, Stubborn, StubbornImpl

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.14
Nodes (6): ADR-014 — Stable event codes and explicit JSON type names, StartWorkflowResponse, ApiJsonTest, EventTypeCodesTest, Pinned, ShardBootstrapTest

### Community 42 - ".apply"
Cohesion: 0.20
Nodes (3): ScheduleActivityTask, ExecutionState, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.12
Nodes (24): `transfer_tasks` — the outbox, 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not (+16 more)

### Community 44 - ".acquire"
Cohesion: 0.29
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 45 - "WorkflowReplayerTest"
Cohesion: 0.08
Nodes (20): Checkpoint A: SDK, StartTimer, WorkflowDefinition, ActivityStubTest, Order, Payments, Receipt, H (+12 more)

### Community 46 - ".history"
Cohesion: 0.16
Nodes (9): ActivityTimeouts, ActivityTaskScheduled, RetryPolicy, JsonbReplayTest, Inner, Numeric, NumericImpl, Payload (+1 more)

### Community 50 - "E2eHarness"
Cohesion: 0.05
Nodes (17): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Claims ledger, InventoryActivities, InventoryActivitiesImpl, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl (+9 more)

### Community 52 - ".run"
Cohesion: 0.38
Nodes (3): Flipping, FlippingImpl, Steps

### Community 55 - "dev.dwe.common.event.Event"
Cohesion: 0.10
Nodes (5): GetHistoryResponse, RetryBackoff, ActivityConflictException, HistoryConflictException, TimerGoneException

### Community 56 - ".run"
Cohesion: 0.33
Nodes (3): Clocked, ClockedImpl, Steps

### Community 57 - "Uncaught"
Cohesion: 0.47
Nodes (3): ApplicationFailureImpl, Uncaught, UncaughtActivityFailureImpl

### Community 58 - "WorkerLoopTest"
Cohesion: 0.11
Nodes (16): PollActivityTaskResponse, WorkerMain, WorkerOptions, FakeServer, Reply, WorkerLoopTest, Broken, BrokenImpl (+8 more)

### Community 59 - "Phase 2 plan (approved 2026-12-29)"
Cohesion: 0.50
Nodes (3): Checkpoint B: server, Checkpoint C: end to end (real processes), Phase 2 plan (approved 2026-12-29)

### Community 63 - "DweClient"
Cohesion: 0.05
Nodes (11): PollTaskRequest, RespondActivityTaskCompletedRequest, RespondWorkflowTaskCompletedRequest, TaskToken, Downstream, DweApiException, DweClient, Worker (+3 more)

### Community 65 - "WorkflowService"
Cohesion: 0.07
Nodes (18): 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), TimerFired, ActivityTransition, AppendRequest, Applied, NewActivity, NewTimer, NewTransferTask (+10 more)

### Community 66 - "WorkflowReplayer"
Cohesion: 0.22
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 68 - "ShardContext"
Cohesion: 0.31
Nodes (4): StartWorkflowRequest, StartResult, ShardContext, StartSql

### Community 71 - "TaskIdOrderTest"
Cohesion: 0.27
Nodes (3): 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, TaskIdOrderTest, Snapshots

### Community 74 - "Phase checklist"
Cohesion: 0.14
Nodes (13): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Project defined, Log, Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 2 — Determinism and idempotency (+5 more)

### Community 75 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 78 - ".bootstrap"
Cohesion: 0.22
Nodes (3): ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest

### Community 83 - "handsoff.md"
Cohesion: 0.29
Nodes (5): Done, Next step, Not done / open, Rules in force, What we are doing

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 319 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **40 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `WorkflowService`, `03 — Failure modes`, `EventType`, `Command`, `DweJson.java`, `WorkerLoopTest.java`, `02 — Data model`, `Phase checklist`, `06 — Decision records`, `org.junit.jupiter.api.Test`, `WorkflowReplayerTest`, `.history`, `.mapper`?**
  _High betweenness centrality (0.060) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06775510204081632 - nodes in this community are weakly interconnected._
- **Why does `MarkerRecorded` connect `03 — Failure modes` to `Event`, `Command`, `Phase checklist`, `.apply`, `WorkflowReplayerTest`, `com.fasterxml.jackson.databind.JsonNode`?**
  _High betweenness centrality (0.031) - this node is a cross-community bridge._
- **Should `duration` be split into smaller, more focused modules?**
  _Cohesion score 0.1419607843137255 - nodes in this community are weakly interconnected._
- **Why does `07 — Progress log` connect `Phase checklist` to `WorkflowService`, `TaskIdOrderTest`, `06 — Decision records`, `.bootstrap`, `E2eHarness`, `.spawn`, `04 — Build phases`?**
  _High betweenness centrality (0.029) - this node is a cross-community bridge._