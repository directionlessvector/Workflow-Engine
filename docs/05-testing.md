# 05 — Testing strategy

The tests are the deliverable. A durable execution engine that has never been killed
mid-execution has not been tested at all.

## Layers

| Layer | Tool | What it proves |
|---|---|---|
| Unit | JUnit 5 | Event serialization, timing wheel, retry backoff math |
| Integration | Testcontainers Postgres | Conditional writes, outbox, lease acquisition |
| Replay compatibility | Committed history fixtures | New code still replays old histories |
| Deterministic simulation | `dwe-sim`, seeded | Invariants hold under injected failure |
| Chaos | Real processes + signals | Fencing and recovery work on real infrastructure |
| Load | k6 / Gatling | Throughput, latency, saturation behaviour |

No mocked database on the history path. The conditional writes are the thing under
test; mocking them tests nothing.

---

## The invariants

Every simulation and chaos run asserts all of these. They are the specification.

```
I1  Terminal-once
    Every workflow reaches exactly one terminal state
    (COMPLETED | FAILED | CANCELLED | TIMED_OUT | TERMINATED | CONTINUED_AS_NEW).
    Never zero. Never two.

I2  Effect-once-per-key
    A counting mock downstream, keyed by idempotency key, observes each key
    at least once and reports no key applied twice.

I3  History well-formedness
    - event_ids are dense and start at 1
    - every ActivityTaskCompleted/Failed/TimedOut has a preceding
      ActivityTaskScheduled with the same scheduled_event_id
    - every TimerFired has a preceding TimerStarted with the same timer_id
    - exactly one WorkflowExecutionStarted, and it is event 1
    - at most one terminal event, and it is last
    - no event follows a terminal event

I4  No lost workflow
    Every workflow started is either terminal or has a pending task
    (workflow task, activity task, or timer). A run with no terminal event
    and no pending work is a lost workflow — the worst bug in the system.

I5  Fencing soundness
    No two distinct range_ids successfully wrote to the same shard
    at overlapping event_ids.

I6  Monotonic workflow time
    Within a run, event_time never decreases.

I7  Single live run
    At most one RUNNING execution exists per workflow_id at any instant.
```

I4 deserves special attention. Terminal-once and effect-once are the obvious
invariants; "no workflow silently stops existing" is the one that catches the subtle
transfer-task bugs, and it is the one that fails first when the outbox is wrong.

---

## Replay-compatibility test

The technique real teams use, and almost no student project has.

1. Run the integration suite with history recording enabled; it writes each run's
   history to `dwe-sdk/src/test/resources/histories/<workflow>-<case>.json`.
2. Commit those fixtures.
3. A CI test replays every fixture against the **current** workflow code and asserts
   that no `NonDeterministicException` is raised.
4. Any PR that changes workflow logic incompatibly fails the build with the exact
   fixture and divergence point named.

```java
@ParameterizedTest
@MethodSource("committedHistories")
void replaysCleanly(Path fixture) {
    History h = History.fromJson(Files.readString(fixture));
    assertDoesNotThrow(() -> WorkflowReplayer.replay(h, OrderWorkflowImpl.class));
}
```

This is also the mechanism that makes versioning testable rather than hopeful.

---

## Deterministic simulation harness

The most senior-feeling piece of the project. Borrowed from FoundationDB and
TigerBeetle.

**Idea.** Replace every source of non-determinism in the *engine* (not the workflow) —
clock, thread scheduling, RNG, I/O ordering — with a single seeded source. A run is
then a pure function of its seed, so a failure reproduces exactly.

```
./gradlew :dwe-sim:run --args="--seed 918273 --workflows 10000 --kill-rate 0.05"
```

**Injectable faults:**

| Fault | What it exercises |
|---|---|
| `worker_kill` | replay recovery, sticky timeout |
| `shard_owner_kill` | lease transfer, shard reload |
| `lease_expiry_while_writing` | fencing rejection path |
| `duplicate_task_delivery` | consumer idempotency |
| `db_timeout_after_commit` | the unclosable window in failure mode 2 |
| `network_partition` | split brain |
| `clock_skew` | workflow time correctness |

**What the simulated `clock_skew` does not cover (S2c).** Each server's wall clock jumps by
1 to 5 seconds, forwards or backwards, and the clocks stay within 5 seconds of each other, under
the 10 second task timeouts. Two things follow, both deliberate, so that O1 (the exact attempt
count) can keep holding with skew on:
- a forward jump never times a held task out early. A jump that would pass the deadline of a task
  the worker means to answer in time is turned into the same jump backwards, and `advance` measures
  its room on the latest clock of any server. So "a skewed clock fires an activity timeout early
  and costs an attempt" is **not** tested; only user timers fire early, and that is observed
  (`timer_fired_early_by_skew`), not asserted (ADR-030).
- a skew wider than 5 seconds, a clock that stops, and skew between the database and the servers
  (leases and the transfer scan use database `now()`) are not injected.

**On failure, print the seed.** A test that fails without a reproducible seed is a
test that will be ignored.

```
FAILED seed=918273 iteration=4471
  I4 violated: workflow order-8812 has no terminal event and no pending task
  last event: ActivityTaskScheduled(e7) at sim_t=00:04:12
  reproduce: ./gradlew :dwe-sim:sim --args="--seed 918273 --workflows 100 --servers 2 --shards 3 --faults COMMIT_EXC"
```

---

## The split-brain chaos test

Run this against real processes, not the simulator — the point is that it works on
actual infrastructure.

```bash
# 1. two history processes, shard 0 owned by A
OWNER=$(pgrep -f 'dwe-server.*--instance=A')

# 2. freeze A mid-execution
kill -STOP $OWNER

# 3. wait for the lease to lapse; B acquires with range_id+1
sleep 35

# 4. thaw A — it will try to write with the stale range_id
kill -CONT $OWNER

# 5. assert
#    - A logs "fencing rejection: my_range=43 current_range=44" and shuts down shard 0
#    - B continues serving shard 0
#    - every workflow on shard 0 still satisfies I1, I3, I4
```

Capture the log output for the README. Showing the rejection is far more convincing
than describing the mechanism.

---

## Load test

Not "how fast is it" but "how does it behave at the edge".

| Scenario | Measures |
|---|---|
| Ramp starts until saturation | the knee: where schedule-to-start starts climbing |
| Sustained at 80% of knee | steady-state p50/p95/p99 |
| Sticky timeout sweep (1s → 30s) | the latency-vs-recovery curve |
| Replay cost sweep (100 → 50k events) | O(history) confirmed, and the practical ceiling |
| Kill 1 of 3 history nodes under load | failover impact on p99 |

Report format, with every number reproducible. Every value below is a placeholder; a
number goes in only when a real run produced it, with the command that reproduced it:

```
Configuration: <H> history nodes, <S> shards, <DB instance type>, <W> workers
Workflows started:        <N> /sec sustained
Activities executed:      <M> /sec sustained
p50 schedule-to-start:    <X50> ms
p99 schedule-to-start:    <X99> ms
p99 at 2x saturation:     <X2> ms  (error rate <E>)
Failover p99 impact:      +<F> ms for <T> s after node kill
Replay cost:              <R> ms per 1k events
Chaos: <C> workflows, <K> induced kills, <V> I1-I7 violations
```

The last line is the one that gets the follow-up question, which is exactly what you
want.

---

## What good looks like

A reviewer should be able to clone the repo and, in one command each:

1. see a workflow survive a worker kill
2. see the split-brain fencing rejection in the logs
3. see 10,000 workflows pass the invariant suite under chaos
4. see the load test numbers reproduce

If any of those takes more than one command, the project reads as a prototype no
matter how good the internals are.

---

## As built: simulation and chaos (moved from the README)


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
