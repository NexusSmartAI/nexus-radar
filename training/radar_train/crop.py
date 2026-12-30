# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 2: cuts the camera views out of the screen pictures. What is not a camera view never goes on."""
import shutil

import numpy as np
from PIL import Image

from .classes import VIEWS
from .common import (Problem, by_id, load_picture, need_name, open_picture, read_bytes, read_json, read_lines,
                     save_picture, write_lines)
from .labels import drop, listed

SMALLEST = 48
FRONTS = ("home", "camera", "unknown", "any")
PARTS = ("whole_screen", "view_360", "camera_app", "any")
TURNS = {0: None, 90: Image.Transpose.ROTATE_270, 180: Image.Transpose.ROTATE_180, 270: Image.Transpose.ROTATE_90}
ANCHOR_SIZE = (24, 24)


def _rect(value, screen, where):
    if (not isinstance(value, list) or len(value) != 4 or any(type(v) is not int for v in value)
            or not (0 <= value[0] < value[2] <= screen[0] and 0 <= value[1] < value[3] <= screen[1])):
        raise Problem(f"{where}: the area must be [left, top, right, bottom] in pixels inside the screen")
    return tuple(value)


def _only(value, allowed, where):
    if not isinstance(value, dict):
        raise Problem(f"{where}: expected an object")
    extra = set(value) - set(allowed)
    if extra:
        raise Problem(f"{where}: unknown entry {sorted(extra)[0]!r}")


def read_views(path):
    """Checks views.json. @return its layouts"""
    root = read_json(path)
    _only(root, ("layouts",), "views.json")
    layouts = root.get("layouts")
    if not isinstance(layouts, list) or not layouts:
        raise Problem("views.json has no layouts")
    for n, lay in enumerate(layouts, 1):
        where = f"views.json, layout {n}"
        _only(lay, ("name", "screen", "front", "part", "camera", "sessions", "anchor", "regions"), where)
        screen = lay.get("screen")
        if not isinstance(screen, list) or len(screen) != 2 or any(type(v) is not int or v < 1 for v in screen):
            raise Problem(f"{where}: screen must be [width, height]")
        if lay.setdefault("front", "any") not in FRONTS:
            raise Problem(f"{where}: front must be one of {', '.join(FRONTS)}")
        if lay.setdefault("part", "any") not in PARTS:
            raise Problem(f"{where}: part must be one of {', '.join(PARTS)}")
        if not isinstance(lay.get("camera", ""), str):
            raise Problem(f"{where}: camera must be a text, for example \"0\"")
        if not isinstance(lay.setdefault("sessions", []), list):
            raise Problem(f"{where}: sessions must be a list")
        regions = lay.get("regions")
        if not isinstance(regions, list) or not regions:
            raise Problem(f"{where}: no regions")
        names = set()
        for r in regions:
            _only(r, ("name", "view", "rect", "turn", "mirrored"), where)
            if need_name(r.get("name")) in names or len(r["name"]) > 20:
                raise Problem(f"{where}: region names must differ and have at most 20 letters")
            names.add(r["name"])
            if r.get("view") not in VIEWS:
                raise Problem(f"{where}: view must be one of {', '.join(VIEWS)}")
            box = _rect(r.get("rect"), screen, where)
            if min(box[2] - box[0], box[3] - box[1]) < SMALLEST:
                raise Problem(f"{where}: {r['name']} is smaller than {SMALLEST} pixels")
            if r.setdefault("turn", 0) not in TURNS or type(r.setdefault("mirrored", False)) is not bool:
                raise Problem(f"{where}: turn must be 0, 90, 180 or 270, and mirrored true or false")
        anchor = lay.get("anchor")
        if anchor is not None:
            _only(anchor, ("rect", "picture", "max_difference"), where)
            _rect(anchor.get("rect"), screen, where)
            limit = anchor.setdefault("max_difference", 20)
            if type(limit) not in (int, float) or not 0 < limit <= 255 or not isinstance(anchor.get("picture"), str):
                raise Problem(f"{where}: the anchor needs a picture and a max_difference up to 255")
            whole = open_picture(read_bytes(path.parent / anchor["picture"], 16 << 20), anchor["picture"],
                                 ("JPEG", "PNG"))
            if list(whole.size) != screen:
                raise Problem(f"{where}: the anchor picture must be a whole picture of this screen")
            anchor["grid"] = _grid(whole, anchor["rect"])
    return layouts


def _grid(image, rect):
    small = image.crop(tuple(rect)).convert("L").resize(ANCHOR_SIZE, Image.Resampling.BOX)
    return np.asarray(small, dtype=np.float32)


def choose(layouts, facts, image):
    """The first layout that fits, or None."""
    for lay in layouts:
        if tuple(lay["screen"]) != image.size:
            continue
        # A picture of a camera itself fits only a layout that names this camera.
        if lay.get("camera") != facts.get("camera"):
            continue
        if lay["front"] != "any" and lay["front"] != facts["front"]:
            continue
        if lay["part"] != "any" and lay["part"] != facts.get("part"):
            continue
        if lay["sessions"] and facts["session"] not in lay["sessions"]:
            continue
        anchor = lay.get("anchor")
        if anchor and np.abs(_grid(image, anchor["rect"]) - anchor["grid"]).mean() > anchor["max_difference"]:
            continue
        return lay
    return None


def cut(image, region):
    out = image.crop(tuple(region["rect"]))
    if TURNS[region["turn"]] is not None:
        out = out.transpose(TURNS[region["turn"]])  # turn is clockwise
    if region["mirrored"]:
        out = out.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    return out


def blank(image):
    """Black or one single colour: the view was closed, or Android did not allow it in the picture."""
    grey = np.asarray(image.convert("L"), dtype=np.float32)
    return grey.std() < 4 or np.percentile(grey, 99) < 16


def outdated(data, crops):
    """
    IDs with labels whose view was cut in another way before. Boxes are shares of the view, so they would lie beside
    the objects, and the blur beside the faces, without anybody noticing.
    """
    path = data / "crops.jsonl"
    before = by_id(read_lines(path), "crops.jsonl") if path.exists() else {}
    before = {k: c for k, c in before.items() if not c.get("video")}
    now = {c["id"]: c for c in crops}
    return [key for key in listed(data) if (key in before or key in now)
            and (key not in before or key not in now or before[key].get("cut") != now[key]["cut"])]


def _from_videos(data):
    """What the step moments has cut. It is not made again here, so it stays."""
    path = data / "crops.jsonl"
    before = by_id(read_lines(path), "crops.jsonl") if path.exists() else {}
    return {k: c for k, c in before.items() if c.get("video")}


def run(data, views, drop_labels=False):
    new = data / "crops.new"
    shutil.rmtree(new, ignore_errors=True)
    try:
        out, no_layout, no_camera_layout, empty = _cut_all(data, views, new)
        old_labels = outdated(data, out)
        if old_labels and not drop_labels:
            raise Problem(f"{len(old_labels)} views with labels would be cut in another way or not at all, for example "
                          f"{old_labels[0]}. Their labels would no longer fit. Nothing was changed. To label them "
                          "again, add --drop-labels; the old labels are then kept in another folder.")
        # First the labels: an interruption must not leave them beside other pictures.
        if old_labels:
            drop(data, old_labels)
        folder = data / "crops"
        folder.mkdir(exist_ok=True)
        from_videos = _from_videos(data)
        names = {f"{c['id']}.jpg" for c in out}
        for name in names:
            (new / name).replace(folder / name)
        # Views from an earlier, wrong views.json must not stay.
        for old in folder.glob("*.jpg"):
            if old.name not in names and old.stem not in from_videos:
                old.unlink()
        write_lines(data / "crops.jsonl", out + list(from_videos.values()))
    finally:
        shutil.rmtree(new, ignore_errors=True)
    return {"views": len(out), "pictures_without_layout": no_layout,
            "camera_pictures_without_layout": no_camera_layout, "blank_views": empty, "dropped_labels": len(old_labels)}


def _cut_all(data, views, folder):
    layouts = read_views(views)
    raw = by_id(read_lines(data / "raw" / "pictures.jsonl"), "raw/pictures.jsonl")
    if (data / "raw" / "cameras.jsonl").exists():
        raw.update(by_id(read_lines(data / "raw" / "cameras.jsonl"), "raw/cameras.jsonl"))
    out, no_layout, no_camera_layout, empty = [], 0, 0, 0
    for key, facts in raw.items():
        image = load_picture(data / "raw" / ("cameras" if "camera" in facts else "pictures") / f"{key}.jpg")
        lay = choose(layouts, facts, image)
        if lay is None:
            if "camera" in facts:
                no_camera_layout += 1
            else:
                no_layout += 1
            continue
        for region in lay["regions"]:
            part = cut(image, region)
            if blank(part):
                empty += 1
                continue
            crop_id = f"{key}-{region['name']}"
            save_picture(part, folder / f"{crop_id}.jpg")
            keep = {k: facts[k] for k in ("session", "speed_band", "light", "tag", "camera") if k in facts}
            out.append({"id": crop_id, "source": key, "view": region["view"], "size": list(part.size),
                        "cut": [*region["rect"], region["turn"], region["mirrored"]], **keep})
    if not out:
        raise Problem(f"No view was cut: {no_layout + no_camera_layout} pictures fit no layout, {empty} views were blank. "
                      "Check the screen size and the areas in views.json.")
    return out, no_layout, no_camera_layout, empty
