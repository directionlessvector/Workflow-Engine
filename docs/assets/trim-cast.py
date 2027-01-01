#!/usr/bin/env python3
"""Cut and re-pace an asciinema v2 recording of demo/crash-recovery.sh. Stdlib only.

What it does (and the only things it does):
  * drops whole output events (it never edits the text of an event that it keeps);
  * keeps scenario 1 in full, and from scenario 2 only the header, the worker start, the server kill, the
    explanation of the second run and the PASS lines;
  * replaces the real time between events with a fixed pace plus a hold after the lines a viewer needs to read;
  * sets the terminal size in the header.
Usage: trim-cast.py RAW.cast OUT.cast [cols rows]
"""
import json
import sys

# (prefix of the event text, seconds to hold after it)
HOLDS = [
    ("SIGKILL -> worker A", 1.5),
    ("worker B started", 1.2),
    ("workflow COMPLETED", 2.0),
    ("interrupted step keys", 3.0),
    ("SIGKILL -> server #1", 1.5),
    ("released the held call", 1.5),
    ("step 2 ran twice", 3.0),
    ("22 checks passed", 5.0),
]
SCENARIO2_KEEP = ("\r\n== Scenario 2", "worker C started", "SIGKILL -> server #1", "server #2 started",
                  "released the held call", "workflow COMPLETED", "step 2 ran twice", "\r\n== RESULT")
PACE = 0.12


def main():
    raw, out = sys.argv[1], sys.argv[2]
    cols = int(sys.argv[3]) if len(sys.argv) > 3 else 92
    rows = int(sys.argv[4]) if len(sys.argv) > 4 else 40
    lines = [json.loads(line) for line in open(raw)]
    header, events = lines[0], [e for e in lines[1:] if e[1] == "o"]
    kept, in_s2, dropped = [], False, 0
    for t, kind, text in events:
        if text.startswith("\r\n== Scenario 2"):
            in_s2 = True
        keep = (not in_s2) or text.startswith(SCENARIO2_KEEP) or text.startswith("22 checks passed") or "checks passed" in text
        if text.startswith("\r\n== RESULT") or "checks passed" in text:
            keep = True
        if in_s2 and text.startswith("workflow COMPLETED") and not text.startswith("workflow COMPLETED 2"):
            keep = False  # the scenario-1 line is before the switch; this guards nothing else
        if keep:
            kept.append(text)
        else:
            dropped += 1
    assert all(k in [e[2] for e in events] for k in kept), "a kept event is not a recorded event"
    header.update(width=cols, height=rows)
    t = 0.5
    with open(out, "w") as f:
        f.write(json.dumps(header) + "\n")
        for text in kept:
            f.write(json.dumps([round(t, 3), "o", text]) + "\n")
            t += PACE + next((h for p, h in HOLDS if text.startswith(p) or p in text[:60]), 0)
    print(f"kept {len(kept)} events, dropped {dropped}, {t:.1f} s of playback")


main()
