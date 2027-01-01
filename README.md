# Durable Workflow Engine (DWE)

A from-scratch durable execution engine in Java (Spring Boot, PostgreSQL), a minimal Temporal. Workflow code is a pure function of an append-only
event history in PostgreSQL, so a crashed worker or server is replaced and the workflow continues from its history.
Completed steps are replayed from the log and not re-run; the step that was in flight is retried under the same idempotency key.

> **Status (2027-01-01).** Phases 0 to 4 are built. Not built: Kafka (deferred, ADR-027), the AWS deployment and Terraform,
> `ContinueAsNew`, rate limits and the sticky cache (Phase 5), load results (Phase 6). Every number on this page comes from a run on the machine named next to it.

## See it survive a crash

Needs Docker, `curl`, `jq` and a JDK 21 (the script finds it through `JAVA_HOME` or `/usr/libexec/java_home -v 21` and says so if it cannot). From a fresh clone:

```bash
./demo/crash-recovery.sh
```

It starts Postgres in a container, the server, a downstream "outside world" and a worker, and runs a 3-step workflow
(take payment, reserve stock, send confirmation). **Scenario 1** SIGKILLs the worker while step 2 is in flight, starts a new
worker, and waits for completion. **Scenario 2** does the same to the server (restarted with a lease TTL of 8 s). It then
prints the history and what the outside world saw, and exits non-zero unless: the workflow completed once; steps 1 and 3 ran exactly once;
step 2's attempts carried the same idempotency key; and step 2's effect was applied once. It stops only the processes it started, by PID.

Excerpt of a real run (a run of the final script; `...` marks elided history lines; the script prints all of it):

```text
java:   /opt/homebrew/Cellar/openjdk@21/21.0.10/libexec/openjdk.jdk/Contents/Home/bin/java (openjdk version "21.0.10" 2026-01-20)
host:   Darwin arm64, logs in $TMPDIR/dwe-demo.XXXXXX

== Build (server jar, worker classpath)

== Postgres
postgres:16 in container dwe-demo-53215-3471 on 127.0.0.1:58681

== Scenario 1: SIGKILL the worker while step 2 of 3 (reserve-stock) is in flight
server #1 started, pid 53434, lease-ttl=8s
worker A started, pid 53551
workflow demo-worker-kill started, run a27e3318-8cc6-49bd-8478-a176cd2877b5
  ok    steps completed before the kill (payment) (= 1)
  ok    workflow still running before the kill (= 0)
  ok    step 2 calls before the kill (in flight, held) (= 1)
SIGKILL -> worker A (pid 53551): dead
worker B started, pid 53584
workflow COMPLETED 8s after scenario start (startToClose 5 s had to expire first)

history of demo-worker-kill (run a27e3318-8cc6-49bd-8478-a176cd2877b5):
  ...
  5   ActivityTaskScheduled       takePayment       -          -        -
  6   ActivityTaskStarted         -                 attempt 1  for #5   by A
  7   ActivityTaskCompleted       -                 -          for #5   -
  8   WorkflowTaskScheduled       -                 -          -        -
  9   WorkflowTaskStarted         -                 -          for #8   by A
  10  WorkflowTaskCompleted       -                 -          for #8   -
  11  ActivityTaskScheduled       reserveStock      -          -        -
  12  ActivityTaskStarted         -                 attempt 2  for #11  by B
  13  ActivityTaskCompleted       -                 -          for #11  -
  ...

what the outside world saw (path, idempotency key, attempt):
  /take-payment a27e3318-8cc6-49bd-8478-a176cd2877b5:5 1
  /reserve-stock a27e3318-8cc6-49bd-8478-a176cd2877b5:11 1
  /reserve-stock a27e3318-8cc6-49bd-8478-a176cd2877b5:11 2
  /send-confirmation a27e3318-8cc6-49bd-8478-a176cd2877b5:17 1
effects applied (deduplicated by key):
  /take-payment a27e3318-8cc6-49bd-8478-a176cd2877b5:5
  /reserve-stock a27e3318-8cc6-49bd-8478-a176cd2877b5:11
  /send-confirmation a27e3318-8cc6-49bd-8478-a176cd2877b5:17

checks:
  ok    workflow completed exactly once (= 1)
  ok    step 1 (take-payment) calls (= 1)
  ok    step 3 (send-confirmation) calls (= 1)
  ok    step 1 effects (= 1)
  ok    step 3 effects (= 1)
  ok    step 2 (reserve-stock) effects applied (= 1)
  ok    step 2 distinct idempotency keys across its attempts (= 1)
  ok    step 2 calls (attempt 1 killed in flight + attempt 2 on worker B) (= 2)
  ok    interrupted step attempts seen by the outside world (1 and 2) (= 1 2)
interrupted step keys: 1 -> a27e3318-8cc6-49bd-8478-a176cd2877b5:11 2 -> a27e3318-8cc6-49bd-8478-a176cd2877b5:11

== Scenario 2: SIGKILL the server while step 2 of 3 (reserve-stock) is in flight
SIGKILL -> worker B (scenario 1 is over) (pid 53584): dead
worker C started, pid 54081
workflow demo-server-kill started, run 4f4c4cfd-7cae-478f-be23-c17f91bade1e
  ok    steps completed before the kill (payment) (= 1)
  ok    workflow still running before the kill (= 0)
  ok    step 2 calls before the kill (in flight, held) (= 1)
SIGKILL -> server #1 (pid 53434): dead
server #2 started, pid 54992, lease-ttl=8s
released the held call: attempt 1 now answers, with server #2 up and the shard lease (8s) possibly not yet taken over
workflow COMPLETED 21s after scenario start

history of demo-server-kill (run 4f4c4cfd-7cae-478f-be23-c17f91bade1e):
  ...

what the outside world saw (path, idempotency key, attempt):
  /take-payment 4f4c4cfd-7cae-478f-be23-c17f91bade1e:6 1
  /reserve-stock 4f4c4cfd-7cae-478f-be23-c17f91bade1e:12 1
  /reserve-stock 4f4c4cfd-7cae-478f-be23-c17f91bade1e:12 2
  /send-confirmation 4f4c4cfd-7cae-478f-be23-c17f91bade1e:18 1
effects applied (deduplicated by key):
  /take-payment 4f4c4cfd-7cae-478f-be23-c17f91bade1e:6
  /reserve-stock 4f4c4cfd-7cae-478f-be23-c17f91bade1e:12
  /send-confirmation 4f4c4cfd-7cae-478f-be23-c17f91bade1e:18

checks:
  ok    workflow completed exactly once (= 1)
  ok    step 1 (take-payment) calls (= 1)
  ok    step 3 (send-confirmation) calls (= 1)
  ok    step 1 effects (= 1)
  ok    step 3 effects (= 1)
  ok    step 2 (reserve-stock) effects applied (= 1)
  ok    step 2 distinct idempotency keys across its attempts (= 1)
step 2 ran twice. Why: worker C's report of attempt 1's result was refused by server #2 (HTTP 503 SHARD_UNAVAILABLE: shard 1 is unavailable: the directory named this server for 5000 ms),
so attempt 1 was never recorded; startToClose (5 s) expired and attempt 2 re-ran with the same key, applied once by the outside world

== RESULT: PASS
22 checks passed. scenario 1: 8s, scenario 2: 21s, total 31s (includes build and Postgres start).
```

The outside world applies an effect once per idempotency key, as a payment API would. Activities are at-least-once: the interrupted step
**does** run twice (attempts 1 and 2), and the key is the same both times. Steps that had completed before the kill are not re-run (one call each).
In scenario 2 the number of step-2 calls depends on timing (1 or 2); the script prints which happened and why. Details and limits are under [Measured results](#measured-results).

## How it is built

```mermaid
flowchart LR
  client([client]) -->|POST /api/workflows| API
  subgraph server["dwe-server (one or more; each owns some shards by lease)"]
    API["WorkflowController<br/>ShardRouter / ShardForwarder"]
    SVC["WorkflowService<br/>ActivityService<br/>TimerService"]
    STORE["HistoryStore<br/>(conditional writes:<br/>range_id + next_event_id)"]
    SCAN["TransferScanner<br/>(outbox scan)"]
    MATCH["MatchingService<br/>(owner-local task queues)"]
    TIMER["TimerProcessor<br/>TimerRescanner"]
    LEASE["ShardManager<br/>LeaseRenewer"]
    API --> SVC --> STORE
    SCAN --> MATCH
    TIMER -->|"due timers fire through TimerService"| SVC
    LEASE -. fences .-> STORE
  end
  STORE --> PG[("PostgreSQL<br/>history_events, workflow_executions,<br/>transfer_tasks, timer_tasks,<br/>activity_state, shards")]
  SCAN --> PG
  TIMER --> PG
  LEASE --> PG
  W["Worker (dwe-sdk)<br/>replays history, runs workflow code,<br/>runs activities"] -->|HTTP long poll:<br/>workflow and activity tasks| MATCH
  W -->|complete / fail,<br/>with commands| API
  W --> ACT(["outside world<br/>(idempotency key per activity)"])
```

The server never decides what step comes next; it only knows the history. The worker replays, and whatever the code does next it
reports as commands, which the server validates against history before appending. Kafka is not in the picture: the outbox scan is the delivery path (ADR-027).
The next two sections explain why it works; decisions are in [docs/06-decisions.md](docs/06-decisions.md)
(e.g. [ADR-001](docs/06-decisions.md) replay over step tables, [ADR-003](docs/06-decisions.md) transactional outbox, [ADR-004](docs/06-decisions.md) fencing tokens,
[ADR-005](docs/06-decisions.md) idempotency keys without the attempt, [ADR-006](docs/06-decisions.md) workflow-task failures retry forever, [ADR-031](docs/06-decisions.md) the lost-timer bug the simulation found).

## Measured results

Machine for every number: Apple M4, 10 cores, 16 GB, macOS (Darwin 24.5), Java 21, PostgreSQL 16 in a Docker container, everything on one host. Nothing here was measured on AWS or under load.

| What | Result | Run conditions |
|---|---|---|
| Crash-recovery demo | 5 of 5 runs pass (21 checks) on the script as first reviewed, then 3 of 3 (22 checks) after review fixes; total 31 to 33 s (scenario 1: 8 to 9 s, scenario 2: 21 to 22 s), including the build | the first 5 from a fresh `git clone` of this repository, the last 3 from the working tree; Gradle cache and the `postgres:16` image already present; scenario 2 took the two-call path in 5 of 5 runs |
| Demo does not pass vacuously | exits 1 when the downstream does not deduplicate (`DEMO_DOWNSTREAM_ARGS=--dedupe=false`), and exits 1 with logs when a workflow does not complete in time (`DEMO_COMPLETE_DEADLINE=2`) | one run each |
| Deterministic simulation | four runs of 10,000 workflows, 2 servers x 3 shards, 40,393 workflow runs, about 1.1 million driver steps, 67,209 injected faults in the three all-fault runs, **0 violations**, every run quiescent | about 15 minutes each (85.8 to 91.4 ms per workflow); three with all seven fault kinds, one without clock skew and the two takeover faults |
| Real-process chaos | 2 servers and 2 workers under seeded SIGKILL, SIGSTOP, SIGCONT and restart, 12 workflows: I1, I3, I4, I6, I7 and I2 hold | 5 of 5 runs, 51 s each on the first script, 66 to 68 s on the committed one |
| Test suite | 640 tests, 0 failed, 1 skipped (635 with the demo's 5 tests; the run below was 11 m 17 s) | locally 12 m 11 s at 635 tests and 11 m 17 s at 640 (`clean test`); CI (GitHub) 14 m 38 s at 635 |
| Shard reload | 3.0, 3.7 and 3.5 ms p99 over 200 reloads of 1,000 executions | local container |
| Workflows/sec, activities/sec, p99 schedule-to-start, replay cost per 1k events | `TBD` | Phase 6, not measured |

## Not built

- **Kafka** task transfer (deferred, ADR-027): the transactional outbox and its scan deliver tasks. **AWS** (ECS, MSK, RDS, S3) and **Terraform**: not started.
- **Phase 5** (sticky cache, `ContinueAsNew`, rate limits and backpressure) and **Phase 6** (load tests and their numbers): not started.
- The demo uses one server, one Postgres and a downstream that deduplicates by key; the example activities' idempotency is a property of that downstream, not something the engine enforces.
- What the simulation and chaos test do not cover is listed under [Simulation and chaos](#simulation-and-chaos).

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

*Built: frontend API, sharded history with leases and fencing, owner-local matching, timer processor, workers that find every owner, failover. The diagram is at the top of this page.*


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
