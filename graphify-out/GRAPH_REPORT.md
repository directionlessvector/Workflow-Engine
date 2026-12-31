# Graph Report - repo  (2026-12-31)

## Corpus Check
- 287 files · ~136,563 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 5 file(s) not represented in the graph (top: (none) 2, .jar 1, .properties 1)

## Summary
- 2833 nodes · 10314 edges · 130 communities (69 shown, 61 thin omitted)
- Extraction: 78% EXTRACTED · 22% INFERRED · 0% AMBIGUOUS · INFERRED: 2223 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `557d6b83`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- TopologyPollingTest.java
- CompleteWorkflowExecution
- EventType
- ServiceTest
- 07 — Progress log
- list
- SimCluster
- ServerConfig.java
- postgres
- spring
- 01 — Architecture
- .none
- V1__initial_schema.sql
- SimCluster.java
- Phase 4 Implementation Plan: chaos and deterministic simulation
- with
- .spawn
- assertequals
- ShardManager
- StartWorkflowRequest
- WorkflowReplayerTest
- ShardManagerTest
- DweClient
- InvariantCheckersTest
- Faults
- LeaseBusyException
- RangeExhaustedException
- ReplayRoundsTest
- TimerProcessor
- E2eHarness.java
- RespondWorkflowTaskCompletedRequest
- WriteLog
- ApiExceptionHandler.java
- org.junit.jupiter.api.Test
- .apply
- 06 — Decision records
- .acquire
- H
- JsonbReplayTest
- OutcomeAttemptsTest
- DweClient.java
- dev.dwe.common.Failure
- Step
- Phase 3 Implementation Plan: sharding, leases, failover
- org.junit.jupiter.api.AfterEach
- uuid
- Faults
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
- uuid
- .bootstrap
- 02 — Data model
- TopologyPollingTest
- RenewUnderLoadTest
- ForwardingTest
- Phase2ExitTest
- JsonValuesTest.java
- .run
- TimerStoreTest
- E2eHarness
- java.net.URI
- .arm
- ActivityStateTest
- Durable Workflow Engine (DWE)
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- DweJson.java
- .aCommitFollowedByAnExceptionLosesNothing
- .history
- .placeOrderRunsBothActivitiesAndCompletesWithTheExactHistory
- .start
- OwnerDirectory
- ShardReloadBenchmark
- ShardCountMismatchException
- ForwardingTest.java
- ServerSeamsTest
- CountingDownstream
- ActivityStubTest
- org.testcontainers.containers.PostgreSQLContainer
- ADR-028 — What a simulation seed reproduces, and the seams that make it so
- .now
- .isExpectedRefusal
- Options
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
- Phase checklist
- LeaseRenewerTest
- DweApiException
- ActivityConflictException.java
- SimActivities
- AlreadyRunningException.java
- FencedException.java
- RequestIdConflictException.java

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 86 edges
2. `Event` - 78 edges
3. `HistoryStore` - 72 edges
4. `InvariantCheckersTest` - 58 edges
5. `DweClient` - 51 edges
6. `H` - 49 edges
7. `Driver` - 48 edges
8. `WorkflowService` - 47 edges
9. `E2eHarness` - 46 edges
10. `StartWorkflowRequest` - 45 edges

## Surprising Connections (you probably didn't know these)
- `ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag` --references--> `RetryAfterCommitTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/api/RetryAfterCommitTest.java
- `S2b progress (stopped on a finding, resume here)` --references--> `WriteLog`  [INFERRED]
  handsoff.md → dwe-sim/src/main/java/dev/dwe/sim/check/WriteLog.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Task C1: Transfer scan backstop` --references--> `MatchingService`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java
- `Task S2.1: Recorders and I2, I5` --references--> `RecorderCheckersTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/check/RecorderCheckersTest.java

## Import Cycles
- None detected.

## Communities (130 total, 61 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (29): Event types, Phase 1 — Single-shard core loop (1 week), ADR-020 — Workflow-task failure, timeouts and the timer processor, 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger, 3. How each invariant is checked, and how each check is shown to fail, Findings that shape the plan, Event (+21 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.17
Nodes (6): StartResult, AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath, StartSql

### Community 3 - "CompleteWorkflowExecution"
Cohesion: 0.07
Nodes (17): 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), Checkpoint A: SDK, Checkpoint B: server, Checkpoint C: end to end (real processes), Out of scope, Phase 2 plan (approved 2026-12-29), Command, CancelTimer (+9 more)

### Community 4 - "EventType"
Cohesion: 0.05
Nodes (28): ADR-014 — Stable event codes and explicit JSON type names, EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED (+20 more)

### Community 5 - "ServiceTest"
Cohesion: 0.10
Nodes (14): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, Failure, ActivityRecoveryTest (+6 more)

### Community 6 - "07 — Progress log"
Cohesion: 0.07
Nodes (20): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 05 — Testing strategy, Deterministic simulation harness (+12 more)

### Community 8 - "SimCluster"
Cohesion: 0.10
Nodes (6): SeededIds, SimCluster, Options, Clusters, EmptyPollTest, RecordingHistoryStoreTest

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.14
Nodes (13): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS) (+5 more)

### Community 13 - ".none"
Cohesion: 0.17
Nodes (8): ActivityTransition, Applied, NewActivity, NewTimer, NewTransferTask, StateChange, StateExtras, TimerSelector

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.08
Nodes (24): 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint, ADRs (each written before its code), Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, O1, Checkpoint S2: faults, I2, I5, Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1), CLAUDE.md §1 impact, Decisions (all approved 2026-12-30) (+16 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (5): DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 26 - "ShardManager"
Cohesion: 0.10
Nodes (3): ShardManager, ShardStartup, DbTestIsolationTest

### Community 27 - "StartWorkflowRequest"
Cohesion: 0.23
Nodes (3): Phase 3 — Sharding, leases, fencing, StartWorkflowRequest, FrozenOwnerTest

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.13
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 29 - "ShardManagerTest"
Cohesion: 0.11
Nodes (12): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+4 more)

### Community 30 - "DweClient"
Cohesion: 0.13
Nodes (4): DweClient, Worker, ActivityMethod, Owner

### Community 35 - "ReplayRoundsTest"
Cohesion: 0.10
Nodes (12): ActivityOptions, ActivityStubFactory, ReplayRoundsTest, ApplicationFailureImpl, Catcher, CatcherImpl, Clocked, ClockedImpl (+4 more)

### Community 36 - "TimerProcessor"
Cohesion: 0.09
Nodes (9): TimerProcessor, Entry, Key, TimerRescanner, TimerProcessorDedupeTest, TimerProcessorTest, ManualClock, TimerRescannerTest (+1 more)

### Community 38 - "RespondWorkflowTaskCompletedRequest"
Cohesion: 0.19
Nodes (3): RespondWorkflowTaskCompletedRequest, RetryAfterCommitTest, WorkflowApiTest

### Community 39 - "WriteLog"
Cohesion: 0.28
Nodes (3): WriteLog, Write, RecordingHistoryStore

### Community 40 - "ApiExceptionHandler.java"
Cohesion: 0.16
Nodes (3): ApiExceptionHandler, NotShardOwnerException, ShardUnavailableException

### Community 41 - "org.junit.jupiter.api.Test"
Cohesion: 0.06
Nodes (11): IdempotencyKey, IdempotencyKeyTest, RetryBackoff, TaskIdAllocator, RetryBackoffTest, SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules (+3 more)

### Community 42 - ".apply"
Cohesion: 0.14
Nodes (5): ScheduleActivityTask, CommandApplier, ExecutionState, InvalidCommandException, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.07
Nodes (35): `transfer_tasks` — the outbox, 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not (+27 more)

### Community 46 - "JsonbReplayTest"
Cohesion: 0.13
Nodes (11): ADR-029 — "Effect once per key" means one stable key and no effect without a schedule, ActivityTimeouts, ActivityTaskScheduled, RetryPolicy, Samples, JsonbReplayTest, Inner, Numeric (+3 more)

### Community 47 - "OutcomeAttemptsTest"
Cohesion: 0.23
Nodes (3): Expected, ActivityRun, OutcomeAttemptsTest

### Community 50 - "Step"
Cohesion: 0.06
Nodes (16): InventoryActivities, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities, Receipt, Reservation (+8 more)

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.07
Nodes (26): ADRs (each written before its code), Checkpoint A: shards and leases inside one process (no second server yet), Checkpoint B: two servers, routing and discovery, Checkpoint C: failover and the exit criteria, Checkpoint D (optional, only on your approval): Kafka task transfer, CLAUDE.md §1 impact, File structure, Findings that shape the plan (+18 more)

### Community 52 - "org.junit.jupiter.api.AfterEach"
Cohesion: 0.12
Nodes (4): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery, TwoServerTest, WorkerKillTest

### Community 53 - "uuid"
Cohesion: 0.10
Nodes (4): DatabaseException, ShardBootstrap, ShardContext, InjectedFault

### Community 54 - "Faults"
Cohesion: 0.18
Nodes (4): Faults, Fired, Wiring, FaultsTest

### Community 55 - "MatchingService"
Cohesion: 0.20
Nodes (6): Self-review, MatchingService, Key, Queue, Ref, MatchingServiceTest

### Community 58 - "WorkerLoopTest"
Cohesion: 0.06
Nodes (19): PollActivityTaskResponse, ApiJsonTest, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest, WorkerMain, FakeServer, Reply (+11 more)

### Community 59 - "Driver"
Cohesion: 0.14
Nodes (5): Driver, ActHandle, LinkedHashMap<String, Violation>, RepeatAnswer, WtHandle

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.11
Nodes (4): JsonValues, WorkflowContext, Outcome, WorkflowDefinition

### Community 63 - "ADR-028 — What a simulation seed reproduces, and the seams that make it so"
Cohesion: 0.09
Nodes (4): Ticker, Server, VirtualClock, VirtualTicker

### Community 64 - "PollTaskRequest"
Cohesion: 0.28
Nodes (3): PollTaskRequest, TransferScanner, TransferScannerTest

### Community 65 - ".none"
Cohesion: 0.12
Nodes (6): WorkflowTaskStatus, ActivityService, TimerService, WorkflowService, InFlight, WorkflowTaskScheduling

### Community 67 - "LeaseRenewer"
Cohesion: 0.19
Nodes (8): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked, ShardLease

### Community 68 - "HistoryStore"
Cohesion: 0.19
Nodes (5): AppendResult, ChangeResult, HistoryStore, TimerTask, TransferTask

### Community 69 - "Violation"
Cohesion: 0.15
Nodes (8): 2026-12-30 — Phase 4 checkpoint S2a: O1 attempts, late and duplicate answers, mid-run I4, a rare planted bug, I2, Task S1.1: Checkers and their corrupt-data tests, Invariants, Snapshot, RunRow, TimerRow, TransferRow, Violation

### Community 70 - "uuid"
Cohesion: 0.08
Nodes (4): ActivityRow, HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 71 - ".bootstrap"
Cohesion: 0.16
Nodes (3): ShardLeaseRepository, TopologyTest, OwnerDirectoryTest

### Community 72 - "02 — Data model"
Cohesion: 0.13
Nodes (16): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+8 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.18
Nodes (4): ErrorResponse, StartWorkflowResponse, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.12
Nodes (12): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, Design answers (+4 more)

### Community 78 - ".run"
Cohesion: 0.13
Nodes (7): Self-review, Task S1.2: Workloads, `SimWorker`, `Driver`, Verdict, DriverSeedTest, FaultFreeRunTest, LateAndDuplicateAnswersTest, MidRunI4Test

### Community 81 - "java.net.URI"
Cohesion: 0.17
Nodes (4): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl, Endpoints

### Community 82 - ".arm"
Cohesion: 0.22
Nodes (9): DoubleFireTest, Armed, Kind, RETRY, SCHEDULE_TO_START, START_TO_CLOSE, USER, WORKFLOW_TASK_RETRY (+1 more)

### Community 85 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 86 - "RenewNotBlockedByWriteTest"
Cohesion: 0.18
Nodes (9): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, Task A1: Lock modes, non-blocking renew (the spike that decides the design), RenewNotBlockedByWriteTest (+1 more)

### Community 87 - "WorkflowReplayer"
Cohesion: 0.20
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 91 - ".history"
Cohesion: 0.24
Nodes (4): NonDeterminismTest, Flipping, FlippingImpl, Steps

### Community 93 - ".start"
Cohesion: 0.11
Nodes (3): ADR-022 — Routing by FNV-1a, a fixed shard count, and fair share for one TTL, TransferTaskRecoveryTest, BackgroundDefaultTest

### Community 96 - "ShardReloadBenchmark"
Cohesion: 0.14
Nodes (3): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, ShardReload, FailoverAcquisitionTest

### Community 98 - "ForwardingTest.java"
Cohesion: 0.12
Nodes (5): GetHistoryResponse, TopologyResponse, Owner, HealthEndpointTest, ShardReloadBenchmark

### Community 99 - "ServerSeamsTest"
Cohesion: 0.17
Nodes (6): Checkpoint S0: seams and the fingerprint, Task S0.1: Seams in the engine, Task S0.2: `dwe-sim` module, `SimCluster`, fingerprint, IdSource, ServerSeamsTest, Ids

### Community 101 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 104 - "ADR-028 — What a simulation seed reproduces, and the seams that make it so"
Cohesion: 0.15
Nodes (11): Phase 3 — Sharding, leases, fencing (1 week), ADR-028 — What a simulation seed reproduces, and the seams that make it so, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, 1. What a seed reproduces, 2. Which faults run in-process and which need real processes, 4. Runtime of the 10,000-workflow run, and what runs in CI, Design answers, SplitBrainTest (+3 more)

### Community 105 - ".now"
Cohesion: 0.08
Nodes (26): 1. Invariants — never violate these, 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership (+18 more)

### Community 109 - "RespondActivityTaskCompletedRequest"
Cohesion: 0.13
Nodes (16): 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs, RespondActivityTaskCompletedRequest, Plan, Behavior, DUPLICATE, FAIL, HANG, LATE (+8 more)

### Community 111 - "TaskIdOrderTest"
Cohesion: 0.27
Nodes (3): 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, TaskIdOrderTest, Snapshots

### Community 117 - ".of"
Cohesion: 0.26
Nodes (3): 2026-12-30 — Phase 4 checkpoint S2b (stopped early): I4 per activity, ADR-018 note, I5, fault 1, and an engine finding on fault 2, Failing tests, in the order they are written, RecorderCheckersTest

### Community 118 - "handsoff.md"
Cohesion: 0.25
Nodes (6): Done, Next step, Not done / open, Rules in force, S2b progress (stopped on a finding, resume here), What we are doing

### Community 121 - "Phase checklist"
Cohesion: 0.33
Nodes (6): Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 4 — Chaos and deterministic simulation, Phase 5 — Scale, Phase 6 — AWS and write-up, Phase checklist

## Knowledge Gaps
- **39 isolated node(s):** `USER`, `SCHEDULE_TO_START`, `START_TO_CLOSE`, `RETRY`, `WORKFLOW_TASK_TIMEOUT` (+34 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 441 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **61 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `DweJson.java`, `ShardFencingTest`, `ServerSeamsTest`, `EventType`, `Violation`, `07 — Progress log`, `uuid`, `02 — Data model`, `.now`, `06 — Decision records`, `H`, `JsonbReplayTest`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `Phase checklist`, `WorkerLoopTest`, `.history`, `assertequals`?**
  _High betweenness centrality (0.037) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 6 INFERRED edges - model-reasoned connections that need verification._
- **What connects `USER`, `SCHEDULE_TO_START`, `START_TO_CLOSE` to the rest of the system?**
  _39 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06641604010025062 - nodes in this community are weakly interconnected._
- **Why does `ShardManager` connect `ShardManager` to `TopologyPollingTest.java`, `ServiceTest`, `list`, `assertequals`, `ShardManagerTest`, `E2eHarness.java`, `RespondWorkflowTaskCompletedRequest`, `DweClient.java`, `uuid`, `RelinquishTest`, `PollTaskRequest`, `.none`, `LeaseRenewer`, `HistoryStore`, `uuid`, `.bootstrap`, `ForwardingTest`, `.start`, `OwnerDirectory`, `ShardReloadBenchmark`, `ForwardingTest.java`, `ServerSeamsTest`, `ForwardDeadlineTest`?**
  _High betweenness centrality (0.036) - this node is a cross-community bridge._
- **Should `TopologyPollingTest.java` be split into smaller, more focused modules?**
  _Cohesion score 0.1164021164021164 - nodes in this community are weakly interconnected._
- **Why does `Driver` connect `Driver` to `list`, `SimCluster`, `.isExpectedRefusal`, `Options`, `RespondActivityTaskCompletedRequest`, `.run`, `Fingerprint.java`, `MatchingService`?**
  _High betweenness centrality (0.026) - this node is a cross-community bridge._