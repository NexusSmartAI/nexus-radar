# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 7: writes the data set that YOLOX reads (COCO layout), with the pictures as the app will give them."""
import shutil

import numpy as np
from PIL import Image

from .classes import MODEL_CLASSES, UNCLEAR, VIEWS, model_class
from .common import Problem, load_picture, read_json, save_picture, write_json, write_lines
from .labels import read_checked
from .privacy import require_blurred
from .split import PARTS, check_plan

SIZE = 416
GREY = 114


def stretch(image, size=SIZE):
    """The app stretches a view to the square input, whatever its shape. Training and test must do the same."""
    return image.resize((size, size), Image.Resampling.BILINEAR)


def cover_unclear(pixels, boxes):
    height, width = pixels.shape[:2]
    for name, l, t, r, b in boxes:
        if name == UNCLEAR:
            pixels[int(t * height):int(np.ceil(b * height)), int(l * width):int(np.ceil(r * width))] = GREY


def coco(entries, size=SIZE):
    """@param entries (file name, boxes) of one part"""
    images, notes = [], []
    for n, (file, boxes) in enumerate(entries, 1):
        images.append({"id": n, "file_name": file, "width": size, "height": size})
        for name, l, t, r, b in boxes:
            learned = model_class(name)
            if learned is None:
                continue
            w, h = (r - l) * size, (b - t) * size
            notes.append({"id": len(notes) + 1, "image_id": n, "category_id": MODEL_CLASSES.index(learned) + 1,
                          "bbox": [round(v, 2) for v in (l * size, t * size, w, h)], "area": round(w * h, 2),
                          "iscrowd": 0})
    return {"info": {"description": "NexusRadar, private"}, "licenses": [], "images": images, "annotations": notes,
            "categories": [{"id": i, "name": c} for i, c in enumerate(MODEL_CLASSES, 1)]}


def run(data, views=("front", "rear", "left", "right", "top")):
    if not views or any(v not in VIEWS for v in views):
        raise Problem(f"Views must be of {', '.join(VIEWS)}")
    crops, labels = read_checked(data)
    require_blurred(data, crops, labels)
    path = data / "split.json"
    if not path.exists():
        raise Problem("There is no split yet. Run split.")
    plan = check_plan(read_json(path))
    new = data / "coco.new"
    shutil.rmtree(new, ignore_errors=True)
    out = {}
    for part in PARTS:
        entries, truth = [], []
        for key in sorted(labels):
            crop, boxes = crops[key], labels[key]
            if crop["session"] not in plan:
                raise Problem(f"Session {crop['session']} is not in split.json. Run split again.")
            if plan[crop["session"]] != part or crop["view"] not in views:
                continue
            pixels = np.array(stretch(load_picture(data / "blurred" / f"{key}.jpg")))
            cover_unclear(pixels, boxes)
            save_picture(Image.fromarray(pixels), new / part / f"{key}.jpg")
            entries.append((f"{key}.jpg", boxes))
            truth.append({"id": key, "session": crop["session"], "view": crop["view"], "light": crop["light"],
                          "speed_band": crop["speed_band"],
                          "boxes": [list(b) for b in boxes if model_class(b[0])]})
        if not entries:
            raise Problem(f"There is no picture for {part}. Label more sessions.")
        write_json(new / "annotations" / f"{part}.json", coco(entries))
        write_lines(new / f"{part}.jsonl", truth)
        out[part] = {"pictures": len(entries), "objects": sum(len(t["boxes"]) for t in truth)}
    shutil.rmtree(data / "coco", ignore_errors=True)
    new.rename(data / "coco")
    return out
