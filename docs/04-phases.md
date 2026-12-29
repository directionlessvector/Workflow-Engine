# 04 — Build phases

Roughly 6 weeks part-time. Every phase has an **exit criterion that is a passing test
or a measured number**, never "it works". If you cannot state the exit criterion as an
assertion, the phase is not defined yet.

**Rule: ship Phase 2 before touching Phase 3.** The project is interesting because of
its correctness arguments, not its component count. A single-shard engine with a
passing chaos suite beats a sharded one that has never been killed.

---

## Phase 0 — Skeleton and schema (2–3 days)

**Goal.** Something runs and the schema exists.

- Gradle multi-module: `dwe-common`, `dwe-server`, `dwe-sdk`, `dwe-examples`
- Spring Boot server, health endpoint
- Flyway migration V1 with all tables from `02-data-model.md`
- Testcontainers Postgres wired into the test source set
- Sealed `Event` and `Command` hierarchies in `dwe-common`, with Jackson round-trip tests
- `docker compose` for Postgres

**Exit criterion.** `./gradlew test` is green and a migration applied to a fresh
container produces every table and index.

---

## Phase 1 — Single-shard core loop (1 week)

**Goal.** A workflow with two activities completes end to end. This is the phase that
proves the idea.

- `StartWorkflow` appends `WorkflowExecutionStarted` + `WorkflowTaskScheduled` in one tx
- In-process matching with long-poll
- Worker SDK: deterministic single-threaded executor, `Workflow.newActivityStub()`
- Replay engine: on each task, replay history and resolve completed activities from
  recorded results
- Command validation against history
- Activity worker: poll, execute, report
- Conditional write on `next_event_id` (fencing comes in Phase 3)
- Demo workflow: `placeOrder` with `charge` then `reserve`

**Exit criteria.**
1. `placeOrder` runs to `WorkflowExecutionCompleted` and history matches the expected
   event sequence exactly.
2. Kill the worker between `charge` and `reserve`, restart it, and the workflow
   completes with `charge` executed exactly once (assert on a counting mock).

This second test is the moment the project becomes real. Everything after it is
hardening.

---

## Phase 2 — Determinism and idempotency (1 week)

**Goal.** The two guarantees that make the engine trustworthy.

- `Workflow.now()`, `Workflow.randomUUID()`, `Workflow.newRandom()`, `Workflow.sleep()`
- Timer processor with an in-memory timing wheel seeded from `timer_tasks`
- Activity retry policies with exponential backoff, plus timeout timers
  (schedule-to-start, start-to-close)
- Stable idempotency key threaded to activity implementations
- Non-determinism detection: command/history mismatch fails the workflow task
- Workflow task failure semantics: infinite retry with backoff, run does not fail
- `MarkerRecorded` plumbing, with `Workflow.sideEffect`

**Exit criteria.**
1. A deliberately non-deterministic workflow (branches on `Math.random()`) is detected
   and fails its workflow task without corrupting history. Assert the history is still
   a valid event sequence afterwards.
2. An activity that always throws retries per policy, then fails the workflow with the
   original cause attached.
3. A workflow that sleeps 5 seconds completes correctly when the worker is restarted
   during the sleep.
4. All retry attempts of one activity receive the **same** idempotency key.

---

## Phase 3 — Sharding, leases, fencing (1 week)

**Goal.** More than one history process, safely.

- `hash(workflow_id) % N` routing in the frontend
- Lease acquisition and renewal with `range_id` increment
- Every history write conditional on `range_id`
- Stale-owner self-shutdown on fencing rejection
- Shard reload on acquisition: rebuild timer wheel, resume transfer scan from ack level
- Kafka for task transfer, keyed by `shard_id`, with the outbox scan as backstop

**Exit criteria.**
1. **The split-brain test.** `SIGSTOP` the shard owner, let a second process acquire
   the lease, `SIGCONT` the first, and assert its write is rejected with the stale
   `range_id` visible in the logs. Screenshot this for the README.
2. Shard reload after failover completes in under 500 ms p99 for 1,000 live executions,
   with the number recorded.
3. Killing the Kafka broker does not lose tasks — the outbox scan recovers them.

---

## Phase 4 — Chaos and deterministic simulation (1 week)

**Goal.** The thing almost no student project has. This is the headline.

- `dwe-sim`: seeded simulation harness with a controllable clock, scheduler, and RNG
- Failure injection: worker kill, shard-owner kill, lease expiry, duplicate task
  delivery, DB timeout, network partition
- Invariant assertions (see `05-testing.md`)
- A counting mock downstream that records effects by idempotency key
- Seed-reproducible failures: a failing run reproduces exactly from its seed

**Exit criteria.**
1. 10,000 workflows under random kills: every run reaches a terminal state exactly
   once, every effect observed exactly once per key, every history is a valid state
   machine.
2. A deliberately introduced bug is caught by the harness and reproduces from its seed
   on demand. Record the seed in the test.
3. Replay-compatibility test runs in CI against committed history fixtures.

---

## Phase 5 — Scale (4–5 days)

**Goal.** Make the tradeoffs measurable.

- Sticky execution cache and sticky task queues
- Sticky timeout tuning, with the latency-vs-recovery curve plotted
- `ContinueAsNew` and history size limits
- S3 payload offload above 256 KB
- Per-caller rate limiting and admission control
- The full metric set from `01-architecture.md`

**Exit criteria.**
1. A plot of sticky timeout versus p99 failover latency, with the chosen value and the
   reasoning written down.
2. A workflow looping 100,000 times completes via `ContinueAsNew`, with replay cost per
   run bounded and measured.
3. Under 2× saturation, schedule-to-start latency rises while end-to-end error rate
   stays at zero — demonstrating backpressure rather than collapse.

---

## Phase 6 — AWS and the write-up (4–5 days)

**Goal.** Make it legible to someone who will spend 90 seconds on it.

- Terraform: VPC, RDS Multi-AZ, MSK, ECS services, ALB, S3, CloudWatch
- Grafana dashboard with the six core metrics
- k6 or Gatling load test, results committed as markdown plus the raw output
- README with the architecture diagram, headline numbers, and a decisions section
- A 3-minute demo video or GIF showing the split-brain and chaos tests passing

**Exit criteria.** `terraform apply` from scratch produces a working cluster, and the
README's headline numbers all come from real runs with the command to reproduce each.

---

## Cut list

If time runs short, cut in this order. The first three cost you nothing in an
interview as long as you can discuss them.

1. S3 payload offload
2. Versioning (`getVersion` / build-ID pinning) — discuss, don't build
3. Kafka task transfer (in-process matching is fine; the outbox is the real point)
4. Multi-shard (single shard + a written fencing design still demonstrates the idea)
5. Terraform / AWS (a docker-compose demo plus a topology diagram covers it)

**Never cut:** the worker-kill test (Phase 1), non-determinism detection (Phase 2), or
the invariant chaos suite (Phase 4). Those three *are* the project.
