# 08 — Interview notes

How to talk about this. The project is only worth what you can explain in the room.

> **Status as of 2027-01-01.** Phases 0 to 4 are built and their exit criteria are met (Phase 4's 10,000-workflow one by runs, not by a test); the claims ledger
> below says which test or run proves each one. **Not built or measured:** Kafka (deferred, ADR-027), AWS and
> Terraform, `ContinueAsNew`, rate limits and the sticky cache (Phase 5), load numbers (Phase 6), a network
> partition between a server and the database, clock skew that times out a held task. Every claim that is not
> yet true carries a **[TARGET · Phase N]** tag naming the phase whose exit criterion will prove it.
>
> **The rule:** do not say a tagged sentence out loud, or put it on a resume, until its
> tag is gone. Remove a tag only when the named exit criterion passes and the evidence
> is in `07-progress.md`. Every number is from a run on one machine (Apple M4, 10 cores, 16 GB, macOS, Java 21,
> PostgreSQL 16 in a container, all on one host) and says so; say that with the number.

## Claims ledger

| Claim | Proven by | Evidence |
|---|---|---|
| A worker killed mid-workflow resumes and the activity ran once | Phase 1, exit 2 | **Proven 2026-12-29, for a kill between activities** by `WorkerKillTest`: SIGKILL of the worker after `charge` completed, a second worker finishes the run, and the downstream (in the test process) saw `charge` once. The kill lands with nothing in flight: a kill mid-activity or mid-workflow-task needs Phase 2's timeouts and is not covered. See `07-progress.md` |
| The fence is a lock: acquire blocks while a history write is open | Phase 1, exit 3 | **Proven 2026-12-29** by `ShardFencingTest`: with a start open at commit, B's acquire is seen waiting on a `Lock` in `pg_stat_activity` and returns only after A commits; the same scenario fails against the single-`UPDATE` join and the autocommit fence. See `07-progress.md` |
| Non-determinism is detected and history stays valid | Phase 2, exit 1 | **Proven 2026-12-30** by `Phase2ExitTest.exit1`: a workflow that branches on `Math.random()` (and puts the value in an activity input) has its replayed task fail with `NonDeterminismException`; the history is dense, ends at the single recorded `WorkflowTaskFailed`, holds one scheduled activity per completed task, and does not grow across further retries. With divergence detection disabled the test goes red. |
| Activity failures exhaust retries, then fail the run | Phase 2, exit 2 | **Proven 2026-12-30** by `Phase2ExitTest.exit2`: three downstream calls (`maximumAttempts` 3), one `ActivityTaskStarted(attempt=3)`, `WorkflowExecutionFailed` carrying the original "card declined". With retries disabled it goes red. |
| All retries of one activity share one idempotency key | Phase 2, exit 4 | **Proven 2026-12-30** by `Phase2ExitTest.exit4`: the downstream, in the test process, saw attempts 1, 2, 3 with one key, equal to `(run id, scheduled event id)`. Folding the attempt into the key turns it red. |
| Workflow task failures retry forever with backoff, run stays RUNNING, completes after the fix | Phase 2, exit 5 | **Proven 2026-12-30** by `Phase2ExitTest.exit5`: `state` sampled as 0 throughout, delays between the first four consecutive failures grew roughly 1 s, 2 s, 4 s (asserted as each at least 1.5x the last), one `WorkflowTaskFailed` in history, and a second worker with the fixed code completes the run. A constant backoff turns it red. |
| A 5 s sleep survives a worker restart; fired minus started >= 5 s | Phase 2, exit 3 | **Proven 2026-12-30** by `Phase2ExitTest.exit3`: the worker is SIGKILLed after `TimerStarted`, another finishes the run, `TimerFired` is at least 5 s after `TimerStarted`. A timer that fires at once turns it red. |
| A worker killed mid-activity: the downstream is called again with the same key | Phase 2, beyond the exits | **Proven 2026-12-30** by `Phase2ExitTest.exit6`: the call is in flight when the worker is SIGKILLed, start-to-close expires, the retry on another worker calls the downstream again; at least two calls, one distinct key. |
| A killed server loses neither an activity retry nor a user timer | Phase 2, beyond the exits | **Proven 2026-12-30** by `Phase2ExitTest.exit7`: SIGKILL with both timer rows pending, restart on the same database (after the dead lease lapses), both runs finish; the retry ran as attempt 2. With the startup timer reload removed it goes red. |
| Timers due at the same instant respect the per-shard limit and none fires early | Phase 5, exit 4 | TBD |
| A stale shard owner's write is rejected after a pause | Phase 3, exit 1 | **Proven 2026-12-30** by `SplitBrainTest` (the write is rejected by the database fence, nothing appended, `SHARD_LOST` logged with both range ids) and `FrozenOwnerTest` (an owner frozen mid-write loses its session within the idle-in-transaction timeout and failover is not blocked). See `07-progress.md` |
| Invariants I1–I7 hold under random faults at 10,000 workflows | Phase 4, exit 1 | **Measured 2027-01-01 by runs, not by a test:** four runs of 10,000 workflows on 2 servers x 3 shards (three with all seven fault kinds, one without clock skew and the two takeover faults), 40,393 workflow runs, 0 violations, all quiescent, 85.8 to 91.4 ms per workflow, about 15 minutes each, on the M4 machine above; injections by kind in `07-progress.md`. Not 10,000 real processes: one driver thread calling the real services over a real Postgres. Real processes: `ChaosUnderCheckTest` (2 servers, 2 workers, seeded kill/freeze/thaw/restart script, I1, I3, I4, I6, I7 and I2; 5 of 5 green; I5 not available there; timing not reproducible from the seed) |
| A failure reproduces from its seed | Phase 4, exit 2 | **Proven 2027-01-01** by `PlantedBugReproducesFromItsSeedTest`: a bug planted from outside (a test-only proxy; production code has no switch, `PlantedBugIsTestOnlyTest`), seed 5 fails twice with the same violation text, history fingerprint and trace hash, passes without the bug, and the printed `reproduce:` line, run as printed, fails the same way. Clean seeds are pinned by `PinnedRunsUnchangedTest` |
| A history a past build stored still replays against today's workflow classes | Phase 4, exit 3 | **Proven 2027-01-01** by `ReplayCompatibilityTest` over five committed histories recorded from the real engine (`:dwe-sim:recordHistories`); swapping two activities in `OrderWorkflowImpl` fails the test naming `order-happy-path.json`. `RecordingIsDeterministicTest` checks a re-recording is byte-identical |
| A 100,000-iteration loop completes via `ContinueAsNew` | Phase 5, exit 2 | TBD |
| Throughput and latency figures | Phase 6 (saturation behaviour: Phase 5, exit 3) | TBD |

---

## The 90-second pitch

> Multi-step business processes — charge, reserve stock, ship, notify — break badly
> when a server dies halfway through. You end up charged but not shipped. Teams patch
> it with status columns and cron sweepers, and it stays buggy.
>
> I built a durable execution engine for it. Workflow code is written as ordinary
> sequential Java, but the engine records every step to an append-only history in
> Postgres. After a crash, a different worker replays that history: each completed step
> returns its stored result instead of running again, so execution fast-forwards to
> exactly where it died and continues. I test that with real processes and SIGKILL: a
> worker killed between two activities, a worker killed in the middle of one, a worker
> killed during a five-second sleep, and the server itself killed with an activity retry
> and a timer pending. Every one of those runs finishes.
>
> The interesting problems were the ones replay creates. Workflow code has to be
> deterministic, so on every replay the worker compares what the code does with what
> history recorded, and any divergence fails the workflow task without touching the
> history. Side effects can still duplicate in the window between doing something and
> recording it, so the engine hands every activity a stable idempotency key, the same on
> every retry. When I kill a worker in the middle of a downstream call, the downstream
> sees the call twice with one key. And a shard has a single writer at a time: every
> history write checks the shard's lease token under a shared lock, so a new owner cannot
> take over between a write's check and its commit.
>
> A bug in workflow code and a failing activity are handled in opposite ways on purpose.
> A workflow task that keeps failing retries forever with growing backoff and the run
> stays alive until the code is fixed. An activity exhausts its retry policy and then
> fails the run with its original cause.

Then stop. Let them pick the thread.

**Not in the pitch until proven.** These are the sentences that were cut because no test proves them yet:

- Anything about AWS, Kafka, throughput or latency under load. None of it is built or measured.
- "10,000 processes killed": the 10,000-workflow runs are a simulation (one driver thread, real services, real Postgres). The real-process test runs 12 workflows.

---

## The threads they will pull, and the answers

**"How do you get exactly-once?"**

You don't. Exactly-once execution does not exist — there is no ordering of "do the side
effect" and "record that you did it" that survives a crash between them. What you get is
at-least-once delivery plus an idempotent receiver. The engine's job is to supply a key
that is stable across every retry, derived from `(run_id, scheduled_event_id)` and
explicitly excluding the attempt number. Whether the
effect is truly once depends on the downstream honouring that key.

**"What if two workers both think they own a shard?"**

That is the GC-pause scenario, and it's the reason I used fencing tokens rather than a
lock. A lock tells you that you *had* ownership; it cannot stop a paused process from
writing after its lease expired. So the lease carries a monotonically increasing
`range_id` that every write transaction checks first, under a shared lock on the shard
row held until commit. A new owner's acquire needs the exclusive lock, so it cannot
commit between a write's check and its commit. (Proven in Phase 1 by the two-connection
test: an acquire blocks while a write is open, and the same test fails against the join and
autocommit versions.) The stale owner fails the check and
shuts itself down: a stale owner's write is rejected by the database fence (`SplitBrainTest`), and an owner frozen
mid-write loses its session and the shard fails over (`FrozenOwnerTest`). (A plain read of the token is not enough: under READ COMMITTED the new owner
can commit in the gap. That was my first design, and ADR-013 is why it changed. This part
is true today: it is in the docs.)

The nuance worth adding: that protects the log, not the world. Before its write failed,
the zombie may already have dispatched an activity that a worker executed. So fencing
gives you a correct state machine and idempotency keys give you correct effects — you
need both, and conflating them is the common mistake.

**"How do you handle a bug in workflow code?"**

Opposite to activity failures, deliberately. A workflow task failure retries forever
with backoff and leaves the run stalled but alive, because a code bug is fixable and
failing 10,000 live business processes over a null pointer is worse than stalling them
until a patch ships. An activity failure exhausts its retry policy and then fails the
run, because that's the outside world saying no, which is information the workflow needs.
Both behaviours are tested against real processes: an always-failing activity fails the run
with its original cause after its attempts, and a workflow task that always throws keeps
retrying with growing backoff, the run stays `RUNNING`, and it completes once the code is fixed.

**"What breaks at scale?"**

History growth, first. Replay is O(events), so a workflow looping 100,000 times gets
slower until it can't finish inside a task timeout. I capped events per run and used
`ContinueAsNew`, which starts a fresh run carrying state forward with an empty history.
It's not transparent — the workflow author has to structure for it.
**[TARGET · Phase 5, exit 2: limits and `ContinueAsNew` are not built.]**

Second, timer herds. 100,000 workflows sleeping until midnight all wake at once, so
timers are specified as late-but-never-early, and the timer processor is built that way: it
reloads from the `timer_tasks` table after a restart, which a killed-server test exercises.
Rate-limiting the herd per shard with jitter is not built. **[TARGET · Phase 5, exit 4: the rate limit and jitter.]**

**"How do you deploy a change to workflow code?"**

This is the hardest part and I'll be honest that I documented it rather than fully
building it. Three strategies: version markers in code, which leaves permanent `if
(version == 1)` branches; build-ID pinning, which means keeping old workers alive until
old runs drain, potentially for weeks; or drain-and-cut-over, which costs deployment
velocity. I built the marker plumbing that makes the first possible: `Workflow.sideEffect`
records its value as a marker in history and a replay reads the recorded value back, and the
server turns a `RecordMarker` command into a `MarkerRecorded` event. That is tested at the SDK
level and in the server's command applier; no test runs a marker through a real server and
worker, and there is no versioning API on top of it. **[TARGET · versioning: not built.]**
There's no clean answer, and claiming otherwise would be the wrong signal. The strategies
themselves are documented, not built: see failure mode 8 and ADR-011.

**"What would you do differently?"**

Static bytecode analysis for determinism. Runtime detection only catches divergence on
the replay where it happens, so a latent non-determinism can sit in production for
weeks. Temporal does it at the bytecode level. I chose the chaos suite over that with
the time I had, and I'd stand by the prioritisation, but it's the real gap.
The chaos suite now exists (the simulation and `ChaosUnderCheckTest`, see the ledger); it finds
non-determinism in the engine, not latent non-determinism in a user's workflow code, so the gap I named stands.

---

### "What did the simulation actually find?"

The lost timer. **How found:** the fault `COMMIT_EXC` makes a commit succeed and then throw, which is what a dropped connection after PostgreSQL applied the commit looks like. On seed 1 with 20 workflows, 12 runs never finished. **Symptom:** a workflow-task or activity poll whose response was lost left a started task whose timeout row was in `timer_tasks` but in no one's memory; the outbox was empty, so no worker had the task and nothing would ever time it out. I1 and O1 went red; I4 stayed green because the row existed, which is a fact about I4 worth saying out loud. **Cause:** the services publish to memory only after the store call returns normally. Outbox rows have a periodic scan that finds them again; timer rows were re-read only when a shard was adopted. **Fix (ADR-031):** a periodic, write-free rescan of overdue timer rows that schedules what the heap does not hold, safe because firing a timer twice is harmless for every kind (`DoubleFireTest`). I audited every other in-memory effect that runs after a store call and found none without a recovery. **What it taught about the tests:** the bug is invisible when the takeover faults (`OWNER_DROP`, `STALE_CONTEXT`) or clock skew are on, because those reload or mask it, so the long runs include one seed without them; and when I skipped the timer reload in the real-process test, it still passed until I also turned the rescan off, which is the rescan doing its job as a second line of defence.

### "How do you know the checkers can fail?"

Each one has a planted bug (`dwe-sim/tools/plant.py` patches the server source, runs a seed search and restores it) or a corrupt-data test. The planted stale-attempt bug is also applied from outside the server (a test-only proxy), so a regression seed runs on every push: `PlantedBugReproducesFromItsSeedTest`. One plant (`attempt-check-removed`) is never caught: another check masks it, and that is recorded, not hidden.

## Whiteboard sequence

If asked to draw it, go in this order and stop after each to check they're with you:

1. Two boxes: workflow code (deterministic, replayed) and activity code (side effects,
   retried). Say the contract: *workflow code is a pure function of its history.*
2. The history as a list of events. Walk `placeOrder` through: started, task scheduled,
   activity scheduled, activity completed.
3. The loop: worker replays, emits commands, server validates and appends. Emphasise
   that the server doesn't know what comes next.
4. The crash: show replay returning stored results and fast-forwarding.
5. Only then the hard parts, picking whichever they seem interested in.

Do not start at the shard diagram. Starting with infrastructure before the replay idea
loses the room.

Say "this is how it works" for steps 1–4: the replay loop is built and its kill tests pass. Say
"this is the design" for anything about multiple shards, failover or Kafka.

---

## Resume bullets

**Draft only. Not usable until the tags are gone.** Fill every placeholder from a real
run, and say what hardware produced it. If a bullet cannot be completed, drop it.

> **Durable Workflow Engine** — Java 21, Spring Boot, PostgreSQL
>
> Add Kafka only after Phase 3 ships, and AWS only after Phase 6 ships. Both are on the
> cut list in `04-phases.md`.
>
> - Built a durable execution engine that runs multi-step processes as replayable event
>   histories, sustaining `<N>` workflows/sec and `<M>` activities/sec with p99
>   schedule-to-start latency of `<X>` ms on `<hardware>`.
>   **[TARGET · Phase 6 load test]**
> - Made activity side effects safe under worker and coordinator failure using
>   lease-fenced shard writes, transactional-outbox task dispatch, and stable
>   per-activity idempotency keys, so a downstream that honours the key applies each
>   effect once. (Proven: the key, the outbox, the worker and server kill tests, and failover of a stale owner;
>   see the ledger.)
> - Validated with a seeded deterministic simulation harness injecting worker kills,
>   lease expiries, clock skew and duplicate deliveries: four runs of 10,000 workflows and 67,209 injected
>   faults in the three all-fault runs, 0 violations of the state-machine invariants (I1 to I7 and an
>   exact-outcome check), on one Apple M4 laptop against a local PostgreSQL; a failure is reproducible from
>   its seed (`PlantedBugReproducesFromItsSeedTest`). The real-process layer is 12 workflows, not 10,000.

Pick two of the three for the resume; keep the third for the cover letter or the
conversation.

*Wording note:* the second bullet used to say "guaranteed exactly-once effects". That
contradicts ADR-005 and the rule below. The engine guarantees a stable key, not
exactly-once effects, so the bullet says what the engine guarantees and what depends on
the downstream.

---

## One-liners worth having ready

- *"Replay isn't the recovery path, it's the normal path — which is why recovery is
  well-tested by construction."* The kill tests in the ledger exercise exactly that path.
- *"Fencing tokens give you a correct state machine; idempotency keys give you correct
  effects."*
- *"Schedule-to-start latency is the saturation signal. If it climbs, you're
  worker-starved, not store-starved."* **[TARGET · Phase 5, exit 3, demonstrates it.]**
- *"A test that fails without a reproducible seed is a test that gets ignored."*

---

## What not to do

- Don't say a **[TARGET]** sentence until its tag is gone. An unbuilt feature stated as
  done is the fastest way to lose a room, and the follow-up question is always "show me".
- Don't call it "a Temporal clone". Call it a minimal durable execution engine and name
  what you left out. Overclaiming invites a question you can't answer.
- Don't lead with the tech stack. Lead with the charged-but-not-shipped problem.
- Don't quote a throughput number without saying what hardware produced it.
- Don't claim exactly-once. It's the fastest way to lose credibility with anyone who
  has operated a queue.
