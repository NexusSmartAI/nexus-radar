# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 6: training, validation and test by session. Neighbouring pictures look the same, so never by picture."""
import random

from .common import Problem, read_json, write_json
from .labels import read_checked

PARTS = ("train", "val", "test")
# Written into split.json by hand only: a second test part whose drive is also in the training, so weaker proof. The end of
# a long drive after a gap; its pictures have a session name of their own. Reported apart, never together with test.
LATE = "day_test"
# Also only by hand: pictures of no use for any part, such as those of the gap before a second test part.
UNUSED = "unused"
SHARES = {"train": 0.7, "val": 0.1, "test": 0.2}
TRIES = 3000


def profile(crops, labels):
    """For each session: how many pictures and how many objects of each class, view and light."""
    out = {}
    for key, boxes in labels.items():
        c = crops[key]
        p = out.setdefault(c["session"], {})
        marks = ["pictures", f"view {c['view']}", f"light {c['light']}"] + [f"class {b[0]}" for b in boxes]
        for m in marks:
            p[m] = p.get(m, 0) + 1
    return out


def cost(plan, sessions, totals):
    """0 when every class, view and light is shared out as wished. What is absent from a part costs extra."""
    sums = {p: {} for p in PARTS}
    for s, part in plan.items():
        for mark, n in sessions[s].items():
            sums[part][mark] = sums[part].get(mark, 0) + n
    total = 0.0
    for mark, all_of_it in totals.items():
        weight = 5 if mark == "pictures" else 1
        for part in PARTS:
            share = sums[part].get(mark, 0) / all_of_it
            total += weight * abs(share - SHARES[part]) / SHARES[part]
            if share == 0:
                total += 2
    return total


def make(sessions, fixed=None, seed=1):
    """@param fixed sessions of an earlier split: they stay where they are, so that the test stays honest"""
    late = {s: p for s, p in (fixed or {}).items() if p in (LATE, UNUSED)}
    sessions = {s: p for s, p in sessions.items() if s not in late}
    fixed = {s: p for s, p in (fixed or {}).items() if s in sessions}
    if len(sessions) < 3:
        raise Problem(f"Only {len(sessions)} sessions (engine starts) with checked pictures. At least 3 are needed, "
                      "and 10 or more for a useful test.")
    totals = {}
    for p in sessions.values():
        for mark, n in p.items():
            totals[mark] = totals.get(mark, 0) + n
    free = sorted(s for s in sessions if s not in fixed)
    if not free:
        return {**fixed, **late}
    rng = random.Random(seed)
    best, best_cost = None, None
    for _ in range(TRIES):
        plan = dict(fixed)
        for s in free:
            plan[s] = rng.choices(PARTS, weights=[SHARES[p] for p in PARTS])[0]
        missing = [p for p in PARTS if p not in plan.values()]
        for part, s in zip(missing, rng.sample(free, len(free))):
            plan[s] = part
        if set(plan.values()) != set(PARTS):
            continue
        c = cost(plan, sessions, totals)
        if best is None or c < best_cost:
            best, best_cost = plan, c
    if best is None:
        raise Problem("The sessions cannot be shared out to training, validation and test")
    return {**best, **late}


def check_plan(value):
    plan = value.get("sessions") if isinstance(value, dict) else None
    if not isinstance(plan, dict) or any(p not in (*PARTS, LATE, UNUSED) for p in plan.values()):
        raise Problem("split.json is damaged")
    return plan


def run(data):
    crops, labels = read_checked(data)
    sessions = profile(crops, labels)
    path = data / "split.json"
    before = check_plan(read_json(path)) if path.exists() else {}
    plan = make(sessions, before)
    # Also keep the sessions that have no checked picture at the moment.
    whole = read_json(path) if path.exists() else {}
    write_json(path, {**whole, "sessions": dict(sorted({**before, **plan}.items()))})
    out = {}
    for part in (*PARTS, LATE) if LATE in plan.values() else PARTS:
        chosen = [s for s in sessions if plan[s] == part]
        out[part] = {"sessions": len(chosen), "pictures": sum(sessions[s]["pictures"] for s in chosen)}
    marks = {m for p in sessions.values() for m in p}
    out["not_in_test"] = sorted(m for m in marks if not any(m in sessions[s] for s in sessions if plan[s] == "test"))
    return out
