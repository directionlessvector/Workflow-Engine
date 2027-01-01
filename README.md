# Durable Workflow Engine (DWE)

A minimal Temporal in Java, Spring Boot and PostgreSQL: multi-step workflows that survive crashed workers and servers by replaying an append-only event history.

![Terminal recording of the demo: a worker is killed with SIGKILL in the middle of step 2, a new worker finishes the workflow, the history shows step 2 started twice with one idempotency key and applied once, then a server kill, then PASS.](docs/assets/demo.gif)

*A real recording of [`demo/crash-recovery.sh`](demo/crash-recovery.sh) (asciinema, rendered by agg; [how it was made](docs/assets/record-demo.sh)). **Cut:** all waiting is replaced by a fixed pace and pauses, and scenario 2 is trimmed to the server kill, the explanation of its second run and PASS (its history, calls and 7 checks are in the full output). No output text was changed or typed. The recorded run is one more run than the five timed in the table below (its last line says 30 s in total).*

## Run it

Needs Docker, `curl`, `jq` and a JDK 21 (found through `JAVA_HOME` or `/usr/libexec/java_home -v 21`; the script says so if it cannot). From a fresh clone:

```bash
./demo/crash-recovery.sh     # about 30 s; exit status is non-zero if any check fails
```

It runs a 3-step workflow (take payment, reserve stock, send confirmation). **Scenario 1** SIGKILLs the worker while step 2 is in flight and starts a new one; **scenario 2** does the same to the server. It exits non-zero unless the workflow completed once, steps 1 and 3 ran exactly once, and step 2's attempts carried the same idempotency key and had one effect. It stops only the processes it started, by PID. Details: [docs/07-progress.md](docs/07-progress.md).

**What this does and does not show.** Activities are **at-least-once**: the interrupted step *does* run twice (attempts 1 and 2). The effect is applied once because the demo's downstream **deduplicates by the idempotency key** (run id and scheduled event id, the same on every attempt); the engine does not give exactly-once effects. Steps that had completed before the kill are not re-run.

## Life of a crash

![Animated diagram following scenario 1: steps 1 completes, step 2 starts on worker A, worker A is killed, the 5 second startToClose timeout expires, worker B runs attempt 2 with the same key, the downstream applies it once, worker B replays the history with recorded results for steps 1 and 2, and step 3 completes. History events appear one by one.](docs/assets/life-of-a-crash.svg)

Event ids and types are from a real run and are checked against a recording by [`docs/assets/check-history.py`](docs/assets/check-history.py). Attempt 1 of step 2 never appears in the history: attempt numbers live in the activity row (ADR-018), so the log shows only the attempt that started after the retry.

## Architecture

![Animated architecture diagram: a client starts workflows on the server, which appends history and an outbox row to PostgreSQL in one transaction and pushes to matching after commit; processors scan the outbox and due timers; workers long-poll matching and report results and commands to the server.](docs/assets/architecture.svg)

The server never decides what step comes next; it only knows the history. The worker replays, and whatever the code does next it reports as commands, which the server validates against history before appending. Every history write is conditional on the shard's `range_id` and the execution's `next_event_id`. More: [docs/09-concepts.md](docs/09-concepts.md), [docs/01-architecture.md](docs/01-architecture.md).

## Measured results

Machine for every number: Apple M4, 10 cores, 16 GB, macOS (Darwin 24.5), Java 21, PostgreSQL 16 in a Docker container, everything on one host. Nothing here was measured on AWS or under load.

| What | Result | Run conditions |
|---|---|---|
| Crash-recovery demo | 5 of 5 runs pass (21 checks) on the script as first reviewed, then 3 of 3 (22 checks) after review fixes; total 31 to 33 s (scenario 1: 8 to 9 s, scenario 2: 21 to 22 s), including the build | the first 5 from a fresh `git clone` of this repository, the last 3 from the working tree; Gradle cache and the `postgres:16` image already present; scenario 2 took the two-call path in 5 of 5 runs |
| Demo does not pass vacuously | exits 1 when the downstream does not deduplicate (`DEMO_DOWNSTREAM_ARGS=--dedupe=false`), and exits 1 with logs when a workflow does not complete in time (`DEMO_COMPLETE_DEADLINE=2`) | one run each |
| Deterministic simulation | four runs of 10,000 workflows, 2 servers x 3 shards, 40,393 workflow runs, about 1.1 million driver steps, 67,209 injected faults in the three all-fault runs, **0 violations**, every run quiescent | about 15 minutes each (85.8 to 91.4 ms per workflow); three with all seven fault kinds, one without clock skew and the two takeover faults |
| Real-process chaos | 2 servers and 2 workers under seeded SIGKILL, SIGSTOP, SIGCONT and restart, 12 workflows: I1, I3, I4, I6, I7 and I2 hold | 5 of 5 runs, 51 s each on the first script, 66 to 68 s on the committed one |
| Test suite | 640 tests, 0 failed, 1 skipped | locally 12 m 11 s at 635 tests and 11 m 17 s at 640 (`clean test`); CI (GitHub): 14 m 38 s at 635 tests, 13 m 7 s at 640 |
| Shard reload | 3.0, 3.7 and 3.5 ms p99 over 200 reloads of 1,000 executions | local container |
| Workflows/sec, activities/sec, p99 schedule-to-start, replay cost per 1k events | `TBD` | Phase 6, not measured |


## Design decisions

All in [docs/06-decisions.md](docs/06-decisions.md): [ADR-001](docs/06-decisions.md) replay over step tables; [ADR-003](docs/06-decisions.md) transactional outbox; [ADR-004](docs/06-decisions.md) fencing tokens over locks; [ADR-005](docs/06-decisions.md) idempotency keys that exclude the attempt; [ADR-006](docs/06-decisions.md) workflow-task failures retry forever, activity failures do not; [ADR-018](docs/06-decisions.md) retries live in the activity row; [ADR-027](docs/06-decisions.md) Kafka deferred; [ADR-031](docs/06-decisions.md) the lost-timer bug the simulation found.

## Limits and what is not built

- **At-least-once activities**; exactly-once effects exist only where the downstream deduplicates by key (see above).
- **Kafka** task transfer (deferred, ADR-027): the transactional outbox and its scan deliver tasks. **AWS** (ECS, MSK, RDS, S3) and **Terraform**: not started.
- **Phase 5** (sticky cache, `ContinueAsNew`, rate limits, backpressure) and **Phase 6** (load tests and their numbers): not started. Throughput figures are `TBD`.
- The demo is one server, one Postgres and one machine. What the simulation and the real-process chaos test do not cover is listed in [docs/05-testing.md](docs/05-testing.md#as-built-simulation-and-chaos-moved-from-the-readme).

## More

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
| [09-concepts.md](docs/09-concepts.md) | The problem, the core idea, status by phase, layout, how to run the tests and the simulation, non-goals |

Status table, concepts, layout, how to run the tests and the simulation, and non-goals: [docs/09-concepts.md](docs/09-concepts.md). Simulation and chaos write-up (including the lost-timer bug): [docs/05-testing.md](docs/05-testing.md).
