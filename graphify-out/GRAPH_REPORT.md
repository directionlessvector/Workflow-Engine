# Graph Report - repo  (2026-12-29)

## Corpus Check
- 142 files · ~47,536 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 1175 nodes · 3321 edges · 62 communities (36 shown, 26 thin omitted)
- Extraction: 84% EXTRACTED · 16% INFERRED · 0% AMBIGUOUS · INFERRED: 522 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `89d3434c`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest.java
- WorkflowService.java
- 03 — Failure modes
- EventType
- org.junit.jupiter.api.Test
- Durable Workflow Engine (DWE)
- .mapper
- 02 — Data model
- HealthEndpointTest.java
- postgres
- spring
- 01 — Architecture
- CLAUDE.md — agent context for this repo
- V1__initial_schema.sql
- DweServerApplication.java
- PausableDataSource
- ShardLeaseTest
- Phase checklist
- WorkflowApiTest.java
- 04 — Build phases
- 05 — Testing strategy
- 08 — Interview notes
- AlreadyRunningException
- FencedException
- LeaseBusyException
- RangeExhaustedException
- .append
- ShardManager
- Command
- .allEvents
- GoldenJsonTest.java
- com.fasterxml.jackson.databind.JsonNode
- SchemaMigrationTest
- .apply
- 06 — Decision records
- PartialIndexesEnforceTheirRules
- WorkflowReplayerTest
- ApiJsonTest
- 2. Components
- TaskIdAllocator
- WorkerLoopTest
- E2eHarness
- DweClient
- WorkerMain.java
- WorkerKillTest
- CompleteWorkflowExecution
- InventoryActivitiesImpl
- MarkerRecorded
- DweApiException
- DestroyedError
- WorkflowCodeException

## God Nodes (most connected - your core abstractions)
1. `Event` - 71 edges
2. `EventType` - 33 edges
3. `Command` - 30 edges
4. `HistoryStore` - 29 edges
5. `Event types` - 29 edges
6. `ShardContext` - 27 edges
7. `DbTest` - 26 edges
8. `DweClient` - 24 edges
9. `WorkflowReplayerTest` - 24 edges
10. `WorkerLoopTest` - 24 edges

## Surprising Connections (you probably didn't know these)
- `Liveness: why the in-process lock comes first` --references--> `ShardLivenessTest`  [INFERRED]
  docs/02-data-model.md → dwe-server/src/test/java/dev/dwe/server/history/ShardLivenessTest.java
- `History size limits` --references--> `ContinueAsNewWorkflowExecution`  [INFERRED]
  docs/02-data-model.md → dwe-common/src/main/java/dev/dwe/common/command/Command.java
- `Phase 2 — Determinism and idempotency` --references--> `MarkerRecorded`  [INFERRED]
  docs/07-progress.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Phase 1 — Single-shard core loop (1 week)` --references--> `WorkerKillTest`  [INFERRED]
  docs/04-phases.md → dwe-examples/src/test/java/dev/dwe/examples/WorkerKillTest.java
- `2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits` --references--> `WorkerLoopTest`  [INFERRED]
  docs/07-progress.md → dwe-sdk/src/test/java/dev/dwe/sdk/worker/WorkerLoopTest.java

## Import Cycles
- None detected.

## Communities (62 total, 26 thin omitted)

### Community 1 - "ShardFencingTest.java"
Cohesion: 0.05
Nodes (25): ADR-013 — Fence by share-locking the shard row; split acquire from renew; range-prefixed task ids, 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, 2026-12-29 — Phase 1: liveness fix, in-process lock before the fence, 2026-12-29 — Project defined, Log (+17 more)

### Community 2 - "WorkflowService.java"
Cohesion: 0.05
Nodes (9): GetHistoryResponse, PollWorkflowTaskResponse, DweJson, ActivityOptions, WorkflowReplayer, Workflow, WorkflowMethod, DbTest (+1 more)

### Community 3 - "03 — Failure modes"
Cohesion: 0.17
Nodes (12): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth, 5. Poison workflow task (+4 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "org.junit.jupiter.api.Test"
Cohesion: 0.14
Nodes (5): ADR-014 — Stable event codes and explicit JSON type names, EventTypeCodesTest, Pinned, ShardBootstrapTest, TaskIdAllocatorTest

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.18
Nodes (11): Architecture at a glance, Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status (+3 more)

### Community 7 - ".mapper"
Cohesion: 0.23
Nodes (3): WorkflowExecutionStarted, EventJsonTest, TypeReference<List<Event>>

### Community 8 - "02 — Data model"
Cohesion: 0.11
Nodes (17): 02 — Data model, `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, History size limits, Leases, Liveness: why the in-process lock comes first, Retention, `shards` — lease and fencing (+9 more)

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
Cohesion: 0.17
Nodes (11): 1. Invariants — never violate these, 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent (+3 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "PausableDataSource"
Cohesion: 0.07
Nodes (3): HealthEndpointTest, PausableDataSource, Pause

### Community 24 - "ShardLeaseTest"
Cohesion: 0.17
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 25 - "Phase checklist"
Cohesion: 0.25
Nodes (8): Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 2 — Determinism and idempotency, Phase 3 — Sharding, leases, fencing, Phase 4 — Chaos and deterministic simulation, Phase 5 — Scale, Phase 6 — AWS and write-up, Phase checklist

### Community 26 - "WorkflowApiTest.java"
Cohesion: 0.08
Nodes (9): ErrorResponse, PollTaskRequest, RespondActivityTaskCompletedRequest, RespondWorkflowTaskCompletedRequest, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException, StaleTaskException (+1 more)

### Community 27 - "04 — Build phases"
Cohesion: 0.25
Nodes (7): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days)

### Community 28 - "05 — Testing strategy"
Cohesion: 0.25
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 29 - "08 — Interview notes"
Cohesion: 0.29
Nodes (6): 08 — Interview notes, One-liners worth having ready, Resume bullets, The 90-second pitch, What not to do, Whiteboard sequence

### Community 35 - ".append"
Cohesion: 0.10
Nodes (11): 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, TaskToken, WorkflowTaskCompleted, WorkflowTaskStarted, WorkflowController, AppendRequest, ExecutionState (+3 more)

### Community 36 - "ShardManager"
Cohesion: 0.11
Nodes (8): MatchingService, Key, Queue, ShardBootstrap, ShardManager, ShardStartup, TransferTaskRecoveryTest, MatchingServiceTest

### Community 37 - "Command"
Cohesion: 0.16
Nodes (9): Commands, ADR-012 — The server assigns the next run id on ContinueAsNew, Command, CancelTimer, ContinueAsNewWorkflowExecution, RecordMarker, RequestCancelActivityTask, StartTimer (+1 more)

### Community 38 - ".allEvents"
Cohesion: 0.12
Nodes (25): Event types, Phase 1 — Single-shard core loop (1 week), FailWorkflowExecution, ActivityTaskCanceled, ActivityTaskCancelRequested, ActivityTaskCompleted, ActivityTaskFailed, ActivityTaskStarted (+17 more)

### Community 40 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.19
Nodes (7): ActivityTimeouts, PollActivityTaskResponse, ScheduleActivityTask, ActivityTaskScheduled, Payloads, RetryPolicy, Samples

### Community 42 - ".apply"
Cohesion: 0.29
Nodes (3): CommandApplier, Applied, CommandApplierTest

### Community 43 - "06 — Decision records"
Cohesion: 0.14
Nodes (14): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-007 — Workflow time from history, not wall clock (+6 more)

### Community 45 - "WorkflowReplayerTest"
Cohesion: 0.06
Nodes (22): ActivityStubFactory, DeterministicExecutor, Coroutine, WorkflowContext, WorkflowDefinition, ActivityStubTest, Order, Payments (+14 more)

### Community 47 - "2. Components"
Cohesion: 0.33
Nodes (6): 2. Components, Frontend API (stateless), History service (sharded, stateful), Matching service, Timer processor, Worker (SDK + user code)

### Community 49 - "WorkerLoopTest"
Cohesion: 0.10
Nodes (13): WorkerMain, Worker, ActivityMethod, WorkerOptions, FakeServer, Reply, WorkerLoopTest, Order (+5 more)

### Community 50 - "E2eHarness"
Cohesion: 0.17
Nodes (3): Order, CountingDownstream, E2eHarness

### Community 52 - "WorkerMain.java"
Cohesion: 0.15
Nodes (6): OrderResult, OrderWorkflow, OrderWorkflowImpl, PaymentActivities, PaymentActivitiesImpl, Receipt

### Community 54 - "WorkerKillTest"
Cohesion: 0.22
Nodes (4): 2026-12-29 — Phase 1, checkpoint 3: SDK, placeOrder, and the two end-to-end exits, Claims ledger, PlaceOrderEndToEndTest, WorkerKillTest

### Community 55 - "CompleteWorkflowExecution"
Cohesion: 0.20
Nodes (3): CompleteWorkflowExecution, CommandJsonTest, TypeReference<List<Command>>

### Community 56 - "InventoryActivitiesImpl"
Cohesion: 0.24
Nodes (3): InventoryActivities, InventoryActivitiesImpl, Reservation

### Community 58 - "MarkerRecorded"
Cohesion: 0.33
Nodes (6): 12. Lost `sideEffect()` value, 8. Workflow versioning, Phase 2 — Determinism and idempotency (1 week), ADR-011 — Versioning strategy deferred, not designed away, The threads they will pull, and the answers, MarkerRecorded

## Knowledge Gaps
- **26 isolated node(s):** `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED`, `ACTIVITY_TASK_FAILED`, `ACTIVITY_TASK_SCHEDULED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 276 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **26 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `ShardFencingTest.java`, `WorkflowService.java`, `.append`, `EventType`, `Command`, `.allEvents`, `.mapper`, `com.fasterxml.jackson.databind.JsonNode`, `org.junit.jupiter.api.Test`, `GoldenJsonTest.java`, `Phase checklist`, `MarkerRecorded`, `04 — Build phases`?**
  _High betweenness centrality (0.086) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `Phase 0 — Skeleton and schema (2–3 days)` and `2026-12-29 — Phase 0: skeleton and schema`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07692307692307693 - nodes in this community are weakly interconnected._
- **Why does `EventType` connect `EventType` to `Event`, `ShardFencingTest.java`, `WorkflowService.java`, `org.junit.jupiter.api.Test`?**
  _High betweenness centrality (0.039) - this node is a cross-community bridge._
- **Should `ShardFencingTest.java` be split into smaller, more focused modules?**
  _Cohesion score 0.050597460791635546 - nodes in this community are weakly interconnected._
- **Why does `Durable Workflow Engine (DWE)` connect `Durable Workflow Engine (DWE)` to `README.md`?**
  _High betweenness centrality (0.038) - this node is a cross-community bridge._