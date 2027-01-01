package dev.dwe.sim.check;

import com.fasterxml.jackson.databind.JsonNode;
import dev.dwe.common.event.Event;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The invariants of docs/05-testing.md as pure functions of a {@link Snapshot}. Each returns the violations it
 * found; none throws on a bad database. Rules: I1 terminal-once, I3 well-formed history, I4 no lost workflow,
 * I6 monotonic time, I7 single live run, and O1, the outcome the seeded plan predicts.
 */
public final class Invariants {

    // transfer_tasks.kind and timer_tasks.kind, V1__initial_schema.sql
    static final int WORKFLOW_TRANSFER = 0, ACTIVITY_TRANSFER = 1;
    static final int USER_TIMER = 0, ACTIVITY_SCHEDULE_TO_START = 1, ACTIVITY_START_TO_CLOSE = 2, ACTIVITY_RETRY = 3,
            WORKFLOW_TASK_TIMEOUT = 4, WORKFLOW_TASK_RETRY = 7;

    private Invariants() {}

    public static List<Violation> all(Snapshot s, Map<UUID, Expected> expected) {
        return all(s, expected, LostAttempts.none());
    }

    /** {@code lost}: attempts a fault made the worker lose (recorded by the fault layer); O1 recomputes the plan for those activities. */
    public static List<Violation> all(Snapshot s, Map<UUID, Expected> expected, LostAttempts lost) {
        List<Violation> v = new ArrayList<>();
        v.addAll(terminalOnce(s));
        v.addAll(terminalAtQuiescence(s));
        v.addAll(wellFormed(s));
        v.addAll(noLostWorkflow(s));
        v.addAll(monotonicTime(s));
        v.addAll(singleLiveRun(s));
        v.addAll(outcomes(s, expected, lost));
        return v;
    }

    // ------------------------------------------------------------------ I1

    /** A closed row has exactly one terminal event; a RUNNING row has none. Valid at any instant. */
    public static List<Violation> terminalOnce(Snapshot s) {
        List<Violation> v = new ArrayList<>();
        for (Snapshot.RunRow r : s.runs()) {
            long terminals = s.eventsOf(r.runId()).stream().filter(Event::isTerminal).count();
            if (r.state() == Snapshot.RUNNING && terminals > 0) {
                v.add(new Violation("I1", r.workflowId(), r.runId(), "row is RUNNING but history has " + terminals + " terminal event(s)"));
            } else if (r.state() != Snapshot.RUNNING && terminals == 0) {
                v.add(new Violation("I1", r.workflowId(), r.runId(), "row is closed (state " + r.state() + ") but history has no terminal event"));
            } else if (terminals > 1) {
                v.add(new Violation("I1", r.workflowId(), r.runId(), terminals + " terminal events"));
            } else if (terminals == 1 && r.state() != Snapshot.RUNNING) {
                Event t = s.eventsOf(r.runId()).stream().filter(Event::isTerminal).findFirst().orElseThrow();
                int want = stateOf(t);
                if (want != r.state()) {
                    v.add(new Violation("I1", r.workflowId(), r.runId(), "row state " + r.state() + " disagrees with the terminal event "
                            + t.getClass().getSimpleName() + " (state " + want + ")"));
                }
            }
        }
        return v;
    }

    /** workflow_executions.state for each closing event: V1__initial_schema.sql. */
    private static int stateOf(Event terminal) {
        return switch (terminal) {
            case Event.WorkflowExecutionCompleted e -> 1;
            case Event.WorkflowExecutionFailed e -> 2;
            case Event.WorkflowExecutionTimedOut e -> 4;
            case Event.WorkflowExecutionContinuedAsNew e -> 5;
            case Event.WorkflowExecutionTerminated e -> 6;
            default -> -1;
        };
    }

    /** Only after the run has been left to settle: nothing may still be RUNNING. Never zero terminal events. */
    public static List<Violation> terminalAtQuiescence(Snapshot s) {
        return s.runs().stream()
                .filter(r -> r.state() == Snapshot.RUNNING)
                .map(r -> new Violation("I1", r.workflowId(), r.runId(), "still RUNNING at quiescence: never reached a terminal event"))
                .toList();
    }

    // ------------------------------------------------------------------ I3

    public static List<Violation> wellFormed(Snapshot s) {
        List<Violation> v = new ArrayList<>();
        for (Snapshot.RunRow r : s.runs()) {
            List<Event> events = s.eventsOf(r.runId());
            Set<Long> activityScheduled = new HashSet<>();
            Set<Long> wtScheduled = new HashSet<>();
            Set<String> timersStarted = new HashSet<>();
            Set<Long> activityClosed = new HashSet<>();
            Set<Long> wtClosed = new HashSet<>();
            Set<String> timerClosed = new HashSet<>();
            boolean closed = false;
            int startedCount = 0;
            for (int i = 0; i < events.size(); i++) {
                Event e = events.get(i);
                String name = e.getClass().getSimpleName();
                if (e.eventId() != i + 1) {
                    v.add(violation(r, "event ids are not dense from 1: position " + (i + 1) + " holds event " + e.eventId()));
                    break;
                }
                if (closed) {
                    v.add(violation(r, "event " + e.eventId() + " (" + name + ") after the terminal event"));
                }
                if (e instanceof Event.WorkflowExecutionStarted) {
                    startedCount++;
                    if (i != 0) {
                        v.add(violation(r, "WorkflowExecutionStarted is event " + e.eventId() + ", not event 1"));
                    }
                }
                if (e instanceof Event.WorkflowTaskScheduled) {
                    wtScheduled.add(e.eventId());
                } else if (e instanceof Event.WorkflowTaskStarted x && !wtScheduled.contains(x.scheduledEventId())) {
                    v.add(violation(r, "WorkflowTaskStarted refers to scheduled_event_id " + x.scheduledEventId() + " that was never scheduled"));
                } else if (e instanceof Event.WorkflowTaskCompleted x) {
                    if (!wtScheduled.contains(x.scheduledEventId())) {
                        v.add(violation(r, "WorkflowTaskCompleted refers to scheduled_event_id " + x.scheduledEventId() + " that was never scheduled"));
                    } else if (!wtClosed.add(x.scheduledEventId())) {
                        v.add(violation(r, "workflow task " + x.scheduledEventId() + " closed twice (second WorkflowTaskCompleted is event " + e.eventId() + ")"));
                    }
                }
                if (e instanceof Event.ActivityTaskScheduled) {
                    activityScheduled.add(e.eventId());
                }
                Long ends = e instanceof Event.ActivityTaskCompleted x ? x.scheduledEventId()
                        : e instanceof Event.ActivityTaskFailed x ? x.scheduledEventId()
                        : e instanceof Event.ActivityTaskTimedOut x ? x.scheduledEventId() : null;
                Long closes = ends != null ? ends : e instanceof Event.ActivityTaskStarted x ? x.scheduledEventId() : null;
                if (closes != null && !activityScheduled.contains(closes)) {
                    v.add(violation(r, name + " has no preceding ActivityTaskScheduled with scheduled_event_id " + closes));
                } else if (ends != null && !activityClosed.add(ends)) {
                    v.add(violation(r, "activity with scheduled_event_id " + ends + " closed twice (" + name + " is event " + e.eventId() + ")"));
                }
                if (e instanceof Event.TimerStarted x) {
                    timersStarted.add(x.timerId());
                } else if (e instanceof Event.TimerFired x) {
                    if (!timersStarted.contains(x.timerId())) {
                        v.add(violation(r, "TimerFired for timer " + x.timerId() + " has no preceding TimerStarted"));
                    } else if (!timerClosed.add(x.timerId())) {
                        v.add(violation(r, "timer " + x.timerId() + " closed twice (second TimerFired is event " + e.eventId() + ")"));
                    }
                }
                if (Event.isTerminal(e)) {
                    closed = true;
                }
            }
            if (!events.isEmpty() && startedCount != 1) {
                v.add(violation(r, "history has " + startedCount + " WorkflowExecutionStarted events, expected exactly 1"));
            }
        }
        return v;
    }

    private static Violation violation(Snapshot.RunRow r, String detail) {
        return new Violation("I3", r.workflowId(), r.runId(), detail);
    }

    // ------------------------------------------------------------------ I4

    /**
     * A RUNNING run needs something that will actually move it. A scheduled event in history does not count; only
     * durable work does: a transfer row for a task nobody has started, or a timer row (a timeout, a retry, a user timer).
     * Memory does not count either: a task only in a queue is lost if its process dies.
     */
    public static List<Violation> noLostWorkflow(Snapshot s) {
        List<Violation> v = new ArrayList<>();
        for (Snapshot.RunRow r : s.runs()) {
            if (r.state() != Snapshot.RUNNING) {
                continue;
            }
            List<Event> events = s.eventsOf(r.runId());
            List<Snapshot.TransferRow> transfers = s.transfers().stream().filter(t -> t.runId().equals(r.runId())).toList();
            List<Snapshot.TimerRow> timers = s.timers().stream().filter(t -> t.runId().equals(r.runId())).toList();
            boolean anyTimer = false;
            boolean inFlight = false;

            // the latest workflow task
            Event.WorkflowTaskScheduled wt = null;
            for (Event e : events) {
                if (e instanceof Event.WorkflowTaskScheduled x) {
                    wt = x;
                }
            }
            if (wt != null) {
                final long wtId = wt.eventId();
                boolean completed = events.stream().anyMatch(e -> e instanceof Event.WorkflowTaskCompleted c && c.scheduledEventId() == wtId);
                boolean started = events.stream().anyMatch(e -> e instanceof Event.WorkflowTaskStarted c && c.scheduledEventId() == wtId);
                if (!completed) {
                    inFlight = true;
                    // covered by: its outbox row (never started, or redelivered after a retry), its timeout timer
                    // (started), or its retry timer (in backoff after a timeout or failure)
                    boolean covered = transfers.stream().anyMatch(t -> t.kind() == WORKFLOW_TRANSFER
                                    && t.scheduledEventId() != null && t.scheduledEventId() == wtId)
                            || timers.stream().anyMatch(t -> t.kind() == WORKFLOW_TASK_TIMEOUT || t.kind() == WORKFLOW_TASK_RETRY);
                    if (!covered) {
                        v.add(new Violation("I4", r.workflowId(), r.runId(), "workflow task " + wtId
                                + (started ? " is started" : " is scheduled in history")
                                + " but has no transfer row, timeout timer or retry timer: nothing will deliver it"));
                    }
                }
            }

            // open activities
            Set<Long> open = new HashSet<>();
            for (Event e : events) {
                if (e instanceof Event.ActivityTaskScheduled) {
                    open.add(e.eventId());
                } else if (e instanceof Event.ActivityTaskCompleted x) {
                    open.remove(x.scheduledEventId());
                } else if (e instanceof Event.ActivityTaskFailed x) {
                    open.remove(x.scheduledEventId());
                } else if (e instanceof Event.ActivityTaskTimedOut x) {
                    open.remove(x.scheduledEventId());
                }
            }
            for (long id : open) {
                inFlight = true;
                boolean hasRow = transfers.stream().anyMatch(t -> t.kind() == ACTIVITY_TRANSFER
                        && t.scheduledEventId() != null && t.scheduledEventId() == id);
                boolean hasTimer = timers.stream().anyMatch(t -> (t.kind() == ACTIVITY_SCHEDULE_TO_START
                        || t.kind() == ACTIVITY_START_TO_CLOSE || t.kind() == ACTIVITY_RETRY)
                        && t.startedEventId() != null && t.startedEventId() == id); // this activity's timer, not any activity's
                if (!hasRow && !hasTimer) {
                    v.add(new Violation("I4", r.workflowId(), r.runId(),
                            "activity " + id + " is open with no transfer row and no timeout or retry timer: nothing will run it"));
                }
            }

            // open user timers
            Set<String> openTimers = new HashSet<>();
            for (Event e : events) {
                if (e instanceof Event.TimerStarted x) {
                    openTimers.add(x.timerId());
                } else if (e instanceof Event.TimerFired x) {
                    openTimers.remove(x.timerId());
                } else if (e instanceof Event.TimerCanceled x) {
                    openTimers.remove(x.timerId());
                }
            }
            if (!openTimers.isEmpty()) {
                inFlight = true;
                long userRows = timers.stream().filter(t -> t.kind() == USER_TIMER).count();
                if (userRows < openTimers.size()) {
                    v.add(new Violation("I4", r.workflowId(), r.runId(),
                            openTimers.size() + " timer(s) open in history but " + userRows + " user timer row(s): " + openTimers));
                }
            }

            if (!inFlight && !events.isEmpty()) {
                v.add(new Violation("I4", r.workflowId(), r.runId(),
                        "RUNNING with no workflow task, no open activity and no open timer: nothing is in flight"));
            }
        }
        return v;
    }

    // ------------------------------------------------------------------ I6

    public static List<Violation> monotonicTime(Snapshot s) {
        List<Violation> v = new ArrayList<>();
        for (Snapshot.RunRow r : s.runs()) {
            List<Event> events = s.eventsOf(r.runId());
            for (int i = 1; i < events.size(); i++) {
                if (events.get(i).eventTime().isBefore(events.get(i - 1).eventTime())) {
                    v.add(new Violation("I6", r.workflowId(), r.runId(), "event " + events.get(i).eventId() + " at "
                            + events.get(i).eventTime() + " is before event " + events.get(i - 1).eventId() + " at "
                            + events.get(i - 1).eventTime()));
                    break;
                }
            }
        }
        return v;
    }

    // ------------------------------------------------------------------ I7

    public static List<Violation> singleLiveRun(Snapshot s) {
        Map<String, List<Snapshot.RunRow>> live = s.runs().stream()
                .filter(r -> r.state() == Snapshot.RUNNING)
                .collect(Collectors.groupingBy(Snapshot.RunRow::workflowId));
        List<Violation> v = new ArrayList<>();
        live.forEach((id, rows) -> {
            if (rows.size() > 1) {
                v.add(new Violation("I7", id, rows.get(0).runId(), rows.size() + " RUNNING runs for one workflow id: "
                        + rows.stream().map(Snapshot.RunRow::runId).toList()));
            }
        });
        return v;
    }

    // ------------------------------------------------------------------ I2

    /**
     * Effect once per key (decision D3: one stable key per scheduled activity; repeats are redeliveries, allowed; no
     * effect without a schedule). Three ways to fail, none of them "the downstream saw a key twice":
     * a scheduled activity handed two different keys (the attempt leaked into the key, invariant 4); a call for a key whose
     * activity history never scheduled; an activity that completed whose key never reached the downstream.
     */
    public static List<Violation> effectOncePerKey(Snapshot s, List<CountingDownstream.Call> calls) {
        List<Violation> v = new ArrayList<>();
        Map<String, Set<String>> keysByActivity = new java.util.LinkedHashMap<>();
        Map<String, CountingDownstream.Call> first = new java.util.LinkedHashMap<>();
        for (CountingDownstream.Call c : calls) {
            keysByActivity.computeIfAbsent(c.runId() + "@" + c.scheduledEventId(), k -> new java.util.TreeSet<>()).add(c.key());
            first.putIfAbsent(c.runId() + "@" + c.scheduledEventId(), c);
        }
        keysByActivity.forEach((activity, keys) -> {
            if (keys.size() > 1) {
                CountingDownstream.Call c = first.get(activity);
                v.add(new Violation("I2", c.workflowId(), c.runId(), "scheduled activity " + c.scheduledEventId()
                        + " was handed " + keys.size() + " different keys: " + keys));
            }
        });
        Set<String> checkedKeys = new HashSet<>();
        for (CountingDownstream.Call c : calls) {
            if (!checkedKeys.add(c.key())) {
                continue;
            }
            int cut = c.key().lastIndexOf(':');
            UUID run = null;
            long id = -1;
            try {
                run = UUID.fromString(c.key().substring(0, cut));
                id = Long.parseLong(c.key().substring(cut + 1));
            } catch (RuntimeException notAKey) {
                v.add(new Violation("I2", c.workflowId(), c.runId(), "key \"" + c.key() + "\" is not a (run, scheduled event) key"));
                continue;
            }
            final long scheduledId = id;
            if (s.eventsOf(run).stream().noneMatch(e -> e instanceof Event.ActivityTaskScheduled a && a.eventId() == scheduledId)) {
                v.add(new Violation("I2", c.workflowId(), c.runId(), "an effect was sent under key " + c.key()
                        + " but history has no ActivityTaskScheduled at event " + scheduledId + " of that run"));
            }
        }
        Set<String> sent = new HashSet<>();
        calls.forEach(c -> sent.add(c.key()));
        s.history().forEach((runId, events) -> {
            for (Event e : events) {
                if (e instanceof Event.ActivityTaskCompleted done
                        && !sent.contains(dev.dwe.common.IdempotencyKey.of(runId, done.scheduledEventId()))) {
                    String wf = s.runs().stream().filter(r -> r.runId().equals(runId)).map(Snapshot.RunRow::workflowId).findFirst().orElse("?");
                    v.add(new Violation("I2", wf, runId, "activity " + done.scheduledEventId()
                            + " completed but its key " + dev.dwe.common.IdempotencyKey.of(runId, done.scheduledEventId())
                            + " never reached the downstream"));
                }
            }
        });
        return v;
    }

    // ------------------------------------------------------------------ I5

    /**
     * Fencing soundness over the writes that committed, in commit order. (1) On one shard the range id of a committed write
     * never goes below one already committed: a lower one means an owner that had been fenced out still got a write
     * through. (2) Two different range ids never commit overlapping event ids of one run.
     */
    public static List<Violation> fencingSound(List<WriteLog.Write> writes) {
        List<Violation> v = new ArrayList<>();
        Map<Integer, WriteLog.Write> highest = new java.util.HashMap<>();
        Map<UUID, List<WriteLog.Write>> byRun = new java.util.LinkedHashMap<>();
        for (WriteLog.Write w : writes) {
            WriteLog.Write top = highest.get(w.shardId());
            if (top != null && w.rangeId() < top.rangeId()) {
                v.add(new Violation("I5", w.workflowId(), w.runId(), "write #" + w.order() + " (" + w.kind() + ") committed on shard "
                        + w.shardId() + " with range " + w.rangeId() + " after write #" + top.order() + " committed with range " + top.rangeId()));
            }
            if (top == null || w.rangeId() > top.rangeId()) {
                highest.put(w.shardId(), w);
            }
            if (w.firstEventId() >= 0) {
                List<WriteLog.Write> earlier = byRun.computeIfAbsent(w.runId(), k -> new ArrayList<>());
                for (WriteLog.Write e : earlier) {
                    if (e.rangeId() != w.rangeId() && e.firstEventId() <= w.lastEventId() && w.firstEventId() <= e.lastEventId()) {
                        v.add(new Violation("I5", w.workflowId(), w.runId(), "ranges " + e.rangeId() + " and " + w.rangeId()
                                + " committed overlapping event ids " + e.firstEventId() + ".." + e.lastEventId() + " and "
                                + w.firstEventId() + ".." + w.lastEventId()));
                    }
                }
                earlier.add(w);
            }
        }
        return v;
    }

    // ------------------------------------------------------------------ O1

    /** Each run ends in the status and result its seeded plan predicts, exactly. */
    public static List<Violation> outcomes(Snapshot s, Map<UUID, Expected> expected) {
        return outcomes(s, expected, LostAttempts.none());
    }

    /**
     * As {@link #outcomes(Snapshot, Map)}, with the attempts a fault made the worker lose ({@code lost}). Only a fault that
     * costs an activity attempt changes a prediction (the commit that starts an activity followed by an exception, a worker
     * that dies or is cut off holding an attempt); a workflow-task fault changes nothing. The prediction for an activity is
     * recomputed from its plan and its lost attempts, and is still exact: a surplus or missing attempt, or a failure the
     * recomputed plan does not reach, is a violation.
     */
    public static List<Violation> outcomes(Snapshot s, Map<UUID, Expected> expected, LostAttempts lost) {
        List<Violation> v = new ArrayList<>();
        Map<UUID, Snapshot.RunRow> byRun = s.runs().stream().collect(Collectors.toMap(Snapshot.RunRow::runId, r -> r));
        byRun.forEach((runId, row) -> {
            if (!expected.containsKey(runId)) {
                v.add(new Violation("O1", row.workflowId(), runId, "run exists but is not in the plan"));
            }
        });
        expected.forEach((runId, planned) -> {
            Snapshot.RunRow row = byRun.get(runId);
            if (row == null) {
                v.add(new Violation("O1", "?", runId, "no run in the database; planned " + planned));
                return;
            }
            Map<Integer, java.util.Set<Integer>> lostByStep = lostByStep(runId, s.eventsOf(runId), lost);
            Expected want = lostByStep.isEmpty() ? planned : planned.underLosses(lostByStep);
            Event terminal = s.eventsOf(runId).stream().filter(Event::isTerminal).findFirst().orElse(null);
            if (terminal == null) {
                v.add(new Violation("O1", row.workflowId(), runId, "RUNNING with no terminal event; planned " + want));
            } else if (terminal instanceof Event.WorkflowExecutionCompleted c) {
                JsonNode result = c.result();
                String got = result == null ? null : result.asText();
                if (!want.completes() || !want.result().equals(got)) {
                    v.add(new Violation("O1", row.workflowId(), runId, "COMPLETED with \"" + got + "\"; planned " + want));
                }
            } else if (terminal instanceof Event.WorkflowExecutionFailed failed) {
                if (want.completes()) {
                    v.add(new Violation("O1", row.workflowId(), runId, "FAILED (" + failed.failure() + "); planned " + want));
                }
            } else {
                v.add(new Violation("O1", row.workflowId(), runId, terminal.getClass().getSimpleName() + "; planned " + want));
            }
            if (terminal != null) {
                v.addAll(activityRuns(row.workflowId(), runId, s.eventsOf(runId), want));
                if (terminal instanceof Event.WorkflowExecutionFailed && !lostByStep.isEmpty()) {
                    v.addAll(failureComesFromTheExhaustedActivity(row.workflowId(), runId, s.eventsOf(runId), want));
                }
            }
        });
        return v;
    }

    /**
     * Per activity step: scheduled exactly once if the plan runs it and never if it does not, and ended on the planned
     * attempt. History keeps one ActivityTaskStarted per activity (appended with the outcome) whose attempt is the one
     * that ended it, so that field is the attempt count; a retry appends nothing.
     */
    // Assumes the sim's plans: schedule-to-start is a day, so no activity ends without an ActivityTaskStarted. A plan with a short
    // schedule-to-start must treat "timed out SCHEDULE_TO_START, no Started" as a valid ending here.
    private static List<Violation> activityRuns(String workflowId, UUID runId, List<Event> events, Expected want) {
        List<Violation> v = new ArrayList<>();
        Map<Long, Integer> stepOf = new java.util.HashMap<>(); // scheduled event id -> plan step
        Map<Integer, Integer> scheduledTimes = new java.util.TreeMap<>();
        for (Event e : events) {
            if (e instanceof Event.ActivityTaskScheduled a) {
                int step = a.input() == null ? -1 : a.input().asInt(-1);
                stepOf.put(a.eventId(), step);
                scheduledTimes.merge(step, 1, Integer::sum);
            }
        }
        Map<Integer, Integer> attemptOf = new java.util.TreeMap<>();
        for (Event e : events) {
            if (e instanceof Event.ActivityTaskStarted st && stepOf.containsKey(st.scheduledEventId())) {
                attemptOf.put(stepOf.get(st.scheduledEventId()), st.attempt());
            }
        }
        Map<Integer, Integer> planned = new java.util.TreeMap<>();
        want.activities().forEach(a -> planned.put(a.step(), a.attempts()));
        scheduledTimes.forEach((step, times) -> {
            if (!planned.containsKey(step)) {
                v.add(new Violation("O1", workflowId, runId, "activity " + step + " was scheduled but is not in the plan (planned " + want + ")"));
            } else if (times > 1) {
                v.add(new Violation("O1", workflowId, runId, "activity " + step + " was scheduled " + times + " times"));
            }
        });
        planned.forEach((step, attempts) -> {
            if (!scheduledTimes.containsKey(step)) {
                v.add(new Violation("O1", workflowId, runId, "activity " + step + " was planned but never scheduled"));
            } else if (!attemptOf.containsKey(step)) {
                v.add(new Violation("O1", workflowId, runId, "activity " + step + " has no ActivityTaskStarted; planned to end on attempt " + attempts));
            } else if (!attemptOf.get(step).equals(attempts)) {
                v.add(new Violation("O1", workflowId, runId, "activity " + step + " ended on attempt " + attemptOf.get(step) + "; planned attempt " + attempts));
            }
        });
        return v;
    }

    /** The recorded losses of one run, keyed by plan step (history is read only to turn a scheduled event id into its step). */
    private static Map<Integer, java.util.Set<Integer>> lostByStep(UUID runId, List<Event> events, LostAttempts lost) {
        Map<Long, java.util.Set<Integer>> bySid = lost.of(runId);
        Map<Integer, java.util.Set<Integer>> out = new java.util.TreeMap<>();
        if (bySid.isEmpty()) {
            return out;
        }
        for (Event e : events) {
            if (e instanceof Event.ActivityTaskScheduled a && bySid.containsKey(a.eventId())) {
                out.computeIfAbsent(a.input() == null ? -1 : a.input().asInt(-1), k -> new java.util.TreeSet<>()).addAll(bySid.get(a.eventId()));
            }
        }
        return out;
    }

    /** A workflow that fails where the undisturbed plan completes failed because an activity used up its attempts: the last planned activity ended in a failure or timeout and never completed, the activity that failed last before the workflow's failure is that one, and the workflow's failure came after it. */
    private static List<Violation> failureComesFromTheExhaustedActivity(String workflowId, UUID runId, List<Event> events, Expected want) {
        List<Violation> v = new ArrayList<>();
        if (want.activities().isEmpty()) {
            return v;
        }
        int step = want.activities().get(want.activities().size() - 1).step();
        Long sid = null;
        for (Event e : events) {
            if (e instanceof Event.ActivityTaskScheduled a && (a.input() == null ? -1 : a.input().asInt(-1)) == step) {
                sid = a.eventId();
            }
        }
        long failedAt = events.stream().filter(e -> e instanceof Event.WorkflowExecutionFailed).mapToLong(Event::eventId).findFirst().orElse(-1);
        boolean ended = false;
        boolean completed = false;
        for (Event e : events) {
            if (sid != null && e instanceof Event.ActivityTaskFailed f && f.scheduledEventId() == sid && f.eventId() < failedAt) {
                ended = true;
            } else if (sid != null && e instanceof Event.ActivityTaskTimedOut t && t.scheduledEventId() == sid && t.eventId() < failedAt) {
                ended = true;
            } else if (sid != null && e instanceof Event.ActivityTaskCompleted c && c.scheduledEventId() == sid) {
                completed = true;
            }
        }
        // the activity that actually failed last, from history: the last failure or timeout before the workflow's failure
        Long lastFailedId = null;
        for (Event e : events) {
            if (e.eventId() < failedAt && e instanceof Event.ActivityTaskFailed f) {
                lastFailedId = f.scheduledEventId();
            } else if (e.eventId() < failedAt && e instanceof Event.ActivityTaskTimedOut t) {
                lastFailedId = t.scheduledEventId();
            }
        }
        if (sid != null && lastFailedId != null && !lastFailedId.equals(sid)) {
            final long failedSid = lastFailedId;
            int actual = events.stream().filter(e -> e instanceof Event.ActivityTaskScheduled a && a.eventId() == failedSid)
                    .mapToInt(e -> ((Event.ActivityTaskScheduled) e).input() == null ? -1 : ((Event.ActivityTaskScheduled) e).input().asInt(-1)).findFirst().orElse(-1);
            v.add(new Violation("O1", workflowId, runId, "workflow failure does not come from activity " + step
                    + ": the activity that failed last before it was activity " + actual + " (failed, event " + lastFailedId + ")"));
            return v;
        }
        if (sid == null || completed || !ended) {
            v.add(new Violation("O1", workflowId, runId, "workflow failure does not come from activity " + step
                    + ": that activity " + (sid == null ? "was never scheduled" : completed ? "completed" : "has no failure or timeout before the workflow's failure")));
        }
        return v;
    }
}
