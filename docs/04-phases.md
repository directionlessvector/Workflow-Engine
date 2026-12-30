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

- `StartWorkflow`, in one transaction: fence, `INSERT` the `workflow_executions` row, then
  append `WorkflowExecutionStarted` + `WorkflowTaskScheduled`. A repeated `request_id`
  returns the existing run; a second live run of one `workflow_id` is "already running"
  (`02-data-model.md`, Starting a workflow)
- In-process matching with long-poll
- Worker SDK: deterministic single-threaded executor, `Workflow.newActivityStub()`
- Replay engine: on each task, replay history and resolve completed activities from
  recorded results
- Command validation against history
- Activity worker: poll, execute, report
- Every later history write, in one transaction and in this order: fence (`FOR KEY SHARE` on
  the shard row, check `range_id`), compare-and-set on `next_event_id`, then append
  (`02-data-model.md`, ADR-013). Invariant 2 holds from the first write.
- Shard bootstrap: the server creates shard rows at startup with `INSERT ... ON CONFLICT
  DO NOTHING`, then acquires shard 0 with the acquire statement. Lease 30 s,
  `lock_timeout` 2 s on acquire, `idle_in_transaction_session_timeout` 10 s on the server's
  connections (ADR-015). No renewal loop, failover or stale-owner shutdown yet: those are
  Phase 3.
- One in-process lock per shard, taken before the write's fence and held through commit or
  rollback, so writes to a shard commit in `task_id` order and a lease acquire cannot be
  starved by overlapping share locks (`02-data-model.md`, Task ids and Liveness)
- Transfer rows live until the task's Started event commits, and matching is rebuilt from
  them at startup (ADR-016). Failing-first test: restart between commit and poll
- Demo workflow: `placeOrder` with `charge` then `reserve`

**Exit criteria.**
1. `placeOrder` runs to `WorkflowExecutionCompleted` and history matches the expected
   event sequence exactly.
2. Kill the worker between `charge` and `reserve`, restart it, and the workflow
   completes with `charge` executed exactly once (assert on a counting mock). Built as
   `WorkerKillTest`: real processes, `SIGKILL`, a downstream counter in the test process. With
   no timeouts until Phase 2, the kill must land when nothing is in flight: worker A runs with
   `--max-workflow-tasks=1`, and the test waits out the server's poll timeout so A's abandoned
   long poll cannot take a task.
3. The fence is a lock, not a read: with two real connections, a lease acquisition
   blocks while a history write is open (first test below).
4. Concurrent writes to one shard commit in `task_id` order (second test below).
5. Liveness: with eight writers running continuously, the owner's rollover acquire succeeds
   within seconds (hard test timeout; red first, it hangs against share-lock-before-JVM-lock).

Criterion 2, the worker kill, is the moment the project becomes real. Everything after it
is hardening.

**Failing-first test for criterion 3.** Write it before the write path exists, against
the Testcontainers Postgres, with no mocks and two real JDBC connections (autocommit off):

1. Connection A begins a `StartWorkflow` on shard 0 at `range_id` 1: step (a) `FOR KEY SHARE`,
   the (b) `INSERT` of the `workflow_executions` row, and (c) the two start events and the
   transfer task. **A does not commit.**
2. Connection B, on its own thread, runs the acquire statement.
3. Assert B is blocked. Prove it from the database, not with a sleep: poll
   `pg_stat_activity` until B's backend reports `wait_event_type = 'Lock'`, and assert
   B's result is still unavailable.
4. A commits. Assert B now completes and returns `range_id` 2.
5. The mirror: a `StartWorkflow` that begins afterwards with `range_id` 1 fails in step
   (a), rolls back, and leaves no row in `workflow_executions`, `history_events` or
   `transfer_tasks`.
6. The companion: while A's write is open, a third connection can take `FOR KEY SHARE ... NOWAIT`
   on the shard row without error. `NOWAIT` fails at once if A holds anything stronger than
   a share lock, so this pins `FOR KEY SHARE` against someone "fixing" a slowdown by switching to
   `FOR UPDATE`. (An earlier draft used two starts of different workflow ids; with the
   per-shard in-process lock below, writers on one shard queue by design, so that form could
   not distinguish the two lock modes.)

Prove the test can fail for the right reason before trusting it: it must be red against
the first-draft single `UPDATE ... FROM shards` join (B completes immediately) and against
step (a) run in autocommit mode (B completes immediately because the lock is gone). Only
then build the real write path.

**Failing-first test for criterion 4.** Two writers on one shard, different executions,
with a test-only hook that runs after `task_id` allocation and before commit. Synchronise
with latches, not sleeps:

1. Writer W1 allocates its `task_id` and stops at the hook, before commit.
2. Writer W2 starts. Assert W2 has **not** allocated an id: it is blocked on the shard's
   lock, so the hook has not fired for W2.
3. Release W1. Both commit. Assert W1's `task_id` is lower than W2's, and, polling from a
   third connection throughout, that no snapshot ever shows W2's task row without W1's.
4. Stress variant: 50 writers with random pauses at the hook. Every snapshot a poller
   takes shows a contiguous run of `task_id`s: no id is visible while a lower one is not.
   (No rollbacks in this test, so there are no legitimate gaps.)

Red first: with no in-process lock, step 2 fails because W2 allocates a higher id and
commits first. Run it red before adding the lock.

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
5. A workflow task that always fails keeps retrying with exponential backoff, the run
   stays `RUNNING` (`workflow_executions.state` is 0 throughout, never `FAILED`), and once
   the workflow code is fixed the run completes from its history. Assert that the retry
   delays grow.

Built as `Phase2ExitTest` (dwe-examples): real server and worker processes, a Postgres container, the
downstream in the test process, every wait on history or database state. Exits 1 to 5 are its first five
tests; two crash tests extend them: **6** SIGKILL a worker mid-activity (the downstream sees at least two
calls and exactly one distinct key) and **7** SIGKILL the server with an activity retry and a user timer
pending, restart it (it waits out the dead lease) and both runs finish. A killed worker's long poll is
allowed to expire before the next worker starts; that wait is a precondition, never the assertion.

---

## Phase 3 — Sharding, leases, fencing (1 week)

**Goal.** More than one history process, safely.

- `hash(workflow_id) % N` routing in the frontend
- Lease renewal loop (every 10 s), plus acquisition on expiry and `range_id` rollover on
  task-id exhaustion. Acquire increments `range_id`; renew only extends the lease
- Every history write conditional on `range_id`: built in Phase 1, proven here against a
  second process
- Prove the Phase 1 timeouts hold under a real freeze: an owner `SIGSTOP`ped mid-write has
  its session killed within 10 s, and failover completes without waiting on its lock
- Stale-owner self-shutdown on fencing rejection
- Shard reload on acquisition: rebuild timer wheel, resume transfer scan from ack level
- Kafka for task transfer, keyed by `shard_id`, with the outbox scan as backstop. **Deferred, not cut (ADR-027):** the scan is built; the broker is not

**Status (2026-12-30).** Checkpoint A of `docs/superpowers/plans/2026-12-30-phase-3.md` is built: the `FOR KEY SHARE`
fence with a `FOR UPDATE` acquire (ADR-023), a renewal loop with the self-fence, FNV-1a routing over a fixed shard
count and fair share (ADR-022), relinquishing a lost shard (ADR-025), and the Phase 2 end-to-end tests on four shards.
Checkpoint B is built too: two servers over one database, forwarding to the shard owner, worker polling by topology (ADR-024),
and `Phase2ExitTest` exits 1 to 6 on a two-server cluster. Checkpoint C is built: failover, the transfer scan (ADR-026), the split-brain test, frozen-owner tests,
kill-each-server tests, and the reload benchmark. Exit 1 is met (`SplitBrainTest`, `FrozenOwnerTest`) and exit 2 is met on the developer machine (p99 3.0 to 3.7 ms over 200 reloads of 1,000
executions; see `07-progress.md`). Exit 3 is met in its amended scan form (ADR-027: `TransferScannerTest`, `FailoverCompletesWorkflowsTest`); Kafka and the broker-kill test are deferred, not cut. **Phase 3 is closed.**

**Exit criteria.**
1. **The split-brain test.** `SIGSTOP` the shard owner, let a second process acquire
   the lease, `SIGCONT` the first, and assert its write is rejected with the stale
   `range_id` visible in the logs. Screenshot this for the README.
2. Shard reload after failover completes in under 500 ms p99 for 1,000 live executions,
   with the number recorded.
3. Killing the Kafka broker does not lose tasks — the outbox scan recovers them. **Amended by ADR-027:** a lost delivery path loses no tasks, the scan recovers them. The broker-kill form returns with Kafka.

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
   once, every effect carries one stable key per scheduled activity (repeat deliveries are the same key, none without a schedule; ADR-029), every history is a valid state
   machine.
2. A deliberately introduced bug is caught by the harness and reproduces from its seed
   on demand. Record the seed in the test.
3. Replay-compatibility test runs in CI against committed history fixtures.

---

## Phase 5 — Scale (4–5 days)

**Goal.** Make the tradeoffs measurable.

- Sticky execution cache and sticky task queues
- Per-shard timer firing rate limit and jitter: timers stay late-but-never-early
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
4. Timers due at the same instant respect the per-shard rate limit and none fires early.
   Schedule N timers, with N well above the limit L, all with the same `fire_at`. Assert
   that every timer fires at or after its `fire_at`, that no one-second window contains
   more than L firings on a shard, and that all N eventually fire. L and the jitter bound
   are configuration; their values are chosen in Phase 5 and recorded in an ADR.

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
