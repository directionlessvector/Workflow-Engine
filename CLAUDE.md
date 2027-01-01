# CLAUDE.md — agent context for this repo

Read this first, every session. It is the project's memory.

**Before exploring code, read §2.** This repo has a graphify knowledge graph; the
graph comes before grep.

## What this is

A durable workflow engine in Java: multi-step processes that survive crashes by
replaying an append-only event history. A minimal Temporal.

Stack: Java 21, Spring Boot 3, PostgreSQL (source of truth), Kafka (task transfer),
AWS (ECS/MSK/RDS/S3), Terraform.

This is a **resume and interview project**. Correctness arguments and measured
tradeoffs matter more than feature count. When choosing between one more feature
and one more invariant test, choose the test.

---

## 1. Invariants — never violate these

These are the project. Any change that breaks one is wrong even if tests pass.
If a superpowers subagent proposes a change that touches one of these, it stops
and asks rather than proceeding.

1. **Workflow code is a pure function of its history.** No I/O, no wall clock, no
   `Math.random()`, no `UUID.randomUUID()`, no unordered-collection iteration, no
   raw threads in workflow code. Use `Workflow.now()`, `Workflow.randomUUID()`,
   `Workflow.sleep()`, `Workflow.newRandom()`.
2. **Every history append is conditional on the shard's `range_id`** (fencing) **and on the
   execution's `next_event_id`** (optimistic concurrency). Every other state change (activity
   state, timers, retry bookkeeping) is fenced on `range_id` and conditional on its own row.
   A write without its conditions is a bug, no exceptions.
3. **History append and outbound task row go in the same transaction.** Never
   publish to Kafka inside a DB transaction; never publish before commit.
4. **Activities get a stable idempotency key** derived from
   `(run_id, scheduled_event_id)` — identical across every attempt. Never fold
   `attempt` into the key.
5. **A command that mismatches history fails the workflow task; it never gets
   appended.** A corrupt history is unrecoverable; a failed task is retryable.
6. **Workflow task failures retry forever with backoff and never fail the
   workflow.** Activity failures exhaust a retry policy and then fail the workflow.
   These are deliberately opposite. Do not "fix" this.
7. **`Workflow.now()` returns the timestamp recorded in the history event**, not
   the worker's wall clock. Workflow time is a property of the log.
8. **Correctness over throughput.** Never relax a conditional write or widen a
   lease to make a benchmark look better.

---

## 2. graphify

> Generated block — graphify rewrites it. Do not reword it; put project-specific
> notes in §2a below instead.

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

Rules:
- When graphify-out/graph.json exists, use the graph before your first grep, search or source-file read for a codebase question, and put this rule in every subagent prompt that explores code. For a precise structural lookup, run a terse `file:line` command — `graphify def NAME`, `graphify callers NAME` / `graphify callees NAME` (add `--depth 3` for callers of callers), `graphify chain FROM TO`, `graphify importers FILE`, `graphify tests NAME`, or `graphify outline FILE`; `callers` already cross-checks with rg, so do not grep again to confirm. Use `graphify query "<question>"` for a broad question about how a feature spans files. Read raw files only for the lines these commands point to. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. When the answer is under a Markdown heading, `graphify section "<heading>"` prints that section's text, so the .md need not be opened. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, run `graphify update .` to keep the graph current (AST-only, no API cost).
- graphify-out/ is generated and gitignored (ADR-032): it is rebuilt locally with `graphify update .` and never committed.

### 2a. graphify notes for this repo

- **Until Phase 1 lands there is almost no code**, so `graphify-out/graph.json` may not
  exist yet and the rules above are inert by their own condition. Build the graph
  once `dwe-common` and `dwe-server` have real types; do not build it over an empty
  skeleton.
- The queries worth reaching for first in this codebase:
  - `graphify callers HistoryStore.appendEvents` — every path that writes history.
    Invariant 2 means **every** caller must pass a `range_id`; this is the audit.
  - `graphify chain StartWorkflowRequest WorkflowExecutionStarted` — the first-append
    transaction end to end.
  - `graphify callees WorkflowReplayer.replay` — the replay path, which is where
    invariant 1 lives.
  - `graphify importers dwe-common/.../Event.java` — confirms the SDK/server boundary
    in §3 has not been crossed.
  - `graphify tests IdempotencyKey` — invariant 4 is only real if it has tests.
- `docs/` is prose, not source. For a question answered by a doc heading, use
  `graphify section "<heading>"` rather than opening the file — e.g.
  `graphify section "The invariants"` for the I1–I7 list in `docs/05-testing.md`.
- `graphify update .` after code changes, in the same session as the change.

---

## 3. superpowers

The plugin is enabled (`superpowers@claude-plugins-official`). It supplies the
*process*: brainstorming, planning, TDD, debugging, subagent development with code
review. This file supplies the *project*: invariants, boundaries, conventions.
Keep that division — do not restate superpowers' workflow here, and do not let a
superpowers skill override §1.

**Plans live in `docs/superpowers/plans/`.** That is the plugin's own directory and
it coexists with the numbered `docs/NN-*.md` set:

| Path | Owner | Purpose |
|---|---|---|
| `docs/NN-*.md` | this repo | durable reference: architecture, invariants, phases, ADRs |
| `docs/superpowers/plans/` | superpowers | per-task plans, transient |
| `docs/07-progress.md` | this repo | the dated log of what actually happened |

A plan in `docs/superpowers/plans/` is working state. When it completes, the durable
outcome goes to `docs/07-progress.md` and any architectural decision goes to
`docs/06-decisions.md` as a new ADR. Do not let plans become the project's memory —
they are not read at session start, this file and the numbered docs are.

**Subagent prompts must carry the graphify rule.** Superpowers leans on subagents for
development-with-code-review, and a subagent starts cold: it has this file but not
this session's reasoning. Every subagent prompt that explores code includes the
graphify rule from §2 verbatim, plus the invariants from §1 that its task touches.
A subagent that greps its way through the history-write path will miss callers the
graph would have found.

**Skill-to-phase fit** (phases are in `docs/04-phases.md`):

| Phase | Reach for |
|---|---|
| 0–1 | TDD — Phase 1's exit criterion is already an assertion, so write it first and let it fail |
| 2 | TDD + debugging — non-determinism detection is hard to get right by inspection |
| 3 | brainstorming before coding — fencing has a correct design and three plausible wrong ones |
| 4 | subagent development with code review — the simulation harness is separable work |
| 5–6 | plain execution; these phases are measurement, not design |

The phase exit criteria were written as assertions on purpose. That makes them
test-first targets rather than acceptance prose, which is exactly what the TDD skill
wants as input.

---

## 4. Module layout

| Module | Owns | Must not depend on |
|---|---|---|
| `dwe-common` | Event and command types, serialization, IDs | anything |
| `dwe-server` | Frontend API, history service, matching, timer + transfer processors | `dwe-sdk` |
| `dwe-sdk` | Worker, deterministic executor, `Workflow`/`Activity` APIs | `dwe-server` |
| `dwe-sim` | Deterministic simulation harness | — |
| `dwe-examples` | Demo workflows (order fulfilment) | `dwe-server` internals |
| `dwe-loadtest` | k6 / Gatling | — |
| `infra` | Terraform | — |

`dwe-sdk` and `dwe-server` talk only over the wire contract in `dwe-common`.
If you find yourself importing a server package into the SDK, stop.
Verify with `graphify importers` rather than by reading import blocks.

---

## 5. Conventions

- Package root `dev.dwe`. Module roots: `dev.dwe.common`, `dev.dwe.server`,
  `dev.dwe.sdk`, `dev.dwe.sim`.
- Java 21, records for all event and command payloads, sealed interfaces for the
  event and command hierarchies.
- No Lombok. Records and explicit constructors.
- Flyway migrations in `dwe-server/src/main/resources/db/migration`, never edited
  after commit — add a new one.
- All SQL is explicit; use JDBC templates, no JPA for the history path. JPA's
  flush ordering fights the conditional-write pattern.
- Time in the DB is `TIMESTAMPTZ`, in Java is `Instant`. Never `LocalDateTime`.
- Tests: JUnit 5, Testcontainers for Postgres. No mocked database on the
  history path — the conditional writes are the thing under test.
- Logs: structured, always include `shard_id`, `workflow_id`, `run_id`,
  `range_id` where relevant. Fencing rejections log at WARN with both range ids.

---

## 6. Where things live

| Looking for | Go to |
|---|---|
| How a symbol relates to the rest of the code | `graphify` (§2), not grep |
| Why a design is the way it is | `docs/06-decisions.md` |
| What breaks and why | `docs/03-failure-modes.md` |
| Schema and conditional-write SQL | `docs/02-data-model.md` |
| What to build next | `docs/04-phases.md` |
| What is already built | `docs/07-progress.md` |
| The invariant tests | `docs/05-testing.md` |
| The current task's plan | `docs/superpowers/plans/` |

---

## 7. Working rules for the agent

- **Use graphify before grep** for any question about how code connects. §2 is not
  advisory.
- **Run `graphify update .`** in the same session as any code change.
- **Update `docs/07-progress.md` at the end of any session that changed code.**
  One dated entry: what was built, what was measured, what is now broken.
- **Any architectural change gets an ADR** appended to `docs/06-decisions.md`,
  including the option that was rejected and why. A superpowers plan is not an ADR —
  the plan is how, the ADR is why.
- **Never commit a benchmark number that was not actually produced by a run.**
  Placeholders stay as `TBD` until a real run fills them.
- When adding a workflow-visible API to the SDK, check it against invariant 1
  before writing it. If it can return a different value on replay, it needs a
  marker event.
- Prefer deleting a half-built feature over leaving it behind a flag.
- Do not add a dependency without an ADR line saying what it replaced.
- `graphify-out/` is gitignored (ADR-032), so it does not appear in diffs. Rebuild it
  with `graphify update .`; do not commit it.

## 8. Current focus

Phases 0 to 3 are built and accepted (Phase 3 closed: ADR-027, Kafka deferred and still planned). Phase 4 (chaos and deterministic simulation) is in progress: the plan is
`docs/superpowers/plans/2026-12-30-phase-4.md`, checkpoints S0 (engine seams, fingerprint, ADR-028/029) S1 (no wall-clock dependence, seeded driver, checkers, planted bugs) are built; S2a (O1 attempts, late/duplicate answers, mid-run I4, I2, a rare planted bug) is built and awaits review; S2b (faults, I5) and S2c (clock skew, ADR-030 clamp) are built; S3 and S4 (10,000-workflow runs, real-process chaos under the checkers, nightly workflow) are built; Phase 4 awaits final review. Phase 5 has not started.
`handsoff.md` at the repo root says where the last session stopped. The graph exists (`graphify-out/`); run `graphify update .` after code changes.
