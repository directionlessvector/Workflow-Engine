# Graph Report - repo  (2026-12-30)

## Corpus Check
- 192 files · ~69,151 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1721 nodes · 5720 edges · 81 communities (43 shown, 38 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 1197 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `c54febc8`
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
- .sleep
- V1__initial_schema.sql
- DweServerApplication.java
- with
- .spawn
- uuid
- org.springframework.http.ResponseEntity
- 05 — Testing strategy
- WorkflowReplayerTest
- .replay
- Worker
- AlreadyRunningException
- FencedException
- LeaseBusyException
- RangeExhaustedException
- ActivityStubTest
- TimerProcessor
- Command
- com.fasterxml.jackson.databind.JsonNode
- org.junit.jupiter.api.Test
- assertequals
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- H
- .history
- dev.dwe.common.Failure
- .main
- dev.dwe.common.event.Event
- E2eHarness
- .mapper
- .run
- WorkflowService.java
- AppendEventsTest
- WorkerLoopTest
- Phase 2 plan (approved 2026-12-29)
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
- .run
- TaskIdOrderTest
- 04 — Build phases
- 07 — Progress log
- CLAUDE.md — agent context for this repo
- Command.java
- JsonValuesTest.java
- .bootstrap
- Activity
- DweClient
- DweApiException

## God Nodes (most connected - your core abstractions)
1. `Event` - 71 edges
2. `H` - 49 edges
3. `HistoryStore` - 48 edges
4. `WorkflowService` - 35 edges
5. `WorkerLoopTest` - 34 edges
6. `EventType` - 33 edges
7. `DbTest` - 32 edges
8. `Event types` - 31 edges
9. `ServiceTest` - 29 edges
10. `TimerProcessor` - 28 edges

## Surprising Connections (you probably didn't know these)
- `Phase 2 — Determinism and idempotency (1 week)` --references--> `MarkerRecorded`  [INFERRED]
  docs/04-phases.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021)` --references--> `TimerProcessorTest`  [INFERRED]
  docs/07-progress.md → dwe-server/src/test/java/dev/dwe/server/timer/TimerProcessorTest.java
- `ADR-011 — Versioning strategy deferred, not designed away` --references--> `MarkerRecorded`  [INFERRED]
  docs/06-decisions.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids` --references--> `ShardLivenessTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/history/ShardLivenessTest.java

## Import Cycles
- None detected.

## Communities (81 total, 38 thin omitted)

### Community 0 - "Event"
Cohesion: 0.06
Nodes (25): Event types, `timer_tasks`, Phase 1 — Single-shard core loop (1 week), ADR-020 — Workflow-task failure, timeouts and the timer processor, ADR-021 — At most one pending workflow task per run, Event, ActivityTaskCanceled, ActivityTaskCancelRequested (+17 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.26
Nodes (4): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 2 - "duration"
Cohesion: 0.15
Nodes (3): DbTest, HealthEndpointTest, ConnectionSettingsTest

### Community 3 - "03 — Failure modes"
Cohesion: 0.13
Nodes (16): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+8 more)

### Community 4 - "EventType"
Cohesion: 0.05
Nodes (28): ADR-014 — Stable event codes and explicit JSON type names, EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED (+20 more)

### Community 5 - "ServiceTest"
Cohesion: 0.11
Nodes (11): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, CompleteWorkflowExecution, ActivityRecoveryTest, MutableClock, OnePendingWorkflowTaskTest, PollAndRetryFailureTest (+3 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 8 - "02 — Data model"
Cohesion: 0.22
Nodes (10): 02 — Data model, Commands, History size limits, Leases, Retention, Task ids, Timing, ADR-012 — The server assigns the next run id on ContinueAsNew (+2 more)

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

### Community 13 - ".sleep"
Cohesion: 0.23
Nodes (3): 1. Invariants — never violate these, Rolling, RollingImpl

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.06
Nodes (18): ActivityOptions, ActivityStubFactory, DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest, Flipping (+10 more)

### Community 26 - "org.springframework.http.ResponseEntity"
Cohesion: 0.11
Nodes (7): ErrorResponse, RespondWorkflowTaskCompletedRequest, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException, StaleTaskException, WorkflowApiTest

### Community 27 - "05 — Testing strategy"
Cohesion: 0.22
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.14
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 30 - "Worker"
Cohesion: 0.29
Nodes (3): PollTaskRequest, Worker, ActivityMethod

### Community 35 - "ActivityStubTest"
Cohesion: 0.23
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.06
Nodes (13): AppendResult, TransferTask, MatchingService, Key, Queue, ShardManager, ShardStartup, TimerProcessor (+5 more)

### Community 37 - "Command"
Cohesion: 0.12
Nodes (10): The threads they will pull, and the answers, Out of scope, Command, CancelTimer, FailWorkflowExecution, RecordMarker, RequestCancelActivityTask, WorkflowExecutionFailed (+2 more)

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.12
Nodes (4): RandomAndSideEffectTest, RetryBackoffTest, ShardBootstrapTest, TaskIdAllocatorTest

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.11
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.15
Nodes (6): ScheduleActivityTask, StartTimer, CommandApplier, ExecutionState, CommandApplierTest, Architecture at a glance

### Community 43 - "06 — Decision records"
Cohesion: 0.09
Nodes (23): `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, `shards` — lease and fencing, Tables, `transfer_tasks` — the outbox, `workflow_executions` — mutable state, 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing (+15 more)

### Community 44 - ".acquire"
Cohesion: 0.29
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 46 - ".history"
Cohesion: 0.20
Nodes (9): ActivityTimeouts, ActivityTaskScheduled, RetryPolicy, JsonbReplayTest, Inner, Numeric, NumericImpl, Payload (+1 more)

### Community 50 - "E2eHarness"
Cohesion: 0.05
Nodes (18): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Claims ledger, Downstream, InventoryActivities, InventoryActivitiesImpl, Order, OrderResult, OrderWorkflow (+10 more)

### Community 52 - ".mapper"
Cohesion: 0.07
Nodes (14): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), PollActivityTaskResponse, RespondActivityTaskCompletedRequest, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, StartWorkflowResponse, TaskToken, WorkflowExecutionStarted (+6 more)

### Community 55 - "WorkflowService.java"
Cohesion: 0.13
Nodes (3): ActivityConflictException, HistoryConflictException, TimerGoneException

### Community 57 - "AppendEventsTest"
Cohesion: 0.38
Nodes (3): 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, WorkflowTaskStarted, AppendEventsTest

### Community 58 - "WorkerLoopTest"
Cohesion: 0.13
Nodes (13): FakeServer, Reply, WorkerLoopTest, Broken, BrokenImpl, Order, OrderWorkflow, OrderWorkflowImpl (+5 more)

### Community 59 - "Phase 2 plan (approved 2026-12-29)"
Cohesion: 0.33
Nodes (5): Checkpoint A: SDK, Checkpoint B: server, Checkpoint C: end to end (real processes), Decisions (user-approved, they override the first draft), Phase 2 plan (approved 2026-12-29)

### Community 64 - "PausableDataSource"
Cohesion: 0.11
Nodes (3): ShardBootstrap, PausableDataSource, Pause

### Community 65 - "WorkflowService"
Cohesion: 0.05
Nodes (29): 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), TimerFired, IdempotencyKey, IdempotencyKeyTest, ActivityTransition, AppendRequest, ChangeResult, Applied (+21 more)

### Community 66 - "WorkflowReplayer"
Cohesion: 0.22
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 68 - "ShardContext"
Cohesion: 0.20
Nodes (4): StartWorkflowRequest, ShardContext, TaskIdAllocator, StartSql

### Community 72 - "04 — Build phases"
Cohesion: 0.10
Nodes (14): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 2 — Determinism and idempotency (1 week), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days) (+6 more)

### Community 74 - "07 — Progress log"
Cohesion: 0.12
Nodes (15): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, Log, Phase 0 — Skeleton and schema (+7 more)

### Community 75 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 78 - ".bootstrap"
Cohesion: 0.15
Nodes (7): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest

## Knowledge Gaps
- **26 isolated node(s):** `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED`, `ACTIVITY_TASK_FAILED`, `ACTIVITY_TASK_SCHEDULED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 323 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **38 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `WorkflowService`, `03 — Failure modes`, `EventType`, `Command`, `DweJson.java`, `04 — Build phases`, `02 — Data model`, `07 — Progress log`, `06 — Decision records`, `Command.java`, `org.junit.jupiter.api.Test`, `.history`, `H`, `.mapper`, `AppendEventsTest`, `.replay`?**
  _High betweenness centrality (0.055) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06429070580013976 - nodes in this community are weakly interconnected._
- **Why does `MarkerRecorded` connect `03 — Failure modes` to `Event`, `Command`, `com.fasterxml.jackson.databind.JsonNode`, `04 — Build phases`, `07 — Progress log`, `.apply`, `H`?**
  _High betweenness centrality (0.040) - this node is a cross-community bridge._
- **Should `duration` be split into smaller, more focused modules?**
  _Cohesion score 0.146218487394958 - nodes in this community are weakly interconnected._
- **Why does `EventType` connect `EventType` to `Event`, `DweJson.java`?**
  _High betweenness centrality (0.032) - this node is a cross-community bridge._