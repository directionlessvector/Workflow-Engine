# 08 — Interview notes

How to talk about this. The project is only worth what you can explain in the room.

---

## The 90-second pitch

> Multi-step business processes — charge, reserve stock, ship, notify — break badly
> when a server dies halfway through. You end up charged but not shipped. Teams patch
> it with status columns and cron sweepers, and it stays buggy.
>
> I built a durable execution engine that solves it generically. Workflow code is
> written as ordinary sequential Java, but the engine records every step to an
> append-only history. After a crash, a different worker replays that history: each
> completed step returns its stored result instead of running again, so execution
> fast-forwards to exactly where it died and continues. To the user's code, the crash
> never happened.
>
> The interesting problems were the ones replay creates. Workflow code has to be
> deterministic, so I built runtime divergence detection. Side effects can still
> duplicate in the window between doing something and recording it, so the engine hands
> every activity a stable idempotency key. And two processes can both think they own a
> shard after a GC pause, so every write is fenced with a lease token checked in the
> database.
>
> I validated it with a seeded simulation harness that kills workers and shard owners at
> random — 10,000 workflows, several hundred induced failures, zero invariant
> violations, and any failure reproduces exactly from its seed.

Then stop. Let them pick the thread.

---

## The threads they will pull, and the answers

**"How do you get exactly-once?"**

You don't. Exactly-once execution does not exist — there is no ordering of "do the side
effect" and "record that you did it" that survives a crash between them. What you get is
at-least-once delivery plus an idempotent receiver. The engine's job is to supply a key
that is stable across every retry, derived from `(run_id, scheduled_event_id)` and
explicitly excluding the attempt number. Whether the effect is truly once depends on the
downstream honouring that key.

**"What if two workers both think they own a shard?"**

That is the GC-pause scenario, and it's the reason I used fencing tokens rather than a
lock. A lock tells you that you *had* ownership; it cannot stop a paused process from
writing after its lease expired. So the lease carries a monotonically increasing
`range_id` that is checked in the `WHERE` clause of every write. The stale owner's write
affects zero rows and it shuts itself down.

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

**"What breaks at scale?"**

History growth, first. Replay is O(events), so a workflow looping 100,000 times gets
slower until it can't finish inside a task timeout. I capped events per run and used
`ContinueAsNew`, which starts a fresh run carrying state forward with an empty history.
It's not transparent — the workflow author has to structure for it.

Second, timer herds. 100,000 workflows sleeping until midnight all wake at once, so
firing is rate-limited per shard with jitter, and timers are specified as
late-but-never-early.

**"How do you deploy a change to workflow code?"**

This is the hardest part and I'll be honest that I documented it rather than fully
building it. Three strategies: version markers in code, which leaves permanent `if
(version == 1)` branches; build-ID pinning, which means keeping old workers alive until
old runs drain, potentially for weeks; or drain-and-cut-over, which costs deployment
velocity. I built the marker plumbing that makes the first possible. There's no clean
answer, and claiming otherwise would be the wrong signal.

**"What would you do differently?"**

Static bytecode analysis for determinism. Runtime detection only catches divergence on
the replay where it happens, so a latent non-determinism can sit in production for
weeks. Temporal does it at the bytecode level. I chose the chaos suite over that with
the time I had, and I'd stand by the prioritisation, but it's the real gap.

---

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

---

## Resume bullets

Fill the numbers from real runs. Placeholders read worse than no bullet.

> **Durable Workflow Engine** — Java 21, Spring Boot, PostgreSQL, Kafka, AWS
>
> - Built a durable execution engine that runs multi-step processes as replayable event
>   histories, sustaining **N** workflows/sec and **M** activities/sec with p99
>   schedule-to-start latency of **X** ms.
> - Guaranteed exactly-once effects under worker and coordinator failure using fencing
>   tokens on leased shards, transactional-outbox task dispatch, and stable per-activity
>   idempotency keys.
> - Validated with a seeded deterministic simulation harness injecting worker kills,
>   lease expiries, and duplicate deliveries: **10,000** workflows, **N** induced
>   failures, zero violations of seven state-machine invariants, with every failure
>   reproducible from its seed.

Pick two of the three for the resume; keep the third for the cover letter or the
conversation.

---

## One-liners worth having ready

- *"Replay isn't the recovery path, it's the normal path — which is why recovery is
  well-tested by construction."*
- *"Fencing tokens give you a correct state machine; idempotency keys give you correct
  effects."*
- *"Schedule-to-start latency is the saturation signal. If it climbs, you're
  worker-starved, not store-starved."*
- *"A test that fails without a reproducible seed is a test that gets ignored."*

---

## What not to do

- Don't call it "a Temporal clone". Call it a minimal durable execution engine and name
  what you left out. Overclaiming invites a question you can't answer.
- Don't lead with the tech stack. Lead with the charged-but-not-shipped problem.
- Don't quote a throughput number without saying what hardware produced it.
- Don't claim exactly-once. It's the fastest way to lose credibility with anyone who
  has operated a queue.
