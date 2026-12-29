# Graph Report - repo  (2026-12-29)

## Corpus Check
- 105 files · ~37,678 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 857 nodes · 2200 edges · 50 communities (29 shown, 21 thin omitted)
- Extraction: 86% EXTRACTED · 14% INFERRED · 0% AMBIGUOUS · INFERRED: 318 edges (avg confidence: 0.88)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `1659ecf2`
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
- 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP
- ApiJsonTest
- 2. Components
- TaskIdAllocator
- TimeoutType

## God Nodes (most connected - your core abstractions)
1. `Event` - 72 edges
2. `ShardContext` - 36 edges
3. `EventType` - 33 edges
4. `Command` - 31 edges
5. `Event types` - 29 edges
6. `DbTest` - 26 edges
7. `HistoryStore` - 25 edges
8. `WorkflowApiTest` - 23 edges
9. `AppendEventsTest` - 20 edges
10. `SchemaMigrationTest` - 20 edges

## Surprising Connections (you probably didn't know these)
- `Claims ledger` --references--> `ShardFencingTest`  [INFERRED]
  docs/08-interview-notes.md → dwe-server/src/test/java/dev/dwe/server/history/ShardFencingTest.java
- `2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP` --references--> `ShardContext`  [INFERRED]
  docs/07-progress.md → dwe-server/src/main/java/dev/dwe/server/shard/ShardContext.java
- `2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP` --references--> `WorkflowApiTest`  [INFERRED]
  docs/07-progress.md → dwe-server/src/test/java/dev/dwe/server/api/WorkflowApiTest.java
- `2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP` --references--> `AppendEventsTest`  [INFERRED]
  docs/07-progress.md → dwe-server/src/test/java/dev/dwe/server/history/AppendEventsTest.java
- `2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP` --references--> `CommandApplierTest`  [INFERRED]
  docs/07-progress.md → dwe-server/src/test/java/dev/dwe/server/history/CommandApplierTest.java

## Import Cycles
- None detected.

## Communities (50 total, 21 thin omitted)

### Community 1 - "ShardFencingTest.java"
Cohesion: 0.09
Nodes (13): 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, StartWorkflowRequest, HistoryStore, StartResult, ShardContext, AutocommitStartPath, BrokenJoinStartPath, ShardFencingTest (+5 more)

### Community 2 - "WorkflowService.java"
Cohesion: 0.05
Nodes (8): GetHistoryResponse, PollWorkflowTaskResponse, DweJson, DatabaseException, AppendResult, CommandApplier, Applied, HistoryConflictException

### Community 3 - "03 — Failure modes"
Cohesion: 0.17
Nodes (12): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth, 5. Poison workflow task (+4 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "org.junit.jupiter.api.Test"
Cohesion: 0.15
Nodes (5): ADR-014 — Stable event codes and explicit JSON type names, EventTypeCodesTest, Pinned, ShardBootstrapTest, TaskIdAllocatorTest

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 7 - ".mapper"
Cohesion: 0.13
Nodes (5): CompleteWorkflowExecution, CommandJsonTest, TypeReference<List<Command>>, EventJsonTest, TypeReference<List<Event>>

### Community 8 - "02 — Data model"
Cohesion: 0.13
Nodes (14): 02 — Data model, `activity_state` — attempts and the idempotency key, `history_events` — the append-only log, Leases, Retention, `shards` — lease and fencing, Starting a workflow, Tables (+6 more)

### Community 9 - "HealthEndpointTest.java"
Cohesion: 0.10
Nodes (5): ServerConfig, DbTest, HealthEndpointTest, PostgresContainerConfig, ConnectionSettingsTest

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

### Community 24 - "ShardLeaseTest"
Cohesion: 0.17
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 25 - "Phase checklist"
Cohesion: 0.29
Nodes (7): Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 3 — Sharding, leases, fencing, Phase 4 — Chaos and deterministic simulation, Phase 5 — Scale, Phase 6 — AWS and write-up, Phase checklist

### Community 26 - "WorkflowApiTest.java"
Cohesion: 0.09
Nodes (10): ErrorResponse, PollTaskRequest, RespondActivityTaskCompletedRequest, RespondWorkflowTaskCompletedRequest, TaskToken, ApiExceptionHandler, InvalidCommandException, RequestIdConflictException (+2 more)

### Community 27 - "04 — Build phases"
Cohesion: 0.15
Nodes (13): 12. Lost `sideEffect()` value, 8. Workflow versioning, 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 2 — Determinism and idempotency (1 week), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week) (+5 more)

### Community 28 - "05 — Testing strategy"
Cohesion: 0.25
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 29 - "08 — Interview notes"
Cohesion: 0.25
Nodes (7): 08 — Interview notes, Claims ledger, One-liners worth having ready, Resume bullets, The 90-second pitch, What not to do, Whiteboard sequence

### Community 35 - ".append"
Cohesion: 0.11
Nodes (6): WorkflowTaskCompleted, WorkflowController, AppendRequest, NewTransferTask, WorkflowService, AppendEventsTest

### Community 36 - "ShardManager"
Cohesion: 0.10
Nodes (9): TransferTask, MatchingService, Key, Queue, ShardBootstrap, ShardManager, ShardStartup, TransferTaskRecoveryTest (+1 more)

### Community 37 - "Command"
Cohesion: 0.13
Nodes (12): The threads they will pull, and the answers, ActivityTimeouts, Command, CancelTimer, RecordMarker, RequestCancelActivityTask, ScheduleActivityTask, StartTimer (+4 more)

### Community 38 - ".allEvents"
Cohesion: 0.18
Nodes (19): Event types, Phase 1 — Single-shard core loop (1 week), FailWorkflowExecution, ActivityTaskCanceled, ActivityTaskCancelRequested, ActivityTaskFailed, TimerCanceled, TimerFired (+11 more)

### Community 40 - "com.fasterxml.jackson.databind.JsonNode"
Cohesion: 0.16
Nodes (9): Commands, History size limits, ADR-012 — The server assigns the next run id on ContinueAsNew, PollActivityTaskResponse, ContinueAsNewWorkflowExecution, ActivityTaskCompleted, WorkflowExecutionContinuedAsNew, WorkflowExecutionSignaled (+1 more)

### Community 43 - "06 — Decision records"
Cohesion: 0.15
Nodes (13): 06 — Decision records, ADR-001 — Replay-based durability over step-table checkpointing, ADR-002 — Postgres as source of truth, Kafka for transport only, ADR-003 — Transactional outbox, not dual write, ADR-004 — Fencing tokens over distributed locks, ADR-005 — Stable idempotency keys excluding attempt number, ADR-006 — Workflow task failures retry forever; activity failures do not, ADR-007 — Workflow time from history, not wall clock (+5 more)

### Community 45 - "2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP"
Cohesion: 0.24
Nodes (11): `transfer_tasks` — the outbox, ADR-016 — Transfer task lifecycle: delete at Started, reload at startup, 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP, 2026-12-29 — Project defined (+3 more)

### Community 47 - "2. Components"
Cohesion: 0.33
Nodes (6): 2. Components, Frontend API (stateless), History service (sharded, stateful), Matching service, Timer processor, Worker (SDK + user code)

### Community 49 - "TimeoutType"
Cohesion: 0.40
Nodes (4): ActivityTaskTimedOut, TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 247 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **21 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `ShardFencingTest.java`, `WorkflowService.java`, `.append`, `EventType`, `Command`, `.allEvents`, `org.junit.jupiter.api.Test`, `com.fasterxml.jackson.databind.JsonNode`, `.mapper`, `GoldenJsonTest.java`, `2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP`, `CLAUDE.md — agent context for this repo`, `TimeoutType`, `Phase checklist`, `04 — Build phases`?**
  _High betweenness centrality (0.143) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `Event` (e.g. with `8. Current focus` and `Phase 0 — Skeleton and schema (2–3 days)`) actually correct?**
  _`Event` has 4 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.07692307692307693 - nodes in this community are weakly interconnected._
- **Why does `EventType` connect `EventType` to `Event`, `ShardFencingTest.java`, `WorkflowService.java`, `org.junit.jupiter.api.Test`?**
  _High betweenness centrality (0.054) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `ShardContext` (e.g. with `2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start` and `2026-12-29 — Phase 1, checkpoint 2: write path, matching, server loop over HTTP`) actually correct?**
  _`ShardContext` has 2 INFERRED edges - model-reasoned connections that need verification._
- **Should `ShardFencingTest.java` be split into smaller, more focused modules?**
  _Cohesion score 0.08630952380952381 - nodes in this community are weakly interconnected._