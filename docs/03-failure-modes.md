# 03 — Failure modes

The interview surface of this project. Each entry: the mechanism, the mitigation, and
the **residual risk** that remains. Naming the residual risk is what separates an
engineer from someone reciting a blog post.

## Summary

| # | Failure | Severity | Fully solvable? |
|---|---|---|---|
| 1 | Non-determinism on replay | Fatal to the run | No — detect, not prevent |
| 2 | Duplicate activity side effect | Fatal to the business | No — push to the receiver |
| 3 | Split-brain shard ownership | Corrupts state | Yes, for the log |
| 4 | History growth | Degrades to unusable | Partly |
| 5 | Poison workflow task | Stalls the run | Yes, by design |
| 6 | Timer thundering herd | Collapses the cluster | Yes |
| 7 | Clock skew between workers | Breaks replay | Yes |
| 8 | Workflow versioning | Stalls in-flight runs | No clean answer |
| 9 | Signal vs completion race | Invalid state | Yes |
| 10 | Sticky cache failover | Latency spike | Tradeoff only |
| 11 | Backpressure / noisy neighbour | p99 collapse | Partly |
| 12 | Lost side effect in `sideEffect()` | Silent wrong value | No |

---

## 1. Non-determinism on replay

**Mechanism.** Workflow code calls `Instant.now()`, `UUID.randomUUID()`, iterates a
`HashMap`, spawns a thread, or makes a direct HTTP call. On replay it takes a
different branch, so the worker emits `ScheduleActivityTask(sendEmail)` where history
records `ActivityTaskScheduled(createShipment)`.

**Mitigation.** The SDK supplies deterministic replacements (`Workflow.now()`,
`Workflow.randomUUID()`, `Workflow.newRandom()`, `Workflow.sleep()`) and runs workflow
code on a single-threaded deterministic executor. The server validates every returned
command against the recorded history and, on mismatch, **fails the workflow task
rather than appending it**.

That distinction is the point: a corrupted history is unrecoverable, a failed task is
retryable after a code fix.

**Residual risk.** You cannot *prevent* non-determinism in user code, only detect it.
Temporal ships a bytecode-level restriction checker; this project ships runtime
detection plus documentation. Say that plainly rather than overclaiming.

## 2. Duplicate activity side effect

**Mechanism.** The activity charges the card successfully, then the completion write
to the history store times out. The task is redelivered. The card is charged twice.

**This window is unclosable at the engine level.** There is no ordering of "do the
side effect" and "record that you did it" that survives a crash between them.

**Mitigation.** Hand the activity a stable idempotency token derived from
`(run_id, scheduled_event_id)` — identical across every attempt. The activity passes
it to Stripe as an idempotency key, or uses it as a primary key in a dedupe table.

**Residual risk.** Correctness now depends on the downstream system honouring the key.
An activity that writes to a system with no idempotency support is genuinely at-least-once,
and the engine cannot fix that.

> The sentence worth memorising: *exactly-once execution does not exist; exactly-once
> effect is at-least-once delivery plus an idempotent receiver, and the engine's job is
> to supply a stable key, not to eliminate duplicates.*

## 3. Split-brain shard ownership

**Mechanism.** Shard 7's owner pauses for a 12-second GC. The lease expires, another
process acquires the shard with `range_id = 44`, and the first wakes up and writes
with `range_id = 43`.

**Mitigation.** Every write transaction begins by share-locking the shard row and
checking `range_id` (`FOR KEY SHARE`, ADR-023), and holds that lock to commit. The stale owner fails
the check and the server relinquishes the shard (ADR-025): new writes for it are refused, its queued tasks and
timers are dropped from memory, and every other shard it holds keeps serving. The process does not exit and
no worker is shut down; workers re-read the topology and poll the new owner. Lease acquire and renew are separate statements, and a renew can
never change `range_id`.

**Why not one conditional `UPDATE`?** The first design checked `range_id` by joining
`shards` inside the execution update. That reads the shard row without locking it, and
under READ COMMITTED the new owner's acquire can commit after the check and before the
stale owner's commit: both writes land. Taking the lock closes the gap, because acquire
needs an exclusive lock on that row and so waits for every in-flight write (ADR-013).

**Residual risk — the twist most people miss.** Before its write failed, the zombie
may already have pushed an activity task to matching, and a worker may already have
executed it. History stays correct; *the side effect ran twice*. Fencing protects the
log, not the world. This is exactly why #2 exists as a separate layer, and articulating
that layering is the strongest single thing to bring to a design round.

**Residual risk — the cost of the lock.** Acquire waits behind in-flight writes, so an
owner frozen mid-transaction (`SIGSTOP`, a stalled VM) holds the shared lock. Mitigated:
server connections set `idle_in_transaction_session_timeout = 10s`, so Postgres kills the
frozen session and releases the lock about 10 s after its last statement, well before the
30 s lease can expire, and acquire runs with `lock_timeout = 2s` and retries rather than
holding a connection. `lock_timeout` does **not** protect acquire from a stream of
overlapping share holders (observed: a rollover acquire hung for the whole test while eight
writers ran); the in-process lock taken before the fence does, because it lets only one write
hold the share lock at a time (`02-data-model.md`, Liveness). Failover time is therefore set by the lease TTL, not by the lock. A freeze that
lands *between* transactions costs nothing: the lease simply expires.

**Residual risk — task id order.** `task_id = (range_id << 24) + counter` is ordered
across owners, but within a range ids commit in order only because every write holds a
per-shard in-process lock taken before the fence and held through commit. Without it, a later id could
commit first and the transfer ack level could move past an uncommitted task, losing it
(invariant I4). A Phase 1 test pins this; allocating ids outside the lock, or releasing it
before commit, is a bug.

## 4. History growth

**Mechanism.** A workflow with a loop that runs 100,000 iterations builds a 100,000
event history. Replay is O(events), so the workflow slows until it cannot finish
within a task timeout. Large payloads compound it.

**Mitigation.** Hard event-count and byte limits per run; `ContinueAsNew`, which
completes the current run and starts a fresh run carrying state forward with an empty
history; payload offload to S3 above 256 KB.

**Residual risk.** `ContinueAsNew` is visible to user code — the workflow author has to
structure their loop to support it. It is not a transparent fix, and a workflow that
cannot be restructured simply has a ceiling.

## 5. Poison workflow task

**Mechanism.** A null-pointer bug in workflow code makes every replay throw.

**Mitigation, which is counter-intuitive.** Workflow task failures retry **forever**
with exponential backoff and do **not** fail the workflow. The run sits stalled until
a fixed version is deployed, then resumes from history. Activity failures, by contrast,
exhaust a retry policy and then fail the workflow.

Explaining why these two are treated in opposite ways is a strong signal of design
judgment: a workflow bug is a *code* problem you can fix and resume from, while an
activity failure is a *world* problem the workflow must be told about.

**Residual risk.** A stalled workflow consumes a slot and retries forever. Needs a
`workflow_task_failures_total` alert, and an operator-visible "stuck workflows" view;
otherwise they accumulate invisibly.

## 6. Timer thundering herd

**Mechanism.** 100,000 workflows call `sleep(until midnight)`. At 00:00:00 the timer
processor fires 100,000 tasks into matching simultaneously.

**Mitigation.** Rate-limit firing per shard, add jitter, and accept that timers are
**late-but-never-early** rather than precise. Early firing would break the workflow's
own notion of elapsed time; lateness is merely latency.

**Residual risk.** Under sustained herd load, timer lag grows unboundedly. Needs a
`timer_lag_seconds` metric so the lag is visible rather than mysterious.

## 7. Clock skew between workers

**Mechanism.** Worker A's clock is 3 seconds ahead of worker B's. The workflow calls
`Workflow.now()`. If that reads wall-clock time, A and B compute different values and
replay diverges.

**Mitigation.** `Workflow.now()` returns the timestamp **recorded in the history event
being replayed**, not the worker's clock. Workflow time is a property of the log.

**Residual risk.** None for determinism — but it means workflow time can lag real time,
which surprises users who expect `now()` to be current. Document it.

## 8. Workflow versioning

**Mechanism.** You insert a step between `charge()` and `reserve()`, deploy, and 10,000
in-flight workflows replay against the new code. They diverge and stall.

**Three strategies, each with a real cost:**

| Strategy | How | Cost |
|---|---|---|
| Version markers | `Workflow.getVersion("add-fraud-check", 1, 2)` writes a `MarkerRecorded` on first execution, reads it on replay | code accumulates permanent `if (version == 1)` branches |
| Build-ID pinning | route runs to workers running the build they started on | must keep old workers alive until old runs drain — weeks for long workflows |
| Drain and cut over | stop starting new runs on old code, wait, deploy | deployment velocity |

**Residual risk.** There is no clean answer, and this is where hand-rolled engines die.
Having a considered position here is more valuable than having built it, because it is
where theory meets operations.

## 9. Signal versus completion race

**Mechanism.** A `cancel` signal arrives at the same moment the workflow task that
completes the run is being validated. Append both and you get a run that is completed
*and* cancelled.

**Mitigation.** The `next_event_id` conditional write. The worker's commands were
computed against history version N; if the signal landed first, history is at N+1 and
the write is rejected. The worker replays with the signal visible and decides again.

Worth noting that this is the same write transaction as fencing: step (a) fences on
`range_id`, step (b) compares and sets `next_event_id`, and each rejects a different class
of bug. They are two steps of one transaction, not one statement. An earlier draft rolled
both into a single `UPDATE`, which is sound for the signal race but not for fencing
(ADR-013).

**Residual risk.** Under a heavy signal rate, a workflow can livelock: every task gets
invalidated by the next signal before it commits. Needs a bounded retry with a
signal-batching window.

## 10. Sticky cache failover

**Mechanism.** The worker caching a run's live state dies. The task waits for the
sticky timeout to expire before falling back to the general queue.

**Mitigation.** Tune the timeout. That is all — it is a pure tradeoff, not a bug.

**Residual risk.** You are trading steady-state latency against failover latency with
one number. Measure the curve and present it; the graph is a better artifact than any
single throughput figure.

## 11. Backpressure and the noisy neighbour

**Mechanism.** Workflows start faster than they execute, queue depth grows unbounded,
p99 goes vertical. Worse, one caller's 500,000-workflow batch starves everyone sharing
those shards.

**Mitigation.** Per-caller rate limits on starts, admission control, bounded task
queues, and reporting **schedule-to-start latency** as the saturation signal rather
than end-to-end latency.

Knowing that schedule-to-start is the metric that tells you whether you are
worker-starved — as opposed to store-starved — is a real operational detail that
lands well.

**Residual risk.** Fixed shard count means hot shards cannot be rebalanced without a
migration. Accept it and document the shard count as a deploy-time decision.

## 12. Lost `sideEffect()` value

**Mechanism.** `Workflow.sideEffect(() -> randomDiscount())` runs the lambda and
writes the result as a `MarkerRecorded`. If the worker crashes after running the lambda
but before the marker commits, the next attempt runs it again and may get a different
value.

**Mitigation.** None complete. Document that `sideEffect` is at-least-once and that
anything with a real external effect belongs in an activity, not a side effect.

**Residual risk.** Users will reach for `sideEffect` because it is convenient. The API
docs need a prominent warning, and the name itself is a trap worth calling out.
