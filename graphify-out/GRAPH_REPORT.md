# Graph Report - repo  (2026-12-29)

## Corpus Check
- 157 files · ~53,481 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1361 nodes · 4022 edges · 76 communities (42 shown, 34 thin omitted)
- Extraction: 82% EXTRACTED · 18% INFERRED · 0% AMBIGUOUS · INFERRED: 724 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `9b448ffc`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- 03 — Failure modes
- EventType
- org.junit.jupiter.api.Test
- Durable Workflow Engine (DWE)
- DweJson.java
- 02 — Data model
- HealthEndpointTest.java
- postgres
- spring
- 01 — Architecture
- CLAUDE.md — agent context for this repo
- V1__initial_schema.sql
- DweServerApplication.java
- DbTest
- with
- .spawn
- org.springframework.http.ResponseEntity
- 04 — Build phases
- 05 — Testing strategy
- 08 — Interview notes
- AlreadyRunningException
- FencedException
- LeaseBusyException
- RangeExhaustedException
- AppendEventsTest
- ShardManager
- Command
- .allEvents
- .mapper
- WorkerLoopTest.java
- SchemaMigrationTest
- .apply
- 06 — Decision records
- PartialIndexesEnforceTheirRules
- WorkflowReplayerTest
- WorkflowApiTest.java
- 2. Components
- TaskIdAllocator
- WorkerLoopTest
- E2eHarness
- DweClient
- .placeOrder
- .newActivityStub
- WorkflowService.java
- Order
- dev.dwe.common.event.Event
- DweClient.java
- DweApiException
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- WorkflowController.java
- PausableDataSource
- .pollActivityTask
- WorkflowReplayer
- HistoryStore
- ShardContext
- .start
- 07 — Progress log
- TaskIdOrderTest
- .run
- PostgresContainerConfig.java
- Tables
- ContinueAsNewWorkflowExecution

## God Nodes (most connected - your core abstractions)
1. `Event` - 70 edges
2. `H` - 43 edges
3. `EventType` - 33 edges
4. `Event types` - 29 edges
5. `WorkerLoopTest` - 28 edges
6. `WorkflowReplayerTest` - 27 edges
7. `Command` - 27 edges
8. `HistoryStore` - 26 edges
9. `DbTest` - 26 edges
10. `ShardContext` - 26 edges

## Surprising Connections (you probably didn't know these)
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `History size limits` --references--> `ContinueAsNewWorkflowExecution`  [INFERRED]
  docs/02-data-model.md → dwe-common/src/main/java/dev/dwe/common/command/Command.java
- `Liveness: why the in-process lock comes first` --references--> `ShardLivenessTest`  [INFERRED]
  docs/02-data-model.md → dwe-server/src/test/java/dev/dwe/server/history/ShardLivenessTest.java
- `2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start` --references--> `ApiJsonTest`  [INFERRED]
  docs/07-progress.md → dwe-common/src/test/java/dev/dwe/common/api/ApiJsonTest.java
- `Checkpoint A: SDK` --references--> `ApiJsonTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-common/src/test/java/dev/dwe/common/api/ApiJsonTest.java

## Import Cycles
- None detected.

## Communities (76 total, 34 thin omitted)

### Community 1 - "ShardFencingTest"
Cohesion: 0.26
Nodes (4): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 3 - "03 — Failure modes"
Cohesion: 0.17
Nodes (12): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth, 5. Poison workflow task (+4 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "org.junit.jupiter.api.Test"
Cohesion: 0.09
Nodes (8): ADR-014 — Stable event codes and explicit JSON type names, CommandJsonTest, TypeReference<List<Command>>, EventTypeCodesTest, Pinned, IdempotencyKeyTest, ShardBootstrapTest, TaskIdAllocatorTest

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 8 - "02 — Data model"
Cohesion: 0.18
Nodes (10): 02 — Data model, History size limits, Leases, Liveness: why the in-process lock comes first, Retention, Starting a workflow, Task ids, The conditional write (+2 more)

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.25
Nodes (7): 01 — Architecture, 1. The defining split, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS)

### Community 13 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.05
Nodes (29): 1. Invariants — never violate these, 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent (+21 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "DbTest"
Cohesion: 0.13
Nodes (3): DbTest, HealthEndpointTest, ConnectionSettingsTest

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.17
Nodes (3): DeterministicExecutor, Coroutine, DeterministicExecutorTest

### Community 26 - "org.springframework.http.ResponseEntity"
Cohesion: 0.16
Nodes (5): ErrorResponse, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException, StaleTaskException

### Community 27 - "04 — Build phases"
Cohesion: 0.17
Nodes (12): 12. Lost `sideEffect()` value, 8. Workflow versioning, 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 2 — Determinism and idempotency (1 week), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week) (+4 more)

### Community 28 - "05 — Testing strategy"
Cohesion: 0.25
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 29 - "08 — Interview notes"
Cohesion: 0.25
Nodes (7): 08 — Interview notes, One-liners worth having ready, Resume bullets, The 90-second pitch, The threads they will pull, and the answers, What not to do, Whiteboard sequence

### Community 35 - "AppendEventsTest"
Cohesion: 0.34
Nodes (3): WorkflowTaskCompleted, AppendResult, AppendEventsTest

### Community 36 - "ShardManager"
Cohesion: 0.07
Nodes (13): DatabaseException, TransferTask, MatchingService, Key, Queue, ShardBootstrap, ShardLease, ShardLeaseRepository (+5 more)

### Community 37 - "Command"
Cohesion: 0.14
Nodes (9): Out of scope, ActivityTimeouts, Command, CancelTimer, RequestCancelActivityTask, ScheduleActivityTask, ActivityTaskScheduled, RetryPolicy (+1 more)

### Community 38 - ".allEvents"
Cohesion: 0.15
Nodes (21): Event types, Phase 1 — Single-shard core loop (1 week), FailWorkflowExecution, ActivityTaskCanceled, ActivityTaskCancelRequested, ActivityTaskFailed, ActivityTaskTimedOut, TimerCanceled (+13 more)

### Community 39 - ".mapper"
Cohesion: 0.07
Nodes (11): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), PollActivityTaskResponse, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, StartWorkflowResponse, TaskToken, ApiJsonTest, EventJsonTest (+3 more)

### Community 42 - ".apply"
Cohesion: 0.24
Nodes (5): WorkflowExecutionCompleted, CommandApplier, Applied, ExecutionState, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.10
Nodes (24): `transfer_tasks` — the outbox, 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not (+16 more)

### Community 45 - "WorkflowReplayerTest"
Cohesion: 0.07
Nodes (26): Checkpoint A: SDK, CompleteWorkflowExecution, StartTimer, WorkflowDefinition, ActivityStubTest, Order, Payments, Receipt (+18 more)

### Community 46 - "WorkflowApiTest.java"
Cohesion: 0.20
Nodes (3): RespondActivityTaskCompletedRequest, RespondWorkflowTaskCompletedRequest, WorkflowApiTest

### Community 47 - "2. Components"
Cohesion: 0.33
Nodes (6): 2. Components, Frontend API (stateless), History service (sharded, stateful), Matching service, Timer processor, Worker (SDK + user code)

### Community 49 - "WorkerLoopTest"
Cohesion: 0.09
Nodes (16): PollTaskRequest, WorkerMain, Worker, ActivityMethod, WorkerOptions, FakeServer, Reply, WorkerLoopTest (+8 more)

### Community 50 - "E2eHarness"
Cohesion: 0.12
Nodes (6): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Claims ledger, CountingDownstream, E2eHarness, PlaceOrderEndToEndTest, WorkerKillTest

### Community 52 - ".placeOrder"
Cohesion: 0.22
Nodes (4): OrderResult, OrderWorkflow, OrderWorkflowImpl, WorkflowMethod

### Community 54 - ".newActivityStub"
Cohesion: 0.14
Nodes (6): ActivityOptions, ActivityStubFactory, DestroyedCoroutineTest, Steps, Catcher, CatcherImpl

### Community 55 - "WorkflowService.java"
Cohesion: 0.15
Nodes (3): IdempotencyKey, HistoryConflictException, WorkflowService

### Community 56 - "Order"
Cohesion: 0.18
Nodes (5): InventoryActivities, Order, PaymentActivities, Receipt, Reservation

### Community 58 - "DweClient.java"
Cohesion: 0.19
Nodes (3): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.20
Nodes (5): RecordMarker, ActivityTaskCompleted, WorkflowExecutionSignaled, WorkflowContext, Outcome

### Community 66 - "WorkflowReplayer"
Cohesion: 0.22
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 68 - "ShardContext"
Cohesion: 0.30
Nodes (3): StartWorkflowRequest, ShardContext, StartSql

### Community 70 - "07 — Progress log"
Cohesion: 0.18
Nodes (10): ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, 2026-12-29 — Project defined (+2 more)

### Community 72 - ".run"
Cohesion: 0.33
Nodes (3): Clocked, ClockedImpl, Steps

### Community 74 - "Tables"
Cohesion: 0.33
Nodes (6): `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, `shards` — lease and fencing, Tables, `timer_tasks`, `workflow_executions` — mutable state

### Community 75 - "ContinueAsNewWorkflowExecution"
Cohesion: 0.67
Nodes (4): Commands, ADR-012 — The server assigns the next run id on ContinueAsNew, ContinueAsNewWorkflowExecution, WorkflowExecutionContinuedAsNew

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 295 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **34 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `AppendEventsTest`, `ShardContext`, `EventType`, `07 — Progress log`, `.allEvents`, `WorkerLoopTest.java`, `Command`, `.apply`, `06 — Decision records`, `ContinueAsNewWorkflowExecution`, `CLAUDE.md — agent context for this repo`, `DweJson.java`, `.mapper`, `WorkflowReplayerTest`, `uuid`, `org.junit.jupiter.api.Test`, `04 — Build phases`, `com.fasterxml.jackson.databind.JsonNode`?**
  _High betweenness centrality (0.080) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07692307692307693 - nodes in this community are weakly interconnected._
- **Why does `Order` connect `Order` to `dev.dwe.common.event.Event`, `duration`, `.placeOrder`, `E2eHarness`?**
  _High betweenness centrality (0.032) - this node is a cross-community bridge._
- **Are the 18 inferred relationships involving `H` (e.g. with `.aCallWhoseActivityCompletedInHistoryReturnsTheStoredResultAndRecordsNothing()` and `.aCallWhoseActivityIsScheduledButNotYetCompletedBlocksWithoutRecordingAgain()`) actually correct?**
  _`H` has 18 INFERRED edges - model-reasoned connections that need verification._
- **Should `EventType` be split into smaller, more focused modules?**
  _Cohesion score 0.06628787878787878 - nodes in this community are weakly interconnected._