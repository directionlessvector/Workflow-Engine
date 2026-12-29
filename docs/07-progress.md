# 07 — Progress log

The project's working memory. One entry per session that changed anything. Newest
first.

**Entry template — copy this:**

```
## YYYY-MM-DD — <short title>

Built:
- …

Measured:
- …            (numbers only if a run actually produced them)

Broken / in flight:
- …

Next:
- …
```

Rules:
- A number appears here only if a real run produced it.
- "Broken / in flight" is mandatory. An entry with nothing in it is usually a lie, and
  future-you will lose an hour rediscovering what present-you knew.
- If a session produced a design decision, add the ADR to `06-decisions.md` and link it
  here rather than re-explaining it.

---

## Phase checklist

### Phase 0 — Skeleton and schema
- [x] Gradle multi-module skeleton
- [x] Spring Boot server + health endpoint
- [x] Flyway V1 with all tables and indexes
- [x] Testcontainers Postgres in the test source set
- [x] Sealed `Event` / `Command` hierarchies + serialization round-trip tests
- [x] docker-compose for Postgres

### Phase 1 — Single-shard core loop
- [ ] `StartWorkflow` with atomic first append
- [ ] In-process matching with long-poll
- [ ] Deterministic single-threaded executor
- [ ] Replay engine resolving completed activities from history
- [ ] Command validation against history
- [ ] Activity worker: poll, execute, report
- [ ] Conditional write on `next_event_id`
- [ ] `placeOrder` demo workflow
- [ ] **Exit: worker killed between activities, workflow still completes, `charge` ran once**

### Phase 2 — Determinism and idempotency
- [ ] `Workflow.now/randomUUID/newRandom/sleep`
- [ ] Timer processor with timing wheel
- [ ] Activity retry policies + timeout timers
- [ ] Stable idempotency key threaded to activities
- [ ] Non-determinism detection fails the task, not the history
- [ ] Workflow-task-failure semantics (infinite retry)
- [ ] `MarkerRecorded` + `Workflow.sideEffect`
- [ ] **Exit: non-deterministic workflow detected, history still valid**
- [ ] **Exit: all retries of one activity share one idempotency key**

### Phase 3 — Sharding, leases, fencing
- [ ] Frontend shard routing
- [ ] Lease acquire/renew with `range_id`
- [ ] Every write conditional on `range_id`
- [ ] Stale-owner self-shutdown
- [ ] Shard reload: timer wheel + transfer ack level
- [ ] Kafka task transfer keyed by shard
- [ ] **Exit: split-brain test, stale write rejected, logs captured**
- [ ] **Exit: shard reload p99 measured**

### Phase 4 — Chaos and deterministic simulation
- [ ] `dwe-sim` harness with seeded clock/scheduler/RNG
- [ ] Fault injection set (7 kinds)
- [ ] Invariants I1–I7 asserted
- [ ] Counting mock downstream keyed by idempotency key
- [ ] Seed-reproducible failure output
- [ ] Replay-compatibility fixtures in CI
- [ ] **Exit: 10k workflows, random kills, 0 violations**

### Phase 5 — Scale
- [ ] Sticky cache + sticky task queues
- [ ] Sticky timeout curve plotted
- [ ] `ContinueAsNew` + history size limits
- [ ] S3 payload offload
- [ ] Rate limiting / admission control
- [ ] Full metric set exported
- [ ] **Exit: backpressure demonstrated at 2x saturation with 0 errors**

### Phase 6 — AWS and write-up
- [ ] Terraform: VPC, RDS, MSK, ECS, ALB, S3
- [ ] Grafana dashboard, 6 core metrics
- [ ] Load test results committed
- [ ] README with diagram + real numbers
- [ ] Demo GIF of split-brain + chaos passing

---

## Log

## 2026-12-29 — Phase 0: skeleton and schema

Built:
- Gradle 8.14.3 multi-module build (`dwe-common`, `dwe-server`, `dwe-sdk`, `dwe-examples`), wrapper pinned
  with the distribution checksum. Java 21 toolchain; Spring Boot 3.5.16 used as a BOM.
- `dwe-server`: Spring Boot app, actuator `/actuator/health`, Flyway V1 with all six tables and the
  three non-PK indexes from `02-data-model.md`, including both partial unique indexes.
- `dwe-common`: sealed `Event` (24 records) and `Command` (8 records), Jackson with explicit type
  names, `EventType` with an explicit SMALLINT code per event, payloads as `JsonNode`.
- `docker-compose.yml` for Postgres 16. Testcontainers Postgres in the server test source set.
- Tests, all written first and watched fail for the right reason: schema read back from
  `information_schema` and `pg_indexes` (not from the migration file); the partial indexes exercised by
  real inserts; Jackson round trips for every event and command; pinned event codes and JSON names;
  golden JSON fixtures for 6 events and 2 commands.
- Doc changes made this session: ADR-012 (server assigns the next run id on ContinueAsNew);
  `ContinueAsNewWorkflowExecution(input)` in `02-data-model.md`; `CLAUDE.md` §8 corrected so the
  happy path is Phase 1. First `graphify update .` run (440 nodes, 24 communities).

Measured:
- `./gradlew clean test`: 83 tests, 0 failures, 0 skipped (67 in dwe-common, 16 in dwe-server).
- Mutation checks on the schema tests: adding a foreign key, removing `WHERE state = 0`, and removing
  `WHERE start_request_id IS NOT NULL` each make the intended tests fail.
- Compose Postgres + `bootRun`: `/actuator/health` returned `{"status":"UP"}`; the live database had
  every table and index.

Broken / in flight:
- Nothing is committed yet.
- Event field shapes are not documented in `02-data-model.md`, which lists event names only. The
  records in `Event.java` are the only source. Stable event codes and explicit JSON type names have no
  ADR yet.
- `RetryPolicy.maximumAttempts` has no defined "unlimited" value. Decide in Phase 2, with the retry code.
- Jackson is strict about unknown properties, so adding a field to a stored event type will break old
  readers. Revisit with the replay-compatibility fixtures in Phase 4.
- A bare `List<Event>` serializes without `type` ids (erased element type); use `writerFor`. Noted
  in `DweJson`. Events are stored one per row, so this does not affect history.
- `ux_exec_request`'s `WHERE ... IS NOT NULL` does not change behaviour in Postgres (NULLs are
  already distinct in unique indexes); only the catalog test pins it.
- No rows are inserted into `shards`. Who creates them is a Phase 3 question.
- Server tests print a JDK "Sharing is only supported for boot loader classes" warning (test-JVM agent).

Next:
- Phase 1, starting from its exit criteria as failing tests. Do not start before reviewing this.

## 2026-12-29 — Project defined

Built:
- Nothing yet. Documentation set created: architecture, data model, failure modes,
  phases, testing strategy, decision records.

Decided:
- ADR-001 through ADR-011 recorded in `06-decisions.md`.
- Scope fixed: single region, no child workflows, no static determinism analysis.
  Chaos suite prioritised over feature breadth.

Next:
- Phase 0: Gradle skeleton, Flyway V1, sealed event/command types.
