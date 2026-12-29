# Graph Report - repo  (2026-12-29)

## Corpus Check
- 80 files · ~29,757 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 626 nodes · 1273 edges · 35 communities (20 shown, 15 thin omitted)
- Extraction: 88% EXTRACTED · 12% INFERRED · 0% AMBIGUOUS · INFERRED: 153 edges (avg confidence: 0.89)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `5ae42185`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- ShardFencingTest.java
- SchemaMigrationTest.java
- 03 — Failure modes
- EventType
- org.junit.jupiter.api.Test
- Durable Workflow Engine (DWE)
- .mapper
- 06 — Decision records
- HealthEndpointTest.java
- postgres
- spring
- 01 — Architecture
- CLAUDE.md — agent context for this repo
- V1__initial_schema.sql
- DweServerApplication.java
- PausableDataSource
- ShardLeaseTest
- 07 — Progress log
- dev.dwe.common.event.Event
- 04 — Build phases
- 05 — Testing strategy
- 08 — Interview notes
- AlreadyRunningException
- FencedException
- LeaseBusyException
- RangeExhaustedException

## God Nodes (most connected - your core abstractions)
1. `Event` - 72 edges
2. `EventType` - 33 edges
3. `Command` - 31 edges
4. `Event types` - 29 edges
5. `ShardContext` - 23 edges
6. `StartWorkflowRequest` - 20 edges
7. `SchemaMigrationTest` - 20 edges
8. `ShardFencingTest` - 16 edges
9. `06 — Decision records` - 16 edges
10. `DbTest` - 15 edges

## Surprising Connections (you probably didn't know these)
- `8. Workflow versioning` --references--> `MarkerRecorded`  [INFERRED]
  docs/03-failure-modes.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `12. Lost `sideEffect()` value` --references--> `MarkerRecorded`  [INFERRED]
  docs/03-failure-modes.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Phase 2 — Determinism and idempotency (1 week)` --references--> `MarkerRecorded`  [INFERRED]
  docs/04-phases.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `ADR-011 — Versioning strategy deferred, not designed away` --references--> `MarkerRecorded`  [INFERRED]
  docs/06-decisions.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java
- `Phase 2 — Determinism and idempotency` --references--> `MarkerRecorded`  [INFERRED]
  docs/07-progress.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java

## Import Cycles
- None detected.

## Communities (35 total, 15 thin omitted)

### Community 0 - "Event"
Cohesion: 0.05
Nodes (39): Event types, Phase 1 — Single-shard core loop (1 week), 2026-12-29 — Docs: start path, shard lock, timings, phase gaps, ActivityTimeouts, PollActivityTaskResponse, RespondActivityTaskCompletedRequest, ScheduleActivityTask, Event (+31 more)

### Community 1 - "ShardFencingTest.java"
Cohesion: 0.07
Nodes (12): 2026-12-29 — Phase 1, checkpoint 1: wire DTOs, shard leases, fenced start, StartWorkflowRequest, DatabaseException, HistoryStore, StartResult, ShardBootstrap, ShardContext, AutocommitStartPath (+4 more)

### Community 3 - "03 — Failure modes"
Cohesion: 0.14
Nodes (14): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+6 more)

### Community 4 - "EventType"
Cohesion: 0.07
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "org.junit.jupiter.api.Test"
Cohesion: 0.06
Nodes (13): ADR-014 — Stable event codes and explicit JSON type names, PollTaskRequest, StartWorkflowResponse, ApiJsonTest, EventTypeCodesTest, Pinned, TaskIdAllocator, SchemaMigrationTest (+5 more)

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.20
Nodes (10): Docs, Durable Workflow Engine (DWE), Headline results, Layout, Non-goals, Running locally, Status, The core idea (+2 more)

### Community 7 - ".mapper"
Cohesion: 0.07
Nodes (14): The threads they will pull, and the answers, Command, CancelTimer, CompleteWorkflowExecution, FailWorkflowExecution, RecordMarker, RequestCancelActivityTask, StartTimer (+6 more)

### Community 8 - "06 — Decision records"
Cohesion: 0.06
Nodes (33): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Leases, Retention, `shards` — lease and fencing (+25 more)

### Community 9 - "HealthEndpointTest.java"
Cohesion: 0.13
Nodes (4): DbTest, HealthEndpointTest, PostgresContainerConfig, ConnectionSettingsTest

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.12
Nodes (16): name, hikari, password, url, username, web, include, enabled (+8 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.14
Nodes (13): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS) (+5 more)

### Community 13 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.17
Nodes (11): 1. Invariants — never violate these, 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent (+3 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 24 - "ShardLeaseTest"
Cohesion: 0.24
Nodes (3): ShardLease, ShardLeaseRepository, ShardLeaseTest

### Community 25 - "07 — Progress log"
Cohesion: 0.14
Nodes (13): 07 — Progress log, 2026-12-29 — Docs: fencing redesign before Phase 1, 2026-12-29 — Phase 0: skeleton and schema, 2026-12-29 — Project defined, Log, Phase 0 — Skeleton and schema, Phase 1 — Single-shard core loop, Phase 2 — Determinism and idempotency (+5 more)

### Community 26 - "dev.dwe.common.event.Event"
Cohesion: 0.24
Nodes (4): GetHistoryResponse, PollWorkflowTaskResponse, RespondWorkflowTaskCompletedRequest, TaskToken

### Community 27 - "04 — Build phases"
Cohesion: 0.25
Nodes (8): 04 — Build phases, Cut list, Phase 0 — Skeleton and schema (2–3 days), Phase 2 — Determinism and idempotency (1 week), Phase 3 — Sharding, leases, fencing (1 week), Phase 4 — Chaos and deterministic simulation (1 week), Phase 5 — Scale (4–5 days), Phase 6 — AWS and the write-up (4–5 days)

### Community 28 - "05 — Testing strategy"
Cohesion: 0.25
Nodes (8): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like

### Community 29 - "08 — Interview notes"
Cohesion: 0.29
Nodes (7): 08 — Interview notes, Claims ledger, One-liners worth having ready, Resume bullets, The 90-second pitch, What not to do, Whiteboard sequence

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED`, `ACTIVITY_TASK_CANCELED`, `ACTIVITY_TASK_COMPLETED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 232 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **15 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `ShardFencingTest.java`, `SchemaMigrationTest.java`, `EventType`, `org.junit.jupiter.api.Test`, `.mapper`, `CLAUDE.md — agent context for this repo`, `07 — Progress log`, `04 — Build phases`?**
  _High betweenness centrality (0.196) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `Event` (e.g. with `8. Current focus` and `Phase 0 — Skeleton and schema (2–3 days)`) actually correct?**
  _`Event` has 4 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `ACTIVITY_TASK_CANCEL_REQUESTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.05348101265822785 - nodes in this community are weakly interconnected._
- **Why does `EventType` connect `EventType` to `Event`, `ShardFencingTest.java`, `SchemaMigrationTest.java`, `org.junit.jupiter.api.Test`?**
  _High betweenness centrality (0.074) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `Command` (e.g. with `8. Current focus` and `Phase 0 — Skeleton and schema (2–3 days)`) actually correct?**
  _`Command` has 4 INFERRED edges - model-reasoned connections that need verification._
- **Should `ShardFencingTest.java` be split into smaller, more focused modules?**
  _Cohesion score 0.0710868079289132 - nodes in this community are weakly interconnected._