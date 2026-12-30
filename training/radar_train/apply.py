# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 5 with sheets: reads the corrections, one JSON file for each sheet, checks their form and writes the label files.

corrections/sheet-0012.json:
{"sheet": 12, "checker": "name", "strips": {
  "1": "ok",
  "2": "drop",
  "3": [["delete", 4], ["rename", 5, "van"], ["move", 2, [0.10, 0.35, 0.18, 0.60]], ["add", "car", [0.4, 0.3, 0.5, 0.5]]],
  "4": "ok", "5": "ok", "6": "ok"}}

A box is left, top, right, bottom in shares of the strip. An added or moved box that nearly fits one that the large model had
seen, but was not sure of, takes its edges: they are better than what an eye reads from a ruler. A last word "exact" stops that.
"""
import hashlib
import json
import re

from .classes import GROUPS, LETTERS, ROUND_CLASSES, UNCLEAR
from .common import Problem, by_id, name_ok, read_json, read_lines, read_text, write_lines, write_text
from .detect import overlap
from .labels import class_text, format_boxes
from .sheets import name_of, draw, save

NAMES = {**{c: c for c in ROUND_CLASSES}, **{v: k for k, v in LETTERS.items()}}
FORMS = {"delete": 2, "rename": 3, "move": 3, "add": 3}
SNAP = 0.6
DOUBLE = 0.85
SMALLEST = (0.005, 0.02)
WAY = "large model, checked by machine-assisted review"


def class_of(value, at):
    if not isinstance(value, str) or value not in NAMES:
        raise Problem(f"{at}: there is no class {str(value)[:40]!r}. Use one of {', '.join(ROUND_CLASSES)}")
    return NAMES[value]


def box_of(value, at):
    if not isinstance(value, list) or len(value) != 4 or any(type(v) not in (int, float) for v in value):
        raise Problem(f"{at}: a box is [left, top, right, bottom]")
    if min(value) < 0 or max(value) > 1:
        raise Problem(f"{at}: a box is in shares of the strip, from 0 to 1")
    l, t, r, b = value
    if r - l < SMALLEST[0] or b - t < SMALLEST[1]:
        raise Problem(f"{at}: the box is too small, or its edges are not in the order left, top, right, bottom")
    return [float(v) for v in value]


def snapped(box, name, kept, exact):
    """@return the box, or the one of the large model that nearly is this one"""
    fits = [k for k in kept if name == UNCLEAR or GROUPS[k["class"]] == GROUPS[name]
            or {GROUPS[k["class"]], GROUPS[name]} == {"vehicle", "cycle"}]
    best = max(fits, key=lambda k: overlap(k["box"], box), default=None)
    if exact or best is None or overlap(best["box"], box) < SNAP:
        return box
    return list(best["box"])


def one_strip(strip, value, at):
    """@return boxes as (class, left, top, right, bottom), or None for a dropped strip, and how many changes of each kind"""
    boxes = {b["number"]: [b["class"], *b["box"]] for b in strip["boxes"]}
    if value == "ok":
        return list(boxes.values()), {}
    if value == "drop":
        return None, {}
    if not isinstance(value, list) or not value:
        raise Problem(f'{at}: write "ok", "drop" or a list of changes')
    counts, done, added = {}, set(), []
    for n, change in enumerate(value, 1):
        here = f"{at}, change {n}"
        if not isinstance(change, list) or not change or change[0] not in FORMS:
            raise Problem(f"{here}: begin with one of {', '.join(FORMS)}")
        what, exact = change[0], change[-1] == "exact" and change[0] in ("move", "add")
        if len(change) - exact != FORMS[what]:
            raise Problem(f"{here}: {what} needs {FORMS[what] - 1} values")
        if what == "add":
            name, box = class_of(change[1], here), box_of(change[2], here)
            added.append((here, [name, *snapped(box, name, strip["kept"], exact)]))
        else:
            number = change[1]
            if type(number) is not int or number not in boxes:
                raise Problem(f"{here}: strip {strip['strip']} has no box {str(number)[:20]}")
            if (what, number) in done or ("delete", number) in done or what == "delete" and any(d[1] == number for d in done):
                raise Problem(f"{here}: box {number} is changed twice")
            done.add((what, number))
            if what == "rename":
                name = class_of(change[2], here)
                if name == boxes[number][0]:
                    raise Problem(f"{here}: box {number} is {name} already. Is it the right number?")
                boxes[number][0] = name
            elif what == "move":
                box = box_of(change[2], here)
                if overlap(box, boxes[number][1:]) < 0.05:
                    raise Problem(f"{here}: this is far from box {number}. Is it the right number? Else delete it and add one")
                boxes[number][1:] = snapped(box, boxes[number][0], strip["kept"], exact)
        counts[what] = counts.get(what, 0) + 1
    out = [b for n, b in boxes.items() if ("delete", n) not in done]
    for here, new in added:
        # Only what somebody wrote is compared here: two suggestions may well stand close together.
        if any(GROUPS.get(o[0]) == GROUPS.get(new[0]) and overlap(o[1:], new[1:]) > DOUBLE for o in out):
            raise Problem(f"{here}: there is a box of this kind at this place already")
        out.append(new)
    return out, counts


def one_sheet(sheet, value, where):
    """@return checker, and for each strip its boxes or None, and the counts. Raises Problem at the first fault."""
    if not isinstance(value, dict) or set(value) != {"sheet", "checker", "strips"}:
        raise Problem(f"{where}: needs exactly sheet, checker and strips")
    if value["sheet"] != sheet["sheet"] or type(value["sheet"]) is not int:
        raise Problem(f"{where}: the number of the sheet does not fit the name of the file")
    if not isinstance(value["checker"], str) or not name_ok(value["checker"]):
        raise Problem(f"{where}: checker is a short name of small letters, digits and '-'")
    wanted = [str(s["strip"]) for s in sheet["strips"]]
    if not isinstance(value["strips"], dict) or sorted(value["strips"]) != sorted(wanted):
        raise Problem(f"{where}: needs each of the strips {', '.join(wanted)} once")
    return value["checker"], [one_strip(s, value["strips"][str(s["strip"])], f"{where}, strip {s['strip']}") for s in sheet["strips"]]


def no_doubles(pairs):
    """JSON lets a strip stand there twice, and the first one would be lost without a word."""
    out = {}
    for k, v in pairs:
        if k in out:
            raise ValueError(f"{k} is there twice")
        out[k] = v
    return out


def read_correction(path):
    try:
        return json.loads(read_text(path, 1 << 20), object_pairs_hook=no_doubles)
    except (ValueError, RecursionError) as e:
        raise Problem(f"{path.name} is not valid JSON: {str(e)[:160]}") from None


def mark(text):
    return hashlib.sha256(text.encode()).hexdigest()[:16]


def run(data, only=None, show=False, check_only=False):
    """
    @param only numbers of sheets, or None for all that have corrections
    @param show also draws the sheets as they are after the corrections, into data/corrected
    @param check_only writes nothing
    """
    folder, given, faults, results = data / "sheets", {}, [], {}
    for path in sorted((data / "corrections").glob("*.json")):
        m = re.fullmatch(r"sheet-(\d{4})", path.stem)
        if not m or not name_of(folder, int(m[1]), ".json").exists():
            faults.append(f"{path.name}: there is no such sheet. The name is like sheet-0012.json")
        else:
            given[int(m[1])] = path
    for number in only or ():
        if number not in given:
            faults.append(f"sheet {number}: there is no file {name_of(data / 'corrections', number, '.json')}")
    for number, path in given.items():
        if only and number not in only:
            continue
        sheet = read_json(name_of(folder, number, ".json"))
        try:
            results[number] = (sheet, *one_sheet(sheet, read_correction(path), path.name))
        except Problem as e:
            faults.append(str(e))
    for f in faults:
        print(f"FAULT {f}")
    if faults and (only or check_only):
        raise Problem(f"{len(faults)} faults. Nothing was written")
    counts, out = {}, {"sheets": len(results), "sheets_with_faults": len(faults), "strips": 0, "dropped": 0, "boxes": {}}
    labels = data / "labels"
    path = labels / "checked_by.jsonl"
    before = by_id(read_lines(path), path.name) if path.exists() else {}
    after, texts = dict(before), {}
    for number, (sheet, checker, strips) in results.items():
        for s, (boxes, changes) in zip(sheet["strips"], strips):
            key, file = s["id"], labels / f"{s['id']}.txt"
            if file.exists() and (key not in before or before[key].get("text") != mark(read_text(file, 1 << 20))):
                raise Problem(f"{file.name} was changed by hand after the sheets. Take its line out of the corrections, or delete it")
            for k, n in changes.items():
                counts[k] = counts.get(k, 0) + n
            text = None if boxes is None else format_boxes(boxes)
            texts[key] = text
            after[key] = {"id": key, "sheet": number, "strip": s["strip"], "by": checker, "way": WAY,
                          "result": "dropped" if boxes is None else "changed" if changes else "ok", "changes": changes,
                          "suggested": len(s["boxes"]), **({} if text is None else {"text": mark(text)})}
            out["strips"] += 1
            out["dropped"] += boxes is None
            for b in boxes or ():
                out["boxes"][b[0]] = out["boxes"].get(b[0], 0) + 1
    out["changes"] = counts
    if not check_only and results:
        if not (labels / "classes.txt").exists():
            write_text(labels / "classes.txt", class_text())
        for key, text in texts.items():
            if text is None:
                (labels / f"{key}.txt").unlink(missing_ok=True)
            else:
                write_text(labels / f"{key}.txt", text)
        write_lines(path, [after[k] for k in sorted(after)])
        listed = labels / "checked.txt"
        checked = set(read_text(listed).split()) if listed.exists() else set()
        checked = (checked - texts.keys()) | {k for k, t in texts.items() if t is not None}
        write_text(listed, "".join(k + "\n" for k in sorted(checked)))
    if show:
        for number, (sheet, _, strips) in results.items():
            marks = [[{"number": n, "class": b[0], "box": b[1:]} for n, b in enumerate(boxes or (), 1)] for boxes, _ in strips]
            save(draw(data, sheet, marks=marks), name_of(data / "corrected", number, ".jpg"))
    return out
