# Graph Report - repo  (2026-12-30)

## Corpus Check
- 274 files · ~126,843 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 5 file(s) not represented in the graph (top: (none) 2, .jar 1, .properties 1)

## Summary
- 2655 nodes · 9536 edges · 142 communities (72 shown, 70 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 2004 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `631e1a55`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- MarkerRecorded
- EventType
- ServiceTest
- 07 — Progress log
- DbTest
- SimCluster
- ServerConfig.java
- postgres
- spring
- 01 — Architecture
- dev.dwe.sdk.WorkflowMethod
- V1__initial_schema.sql
- SimCluster.java
- Phase 4 Implementation Plan: chaos and deterministic simulation
- with
- .spawn
- RespondWorkflowTaskCompletedRequest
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
- RetryBackoffTest
- .start
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- H
- JsonbReplayTest
- OutcomeAttemptsTest
- .mapper
- dev.dwe.common.Failure
- Step
- Phase 3 Implementation Plan: sharding, leases, failover
- E2eHarness
- ShardContext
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
- 02 — Data model
- TopologyPollingTest
- RenewUnderLoadTest
- ForwardingTest
- org.junit.jupiter.api.AfterEach
- JsonValuesTest.java
- .run
- .aFrozenWriteInsideATransactionNeverLandsAndFailoverWaitsForTheTtlNotTheLock
- uuid
- java.net.URI
- WorkflowService
- ActivityStateTest
- .wtScheduled
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- StateExtras
- .history
- CLAUDE.md — agent context for this repo
- ShardManager
- OwnerDirectory
- ShardReloadBenchmark
- ShardCountMismatchException
- DbTest
- DbTestIsolationTest.java
- .loop
- CountingDownstream
- Phase2ExitTest
- .scriptedRunFingerprint
- MarkerRecorded
- .isExpectedRefusal
- ADR-028 — What a simulation seed reproduces, and the seams that make it so
- RespondActivityTaskCompletedRequest
- .start
- TaskIdOrderTest
- plant.py
- TransferTask
- ForwardDeadlineTest
- org.testcontainers.containers.PostgreSQLContainer
- .killingAnOwnerWithRunningWorkflowsLetsTheSurvivorFinishThem
- .of
- ServerSeamsTest
- ShardLivenessTest
- javax.sql.DataSource
- 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs
- LeaseRenewerTest
- DweApiException
- .run
- .placeOrder
- .swallow
- SimActivities
- Options
- 04 — Build phases
- .insertEvent
- IdSource
- ShardLeaseRepository
- OwnerDirectoryTest
- FakeServer
- Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3)
- TimeoutType
- ActivityConflictException.java
- AlreadyRunningException.java
- FencedException.java
- RequestIdConflictException.java

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 88 edges
2. `Event` - 78 edges
3. `HistoryStore` - 64 edges
4. `InvariantCheckersTest` - 55 edges
5. `DweClient` - 51 edges
6. `H` - 49 edges
7. `WorkflowService` - 47 edges
8. `E2eHarness` - 46 edges
9. `Driver` - 42 edges
10. `DbTest` - 42 edges

## Surprising Connections (you probably didn't know these)
- `Task S2.1: Recorders and I2, I5` --references--> `RecorderCheckersTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/check/RecorderCheckersTest.java
- `Task S0.2: `dwe-sim` module, `SimCluster`, fingerprint` --references--> `SeedReproducesTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/SeedReproducesTest.java
- `Task C1: Transfer scan backstop` --references--> `MatchingService`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java
- `ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag` --references--> `RetryAfterCommitTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/api/RetryAfterCommitTest.java
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java

## Import Cycles
- None detected.

## Communities (142 total, 70 thin omitted)

### Community 0 - "Event"
Cohesion: 0.08
Nodes (21): Event types, 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger, 3. How each invariant is checked, and how each check is shown to fail, Event, ActivityTaskCanceled, ActivityTaskCancelRequested (+13 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.24
Nodes (5): StartResult, AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 3 - "MarkerRecorded"
Cohesion: 0.15
Nodes (13): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, Log, Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop (+5 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.07
Nodes (20): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), ErrorResponse, PollActivityTaskResponse, PollWorkflowTaskResponse, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, StartWorkflowResponse (+12 more)

### Community 6 - "07 — Progress log"
Cohesion: 0.08
Nodes (18): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like (+10 more)

### Community 8 - "SimCluster"
Cohesion: 0.11
Nodes (5): SeededIds, SimCluster, Options, Clusters, EmptyPollTest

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
Nodes (11): ActivityOptions, ActivityStubFactory, ApplicationFailureImpl, Catcher, CatcherImpl, Clocked, ClockedImpl, Steps (+3 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.10
Nodes (23): ADRs (each written before its code), Checkpoint S0: seams and the fingerprint, Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, O1, Checkpoint S2: faults, I2, I5, Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1), CLAUDE.md §1 impact, Decisions (all approved 2026-12-30), File structure (+15 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (6): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.13
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 30 - "DweClient"
Cohesion: 0.15
Nodes (4): DweClient, Worker, ActivityMethod, Owner

### Community 32 - "SplitBrainTest"
Cohesion: 0.14
Nodes (8): Phase 3 — Sharding, leases, fencing (1 week), 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery, 1. What a seed reproduces, 2. Which faults run in-process and which need real processes, 4. Runtime of the 10,000-workflow run, and what runs in CI, Design answers, SplitBrainTest, TwoServerTest

### Community 35 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.13
Nodes (4): TimerProcessor, Entry, TimerProcessorTest, ManualClock

### Community 37 - "Command"
Cohesion: 0.08
Nodes (11): Checkpoint B: server, Checkpoint C: end to end (real processes), Decisions (user-approved, they override the first draft), Out of scope, Phase 2 plan (approved 2026-12-29), Command, CancelTimer, RequestCancelActivityTask (+3 more)

### Community 38 - "org.springframework.http.ResponseEntity"
Cohesion: 0.10
Nodes (5): ApiExceptionHandler, NotShardOwnerException, ShardUnavailableException, WorkflowController, WorkflowApiTest

### Community 40 - ".start"
Cohesion: 0.14
Nodes (3): ADR-022 — Routing by FNV-1a, a fixed shard count, and fair share for one TTL, TransferTaskRecoveryTest, BackgroundDefaultTest

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.09
Nodes (9): ADR-014 — Stable event codes and explicit JSON type names, EventTypeCodesTest, Pinned, SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction, ShardBootstrapTest (+1 more)

### Community 42 - ".apply"
Cohesion: 0.12
Nodes (9): Findings that shape the plan, ScheduleActivityTask, StartTimer, WorkflowExecutionCompleted, CommandApplier, ExecutionState, InvalidCommandException, CommandApplierTest (+1 more)

### Community 43 - "06 — Decision records"
Cohesion: 0.07
Nodes (40): `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, `shards` — lease and fencing, Tables, `timer_tasks`, `transfer_tasks` — the outbox, `workflow_executions` — mutable state, 06 — Decision records (+32 more)

### Community 46 - "JsonbReplayTest"
Cohesion: 0.16
Nodes (6): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps

### Community 47 - "OutcomeAttemptsTest"
Cohesion: 0.24
Nodes (3): Expected, ActivityRun, OutcomeAttemptsTest

### Community 48 - ".mapper"
Cohesion: 0.11
Nodes (5): WorkflowExecutionStarted, DweJson, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest

### Community 50 - "Step"
Cohesion: 0.06
Nodes (16): InventoryActivities, Order, OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities, Receipt, Reservation (+8 more)

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.08
Nodes (24): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, ADRs (each written before its code), Checkpoint C: failover and the exit criteria (+16 more)

### Community 53 - "ShardContext"
Cohesion: 0.10
Nodes (3): DatabaseException, ShardContext, TaskIdAllocator

### Community 54 - "WorkflowContext"
Cohesion: 0.08
Nodes (23): 1. Invariants — never violate these, 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+15 more)

### Community 55 - "MatchingService"
Cohesion: 0.21
Nodes (5): MatchingService, Key, Queue, Ref, MatchingServiceTest

### Community 58 - "WorkerLoopTest"
Cohesion: 0.31
Nodes (5): WorkerLoopTest, Order, Payments, PaymentsImpl, Receipt

### Community 59 - "Driver"
Cohesion: 0.24
Nodes (4): Driver, ActHandle, RepeatAnswer, WtHandle

### Community 62 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.11
Nodes (6): FailWorkflowExecution, RecordMarker, JsonValues, WorkflowContext, Outcome, WorkflowDefinition

### Community 64 - "PollTaskRequest"
Cohesion: 0.26
Nodes (4): Phase 3 — Sharding, leases, fencing, PollTaskRequest, TransferScanner, TransferScannerTest

### Community 65 - ".none"
Cohesion: 0.19
Nodes (3): TimerSelector, ActivityService, TimerService

### Community 67 - "LeaseRenewer"
Cohesion: 0.20
Nodes (7): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked

### Community 69 - "Violation"
Cohesion: 0.31
Nodes (3): Invariants, Snapshot, Violation

### Community 70 - "WorkflowService.java"
Cohesion: 0.08
Nodes (3): HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 72 - "02 — Data model"
Cohesion: 0.22
Nodes (10): 02 — Data model, Commands, History size limits, Leases, Retention, Task ids, Timing, ADR-012 — The server assigns the next run id on ContinueAsNew (+2 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.28
Nodes (3): StartWorkflowRequest, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.26
Nodes (7): Checkpoint A: shards and leases inside one process (no second server yet), Task A2: Dedicated lease pool and renewal loop with self-fence, Task A3: Shard routing and a multi-shard ShardManager, Task A4: Relinquish, per-shard matching and timers, Task A5: Renewal under load, and Phase 2 on four shards, RenewUnderLoadTest, Outcome

### Community 78 - ".run"
Cohesion: 0.14
Nodes (6): Task S1.2: Workloads, `SimWorker`, `Driver`, Verdict, DriverSeedTest, FaultFreeRunTest, LateAndDuplicateAnswersTest, MidRunI4Test

### Community 81 - "java.net.URI"
Cohesion: 0.15
Nodes (4): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl, Endpoints

### Community 82 - "WorkflowService"
Cohesion: 0.17
Nodes (4): WorkflowTaskStatus, WorkflowService, InFlight, WorkflowTaskScheduling

### Community 83 - "ActivityStateTest"
Cohesion: 0.27
Nodes (3): ActivityTransition, StateChange, ActivityStateTest

### Community 86 - "RenewNotBlockedByWriteTest"
Cohesion: 0.21
Nodes (5): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, Task A1: Lock modes, non-blocking renew (the spike that decides the design), RenewNotBlockedByWriteTest, ShardRouterTest

### Community 87 - "WorkflowReplayer"
Cohesion: 0.20
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 90 - "StateExtras"
Cohesion: 0.23
Nodes (6): AppendRequest, Applied, NewActivity, NewTimer, NewTransferTask, StateExtras

### Community 91 - ".history"
Cohesion: 0.24
Nodes (4): NonDeterminismTest, Flipping, FlippingImpl, Steps

### Community 92 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 93 - "ShardManager"
Cohesion: 0.11
Nodes (5): ShardForwarder, Attempt, ShardBootstrap, ShardManager, ShardStartup

### Community 96 - "ShardReloadBenchmark"
Cohesion: 0.13
Nodes (5): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, ShardReload, FailoverAcquisitionTest, ShardReloadBenchmark

### Community 98 - "DbTest"
Cohesion: 0.12
Nodes (4): TopologyResponse, Owner, DbTest, HealthEndpointTest

### Community 100 - ".loop"
Cohesion: 0.22
Nodes (3): CountingDownstream, Call, LinkedHashMap<String, Violation>

### Community 102 - "Phase2ExitTest"
Cohesion: 0.13
Nodes (11): Checkpoint B: two servers, routing and discovery, Task B1: Ownership publication, Task B2: Forwarding, Task B3: Topology and the SDK, Task B4: Two servers end to end, Phase2ExitTest, Done, Next step (+3 more)

### Community 105 - "MarkerRecorded"
Cohesion: 0.17
Nodes (11): 12. Lost `sideEffect()` value, 8. Workflow versioning, ADR-011 — Versioning strategy deferred, not designed away, 08 — Interview notes, One-liners worth having ready, Resume bullets, The 90-second pitch, The threads they will pull, and the answers (+3 more)

### Community 108 - "ADR-028 — What a simulation seed reproduces, and the seams that make it so"
Cohesion: 0.25
Nodes (3): ADR-028 — What a simulation seed reproduces, and the seams that make it so, Ticker, VirtualTicker

### Community 109 - "RespondActivityTaskCompletedRequest"
Cohesion: 0.16
Nodes (13): RespondActivityTaskCompletedRequest, Plan, Behavior, DUPLICATE, FAIL, HANG, LATE, OK (+5 more)

### Community 113 - "TransferTask"
Cohesion: 0.22
Nodes (4): AppendResult, ChangeResult, TimerTask, TransferTask

### Community 117 - ".of"
Cohesion: 0.24
Nodes (3): IdempotencyKey, IdempotencyKeyTest, RecorderCheckersTest

### Community 118 - "ServerSeamsTest"
Cohesion: 0.22
Nodes (4): 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint, Failing tests, in the order they are written, TerminalEventsTest, ServerSeamsTest

### Community 119 - "ShardLivenessTest"
Cohesion: 0.29
Nodes (7): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest

### Community 121 - "2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs"
Cohesion: 0.47
Nodes (3): 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs, RealTimeIndependenceTest, Result

### Community 129 - "04 — Build phases"
Cohesion: 0.22
Nodes (8): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 1 — Single-shard core loop (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), WorkerKillTest

### Community 131 - "IdSource"
Cohesion: 0.25
Nodes (4): IdSource, Ids, SimWorkflowImpl, Code area in focus

### Community 132 - "ShardLeaseRepository"
Cohesion: 0.42
Nodes (3): ShardLease, ShardLeaseRepository, TopologyTest

### Community 136 - "Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3)"
Cohesion: 0.50
Nodes (4): Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Task S3.1: Seed reproduction of a planted bug (exit 2), Task S3.2: Replay-compatibility fixtures (exit 3), Task S3.3: CI smoke

### Community 137 - "TimeoutType"
Cohesion: 0.67
Nodes (3): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **33 isolated node(s):** `OK`, `FAIL`, `HANG`, `LATE`, `DUPLICATE` (+28 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 424 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **70 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ShardManager` connect `ShardManager` to `Driver.java`, `IdSource`, `ShardLeaseRepository`, `ServiceTest`, `DbTest`, `SimCluster.java`, `assertequals`, `RespondWorkflowTaskCompletedRequest`, `ShardManagerTest`, `TimerProcessor`, `org.springframework.http.ResponseEntity`, `.start`, `ShardContext`, `RelinquishTest`, `ADR-028 — What a simulation seed reproduces, and the seams that make it so`, `PollTaskRequest`, `.none`, `LeaseRenewer`, `HistoryStore`, `WorkflowService.java`, `ForwardingTest`, `WorkflowService`, `arraylist`, `OwnerDirectory`, `ShardReloadBenchmark`, `DbTest`, `DbTestIsolationTest.java`, `ForwardDeadlineTest`, `ServerSeamsTest`?**
  _High betweenness centrality (0.048) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 6 INFERRED edges - model-reasoned connections that need verification._
- **What connects `OK`, `FAIL`, `HANG` to the rest of the system?**
  _33 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07535460992907801 - nodes in this community are weakly interconnected._
- **Why does `Event` connect `Event` to `04 — Build phases`, `.insertEvent`, `MarkerRecorded`, `EventType`, `Driver.java`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `SchemaMigrationTest`, `.apply`, `06 — Decision records`, `H`, `.mapper`, `ShardContext`, `WorkflowService.java`, `02 — Data model`, `uuid`, `arraylist`, `.history`, `MarkerRecorded`, `ServerSeamsTest`?**
  _High betweenness centrality (0.038) - this node is a cross-community bridge._
- **Should `Driver.java` be split into smaller, more focused modules?**
  _Cohesion score 0.10344827586206896 - nodes in this community are weakly interconnected._
- **Why does `HistoryStore` connect `HistoryStore` to `Driver.java`, `ServiceTest`, `PollAndRetryFailureTest.java`, `DbTest`, `ServerConfig.java`, `assertequals`, `TimerProcessor`, `.start`, `ShardContext`, `RelinquishTest`, `PollTaskRequest`, `.none`, `WorkflowTaskStarted`, `WorkflowService.java`, `.bootstrap`, `RenewUnderLoadTest`, `WorkflowService`, `ActivityStateTest`, `RenewNotBlockedByWriteTest`, `arraylist`, `StateExtras`, `ShardManager`, `ShardReloadBenchmark`, `.start`, `TaskIdOrderTest`, `TransferTask`, `javax.sql.DataSource`?**
  _High betweenness centrality (0.022) - this node is a cross-community bridge._