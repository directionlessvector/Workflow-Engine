#!/usr/bin/env python3
"""Generates life-of-a-crash.svg and architecture.svg (self-contained CSS animation, no scripts, no external fonts).
Run: python3 docs/assets/build-svgs.py   (stdlib only)

The history rows in life-of-a-crash.svg are the real history of scenario 1 of demo/crash-recovery.sh: event ids and
types are checked against a recorded run by docs/assets/check-history.py, which is part of this directory's tooling.
"""
import html

FONT = 'ui-sans-serif, system-ui, -apple-system, "Segoe UI", Helvetica, Arial, sans-serif'
MONO = 'ui-monospace, SFMono-Regular, Menlo, Consolas, "Liberation Mono", monospace'

PALETTE = """
:root{--bg:#ffffff;--fg:#1f2328;--mut:#59636e;--fill:#f6f8fa;--line:#d0d7de;--blue:#0969da;--green:#1a7f37;--red:#cf222e;--amber:#9a6700;--bluef:#ddf4ff;--redf:#ffebe9;--greenf:#dafbe1;}
@media (prefers-color-scheme: dark){:root{--bg:#0d1117;--fg:#e6edf3;--mut:#9198a1;--fill:#161b22;--line:#3d444d;--blue:#58a6ff;--green:#3fb950;--red:#f85149;--amber:#d29922;--bluef:#0c2d6b;--redf:#4c1d1d;--greenf:#0f3d1c;}}
text{font-family:%s;fill:var(--fg)} .m{font-family:%s} .mut{fill:var(--mut)} .b{font-weight:600}
.box{fill:var(--fill);stroke:var(--line);stroke-width:1.5} .arrow{stroke:var(--mut);stroke-width:2;fill:none}
""" % (FONT, MONO)


class Anim:
    """Collects @keyframes. Every animated element appears at t_on (optionally leaves at t_off) inside a loop of D seconds."""

    def __init__(self, duration):
        self.D, self.css, self.n = duration, [], 0

    def _pct(self, t):
        return f"{max(0.0, min(100.0, t / self.D * 100)):.3f}%"

    def vis(self, t_on, t_off=None, fade=0.3, tail=0.5):
        """Returns a class name: opacity 0 until t_on, 1 until t_off (or the end of the loop), then 0 again."""
        self.n += 1
        name = f"a{self.n}"
        pts = [(0, 0), (t_on, 0), (t_on + fade, 1)]
        if t_off is not None:
            pts += [(t_off, 1), (t_off + fade, 0), (self.D, 0)]
        else:
            pts += [(self.D - tail, 1), (self.D, 0)]
        self._emit(name, [(t, f"opacity:{o}") for t, o in pts])
        return name

    def move(self, t0, t1, dx, dy, tail=0.0):
        """A dot that travels (dx, dy) between t0 and t1, visible only then."""
        self.n += 1
        name = f"a{self.n}"
        pts = [(0, "opacity:0;transform:translate(0px,0px)"), (t0, "opacity:0;transform:translate(0px,0px)"),
               (t0 + 0.05, "opacity:1;transform:translate(0px,0px)"), (t1, f"opacity:1;transform:translate({dx}px,{dy}px)"),
               (t1 + 0.05, f"opacity:0;transform:translate({dx}px,{dy}px)"), (self.D, "opacity:0")]
        self._emit(name, pts)
        return name

    def grow(self, t0, t1):
        """A stroke that draws itself between t0 and t1 (pathLength=1), then vanishes at the end of the loop."""
        self.n += 1
        name = f"a{self.n}"
        pts = [(0, "stroke-dashoffset:1;opacity:0"), (t0, "stroke-dashoffset:1;opacity:1"), (t1, "stroke-dashoffset:0;opacity:1"),
               (t1 + 0.3, "stroke-dashoffset:0;opacity:0"), (self.D, "stroke-dashoffset:0;opacity:0")]
        self._emit(name, pts)
        return name

    def _emit(self, name, pts):
        body = " ".join(f"{self._pct(t)}{{{s}}}" for t, s in pts)
        self.css.append(f"@keyframes k{name}{{{body}}} .{name}{{animation:k{name} {self.D}s linear infinite}}")

    def style(self, extra=""):
        reduced = ("@media (prefers-reduced-motion: reduce){[class^='a']{animation:none!important;opacity:1!important;"
                   "transform:none!important;stroke-dashoffset:0!important} .tr{display:none} .pre{display:none}}")
        return "<style>" + PALETTE + extra + "\n".join(self.css) + "\n" + reduced + "</style>"


def t(x, y, s, cls="", size=14, anchor="start", extra=""):
    return f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" class="{cls}" {extra}>{html.escape(s)}</text>'


def arrowhead():
    return ('<defs><marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="8" markerHeight="8" orient="auto-start-reverse">'
            '<path d="M0,0 L10,5 L0,10 z" fill="var(--mut)"/></marker></defs>')


# --------------------------------------------------------------------------------------------- life of a crash
HISTORY = [  # (ids, event, detail, appears-at seconds, color) -- real ids and types, scenario 1 of the demo
    ("1", "WorkflowExecutionStarted", "", 0.5),
    ("2-4", "WorkflowTask x3", "by A", 1.0),
    ("5", "ActivityTaskScheduled", "takePayment", 1.5),
    ("6", "ActivityTaskStarted", "attempt 1, by A", 2.0),
    ("7", "ActivityTaskCompleted", "for #5", 2.4),
    ("8-10", "WorkflowTask x3", "by A", 2.9),
    ("11", "ActivityTaskScheduled", "reserveStock", 3.4),
    ("12", "ActivityTaskStarted", "attempt 2, by B", 10.3),
    ("13", "ActivityTaskCompleted", "for #11", 10.9),
    ("14-16", "WorkflowTask x3", "by B", 11.5),
    ("17", "ActivityTaskScheduled", "sendConfirmation", 14.2),
    ("18", "ActivityTaskStarted", "attempt 1, by B", 14.7),
    ("19", "ActivityTaskCompleted", "for #17", 15.2),
    ("20-22", "WorkflowTask x3", "by B", 15.7),
    ("23", "WorkflowExecutionCompleted", "", 16.2),
]


def life_of_a_crash():
    D = 21.0
    A = Anim(D)
    o = []
    W, H = 980, 600
    o.append(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}" role="img" '
             f'aria-labelledby="t d"><title id="t">Life of a crash</title><desc id="d">Scenario 1 of the demo: worker A is killed while '
             f'step 2 is in flight; after the 5 second startToClose timeout the server retries and worker B runs attempt 2 with the same '
             f'idempotency key; the downstream applies it once; worker B then replays the history using recorded results for steps 1 and 2 '
             f'and step 3 completes.</desc>')
    o.append(arrowhead())
    o.append("@STYLE@")
    o.append(f'<rect width="{W}" height="{H}" fill="var(--bg)"/>')
    o.append(t(24, 34, "Life of a crash: scenario 1 of demo/crash-recovery.sh", "b", 20))
    o.append(t(24, 56, "Event ids and types are from a real run. WorkflowTask events are collapsed.", "mut", 13))

    # --- columns
    LX, MX, RX = 24, 306, 690
    # workers
    for name, y, t_on in (("Worker A", 110, 0.0), ("Worker B", 350, 8.4)):
        c = A.vis(t_on) if t_on else ""
        o.append(f'<g class="{c}"><rect x="{LX}" y="{y}" width="230" height="150" rx="10" class="box"/>'
                 + t(LX + 14, y + 26, name, "b", 16) + "</g>")
    # worker A states
    a_run = A.vis(0.0, 5.0)  # shown until the kill
    o.append(f'<g class="{a_run} pre">'
             + t(LX + 14, 160, "runs workflow code,", "mut", 13) + t(LX + 14, 178, "takes workflow tasks", "mut", 13) + "</g>")
    a1 = A.vis(3.9, 5.0)
    o.append(f'<g class="{a1} pre">' + t(LX + 14, 206, "reserveStock: attempt 1", "m", 13, extra='style="fill:var(--blue)"')
             + t(LX + 14, 224, "(a call is in flight...)", "mut", 12) + "</g>")
    dead = A.vis(5.0)
    o.append(f'<g class="{dead}"><rect x="{LX}" y="110" width="230" height="150" rx="10" style="fill:var(--redf);stroke:var(--red);stroke-width:2"/>'
             + t(LX + 14, 136, "Worker A", "b", 16)
             + t(LX + 115, 200, "SIGKILL", "b", 26, "middle", 'style="fill:var(--red)"')
             + t(LX + 115, 226, "no goodbye, no shutdown hook", "mut", 12, "middle") + "</g>")
    # worker B states
    b1 = A.vis(8.4, 11.2)
    o.append(f'<g class="{b1} pre">' + t(LX + 14, 402, "polls, is handed the retry of", "mut", 13) + t(LX + 14, 420, "reserveStock: attempt 2", "m", 13, extra='style="fill:var(--blue)"') + "</g>")
    b2 = A.vis(11.5, 14.0)
    o.append(f'<g class="{b2} pre">' + t(LX + 14, 402, "takes the workflow task and", "mut", 13) + t(LX + 14, 420, "REPLAYS the history:", "b", 13)
             + t(LX + 14, 438, "steps 1 and 2 = recorded results,", "mut", 12) + t(LX + 14, 454, "neither is run again", "mut", 12) + "</g>")
    b3 = A.vis(14.2)
    o.append(f'<g class="{b3}">' + t(LX + 14, 402, "runs step 3: sendConfirmation", "mut", 13) + t(LX + 14, 420, "workflow COMPLETED", "b", 14, extra='style="fill:var(--green)"') + "</g>")
    # the replay marker: transient

    # --- history log (middle)
    o.append(f'<rect x="{MX - 14}" y="74" width="372" height="{30 + 26 * len(HISTORY) + 16}" rx="10" class="box"/>')
    o.append(t(MX, 96, "History in Postgres (append-only)", "b", 14))
    y = 120
    for ids, ev, detail, at in HISTORY:
        c = A.vis(at)
        collapsed = "WorkflowTask" in ev
        o.append(f'<g class="{c}">' + t(MX, y, ids, "m mut", 12.5) + t(MX + 46, y, ev, "m", 12.5, extra=('style="fill:var(--mut)"' if collapsed else ""))
                 + t(MX + 342, y, detail, "m mut", 11, "end") + "</g>")
        y += 26 + (0)
    # highlight B's replay over rows 1..13 (transient bracket)
    o.append(f'<g class="{A.vis(11.6, 14.0)} tr"><rect x="{MX - 8}" y="104" width="360" height="{26 * 10 + 4}" rx="6" style="fill:none;stroke:var(--blue);stroke-width:2;stroke-dasharray:5 4"/>'
             + t(MX + 340, 100, "replay", "b", 11, "end", 'style="fill:var(--blue)"') + "</g>")

    # --- startToClose ring (transient), between worker A and the log
    ring = A.grow(5.2, 8.2)
    o.append(f'<g class="tr"><circle cx="{LX + 40}" cy="300" r="22" fill="none" stroke="var(--line)" stroke-width="5" class="{A.vis(5.1, 8.5)}"/>'
             f'<circle cx="{LX + 40}" cy="300" r="22" fill="none" stroke="var(--amber)" stroke-width="5" pathLength="1" stroke-dasharray="1" '
             f'transform="rotate(-90 {LX + 40} 300)" class="{ring}"/></g>')
    o.append(f'<g class="{A.vis(5.1)}">' + t(LX + 72, 296, "startToClose = 5 s", "b", 13) + "</g>")
    o.append(f'<g class="{A.vis(8.3)}">' + t(LX + 72, 314, "expired: the server retries", "mut", 12, extra='style="fill:var(--amber)"') + "</g>")

    # --- downstream (right)
    o.append(f'<rect x="{RX}" y="74" width="276" height="330" rx="10" class="box"/>')
    o.append(t(RX + 14, 96, "Downstream (the outside world)", "b", 14))
    calls = [
        (1.9, "/take-payment", "key run:5  attempt 1", "var(--fg)"),
        (4.0, "/reserve-stock", "key run:11  attempt 1", "var(--blue)"),
        (9.8, "/reserve-stock", "key run:11  attempt 2", "var(--blue)"),
        (14.5, "/send-confirmation", "key run:17  attempt 1", "var(--fg)"),
    ]
    y = 130
    for at, path, detail, col in calls:
        o.append(f'<g class="{A.vis(at)}">' + t(RX + 14, y, path, "m b", 13) + t(RX + 14, y + 17, detail, "m mut", 12) + "</g>")
        y += 46
    o.append(f'<g class="{A.vis(5.1)}">' + t(RX + 256, 164, "caller killed", "mut", 11, "end", 'style="fill:var(--red)"') + "</g>")
    o.append(f'<g class="{A.vis(10.2)}"><rect x="{RX + 10}" y="310" width="250" height="78" rx="8" style="fill:var(--greenf);stroke:var(--green);stroke-width:1.5"/>'
             + t(RX + 22, 332, "effects applied: one per key", "b", 13) + t(RX + 22, 350, "reserve-stock: 1 (2 calls, 1 key)", "m", 11.5)
             + t(RX + 22, 370, "the downstream deduplicates by key", "mut", 12) + "</g>")

    # --- moving dots: A->downstream at 1.7 (payment), 3.7 (reserve), B->downstream at 9.6, 14.3
    def dot(t0, t1, x0, y0, x1, y1, color="var(--blue)"):
        c = A.move(t0, t1, x1 - x0, y1 - y0)
        return f'<circle cx="{x0}" cy="{y0}" r="6" fill="{color}" class="{c} tr"/>'
    o.append(dot(1.6, 1.95, LX + 230, 200, RX, 140))
    o.append(dot(3.6, 4.05, LX + 230, 200, RX, 186))
    o.append(dot(9.4, 9.85, LX + 230, 420, RX, 186 + 46))
    o.append(dot(14.1, 14.55, LX + 230, 420, RX, 140 + 92 + 46 - 46))

    # --- legend / limits
    o.append(t(24, 540, "Activities are at-least-once: the interrupted step did run twice (attempts 1 and 2).", "b", 13))
    o.append(t(24, 560, "Exactly-once effects come from the downstream deduplicating on the idempotency key (run id : scheduled event id), not from the engine.", "mut", 12.5))
    o.append(t(24, 580, "Attempt numbers live in the activity row, not in history: attempt 1 of step 2 never appears in the log.", "mut", 12.5))
    o.append("</svg>")
    return "\n".join(o).replace("@STYLE@", A.style())


# --------------------------------------------------------------------------------------------- architecture
def architecture():
    D = 12.0
    A = Anim(D)
    W, H = 980, 520
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}" role="img" aria-labelledby="t d">'
         '<title id="t">Architecture</title><desc id="d">A client starts workflows on a server, which appends history and an outbox row to '
         'PostgreSQL in one transaction. Processors read the outbox and due timers from PostgreSQL and hand tasks to matching; the server also '
         'pushes to matching after commit. Workers long-poll matching for tasks and report results and commands back to the server.</desc>',
         arrowhead(), "@STYLE@", f'<rect width="{W}" height="{H}" fill="var(--bg)"/>']
    o.append(t(24, 30, "Architecture: what moves where", "b", 20))

    def box(x, y, w, h, title, lines):
        s = f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="10" class="box"/>' + t(x + 14, y + 26, title, "b", 15)
        for i, ln in enumerate(lines):
            s += t(x + 14, y + 48 + 18 * i, ln, "mut", 12.5)
        return s
    o.append(box(24, 90, 150, 100, "Client", ["POST /api/workflows", "GET history"]))
    o.append(box(250, 70, 250, 140, "Server", ["frontend API + services;", "owns some shards by lease;", "every write is fenced on", "range_id and next_event_id"]))
    o.append(box(250, 330, 250, 150, "PostgreSQL", ["history_events (append-only)", "outbox: transfer_tasks", "timer_tasks, activity_state", "shard leases (range_id)"]))
    o.append(box(600, 330, 210, 120, "Processors", ["outbox scan -> tasks", "timer processor ->", "timeouts, sleeps"]))
    o.append(box(600, 70, 170, 120, "Matching", ["task queues in memory,", "on the shard's owner"]))
    o.append(box(850, 100, 110, 150, "Workers", ["SDK: replay", "history, run", "workflow code", "and activities"]))

    def arrow(d, n, lx, ly, label, anchor="middle"):
        return f'<path d="{d}" class="arrow" marker-end="url(#ah)"/>' + t(lx, ly, f"{n} {label}", "b", 12, anchor)
    o.append(arrow("M174,130 H250", "1", 212, 120, "start"))
    o.append(arrow("M375,210 V330", "2", 367, 256, "append history +", "end") + t(367, 270, "outbox row, one", "b", 12, "end") + t(367, 284, "transaction", "b", 12, "end"))
    o.append(arrow("M500,110 H600", "3", 550, 88, "push after")+t(550, 102, "commit", "b", 12, "middle"))
    o.append(arrow("M500,400 H600", "4", 550, 390, "scan"))
    o.append(arrow("M685,330 V190", "5", 693, 262, "tasks found", "start"))
    o.append(arrow("M600,345 L490,205", "6", 562, 322, "timers fire", "end"))
    o.append(f'<path d="M850,160 H770" class="arrow" marker-end="url(#ah)" marker-start="url(#ah)"/>' + t(810, 140, "7 long poll", "b", 12, "middle") + t(810, 182, "task back", "b", 12, "middle"))
    o.append(f'<path d="M905,100 V52 H420 V70" class="arrow" marker-end="url(#ah)"/>' + t(660, 46, "8 complete / fail, with commands", "b", 12, "middle"))
    o.append(t(24, 505, "Not in the picture because not built: Kafka (outbox scan delivers tasks) and any cloud deployment.", "mut", 12.5))

    def dot(t0, t1, pts, color="var(--blue)"):
        # straight segments; one dot per segment
        out = []
        for i, ((x0, y0), (x1, y1)) in enumerate(zip(pts, pts[1:])):
            seg = (t1 - t0) / (len(pts) - 1)
            c = A.move(round(t0 + i * seg, 2), round(t0 + (i + 1) * seg, 2), x1 - x0, y1 - y0)
            out.append(f'<circle cx="{x0}" cy="{y0}" r="6" fill="{color}" class="{c} tr"/>')
        return "".join(out)
    # at most two dots at a time: phases of 3 s
    o.append(dot(0.2, 0.9, [(174, 130), (250, 130)]))                      # 1
    o.append(dot(1.0, 2.0, [(375, 210), (375, 330)]))                      # 2
    o.append(dot(1.0, 1.8, [(500, 110), (600, 110)], "var(--green)"))      # 3 (with 2)
    o.append(dot(3.2, 3.8, [(850, 160), (770, 160)]))                      # worker polls
    o.append(dot(4.0, 4.6, [(770, 160), (850, 160)], "var(--green)"))      # task handed back
    o.append(dot(5.2, 7.4, [(905, 100), (905, 52), (420, 52), (420, 70)])) # 8
    o.append(dot(8.0, 8.8, [(500, 400), (600, 400)]))                      # 4
    o.append(dot(9.0, 9.8, [(685, 330), (685, 190)], "var(--green)"))      # 5
    o.append(dot(8.2, 9.6, [(600, 345), (490, 205)], "var(--amber)"))      # 6 (timer, with 5)
    o.append("</svg>")
    return "\n".join(o).replace("@STYLE@", A.style())


if __name__ == "__main__":
    import os
    here = os.path.dirname(os.path.abspath(__file__))
    for name, fn in (("life-of-a-crash.svg", life_of_a_crash), ("architecture.svg", architecture)):
        with open(os.path.join(here, name), "w") as f:
            f.write(fn())
        print("wrote", name)
