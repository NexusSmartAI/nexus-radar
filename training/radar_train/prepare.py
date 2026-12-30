# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 6: writes the data set that YOLOX reads (COCO layout), with the pictures as the app will give them."""
import random
import shutil

import numpy as np
from PIL import Image, ImageFilter

from . import strip
from .classes import FACE, FEWEST, FEWEST_SESSIONS, SETS, UNCLEAR, VIEWS, model_class, plain, too_rare
from .common import Problem, load_picture, read_json, save_picture, write_json, write_lines
from .detect import pair
from .labels import read_checked
from .privacy import areas, blur, decoys, recognisable, require_blurred, soften
from .split import LATE, PARTS, check_plan

# "strip": the straight strips of the player's recorder, as the app gives them to the network. "stretch": views of other
# sources, stretched to a square. One model learns one of them.
FORMS = {"strip": strip.SIZE, "stretch": (416, 416)}
GREY = 114
# "all": every head is blurred in the large picture. "large": only what could be recognised in the small one that is trained.
HEADS = ("all", "large")


def stretch(image, size):
    """The input is filled completely, whatever the shape of the view. The app does the same."""
    if image.size == strip.LARGE and tuple(size) == strip.SIZE:
        # The app makes its strip from a view of half the size, so it is softer than an average of 3 x 3 points. Measured with
        # 89 strips made in both ways: the difference is 1.4 steps of brightness this way, and 1.8 with 3 x 3.
        return Image.fromarray(np.asarray(image.filter(ImageFilter.BoxBlur(2)))[1::3, 1::3])
    # Averaging keeps thin things such as poles.
    way = Image.Resampling.BOX if image.width % size[0] == 0 and image.height % size[1] == 0 else Image.Resampling.BILINEAR
    return image.resize(size, way)


def form_of(crop):
    return "strip" if crop.get("cut", [None])[0] == "strip" else "stretch"


def read_form(data):
    """@return what the data set was made with: form, size, classes, plain_instead"""
    path = data / "coco" / "form.json"
    if not path.exists():
        raise Problem("coco/form.json is missing. Run prepare.")
    form = read_json(path)
    if not isinstance(form, dict) or form.get("form") not in FORMS or form.get("size") != list(FORMS[form["form"]])\
            or tuple(form.get("classes", ())) not in SETS.values():
        raise Problem("coco/form.json is damaged. Run prepare.")
    return form


def rare(crops, labels, plan, fewest, fewest_sessions=FEWEST_SESSIONS):
    boxes, sessions = {}, {}
    for key, drawn in labels.items():
        if plan.get(crops[key]["session"]) != "train":
            continue
        for b in drawn:
            name = model_class(b[0])
            boxes[name] = boxes.get(name, 0) + 1
            sessions.setdefault(name, set()).add(crops[key]["session"])
    return too_rare(boxes, {k: len(v) for k, v in sessions.items()}, fewest, fewest_sessions)


def cover_unclear(pixels, boxes):
    """Not where something with a name stands: that must be learned."""
    height, width = pixels.shape[:2]
    before = pixels.copy()

    def part(l, t, r, b):
        return slice(int(t * height), int(np.ceil(b * height))), slice(int(l * width), int(np.ceil(r * width)))
    for name, *box in boxes:
        if name == UNCLEAR:
            pixels[part(*box)] = GREY
    for name, *box in boxes:
        if model_class(name):
            pixels[part(*box)] = before[part(*box)]


def coco(entries, size, instead=(), names=SETS["all"]):
    """
    @param entries (file name, boxes) of one part
    @param instead classes that learn the plain word, because there are too few of them
    @param names what the model learns, in this order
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
            notes.append({"id": len(notes) + 1, "image_id": n, "category_id": names.index(learned) + 1,
                          "bbox": [round(v, 2) for v in (l * width, t * height, w, h)], "area": round(w * h, 2),
                          "iscrowd": 0})
    return {"info": {"description": "NexusRadar, private"}, "licenses": [], "images": images, "annotations": notes,
            "categories": [{"id": i, "name": c} for i, c in enumerate(names, 1)]}


def run(data, views=("front", "rear", "left", "right", "top"), form="strip", fewest=FEWEST, fewest_sessions=FEWEST_SESSIONS,
        learn="all", heads="all", only=None):
    """
    @param learn which of SETS the model learns  @param heads see HEADS
    @param only parts to write, or None for all. What is measured is never blurred or painted over: the app does not do it either
    """
    if not views or any(v not in VIEWS for v in views):
        raise Problem(f"Views must be of {', '.join(VIEWS)}")
    crops, labels = read_checked(data)
    size = FORMS[form]
    fitting = {k: b for k, b in labels.items() if form_of(crops[k]) == form}
    other_form = len(labels) - len(fitting)
    if not fitting:
        raise Problem(f"None of the {other_form} checked pictures is of this form. Try --form with one of {', '.join(FORMS)}.")
    labels = fitting
    names = SETS[learn]
    strange = sorted({model_class(b[0]) for boxes in labels.values() for b in boxes if model_class(b[0])} - set(names))
    if strange:
        raise Problem(f"There are boxes of classes that --classes {learn} does not have: {', '.join(strange)}")
    if heads == "all":
        require_blurred(data, crops, labels)
    path = data / "split.json"
    if not path.exists():
        raise Problem("There is no split yet. Run split.")
    plan = check_plan(read_json(path))
    instead = rare(crops, labels, plan, fewest, fewest_sessions)
    new = data / "coco.new"
    shutil.rmtree(new, ignore_errors=True)
    out = {}
    for part in only or (*PARTS, LATE):
        entries, truth = [], []
        for key in sorted(labels):
            crop, boxes = crops[key], labels[key]
            if crop["session"] not in plan:
                raise Problem(f"Session {crop['session']} is not in split.json. Run split again.")
            if plan[crop["session"]] != part or crop["view"] not in views:
                continue
            learned = part == "train"
            source = "blurred" if learned and heads == "all" else "crops"
            pixels = np.array(stretch(load_picture(data / source / f"{key}.jpg"), size))
            if learned:
                if heads == "all":
                    hidden = [x for x in areas(boxes, crop["view"]) if x[0] == FACE]
                    others = decoys(hidden, boxes, random.Random(key))
                    for area in others:
                        blur(pixels, area[0], area[1:])
                    for area in hidden + others:
                        soften(pixels, area[1:])
                if heads == "large":
                    for area in areas(boxes, crop["view"]):
                        if recognisable(area, size[1]):
                            blur(pixels, area[0], area[1:])
                cover_unclear(pixels, boxes)
            save_picture(Image.fromarray(pixels), new / part / f"{key}.jpg")
            entries.append((f"{key}.jpg", boxes))
            truth.append({"id": key, "session": crop["session"], "view": crop["view"], "light": crop["light"],
                          "speed_band": crop["speed_band"], "why": crop.get("why"),
                          "boxes": [list(b) for b in boxes if model_class(b[0])],
                          "unclear": [list(b[1:]) for b in boxes if b[0] == UNCLEAR]})
        if not entries and part == LATE:
            continue
        if not entries:
            raise Problem(f"There is no picture for {part}. Label more sessions.")
        write_json(new / "annotations" / f"{part}.json", coco(entries, size, instead, names))
        write_lines(new / f"{part}.jsonl", truth)
        out[part] = {"pictures": len(entries), "objects": sum(len(t["boxes"]) for t in truth)}
    drawn = {model_class(b[0]) for boxes in labels.values() for b in boxes}
    write_json(new / "form.json", {"form": form, "size": list(size), "classes": list(names), "heads": heads,
                                   "plain_instead": sorted(instead & set(names))})
    shutil.rmtree(data / "coco", ignore_errors=True)
    new.rename(data / "coco")
    return {"parts": out, "form": form, "of_another_form_left_out": other_form,
            "too_rare_and_trained_as_the_plain_word": sorted(instead & drawn)}
