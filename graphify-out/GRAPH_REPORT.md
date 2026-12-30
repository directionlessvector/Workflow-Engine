# Graph Report - repo  (2026-12-30)

## Corpus Check
- 236 files · ~108,324 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 2278 nodes · 8048 edges · 109 communities (60 shown, 49 thin omitted)
- Extraction: 78% EXTRACTED · 22% INFERRED · 0% AMBIGUOUS · INFERRED: 1766 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `e7004f0f`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- TimerProcessorTest.java
- .now
- EventType
- ServiceTest
- Durable Workflow Engine (DWE)
- list
- ForwardingTest.java
- javax.sql.DataSource
- postgres
- spring
- 01 — Architecture
- dev.dwe.sdk.WorkflowMethod
- V1__initial_schema.sql
- DweServerApplication.java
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
- SplitBrainTest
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
- ActivityService
- .start
- dev.dwe.common.Failure
- WorkerMain.java
- Phase 3 Implementation Plan: sharding, leases, failover
- E2eHarness
- .of
- MatchingService
- .mapper
- RelinquishTest
- WorkerLoopTest
- ReplayRoundsTest
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- LeaseRenewerTest
- PollTaskRequest
- WorkflowService
- WorkflowTaskStarted
- LeaseRenewer
- HistoryStore
- .start
- WorkflowService.java
- TaskIdOrderTest
- 02 — Data model
- TopologyPollingTest
- RenewUnderLoadTest
- ForwardingTest
- CountingDownstream
- JsonValuesTest.java
- .bootstrap
- .aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock
- JsonbReplayTest.java
- java.net.URI
- FailoverAcquisitionTest
- ActivityStateTest
- .append
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- FakeServer
- 02 — Data model
- .history
- CLAUDE.md — agent context for this repo
- org.springframework.stereotype.Component
- TransferTaskRecoveryTest
- ShardManager.java
- ShardReloadBenchmark
- ShardCountMismatchException
- ShardLeaseRepository
- DbTestIsolationTest.java
- DweApiException
- uuid
- EventLandsDuringCompletionTest
- .killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem
- RequestIdConflictException
- StaleTaskException
- TimeoutType

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 81 edges
2. `Event` - 73 edges
3. `HistoryStore` - 65 edges
4. `DweClient` - 51 edges
5. `H` - 49 edges
6. `E2eHarness` - 46 edges
7. `WorkflowService` - 44 edges
8. `DbTest` - 42 edges
9. `TimerProcessor` - 40 edges
10. `MatchingService` - 40 edges

## Surprising Connections (you probably didn't know these)
- `ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag` --references--> `RetryAfterCommitTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/api/RetryAfterCommitTest.java
- `4. Runtime of the 10,000-workflow run, and what runs in CI` --references--> `ShardReloadBenchmark`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-server/src/test/java/dev/dwe/server/shard/ShardReloadBenchmark.java
- `Task S1.1: Checkers and their corrupt-data tests` --references--> `Event`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Task C1: Transfer scan backstop` --references--> `MatchingService`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java

## Import Cycles
- None detected.

## Communities (109 total, 49 thin omitted)

### Community 0 - "Event"
Cohesion: 0.08
Nodes (25): Event types, Phase 1 — Single-shard core loop (1 week), 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger, 3. How each invariant is checked, and how each check is shown to fail, Findings that shape the plan, Event, ActivityTaskCanceled (+17 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.18
Nodes (6): StartResult, AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath, StartSql

### Community 3 - ".now"
Cohesion: 0.08
Nodes (24): 1. Invariants — never violate these, 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership (+16 more)

### Community 4 - "EventType"
Cohesion: 0.06
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.11
Nodes (11): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), RespondActivityTaskFailedRequest, CompleteWorkflowExecution, ActivityRecoveryTest, MutableClock, OnePendingWorkflowTaskTest, PollAndRetryFailureTest (+3 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.18
Nodes (11): Architecture at a glance, Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status (+3 more)

### Community 9 - "javax.sql.DataSource"
Cohesion: 0.05
Nodes (8): TopologyController, ServerConfig, LeasePool, OwnerDirectory, PausableDataSource, Pause, PostgresContainerConfig, ClockConfig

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
Cohesion: 0.15
Nodes (7): ScenarioWorkflow, RandomAndSideEffectTest, Effecting, EffectingImpl, ApplicationFailureImpl, Uncaught, UncaughtActivityFailureImpl

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.07
Nodes (27): ADRs (each written before its code), Checkpoint S0: seams and the fingerprint, Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, Checkpoint S2: faults, I2, I5, Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1), CLAUDE.md §1 impact, Decisions for you (+19 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.16
Nodes (4): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DeterministicExecutorTest

### Community 25 - "duration"
Cohesion: 0.10
Nodes (3): Payloads, Workflow, DbTest

### Community 26 - "WorkflowApiTest"
Cohesion: 0.17
Nodes (4): RespondActivityTaskCompletedRequest, RespondWorkflowTaskCompletedRequest, RetryAfterCommitTest, WorkflowApiTest

### Community 27 - "Phase2ExitTest"
Cohesion: 0.23
Nodes (3): 2. Which faults run in-process and which need real processes, Scenario, Phase2ExitTest

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.12
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 30 - "Worker"
Cohesion: 0.14
Nodes (4): DweClient, Worker, ActivityMethod, Owner

### Community 32 - "SplitBrainTest"
Cohesion: 0.11
Nodes (13): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery (+5 more)

### Community 35 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.11
Nodes (5): Self-review, TimerProcessor, Entry, TimerProcessorTest, ManualClock

### Community 37 - "Command"
Cohesion: 0.07
Nodes (20): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, Log, Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop (+12 more)

### Community 38 - "org.springframework.http.ResponseEntity"
Cohesion: 0.08
Nodes (6): ApiExceptionHandler, NotShardOwnerException, ShardForwarder, Attempt, ShardUnavailableException, WorkflowController

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.09
Nodes (9): ADR-014 — Stable event codes and explicit JSON type names, ApiJsonTest, CommandJsonTest, TypeReference<List<Command>>, EventTypeCodesTest, Pinned, ConnectionSettingsTest, ShardBootstrapTest (+1 more)

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.11
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.14
Nodes (5): ScheduleActivityTask, CommandApplier, ExecutionState, InvalidCommandException, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.08
Nodes (34): `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, `shards` — lease and fencing, Tables, `timer_tasks`, `transfer_tasks` — the outbox, `workflow_executions` — mutable state, 06 — Decision records (+26 more)

### Community 46 - ".history"
Cohesion: 0.17
Nodes (10): ActivityTimeouts, ActivityTaskScheduled, RetryPolicy, Samples, JsonbReplayTest, Inner, Numeric, NumericImpl (+2 more)

### Community 47 - "ActivityService"
Cohesion: 0.18
Nodes (7): ActivityTransition, NewActivity, NewTimer, StateChange, StateExtras, TimerSelector, ActivityService

### Community 50 - "WorkerMain.java"
Cohesion: 0.05
Nodes (17): InventoryActivities, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities, Receipt, Reservation (+9 more)

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.07
Nodes (28): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, ADRs (each written before its code), Checkpoint B: two servers, routing and discovery (+20 more)

### Community 55 - "MatchingService"
Cohesion: 0.20
Nodes (5): MatchingService, Key, Queue, Ref, MatchingServiceTest

### Community 56 - ".mapper"
Cohesion: 0.12
Nodes (5): RespondWorkflowTaskFailedRequest, TaskToken, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest

### Community 58 - "WorkerLoopTest"
Cohesion: 0.18
Nodes (12): PollActivityTaskResponse, WorkerLoopTest, Broken, BrokenImpl, Order, OrderWorkflow, OrderWorkflowImpl, Payments (+4 more)

### Community 59 - "ReplayRoundsTest"
Cohesion: 0.11
Nodes (9): ActivityOptions, ActivityStubFactory, DestroyedCoroutineTest, Steps, Catcher, CatcherImpl, Clocked, ClockedImpl (+1 more)

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.10
Nodes (9): 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), Checkpoint A: SDK, FailWorkflowExecution, RecordMarker, StartTimer, JsonValues, WorkflowContext, Outcome (+1 more)

### Community 63 - "LeaseRenewerTest"
Cohesion: 0.19
Nodes (4): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, LeaseRenewerTest, ShardRouterTest

### Community 64 - "PollTaskRequest"
Cohesion: 0.28
Nodes (4): Phase 3 — Sharding, leases, fencing, PollTaskRequest, TransferScanner, TransferScannerTest

### Community 65 - "WorkflowService"
Cohesion: 0.17
Nodes (5): WorkflowTaskStatus, TimerService, WorkflowService, InFlight, WorkflowTaskScheduling

### Community 66 - "WorkflowTaskStarted"
Cohesion: 0.28
Nodes (4): AppendRequest, Applied, NewTransferTask, AppendEventsTest

### Community 67 - "LeaseRenewer"
Cohesion: 0.19
Nodes (8): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked, ShardLease

### Community 68 - "HistoryStore"
Cohesion: 0.21
Nodes (4): AppendResult, ChangeResult, HistoryStore, TransferTask

### Community 70 - "WorkflowService.java"
Cohesion: 0.09
Nodes (4): ActivityConflictException, HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 71 - "TaskIdOrderTest"
Cohesion: 0.16
Nodes (9): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest, TaskIdOrderTest (+1 more)

### Community 72 - "02 — Data model"
Cohesion: 0.10
Nodes (14): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like (+6 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.17
Nodes (6): ErrorResponse, PollWorkflowTaskResponse, StartWorkflowRequest, StartWorkflowResponse, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.26
Nodes (7): Checkpoint A: shards and leases inside one process (no second server yet), Task A2: Dedicated lease pool and renewal loop with self-fence, Task A3: Shard routing and a multi-shard ShardManager, Task A4: Relinquish, per-shard matching and timers, Task A5: Renewal under load, and Phase 2 on four shards, RenewUnderLoadTest, Outcome

### Community 76 - "CountingDownstream"
Cohesion: 0.14
Nodes (4): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, CountingDownstream, PlaceOrderEndToEndTest, WorkerKillTest

### Community 81 - "java.net.URI"
Cohesion: 0.13
Nodes (4): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl, Endpoints

### Community 86 - "RenewNotBlockedByWriteTest"
Cohesion: 0.36
Nodes (3): ADR-023 — Fence with `FOR KEY SHARE`, acquire with `FOR UPDATE`, renew stays a plain UPDATE, Task A1: Lock modes, non-blocking renew (the spike that decides the design), RenewNotBlockedByWriteTest

### Community 87 - "WorkflowReplayer"
Cohesion: 0.21
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 90 - "02 — Data model"
Cohesion: 0.22
Nodes (10): 02 — Data model, Commands, History size limits, Leases, Retention, Task ids, Timing, ADR-012 — The server assigns the next run id on ContinueAsNew (+2 more)

### Community 91 - ".history"
Cohesion: 0.22
Nodes (4): NonDeterminismTest, Flipping, FlippingImpl, Steps

### Community 92 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 96 - "ShardReloadBenchmark"
Cohesion: 0.24
Nodes (4): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, ShardReload, ShardReloadBenchmark

### Community 101 - "uuid"
Cohesion: 0.12
Nodes (3): DatabaseException, ShardContext, TaskIdAllocator

### Community 102 - "EventLandsDuringCompletionTest"
Cohesion: 0.22
Nodes (7): EventLandsDuringCompletionTest, Code area in focus, Done, Next step, Not done / open, Rules in force, What we are doing

### Community 108 - "TimeoutType"
Cohesion: 0.50
Nodes (3): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **28 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+23 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 390 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **49 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ShardManager` connect `ShardManager` to `ServiceTest`, `ForwardingTest.java`, `javax.sql.DataSource`, `duration`, `WorkflowApiTest`, `ShardManagerTest`, `TimerProcessor`, `org.springframework.http.ResponseEntity`, `ActivityService`, `.start`, `MatchingService`, `RelinquishTest`, `PollTaskRequest`, `WorkflowService`, `LeaseRenewer`, `HistoryStore`, `WorkflowService.java`, `ForwardingTest`, `.bootstrap`, `FailoverAcquisitionTest`, `org.springframework.stereotype.Component`, `TransferTaskRecoveryTest`, `ShardManager.java`, `ShardReloadBenchmark`, `ShardLeaseRepository`, `DbTestIsolationTest.java`, `uuid`?**
  _High betweenness centrality (0.055) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 5 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _28 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07529411764705882 - nodes in this community are weakly interconnected._
- **Why does `Event` connect `Event` to `SplitBrainTest`, `.now`, `EventType`, `Command`, `list`, `org.junit.jupiter.api.Test`, `06 — Decision records`, `H`, `.history`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `.mapper`, `duration`, `02 — Data model`, `.history`?**
  _High betweenness centrality (0.033) - this node is a cross-community bridge._
- **Should `.now` be split into smaller, more focused modules?**
  _Cohesion score 0.08258258258258258 - nodes in this community are weakly interconnected._
- **Why does `HistoryStore` connect `HistoryStore` to `ServiceTest`, `list`, `ForwardingTest.java`, `javax.sql.DataSource`, `duration`, `TimerProcessor`, `ShardManager`, `ActivityService`, `RelinquishTest`, `PollTaskRequest`, `WorkflowService`, `WorkflowTaskStarted`, `.start`, `WorkflowService.java`, `TaskIdOrderTest`, `RenewUnderLoadTest`, `.bootstrap`, `FailoverAcquisitionTest`, `ActivityStateTest`, `.append`, `RenewNotBlockedByWriteTest`, `org.springframework.stereotype.Component`, `ShardManager.java`, `ShardReloadBenchmark`, `uuid`, `dev.dwe.common.api.GetHistoryResponse`?**
  _High betweenness centrality (0.031) - this node is a cross-community bridge._