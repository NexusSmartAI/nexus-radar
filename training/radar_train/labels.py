# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Labels: one text file per view picture, one line per object: class number, centre x, centre y, width, height, as
shares 0 to 1 (the common YOLO text format). An empty file means: nothing is there. labels/classes.txt has the class
names; labels/checked.txt has the IDs that a person has looked at, one per line. Only those are used.
"""
import math
from pathlib import Path

from .classes import GROUPS, LABEL_CLASSES, PLATE, TAG_CLASSES, TAG_VIEWS
from .common import Problem, by_id, read_lines, read_text, write_text

MAX_BOXES = 200
EDGE = 0.002
SMALLEST = 0.004
BIG = 0.3


def parse(text, where):
    """@return list of (class name, left, top, right, bottom), clipped to the picture"""
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        if not line.strip():
            continue
        parts = line.split()
        at = f"{where}, line {n}"
        if len(parts) != 5:
            raise Problem(f"{at}: expected 5 numbers")
        try:
            cls = int(parts[0])
            x, y, w, h = (float(p) for p in parts[1:])
        except ValueError:
            raise Problem(f"{at}: not a number") from None
        if not 0 <= cls < len(LABEL_CLASSES):
            raise Problem(f"{at}: there is no class {cls}")
        if not all(math.isfinite(v) for v in (x, y, w, h)):
            raise Problem(f"{at}: not a number")
        box = (x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        if min(box) < -EDGE or max(box) > 1 + EDGE:
            raise Problem(f"{at}: the box is outside of the picture")
        box = tuple(min(1.0, max(0.0, v)) for v in box)
        if box[2] - box[0] < SMALLEST or box[3] - box[1] < SMALLEST:
            raise Problem(f"{at}: the box is too small")
        item = (LABEL_CLASSES[cls], *box)
        if any(o[0] == item[0] and max(abs(a - b) for a, b in zip(o[1:], box)) < 1e-4 for o in out):
            raise Problem(f"{at}: the same box twice")
        out.append(item)
    if len(out) > MAX_BOXES:
        raise Problem(f"{where}: more than {MAX_BOXES} boxes")
    return out


def format_boxes(boxes):
    lines = []
    for name, l, t, r, b in boxes:
        lines.append(f"{LABEL_CLASSES.index(name)} {(l + r) / 2:.6f} {(t + b) / 2:.6f} {r - l:.6f} {b - t:.6f}\n")
    return "".join(lines)


def class_text():
    return "".join(c + "\n" for c in LABEL_CLASSES)


def read_file(folder, key):
    path = Path(folder) / f"{key}.txt"
    if not path.exists():
        raise Problem(f"{key} is in checked.txt but has no label file. With nothing in the picture the file is empty.")
    return parse(read_text(path, 1 << 20), path.name)


def read_checked(data):
    """@return (crops by ID, labels by ID) of everything a person has checked. Stops at the first fault."""
    crops, found, faults, _ = check(data)
    if faults:
        raise Problem(f"{len(faults)} faults in the labels, the first one: {faults[0]}. Run check-labels.")
    if not found:
        raise Problem("No picture is in labels/checked.txt yet")
    return crops, found


def check(data):
    """@return crops, labels, faults that stop the work, notes to look at"""
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    folder = data / "labels"
    if not folder.is_dir():
        raise Problem("There is no folder labels yet. Run start-labels.")
    faults, notes, found = [], [], {}
    # Label tools rewrite this file. Another order would turn every person into something else.
    names = folder / "classes.txt"
    if not names.exists() or read_text(names, 1 << 16).split() != list(LABEL_CLASSES):
        faults.append("labels/classes.txt is not the class list of this version. The label tool may have changed the "
                      "order; then the numbers in the label files are wrong too")
    listed = folder / "checked.txt"
    checked = read_text(listed).split() if listed.exists() else []
    if len(set(checked)) != len(checked):
        faults.append("labels/checked.txt has an ID twice")
    for key in dict.fromkeys(checked):
        if key not in crops:
            faults.append(f"checked.txt: there is no picture {key[:80]!r}")
            continue
        try:
            found[key] = read_file(folder, key)
        except Problem as e:
            faults.append(str(e))
            continue
        for note in (compare_tag(crops[key], found[key]), plate_missing(crops[key], found[key])):
            if note:
                notes.append(f"{key}: {note}")
    for path in sorted(folder.glob("*.txt")):
        if path.stem not in crops and path.name not in ("classes.txt", "checked.txt"):
            faults.append(f"{path.name} belongs to no picture")
    return crops, found, faults, notes


def compare_tag(crop, boxes):
    """A hint when the owner's tag in the car and the boxes do not fit. Tags are never turned into labels."""
    tag = crop.get("tag")
    if not tag or tag["what"] not in TAG_CLASSES or TAG_VIEWS[tag["where"]] != crop["view"]:
        return None
    wanted = TAG_CLASSES[tag["what"]]
    if any(b[0] in wanted for b in boxes):
        return None
    return f"the tag says {tag['what']} here, but there is no such box"


def plate_missing(crop, boxes):
    """A hint only: a big vehicle in front or behind mostly shows its number plate."""
    if crop["view"] not in ("front", "rear") or any(b[0] == PLATE for b in boxes):
        return None
    if any(GROUPS.get(b[0]) == "vehicle" and b[4] - b[2] > BIG for b in boxes):
        return "a big vehicle without a drawn number plate. Can it be read?"
    return None


def listed(data):
    """IDs that have a label file, a suggestion or a line in checked.txt."""
    folder = data / "labels"
    found = {p.stem for f in (folder, data / "prelabels") for p in f.glob("*.txt")
             if p.name not in ("classes.txt", "checked.txt")}
    path = folder / "checked.txt"
    if path.exists():
        found.update(read_text(path).split())
    return sorted(found)


def drop(data, keys):
    """Takes these pictures out of the labels. The label files are moved to a new folder labels.old-N."""
    keys, folder, n = set(keys), data / "labels", 1
    while (data / f"labels.old-{n}").exists():
        n += 1
    old = data / f"labels.old-{n}"
    old.mkdir()
    path = folder / "checked.txt"
    if path.exists():
        checked = read_text(path).split()
        write_text(old / "checked.txt", "".join(k + "\n" for k in checked if k in keys))
        write_text(path, "".join(k + "\n" for k in checked if k not in keys))
    for key in sorted(keys):
        (data / "prelabels" / f"{key}.txt").unlink(missing_ok=True)
        source = folder / f"{key}.txt"
        if source.exists():
            source.replace(old / source.name)


def start(data):
    """Copies suggestions to the label folder where a person corrects them. Never touches a file that is there."""
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    folder = data / "labels"
    folder.mkdir(exist_ok=True)
    names = folder / "classes.txt"
    if not names.exists():
        write_text(names, class_text())
    new = 0
    for key in crops:
        target = folder / f"{key}.txt"
        source = data / "prelabels" / f"{key}.txt"
        if target.exists() or not source.exists():
            continue
        write_text(target, format_boxes(parse(read_text(source, 1 << 20), source.name)))
        new += 1
    return {"views": len(crops), "new_label_files": new}
