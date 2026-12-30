# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""What is there already, what is still too rare, and which pictures a person should draw next."""
import shutil

import numpy as np
from PIL import Image

from .classes import ENOUGH, FEWEST, FEWEST_SESSIONS, MODEL_CLASSES, model_class, plain
from .common import Problem, by_id, load_picture, read_lines, read_text, save_picture, write_text
from .labels import check
from .moments import WHY
from .suggest import read_suggested

# Of the marks in data/next, in pixels.
CORNER = 24
COLOUR = (255, 0, 255)


def count(data):
    """For each class: boxes drawn and checked, from how many drives, and boxes that are only suggested."""
    crops, labels, faults, _ = check(data)
    if faults:
        raise Problem(f"{len(faults)} faults in the labels. Run check-labels.")
    drawn, drives, guessed = {}, {}, {}
    for key, boxes in labels.items():
        for b in boxes:
            name = model_class(b[0])
            if name:
                drawn[name] = drawn.get(name, 0) + 1
                drives.setdefault(name, set()).add(crops[key]["session"])
    for key, s in read_suggested(data).items():
        if key not in labels:
            for b in s["boxes"]:
                guessed[b["class"]] = guessed.get(b["class"], 0) + 1
    rows = [{"class": c, "drawn": drawn.get(c, 0), "drives": len(drives.get(c, ())), "only_suggested": guessed.get(c, 0),
             "wanted": ENOUGH[c], "state": state(c, drawn.get(c, 0), len(drives.get(c, ())))} for c in MODEL_CLASSES]
    return {"checked_pictures": len(labels), "classes": rows}


def state(name, boxes, drives):
    if boxes >= ENOUGH[name] and drives >= 2 * FEWEST_SESSIONS:
        return "enough for a first try"
    if boxes >= FEWEST and drives >= FEWEST_SESSIONS:
        return "usable, more is better"
    return "too rare" if plain(name) == name else f"too rare, would be trained as {plain(name)}"


def order(crops, suggested):
    """Reasons of Radar first, then pictures where the suggestion itself stayed plain, then those with most in them."""
    def rank(c):
        boxes = suggested.get(c["id"], {}).get("boxes", ())
        why = WHY.index(c["why"]) if c.get("why") in WHY else len(WHY)
        return why, -sum(plain(b["class"]) == b["class"] for b in boxes), -len(boxes), c["id"]
    return sorted(crops, key=rank)


def copy(path, folder, mark):
    """With corners around what Radar was not sure of. Only this copy has them; the picture for the training stays clean."""
    if not mark:
        shutil.copy(path, folder)
        return
    pixels = np.array(load_picture(path))
    h, w = pixels.shape[:2]
    left, top, right, bottom = (int(v * (s - 1)) for v, s in zip(mark, (w, h, w, h)))
    for y in (top, bottom):
        for x in (left, right):
            along, down = slice(*sorted((x, x + (CORNER if x == left else -CORNER)))), slice(*sorted((y, y + (CORNER if y == top else -CORNER))))
            pixels[max(0, y - 1):y + 2, max(0, along.start):along.stop] = COLOUR
            pixels[max(0, down.start):down.stop, max(0, x - 1):x + 2] = COLOUR
    save_picture(Image.fromarray(pixels), folder / path.name)


def following(data, most=100):
    """Copies the next pictures to draw to data/next, because a label tool shows a folder in the order of the names."""
    if most < 1:
        raise Problem("--count must be positive")
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    path = data / "labels" / "checked.txt"
    checked = set(read_text(path).split()) if path.exists() else set()
    chosen = order([c for k, c in crops.items() if k not in checked], read_suggested(data))[:most]
    folder = data / "next"
    shutil.rmtree(folder, ignore_errors=True)
    folder.mkdir()
    for c in chosen:
        copy(data / "crops" / f"{c['id']}.jpg", folder, c.get("mark"))
    write_text(data / "next.txt", "".join(f"{c['id']}\n" for c in chosen))
    reasons = {}
    for c in chosen:
        reasons[c.get("why", "other")] = reasons.get(c.get("why", "other"), 0) + 1
    return {"pictures": len(chosen), "folder": str(folder), "why": reasons, "left_after_these": len(crops) - len(checked & set(crops)) - len(chosen)}
