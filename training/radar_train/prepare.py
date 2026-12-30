# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 6: writes the data set that YOLOX reads (COCO layout), with the pictures as the app will give them."""
import shutil

import numpy as np
from PIL import Image

from . import strip
from .classes import FEWEST, MODEL_CLASSES, UNCLEAR, VIEWS, model_class, plain, too_rare
from .common import Problem, load_picture, read_json, save_picture, write_json, write_lines
from .detect import pair
from .labels import read_checked
from .privacy import require_blurred
from .split import LATE, PARTS, check_plan

# "strip": the straight strips of the player's recorder, as the app gives them to the network. "stretch": views of other
# sources, stretched to a square. One model learns one of them.
FORMS = {"strip": strip.SIZE, "stretch": (416, 416)}
GREY = 114


def stretch(image, size):
    """The input is filled completely, whatever the shape of the view. The app does the same."""
    # Strips are drawn three times as large; averaging keeps thin things such as poles.
    way = Image.Resampling.BOX if image.width % size[0] == 0 and image.height % size[1] == 0 else Image.Resampling.BILINEAR
    return image.resize(size, way)


def form_of(crop):
    return "strip" if crop.get("cut", [None])[0] == "strip" else "stretch"


def read_form(data):
    """@return what the data set was made with: form, size, plain_instead"""
    path = data / "coco" / "form.json"
    if not path.exists():
        raise Problem("coco/form.json is missing. Run prepare.")
    form = read_json(path)
    if not isinstance(form, dict) or form.get("form") not in FORMS or form.get("size") != list(FORMS[form["form"]]):
        raise Problem("coco/form.json is damaged. Run prepare.")
    return form


def rare(crops, labels, plan, fewest):
    boxes, sessions = {}, {}
    for key, drawn in labels.items():
        if plan.get(crops[key]["session"]) != "train":
            continue
        for b in drawn:
            name = model_class(b[0])
            boxes[name] = boxes.get(name, 0) + 1
            sessions.setdefault(name, set()).add(crops[key]["session"])
    return too_rare(boxes, {k: len(v) for k, v in sessions.items()}, fewest)


def cover_unclear(pixels, boxes):
    height, width = pixels.shape[:2]
    for name, l, t, r, b in boxes:
        if name == UNCLEAR:
            pixels[int(t * height):int(np.ceil(b * height)), int(l * width):int(np.ceil(r * width))] = GREY


def coco(entries, size, instead=()):
    """
    @param entries (file name, boxes) of one part
    @param instead classes that learn the plain word, because there are too few of them
    """
    width, height = pair(size)
    images, notes = [], []
    for n, (file, boxes) in enumerate(entries, 1):
        images.append({"id": n, "file_name": file, "width": width, "height": height})
        for name, l, t, r, b in boxes:
            learned = model_class(name)
            if learned is None:
                continue
            learned = plain(learned) if learned in instead else learned
            w, h = (r - l) * width, (b - t) * height
            notes.append({"id": len(notes) + 1, "image_id": n, "category_id": MODEL_CLASSES.index(learned) + 1,
                          "bbox": [round(v, 2) for v in (l * width, t * height, w, h)], "area": round(w * h, 2),
                          "iscrowd": 0})
    return {"info": {"description": "NexusRadar, private"}, "licenses": [], "images": images, "annotations": notes,
            "categories": [{"id": i, "name": c} for i, c in enumerate(MODEL_CLASSES, 1)]}


def run(data, views=("front", "rear", "left", "right", "top"), form="strip", fewest=FEWEST):
    if not views or any(v not in VIEWS for v in views):
        raise Problem(f"Views must be of {', '.join(VIEWS)}")
    crops, labels = read_checked(data)
    size = FORMS[form]
    fitting = {k: b for k, b in labels.items() if form_of(crops[k]) == form}
    other_form = len(labels) - len(fitting)
    if not fitting:
        raise Problem(f"None of the {other_form} checked pictures is of this form. Try --form with one of {', '.join(FORMS)}.")
    labels = fitting
    require_blurred(data, crops, labels)
    path = data / "split.json"
    if not path.exists():
        raise Problem("There is no split yet. Run split.")
    plan = check_plan(read_json(path))
    instead = rare(crops, labels, plan, fewest)
    new = data / "coco.new"
    shutil.rmtree(new, ignore_errors=True)
    out = {}
    for part in (*PARTS, LATE):
        entries, truth = [], []
        for key in sorted(labels):
            crop, boxes = crops[key], labels[key]
            if crop["session"] not in plan:
                raise Problem(f"Session {crop['session']} is not in split.json. Run split again.")
            if plan[crop["session"]] != part or crop["view"] not in views:
                continue
            pixels = np.array(stretch(load_picture(data / "blurred" / f"{key}.jpg"), size))
            cover_unclear(pixels, boxes)
            save_picture(Image.fromarray(pixels), new / part / f"{key}.jpg")
            entries.append((f"{key}.jpg", boxes))
            truth.append({"id": key, "session": crop["session"], "view": crop["view"], "light": crop["light"],
                          "speed_band": crop["speed_band"], "why": crop.get("why"),
                          "boxes": [list(b) for b in boxes if model_class(b[0])]})
        if not entries and part == LATE:
            continue
        if not entries:
            raise Problem(f"There is no picture for {part}. Label more sessions.")
        write_json(new / "annotations" / f"{part}.json", coco(entries, size, instead))
        write_lines(new / f"{part}.jsonl", truth)
        out[part] = {"pictures": len(entries), "objects": sum(len(t["boxes"]) for t in truth)}
    drawn = {model_class(b[0]) for boxes in labels.values() for b in boxes}
    write_json(new / "form.json", {"form": form, "size": list(size), "plain_instead": sorted(instead)})
    shutil.rmtree(data / "coco", ignore_errors=True)
    new.rename(data / "coco")
    return {"parts": out, "form": form, "of_another_form_left_out": other_form,
            "too_rare_and_trained_as_the_plain_word": sorted(instead & drawn)}
