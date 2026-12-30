# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 4: the present network looks slowly and carefully at each strip, in several sizes and cuts, and suggests boxes. It
says "vehicle", "animal" or "object" where it is torn between classes. These are suggestions: only a person puts a picture
into labels/checked.txt. It knows neither three-wheelers nor vans nor most signs, so their names come from people only.
"""
import os
from concurrent.futures import ProcessPoolExecutor

import numpy as np

from .classes import COCO80, COCO_PLAIN, GROUPS, MODEL_CLASSES, PLAIN
from .common import REPO, Problem, by_id, load_picture, read_lines, write_lines, write_text
from .detect import INPUT, boxes_of, overlap
from .labels import format_boxes
from .strip import LARGE, own_car

MODEL = REPO / "models" / "assets" / "detector" / "yolox_nano.onnx"
FLOOR = 0.15
SURE = 0.6        # one run alone is believed from here on
# Otherwise two runs, and the better one at least so sure. Bushes and stains look like animals to it, walls like lorries.
LEAST = {"person": 0.35, "cycle": 0.35, "vehicle": 0.35, "animal": 0.55, "sign": 0.35, "thing": 0.4}
BIG = 0.15        # share of the strip from which on a box must be SURE
TRAIN = 0.3       # weight of the class train: nearly always a wall or a row of shops
SAME = 0.5
INSIDE = 0.8
NAMED = 0.6       # so much of all evidence for this kind of thing must be for one class, else the plain word
SMALLEST = 0.012
# Part of the strip from left to right, size of the network's input, mirrored.
CUTS = (((0, 1), LARGE, False), ((0, 1), LARGE, True), ((0, 1), (960, 320), False),
        ((0, 0.5), (1152, 768), False), ((0.25, 0.75), (1152, 768), False), ((0.5, 1), (1152, 768), False))

KINDS = tuple(dict.fromkeys(GROUPS[c] for c in MODEL_CLASSES))


def table():
    """80 classes of COCO -> ours, as a matrix; what we do not use is nothing."""
    out = np.zeros((80, len(MODEL_CLASSES)), np.float32)
    for name, n in COCO80.items():
        out[n, MODEL_CLASSES.index(name)] = TRAIN if name == "train" else 1
    for n, name in COCO_PLAIN.items():
        out[n, MODEL_CLASSES.index(name)] = 1
    return out


TABLE = table()
MEMBERS = np.array([[GROUPS[c] == k for c in MODEL_CLASSES] for k in KINDS], np.float32)


def word(values):
    """@param values evidence for each of our classes, of one kind @return the class, or the plain word when torn"""
    best = MODEL_CLASSES[int(np.argmax(values))]
    kind = GROUPS[best]
    if kind not in PLAIN or values.max() >= NAMED * values.sum():
        return best
    return PLAIN[kind]


def found(raw, size, cut):
    """The answers of one run as (box in the strip, kind, evidence for that kind, evidence for each class)."""
    (left, right), _, mirrored = cut
    boxes = boxes_of(raw, size)
    ours = raw[:, 4:5] * raw[:, 5:] @ TABLE
    kinds = np.minimum(ours @ MEMBERS.T, 1)
    out = []
    for i, k in zip(*np.nonzero(kinds >= FLOOR)):
        l, t, r, b = (float(v) for v in boxes[i])
        if mirrored:
            l, r = 1 - r, 1 - l
        # What the edge of a cut has divided is whole in another one.
        if left > 0 and l < 0.01 or right < 1 and r > 0.99:
            continue
        l, r = left + l * (right - left), left + r * (right - left)
        if r - l >= SMALLEST / 3 and b - t >= SMALLEST:
            out.append(((l, t, r, b), KINDS[k], float(kinds[i, k]), ours[i] * MEMBERS[k]))
    # One box for each thing.
    kept = []
    for f in sorted(out, key=lambda f: -f[2]):
        if all(f[1] != o[1] or overlap(f[0], o[0]) <= SAME for o in kept):
            kept.append(f)
    return kept


def part_of(small, big):
    """Legs are not a second person, and ten flower pots are one thing in the way."""
    l, t, r, b = small["box"]
    w = min(r, big["box"][2]) - max(l, big["box"][0])
    h = min(b, big["box"][3]) - max(t, big["box"][1])
    inside = max(0, w) * max(0, h) / ((r - l) * (b - t))
    return inside > INSIDE and (small["kind"] == "thing" or small["score"] < SURE)


def merge(runs, view):
    """@param runs answers of each run @return suggestions, the surest first"""
    things = []
    for n, run_ in enumerate(runs):
        for box, kind, score, values in run_:
            best = max((t for t in things if t["kind"] == kind and n not in t["runs"]),
                       key=lambda t: overlap(t["box"], box), default=None)
            if best is None or overlap(best["box"], box) <= SAME:
                things.append({"box": box, "kind": kind, "score": score, "values": values.copy(), "runs": {n}})
                continue
            best["runs"].add(n)
            best["values"] += values
            if score > best["score"]:
                best["score"], best["box"] = score, box
    out = []
    for t in sorted(things, key=lambda t: -t["score"]):
        l, u, r, b = t["box"]
        least = LEAST[t["kind"]] if len(t["runs"]) > 1 and (r - l) * (b - u) < BIG else SURE
        if t["score"] < least or own_car(view, t["box"], t["kind"]):
            continue
        if any(o["kind"] == t["kind"] and (overlap(o["box"], t["box"]) > SAME or part_of(t, o)) for o in out):
            continue
        order = np.argsort(-t["values"])[:3]
        out.append({"class": word(t["values"]), "kind": t["kind"], "score": round(t["score"], 3), "runs": len(t["runs"]),
                    "box": [round(min(1.0, max(0.0, v)), 5) for v in t["box"]],
                    "best": {MODEL_CLASSES[i]: round(float(t["values"][i]) / len(t["runs"]), 3)
                             for i in order if t["values"][i] > 0}})
    return out


class Net:
    """The model of the app, run by OpenCV, so that nothing more has to be installed."""

    def __init__(self, path):
        try:
            import cv2
        except ImportError:
            raise Problem("opencv-python is not installed: pip install -r requirements.txt") from None
        cv2.setNumThreads(1)  # The pictures are shared out to processes instead.
        self.cv2 = cv2
        try:
            self.net = cv2.dnn.readNetFromONNX(str(path))
        except cv2.error as e:
            raise Problem(f"OpenCV cannot load {path}: {str(e)[:200]}") from None

    def __call__(self, pixels, cut):
        """@param pixels the strip, as RGB"""
        (left, right), size, mirrored = cut
        w = pixels.shape[1]
        part = pixels[:, int(left * w):int(right * w), ::-1]
        if mirrored:
            part = part[:, ::-1]
        part = self.cv2.resize(np.ascontiguousarray(part), size, interpolation=self.cv2.INTER_LINEAR)
        self.net.setInput(part.transpose(2, 0, 1)[None].astype(np.float32), INPUT)
        return self.net.forward()[0]


_net = None


def _open(path):
    global _net
    _net = Net(path)


def _one(job):
    path, view = job
    pixels = np.asarray(load_picture(path))
    return merge([found(_net(pixels, cut), cut[1], cut) for cut in CUTS], view)


def run(data, model=MODEL, jobs=None):
    """Only strips without a suggestion; what a person has begun is never touched, see start-labels."""
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    done = {k: v for k, v in read_suggested(data).items() if k in crops}
    todo = [k for k, c in crops.items() if c["cut"][0] == "strip" and k not in done]
    jobs = jobs or max(1, (os.cpu_count() or 2) - 2)
    Net(model)  # Its errors are clear only in this process.
    with ProcessPoolExecutor(jobs, initializer=_open, initargs=(model,)) as pool:
        work = pool.map(_one, [(data / "crops" / f"{k}.jpg", crops[k]["view"]) for k in todo], chunksize=4)
        for key, boxes in zip(todo, work):
            write_text(data / "prelabels" / f"{key}.txt", format_boxes([(b["class"], *b["box"]) for b in boxes]))
            done[key] = {"id": key, "suggested_only": True, "boxes": boxes}
            if len(done) % 100 == 0:
                write_lines(data / "suggested.jsonl", done.values())  # So that a stop loses little.
    write_lines(data / "suggested.jsonl", done.values())
    counts = {}
    for d in done.values():
        for b in d["boxes"]:
            counts[b["class"]] = counts.get(b["class"], 0) + 1
    return {"new_pictures": len(todo), "pictures": len(done), "suggested_boxes": counts}


def read_suggested(data):
    path = data / "suggested.jsonl"
    return by_id(read_lines(path), "suggested.jsonl") if path.exists() else {}
