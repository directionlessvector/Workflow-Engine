# Graph Report - repo  (2026-12-30)

## Corpus Check
- 268 files · ~121,666 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 5 file(s) not represented in the graph (top: (none) 2, .jar 1, .properties 1)

## Summary
- 2565 nodes · 9173 edges · 128 communities (73 shown, 55 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 1939 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `b1e0c4ee`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- TopologyPollingTest.java
- MarkerRecorded
- EventType
- ServiceTest
- 07 — Progress log
- DbTest
- SimCluster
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
- WorkflowApiTest
- Phase2ExitTest
- WorkflowReplayerTest
- ShardManagerTest
- DweClient
- InvariantCheckersTest
- SplitBrainTest
- LeaseBusyException
- RangeExhaustedException
- ActivityStubTest
- TimerProcessor
- Command
- org.springframework.http.ResponseEntity
- org.junit.jupiter.api.Test
- .start
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- H
- JsonbReplayTest
- Order
- .mapper
- dev.dwe.common.Failure
- Step
- Phase 3 Implementation Plan: sharding, leases, failover
- E2eHarness
- Driver.java
- WorkflowContext
- MatchingService
- PausableDataSource
- RelinquishTest
- WorkerLoopTest
- Driver
- DestroyedError
- WorkflowCodeException
- com.fasterxml.jackson.databind.JsonNode
- ADR-028 — What a simulation seed reproduces, and the seams that make it so
- PollTaskRequest
- .none
- WorkflowTaskStarted
- LeaseRenewer
- HistoryStore
- Violation
- WorkflowService.java
- .bootstrap
- 02 — Data model
- TopologyPollingTest
- RenewUnderLoadTest
- ForwardingTest
- 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery
- JsonValuesTest.java
- .run
- .aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock
- duration
- Downstream
- WorkflowService
- ActivityStateTest
- Design answers
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- ShardContext
- .append
- .history
- CLAUDE.md — agent context for this repo
- ShardManager
- TransferTaskRecoveryTest
- OwnerDirectory
- ShardReloadBenchmark
- ShardCountMismatchException
- list
- DbTestIsolationTest.java
- DweClient.java
- .anOrderRunsWhenTheRequestsAlternateBetweenServers
- EventLandsDuringCompletionTest
- .scriptedRunFingerprint
- RandomAndSideEffectTest
- .isExpectedRefusal
- Expected
- .start
- TaskIdOrderTest
- plant.py
- WorkerMain.java
- 05 — Testing strategy
- .charge
- .killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem
- .of
- Activity
- ShardLivenessTest
- LeasePool
- 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs
- WorkflowMethod.java
- DweApiException
- .run
- .placeOrder
- .swallow
- SimActivities

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 88 edges
2. `Event` - 78 edges
3. `HistoryStore` - 64 edges
4. `InvariantCheckersTest` - 55 edges
5. `DweClient` - 51 edges
6. `H` - 49 edges
7. `WorkflowService` - 47 edges
8. `E2eHarness` - 46 edges
9. `DbTest` - 42 edges
10. `StartWorkflowRequest` - 40 edges

## Surprising Connections (you probably didn't know these)
- `ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag` --references--> `RetryAfterCommitTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/api/RetryAfterCommitTest.java
- `Task S0.2: `dwe-sim` module, `SimCluster`, fingerprint` --references--> `SeedReproducesTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/SeedReproducesTest.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Task C1: Transfer scan backstop` --references--> `MatchingService`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java

## Import Cycles
- None detected.

## Communities (128 total, 55 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (31): Event types, `timer_tasks`, ADR-018 — Activity state machine: retries live in `activity_state`, not in history, ADR-020 — Workflow-task failure, timeouts and the timer processor, ADR-029 — "Effect once per key" means one stable key and no effect without a schedule, 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger (+23 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.19
Nodes (5): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath, StartSql

### Community 3 - "MarkerRecorded"
Cohesion: 0.18
Nodes (11): 12. Lost `sideEffect()` value, 8. Workflow versioning, ADR-011 — Versioning strategy deferred, not designed away, Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 2 — Determinism and idempotency, Phase 4 — Chaos and deterministic simulation, Phase 5 — Scale (+3 more)

### Community 4 - "EventType"
Cohesion: 0.05
Nodes (28): ADR-014 — Stable event codes and explicit JSON type names, EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED (+20 more)

### Community 5 - "ServiceTest"
Cohesion: 0.09
Nodes (18): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskCompletedRequest, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, CompleteWorkflowExecution (+10 more)

### Community 6 - "07 — Progress log"
Cohesion: 0.07
Nodes (22): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, Log, 08 — Interview notes, One-liners worth having ready (+14 more)

### Community 7 - "DbTest"
Cohesion: 0.08
Nodes (3): RequestIdConflictException, DbTest, HealthEndpointTest

### Community 8 - "SimCluster"
Cohesion: 0.11
Nodes (5): SeededIds, SimCluster, Options, Clusters, EmptyPollTest

### Community 9 - "javax.sql.DataSource"
Cohesion: 0.12
Nodes (3): ShardForwarder, Attempt, ServerConfig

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
Cohesion: 0.08
Nodes (16): ScenarioWorkflow, ActivityOptions, ActivityStubFactory, ApplicationFailureImpl, Catcher, CatcherImpl, Clocked, ClockedImpl (+8 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.07
Nodes (29): 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint, ADRs (each written before its code), Checkpoint S0: seams and the fingerprint, Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, O1, Checkpoint S2: faults, I2, I5, Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1), CLAUDE.md §1 impact (+21 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (6): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 26 - "WorkflowApiTest"
Cohesion: 0.19
Nodes (3): RespondWorkflowTaskCompletedRequest, RetryAfterCommitTest, WorkflowApiTest

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.13
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 30 - "DweClient"
Cohesion: 0.13
Nodes (5): DweClient, Endpoints, Worker, ActivityMethod, Owner

### Community 32 - "SplitBrainTest"
Cohesion: 0.14
Nodes (12): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 1. What a seed reproduces (+4 more)

### Community 35 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.10
Nodes (6): Self-review, TimerService, TimerProcessor, Entry, TimerProcessorTest, ManualClock

### Community 37 - "Command"
Cohesion: 0.08
Nodes (12): The threads they will pull, and the answers, Checkpoint B: server, Checkpoint C: end to end (real processes), Out of scope, Phase 2 plan (approved 2026-12-29), Command, CancelTimer, RecordMarker (+4 more)

### Community 38 - "org.springframework.http.ResponseEntity"
Cohesion: 0.18
Nodes (3): ApiExceptionHandler, NotShardOwnerException, ShardUnavailableException

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.08
Nodes (9): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, ApiJsonTest, RetryBackoffTest, ConnectionSettingsTest, LeaseRenewerTest, ShardBootstrapTest, ShardRouterTest (+1 more)

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.13
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.15
Nodes (6): ScheduleActivityTask, StartTimer, CommandApplier, ExecutionState, CommandApplierTest, Architecture at a glance

### Community 43 - "06 — Decision records"
Cohesion: 0.11
Nodes (18): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-007 — Workflow time from history, not wall clock (+10 more)

### Community 44 - ".acquire"
Cohesion: 0.20
Nodes (4): ShardLease, ShardLeaseRepository, TopologyTest, ShardLeaseTest

### Community 46 - "JsonbReplayTest"
Cohesion: 0.11
Nodes (9): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps, PostgresContainerConfig, Ids (+1 more)

### Community 47 - "Order"
Cohesion: 0.26
Nodes (5): Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, Reservation

### Community 48 - ".mapper"
Cohesion: 0.14
Nodes (4): WorkflowExecutionStarted, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest

### Community 49 - "dev.dwe.common.Failure"
Cohesion: 0.24
Nodes (3): ActivityFailure, ApplicationFailure, Outcome

### Community 50 - "Step"
Cohesion: 0.20
Nodes (3): ScenarioActivities, ScenarioWorkflowImpl, Step

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.09
Nodes (21): ADRs (each written before its code), Checkpoint B: two servers, routing and discovery, Checkpoint C: failover and the exit criteria, Checkpoint D (optional, only on your approval): Kafka task transfer, CLAUDE.md §1 impact, File structure, Findings that shape the plan, Global Constraints (+13 more)

### Community 53 - "Driver.java"
Cohesion: 0.06
Nodes (3): DweJson, DatabaseException, AlreadyRunningException

### Community 54 - "WorkflowContext"
Cohesion: 0.10
Nodes (17): 1. Invariants — never violate these, 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+9 more)

### Community 55 - "MatchingService"
Cohesion: 0.20
Nodes (5): MatchingService, Key, Queue, Ref, MatchingServiceTest

### Community 58 - "WorkerLoopTest"
Cohesion: 0.20
Nodes (8): PollActivityTaskResponse, FakeServer, Reply, WorkerLoopTest, Order, Payments, PaymentsImpl, Receipt

### Community 59 - "Driver"
Cohesion: 0.19
Nodes (4): Driver, ActHandle, LinkedHashMap<String, Violation>, WtHandle

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.21
Nodes (5): Phase 1 — Single-shard core loop (1 week), Findings that shape the plan, WorkflowExecutionCompleted, WorkerKillTest, JsonValues

### Community 63 - "ADR-028 — What a simulation seed reproduces, and the seams that make it so"
Cohesion: 0.11
Nodes (5): ADR-028 — What a simulation seed reproduces, and the seams that make it so, Ticker, Server, VirtualClock, VirtualTicker

### Community 66 - "WorkflowTaskStarted"
Cohesion: 0.28
Nodes (7): ADR-019 — Replay is an event loop over workflow tasks; time and determinism come from the log, ADR-021 — At most one pending workflow task per run, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, WorkflowTaskCompleted, WorkflowTaskStarted, AppendEventsTest

### Community 67 - "LeaseRenewer"
Cohesion: 0.17
Nodes (7): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked

### Community 68 - "HistoryStore"
Cohesion: 0.20
Nodes (6): AppendResult, ChangeResult, HistoryStore, StartResult, TimerTask, TransferTask

### Community 69 - "Violation"
Cohesion: 0.18
Nodes (7): Task S1.1: Checkers and their corrupt-data tests, Invariants, Snapshot, RunRow, TimerRow, TransferRow, Violation

### Community 70 - "WorkflowService.java"
Cohesion: 0.07
Nodes (8): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE, ActivityConflictException, HistoryConflictException, InvalidCommandException, TimerGoneException, ShardNotOwnedException

### Community 72 - "02 — Data model"
Cohesion: 0.13
Nodes (16): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+8 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.17
Nodes (4): ErrorResponse, StartWorkflowResponse, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.26
Nodes (7): Checkpoint A: shards and leases inside one process (no second server yet), Task A2: Dedicated lease pool and renewal loop with self-fence, Task A3: Shard routing and a multi-shard ShardManager, Task A4: Relinquish, per-shard matching and timers, Task A5: Renewal under load, and Phase 2 on four shards, RenewUnderLoadTest, Outcome

### Community 78 - ".run"
Cohesion: 0.15
Nodes (6): Task S1.2: Workloads, `SimWorker`, `Driver`, Options, Verdict, Main, DriverSeedTest, FaultFreeRunTest

### Community 79 - ".aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock"
Cohesion: 0.22
Nodes (3): Phase 3 — Sharding, leases, fencing, StartWorkflowRequest, FrozenOwnerTest

### Community 80 - "duration"
Cohesion: 0.08
Nodes (4): Payloads, Workflow, RetryBackoff, ActivityRow

### Community 82 - "WorkflowService"
Cohesion: 0.20
Nodes (5): TimerSelector, WorkflowTaskStatus, WorkflowService, InFlight, WorkflowTaskScheduling

### Community 83 - "ActivityStateTest"
Cohesion: 0.21
Nodes (5): ActivityTransition, NewActivity, NewTimer, StateExtras, ActivityStateTest

### Community 85 - "Design answers"
Cohesion: 0.29
Nodes (7): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, Design answers

### Community 87 - "WorkflowReplayer"
Cohesion: 0.12
Nodes (5): FailWorkflowExecution, NonDeterminismException, WorkflowDefinition, WorkflowReplayer, Round

### Community 90 - ".append"
Cohesion: 0.28
Nodes (4): AppendRequest, Applied, NewTransferTask, TimerStoreTest

### Community 91 - ".history"
Cohesion: 0.22
Nodes (4): NonDeterminismTest, Flipping, FlippingImpl, Steps

### Community 92 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 93 - "ShardManager"
Cohesion: 0.09
Nodes (5): IdSource, TransferScanner, ShardBootstrap, ShardManager, ShardStartup

### Community 95 - "OwnerDirectory"
Cohesion: 0.19
Nodes (3): TopologyController, OwnerDirectory, ShardRouter

### Community 96 - "ShardReloadBenchmark"
Cohesion: 0.24
Nodes (4): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, ShardReload, ShardReloadBenchmark

### Community 98 - "list"
Cohesion: 0.19
Nodes (3): GetHistoryResponse, TopologyResponse, Owner

### Community 101 - ".anOrderRunsWhenTheRequestsAlternateBetweenServers"
Cohesion: 0.21
Nodes (3): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, CountingDownstream, PlaceOrderEndToEndTest

### Community 102 - "EventLandsDuringCompletionTest"
Cohesion: 0.29
Nodes (5): Done, Next step, Not done / open, Rules in force, What we are doing

### Community 105 - "RandomAndSideEffectTest"
Cohesion: 0.22
Nodes (6): Checkpoint A: SDK, RandomAndSideEffectTest, Effecting, EffectingImpl, Rolling, RollingImpl

### Community 109 - "Expected"
Cohesion: 0.21
Nodes (7): Expected, Plan, Behavior, FAIL, HANG, OK, Step

### Community 114 - "05 — Testing strategy"
Cohesion: 0.22
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 115 - ".charge"
Cohesion: 0.28
Nodes (3): PaymentActivities, PaymentActivitiesImpl, Receipt

### Community 119 - "ShardLivenessTest"
Cohesion: 0.29
Nodes (7): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest

### Community 121 - "2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs"
Cohesion: 0.47
Nodes (3): 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs, RealTimeIndependenceTest, Result

## Knowledge Gaps
- **31 isolated node(s):** `OK`, `FAIL`, `HANG`, `SCHEDULE_TO_START`, `START_TO_CLOSE` (+26 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 413 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **55 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `SplitBrainTest`, `WorkflowTaskStarted`, `MarkerRecorded`, `EventType`, `Violation`, `07 — Progress log`, `WorkflowService.java`, `02 — Data model`, `H`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `duration`, `.mapper`, `Driver.java`, `.history`, `com.fasterxml.jackson.databind.JsonNode`?**
  _High betweenness centrality (0.046) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 6 INFERRED edges - model-reasoned connections that need verification._
- **What connects `OK`, `FAIL`, `HANG` to the rest of the system?**
  _31 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.0672316384180791 - nodes in this community are weakly interconnected._
- **Why does `ShardManager` connect `ShardManager` to `ServiceTest`, `DbTest`, `SimCluster`, `javax.sql.DataSource`, `SimCluster.java`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `assertequals`, `WorkflowApiTest`, `ShardManagerTest`, `TimerProcessor`, `.start`, `.acquire`, `RelinquishTest`, `PollTaskRequest`, `.none`, `LeaseRenewer`, `HistoryStore`, `WorkflowService.java`, `ForwardingTest`, `WorkflowService`, `ShardContext`, `TransferTaskRecoveryTest`, `OwnerDirectory`, `ShardReloadBenchmark`, `DbTestIsolationTest.java`, `DweClient.java`?**
  _High betweenness centrality (0.036) - this node is a cross-community bridge._
- **Should `TopologyPollingTest.java` be split into smaller, more focused modules?**
  _Cohesion score 0.11264367816091954 - nodes in this community are weakly interconnected._
- **Why does `WorkflowReplayerTest` connect `WorkflowReplayerTest` to `duration`, `H`, `WorkflowReplayer`?**
  _High betweenness centrality (0.022) - this node is a cross-community bridge._