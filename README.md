# Durable Workflow Engine (DWE)

A from-scratch durable execution engine in Java — a minimal, honest Temporal.

It is being built to run multi-step business processes so they finish correctly even
when servers crash, restart, or time out halfway through.

> **Status (2027-01-01).** Phases 0 to 4 are built. The engine survives killed workers and servers, frozen
> owners and split brains against real processes, and a deterministic simulation drives the real engine over a
> real PostgreSQL through 10,000-workflow runs under seven kinds of injected faults with invariants I1 to I7 and an exact-outcome check
> applied (I5 and the outcome check only in the simulation; 0 violations in four runs; numbers and the machine below). Not built: Kafka (deferred, ADR-027), the AWS
> deployment and Terraform, `ContinueAsNew`, rate limits and the sticky cache (Phase 5), load results (Phase 6).
> Numbers on this page come from runs on the machine named next to them; where there is none, it is `TBD`.

**Stack:** Java 21 · Spring Boot 3 · PostgreSQL (built) · Kafka (planned; deferred from Phase 3, not cut: ADR-027) · AWS (ECS, MSK, RDS, S3) and Terraform (planned, Phase 6, on the cut list)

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

DWE's goal is to solve it once, for every process.

---

## The core idea

*Built. Phases 1 and 2 prove it with killed processes.*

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

*Built: frontend API, sharded history with leases and fencing, owner-local matching, timer processor, workers that find every owner, failover. Kafka task transfer is planned (deferred, ADR-027); the outbox scan is the delivery backstop.*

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

Two invariants carry the whole design. Both are built and tested. The fence being a lock is tested with two real
connections (`ShardFencingTest`); a stale owner's write is rejected after a pause (`SplitBrainTest`, `FrozenOwnerTest`);
and behaviour under random faults is checked by the simulation and the real-process chaos test
([Simulation and chaos](#simulation-and-chaos)).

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
| 0 | Skeleton + schema | done (2026-12-29) |
| 1 | Single-shard core loop | done (2026-12-29); gaps in docs/07-progress.md |
| 2 | Determinism + idempotency | done (2026-12-30); gaps in docs/07-progress.md |
| 3 | Sharding, leases, fencing | done (2026-12-30); Kafka deferred (ADR-027) |
| 4 | Chaos + deterministic simulation | built (2027-01-01); its 10,000-workflow exit is measured by runs, not by a test; see [Simulation and chaos](#simulation-and-chaos) |
| 5 | Scale: sticky cache, continueAsNew, backpressure | not started |
| 6 | AWS deploy + load results | not started |

See [docs/04-phases.md](docs/04-phases.md) for exit criteria and
[docs/07-progress.md](docs/07-progress.md) for the running log.

---

## Headline results

Machine for every number below: Apple M4, 10 cores, 16 GB, macOS, Java 21, PostgreSQL 16 in a Docker container, everything on one host. Nothing here was measured on AWS or under load.

- Workflows started/sec: `TBD` (Phase 6)
- Activities executed/sec: `TBD` (Phase 6)
- p99 schedule-to-start latency at saturation: `TBD` (Phase 6)
- Simulation: four runs of 10,000 workflows on 2 servers x 3 shards (three with all seven fault kinds, one without clock skew and the two takeover faults): 40,393 workflow runs, about 1.1 million driver steps, 67,209 injected faults in the three all-fault runs alone, **0 violations**, every run quiescent; about 15 minutes each (85.8 to 91.4 ms per workflow).
- Real processes: 2 server and 2 worker processes under a seeded script of SIGKILL, SIGSTOP, SIGCONT and restart, 12 workflows in flight: invariants I1, I3, I4, I6, I7 and I2 hold, 5 of 5 runs, about 51 s each.
- Replay cost: `TBD` ms per 1k history events
- Shard reload (p99 over 200 reloads of 1,000 executions, local container): 3.0, 3.7 and 3.5 ms

---

## Simulation and chaos

Two layers, each with a job the other cannot do.

**The simulation (`dwe-sim`).** One driver thread, a seeded random source and a virtual clock per server, calling the real service classes over a real PostgreSQL. Seven fault kinds: a duplicated task, a commit that succeeds and then throws, a killed worker (five crash points), a partitioned worker, a server that drops its shards between operations, a stale shard context, and clock skew between servers. After every run (and every 50 steps, for the two properties that hold only for an instant) checkers read the database: I1 exactly one terminal event, I2 an effect once per idempotency key, I3 well-formed history, I4 no lost workflow, I5 fencing soundness over the writes that committed, I6 event time never goes back, I7 one live run per workflow id, and O1 the exact outcome a seeded plan predicts. A seed reproduces a run exactly (same history fingerprint and trace hash); a failing seed prints a `reproduce:` line with every option. Each checker has a planted bug (`dwe-sim/tools/plant.py`) that turns it red.

**Real processes (`ChaosUnderCheckTest`).** Server and worker processes, SIGKILL and SIGSTOP, a Postgres container. The same checkers read the container's database after it settles (I1, I3, I4, I6, I7, and I2 over the downstream's calls). I5 is not available there. The seed fixes the **script**, not the timing: a failing run is reproducible as a script, not as a run.

**What a seed does not reproduce**

| Not reproduced | Why | Covered instead by |
|---|---|---|
| Thread interleavings inside the engine (matching, the scan against pollers, shard forwarding retries) | one driver thread | targeted concurrency tests (`TransferScannerTest`, `ForwardDeadlineTest`, `DoubleFireTest`) |
| Postgres lock waits and the exact moment a lease expires relative to an open transaction | two live connections at once cannot be serialised on one thread | `ShardFencingTest`, `RenewNotBlockedByWriteTest`, `SplitBrainTest`, `FrozenOwnerTest` |
| HTTP, forwarding, topology, the SDK worker poll loops | the sim calls the service beans in process | `ForwardingTest`, `TopologyPollingTest`, `TwoServerTest`, `ChaosUnderCheckTest` |
| Wall-clock durations and database-stamped times | not part of any invariant | excluded from the fingerprint |
| Timing of a real-process run | the scheduler decides it | only the script is seeded |

**What is not built or not tested**

- Kafka task transfer (deferred, ADR-027): the outbox scan is the delivery path. AWS, Terraform, the load tests and their numbers.
- A network partition between a server and the database: the fault set partitions a worker from a server, not a server from Postgres.
- Clock skew that times out a held task early: a skew fault never moves a server past a held activity's deadline (turned backwards by the driver), so an early activity timeout costing an attempt is not tested. Only user timers fire early, and that is observed, never asserted (ADR-030).
- Skew larger than 5 s, a stopped clock, and skew between a server and the database.
- I5 and O1 in the real-process run.
- The nightly workflow (`.github/workflows/chaos.yml`) has not been run on GitHub.

**A bug the simulation found: the lost timer (ADR-031).** Fault `COMMIT_EXC` (a commit that succeeds and then throws) on seed 1 of 20 workflows left 12 of 20 runs stuck: a workflow-task or activity poll whose response was lost left a started task with its timeout row in `timer_tasks`, an empty timer heap and an empty outbox, so nothing would ever time it out (I1 and O1 red; I4 green because the row existed). Cause: the services push to memory (`matching.push`, `timers.schedule`) only after the store call returns normally; an outbox row has a periodic scan that finds it again, but a timer row was re-read only when a shard was adopted. Production exposure: a connection that drops after PostgreSQL applied the commit. Fix: a fenced-free periodic rescan (`TimerRescanner`) reads overdue timer rows and schedules the ones the heap does not hold; firing a timer twice is harmless for every kind (`DoubleFireTest`). No write path or fence changed.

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
| [08-interview-notes.md](docs/08-interview-notes.md) | Pitch, Q&A drills, resume bullets, and a ledger of what each claim is proven by |

---

## Layout

```
dwe-common/     event + command types, serialization
dwe-server/     frontend, history, matching, timer + transfer processors
dwe-sdk/        worker, deterministic executor, Workflow/Activity APIs
dwe-sim/        deterministic simulation: driver, faults, invariant checkers, planted-bug tool, fixture recorder
dwe-examples/   order-fulfilment demo workflow, worker main, end-to-end tests
dwe-loadtest/   k6 / Gatling scripts (planned, Phase 6; not created yet)
infra/          Terraform (planned, Phase 6; not created yet)
graphify-out/   knowledge graph (generated, gitignored; rebuild with `graphify update .`)
docs/           numbered reference docs + superpowers/plans/ for per-task plans
```

### Tooling

Code navigation goes through graphify before grep — see
`CLAUDE.md` §2 for the query set used in this repo. The superpowers plugin supplies
the development workflow (TDD, brainstorming, subagent code review); its plans land
in `docs/superpowers/plans/` and the durable outcome of each plan is logged in
`docs/07-progress.md`.

## Running locally

Works today (Phases 0 to 4):

```bash
docker compose up -d postgres             # Postgres 16; Kafka is planned, not built
./gradlew :dwe-server:bootRun             # server on :8080, GET /actuator/health
./gradlew test                            # needs Docker; includes the end-to-end and worker-kill tests
./gradlew :dwe-examples:test --tests '*WorkerKillTest'   # Phase 1 exit: kill a worker between activities
./gradlew :dwe-examples:test --tests '*Phase2ExitTest'   # Phase 2 exits and the worker and server kill tests
```

```bash
./gradlew :dwe-sim:sim --args="--seed 42 --workflows 1000 --servers 2 --shards 3 --faults all"   # the simulation; a failure prints a `reproduce:` line
./gradlew :dwe-examples:test --tests '*ChaosUnderCheckTest'   # real processes; CHAOS_SEED=<n> reruns a printed script
./gradlew :dwe-sim:recordHistories   # rewrites the committed replay fixtures (by hand, never in the test run)
```

10,000 workflows take about 15 minutes on the machine named above (`--workflows 10000`).

## Non-goals

Clearly stating these matters more than quietly omitting them.

- Not a Temporal clone. No namespaces, no search attributes, no child workflows,
  no cross-region replication, no visibility store.
- No static bytecode analysis for determinism — runtime detection only.
- Single-region. No multi-cluster failover.
