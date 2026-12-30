# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 5: makes faces and number plates unreadable. Works only on pictures that a person has checked."""
import hashlib

import numpy as np
from PIL import Image

from .classes import FACE, PLATE, PRIVATE
from .common import Problem, by_id, load_picture, read_lines, save_picture, sha256, write_lines
from .labels import format_boxes, read_checked

HEAD_PART = 0.3
MARGIN = 0.12
CELLS = {FACE: (4, 4), PLATE: (4, 1)}


def areas(boxes, view):
    """
    What to blur: drawn faces and plates, and the upper part of every person without a drawn face. In the view from
    above nobody can say where the head is in the box, so there only drawn faces count.
    """
    faces = [b for b in boxes if b[0] == FACE]
    out = [(b[0], *b[1:]) for b in boxes if b[0] in PRIVATE]
    if view != "top":
        for name, l, t, r, b in boxes:
            if name != "person":
                continue
            if any(l <= (f[1] + f[3]) / 2 <= r and t <= (f[2] + f[4]) / 2 <= b for f in faces):
                continue
            out.append((FACE, l, t, r, t + (b - t) * HEAD_PART))
    return out


def blur(pixels, kind, box):
    """Leaves only the mean colour of a few cells: unlike a soft blur this cannot be calculated back."""
    height, width = pixels.shape[:2]
    l, t, r, b = box
    mx, my = (r - l) * MARGIN, (b - t) * MARGIN
    x1, x2 = int(max(0, l - mx) * width), int(np.ceil(min(1, r + mx) * width))
    y1, y2 = int(max(0, t - my) * height), int(np.ceil(min(1, b + my) * height))
    cols, rows = CELLS[kind]
    xs = np.linspace(x1, x2, min(cols, x2 - x1) + 1).astype(int)
    ys = np.linspace(y1, y2, min(rows, y2 - y1) + 1).astype(int)
    for y0, y3 in zip(ys, ys[1:]):
        for x0, x3 in zip(xs, xs[1:]):
            cell = pixels[y0:y3, x0:x3]
            cell[:] = cell.reshape(-1, 3).mean(axis=0).round()


def soften(pixels, box):
    """
    Goes smoothly from cell to cell instead of in steps. It only looks at the few mean colours of these cells, so there is
    nothing more to see than before. But a model does not learn that a person is somebody with a field of squares.
    """
    height, width = pixels.shape[:2]
    l, t, r, b = box
    mx, my = (r - l) * MARGIN, (b - t) * MARGIN
    x1, x2 = max(0, int((l - mx) * width)), min(width, int(np.ceil((r + mx) * width)))
    y1, y2 = max(0, int((t - my) * height)), min(height, int(np.ceil((b + my) * height)))
    if x2 - x1 < 2 or y2 - y1 < 2:
        return
    cells = Image.fromarray(pixels[y1:y2, x1:x2]).resize(CELLS[FACE], Image.Resampling.BOX)
    pixels[y1:y2, x1:x2] = np.asarray(cells.resize((x2 - x1, y2 - y1), Image.Resampling.BICUBIC))


def decoys(heads, boxes, rng):
    """
    @param heads areas of kind FACE  @return areas of the same sizes where no person is, so that a blurred place says nothing
    """
    persons, out = [b[1:] for b in boxes if b[0] == "person"], []
    for _, l, t, r, b in heads:
        for _ in range(20):
            x, y = rng.uniform(0, 1 - (r - l)), rng.uniform(0, 1 - (b - t))
            if not any(x < p[2] and x + r - l > p[0] and y < p[3] and y + b - t > p[1] for p in persons):
                out.append((FACE, x, y, x + r - l, y + b - t))
                break
    return out


def label_mark(boxes, view):
    """Of everything that decides what is blurred."""
    return hashlib.sha256(f"{view}\n{format_boxes(boxes)}".encode()).hexdigest()


def recognisable(area, height):
    """
    Whether somebody could still be known in a picture of this height, or a plate be read. A head is about half of the area
    that is blurred for it; below 12 points nobody can be told from another.
    """
    kind, _, t, _, b = area
    return (b - t) * height >= (24 if kind == FACE else 6)


def run(data):
    crops, labels = read_checked(data)
    done, count = [], 0
    for key, boxes in labels.items():
        source = data / "crops" / f"{key}.jpg"
        pixels = np.array(load_picture(source))
        todo = areas(boxes, crops[key]["view"])
        for kind, *box in todo:
            blur(pixels, kind, box)
        count += len(todo)
        save_picture(Image.fromarray(pixels), data / "blurred" / f"{key}.jpg")
        done.append({"id": key, "labels": label_mark(boxes, crops[key]["view"]), "source": sha256(source)})
    write_lines(data / "blurred.jsonl", done)
    return {"pictures": len(done), "blurred_areas": count}


def require_blurred(data, crops, labels):
    """Stops when a picture was not blurred, or its boxes, view or content have changed since."""
    path = data / "blurred.jsonl"
    done = by_id(read_lines(path), "blurred.jsonl") if path.exists() else {}
    for key, boxes in labels.items():
        d = done.get(key)
        if (d is None or d.get("labels") != label_mark(boxes, crops[key]["view"])
                or d.get("source") != sha256(data / "crops" / f"{key}.jpg")):
            raise Problem(f"{key} was not blurred with its present labels. Run blur.")
