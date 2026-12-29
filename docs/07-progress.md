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
- [ ] Gradle multi-module skeleton
- [ ] Spring Boot server + health endpoint
- [ ] Flyway V1 with all tables and indexes
- [ ] Testcontainers Postgres in the test source set
- [ ] Sealed `Event` / `Command` hierarchies + serialization round-trip tests
- [ ] docker-compose for Postgres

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
