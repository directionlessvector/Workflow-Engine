# Graph Report - repo  (2026-12-30)

## Corpus Check
- 212 files · ~86,872 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1969 nodes · 6650 edges · 98 communities (51 shown, 47 thin omitted)
- Extraction: 79% EXTRACTED · 21% INFERRED · 0% AMBIGUOUS · INFERRED: 1423 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `36a75aa5`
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
- Worker.java
- 02 — Data model
- javax.sql.DataSource
- postgres
- spring
- 01 — Architecture
- WorkflowContext
- V1__initial_schema.sql
- DweServerApplication.java
- DweClient.java
- with
- .spawn
- org.springframework.http.ResponseEntity
- E2eHarness
- WorkflowReplayerTest
- ShardManagerTest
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
- ShardManager
- SchemaMigrationTest
- .apply
- 06 — Decision records
- .acquire
- H
- .history
- dev.dwe.common.RetryPolicy
- Workflow.java
- Step
- Phase 3 Implementation Plan: sharding, leases, failover
- ApiJsonTest
- .of
- MatchingService
- .mapper
- RelinquishTest
- WorkerLoopTest
- ReplayRoundsTest
- DestroyedError
- WorkflowCodeException
- RandomAndSideEffectTest
- Order
- PausableDataSource
- WorkflowService
- WorkflowReplayer
- LeaseRenewer
- ShardContext
- .start
- WorkflowService.java
- TaskIdOrderTest
- 04 — Build phases
- Order
- RenewUnderLoadTest
- .placeOrder
- uuid
- JsonValuesTest.java
- .bootstrap
- RetryBackoffTest
- CLAUDE.md — agent context for this repo
- DweClient
- .stop
- TransferTask
- 05 — Testing strategy
- RenewNotBlockedByWriteTest
- Activity
- .main
- FakeServer
- LeaseRenewerTest
- ShardLivenessTest
- Design answers
- org.springframework.stereotype.Component
- TransferTaskRecoveryTest
- ManualClock
- ActivityConflictException.java
- ShardCountMismatchException

## God Nodes (most connected - your core abstractions)
1. `Event` - 71 edges
2. `HistoryStore` - 60 edges
3. `ShardContext` - 52 edges
4. `ShardManager` - 50 edges
5. `H` - 49 edges
6. `TimerProcessor` - 38 edges
7. `WorkflowService` - 37 edges
8. `WorkerLoopTest` - 34 edges
9. `EventType` - 33 edges
10. `RelinquishTest` - 32 edges

## Surprising Connections (you probably didn't know these)
- `Task C1: Transfer scan backstop` --references--> `MatchingService`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java
- `Task B4: Two servers end to end` --references--> `Phase2ExitTest`  [INFERRED]
  docs/superpowers/plans/2026-12-30-phase-3.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Done` --references--> `Phase2ExitTest`  [INFERRED]
  handsoff.md → dwe-examples/src/test/java/dev/dwe/examples/Phase2ExitTest.java
- `Checkpoint B: server` --references--> `WorkerLoopTest`  [INFERRED]
  docs/superpowers/plans/2026-12-29-phase-2.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java
- `ADR-025 — A server relinquishes a lost shard; it does not shut down` --references--> `MatchingService`  [INFERRED]
  docs/06-decisions.md → dwe-server/src/main/java/dev/dwe/server/matching/MatchingService.java

## Import Cycles
- None detected.

## Communities (98 total, 47 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (26): Event types, `timer_tasks`, Phase 1 — Single-shard core loop (1 week), 2026-12-30 — Phase 2, checkpoint C: the exit criteria with real processes, Claims ledger, Event, ActivityTaskCanceled, ActivityTaskCancelRequested (+18 more)

### Community 1 - "ShardFencingTest"
Cohesion: 0.28
Nodes (4): AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest, StartPath

### Community 2 - "duration"
Cohesion: 0.12
Nodes (3): GetHistoryResponse, DbTest, HealthEndpointTest

### Community 3 - "03 — Failure modes"
Cohesion: 0.14
Nodes (15): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth, 5. Poison workflow task (+7 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "ServiceTest"
Cohesion: 0.06
Nodes (19): 2026-12-30 — Phase 2, checkpoint B fixes: three bugs and the fencing audit, 2026-12-30 — Phase 2, checkpoint B: review findings fixed (ADR-021), PollWorkflowTaskResponse, RespondActivityTaskCompletedRequest, RespondActivityTaskFailedRequest, RespondWorkflowTaskFailedRequest, TaskToken, CompleteWorkflowExecution (+11 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 8 - "02 — Data model"
Cohesion: 0.13
Nodes (16): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+8 more)

### Community 9 - "javax.sql.DataSource"
Cohesion: 0.15
Nodes (3): ServerConfig, LeasePool, ConnectionSettingsTest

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
Cohesion: 0.10
Nodes (12): 1. Invariants — never violate these, 1. Non-determinism on replay, Phase 2 — Determinism and idempotency (1 week), ActivityStubFactory, WorkflowContext, Outcome, Effecting, EffectingImpl (+4 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "DweClient.java"
Cohesion: 0.21
Nodes (3): Downstream, InventoryActivitiesImpl, PaymentActivitiesImpl

### Community 17 - "with"
Cohesion: 0.08
Nodes (21): jobs, test, name, on, push, permissions, contents, if (+13 more)

### Community 24 - ".spawn"
Cohesion: 0.13
Nodes (6): 2026-12-29 — Phase 2, checkpoint A: SDK (replay rounds, non-determinism, wire shape), DeterministicExecutor, Coroutine, DestroyedCoroutineTest, Steps, DeterministicExecutorTest

### Community 26 - "org.springframework.http.ResponseEntity"
Cohesion: 0.11
Nodes (7): ErrorResponse, RespondWorkflowTaskCompletedRequest, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException, StaleTaskException, WorkflowApiTest

### Community 27 - "E2eHarness"
Cohesion: 0.07
Nodes (9): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Scenario, CountingDownstream, E2eHarness, Phase2ExitTest, PlaceOrderEndToEndTest, WorkerKillTest, PostgresContainerConfig (+1 more)

### Community 28 - "WorkflowReplayerTest"
Cohesion: 0.09
Nodes (15): WorkflowDefinition, NonDeterminismTest, WorkflowReplayerTest, Broken, BrokenImpl, Inventory, Order, OrderWorkflow (+7 more)

### Community 29 - "ShardManagerTest"
Cohesion: 0.11
Nodes (9): 2026-12-30 — Phase 3 checkpoint A: shards and leases inside one process, Failing tests, in the order they are written, ShardManagerTest, ShardRouterTest, Code area in focus, Done, Next step, Rules in force (+1 more)

### Community 30 - "Worker"
Cohesion: 0.15
Nodes (5): PollTaskRequest, ActivityFailure, ApplicationFailure, Worker, ActivityMethod

### Community 35 - "ActivityStubTest"
Cohesion: 0.25
Nodes (4): ActivityStubTest, Order, Payments, Receipt

### Community 36 - "TimerProcessor"
Cohesion: 0.17
Nodes (3): TimerProcessor, Entry, TimerProcessorTest

### Community 37 - "Command"
Cohesion: 0.07
Nodes (25): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Project defined, 2026-12-30 — Phase 2, checkpoint B: server (activity state machine, timers, task failure), Log, Phase 0 — Skeleton and schema (+17 more)

### Community 39 - "org.junit.jupiter.api.Test"
Cohesion: 0.07
Nodes (9): ADR-014 — Stable event codes and explicit JSON type names, CommandJsonTest, TypeReference<List<Command>>, EventJsonTest, TypeReference<List<Event>>, EventTypeCodesTest, Pinned, ShardBootstrapTest (+1 more)

### Community 40 - "ShardManager"
Cohesion: 0.13
Nodes (3): ADR-022 — Routing by FNV-1a, a fixed shard count, and fair share for one TTL, ShardManager, ShardRouter

### Community 41 - "SchemaMigrationTest"
Cohesion: 0.13
Nodes (4): SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 42 - ".apply"
Cohesion: 0.15
Nodes (6): ScheduleActivityTask, StartTimer, CommandApplier, ExecutionState, CommandApplierTest, Architecture at a glance

### Community 43 - "06 — Decision records"
Cohesion: 0.11
Nodes (27): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-007 — Workflow time from history, not wall clock (+19 more)

### Community 44 - ".acquire"
Cohesion: 0.27
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 46 - ".history"
Cohesion: 0.15
Nodes (10): ActivityTimeouts, ActivityTaskScheduled, RetryPolicy, Samples, JsonbReplayTest, Inner, Numeric, NumericImpl (+2 more)

### Community 50 - "Step"
Cohesion: 0.26
Nodes (3): ScenarioActivities, ScenarioActivitiesImpl, Step

### Community 51 - "Phase 3 Implementation Plan: sharding, leases, failover"
Cohesion: 0.09
Nodes (21): ADRs (each written before its code), Checkpoint B: two servers, routing and discovery, Checkpoint C: failover and the exit criteria, Checkpoint D (optional, only on your approval): Kafka task transfer, CLAUDE.md §1 impact, File structure, Findings that shape the plan, Global Constraints (+13 more)

### Community 55 - "MatchingService"
Cohesion: 0.25
Nodes (4): MatchingService, Key, Queue, MatchingServiceTest

### Community 59 - "ReplayRoundsTest"
Cohesion: 0.09
Nodes (13): ActivityOptions, Flipping, FlippingImpl, Steps, ReplayRoundsTest, ApplicationFailureImpl, Catcher, CatcherImpl (+5 more)

### Community 63 - "Order"
Cohesion: 0.18
Nodes (10): Broken, BrokenImpl, Order, OrderWorkflow, OrderWorkflowImpl, Payments, PaymentsImpl, Receipt (+2 more)

### Community 65 - "WorkflowService"
Cohesion: 0.06
Nodes (19): ActivityTransition, AppendRequest, Applied, HistoryStore, NewActivity, NewTimer, NewTransferTask, StateChange (+11 more)

### Community 66 - "WorkflowReplayer"
Cohesion: 0.16
Nodes (3): NonDeterminismException, WorkflowReplayer, Round

### Community 67 - "LeaseRenewer"
Cohesion: 0.22
Nodes (7): LeaseRenewer, LostLease, Reason, RENEW_REJECTED, SELF_FENCE, Renew, Tracked

### Community 68 - "ShardContext"
Cohesion: 0.12
Nodes (5): DatabaseException, StartResult, ShardContext, TaskIdAllocator, StartSql

### Community 70 - "WorkflowService.java"
Cohesion: 0.08
Nodes (3): HistoryConflictException, TimerGoneException, ShardNotOwnedException

### Community 72 - "04 — Build phases"
Cohesion: 0.11
Nodes (13): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days), 08 — Interview notes (+5 more)

### Community 73 - "Order"
Cohesion: 0.20
Nodes (5): InventoryActivities, Order, PaymentActivities, Receipt, Reservation

### Community 74 - "RenewUnderLoadTest"
Cohesion: 0.26
Nodes (7): Checkpoint A: shards and leases inside one process (no second server yet), Task A2: Dedicated lease pool and renewal loop with self-fence, Task A3: Shard routing and a multi-shard ShardManager, Task A4: Relinquish, per-shard matching and timers, Task A5: Renewal under load, and Phase 2 on four shards, RenewUnderLoadTest, Outcome

### Community 75 - ".placeOrder"
Cohesion: 0.22
Nodes (4): OrderResult, OrderWorkflow, OrderWorkflowImpl, WorkflowMethod

### Community 80 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.18
Nodes (10): 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent, 8. Current focus (+2 more)

### Community 83 - "TransferTask"
Cohesion: 0.24
Nodes (4): AppendResult, ChangeResult, TimerTask, TransferTask

### Community 85 - "05 — Testing strategy"
Cohesion: 0.22
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 91 - "ShardLivenessTest"
Cohesion: 0.29
Nodes (7): Liveness: why the in-process lock comes first, Starting a workflow, The conditional write, Why (a) takes a lock, ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, ShardLivenessTest

### Community 92 - "Design answers"
Cohesion: 0.29
Nodes (7): 1. How requests and polls reach the shard owner, 2. What a server does when it loses a shard, 3. SIGSTOP: idle versus mid-transaction, and how each is forced, 4. Renewal that writers cannot block, proved under load, 5. Kafka: value, cost, order, 6. The 500 ms p99 reload target, Design answers

## Knowledge Gaps
- **28 isolated node(s):** `RENEW_REJECTED`, `SELF_FENCE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+23 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 358 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **47 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ShardManager` connect `ShardManager` to `WorkflowService`, `duration`, `LeaseRenewer`, `ShardContext`, `TimerProcessor`, `WorkflowService.java`, `ServiceTest`, `.acquire`, `.bootstrap`, `.stop`, `ShardManagerTest`, `ShardManager.java`, `MatchingService`, `assertequals`, `org.springframework.http.ResponseEntity`, `org.springframework.stereotype.Component`, `TransferTaskRecoveryTest`, `RelinquishTest`?**
  _High betweenness centrality (0.035) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `RENEW_REJECTED`, `SELF_FENCE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _28 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06638714185883997 - nodes in this community are weakly interconnected._
- **Why does `MatchingService` connect `MatchingService` to `WorkflowService`, `duration`, `WorkflowService.java`, `ShardManager`, `06 — Decision records`, `.stop`, `Phase 3 Implementation Plan: sharding, leases, failover`, `ShardManagerTest`, `ShardManager.java`, `TransferTaskRecoveryTest`, `RelinquishTest`, `org.springframework.stereotype.Component`, `assertequals`?**
  _High betweenness centrality (0.034) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `HistoryStore` (e.g. with `.aFenceArrivingWhileAcquireIsUncommittedBlocksAndReadsTheNewRangeId()` and `.anAcquireAgainstALiveLeaseReturnsAtOnceWhileAWriteIsOpen()`) actually correct?**
  _`HistoryStore` has 6 INFERRED edges - model-reasoned connections that need verification._
- **Should `duration` be split into smaller, more focused modules?**
  _Cohesion score 0.1211840888066605 - nodes in this community are weakly interconnected._