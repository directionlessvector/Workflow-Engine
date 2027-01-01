#!/usr/bin/env bash
# Crash-recovery demo. From a fresh clone with Docker and Java 21:   ./demo/crash-recovery.sh
#
# Scenario 1 kills a worker (SIGKILL) while step 2 of 3 is in flight; scenario 2 kills the server the same way.
# Both must end COMPLETED, with steps 1 and 3 run exactly once and the interrupted step's attempts sharing one
# idempotency key and producing one effect. Exit status is non-zero if any of that fails.
# It stops only what it started: the PIDs it recorded and its own Postgres container.
#
# Environment: DEMO_DOWNSTREAM_ARGS=--dedupe=false   break the outside world's deduplication (the script must then fail)
set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOGS="$(mktemp -d "${TMPDIR:-/tmp}/dwe-demo.XXXXXX")"
LEASE_TTL=8s          # both server instances
COMPLETE_DEADLINE=${DEMO_COMPLETE_DEADLINE:-120} # seconds a workflow may take to complete after the kill
PIDS=()
CONTAINER=""
T0=$SECONDS

say() { printf '%s\n' "$*"; }
step() { printf '\n== %s\n' "$*"; }

dump_logs() {
  say ""; say "---- logs kept in $LOGS ----"
  for f in "$LOGS"/*.log; do [ -f "$f" ] || continue; say "---- tail of $(basename "$f") ----"; tail -n 25 "$f" || true; done
}
fail() { say ""; say "FAIL: $*"; dump_logs; exit 1; }
trap 'FAILED_LINE=$LINENO' ERR
trap 'rc=$?; [ $rc -ne 0 ] && [ -z "${FAILED_SAID:-}" ] && { say "FAIL: command failed (line ${FAILED_LINE:-?})"; dump_logs; }; cleanup; exit $rc' EXIT

alive() { kill -0 "$1" 2>/dev/null; }
cleanup() {
  set +e
  for pid in "${PIDS[@]:-}"; do
    [ -n "$pid" ] && alive "$pid" && kill "$pid" 2>/dev/null
  done
  local until=$((SECONDS + 10))
  for pid in "${PIDS[@]:-}"; do
    [ -n "$pid" ] || continue
    while alive "$pid" && [ $SECONDS -lt $until ]; do sleep 0.2; done
    alive "$pid" && kill -9 "$pid" 2>/dev/null
  done
  [ -n "$CONTAINER" ] && docker rm -f "$CONTAINER" >/dev/null 2>&1
  return 0
}

# wait_for "what" seconds command...   polls the condition; on deadline fails and shows the logs
wait_for() {
  local what=$1 secs=$2; shift 2
  local until=$((SECONDS + secs))
  until "$@"; do
    [ $SECONDS -lt $until ] || { FAILED_SAID=1; fail "timed out after ${secs}s waiting for: $what"; }
    sleep 0.2
  done
}

# ---------------------------------------------------------------- prerequisites
java_major() { "$1/bin/java" -version 2>&1 | sed -n '1s/.*version "\([0-9]*\).*/\1/p'; }
find_java21() {
  local c
  for c in "${JAVA_HOME:-}" "$( /usr/libexec/java_home -v 21 2>/dev/null || true)" /usr/lib/jvm/*21* /opt/homebrew/opt/openjdk@21 /Library/Java/JavaVirtualMachines/*21*/Contents/Home; do
    [ -n "$c" ] && [ -x "$c/bin/java" ] && [ "$(java_major "$c")" = "21" ] && { printf '%s' "$c"; return 0; }
  done
  return 1
}
JAVA_HOME_21="$(find_java21)" || { FAILED_SAID=1; say "FAIL: Java 21 not found. Set JAVA_HOME to a JDK 21 (JAVA_HOME=${JAVA_HOME:-unset}; the default java is: $(java -version 2>&1 | head -1 || echo none))."; exit 2; }
JAVA="$JAVA_HOME_21/bin/java"
command -v docker >/dev/null && docker info >/dev/null 2>&1 || { FAILED_SAID=1; say "FAIL: Docker is not available (is the daemon running?)"; exit 2; }
for tool in curl jq; do command -v "$tool" >/dev/null || { FAILED_SAID=1; say "FAIL: $tool is required"; exit 2; }; done

port_free() { ! (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
free_port() { local p; while :; do p=$((20000 + RANDOM % 20000)); port_free "$p" && { echo "$p"; return; }; done; }

say "java:   $JAVA ($("$JAVA" -version 2>&1 | head -1))"
say "host:   $(uname -sm), logs in $LOGS"

step "Build (server jar, worker classpath)"
JAVA_HOME="$JAVA_HOME_21" "$ROOT/gradlew" -p "$ROOT" -q :dwe-server:bootJar :dwe-examples:demoDist >"$LOGS/build.log" 2>&1 \
  || { FAILED_SAID=1; fail "build failed (see build.log)"; }
SERVER_JAR="$ROOT/dwe-server/build/libs/dwe-server.jar"
LIB="$ROOT/dwe-examples/build/demo/lib"
[ -f "$SERVER_JAR" ] && [ -d "$LIB" ] || { FAILED_SAID=1; fail "build produced no jar"; }

# ---------------------------------------------------------------- processes
step "Postgres"
CONTAINER="dwe-demo-$$-$RANDOM"
docker run -d --rm --name "$CONTAINER" -e POSTGRES_DB=dwe -e POSTGRES_USER=dwe -e POSTGRES_PASSWORD=dwe \
  -p 127.0.0.1::5432 postgres:16 >"$LOGS/postgres-id.log" 2>&1 || { FAILED_SAID=1; fail "docker run failed"; }
PGPORT="$(docker port "$CONTAINER" 5432/tcp | head -1 | sed 's/.*://')"
[ -n "$PGPORT" ] || { FAILED_SAID=1; fail "docker did not report a host port for the Postgres container"; }
pg_ready() { docker exec "$CONTAINER" pg_isready -h 127.0.0.1 -U dwe -d dwe >/dev/null 2>&1; }
wait_for "postgres to accept TCP connections" 90 pg_ready
say "postgres:16 in container $CONTAINER on 127.0.0.1:$PGPORT"

SERVER_PORT="$(free_port)"
SERVER_URL="http://127.0.0.1:$SERVER_PORT"
SERVER_N=0
start_server() { # leaves the new PID in SERVER_PID
  SERVER_N=$((SERVER_N + 1))
  "$JAVA" -Xmx256m -jar "$SERVER_JAR" \
    --server.port="$SERVER_PORT" --dwe.server.address="$SERVER_URL" \
    --spring.datasource.url="jdbc:postgresql://127.0.0.1:$PGPORT/dwe" --spring.datasource.username=dwe --spring.datasource.password=dwe \
    --dwe.matching.poll-timeout=2000ms --dwe.shard.count=4 --dwe.cluster.size=1 --dwe.shard.lease-ttl="$LEASE_TTL" \
    >"$LOGS/server-$SERVER_N.log" 2>&1 &
  SERVER_PID=$!; disown "$SERVER_PID"; PIDS+=("$SERVER_PID")
  say "server #$SERVER_N started, pid $SERVER_PID, lease-ttl=$LEASE_TTL"
}
server_healthy() { alive "$SERVER_PID" && curl -fs "$SERVER_URL/actuator/health" 2>/dev/null | grep -q '"UP"'; }

start_downstream() { # $1 = name; holds the first reserve-stock call; leaves DS_PID, DS_URL
  local port; port="$(free_port)"
  # shellcheck disable=SC2086
  "$JAVA" -Xmx64m -cp "$LIB/*" dev.dwe.examples.DemoDownstream --port="$port" --hold=/reserve-stock ${DEMO_DOWNSTREAM_ARGS:-} \
    >"$LOGS/downstream-$1.log" 2>&1 &
  DS_PID=$!; disown "$DS_PID"; PIDS+=("$DS_PID"); DS_URL="http://127.0.0.1:$port"
  wait_for "downstream $1 to listen" 30 curl -fs "$DS_URL/__calls" -o /dev/null
}
start_worker() { # $1 = worker id; leaves WORKER_PID
  "$JAVA" -Xmx128m -cp "$LIB/*" dev.dwe.examples.WorkerMain --server="$SERVER_URL" --downstream="$DS_URL" \
    --task-queue=orders --worker-id="$1" >"$LOGS/worker-$1.log" 2>&1 &
  WORKER_PID=$!; disown "$WORKER_PID"; PIDS+=("$WORKER_PID")
  say "worker $1 started, pid $WORKER_PID"
}
sigkill() { # $1 = pid, $2 = what
  kill -9 "$1"
  wait_for "$2 (pid $1) to be gone" 15 bash -c "! kill -0 $1 2>/dev/null"
  say "SIGKILL -> $2 (pid $1): dead"
}

# ---------------------------------------------------------------- workflow helpers
start_workflow() { # $1 = workflow id ; leaves RUN_ID. Retries while no server owns the shard yet.
  local body code
  body=$(jq -n --arg id "$1" '{workflowId:$id, workflowType:"fulfil", taskQueue:"orders", requestId:("req-"+$id),
          input:{orderId:$id, amountCents:4999}, runTimeout:null}')
  try_start() { code=$(curl -s -o "$LOGS/start.json" -w '%{http_code}' -H 'Content-Type: application/json' -d "$body" "$SERVER_URL/api/workflows") && [ "$code" = 200 ]; }
  wait_for "the server to accept the start of $1" 60 try_start
  RUN_ID=$(jq -r .runId "$LOGS/start.json")
}
history_json() { curl -fs "$SERVER_URL/api/workflows/$1/runs/$2/history"; }
completed() { history_json "$1" "$2" 2>/dev/null | jq -e '[.events[]|select(.type=="WorkflowExecutionCompleted")]|length==1' >/dev/null; }
closed_other() { history_json "$1" "$2" 2>/dev/null | jq -e '[.events[]|select(.type|test("WorkflowExecution(Failed|TimedOut|Terminated)"))]|length>0' >/dev/null; }
count_type() { history_json "$1" "$2" | jq "[.events[]|select(.type==\"$3\")]|length"; }
print_history() {
  say ""; say "history of $1 (run $2):"
  history_json "$1" "$2" | jq -r '.events[] | [.eventId, .type, (.activityType // "-"), (if .attempt then "attempt \(.attempt)" else "-" end),
      (if .scheduledEventId then "for #\(.scheduledEventId)" else "-" end), (if .workerId then "by \(.workerId)" else "-" end)] | @tsv' \
    | column -t -s "$(printf '\t')" | sed 's/^/  /'
}
calls() { curl -fs "$DS_URL/__calls"; }
effects() { curl -fs "$DS_URL/__effects"; }
n_calls() { calls | grep -c "^$1 " || true; }
n_effects() { effects | grep -c "^$1 " || true; }
reserve_in_flight() { [ "$(n_calls /reserve-stock)" -ge 1 ]; }

print_world() {
  say ""; say "what the outside world saw (path, idempotency key, attempt):"; calls | sed 's/^/  /'
  say "effects applied (deduplicated by key):"; effects | sed 's/^/  /'
}

CHECKS=0
check() { # $1 = description, $2 = expected, $3 = actual
  CHECKS=$((CHECKS + 1))
  if [ "$2" = "$3" ]; then say "  ok    $1 (= $3)"; else FAILED_SAID=1; fail "$1: expected $2, got $3"; fi
}

verify_common() { # $1 = wf id, $2 = run id, $3 = "in flight before kill" snapshot already checked
  check "workflow completed exactly once" 1 "$(count_type "$1" "$2" WorkflowExecutionCompleted)"
  check "step 1 (take-payment) calls" 1 "$(n_calls /take-payment)"
  check "step 3 (send-confirmation) calls" 1 "$(n_calls /send-confirmation)"
  check "step 1 effects" 1 "$(n_effects /take-payment)"
  check "step 3 effects" 1 "$(n_effects /send-confirmation)"
  check "step 2 (reserve-stock) effects applied" 1 "$(n_effects /reserve-stock)"
  check "step 2 distinct idempotency keys across its attempts" 1 "$(calls | grep '^/reserve-stock ' | awk '{print $2}' | sort -u | wc -l | tr -d ' ')"
}

assert_in_flight() { # $1 = wf id, $2 = run id: the kill is about to land while step 2 is running
  check "steps completed before the kill (payment)" 1 "$(count_type "$1" "$2" ActivityTaskCompleted)"
  check "workflow still running before the kill" 0 "$(count_type "$1" "$2" WorkflowExecutionCompleted)"
  check "step 2 calls before the kill (in flight, held)" 1 "$(n_calls /reserve-stock)"
}

# ---------------------------------------------------------------- scenario 1
step "Scenario 1: SIGKILL the worker while step 2 of 3 (reserve-stock) is in flight"
S1=$SECONDS
start_server; wait_for "server #1 to be healthy" 90 server_healthy
start_downstream s1; DS1_PID=$DS_PID
start_worker A; WORKER_A=$WORKER_PID
start_workflow demo-worker-kill; RUN1=$RUN_ID
say "workflow demo-worker-kill started, run $RUN1"
wait_for "step 2 (reserve-stock) to be in flight" 60 reserve_in_flight
assert_in_flight demo-worker-kill "$RUN1"
sigkill "$WORKER_A" "worker A"
start_worker B
wait_for "demo-worker-kill to complete" "$COMPLETE_DEADLINE" completed demo-worker-kill "$RUN1"
say "workflow COMPLETED $((SECONDS - S1))s after scenario start (startToClose 5 s had to expire first)"
print_history demo-worker-kill "$RUN1"; print_world
say ""; say "checks:"
verify_common demo-worker-kill "$RUN1"
check "step 2 calls (attempt 1 killed in flight + attempt 2 on worker B)" 2 "$(n_calls /reserve-stock)"
check "interrupted step attempts seen by the outside world (1 and 2)" "1 2" "$(calls | grep '^/reserve-stock ' | awk '{print $3}' | paste -sd' ' -)"
say "interrupted step keys: $(calls | grep '^/reserve-stock ' | awk '{print $3" -> "$2}' | paste -sd' ' -)"
S1_TIME=$((SECONDS - S1))

# ---------------------------------------------------------------- scenario 2
step "Scenario 2: SIGKILL the server while step 2 of 3 (reserve-stock) is in flight"
S2=$SECONDS
sigkill_worker_b() { sigkill "$WORKER_PID" "worker B (scenario 1 is over)"; }
sigkill_worker_b
start_downstream s2
start_worker C
start_workflow demo-server-kill; RUN2=$RUN_ID
say "workflow demo-server-kill started, run $RUN2"
wait_for "step 2 (reserve-stock) to be in flight" 60 reserve_in_flight
assert_in_flight demo-server-kill "$RUN2"
sigkill "$SERVER_PID" "server #1"
start_server
wait_for "server #2 to be healthy" 90 server_healthy
curl -fs -X POST "$DS_URL/__release/reserve-stock" >/dev/null
say "released the held call: attempt 1 now answers, with server #2 up and the shard lease ($LEASE_TTL) possibly not yet taken over"
wait_for "demo-server-kill to complete" "$COMPLETE_DEADLINE" completed demo-server-kill "$RUN2"
say "workflow COMPLETED $((SECONDS - S2))s after scenario start"
print_history demo-server-kill "$RUN2"; print_world
say ""; say "checks:"
verify_common demo-server-kill "$RUN2"
RESERVE_CALLS="$(n_calls /reserve-stock)"
case "$RESERVE_CALLS" in
  1) say "step 2 ran once: attempt 1's answer reached server #2 before the 5 s startToClose expired, so no retry was needed" ;;
  2) REPORT_LINE="$(grep -h 'could not report activity result' "$LOGS"/worker-C.log | head -1 | sed 's/.*DweApiException: //')"
     if [ -n "$REPORT_LINE" ]; then
       say "step 2 ran twice. Why: worker C's report of attempt 1's result was refused by server #2 ($REPORT_LINE),"
       say "so attempt 1 was never recorded; startToClose (5 s) expired and attempt 2 re-ran with the same key, applied once by the outside world"
     else
       say "step 2 ran twice: attempt 2 started after startToClose (5 s) expired (no refused report found in worker C's log); same key, applied once"
     fi ;;
  *) FAILED_SAID=1; fail "step 2 reserve-stock calls: expected 1 or 2, got $RESERVE_CALLS" ;;
esac
S2_TIME=$((SECONDS - S2))

step "RESULT: PASS"
say "$CHECKS checks passed. scenario 1: ${S1_TIME}s, scenario 2: ${S2_TIME}s, total $((SECONDS - T0))s (includes build and Postgres start)."
