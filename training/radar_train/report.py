# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 10: the test report. What was missed comes first, for each class, view, light and speed."""
import math

from .classes import BANDS, GROUPS, LABEL_CLASSES, LIGHTS, MODEL_CLASSES, SIZE_FACTORS, VIEWS, model_class, plain
from .common import Problem, by_id, read_lines, sha256, write_json, write_text
from .detect import overlap, read_predictions

MATCH = 0.5
FEW = 30
NEAR = 0.3        # Thresholds.MEDIUM of the app: from this size on it warns
SCORE = 0.5       # first value of minScore in the app
KEYS = ("objects", "missed", "plain_word", "wrong_kind", "near", "near_missed")


def is_near(name, box):
    """The same size as in Boxes.java of the app."""
    return max(box[3] - box[1], 0.75 * (box[2] - box[0])) * SIZE_FACTORS.get(name, 1) >= NEAR


def match(truth, answers):
    """
    @param truth list of (class, l, t, r, b)   @param answers best score first
    @return for each true box the class that was answered or None, and the classes of the false alarms
    """
    result, false = [None] * len(truth), []
    for a in answers:
        best, at = MATCH, None
        for i, t in enumerate(truth):
            if result[i] is None and GROUPS[t[0]] == GROUPS[a["class"]]:
                o = overlap(t[1:], a["box"])
                if o >= best:
                    best, at = o, i
        if at is None:
            false.append(a["class"])
        else:
            result[at] = a["class"]
    return result, false


def highest_rate(missed, objects):
    """Upper end of the 95 % range (Wilson): with few objects the true rate of misses may be this high."""
    if objects == 0:
        return 1.0
    z, p = 1.96, missed / objects
    middle = p + z * z / (2 * objects)
    spread = z * math.sqrt(p * (1 - p) / objects + z * z / (4 * objects * objects))
    return min(1.0, (middle + spread) / (1 + z * z / objects))


def evaluate(truth, answers, min_score=SCORE):
    """@return counts by (dimension, value, class), pictures by (dimension, value), false alarms, IDs with misses"""
    if set(truth) != set(answers):
        raise Problem("The answers do not belong to these test pictures. Run predict again.")
    counts, pictures, false, misses = {}, {}, {}, {}
    for key, t in truth.items():
        places = (("all", "all"), ("view", t["view"]), ("light", t["light"]), ("speed", t["speed_band"]))
        boxes = [tuple(b) for b in t["boxes"]]
        shown = sorted((a for a in answers[key] if a["score"] >= min_score), key=lambda a: -a["score"])
        found, wrong = match(boxes, shown)
        for place in places:
            pictures[place] = pictures.get(place, 0) + 1
            false[place] = false.get(place, 0) + len(wrong)
        for c in wrong:
            false[("class", c)] = false.get(("class", c), 0) + 1
        for box, answer in zip(boxes, found):
            near = is_near(box[0], box[1:])
            right = model_class(box[0])
            for place in places:
                c = counts.setdefault((*place, box[0]), dict.fromkeys(KEYS, 0))
                c["objects"] += 1
                c["missed"] += answer is None
                # "vehicle" for a lorry says too little, but nothing wrong.
                c["plain_word"] += answer not in (None, right) and answer == plain(right)
                c["wrong_kind"] += answer not in (None, right, plain(right))
                c["near"] += near
                c["near_missed"] += near and answer is None
            if answer is None:
                misses.setdefault(key, []).append(box[0])
    return counts, pictures, false, misses


def _rows(counts, place):
    return [(c, counts[(*place, c)]) for c in LABEL_CLASSES if (*place, c) in counts]


def _share(part, whole):
    return f"{100 * part / whole:.0f} %" if whole else "-"


def table(rows):
    out = ["| Class | Objects | Missed | Missed, may be up to | Near objects | Near missed | Seen, only the plain word | Seen, wrong name |",
           "|---|---|---|---|---|---|---|---|"]
    for name, c in rows:
        few = " (too few to judge)" if c["objects"] < FEW else ""
        out.append(f"| {name} | {c['objects']}{few} | {c['missed']} ({_share(c['missed'], c['objects'])}) "
                   f"| {100 * highest_rate(c['missed'], c['objects']):.0f} % | {c['near']} "
                   f"| {c['near_missed']} ({_share(c['near_missed'], c['near'])}) | {c['plain_word']} | {c['wrong_kind']} |")
    return "\n".join(out)


def text(counts, pictures, false, sessions, min_score):
    n = pictures[("all", "all")]
    tested = {k[2] for k in counts}
    parts = [f"{n} test pictures of {sessions} sessions that were not used for training. Answers below a score of "
             f"{min_score} are ignored. \"Missed\" means that no box of the same kind (person, cycle, vehicle, animal, sign, "
             f"other thing) overlaps the object by {MATCH:.0%}. \"Near\" means big enough, for its kind, for the app to warn. "
             "Heads and number plates were blurred in these pictures.",
             "### All\n\n" + table(_rows(counts, ("all", "all")))]
    for title, dim, values in (("View", "view", VIEWS), ("Light", "light", LIGHTS), ("Speed in km/h", "speed", BANDS)):
        for v in values:
            if (dim, v) in pictures:
                rows = _rows(counts, (dim, v))
                parts.append(f"### {title}: {v}\n\n{pictures[(dim, v)]} pictures, "
                             f"{false[(dim, v)]} false alarms.\n\n" + (table(rows) if rows else "No objects."))
            else:
                parts.append(f"### {title}: {v}\n\nNot tested.")
    lines = [f"- {c}: {false[('class', c)]}" for c in MODEL_CLASSES if ("class", c) in false]
    parts.append(f"### False alarms\n\n{false[('all', 'all')]} in {n} pictures.\n\n" + "\n".join(lines))
    missing = [c for c in MODEL_CLASSES if c not in tested]
    if missing:
        parts.append("### Never tested\n\n" + ", ".join(missing) + ". Nothing can be said about them.")
    return "\n\n".join(p.rstrip() for p in parts) + "\n"


def run(data, runs, min_score=SCORE):
    if not 0 < min_score < 1:
        raise Problem("The score must be between 0 and 1")
    path = data / "coco" / "test.jsonl"
    truth = by_id(read_lines(path), "test.jsonl")
    head, answers = read_predictions(data / "predictions-test.jsonl")
    if head["truth"] != sha256(path) or head.get("part") != "test":
        raise Problem("The test pictures have changed since predict. Run predict again.")
    counts, pictures, false, misses = evaluate(truth, answers, min_score)
    sessions = len({t["session"] for t in truth.values()})
    body = text(counts, pictures, false, sessions, min_score)
    write_text(runs / "report.md", body)
    write_json(runs / "report.json", {
        "model": head["model"], "min_score": min_score, "pictures": len(truth), "sessions": sessions, "text": body,
        "counts": [{"by": k[0], "value": k[1], "class": k[2], **v} for k, v in sorted(counts.items())]})
    # Private: IDs of pictures, for looking at the mistakes.
    write_lines_of_misses(data, misses)
    everything = [v for k, v in counts.items() if k[0] == "all"]
    return {"objects": sum(c["objects"] for c in everything), "missed": sum(c["missed"] for c in everything),
            "false_alarms": false[("all", "all")], "report": str(runs / "report.md")}


def write_lines_of_misses(data, misses):
    write_text(data / "misses.txt", "".join(f"{k} {' '.join(v)}\n" for k, v in sorted(misses.items())))
