# Crash-recovery demo Implementation Plan

**Goal:** one script that, from a fresh clone (Docker + Java 21), kills a worker and then the server mid-workflow and proves the workflow completes, completed steps were not re-run, and the interrupted step's two attempts carried the same idempotency key with one applied effect.

**Architecture:** `demo/crash-recovery.sh` (bash, curl, jq) starts Postgres (docker, unique name), the server bootJar, `DemoDownstream` (new, dwe-examples main) and `WorkerMain`, all by recorded PID. No engine change: new example code only (`FulfilmentWorkflow`: takePayment -> reserveStock -> sendConfirmation, startToClose 5 s, 3 attempts).

**Tech stack:** Java 21, JDK `HttpServer` (no new dependency), bash.

## Global constraints
- No change to dwe-server write paths; an engine bug found means stop and show.
- Both server launches use `--dwe.shard.lease-ttl=8s`.
- Waits are conditions with deadlines; on failure print server, worker, downstream logs.
- Stop only PIDs/container the script started.
- Assertions: S1 step2 calls==2 (kill while in flight), steps 1,3 calls==1, step2 keys equal, step2 effects==1. S2 steps 1,3 calls==1, step2 calls 1 or 2 (printed with the reason), step2 effects==1.

## Tasks
1. `DemoDownstream` (test first): records calls (path, key, attempt), applies effects deduplicated by key (`--dedupe=false` applies every call), holds the first call to a path until released; GET /__calls, /__effects, POST /__release.
2. `FulfilmentWorkflow`/`Impl`, `FulfilmentActivities`/`Impl` (test first): each activity posts `key attempt` from `Activity.idempotencyKey()/attempt()`; options test: maxAttempts >= 2, startToClose <= 5 s.
3. `WorkerMain` registers the new workflow and activities; Gradle `demoDist` copies the worker runtime classpath to `dwe-examples/build/demo/lib`.
4. `demo/crash-recovery.sh` with the two scenarios; break-once run with `--dedupe=false` (env `DEMO_DOWNSTREAM_ARGS`) must exit non-zero.
5. Fresh-clone run in a temp dir; 5 runs from clean state; README top; 07-progress; handsoff; review; final `clean test`.
