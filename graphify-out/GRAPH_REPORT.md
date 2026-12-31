# Graph Report - repo  (2026-12-31)

## Corpus Check
- 289 files · ~142,863 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 5 file(s) not represented in the graph (top: (none) 2, .jar 1, .properties 1)

## Summary
- 2898 nodes · 10681 edges · 135 communities (75 shown, 60 thin omitted)
- Extraction: 78% EXTRACTED · 22% INFERRED · 0% AMBIGUOUS · INFERRED: 2359 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `6b00ae8a`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- duration
- Command
- EventType
- ServiceTest
- Durable Workflow Engine (DWE)
- list
- SimCluster
- ServerConfig.java
- postgres
- spring
- 01 — Architecture
- ActivityService
- V1__initial_schema.sql
- WorkerLoopTest
- Phase 4 Implementation Plan: chaos and deterministic simulation
- with
- .spawn
- uuid
- ShardManager
- StartWorkflowRequest
- WorkflowReplayerTest
- ShardManagerTest
- DweClient
- InvariantCheckersTest
- Order
- LeaseBusyException
- RangeExhaustedException
- ReplayRoundsTest
- TimerProcessor
- Worker
- WriteLog
- org.springframework.http.ResponseEntity
- org.junit.jupiter.api.Test
- .apply
- 06 — Decision records
- .acquire
- H
- JsonbReplayTest
- OutcomeAttemptsTest
- dev.dwe.sdk.WorkflowMethod
- dev.dwe.common.Failure
- Step
- Phase 3 Implementation Plan: sharding, leases, failover
- .close
- uuid
- Faults
- MatchingService
- PausableDataSource
- CLAUDE.md — agent context for this repo
- .mapper
- Driver
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- ADR-028 — What a simulation seed reproduces, and the seams that make it so
- MarkerRecorded
- .none
- WorkflowTaskStarted
- LeaseRenewer
- HistoryStore
- Violation
- uuid
- .bootstrap
- 02 — Data model
- TopologyPollingTest
- RenewUnderLoadTest
- ForwardingTest
- Phase2ExitTest
- Order
- .run
- TimerStoreTest
- E2eHarness
- java.net.URI
- PollAndRetryFailureTest.java
- ActivityStateTest
- 05 — Testing strategy
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- DweJson.java
- FaultInjectionTest
- .history
- CountingDownstream
- RandomAndSideEffectTest
- OwnerDirectory
- .start
- ShardCountMismatchException
- DbTest
- ShardForwarder
- .loop
- ActivityStubTest
- org.testcontainers.containers.PostgreSQLContainer
- DbTestIsolationTest.java
- .now
- .isExpectedRefusal
- ShardLivenessTest
- RespondActivityTaskCompletedRequest
- .start
- TaskIdOrderTest
- plant.py
- LeasePool
- ForwardDeadlineTest
- Fingerprint.java
- .of
- handsoff.md
- .killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem
- .run
- 07 — Progress log
- LeaseRenewerTest
- DweApiException
- Uncaught
- Phase 2 plan (approved 2026-12-29)
- SimActivities
- Checkpoint B: two servers, routing and discovery
- .run
- .placeOrder
- .swallow
- TimeoutType
- AlreadyRunningException.java
- RequestIdConflictException.java

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 86 edges
2. `Event` - 78 edges
3. `HistoryStore` - 70 edges
4. `InvariantCheckersTest` - 58 edges
5. `Driver` - 54 edges
6. `DweClient` - 51 edges
7. `H` - 49 edges
8. `StartWorkflowRequest` - 48 edges
9. `WorkflowService` - 47 edges
10. `E2eHarness` - 46 edges

## Surprising Connections (you probably didn't know these)
- `S2b progress (stopped on a finding, resume here)` --references--> `WriteLog`  [INFERRED]
  handsoff.md → dwe-sim/src/main/java/dev/dwe/sim/check/WriteLog.java
- `Task S0.2: `dwe-sim` module, `SimCluster`, fingerprint` --references--> `SeedReproducesTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/SeedReproducesTest.java
- `Task S2.1: Recorders and I2, I5` --references--> `RecorderCheckersTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/check/RecorderCheckersTest.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `ADR-029 — "Effect once per key" means one stable key and no effect without a schedule` --references--> `ActivityTaskScheduled`  [INFERRED]
  docs/06-decisions.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java

## Import Cycles
- None detected.

## Communities (135 total, 60 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (32): Event types, `timer_tasks`, ADR-016 — Transfer task lifecycle: delete at Started, reload at startup, ADR-018 — Activity state machine: retries live in `activity_state`, not in history, ADR-019 — Replay is an event loop over workflow tasks; time and determinism come from the log, ADR-020 — Workflow-task failure, timeouts and the timer processor, ADR-021 — At most one pending workflow task per run, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps (+24 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.19
Nodes (5): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath, StartSql

### Community 3 - "Command"
Cohesion: 0.12
Nodes (9): Out of scope, ActivityTimeouts, Command, CancelTimer, RequestCancelActivityTask, ScheduleActivityTask, RetryPolicy, Samples (+1 more)

### Community 4 - "EventType"
Cohesion: 0.05
Nodes (28): ADR-014 — Stable event codes and explicit JSON type names, EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED (+20 more)

### Community 5 - "ServiceTest"
Cohesion: 0.08
Nodes (17): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskCompletedRequest, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, CompleteWorkflowExecution (+9 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.08
Nodes (18): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 1 — Single-shard core loop (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), Architecture at a glance (+10 more)

### Community 8 - "SimCluster"
Cohesion: 0.06
Nodes (7): DweServerApplication, SeededIds, SimCluster, Options, Server, VirtualClock, Clusters

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.15
Nodes (12): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 7. Deployment topology (AWS), Frontend API (stateless) (+4 more)

### Community 13 - "ActivityService"
Cohesion: 0.17
Nodes (3): TimerSelector, ActivityService, TimerService

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 15 - "WorkerLoopTest"
Cohesion: 0.22
Nodes (8): PollActivityTaskResponse, FakeServer, Reply, WorkerLoopTest, Order, Payments, PaymentsImpl, Receipt

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.09
Nodes (25): ADRs (each written before its code), Checkpoint S0: seams and the fingerprint, Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, O1, Checkpoint S2: faults, I2, I5, Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1), CLAUDE.md §1 impact, Decisions (all approved 2026-12-30) (+17 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (6): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 26 - "ShardManager"
Cohesion: 0.10
Nodes (4): TransferScanner, ShardBootstrap, ShardManager, ShardStartup

### Community 27 - "StartWorkflowRequest"
Cohesion: 0.13
Nodes (11): Phase 3 — Sharding, leases, fencing (1 week), 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, Phase 3 — Sharding, leases, fencing, 1. What a seed reproduces, 2. Which faults run in-process and which need real processes, Design answers, StartWorkflowRequest (+3 more)

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.18
Nodes (7): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Payments, Receipt, Reservation

### Community 32 - "Order"
Cohesion: 0.11
Nodes (9): InventoryActivities, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities, Receipt, Reservation (+1 more)

### Community 35 - "ReplayRoundsTest"
Cohesion: 0.13
Nodes (7): ActivityOptions, ActivityStubFactory, Catcher, CatcherImpl, Clocked, ClockedImpl, Steps

### Community 36 - "TimerProcessor"
Cohesion: 0.09
Nodes (9): TimerProcessor, Entry, Key, TimerRescanner, TimerProcessorDedupeTest, TimerProcessorTest, ManualClock, TimerRescannerTest (+1 more)

### Community 38 - "Worker"
Cohesion: 0.20
Nodes (3): Worker, ActivityMethod, Owner

### Community 39 - "WriteLog"
Cohesion: 0.09
Nodes (5): WriteLog, Write, RecordingHistoryStore, Wiring, SimDataSource

### Community 40 - "org.springframework.http.ResponseEntity"
Cohesion: 0.09
Nodes (5): ApiExceptionHandler, NotShardOwnerException, ShardUnavailableException, WorkflowController, WorkflowApiTest

### Community 41 - "org.junit.jupiter.api.Test"
Cohesion: 0.06
Nodes (9): IdempotencyKey, IdempotencyKeyTest, JsonValuesTest, RetryBackoffTest, SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction (+1 more)

### Community 42 - ".apply"
Cohesion: 0.12
Nodes (8): Findings that shape the plan, StartTimer, WorkflowExecutionCompleted, WorkflowExecutionFailed, CommandApplier, ExecutionState, InvalidCommandException, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.10
Nodes (20): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-007 — Workflow time from history, not wall clock (+12 more)

### Community 44 - ".acquire"
Cohesion: 0.23
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 46 - "JsonbReplayTest"
Cohesion: 0.16
Nodes (6): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps

### Community 48 - "dev.dwe.sdk.WorkflowMethod"
Cohesion: 0.17
Nodes (6): ScenarioWorkflow, Effecting, EffectingImpl, SimInput, StepSpec, SimWorkflow

### Community 50 - "Step"
Cohesion: 0.15
Nodes (6): ScenarioActivities, ScenarioActivitiesImpl, ScenarioWorkflowImpl, Step, Activity, Context

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.11
Nodes (17): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, ADRs (each written before its code), Checkpoint D (optional, only on your approval): Kafka task transfer (+9 more)

### Community 52 - ".close"
Cohesion: 0.17
Nodes (3): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, PlaceOrderEndToEndTest, WorkerKillTest

### Community 53 - "uuid"
Cohesion: 0.10
Nodes (4): DatabaseException, ShardContext, TaskIdAllocator, InjectedFault

### Community 54 - "Faults"
Cohesion: 0.19
Nodes (7): 2026-12-31 — STOP S2b: O1 exact under faults, faults 3-6, I5 plant (dwe-sim only; dwe-server unchanged), LostAttempts, ActivityStart, Faults, Dropped, Fired, FaultsTest

### Community 55 - "MatchingService"
Cohesion: 0.07
Nodes (17): Checkpoint C: failover and the exit criteria, Task C1: Transfer scan backstop, Task C2: Failover acquisition and reload instrumentation, Task C3: The split-brain test (exit 1), Task C4: Frozen mid-transaction and frozen with renewal on, Task C5: Kill and failover with live workflows, Task C6: Shard reload benchmark (exit 2), PollTaskRequest (+9 more)

### Community 57 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 58 - ".mapper"
Cohesion: 0.06
Nodes (16): WorkflowExecutionStarted, ApiJsonTest, CommandJsonTest, TypeReference<List<Command>>, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest, DoubleFireTest (+8 more)

### Community 59 - "Driver"
Cohesion: 0.14
Nodes (10): Driver, ActHandle, Cut, DROP, LOST_REPLY, RepeatAnswer, RepeatWt, WtHandle (+2 more)

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.11
Nodes (6): FailWorkflowExecution, RecordMarker, JsonValues, WorkflowContext, Outcome, WorkflowDefinition

### Community 63 - "ADR-028 — What a simulation seed reproduces, and the seams that make it so"
Cohesion: 0.09
Nodes (9): ADR-028 — What a simulation seed reproduces, and the seams that make it so, 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint, Failing tests, in the order they are written, TerminalEventsTest, IdSource, Ticker, ServerSeamsTest, Ids (+1 more)

### Community 64 - "MarkerRecorded"
Cohesion: 0.18
Nodes (11): 12. Lost `sideEffect()` value, 8. Workflow versioning, ADR-011 — Versioning strategy deferred, not designed away, 08 — Interview notes, One-liners worth having ready, Resume bullets, The 90-second pitch, The threads they will pull, and the answers (+3 more)

### Community 65 - ".none"
Cohesion: 0.22
Nodes (4): WorkflowTaskStatus, WorkflowService, InFlight, WorkflowTaskScheduling

### Community 67 - "LeaseRenewer"
Cohesion: 0.17
Nodes (7): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked

### Community 68 - "HistoryStore"
Cohesion: 0.19
Nodes (5): AppendResult, ChangeResult, HistoryStore, TimerTask, TransferTask

### Community 69 - "Violation"
Cohesion: 0.10
Nodes (10): S2b as built, Self-review, Expected, Invariants, Snapshot, RunRow, TimerRow, TransferRow (+2 more)

### Community 70 - "uuid"
Cohesion: 0.07
Nodes (6): RetryBackoff, ActivityConflictException, FencedException, HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 72 - "02 — Data model"
Cohesion: 0.13
Nodes (16): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+8 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.18
Nodes (4): ErrorResponse, StartWorkflowResponse, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.26
Nodes (7): Checkpoint A: shards and leases inside one process (no second server yet), Task A2: Dedicated lease pool and renewal loop with self-fence, Task A3: Shard routing and a multi-shard ShardManager, Task A4: Relinquish, per-shard matching and timers, Task A5: Renewal under load, and Phase 2 on four shards, RenewUnderLoadTest, Outcome

### Community 77 - "Order"
Cohesion: 0.31
Nodes (6): Order, OrderWorkflow, OrderWorkflowImpl, Outcome, Stubborn, StubbornImpl

### Community 78 - ".run"
Cohesion: 0.10
Nodes (8): Task S1.2: Workloads, `SimWorker`, `Driver`, Options, Verdict, Main, DriverSeedTest, FaultFreeRunTest, LateAndDuplicateAnswersTest, MidRunI4Test

### Community 79 - "TimerStoreTest"
Cohesion: 0.22
Nodes (5): AppendRequest, Applied, NewTransferTask, StateChange, TimerStoreTest

### Community 81 - "java.net.URI"
Cohesion: 0.14
Nodes (4): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl, Endpoints

### Community 83 - "ActivityStateTest"
Cohesion: 0.22
Nodes (5): ActivityTransition, NewActivity, NewTimer, StateExtras, ActivityStateTest

### Community 85 - "05 — Testing strategy"
Cohesion: 0.22
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 87 - "WorkflowReplayer"
Cohesion: 0.20
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 90 - "FaultInjectionTest"
Cohesion: 0.11
Nodes (4): Task S2.2: The faults, RespondWorkflowTaskCompletedRequest, FaultInjectionTest, RecordingHistoryStoreTest

### Community 96 - ".start"
Cohesion: 0.10
Nodes (7): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, 4. Runtime of the 10,000-workflow run, and what runs in CI, ShardReload, ShardRouter, BackgroundDefaultTest, FailoverAcquisitionTest, ShardReloadBenchmark

### Community 98 - "DbTest"
Cohesion: 0.13
Nodes (6): TopologyResponse, Owner, TopologyTest, DbTest, HealthEndpointTest, ShardBootstrapTest

### Community 100 - ".loop"
Cohesion: 0.20
Nodes (3): CountingDownstream, Call, LinkedHashMap<String, Violation>

### Community 101 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 105 - ".now"
Cohesion: 0.11
Nodes (19): 1. Invariants — never violate these, 6. Timers, 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership (+11 more)

### Community 108 - "ShardLivenessTest"
Cohesion: 0.29
Nodes (7): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest

### Community 109 - "RespondActivityTaskCompletedRequest"
Cohesion: 0.15
Nodes (13): 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs, Plan, Behavior, DUPLICATE, FAIL, HANG, LATE, OK (+5 more)

### Community 116 - "Fingerprint.java"
Cohesion: 0.21
Nodes (3): Fingerprint, RealTimeIndependenceTest, Result

### Community 118 - "handsoff.md"
Cohesion: 0.22
Nodes (7): Done, Next step, Not done / open, Rules in force, S2b progress (stopped on a finding, resume here), STOP S2b (2026-12-31), What we are doing

### Community 120 - ".run"
Cohesion: 0.38
Nodes (3): Flipping, FlippingImpl, Steps

### Community 121 - "07 — Progress log"
Cohesion: 0.13
Nodes (15): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), 2026-12-31 — STOP TIMER-FIX: periodic timer rescan (ADR-031) for the commit-then-exception finding, Log (+7 more)

### Community 122 - "LeaseRenewerTest"
Cohesion: 0.19
Nodes (4): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, LeaseRenewerTest, ShardRouterTest

### Community 125 - "Uncaught"
Cohesion: 0.47
Nodes (3): ApplicationFailureImpl, Uncaught, UncaughtActivityFailureImpl

### Community 126 - "Phase 2 plan (approved 2026-12-29)"
Cohesion: 0.40
Nodes (4): Checkpoint B: server, Checkpoint C: end to end (real processes), Decisions (user-approved, they override the first draft), Phase 2 plan (approved 2026-12-29)

### Community 128 - "Checkpoint B: two servers, routing and discovery"
Cohesion: 0.40
Nodes (5): Checkpoint B: two servers, routing and discovery, Task B1: Ownership publication, Task B2: Forwarding, Task B3: Topology and the SDK, Task B4: Two servers end to end

### Community 132 - "TimeoutType"
Cohesion: 0.67
Nodes (3): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **41 isolated node(s):** `DROP`, `LOST_REPLY`, `OK`, `FAIL`, `HANG` (+36 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 446 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **60 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `MarkerRecorded`, `DweJson.java`, `duration`, `EventType`, `Durable Workflow Engine (DWE)`, `uuid`, `02 — Data model`, `.apply`, `H`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `07 — Progress log`, `.mapper`, `.history`, `RandomAndSideEffectTest`, `uuid`, `ADR-028 — What a simulation seed reproduces, and the seams that make it so`?**
  _High betweenness centrality (0.043) - this node is a cross-community bridge._
- **What connects `DROP`, `LOST_REPLY`, `OK` to the rest of the system?**
  _41 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06885245901639345 - nodes in this community are weakly interconnected._
- **Why does `ShardManager` connect `ShardManager` to `ServiceTest`, `list`, `ServerConfig.java`, `ActivityService`, `uuid`, `ShardManagerTest`, `DweClient`, `E2eHarness.java`, `org.springframework.http.ResponseEntity`, `.acquire`, `uuid`, `MatchingService`, `ADR-028 — What a simulation seed reproduces, and the seams that make it so`, `.none`, `LeaseRenewer`, `HistoryStore`, `uuid`, `ForwardingTest`, `OwnerDirectory`, `.start`, `DbTest`, `ShardForwarder`, `DbTestIsolationTest.java`, `ForwardDeadlineTest`?**
  _High betweenness centrality (0.032) - this node is a cross-community bridge._
- **Should `duration` be split into smaller, more focused modules?**
  _Cohesion score 0.10256410256410256 - nodes in this community are weakly interconnected._
- **Why does `HistoryStore` connect `HistoryStore` to `ServiceTest`, `list`, `ServerConfig.java`, `ActivityService`, `uuid`, `ShardManager`, `TimerProcessor`, `uuid`, `MatchingService`, `.none`, `WorkflowTaskStarted`, `uuid`, `.bootstrap`, `RenewUnderLoadTest`, `TimerStoreTest`, `PollAndRetryFailureTest.java`, `ActivityStateTest`, `RenewNotBlockedByWriteTest`, `.start`, `.start`, `TaskIdOrderTest`, `dev.dwe.common.api.GetHistoryResponse`?**
  _High betweenness centrality (0.018) - this node is a cross-community bridge._
- **Should `Command` be split into smaller, more focused modules?**
  _Cohesion score 0.1168091168091168 - nodes in this community are weakly interconnected._