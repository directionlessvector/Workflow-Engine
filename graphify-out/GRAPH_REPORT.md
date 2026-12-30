# Graph Report - repo  (2026-12-30)

## Corpus Check
- 188 files · ~65,579 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1670 nodes · 5525 edges · 85 communities (45 shown, 40 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 1137 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `5d54641d`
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
- DbTest.java
- with
- .spawn
- org.springframework.http.ResponseEntity
- 04 — Build phases
- 05 — Testing strategy
- TimerProcessor
- .endAttempt
- AlreadyRunningException
- FencedException
- LeaseBusyException
- RangeExhaustedException
- AppendEventsTest
- TransferTask
- Command
- .append
- .mapper
- WorkerLoopTest.java
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- WorkflowReplayerTest
- .history
- ShardManager
- TaskIdAllocator
- Worker
- E2eHarness
- DweClient
- .placeOrder
- dev.dwe.common.RetryPolicy
- WorkflowService.java
- Order
- dev.dwe.common.event.Event
- WorkerMain.java
- DweApiException
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- WorkflowController.java
- PausableDataSource
- WorkflowService
- WorkflowReplayer
- HistoryStore
- ShardContext
- .start
- 07 — Progress log
- TaskIdOrderTest
- ActivityStateTest
- Phase checklist
- CLAUDE.md — agent context for this repo
- ActivityService
- JsonValuesTest.java
- Activity
- ActivityTaskScheduled
- .equalByValue
- handsoff.md

## God Nodes (most connected - your core abstractions)
1. `Event` - 71 edges
2. `H` - 49 edges
3. `HistoryStore` - 43 edges
4. `WorkerLoopTest` - 34 edges
5. `WorkflowService` - 34 edges
6. `EventType` - 33 edges
7. `DbTest` - 32 edges
8. `Event types` - 31 edges
9. `TimerProcessor` - 28 edges
10. `ServiceTest` - 27 edges

## Surprising Connections (you probably didn't know these)
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `Checkpoint A: SDK` --references--> `ReplayRoundsTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/internal/ReplayRoundsTest.java
- `2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits` --references--> `WorkerLoopTest`  [INFERRED]
  docs/07-progress.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure)` --references--> `StateExtras`  [INFERRED]
  docs/07-progress.md → dwe-server/src/main/java/dev/dwe/server/history/StateExtras.java
- `2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure)` --references--> `SchemaMigrationTest`  [INFERRED]
  docs/07-progress.md → dwe-server/src/test/java/dev/dwe/server/SchemaMigrationTest.java

## Import Cycles
- None detected.

## Communities (85 total, 40 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (26): Event types, `timer_tasks`, Phase 1 — Single-shard core loop (1 week), ADR-020 — Workflow-task failure, timeouts and the timer processor, FailWorkflowExecution, Event, ActivityTaskCanceled, ActivityTaskCancelRequested (+18 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.28
Nodes (4): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 3 - "03 — Failure modes"
Cohesion: 0.12
Nodes (17): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+9 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.13
Nodes (7): RespondActivityTaskFailedRequest, CompleteWorkflowExecution, ActivityRecoveryTest, MutableClock, ServiceTest, SleepTest, WorkflowTaskFailureTest

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 8 - "02 — Data model"
Cohesion: 0.14
Nodes (15): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+7 more)

### Community 9 - "HealthEndpointTest.java"
Cohesion: 0.15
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

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.05
Nodes (25): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), ActivityOptions, ActivityStubFactory, DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest (+17 more)

### Community 26 - "org.springframework.http.ResponseEntity"
Cohesion: 0.10
Nodes (9): ErrorResponse, RespondActivityTaskCompletedRequest, RespondWorkflowTaskCompletedRequest, TaskToken, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException, StaleTaskException (+1 more)

### Community 27 - "04 — Build phases"
Cohesion: 0.11
Nodes (13): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 08 — Interview notes (+5 more)

### Community 28 - "05 — Testing strategy"
Cohesion: 0.22
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 29 - "TimerProcessor"
Cohesion: 0.17
Nodes (4): TimerProcessor, Entry, TimerProcessorTest, ManualClock

### Community 30 - ".endAttempt"
Cohesion: 0.19
Nodes (7): ActivityTransition, Applied, NewActivity, NewTimer, StateExtras, TimerSelector, Code area in focus

### Community 35 - "AppendEventsTest"
Cohesion: 0.22
Nodes (10): `transfer_tasks` — the outbox, ADR-016 — Transfer task lifecycle: delete at Started, reload at startup, ADR-018 — Activity state machine: retries live in `activity_state`, not in history, ADR-019 — Replay is an event loop over workflow tasks; time and determinism come from the log, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, ActivityTaskStarted, WorkflowTaskCompleted (+2 more)

### Community 36 - "TransferTask"
Cohesion: 0.16
Nodes (6): TransferTask, MatchingService, Key, Queue, TransferTaskRecoveryTest, MatchingServiceTest

### Community 37 - "Command"
Cohesion: 0.10
Nodes (13): The threads they will pull, and the answers, Checkpoint A: SDK, Checkpoint B: server, Checkpoint C: end to end (real processes), Decisions (user-approved, they override the first draft), Out of scope, Phase 2 plan (approved 2026-12-29), Command (+5 more)

### Community 38 - ".append"
Cohesion: 0.26
Nodes (5): 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), TimerFired, AppendRequest, StateChange, TimerStoreTest

### Community 39 - ".mapper"
Cohesion: 0.07
Nodes (10): StartWorkflowResponse, WorkflowExecutionStarted, IdempotencyKey, ApiJsonTest, CommandJsonTest, TypeReference<List<Command>>, EventJsonTest, TypeReference<List<Event>> (+2 more)

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.13
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.18
Nodes (3): ScheduleActivityTask, CommandApplier, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.10
Nodes (15): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-008 — Single-threaded deterministic executor per workflow (+7 more)

### Community 44 - ".acquire"
Cohesion: 0.25
Nodes (4): DatabaseException, ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 45 - "WorkflowReplayerTest"
Cohesion: 0.05
Nodes (32): PollActivityTaskResponse, WorkflowDefinition, ActivityStubTest, Order, Payments, Receipt, H, NonDeterminismTest (+24 more)

### Community 46 - ".history"
Cohesion: 0.20
Nodes (6): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps

### Community 47 - "ShardManager"
Cohesion: 0.24
Nodes (3): ShardBootstrap, ShardManager, ShardStartup

### Community 49 - "Worker"
Cohesion: 0.14
Nodes (6): PollTaskRequest, RespondWorkflowTaskFailedRequest, ActivityFailure, ApplicationFailure, Worker, ActivityMethod

### Community 50 - "E2eHarness"
Cohesion: 0.12
Nodes (6): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Claims ledger, CountingDownstream, E2eHarness, PlaceOrderEndToEndTest, WorkerKillTest

### Community 55 - "WorkflowService.java"
Cohesion: 0.10
Nodes (5): ActivityConflictException, AppendResult, ChangeResult, HistoryConflictException, TimerGoneException

### Community 56 - "Order"
Cohesion: 0.17
Nodes (6): InventoryActivities, Order, OrderResult, PaymentActivities, Receipt, Reservation

### Community 58 - "WorkerMain.java"
Cohesion: 0.15
Nodes (6): InventoryActivitiesImpl, OrderWorkflow, OrderWorkflowImpl, PaymentActivitiesImpl, WorkerMain, WorkerOptions

### Community 65 - "WorkflowService"
Cohesion: 0.20
Nodes (5): ExecutionState, NewTransferTask, TimerTask, TimerService, WorkflowService

### Community 66 - "WorkflowReplayer"
Cohesion: 0.22
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 68 - "ShardContext"
Cohesion: 0.28
Nodes (4): StartWorkflowRequest, StartResult, ShardContext, StartSql

### Community 70 - "07 — Progress log"
Cohesion: 0.14
Nodes (13): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema (+5 more)

### Community 74 - "Phase checklist"
Cohesion: 0.17
Nodes (10): Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 2 — Determinism and idempotency, Phase 3 — Sharding, leases, fencing, Phase 4 — Chaos and deterministic simulation, Phase 5 — Scale, Phase 6 — AWS and write-up, Phase checklist (+2 more)

### Community 75 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 81 - "ActivityTaskScheduled"
Cohesion: 0.43
Nodes (4): ActivityTimeouts, ActivityTaskScheduled, RetryPolicy, Samples

### Community 83 - "handsoff.md"
Cohesion: 0.29
Nodes (5): Done, Next step, Not done / open, Rules in force, What we are doing

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 318 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **40 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `duration`, `AppendEventsTest`, `ShardContext`, `EventType`, `07 — Progress log`, `03 — Failure modes`, `WorkerLoopTest.java`, `.append`, `Phase checklist`, `02 — Data model`, `.mapper`, `DweJson.java`, `06 — Decision records`, `WorkflowReplayerTest`, `ActivityTaskScheduled`, `04 — Build phases`?**
  _High betweenness centrality (0.066) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06568832983927324 - nodes in this community are weakly interconnected._
- **Why does `Command` connect `Command` to `Event`, `ServiceTest`, `07 — Progress log`, `DweJson.java`, `WorkerLoopTest.java`, `02 — Data model`, `Phase checklist`, `.apply`, `.mapper`, `04 — Build phases`?**
  _High betweenness centrality (0.028) - this node is a cross-community bridge._
- **Should `03 — Failure modes` be split into smaller, more focused modules?**
  _Cohesion score 0.125 - nodes in this community are weakly interconnected._
- **Why does `ShardContext` connect `ShardContext` to `WorkflowService`, `duration`, `AppendEventsTest`, `ShardFencingTest`, `.start`, `07 — Progress log`, `TaskIdOrderTest`, `.bootstrap`, `ShardManager`, `TaskIdAllocator`, `uuid`?**
  _High betweenness centrality (0.025) - this node is a cross-community bridge._