#!/usr/bin/env python3
"""Checks the rows of life-of-a-crash.svg against scenario 1's real history in a recording (docs/assets/raw.cast):
every event id and type, and who started what. Exits non-zero on any difference."""
import json, re, sys, importlib.util, os

here = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("b", os.path.join(here, "build-svgs.py")); b = importlib.util.module_from_spec(spec); spec.loader.exec_module(b)
text = "".join(e[2] for e in (json.loads(l) for l in list(open(os.path.join(here, "raw.cast")))[1:]) if e[1] == "o")
sec1 = text.split("== Scenario 2")[0]
real = {}
for m in re.finditer(r"^\s+(\d+)\s+(\w+)\s+(\S+)\s+(attempt \d+|-)\s+(for #\d+|-)\s+(by \w|-)", sec1, re.M):
    real[int(m[1])] = (m[2], m[3], m[4], m[6])
assert len(real) == 23, f"expected 23 real events, parsed {len(real)}"
bad = 0
for ids, ev, detail, _ in b.HISTORY:
    lo, hi = (int(ids), int(ids)) if "-" not in ids else map(int, ids.split("-"))
    for i in range(lo, hi + 1):
        rtype, act, attempt, by = real[i]
        ok = (ev.startswith("WorkflowTask") and rtype.startswith("WorkflowTask")) or rtype == ev
        if ev.startswith("ActivityTaskScheduled"): ok = ok and detail == act
        if "attempt" in detail: ok = ok and detail.startswith(attempt) and detail.endswith("by " + by.split()[-1])
        if ev.startswith("WorkflowTask") : ok = ok and detail.endswith(by.split()[-1]) if by != "-" else ok
        if not ok: bad += 1; print("MISMATCH", i, (ev, detail), real[i])
covered = {i for ids, *_ in b.HISTORY for i in range(int(ids.split("-")[0]), int(ids.split("-")[-1]) + 1)}
assert covered == set(range(1, 24)), "rows do not cover events 1..23"
print("life-of-a-crash rows match the real history of scenario 1:", "OK" if not bad else f"{bad} mismatches")
sys.exit(1 if bad else 0)
