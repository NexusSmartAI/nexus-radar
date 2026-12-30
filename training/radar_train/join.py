# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 4 with a large model, second half: joins what the large model said in its runs with the suggestions of suggest.py.
Where the two disagree about the name, the plain word is taken. The result has only the classes of the first round.
"""
import numpy as np

from . import names as naming
from .classes import GROUPS, MODEL_CLASSES, PLAIN, ROUND_CLASSES
from .common import Problem, by_id, read_lines, write_json, write_lines
from .detect import overlap
from .strip import own_car
from .suggest import read_suggested
from .teacher import load_runs

SAME = 0.5
SHOWN = {"person": 0.4, "cycle": 0.4, "vehicle": 0.45, "animal": 0.6, "thing": 0.6}   # with two runs
ALONE = 0.6       # with one run
APP_ALONE = 0.7   # what only the present way has found
KEPT = 0.06       # what is not shown is kept from here on: its edges are better than those that somebody reads by eye
NAMED = 0.6
SURE_NAME = {"three_wheeler": 0.6}   # of names.py; with it nine of ten are right even among hard cases
SURE_ELSE = 0.75
LIKELY_NAME = 0.55
NOTHING = 0.8     # names.py takes it for a wall or a shadow
MAYBE = 0.15
TINY = (0.01, 0.055)   # width and height; below, it is 5 x 9 pixels for the network
WIDEST = 0.9      # a box over the whole strip is nearly always nothing
BIGGEST_THING = 0.08   # nearly always a wall or glare
INSIDE = 0.85
FEWEST_OWN = 8
BIGGEST_OWN = 0.12   # share of the strip that a part of the own car can take
EXACT = ("person", "bicycle", "motorcycle", "car", "truck", "bus")   # the names in which COCO and the first round agree


def share_inside(small, big):
    w = min(small[2], big[2]) - max(small[0], big[0])
    h = min(small[3], big[3]) - max(small[1], big[1])
    return max(0, w) * max(0, h) / max(1e-9, (small[2] - small[0]) * (small[3] - small[1]))


def strength(thing):
    """
    A leaf that is a bit of a bird, a cow and a bear is not surely an animal. But a blurred car that is a bit of a car, a lorry
    and a bus surely is a vehicle.
    """
    best, all_ = float(thing["values"].max()) / len(thing["runs"]), thing["score"]
    if thing["kind"] in ("animal", "thing"):
        return min(best, all_)
    return (min(best, all_) + all_) / 2


def surely(thing, least=0.6):
    """@return the learned name, if it is clear enough"""
    names = thing.get("names") or {}
    best = max(names, key=names.get, default=None)
    return best if best and names[best] >= least else None


def double(a, b):
    """
    Two boxes of one kind around the same thing: nearly the same place, or one a good part of the other.
    A three-wheeler in front of a bus is inside its box, but has a name of its own.
    """
    weak, strong = a["box"], b["box"]
    if overlap(weak, strong) > 0.45:
        return True
    if surely(a) and surely(b) and surely(a) != surely(b):
        return False
    ratio = area(weak) / area(strong)
    if a["kind"] == "person":  # Two riders on one motorcycle.
        return ratio > 0.5 and share_inside(weak, strong) > 0.8
    return share_inside(weak, strong) > 0.8 and ratio > 0.25 or share_inside(strong, weak) > 0.8 and ratio < 4


def cluster(runs):
    """@param runs of teacher.found @return things: box, kind, score, values, inside, runs. The surest first."""
    things = []
    for n, run in enumerate(runs):
        for box, kind, score, values, inside in run:
            best = max((t for t in things if t["kind"] == kind and n not in t["runs"]),
                       key=lambda t: overlap(t["box"], box), default=None)
            if best is None or overlap(best["box"], box) <= SAME:
                things.append({"box": box, "kind": kind, "score": score, "values": values.astype(float), "runs": {n},
                               "inside": inside.astype(float) * score, "weight": score, "all": [(score, box)]})
                continue
            best["runs"].add(n)
            best["values"] += values
            best["inside"] += inside.astype(float) * score
            best["weight"] += score
            best["all"].append((score, box))
            if score > best["score"]:
                best["score"], best["box"] = score, box
    for t in things:
        # The mean of what nearly agrees is steadier than one run.
        near = [(s, b) for s, b in t.pop("all") if overlap(b, t["box"]) > 0.75]
        t["box"] = tuple(sum(s * b[i] for s, b in near) / sum(s for s, _ in near) for i in range(4))
        t["inside"] /= t.pop("weight")
    return sorted(things, key=lambda t: -t["score"])


def is_own(view, box, kind, places):
    """@param places boxes of the own car in this view, as the large model sees it; see own_places"""
    return own_car(view, box, kind) or any(overlap(box, p) > 0.6 or share_inside(box, p) > 0.9 for p in places)


def area(box):
    return (box[2] - box[0]) * (box[3] - box[1])


def own_places(boxes, pictures, often=0.12):
    """
    The own car is always in the same place of a view.
    @param boxes of many pictures of one view @return places where a box was in so many of these pictures
    """
    boxes, out = np.asarray(boxes, float).reshape(-1, 4), []
    while len(boxes):
        # A cell of 0.05 is fine enough to find the place, and the middle value of all near it says it exactly.
        cells, back, counts = np.unique((boxes / 0.05).round().astype(int), axis=0, return_inverse=True, return_counts=True)
        place = np.median(boxes[back.ravel() == counts.argmax()], axis=0)
        near = np.array([overlap(b, place) > 0.7 for b in boxes])
        if near.sum() < max(FEWEST_OWN, often * pictures):
            break
        out.append(tuple(np.median(boxes[near], axis=0).round(4).tolist()))
        boxes = boxes[[overlap(b, place) <= 0.5 for b in boxes]]
    return out


def word(thing, app, names):
    """@param app class of the present way or None @param names shares of names.py or None @return class, other likely ones"""
    kind, values = thing["kind"], thing["values"]
    if kind == "person":
        return "person", []
    if kind in ("animal", "thing"):
        return PLAIN[kind], []
    exact = MODEL_CLASSES[int(np.argmax(values))]
    if kind == "cycle":
        other = {"bicycle": "motorcycle", "motorcycle": "bicycle"}[exact]
        torn = values.max() < NAMED * values.sum() or app == other
        return exact, [other] if torn else []
    if names:
        best = max(names, key=names.get)
        others = [n for n in sorted(names, key=names.get, reverse=True) if names[n] >= MAYBE]
        if names[best] >= SURE_NAME.get(best, SURE_ELSE):
            return best, []
        # Less sure, but the large model says the same and the present way does not object.
        if names[best] >= LIKELY_NAME and best == exact and app in (None, exact, "vehicle"):
            return best, [n for n in others if n != best][:2]
        return "vehicle", others[:2]
    maybe = ["three_wheeler", "van"]
    if exact not in EXACT or values.max() < NAMED * values.sum() or thing.get("torn"):
        return "vehicle", maybe
    return (exact if app in (None, exact, "vehicle") else "vehicle"), maybe


def join(runs, app, view, places=(), guess=None):
    """
    @param runs answers of the large model, see teacher.found
    @param app boxes of suggest.merge
    @param guess names.guess for one thing, or None
    @return boxes to show, from left to right, and boxes that are only kept
    """
    left = [a for a in app if a["kind"] in SHOWN and not is_own(view, a["box"], a["kind"], places)]
    clusters = []
    for t in cluster(runs):
        w, h = t["box"][2] - t["box"][0], t["box"][3] - t["box"][1]
        if t["kind"] == "sign" or w < TINY[0] or h < TINY[1] or is_own(view, t["box"], t["kind"], places):
            continue
        t["score"] = strength(t)
        t["names"] = guess(naming.describe(t["inside"], t["box"])) if guess and t["kind"] == "vehicle" else None
        nothing = t["names"].pop("nothing", 0) if t["names"] else 0
        if t["names"]:
            t["names"] = {k: v / max(1e-9, 1 - nothing) for k, v in t["names"].items()}
            if t["names"].pop("cycle", 0) > 0.5:
                # A motorcycle that the large model takes for a car as well. It mostly has a box as a motorcycle, too.
                t.update(kind="cycle", names=None, values=np.eye(len(MODEL_CLASSES))[MODEL_CLASSES.index("motorcycle")])
        seen = len(t["runs"]) > 1 or any(a["kind"] == t["kind"] and overlap(a["box"], t["box"]) > SAME for a in left)
        t["enough"] = t["score"] >= (SHOWN[t["kind"]] if seen else ALONE) and nothing < NOTHING and w < WIDEST
        t["enough"] = t["enough"] and not (t["kind"] == "thing" and w * h > BIGGEST_THING)
        clusters.append(t)
    things = []
    # What is not shown must not hide its neighbours, so it comes last.
    for t in sorted(clusters, key=lambda t: (not t["enough"], -t["score"])):
        # A rider and his motorcycle are nearly in the same place, and both count.
        same = [o for o in things if overlap(o["box"], t["box"]) > 0.6 and (o["kind"] == "person") == (t["kind"] == "person")]
        # A three-wheeler is a car and a motorcycle at once to COCO. But a big motorcycle near by is a bit of a car, too.
        for o in same:
            if o["kind"] == "vehicle" and t["kind"] == "cycle" and t["score"] > 0.5 * o["score"]:
                o["torn"] = True
            elif o["kind"] == "cycle" and t["kind"] == "vehicle" and (surely(t) == "three_wheeler" if guess else t["score"] > 0.5 * o["score"]):
                o.update(kind="vehicle", values=t["values"], names=t["names"], torn=True)
        if same or any(o["kind"] == t["kind"] and double(t, o) for o in things):
            continue
        # Flower pots and twigs: one box for all. And an animal where a surer vehicle is, is none.
        if t["kind"] in ("thing", "animal") and any(share_inside(t["box"], o["box"]) > 0.7 for o in things):
            continue
        things.append(t)
    shown, kept = [], []
    for t in things:
        fit = max((a for a in left if a["kind"] == t["kind"]), key=lambda a: overlap(a["box"], t["box"]), default=None)
        if fit and overlap(fit["box"], t["box"]) > SAME:
            left.remove(fit)
        else:
            fit = None
        name, maybe = word(t, fit["class"] if fit else None, t["names"])
        out = {"class": name, "box": [round(min(1.0, max(0.0, v)), 4) for v in t["box"]], "score": round(t["score"], 3),
               **({"maybe": maybe} if maybe else {}), "from": "both" if fit else "large"}
        if t["enough"]:
            shown.append(out)
        elif t["score"] >= KEPT:
            kept.append(out)
    for a in left:
        # What the large model has seen there under another name is not new.
        if (a["score"] < APP_ALONE or a["box"][3] - a["box"][1] < TINY[1]
                or any(overlap(a["box"], s["box"]) > 0.4 or share_inside(a["box"], s["box"]) > INSIDE for s in shown)):
            continue
        shown.append({"class": a["class"] if a["class"] in ROUND_CLASSES and GROUPS[a["class"]] != "animal" else PLAIN[a["kind"]],
                      "box": [round(v, 4) for v in a["box"]], "score": a["score"], "from": "app",
                      **({"maybe": ["three_wheeler", "van"]} if a["kind"] == "vehicle" else {})})
    people = [s for s in shown if s["class"] == "person"]
    kept += [p for p in people if inside_vehicle(p, shown)]
    shown = [s for s in shown if not (s["class"] == "person" and inside_vehicle(s, shown))]
    return sorted(shown, key=lambda s: (s["box"][0], s["box"][1])), sorted(kept, key=lambda s: -s["score"])[:60]


def inside_vehicle(person, others):
    """Drivers and passengers are not labelled. Somebody in front of a vehicle stands lower in the picture than its windows."""
    p = person["box"]
    for o in others:
        if GROUPS.get(o["class"]) != "vehicle":
            continue
        b = o["box"]
        if share_inside(p, b) > INSIDE and b[3] - p[3] > 0.15 * (b[3] - b[1]) and p[3] - p[1] < 0.9 * (b[3] - b[1]):
            # On a two-wheeler of his own, in front of the vehicle.
            if not any(GROUPS.get(c["class"]) == "cycle" and overlap_across(p, c["box"]) > 0.5 and c["box"][3] > p[3] for c in others):
                return True
    return False


def overlap_across(a, b):
    return max(0, min(a[2], b[2]) - max(a[0], b[0])) / max(1e-9, min(a[2] - a[0], b[2] - b[0]))


def looked(data, crops):
    """@return for each strip the runs of the large model"""
    missing = [k for k in crops if not (data / "looked" / f"{k}.npz").exists()]
    if missing:
        raise Problem(f"The large model has not looked at {len(missing)} strips yet. Run look.")
    return {k: load_runs(data / "looked" / f"{k}.npz") for k in crops}


def places_of(crops, runs):
    """@return for each view the places of the own car"""
    out = {}
    for view in {c["view"] for c in crops.values()}:
        keys = [k for k, c in crops.items() if c["view"] == view]
        # Only what touches the edge can be the own car; a parked car in the middle of many pictures is not.
        boxes = [f[0] for k in keys for f in runs[k][0] if f[2] > 0.3 and edge(f[0]) and area(f[0]) < BIGGEST_OWN]
        out[view] = own_places(boxes, len(keys))
    return out


def edge(box):
    return box[3] > 0.97 or box[0] < 0.01 or box[2] > 0.99


def learn_names(data):
    """
    names.npz from named.jsonl: lines with id, box and name of things in strips of the training sessions.
    Besides our classes for vehicles the names can be "nothing" and "cycle", for a two-wheeler that looks like a vehicle.
    """
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    vectors, words, groups = [], [], []
    for line in read_lines(data / "named.jsonl"):
        things = [t for t in cluster(load_runs(data / "looked" / f"{line['id']}.npz")) if t["kind"] == "vehicle"]
        best = max(things, key=lambda t: overlap(t["box"], line["box"]), default=None)
        if best and overlap(best["box"], line["box"]) > 0.7:
            vectors.append(naming.describe(best["inside"], best["box"]))
            words.append(line["name"])
            groups.append(crops[line["id"]]["source"])
    np.savez(data / "names.npz", **naming.fit(vectors, words))
    return {"things": len(words), "how_many_found_named_sure_right_sure": naming.check(vectors, words, groups)}


def run(data):
    """Writes joined.jsonl for the sheets. Can be repeated after a change of the rules, as long as there are no sheets."""
    if any((data / "sheets").glob("*.json")):
        raise Problem("There are sheets already. New suggestions would change the numbers of their boxes")
    crops, suggested = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl"), read_suggested(data)
    missing = [k for k in crops if k not in suggested]
    if missing:
        raise Problem(f"{len(missing)} strips have no suggestion of the present way. Run suggest.")
    runs, path = looked(data, crops), data / "names.npz"
    places = places_of(crops, runs)
    write_json(data / "own_places.json", places)
    model = dict(np.load(path)) if path.exists() else None
    guess = (lambda thing: naming.guess(model, thing)[0]) if model else None
    out, counts = [], {}
    for key, c in crops.items():
        shown, kept = join(runs[key], suggested[key]["boxes"], c["view"], places[c["view"]], guess)
        out.append({"id": key, "boxes": shown, "kept": kept})
        for b in shown:
            counts[b["class"]] = counts.get(b["class"], 0) + 1
    write_lines(data / "joined.jsonl", out)
    return {"strips": len(out), "with_nothing": sum(not o["boxes"] for o in out), "own_car": places, "boxes": counts}
