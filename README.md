# Durable Workflow Engine (DWE)

A from-scratch durable execution engine in Java — a minimal, honest Temporal.

It runs multi-step business processes so they finish correctly even when servers crash,
restart, or time out halfway through.

**Stack:** Java 21 · Spring Boot 3 · PostgreSQL · Kafka · AWS (ECS, MSK, RDS, S3) · Terraform

---

## The problem

Write a multi-step process the obvious way and it is not crash-safe:

```java
void placeOrder(Order o) {
    paymentService.charge(o);       // step 1
    inventoryService.reserve(o);    // step 2  <-- process dies here
    shippingService.create(o);      // step 3
    emailService.send(o);           // step 4
}
```

The customer is charged and nothing else happens. On restart the process has no idea
where it was. Teams patch this with status columns, cron sweepers, and retry logic
smeared across every service. It is the single most common source of
"charged but not shipped" bugs.

DWE solves it once, for every process.

---

## The core idea

Workflow code is a **pure function of its event history**.

| | Workflow code | Activity code |
|---|---|---|
| Purpose | Orchestration / control flow | Side effects (HTTP, DB, payments) |
| Determinism | Required | Not required |
| On recovery | **Replayed** from history | **Retried**, never replayed |
| May do I/O | No | Yes |

When a worker picks up a workflow, it replays the recorded history from the top. Every
completed step returns its stored result instead of running again, so execution
fast-forwards to the exact point it crashed at and continues. To the user's code, the
crash never happened.

---

## Architecture at a glance

```
            ┌──────────────┐        ┌──────────────┐        ┌──────────────┐
  client ──▶│ Frontend API │───────▶│History shard │───────▶│  Matching    │
            └──────────────┘        │ append-only  │        │ task queues  │
                                    │     log      │        └──────┬───────┘
                                    └──────▲───────┘               │
                                           │  commands             │ task
                                           │                       ▼
                                    ┌──────┴────────────────────────────┐
                                    │   Worker (SDK + user code)        │
                                    │   replays history, emits commands │
                                    └───────────────────────────────────┘
```

The server never decides what step comes next. It only knows the history. The worker
replays, and whatever the code does next it reports back as **commands**
(`ScheduleActivityTask`, `StartTimer`, `CompleteWorkflowExecution`). The server validates
those commands against history and appends them as events.

Two invariants carry the whole design:

1. **The history append and the outbound task row are written in one transaction.**
   A separate processor moves the row to the task queue. The task is never lost; at
   worst it is delivered twice.
2. **Every history write is conditional on two values** — `range_id` (the shard lease's
   fencing token) and `next_event_id` (optimistic concurrency on the log). Two writers
   can never both win.

---

## Status

| Phase | Name | State |
|---|---|---|
| 0 | Skeleton + schema | not started |
| 1 | Single-shard core loop | not started |
| 2 | Determinism + idempotency | not started |
| 3 | Sharding, leases, fencing | not started |
| 4 | Chaos + deterministic simulation | not started |
| 5 | Scale: sticky cache, continueAsNew, backpressure | not started |
| 6 | AWS deploy + load results | not started |

See [docs/04-phases.md](docs/04-phases.md) for exit criteria and
[docs/07-progress.md](docs/07-progress.md) for the running log.

---

## Headline results

> Fill these in from real runs. Empty numbers are worse than no numbers.

- Workflows started/sec: `TBD`
- Activities executed/sec: `TBD`
- p99 schedule-to-start latency at saturation: `TBD`
- Chaos run: `TBD` workflows, `TBD` induced kills, 0 duplicate effects, 0 lost workflows
- Replay cost: `TBD` ms per 1k history events
- Shard failover recovery: `TBD` ms p99

---

## Docs

| Doc | What's in it |
|---|---|
| [01-architecture.md](docs/01-architecture.md) | Components, control loop, leases, timers, sticky cache |
| [02-data-model.md](docs/02-data-model.md) | Postgres schema, event types, commands, conditional writes |
| [03-failure-modes.md](docs/03-failure-modes.md) | Every way this breaks and what it costs to fix |
| [04-phases.md](docs/04-phases.md) | Build order with exit criteria |
| [05-testing.md](docs/05-testing.md) | Invariants, replay fixtures, chaos, load |
| [06-decisions.md](docs/06-decisions.md) | ADRs: what was chosen and what was given up |
| [07-progress.md](docs/07-progress.md) | Running build log |
| [08-interview-notes.md](docs/08-interview-notes.md) | Pitch, Q&A drills, resume bullets |

---

## Layout

```
dwe-common/     event + command types, serialization
dwe-server/     frontend, history, matching, timer + transfer processors
dwe-sdk/        worker, deterministic executor, Workflow/Activity APIs
dwe-sim/        deterministic simulation harness (seeded failure injection)
dwe-examples/   order-fulfilment demo workflows
dwe-loadtest/   k6 / Gatling scripts
infra/          Terraform
graphify-out/   knowledge graph (generated; rebuilt whole, large diffs expected)
docs/           numbered reference docs + superpowers/plans/ for per-task plans
```

### Tooling

Code navigation goes through graphify before grep — see
`CLAUDE.md` §2 for the query set used in this repo. The superpowers plugin supplies
the development workflow (TDD, brainstorming, subagent code review); its plans land
in `docs/superpowers/plans/` and the durable outcome of each plan is logged in
`docs/07-progress.md`.

## Running locally

```bash
docker compose up -d postgres kafka       # deps
./gradlew :dwe-server:bootRun             # server on :8080
./gradlew :dwe-examples:bootRun           # worker polling the default task queue
./gradlew :dwe-sim:run --args="--seed 42 --workflows 10000 --kill-rate 0.05"
```

## Non-goals

Clearly stating these matters more than quietly omitting them.

- Not a Temporal clone. No namespaces, no search attributes, no child workflows,
  no cross-region replication, no visibility store.
- No static bytecode analysis for determinism — runtime detection only.
- Single-region. No multi-cluster failover.
