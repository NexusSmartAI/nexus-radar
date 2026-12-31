# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Compares models by what the app would show: the raw answers go through the Java classes of the app itself (java/.../Measure.java),
with its own limits, its rules for riders, the own car and doubles. So a model with 80 published classes and one of ours can be
compared. Only single strips: following things over several pictures is not a part of it.
"""
import math
import re
import shutil
import struct
import subprocess
import tempfile
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np

from .classes import GROUPS
from .common import TRAINING, Problem, by_id, load_picture, read_lines, sha256, write_json, write_text
from .detect import OnnxModel, overlap, to_input
from .prepare import read_form
from .split import LATE
from .strip import metres

JAVA = "com/hadesvault/radar/core/detect/Measure.java"
PLACES = ("front", "rear", "left", "right")
MATCH = 0.5
NEAR_M = 10
# A thing that is known already needs this score, a new one the second, and one that is drawn at the first look the third.
# Measure.java gives the second for each kind; the others are LEAST_SCORE of Engine and CLEAR of Tracker.
CLEAR = 0.05
LIMITS = ("held", "new", "clear")
ROLLS = ("cycle", "vehicle")
# What a warning is about. An "object" and an animal are too rare in this material to choose a model by.
MAIN = ("person", "rider", "cycle", "vehicle")
LIGHTS = ("day", "dusk", "night")
# With fewer near people on foot in a light the number cannot judge it.
FEWEST_PEOPLE = 20
FEWEST = 10
NAMED = "vehicle with a name"


def rides(person, cycle):
    """The same rule as PostProcess.rides. Boxes: left, top, right, bottom."""
    middle = (person[0] + person[2]) / 2
    w = min(person[2], cycle[2]) - max(person[0], cycle[0])
    h = min(person[3], cycle[3]) - max(person[1], cycle[1])
    return (cycle[0] < middle < cycle[2] and w > 0 and h > 0 and person[3] <= cycle[3] + 0.1 * (cycle[3] - cycle[1])
            and w * h >= 0.5 * (person[2] - person[0]) * (person[3] - person[1]))


def things(boxes, view, in_the_way):
    """
    What the app should show. A rider and his two-wheeler are one thing, and the box of each of them, or of both together, is right.
    @param boxes (class, left, top, right, bottom)  @param in_the_way for each box, whether an "object" is shown there at all
    """
    cycles = [i for i, b in enumerate(boxes) if GROUPS[b[0]] == "cycle"]
    riders = {}
    for i, b in enumerate(boxes):
        if b[0] == "person":
            fits = [c for c in cycles if rides(b[1:], boxes[c][1:])]
            if fits:
                riders.setdefault(max(fits, key=lambda c: overlap(b[1:], boxes[c][1:])), []).append(i)
    away = {i for r in riders.values() for i in r}
    out = []
    for i, (name, *box) in enumerate(boxes):
        if i in away:
            continue
        group, places = GROUPS[name], [box]
        if i in riders:
            group = "rider"
            for r in riders[i]:
                p = boxes[r][1:]
                places += [p, [min(box[0], p[0]), min(box[1], p[1]), max(box[2], p[2]), max(box[3], p[3])]]
        far = min(metres(view, p) for p in places)
        # Low things far away are never shown, so nobody can miss them.
        out.append({"class": name, "group": group, "boxes": places, "near": far <= NEAR_M, "asked": group != "thing" or in_the_way[i]})
    return out


def can_be(group, kind):
    """Whether this word of the app says the right kind of thing."""
    if kind == "VEHICLE_OR_CYCLE":
        return group in ("rider", *ROLLS)
    said = GROUPS[kind.lower()]
    return said == group or group == "rider" and said in ("cycle", "person")


def says(name, kind):
    """@return "exact", "plain" or "wrong" for the word of the app"""
    word = kind.lower()
    if word == name:
        return "exact"
    return "plain" if word in ("vehicle", "vehicle_or_cycle", "animal", "object") or word == "person" else "wrong"


def judge(true, found, unclear):
    """
    @param found (kind, box), the surest first  @param unclear areas where nobody knows what is there
    @return for each true thing the word of the app or None, and what is wrong with the others: "double", "other kind", "nothing"
    """
    words, wrong = [None] * len(true), []
    for kind, box in found:
        fits = [(max(overlap(b, box) for b in t["boxes"]), i) for i, t in enumerate(true)]
        fits = [(o, i) for o, i in fits if o >= MATCH]
        right = [(o, i) for o, i in fits if can_be(true[i]["group"], kind)]
        free = [(o, i) for o, i in right if words[i] is None]
        if free:
            words[max(free)[1]] = kind
        elif right:
            wrong.append("double")
        elif any(_inside(box, u) >= 0.5 for u in unclear):
            continue
        else:
            wrong.append("other kind" if fits else "nothing")
    return words, wrong


def _inside(box, area):
    w = min(box[2], area[2]) - max(box[0], area[0])
    h = min(box[3], area[3]) - max(box[1], area[1])
    return max(0, w) * max(0, h) / max(1e-9, (box[2] - box[0]) * (box[3] - box[1]))


def compile_java(radar, out):
    """@param radar folder of nexus-radar whose classes are asked"""
    source = Path(radar) / "radar-core" / "src" / "main" / "java"
    if not (source / "com/hadesvault/radar/core/detect/PostProcess.java").exists():
        raise Problem(f"{radar} is not a folder of nexus-radar")
    javac = shutil.which("javac")
    if javac is None:
        raise Problem("javac is not installed; a JDK is needed")
    done = subprocess.run([javac, "-nowarn", "-encoding", "UTF-8", "-d", str(out), "-sourcepath", str(source), str(TRAINING / "java" / JAVA)],
                          capture_output=True, text=True, check=False)
    if done.returncode:
        raise Problem(f"The classes of {radar} do not fit Measure.java: {done.stderr[:600]}")


def ask_app(classes, model, labels, truth, pictures, size):
    """@return for each strip: whether an object is shown at each true box, and (kind, score, needed, box) of what the app finds"""
    with tempfile.TemporaryDirectory() as folder:
        answers, out = Path(folder) / "answers", Path(folder) / "out"
        with open(answers, "wb") as f:
            for key, t in truth.items():
                raw = model(to_input(load_picture(pictures / f"{key}.jpg"), size, keep_shape=False)[0])
                f.write(struct.pack("<ii", PLACES.index(t["view"]), len(t["boxes"])))
                for b in t["boxes"]:
                    f.write(struct.pack("<4f", *b[1:]))
                f.write(raw.astype("<f4").tobytes())
        done = subprocess.run(["java", "-cp", str(classes), JAVA[:-5].replace("/", "."), str(labels), str(answers), str(out)],
                              capture_output=True, text=True, check=False)
        lines = out.read_text("utf-8").splitlines() if out.exists() else []
    if done.returncode or len(lines) != len(truth):
        raise Problem(f"The classes of the app stopped: {done.stderr[:600]}")
    result = {}
    for key, line in zip(truth, lines):
        first, *rest = line.split(" | ")
        found = [r.split() for r in rest]
        result[key] = ([v == "1" for v in first.split()[1:]], [(k, float(s), float(n), [float(v) for v in b]) for k, s, n, *b in found])
    return result


def count(truth, answers, limit, more=0.0):
    """
    @param limit one of LIMITS  @param more is added to it, to compare models at the same number of wrong boxes
    @return Counter by (what, part of the pictures, ...)
    """
    c = Counter()
    for key, t in truth.items():
        in_the_way, found = answers[key]
        true = things([tuple(b) for b in t["boxes"]], t["view"], in_the_way)
        shown = [(k, b) for k, s, n, b in sorted(found, key=lambda f: -f[1])
                 if s >= more + (0 if limit == "held" else n + (CLEAR if limit == "clear" else 0))]
        words, wrong = judge(true, shown, t.get("unclear", ()))
        places = [("all", "all"), ("light", t["light"]), ("why", "regular" if t["why"] == "regular" else "chosen"), ("session", t["session"])]
        for place in places:
            c["strips", place] += 1
            for w in wrong:
                c["wrong", place] += 1
                c[w, place] += 1
            for thing, word in zip(true, words):
                if not thing["asked"]:
                    continue
                named = (NAMED,) if thing["group"] == "vehicle" and thing["class"] != "vehicle" else ()
                for group in (thing["group"], "class " + thing["class"], *named):
                    for far in ("near" if thing["near"] else "far", "any"):
                        c["true", place, group, far] += 1
                        c["seen", place, group, far] += word is not None
                    if word is not None:
                        c[says(thing["class"], word), place, group] += 1
    return c


def recall(c, group, far="near", place=("all", "all")):
    n = c["true", place, group, far]
    return c["seen", place, group, far] / n if n else math.nan


def middle(c, far="near", lights=LIGHTS):
    """The mean over kinds of things and lights, so that many cars by day do not hide a person at night."""
    values = [recall(c, g, far, ("light", light)) for g in MAIN for light in lights if c["true", ("light", light), g, far] >= FEWEST]
    return sum(values) / len(values) if values else 0.0


def wrong_rate(c, place=("all", "all")):
    return 100 * c["wrong", place] / max(1, c["strips", place])


def same_wrong(truth, answers, most):
    """The least change of the limit at which there are at most so many wrong boxes for 100 strips. @return change, counts"""
    for step in range(-15, 41):
        c = count(truth, answers, "new", step / 100)
        if wrong_rate(c) <= most:
            return step / 100, c
    return 0.4, c


def _block(key):
    """Strips of one minute show the same street, so they are no separate proofs. @return the minute, or the strip when it has no time"""
    m = re.fullmatch(r"(.+-\d{6})-(\d{6})-\w+", key)
    return (m[1], int(m[2]) // 60000) if m else key


def chance(truth, old, new, rounds=2000):
    """
    Takes whole minutes by lot, again and again. @return for what the new model has more than the old one: the values, in points,
    between which 90 of 100 lots lie. When both are above 0 the gain is hardly chance.
    """
    blocks = defaultdict(dict)
    for key, t in truth.items():
        blocks[_block(key)][key] = t
    whole = count(truth, old, "new")
    cells = [(g, ("light", light)) for light in LIGHTS for g in MAIN if whole["true", ("light", light), g, "near"] >= FEWEST]
    groups = [(g, ("all", "all")) for g in MAIN if whole["true", ("all", "all"), g, "near"]]
    lots = np.random.default_rng(1).multinomial(len(blocks), np.full(len(blocks), 1 / len(blocks)), rounds)
    values = []
    for answers in (old, new):
        counts = [count(part, answers, "new") for part in blocks.values()]

        def sums(what, place, *rest):
            return lots @ np.array([c[(what, place, *rest)] for c in counts], float)
        seen = {k: sums("seen", k[1], k[0], "near") / np.maximum(1, sums("true", k[1], k[0], "near")) for k in cells + groups}
        v = {"mean": np.mean([seen[k] for k in cells], axis=0)} if cells else {}
        v.update({light: np.mean([seen[k] for k in cells if k[1][1] == light], axis=0) for light in LIGHTS if any(k[1][1] == light for k in cells)})
        v.update({k[0]: seen[k] for k in groups})
        v["wrong boxes"] = sums("wrong", ("all", "all")) / np.maximum(1, sums("strips", ("all", "all")))
        values.append(v)
    return {k: [round(100 * float(q), 1) for q in np.quantile(values[1][k] - values[0][k], (0.05, 0.95))] for k in values[0]}


def table(names, rows):
    """@param rows (title, one text for each model)"""
    return "\n".join(["| | " + " | ".join(names) + " |", "|---|" + "---|" * len(names)]
                     + [f"| {title} | " + " | ".join(cells) + " |" for title, cells in rows])


def _seen(c, group, far, place=("all", "all")):
    n = c["true", place, group, far]
    return f"{100 * recall(c, group, far, place):.0f} % of {n}" if n else "-"


def _naming(c, group):
    words = [c[w, ("all", "all"), group] for w in ("exact", "plain", "wrong")]
    return " / ".join(f"{100 * w / sum(words):.0f}" for w in words) if any(words) else "-"


def report(names, counts, sames, chances=None):
    """
    @param counts limit -> model -> counts  @param sames model -> (change, counts) at as many wrong boxes as the first model
    @param chances model -> result of chance
    """
    new, everywhere = [counts["new"][n] for n in names], ("all", "all")
    groups = [g for g in (*MAIN, NAMED, "animal", "thing") if new[0]["true", everywhere, g, "any"]]
    classes = sorted({k[2] for k in new[0] if k[0] == "true" and k[2].startswith("class ")})
    places = sorted({k[1] for k in new[0] if k[0] == "strips"})
    strips = new[0]["strips", everywhere]
    wrong = [(f"{k[0]}: {k[1]}, {new[0]['strips', k]} strips", [f"{wrong_rate(c, k):.0f}" for c in new]) for k in places]
    wrong += [(f"of these {w}", [f"{100 * c[w, everywhere] / strips:.0f}" for c in new]) for w in ("nothing", "other kind", "double")]
    parts = [f"{strips} strips. Seen: the app shows a thing of the right kind (person, two-wheeler, vehicle, ...) there, with at least "
             f"{MATCH:.0%} of the area in common. Near: within {NEAR_M} m. A rider and his two-wheeler are one thing. An object counts only "
             "where the app would show one.", "### Wrong boxes for 100 strips, limit \"new\"\n\n" + table(names, wrong)]
    for limit in LIMITS:
        these = [counts[limit][n] for n in names]
        parts.append(f"### Near things seen, limit \"{limit}\"\n\n" + table(
            names, [(g, [_seen(c, g, "near") for c in these]) for g in groups]
            + [("wrong boxes for 100 strips", [f"{wrong_rate(c):.0f}" for c in these])]))
    parts.append("### Far things seen, limit \"new\"\n\n" + table(names, [(g, [_seen(c, g, "far") for c in new]) for g in groups]))
    for dim, value in places:
        if dim in ("light", "why", "session"):
            parts.append(f"### {dim} {value}: near things seen, limit \"new\"\n\n"
                         + table(names, [(g, [_seen(c, g, "near", (dim, value)) for c in new]) for g in groups]))
    for light in LIGHTS:
        if new[0]["strips", ("light", light)]:
            parts.append(f"### light {light}: each class, near and far, limit \"new\"\n\n" + table(
                names, [(k[6:], [_seen(c, k, "any", ("light", light)) for c in new]) for k in classes]))
    parts.append("### Each class, near and far, limit \"new\"\n\n" + table(names, [(k[6:], [_seen(c, k, "any") for c in new]) for k in classes]))
    parts.append("### The word for what was seen: exact / plain / wrong name, in %\n\n"
                 + table(names, [(k[6:], [_naming(c, k) for c in new]) for k in classes]))
    parts.append(f"### With the limit moved so that each has as few wrong boxes as {names[0]}\n\n" + table(
        names, [("limit moved by", [f"{sames[n][0]:+.2f}" for n in names])]
        + [(f"near {g}", [_seen(sames[n][1], g, "near") for n in names]) for g in groups]))
    parts.append("### Mean of near persons, riders, two-wheelers and vehicles over day, dusk and night, in %\n\n" + table(
        names, [("as the app is", [f"{100 * middle(c):.1f}" for c in new]),
                ("as few wrong boxes as the first", [f"{100 * middle(sames[n][1]):.1f}" for n in names])]))
    if chances:
        keys = list(next(iter(chances.values())))
        parts.append(f"### More than {names[0]}, in points: 90 of 100 lots of whole minutes lie between\n\n" + table(
            list(chances), [(k, [f"{v[k][0]:+.1f} to {v[k][1]:+.1f}" for v in chances.values()]) for k in keys]))
    return "\n\n".join(parts) + "\n"


def more_wrong(new, old):
    """@return the most that new has more than old in one of the lights, in wrong boxes for 100 strips"""
    return max(wrong_rate(new, ("light", w)) - wrong_rate(old, ("light", w)) for w in LIGHTS if old["strips", ("light", w)])


def choose(names, new, sames, chances=None):
    """
    The rule, written before the results that it judged. The first model is the present one. A new one is only taken when, with the
    limits of the app: people on foot who are near are not seen less often in any light that has enough of them; riders, two-wheelers and
    vehicles are seen more often, and hardly by chance; and there are no more wrong boxes in any light. The best of them has the best
    mean at as many wrong boxes as the present one.
    """
    old = new[names[0]]
    good, why = [], {}
    for n in names[1:]:
        c, faults = new[n], []
        less = [w for w in LIGHTS if old["true", ("light", w), "person", "near"] >= FEWEST_PEOPLE
                and recall(c, "person", place=("light", w)) < recall(old, "person", place=("light", w))]
        if less:
            faults.append("sees fewer near people: " + ", ".join(less))
        for g in MAIN[1:]:
            if not old["true", ("all", "all"), g, "near"]:
                continue
            if recall(c, g) <= recall(old, g) or chances and chances[n][g][0] <= 0:
                faults.append(f"not surely more: {g}")
        if more_wrong(c, old) > 0:
            faults.append("more wrong boxes: " + ", ".join(
                w for w in LIGHTS if old["strips", ("light", w)] and wrong_rate(c, ("light", w)) > wrong_rate(old, ("light", w))))
        if faults:
            why[n] = "; ".join(faults)
        else:
            good.append(n)
    best = max(good, key=lambda n: middle(sames[n][1]), default=None)
    return {"best": best, "not_taken": why}


def moved(raw, by):
    """What the file will answer after weights.surer."""
    out = np.array(raw)
    p = np.clip(out[:, 4], 1e-7, 1 - 1e-7)
    out[:, 4] = 1 / (1 + (1 - p) / p * math.exp(-by))
    return out


def least(rate, most, low=-2.0, high=2.0):
    """@param rate gives the wrong boxes for a change of the logit  @return the highest change with at most so many"""
    if rate(low) > most:
        raise Problem("This model has too many wrong boxes however unsure it is made")
    if rate(high) <= most:
        return high
    while high - low > 0.03:
        at = (low + high) / 2
        low, high = (at, high) if rate(at) <= most else (low, at)
    return low


def calibrate(data, radar, models, weights, target):
    """
    A model that is always surer than the present one would only look better, because the limits of the app are fixed. This makes
    it as sure as fits: with the limits of the app it has no more wrong boxes than the present model, in no light of the validation part.
    @param models the present file and the new one  @param weights what the new file was made of  @param target gets the changed weights
    """
    from .weights import run_surer
    if len(models) != 2:
        raise Problem("--models needs the present file and the new one")
    size = tuple(read_form(data)["size"])
    pictures = data / "coco" / "val"
    truth = by_id(read_lines(data / "coco" / "val.jsonl"), "val.jsonl")
    truth = {k: t for k, t in truth.items() if t["view"] in PLACES}
    with tempfile.TemporaryDirectory() as classes:
        compile_java(radar, classes)

        def ask(model, path):
            return count(truth, ask_app(classes, model, Path(path).parent / "labels.txt", truth, pictures, size), "new")
        old = ask(OnnxModel(models[0], size), models[0])
        new = OnnxModel(models[1], size)
        raws = [new(to_input(load_picture(pictures / f"{k}.jpg"), size, keep_shape=False)[0]) for k in truth]

        def after(by):
            answers = iter(raws)
            return ask(lambda _: moved(next(answers), by), models[1])
        by = least(lambda by: more_wrong(after(by), old), 0)
        result = {"wrong_for_100": {n: round(wrong_rate(c), 1) for n, c in (("present", old), ("before", after(0)), ("now", after(by)))}}
    return {**result, **run_surer(weights, round(by, 4), target)}


def run(data, runs, radar, models, parts=("val",), final=False):
    """@param models files *.onnx with their labels.txt beside them; the first one is the present model"""
    tested = [p for p in parts if p in ("test", LATE)]
    mark = runs / "final" / "tested.json"
    if tested and not final:
        raise Problem("The test parts are for one single measurement at the end: --final")
    if tested and mark.exists():
        raise Problem(f"The test parts were measured already, see {mark.parent}. A second look would not be honest.")
    names = [Path(m).parent.name for m in models]
    if len(set(names)) != len(names):
        raise Problem("Each model needs a folder of its own; its name is the name of the model")
    size = tuple(read_form(data)["size"])
    out = {}
    with tempfile.TemporaryDirectory() as classes:
        compile_java(radar, classes)
        for part in parts:
            truth = by_id(read_lines(data / "coco" / f"{part}.jsonl"), f"{part}.jsonl")
            truth = {k: t for k, t in truth.items() if t["view"] in PLACES}
            counts, sames, chances, first = defaultdict(dict), {}, {}, None
            for name, path in zip(names, models):
                labels = Path(path).parent / "labels.txt"
                if not labels.exists():
                    raise Problem(f"There is no {labels}")
                answers = ask_app(classes, OnnxModel(path, size), labels, truth, data / "coco" / part, size)
                for limit in LIMITS:
                    counts[limit][name] = count(truth, answers, limit)
                if first is None:
                    first = answers
                else:
                    chances[name] = chance(truth, first, answers)
                sames[name] = same_wrong(truth, answers, wrong_rate(counts["new"][names[0]]))
            text = report(names, counts, sames, chances)
            folder = mark.parent if part in tested else runs / "measured"
            write_text(folder / f"{part}.md", f"# {part}\n\n" + text)
            result = {"wrong_for_100": {n: round(wrong_rate(counts["new"][n]), 1) for n in names},
                      "mean": {n: round(middle(counts["new"][n]), 4) for n in names},
                      "mean_at_same_wrong": {n: round(middle(sames[n][1]), 4) for n in names},
                      "limit_moved": {n: sames[n][0] for n in names}, "report": str(folder / f"{part}.md")}
            result.update(choose(names, counts["new"], sames, chances))
            result["more_than_the_first"] = chances
            write_json(folder / f"{part}.json", result)
            out[part] = result
    if tested:
        write_json(mark, {"parts": list(tested), "models": {n: sha256(m) for n, m in zip(names, models)}})
    return out
