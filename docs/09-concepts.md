# Concepts, layout and status

Moved out of the README (2027-01-01) to keep it a front page. Nothing was rewritten except headings.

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

## Architecture at a glance (prose)

*Built: frontend API, sharded history with leases and fencing, owner-local matching, timer processor, workers that find every owner, failover. The diagram is at the top of this page.*


The server never decides what step comes next. It only knows the history. The worker
replays, and whatever the code does next it reports back as **commands**
(`ScheduleActivityTask`, `StartTimer`, `CompleteWorkflowExecution`). The server validates
those commands against history and appends them as events.

Two invariants carry the whole design. Both are built and tested. The fence being a lock is tested with two real
connections (`ShardFencingTest`); a stale owner's write is rejected after a pause (`SplitBrainTest`, `FrozenOwnerTest`);
and behaviour under random faults is checked by the simulation and the real-process chaos test
([Simulation and chaos](05-testing.md#as-built-simulation-and-chaos-moved-from-the-readme)).

1. **The history append and the outbound task row are written in one transaction.**
   A separate processor moves the row to the task queue. The task is never lost; at
   worst it is delivered twice.
2. **Every history write is conditional on two values** — `range_id` (the shard lease's
   fencing token) and `next_event_id` (optimistic concurrency on the log). Two writers
   can never both win.

## Status

| Phase | Name | State |
|---|---|---|
| 0 | Skeleton + schema | done (2026-12-29) |
| 1 | Single-shard core loop | done (2026-12-29); gaps in docs/07-progress.md |
| 2 | Determinism + idempotency | done (2026-12-30); gaps in docs/07-progress.md |
| 3 | Sharding, leases, fencing | done (2026-12-30); Kafka deferred (ADR-027) |
| 4 | Chaos + deterministic simulation | built (2027-01-01); its 10,000-workflow exit is measured by runs, not by a test; see [Simulation and chaos](05-testing.md#as-built-simulation-and-chaos-moved-from-the-readme) |
| 5 | Scale: sticky cache, continueAsNew, backpressure | not started |
| 6 | AWS deploy + load results | not started |

See [docs/04-phases.md](docs/04-phases.md) for exit criteria and
[docs/07-progress.md](docs/07-progress.md) for the running log.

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
