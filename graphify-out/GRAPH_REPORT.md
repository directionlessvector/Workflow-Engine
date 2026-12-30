# Graph Report - repo  (2026-12-30)

## Corpus Check
- 282 files · ~131,099 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 5 file(s) not represented in the graph (top: (none) 2, .jar 1, .properties 1)

## Summary
- 2752 nodes · 9878 edges · 125 communities (74 shown, 51 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 2082 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `23828872`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest
- dev.dwe.common.event.Event
- Command
- EventType
- ServiceTest
- 07 — Progress log
- list
- SimCluster
- org.springframework.context.annotation.Bean
- postgres
- spring
- 01 — Architecture
- .run
- V1__initial_schema.sql
- SimCluster.java
- Phase 4 Implementation Plan: chaos and deterministic simulation
- with
- .spawn
- assertequals
- E2eHarness
- WorkflowReplayerTest
- ShardManagerTest
- DweClient
- InvariantCheckersTest
- Faults
- LeaseBusyException
- RangeExhaustedException
- ActivityStubTest
- TimerProcessor
- .placeOrder
- org.springframework.http.ResponseEntity
- RecordingHistoryStore.java
- TransferTaskRecoveryTest
- org.junit.jupiter.api.Test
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
- DweClient
- uuid
- .now
- MatchingService
- javax.sql.DataSource
- RelinquishTest
- WorkerLoopTest
- Driver
- DestroyedError
- WorkflowCodeException
- .replay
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
- RandomAndSideEffectTest
- JsonValuesTest.java
- .run
- TimerStoreTest
- com.fasterxml.jackson.databind.JsonNode
- java.net.URI
- .scheduleUnlessPending
- ActivityStateTest
- Durable Workflow Engine (DWE)
- RenewNotBlockedByWriteTest
- WorkflowReplayer
- .main
- DweJson.java
- .aCommitFollowedByAnExceptionLosesNothing
- .history
- CLAUDE.md — agent context for this repo
- ShardManager
- OwnerDirectory
- ShardReloadBenchmark
- ShardCountMismatchException
- DbTest
- Activity
- CountingDownstream
- .equalByValue
- .charge
- .scriptedRunFingerprint
- 03 — Failure modes
- .isExpectedRefusal
- Uncaught
- RespondActivityTaskCompletedRequest
- .start
- TaskIdOrderTest
- plant.py
- TransferTask
- ForwardDeadlineTest
- .run
- InjectedFault
- .of
- LeaseRenewerTest
- DweApiException
- SimActivities
- TimeoutType
- AlreadyRunningException.java
- FencedException.java
- RequestIdConflictException.java

## God Nodes (most connected - your core abstractions)
1. `ShardManager` - 86 edges
2. `Event` - 78 edges
3. `HistoryStore` - 67 edges
4. `InvariantCheckersTest` - 58 edges
5. `DweClient` - 51 edges
6. `H` - 49 edges
7. `Driver` - 48 edges
8. `WorkflowService` - 47 edges
9. `E2eHarness` - 46 edges
10. `StartWorkflowRequest` - 43 edges

## Surprising Connections (you probably didn't know these)
- `S2b progress (stopped on a finding, resume here)` --references--> `WriteLog`  [INFERRED]
  handsoff.md → dwe-sim/src/main/java/dev/dwe/sim/check/WriteLog.java
- `Task S2.1: Recorders and I2, I5` --references--> `RecorderCheckersTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-4.md → dwe-sim/src/test/java/dev/dwe/sim/check/RecorderCheckersTest.java
- `ADR-024 — Owner discovery by the shards table, one-hop forwarding, decided on the local flag` --references--> `RetryAfterCommitTest`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/test/java/dev/dwe/server/api/RetryAfterCommitTest.java
- `ADR-029 — "Effect once per key" means one stable key and no effect without a schedule` --references--> `ActivityTaskScheduled`  [INFERRED]
  docs/06-decisions.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java

## Import Cycles
- None detected.

## Communities (125 total, 51 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (31): Event types, `timer_tasks`, Phase 1 — Single-shard core loop (1 week), ADR-018 — Activity state machine: retries live in `activity_state`, not in history, ADR-020 — Workflow-task failure, timeouts and the timer processor, 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, 2026-12-30 — Phase 4 checkpoint S2a: O1 attempts, late and duplicate answers, mid-run I4, a rare planted bug, I2, Claims ledger (+23 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.17
Nodes (6): StartResult, AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath, StartSql

### Community 3 - "Command"
Cohesion: 0.07
Nodes (24): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, 2026-12-29 — Project defined, 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), 2026-12-30 — Phase 4 checkpoint S2b (stopped early): I4 per activity, ADR-018 note, I5, fault 1, and an engine finding on fault 2 (+16 more)

### Community 4 - "EventType"
Cohesion: 0.05
Nodes (28): ADR-014 — Stable event codes and explicit JSON type names, EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED (+20 more)

### Community 5 - "ServiceTest"
Cohesion: 0.09
Nodes (15): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, CompleteWorkflowExecution, Failure (+7 more)

### Community 6 - "07 — Progress log"
Cohesion: 0.07
Nodes (20): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 05 — Testing strategy, Deterministic simulation harness (+12 more)

### Community 8 - "SimCluster"
Cohesion: 0.08
Nodes (8): WriteLog, Write, SeededIds, SimCluster, Options, Wiring, Clusters, RecordingHistoryStoreTest

### Community 9 - "org.springframework.context.annotation.Bean"
Cohesion: 0.09
Nodes (6): ServerConfig, LeasePool, PostgresContainerConfig, Ids, ClockConfig, SimDatabase

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.15
Nodes (12): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 7. Deployment topology (AWS), Frontend API (stateless) (+4 more)

### Community 13 - ".run"
Cohesion: 0.33
Nodes (3): Clocked, ClockedImpl, Steps

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "Phase 4 Implementation Plan: chaos and deterministic simulation"
Cohesion: 0.08
Nodes (27): ADRs (each written before its code), Checkpoint S0: seams and the fingerprint, Checkpoint S1: workload, driver, and I1, I3, I4, I6, I7, O1, Checkpoint S2: faults, I2, I5, Checkpoint S3: reproduction, replay fixtures, CI smoke (exit criteria 2 and 3), Checkpoint S4: the 10,000-workflow run, real-process chaos, nightly (exit criterion 1), CLAUDE.md §1 impact, Decisions (all approved 2026-12-30) (+19 more)

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (6): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 25 - "assertequals"
Cohesion: 0.09
Nodes (4): Order, DbTest, EventLandsDuringCompletionTest, Not done / open

### Community 27 - "E2eHarness"
Cohesion: 0.06
Nodes (17): Phase 3 — Sharding, leases, fencing (1 week), 2026-12-30 — Phase 3 checkpoint B: two servers, routing and discovery, 2026-12-30 — Phase 3 checkpoint C: failover, scan, split-brain, reload time, Phase 3 — Sharding, leases, fencing, 1. What a seed reproduces, 2. Which faults run in-process and which need real processes, Design answers, StartWorkflowRequest (+9 more)

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.13
Nodes (13): WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow, OrderWorkflowImpl, Outcome (+5 more)

### Community 29 - "ShardManagerTest"
Cohesion: 0.13
Nodes (3): IdSource, ShardManagerTest, SlowLoadMatching

### Community 30 - "DweClient"
Cohesion: 0.22
Nodes (3): Worker, ActivityMethod, Owner

### Community 32 - "Faults"
Cohesion: 0.13
Nodes (3): Faults, Fired, SimDataSource

### Community 35 - "ActivityStubTest"
Cohesion: 0.12
Nodes (8): ActivityStubTest, Order, Payments, Receipt, Catcher, CatcherImpl, SimWorkflow, SimWorkflowImpl

### Community 36 - "TimerProcessor"
Cohesion: 0.13
Nodes (5): Self-review, TimerProcessor, Entry, TimerProcessorTest, ManualClock

### Community 37 - ".placeOrder"
Cohesion: 0.14
Nodes (6): InventoryActivities, OrderResult, OrderWorkflow, OrderWorkflowImpl, Reservation, WorkflowMethod

### Community 38 - "org.springframework.http.ResponseEntity"
Cohesion: 0.08
Nodes (7): RespondWorkflowTaskCompletedRequest, ApiExceptionHandler, NotShardOwnerException, ShardUnavailableException, WorkflowController, RetryAfterCommitTest, WorkflowApiTest

### Community 41 - "org.junit.jupiter.api.Test"
Cohesion: 0.05
Nodes (12): IdempotencyKey, CommandJsonTest, TypeReference<List<Command>>, IdempotencyKeyTest, TaskIdAllocator, RetryBackoffTest, SchemaMigrationTest, Col (+4 more)

### Community 42 - ".apply"
Cohesion: 0.13
Nodes (8): ScheduleActivityTask, StartTimer, CommandApplier, Applied, ExecutionState, InvalidCommandException, CommandApplierTest, Architecture at a glance

### Community 43 - "06 — Decision records"
Cohesion: 0.11
Nodes (19): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-007 — Workflow time from history, not wall clock (+11 more)

### Community 44 - ".acquire"
Cohesion: 0.20
Nodes (3): ShardLeaseRepository, TopologyTest, ShardLeaseTest

### Community 46 - "JsonbReplayTest"
Cohesion: 0.26
Nodes (6): JsonbReplayTest, Inner, Numeric, NumericImpl, Payload, Steps

### Community 47 - "OutcomeAttemptsTest"
Cohesion: 0.22
Nodes (3): Expected, ActivityRun, OutcomeAttemptsTest

### Community 48 - ".mapper"
Cohesion: 0.11
Nodes (5): WorkflowExecutionStarted, ApiJsonTest, EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest

### Community 50 - "Step"
Cohesion: 0.17
Nodes (5): ScenarioActivities, ScenarioActivitiesImpl, ScenarioWorkflow, ScenarioWorkflowImpl, Step

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.09
Nodes (21): ADRs (each written before its code), Checkpoint B: two servers, routing and discovery, Checkpoint C: failover and the exit criteria, Checkpoint D (optional, only on your approval): Kafka task transfer, CLAUDE.md §1 impact, File structure, Findings that shape the plan, Global Constraints (+13 more)

### Community 53 - "uuid"
Cohesion: 0.11
Nodes (3): DatabaseException, ShardBootstrap, ShardContext

### Community 54 - ".now"
Cohesion: 0.20
Nodes (6): 1. Invariants — never violate these, 6. Timers, 1. Non-determinism on replay, Phase 2 — Determinism and idempotency (1 week), ActivityStubFactory, Workflow

### Community 55 - "MatchingService"
Cohesion: 0.21
Nodes (5): MatchingService, Key, Queue, Ref, MatchingServiceTest

### Community 56 - "javax.sql.DataSource"
Cohesion: 0.07
Nodes (3): PausableDataSource, Pause, Fingerprint

### Community 58 - "WorkerLoopTest"
Cohesion: 0.12
Nodes (15): PollActivityTaskResponse, WorkerMain, FakeServer, Reply, WorkerLoopTest, Broken, BrokenImpl, Order (+7 more)

### Community 59 - "Driver"
Cohesion: 0.14
Nodes (5): Driver, ActHandle, LinkedHashMap<String, Violation>, RepeatAnswer, WtHandle

### Community 63 - "ADR-028 — What a simulation seed reproduces, and the seams that make it so"
Cohesion: 0.07
Nodes (14): ADR-028 — What a simulation seed reproduces, and the seams that make it so, 2026-12-30 — Phase 4 checkpoint S1: wall-clock removal, seeded driver, checkers, planted bugs, Ticker, Server, VirtualClock, VirtualTicker, RealTimeIndependenceTest, Result (+6 more)

### Community 64 - "PollTaskRequest"
Cohesion: 0.24
Nodes (4): PollTaskRequest, TransferScanner, TransferScannerTest, EmptyPollTest

### Community 65 - ".none"
Cohesion: 0.17
Nodes (5): StateChange, TimerSelector, ActivityService, TimerService, WorkflowService

### Community 66 - "WorkflowTaskStarted"
Cohesion: 0.23
Nodes (8): ADR-019 — Replay is an event loop over workflow tasks; time and determinism come from the log, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, WorkflowTaskCompleted, WorkflowTaskStarted, AppendRequest, NewTransferTask, AppendEventsTest

### Community 67 - "LeaseRenewer"
Cohesion: 0.19
Nodes (8): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked, ShardLease

### Community 69 - "Violation"
Cohesion: 0.17
Nodes (6): Invariants, Snapshot, RunRow, TimerRow, TransferRow, Violation

### Community 70 - "WorkflowService.java"
Cohesion: 0.08
Nodes (4): ActivityConflictException, HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 72 - "02 — Data model"
Cohesion: 0.13
Nodes (16): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+8 more)

### Community 73 - "TopologyPollingTest"
Cohesion: 0.19
Nodes (4): ErrorResponse, StartWorkflowResponse, TopologyPollingTest, Stub

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.21
Nodes (9): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, Design answers, RenewUnderLoadTest (+1 more)

### Community 76 - "RandomAndSideEffectTest"
Cohesion: 0.24
Nodes (5): RandomAndSideEffectTest, Effecting, EffectingImpl, Rolling, RollingImpl

### Community 78 - ".run"
Cohesion: 0.10
Nodes (8): Task S1.2: Workloads, `SimWorker`, `Driver`, Options, Verdict, Main, DriverSeedTest, FaultFreeRunTest, LateAndDuplicateAnswersTest, MidRunI4Test

### Community 80 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.13
Nodes (5): ActivityTimeouts, Payloads, RetryPolicy, Samples, ActivityRow

### Community 81 - "java.net.URI"
Cohesion: 0.14
Nodes (4): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl, Endpoints

### Community 82 - ".scheduleUnlessPending"
Cohesion: 0.24
Nodes (4): ADR-021 — At most one pending workflow task per run, WorkflowTaskStatus, InFlight, WorkflowTaskScheduling

### Community 83 - "ActivityStateTest"
Cohesion: 0.21
Nodes (5): ActivityTransition, NewActivity, NewTimer, StateExtras, ActivityStateTest

### Community 85 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 86 - "RenewNotBlockedByWriteTest"
Cohesion: 0.22
Nodes (7): Checkpoint A: shards and leases inside one process (no second server yet), Task A1: Lock modes, non-blocking renew (the spike that decides the design), Task A2: Dedicated lease pool and renewal loop with self-fence, Task A3: Shard routing and a multi-shard ShardManager, Task A4: Relinquish, per-shard matching and timers, Task A5: Renewal under load, and Phase 2 on four shards, RenewNotBlockedByWriteTest

### Community 87 - "WorkflowReplayer"
Cohesion: 0.20
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 91 - ".history"
Cohesion: 0.12
Nodes (9): Checkpoint A: SDK, Checkpoint B: server, Checkpoint C: end to end (real processes), Phase 2 plan (approved 2026-12-29), WorkflowDefinition, NonDeterminismTest, Flipping, FlippingImpl (+1 more)

### Community 92 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 93 - "ShardManager"
Cohesion: 0.09
Nodes (8): Failing tests, in the order they are written, ShardForwarder, Attempt, ShardManager, ShardRouter, ShardStartup, BackgroundDefaultTest, ServerSeamsTest

### Community 95 - "OwnerDirectory"
Cohesion: 0.19
Nodes (4): TopologyResponse, Owner, TopologyController, OwnerDirectory

### Community 96 - "ShardReloadBenchmark"
Cohesion: 0.13
Nodes (5): ADR-026 — The transfer scan has no ack level, and reload time is measured around the whole swap, 4. Runtime of the 10,000-workflow run, and what runs in CI, ShardReload, FailoverAcquisitionTest, ShardReloadBenchmark

### Community 98 - "DbTest"
Cohesion: 0.13
Nodes (3): DbTestIsolationTest, HealthEndpointTest, ConnectionSettingsTest

### Community 104 - ".scriptedRunFingerprint"
Cohesion: 0.31
Nodes (3): 2026-12-30 — Phase 4 checkpoint S0: seams, `dwe-sim`, the fingerprint, TerminalEventsTest, SeedReproducesTest

### Community 105 - "03 — Failure modes"
Cohesion: 0.14
Nodes (15): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth, 5. Poison workflow task (+7 more)

### Community 108 - "Uncaught"
Cohesion: 0.47
Nodes (3): ApplicationFailureImpl, Uncaught, UncaughtActivityFailureImpl

### Community 109 - "RespondActivityTaskCompletedRequest"
Cohesion: 0.16
Nodes (13): RespondActivityTaskCompletedRequest, Plan, Behavior, DUPLICATE, FAIL, HANG, LATE, OK (+5 more)

### Community 110 - ".start"
Cohesion: 0.23
Nodes (8): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest, StartWorkflowTest

### Community 113 - "TransferTask"
Cohesion: 0.22
Nodes (4): AppendResult, ChangeResult, TimerTask, TransferTask

### Community 122 - "LeaseRenewerTest"
Cohesion: 0.19
Nodes (4): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, LeaseRenewerTest, ShardRouterTest

### Community 137 - "TimeoutType"
Cohesion: 0.50
Nodes (3): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **33 isolated node(s):** `DUPLICATE`, `FAIL`, `HANG`, `LATE`, `OK` (+28 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 434 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **51 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ShardManager` connect `ShardManager` to `dev.dwe.common.event.Event`, `ServiceTest`, `list`, `assertequals`, `ShardManager.java`, `ShardManagerTest`, `TimerProcessor`, `org.springframework.http.ResponseEntity`, `TransferTaskRecoveryTest`, `.acquire`, `uuid`, `RelinquishTest`, `PollTaskRequest`, `.none`, `LeaseRenewer`, `HistoryStore`, `WorkflowService.java`, `ForwardingTest`, `OwnerDirectory`, `ShardReloadBenchmark`, `DbTest`, `ForwardDeadlineTest`?**
  _High betweenness centrality (0.044) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 6 INFERRED edges - model-reasoned connections that need verification._
- **What connects `DUPLICATE`, `FAIL`, `HANG` to the rest of the system?**
  _33 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06779661016949153 - nodes in this community are weakly interconnected._
- **Why does `Event` connect `Event` to `ShardFencingTest`, `WorkflowTaskStarted`, `Command`, `EventType`, `07 — Progress log`, `WorkflowService.java`, `.scriptedRunFingerprint`, `03 — Failure modes`, `02 — Data model`, `H`, `Phase 4 Implementation Plan: chaos and deterministic simulation`, `com.fasterxml.jackson.databind.JsonNode`, `.mapper`, `DweJson.java`, `.history`, `assertequals`?**
  _High betweenness centrality (0.032) - this node is a cross-community bridge._
- **Should `dev.dwe.common.event.Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07493061979648474 - nodes in this community are weakly interconnected._
- **Why does `SimCluster` connect `SimCluster` to `Faults`, `RespondActivityTaskCompletedRequest`, `.run`, `SimCluster.java`, `javax.sql.DataSource`, `.aCommitFollowedByAnExceptionLosesNothing`, `Driver`, `ADR-028 — What a simulation seed reproduces, and the seams that make it so`?**
  _High betweenness centrality (0.020) - this node is a cross-community bridge._