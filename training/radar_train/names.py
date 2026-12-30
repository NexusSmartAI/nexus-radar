# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Three-wheeler and van are in no published class list. The large model still sees that they look different from cars. From a
few hundred things that somebody has named, this learns to tell them apart by the 256 numbers of teacher.py, so that a
suggestion has the likely name. It is a suggestion like all others. Only things from the training sessions may be used.
"""
import numpy as np

from .common import Problem

FEWEST = 10


def describe(inside, box):
    """The 256 numbers and the form of the box: a three-wheeler is as high as it is wide. Four times, so that it counts."""
    w, h = max(1e-3, box[2] - box[0]) * 3, max(1e-3, box[3] - box[1])
    form = [np.log(w / h), np.log(h), np.log(w), box[3], float(box[0] < 0.01 or box[2] > 0.99)]
    return np.r_[np.asarray(inside, np.float64), form * 4]


def fit(vectors, names, steps=600, keep=0.06, fewest=FEWEST):
    """@param vectors one line for each thing @return a dict of arrays for guess(). Softmax regression, nothing deeper."""
    x, classes = np.asarray(vectors, np.float64), sorted(set(names))
    counts = {c: names.count(c) for c in classes}
    if len(x) != len(names) or len(classes) < 2 or min(counts.values()) < fewest:
        raise Problem(f"Too few named things: {counts}")
    middle, spread = x.mean(0), x.std(0) + 1e-6
    x = np.c_[(x - middle) / spread, np.ones(len(x))]
    y = np.eye(len(classes))[[classes.index(n) for n in names]]
    # Each class weighs the same in all, softened, so that many cars do not outvote few vans.
    weight = (len(names) / len(classes) / np.array([counts[n] for n in names])) ** 0.5
    w, speed = np.zeros((x.shape[1], len(classes))), np.zeros((x.shape[1], len(classes)))
    for _ in range(steps):
        p = shares(x @ w)
        change = x.T @ ((p - y) * weight[:, None]) / len(x) + keep * np.r_[w[:-1], np.zeros((1, len(classes)))]
        speed = 0.9 * speed - 0.05 * change
        w += speed
    return {"classes": np.array(classes), "middle": middle, "spread": spread, "weights": w}


def shares(x):
    x = np.exp(x - x.max(1, keepdims=True))
    return x / x.sum(1, keepdims=True)


def guess(model, vectors):
    """@return for each thing {class: share}"""
    x = np.asarray(vectors, np.float64).reshape(-1, len(model["middle"]))
    p = shares(np.c_[(x - model["middle"]) / model["spread"], np.ones(len(x))] @ model["weights"])
    return [dict(zip(model["classes"].tolist(), line.tolist())) for line in p]


def check(vectors, names, groups, parts=5):
    """
    How often the name is right for things that were not learned from.
    @param groups for each thing its drive or part of a drive; one group is never on both sides
    @return for each class: (how many, found, named so, right with share of at least 0.8, all with share of at least 0.8)
    """
    order = {g: n % parts for n, g in enumerate(sorted(set(groups)))}
    out = {c: [0, 0, 0, 0, 0] for c in set(names)}
    for part in range(parts):
        learn = [i for i, g in enumerate(groups) if order[g] != part]
        rest = [i for i, g in enumerate(groups) if order[g] == part]
        if not rest:
            continue
        model = fit([vectors[i] for i in learn], [names[i] for i in learn], fewest=1)
        for i, p in zip(rest, guess(model, [vectors[i] for i in rest])):
            best = max(p, key=p.get)
            out[names[i]][0] += 1
            out[names[i]][1] += best == names[i]
            out[best][2] += 1
            if p[best] >= 0.8:
                out[best][3] += best == names[i]
                out[best][4] += 1
    return {k: tuple(v) for k, v in out.items()}
