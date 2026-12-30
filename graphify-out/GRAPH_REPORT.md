# Graph Report - repo  (2026-12-30)

## Corpus Check
- 247 files · ~112,132 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 2357 nodes · 8321 edges · 108 communities (65 shown, 43 thin omitted)
- Extraction: 78% EXTRACTED · 22% INFERRED · 0% AMBIGUOUS · INFERRED: 1833 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `7d5ac29a`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- DbTest
- FencedException.java
- 03 — Failure modes
- EventType
- ServiceTest
- Durable Workflow Engine (DWE)
- IdSource
- javax.sql.DataSource
- postgres
- spring
- 01 — Architecture
- dev.dwe.sdk.WorkflowMethod
- V1__initial_schema.sql
- SimCluster.java
- Phase 4 Implementation Plan: chaos and deterministic simulation
- with
- .spawn
- duration
- WorkflowApiTest
- Phase2ExitTest
- WorkflowReplayerTest
- ShardManagerTest
- Worker
- AlreadyRunningException
- .killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem
- LeaseBusyException
- RangeExhaustedException
- ActivityStubTest
- TimerProcessor
- Command
- org.springframework.http.ResponseEntity
- org.junit.jupiter.api.Test
- ShardManager
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- H
- .history
- Order
- .start
- dev.dwe.common.Failure
- Step
- Phase 3 Implementation Plan: sharding, leases, failover
- E2eHarness
- DweJson.java
- .now
- MatchingService
- PausableDataSource
- RelinquishTest
- WorkerLoopTest
- .run
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- LeaseRenewerTest
- PollTaskRequest
- WorkflowService
- WorkflowTaskStarted
- LeaseRenewer
- HistoryStore
- RetryBackoffTest
- WorkflowService.java
- OwnerDirectoryTest
- 02 — Data model
- TopologyPollingTest
- RenewUnderLoadTest
- ForwardingTest
- CountingDownstream
- JsonValuesTest.java
- .aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock
- JsonbReplayTest.java
- java.net.URI
- FailoverAcquisitionTest
- ActivityStateTest
- Design answers
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- Checkpoint C: failover and the exit criteria
- CommandApplier
- .history
- CLAUDE.md — agent context for this repo
- ShardManager.java
- TransferTaskRecoveryTest
- OwnerDirectory
- ShardReloadBenchmark
- ShardCountMismatchException
- ShardLeaseRepository
- DbTestIsolationTest.java
- DweClient
- ActivityConflictException.java
- EventLandsDuringCompletionTest
- RequestIdConflictException
- StaleTaskException
- TimeoutType

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 88 edges
2. `Event` - 78 edges
3. `HistoryStore` - 59 edges
4. `DweClient` - 51 edges
5. `WorkflowService` - 49 edges
6. `H` - 49 edges
7. `E2eHarness` - 46 edges
8. `DbTest` - 42 edges
9. `StartWorkflowRequest` - 35 edges
10. `WorkerLoopTest` - 35 edges

## Surprising Connections (you probably didn't know these)
- `ADR-029 — "Effect once per key" means one stable key and no effect without a schedule` --references--> `ActivityTaskScheduled`  [INFERRED]
  docs/06-decisions.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `What we are doing` --references--> `SeedReproducesTest`  [INFERRED]
  handsoff.md → dwe-sim/src/test/java/dev/dwe/sim/SeedReproducesTest.java
- `ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag` --references--> `RetryAfterCommitTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/api/RetryAfterCommitTest.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Task C1: Transfer scan backstop` --references--> `MatchingService`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java

## Import Cycles
- None detected.

## Communities (108 total, 43 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (29): Event types, `timer_tasks`, ADR-018 — Activity state machine: retries live in `activity_state`, not in history, ADR-020 — Workflow-task failure, timeouts and the timer processor, ADR-021 — At most one pending workflow task per run, 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger, Decisions (user-approved, they override the first draft) (+21 more)

### Community 1 - "DbTest"
Cohesion: 0.06
Nodes (15): StartResult, DbTest, HealthEndpointTest, AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath, StartSql (+7 more)

### Community 3 - "03 — Failure modes"
Cohesion: 0.07
Nodes (28): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth, 5. Poison workflow task (+20 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.07
Nodes (18): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskCompletedRequest, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, CompleteWorkflowExecution (+10 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 8 - "IdSource"
Cohesion: 0.09
Nodes (7): IdSource, SeededIds, SimCluster, Options, Server, VirtualClock, Code area in focus

### Community 9 - "javax.sql.DataSource"
Cohesion: 0.10
Nodes (3): ServerConfig, LeasePool, ShardBootstrap

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.14
Nodes (13): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS) (+5 more)

### Community 13 - "dev.dwe.sdk.WorkflowMethod"
Cohesion: 0.10
Nodes (12): Checkpoint A: SDK, ScenarioWorkflow, RandomAndSideEffectTest, Effecting, EffectingImpl, Rolling, RollingImpl, ApplicationFailureImpl (+4 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.06
Nodes (33): 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint, 4. Runtime of the 10,000-workflow run, and what runs in CI, ADRs (each written before its code), Checkpoint S0: seams and the fingerprint, Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, O1, Checkpoint S2: faults, I2, I5, Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1) (+25 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (6): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 25 - "duration"
Cohesion: 0.08
Nodes (4): ActivityRow, ExecutionState, ShardContext, ConnectionSettingsTest

### Community 26 - "WorkflowApiTest"
Cohesion: 0.20
Nodes (3): RespondWorkflowTaskCompletedRequest, RetryAfterCommitTest, WorkflowApiTest

### Community 27 - "Phase2ExitTest"
Cohesion: 0.23
Nodes (3): Scenario, CountingDownstream, Phase2ExitTest

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.11
Nodes (14): WorkflowDefinition, WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl (+6 more)

### Community 30 - "Worker"
Cohesion: 0.21
Nodes (3): Worker, ActivityMethod, Owner

### Community 32 - ".killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem"
Cohesion: 0.13
Nodes (11): Phase 3 — Sharding, leases, fencing (1 week), ADR-028 — What a simulation seed reproduces, and the seams that make it so, 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, Phase 3 — Sharding, leases, fencing, 1. What a seed reproduces, 2. Which faults run in-process and which need real processes, Design answers (+3 more)

### Community 35 - "ActivityStubTest"
Cohesion: 0.14
Nodes (6): ActivityOptions, ActivityStubFactory, ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.14
Nodes (4): TimerProcessor, Entry, TimerProcessorTest, ManualClock

### Community 37 - "Command"
Cohesion: 0.08
Nodes (13): 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), Checkpoint B: server, Checkpoint C: end to end (real processes), Out of scope, Phase 2 plan (approved 2026-12-29), Command, CancelTimer, FailWorkflowExecution (+5 more)

### Community 38 - "org.springframework.http.ResponseEntity"
Cohesion: 0.09
Nodes (5): StartWorkflowResponse, ApiExceptionHandler, NotShardOwnerException, ShardUnavailableException, WorkflowController

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.09
Nodes (10): ADR-014 — Stable event codes and explicit JSON type names, GetHistoryResponse, WorkflowExecutionStarted, ApiJsonTest, EventJsonTest, TypeReference<List<Event>>, EventTypeCodesTest, Pinned (+2 more)

### Community 40 - "ShardManager"
Cohesion: 0.13
Nodes (3): ADR-022 — Routing by FNV-1a, a fixed shard count, and fair share for one TTL, ShardManager, BackgroundDefaultTest

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.11
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.14
Nodes (8): ActivityTimeouts, ScheduleActivityTask, StartTimer, WorkflowExecutionCompleted, RetryPolicy, NewActivity, CommandApplierTest, Architecture at a glance

### Community 43 - "06 — Decision records"
Cohesion: 0.10
Nodes (19): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-008 — Single-threaded deterministic executor per workflow (+11 more)

### Community 46 - ".history"
Cohesion: 0.26
Nodes (6): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps

### Community 47 - "Order"
Cohesion: 0.11
Nodes (9): InventoryActivities, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities, Receipt, Reservation (+1 more)

### Community 50 - "Step"
Cohesion: 0.14
Nodes (5): ScenarioActivities, ScenarioWorkflowImpl, Step, Activity, Context

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.10
Nodes (19): ADRs (each written before its code), Checkpoint A: shards and leases inside one process (no second server yet), Checkpoint B: two servers, routing and discovery, Checkpoint D (optional, only on your approval): Kafka task transfer, CLAUDE.md §1 impact, File structure, Findings that shape the plan, Global Constraints (+11 more)

### Community 54 - ".now"
Cohesion: 0.12
Nodes (14): 1. Invariants — never violate these, `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, `shards` — lease and fencing, Tables, `transfer_tasks` — the outbox, `workflow_executions` — mutable state, 1. Non-determinism on replay (+6 more)

### Community 55 - "MatchingService"
Cohesion: 0.22
Nodes (5): MatchingService, Key, Queue, Ref, MatchingServiceTest

### Community 57 - "RelinquishTest"
Cohesion: 0.16
Nodes (3): TimerTask, ShardRouter, RelinquishTest

### Community 58 - "WorkerLoopTest"
Cohesion: 0.12
Nodes (15): PollActivityTaskResponse, WorkerMain, FakeServer, Reply, WorkerLoopTest, Broken, BrokenImpl, Order (+7 more)

### Community 59 - ".run"
Cohesion: 0.33
Nodes (3): Clocked, ClockedImpl, Steps

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.14
Nodes (4): Payloads, JsonValues, WorkflowContext, Outcome

### Community 64 - "PollTaskRequest"
Cohesion: 0.30
Nodes (3): PollTaskRequest, TransferScanner, TransferScannerTest

### Community 65 - "WorkflowService"
Cohesion: 0.09
Nodes (13): AppendRequest, NewTimer, NewTransferTask, StateChange, StateExtras, TimerSelector, WorkflowTaskStatus, ActivityService (+5 more)

### Community 66 - "WorkflowTaskStarted"
Cohesion: 0.18
Nodes (13): ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence (+5 more)

### Community 67 - "LeaseRenewer"
Cohesion: 0.21
Nodes (7): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked

### Community 68 - "HistoryStore"
Cohesion: 0.09
Nodes (5): DatabaseException, AppendResult, ChangeResult, HistoryStore, TransferTask

### Community 70 - "WorkflowService.java"
Cohesion: 0.07
Nodes (3): HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 72 - "02 — Data model"
Cohesion: 0.06
Nodes (28): 02 — Data model, Commands, History size limits, Leases, Liveness: why the in-process lock comes first, Retention, Starting a workflow, Task ids (+20 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.25
Nodes (3): ErrorResponse, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.24
Nodes (5): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, RenewUnderLoadTest, Outcome, ShardRouterTest

### Community 76 - "CountingDownstream"
Cohesion: 0.11
Nodes (4): Phase 1 — Single-shard core loop (1 week), 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, PlaceOrderEndToEndTest, WorkerKillTest

### Community 81 - "java.net.URI"
Cohesion: 0.13
Nodes (5): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl, ScenarioActivitiesImpl, Endpoints

### Community 83 - "ActivityStateTest"
Cohesion: 0.19
Nodes (4): IdempotencyKey, IdempotencyKeyTest, ActivityTransition, ActivityStateTest

### Community 85 - "Design answers"
Cohesion: 0.29
Nodes (7): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, Design answers

### Community 87 - "WorkflowReplayer"
Cohesion: 0.22
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 89 - "Checkpoint C: failover and the exit criteria"
Cohesion: 0.29
Nodes (7): Checkpoint C: failover and the exit criteria, Task C1: Transfer scan backstop, Task C2: Failover acquisition and reload instrumentation, Task C3: The split-brain test (exit 1), Task C4: Frozen mid-transaction and frozen with renewal on, Task C5: Kill and failover with live workflows, Task C6: Shard reload benchmark (exit 2)

### Community 90 - "CommandApplier"
Cohesion: 0.29
Nodes (3): CommandApplier, Applied, InvalidCommandException

### Community 91 - ".history"
Cohesion: 0.24
Nodes (4): NonDeterminismTest, Flipping, FlippingImpl, Steps

### Community 92 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 93 - "ShardManager.java"
Cohesion: 0.13
Nodes (3): ShardForwarder, Attempt, ShardStartup

### Community 95 - "OwnerDirectory"
Cohesion: 0.20
Nodes (4): TopologyResponse, Owner, TopologyController, OwnerDirectory

### Community 96 - "ShardReloadBenchmark"
Cohesion: 0.24
Nodes (3): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, ShardReload, ShardReloadBenchmark

### Community 98 - "ShardLeaseRepository"
Cohesion: 0.33
Nodes (3): ShardLease, ShardLeaseRepository, TopologyTest

### Community 102 - "EventLandsDuringCompletionTest"
Cohesion: 0.29
Nodes (5): Done, Next step, Not done / open, Rules in force, What we are doing

### Community 108 - "TimeoutType"
Cohesion: 0.67
Nodes (3): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **28 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+23 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 393 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **43 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ShardManager` connect `ShardManager` to `DbTest`, `ServiceTest`, `list`, `IdSource`, `javax.sql.DataSource`, `SimCluster.java`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `duration`, `WorkflowApiTest`, `ShardManagerTest`, `TimerProcessor`, `org.springframework.http.ResponseEntity`, `.start`, `RelinquishTest`, `PollTaskRequest`, `WorkflowService`, `LeaseRenewer`, `HistoryStore`, `WorkflowService.java`, `ForwardingTest`, `FailoverAcquisitionTest`, `ShardManager.java`, `TransferTaskRecoveryTest`, `OwnerDirectory`, `ShardReloadBenchmark`, `ShardLeaseRepository`, `DbTestIsolationTest.java`?**
  _High betweenness centrality (0.071) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 6 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _28 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07080200501253132 - nodes in this community are weakly interconnected._
- **Why does `HistoryStore` connect `HistoryStore` to `PollTaskRequest`, `WorkflowService`, `DbTest`, `WorkflowTaskStarted`, `TimerProcessor`, `ServiceTest`, `WorkflowService.java`, `list`, `ShardManager`, `javax.sql.DataSource`, `RenewUnderLoadTest`, `ShardReloadBenchmark`, `.aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock`, `FailoverAcquisitionTest`, `ActivityStateTest`, `RenewNotBlockedByWriteTest`, `RelinquishTest`, `duration`?**
  _High betweenness centrality (0.031) - this node is a cross-community bridge._
- **Should `DbTest` be split into smaller, more focused modules?**
  _Cohesion score 0.05879917184265011 - nodes in this community are weakly interconnected._
- **Why does `Event` connect `Event` to `DbTest`, `WorkflowTaskStarted`, `03 — Failure modes`, `EventType`, `ServiceTest`, `org.junit.jupiter.api.Test`, `02 — Data model`, `list`, `.apply`, `H`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `JsonbReplayTest.java`, `DweJson.java`, `duration`, `.history`?**
  _High betweenness centrality (0.027) - this node is a cross-community bridge._