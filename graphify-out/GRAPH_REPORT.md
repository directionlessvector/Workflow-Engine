# Graph Report - repo  (2026-12-29)

## Corpus Check
- 47 files · ~18,404 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 4 file(s) not represented in the graph (top: (none) 1, .jar 1, .properties 1)

## Summary
- 440 nodes · 750 edges · 24 communities (14 shown, 10 thin omitted)
- Extraction: 89% EXTRACTED · 11% INFERRED · 0% AMBIGUOUS · INFERRED: 84 edges (avg confidence: 0.9)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `7f45a693`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- Event
- Command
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
- TimeoutType

## God Nodes (most connected - your core abstractions)
1. `Event` - 71 edges
2. `EventType` - 33 edges
3. `Command` - 30 edges
4. `Event types` - 25 edges
5. `SchemaMigrationTest` - 20 edges
6. `03 — Failure modes` - 14 edges
7. `06 — Decision records` - 13 edges
8. `EventJsonTest` - 10 edges
9. `GoldenJsonTest` - 10 edges
10. `CLAUDE.md — agent context for this repo` - 10 edges

## Surprising Connections (you probably didn't know these)
- `8. Current focus` --references--> `Command`  [INFERRED]
  CLAUDE.md → dwe-common/src/main/java/dev/dwe/common/command/Command.java
- `Phase 0 — Skeleton and schema (2–3 days)` --references--> `Command`  [INFERRED]
  docs/04-phases.md → dwe-common/src/main/java/dev/dwe/common/command/Command.java
- `Phase 0 — Skeleton and schema` --references--> `Command`  [INFERRED]
  docs/07-progress.md → dwe-common/src/main/java/dev/dwe/common/command/Command.java
- `History size limits` --references--> `ContinueAsNewWorkflowExecution`  [INFERRED]
  docs/02-data-model.md → dwe-common/src/main/java/dev/dwe/common/command/Command.java
- `8. Current focus` --references--> `Event`  [INFERRED]
  CLAUDE.md → dwe-common/src/main/java/dev/dwe/common/event/Event.java

## Import Cycles
- None detected.

## Communities (24 total, 10 thin omitted)

### Community 0 - "Event"
Cohesion: 0.07
Nodes (26): Event types, Phase 1 — Single-shard core loop (1 week), Event, ActivityTaskCanceled, ActivityTaskCancelRequested, ActivityTaskCompleted, ActivityTaskFailed, ActivityTaskStarted (+18 more)

### Community 1 - "Command"
Cohesion: 0.08
Nodes (16): ActivityTimeouts, Command, CancelTimer, CompleteWorkflowExecution, FailWorkflowExecution, RecordMarker, RequestCancelActivityTask, ScheduleActivityTask (+8 more)

### Community 3 - "03 — Failure modes"
Cohesion: 0.06
Nodes (35): 03 — Failure modes, 10. Sticky cache failover, 11. Backpressure and the noisy neighbour, 12. Lost `sideEffect()` value, 1. Non-determinism on replay, 2. Duplicate activity side effect, 3. Split-brain shard ownership, 4. History growth (+27 more)

### Community 4 - "EventType"
Cohesion: 0.06
Nodes (25): EventType, ACTIVITY_TASK_CANCEL_REQUESTED, ACTIVITY_TASK_CANCELED, ACTIVITY_TASK_COMPLETED, ACTIVITY_TASK_FAILED, ACTIVITY_TASK_SCHEDULED, ACTIVITY_TASK_STARTED, ACTIVITY_TASK_TIMED_OUT (+17 more)

### Community 5 - "org.junit.jupiter.api.Test"
Cohesion: 0.12
Nodes (6): EventTypeCodesTest, Pinned, SchemaMigrationTest, Col, PartialIndexesEnforceTheirRules, SqlAction

### Community 6 - "Durable Workflow Engine (DWE)"
Cohesion: 0.06
Nodes (25): 05 — Testing strategy, Deterministic simulation harness, Layers, Load test, Replay-compatibility test, The invariants, The split-brain chaos test, What good looks like (+17 more)

### Community 7 - ".mapper"
Cohesion: 0.13
Nodes (3): EventJsonTest, TypeReference<List<Event>>, GoldenJsonTest

### Community 8 - "06 — Decision records"
Cohesion: 0.08
Nodes (25): 02 — Data model, `activity_state` — attempts and the idempotency key, Commands, `history_events` — the append-only log, History size limits, Retention, `shards` — lease and fencing, Tables (+17 more)

### Community 10 - "postgres"
Cohesion: 0.12
Nodes (16): POSTGRES_DB, POSTGRES_PASSWORD, POSTGRES_USER, interval, retries, test, timeout, environment (+8 more)

### Community 11 - "spring"
Cohesion: 0.13
Nodes (14): name, password, url, username, web, include, enabled, management (+6 more)

### Community 12 - "01 — Architecture"
Cohesion: 0.14
Nodes (13): 01 — Architecture, 1. The defining split, 2. Components, 3. The control loop in detail, 4. Shard ownership and fencing, 5. Sticky execution cache, 6. Timers, 7. Deployment topology (AWS) (+5 more)

### Community 13 - "CLAUDE.md — agent context for this repo"
Cohesion: 0.17
Nodes (11): 1. Invariants — never violate these, 2. graphify, 2a. graphify notes for this repo, 3. superpowers, 4. Module layout, 5. Conventions, 6. Where things live, 7. Working rules for the agent (+3 more)

### Community 14 - "V1__initial_schema.sql"
Cohesion: 0.27
Nodes (9): activity_state, history_events, ix_timer_fire, shards, timer_tasks, transfer_tasks, ux_exec_request, ux_exec_running (+1 more)

### Community 16 - "TimeoutType"
Cohesion: 0.50
Nodes (3): TimeoutType, SCHEDULE_TO_START, START_TO_CLOSE

## Knowledge Gaps
- **26 isolated node(s):** `SCHEDULE_TO_START`, `START_TO_CLOSE`, `WORKFLOW_EXECUTION_STARTED`, `WORKFLOW_EXECUTION_COMPLETED`, `WORKFLOW_EXECUTION_FAILED` (+21 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 201 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **10 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `Event` connect `Event` to `Command`, `SchemaMigrationTest.java`, `03 — Failure modes`, `EventType`, `org.junit.jupiter.api.Test`, `.mapper`, `CLAUDE.md — agent context for this repo`?**
  _High betweenness centrality (0.302) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Event` (e.g. with `8. Current focus` and `Phase 0 — Skeleton and schema (2–3 days)`) actually correct?**
  _`Event` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SCHEDULE_TO_START`, `START_TO_CLOSE`, `WORKFLOW_EXECUTION_STARTED` to the rest of the system?**
  _26 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Event` be split into smaller, more focused modules?**
  _Cohesion score 0.06988120195667366 - nodes in this community are weakly interconnected._
- **Why does `EventType` connect `EventType` to `Event`, `SchemaMigrationTest.java`, `org.junit.jupiter.api.Test`?**
  _High betweenness centrality (0.106) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `Command` (e.g. with `8. Current focus` and `Phase 0 — Skeleton and schema (2–3 days)`) actually correct?**
  _`Command` has 3 INFERRED edges - model-reasoned connections that need verification._
- **Should `Command` be split into smaller, more focused modules?**
  _Cohesion score 0.08325624421831637 - nodes in this community are weakly interconnected._