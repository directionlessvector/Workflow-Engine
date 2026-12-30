# Graph Report - repo  (2026-12-30)

## Corpus Check
- 200 files · ~72,631 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1781 nodes · 5993 edges · 80 communities (39 shown, 41 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 1288 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `650490c5`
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
- WorkflowContext
- V1__initial_schema.sql
- DweServerApplication.java
- with
- .spawn
- uuid
- org.springframework.http.ResponseEntity
- E2eHarness
- WorkflowReplayerTest
- .history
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
- .allEvents
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- H
- .history
- .newActivityStub
- dev.dwe.common.event.Event
- java.net.URI
- WorkflowApiTest
- ApiJsonTest
- .of
- TaskIdAllocator
- AppendEventsTest
- WorkerLoopTest
- ReplayRoundsTest
- DestroyedError
- WorkflowCodeException
- .replay
- WorkflowController.java
- PausableDataSource
- WorkflowService
- WorkflowReplayer
- HistoryStore
- StartResult
- .start
- TaskIdOrderTest
- 04 — Build phases
- 07 — Progress log
- Command.java
- JsonValuesTest.java
- .bootstrap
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
9. `ServiceTest` - 30 edges
10. `E2eHarness` - 29 edges

## Surprising Connections (you probably didn't know these)
- `8. Current focus` --references--> `Phase2ExitTest`  [INFERRED]
  CLAUDE.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `Liveness: why the in-process lock comes first` --references--> `ShardLivenessTest`  [INFERRED]
  docs/02-data-model.md → dwe-server/src/test/java/dev/dwe/server/history/ShardLivenessTest.java
- `Phase 2 — Determinism and idempotency (1 week)` --references--> `Phase2ExitTest`  [INFERRED]
  docs/04-phases.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes` --references--> `Phase2ExitTest`  [INFERRED]
  docs/07-progress.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java

## Import Cycles
- None detected.

## Communities (80 total, 41 thin omitted)

### Community 1 - "ShardFencingTest"
Cohesion: 0.30
Nodes (4): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 2 - "duration"
Cohesion: 0.16
Nodes (3): DbTest, HealthEndpointTest, ConnectionSettingsTest

### Community 3 - "03 — Failure modes"
Cohesion: 0.13
Nodes (16): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+8 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.09
Nodes (18): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskCompletedRequest, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, CompleteWorkflowExecution (+10 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 8 - "02 — Data model"
Cohesion: 0.12
Nodes (15): 02 — Data model, `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, Leases, Liveness: why the in-process lock comes first, Retention, `shards` — lease and fencing, Starting a workflow (+7 more)

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.14
Nodes (13): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS) (+5 more)

### Community 13 - "WorkflowContext"
Cohesion: 0.06
Nodes (23): 1. Invariants — never violate these, 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent (+15 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.16
Nodes (4): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DeterministicExecutorTest

### Community 26 - "org.springframework.http.ResponseEntity"
Cohesion: 0.17
Nodes (5): ErrorResponse, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException, StaleTaskException

### Community 27 - "E2eHarness"
Cohesion: 0.08
Nodes (11): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Scenario, CountingDownstream, E2eHarness, Phase2ExitTest, PlaceOrderEndToEndTest, WorkerKillTest, Done (+3 more)

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.12
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 29 - ".history"
Cohesion: 0.24
Nodes (4): NonDeterminismTest, Flipping, FlippingImpl, Steps

### Community 30 - "Worker"
Cohesion: 0.27
Nodes (3): PollTaskRequest, Worker, ActivityMethod

### Community 35 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.06
Nodes (16): AppendResult, ChangeResult, TimerTask, TransferTask, MatchingService, Key, Queue, ShardBootstrap (+8 more)

### Community 37 - "Command"
Cohesion: 0.10
Nodes (17): Commands, History size limits, ADR-012 — The server assigns the next run id on ContinueAsNew, 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), The threads they will pull, and the answers, Out of scope, Command, CancelTimer (+9 more)

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.11
Nodes (6): ADR-014 — Stable event codes and explicit JSON type names, EventTypeCodesTest, Pinned, RetryBackoffTest, ShardBootstrapTest, TaskIdAllocatorTest

### Community 40 - ".allEvents"
Cohesion: 0.14
Nodes (25): Event types, `timer_tasks`, Phase 1 — Single-shard core loop (1 week), 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger, ActivityTimeouts, ActivityTaskCanceled, ActivityTaskCancelRequested (+17 more)

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.13
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.14
Nodes (7): ScheduleActivityTask, StartTimer, CommandApplier, ExecutionState, NewActivity, CommandApplierTest, Architecture at a glance

### Community 43 - "06 — Decision records"
Cohesion: 0.10
Nodes (26): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-008 — Single-threaded deterministic executor per workflow (+18 more)

### Community 44 - ".acquire"
Cohesion: 0.26
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 46 - ".history"
Cohesion: 0.18
Nodes (6): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps

### Community 47 - ".newActivityStub"
Cohesion: 0.17
Nodes (4): ActivityOptions, ActivityStubFactory, DestroyedCoroutineTest, Steps

### Community 49 - "dev.dwe.common.event.Event"
Cohesion: 0.12
Nodes (3): GetHistoryResponse, Workflow, RetryBackoff

### Community 50 - "java.net.URI"
Cohesion: 0.05
Nodes (19): Downstream, InventoryActivities, InventoryActivitiesImpl, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities (+11 more)

### Community 58 - "WorkerLoopTest"
Cohesion: 0.06
Nodes (21): PollActivityTaskResponse, CommandJsonTest, TypeReference<List<Command>>, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest, WorkerMain, WorkerOptions (+13 more)

### Community 59 - "ReplayRoundsTest"
Cohesion: 0.15
Nodes (10): Checkpoint A: SDK, ReplayRoundsTest, ApplicationFailureImpl, Catcher, CatcherImpl, Clocked, ClockedImpl, Steps (+2 more)

### Community 65 - "WorkflowService"
Cohesion: 0.05
Nodes (20): ActivityConflictException, ActivityTransition, AppendRequest, Applied, HistoryConflictException, NewTimer, NewTransferTask, StateChange (+12 more)

### Community 66 - "WorkflowReplayer"
Cohesion: 0.20
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 72 - "04 — Build phases"
Cohesion: 0.07
Nodes (21): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 05 — Testing strategy (+13 more)

### Community 74 - "07 — Progress log"
Cohesion: 0.13
Nodes (14): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, Log, Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop (+6 more)

### Community 78 - ".bootstrap"
Cohesion: 0.22
Nodes (4): ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, StartWorkflowRequest, ShardLivenessTest

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 319 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **41 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `03 — Failure modes`, `EventType`, `Command`, `com.fasterxml.jackson.databind.JsonNode`, `DweJson.java`, `04 — Build phases`, `.allEvents`, `07 — Progress log`, `06 — Decision records`, `Command.java`, `org.junit.jupiter.api.Test`, `H`, `.appendEvent`, `WorkerLoopTest`, `.history`, `.replay`?**
  _High betweenness centrality (0.064) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07692307692307693 - nodes in this community are weakly interconnected._
- **Why does `EventType` connect `EventType` to `Event`, `DweJson.java`, `Worker.java`, `.appendEvent`?**
  _High betweenness centrality (0.050) - this node is a cross-community bridge._
- **Should `03 — Failure modes` be split into smaller, more focused modules?**
  _Cohesion score 0.13333333333333333 - nodes in this community are weakly interconnected._
- **Why does `Event types` connect `.allEvents` to `03 — Failure modes`, `Command`, `com.fasterxml.jackson.databind.JsonNode`, `02 — Data model`, `07 — Progress log`, `06 — Decision records`, `WorkflowContext`?**
  _High betweenness centrality (0.025) - this node is a cross-community bridge._