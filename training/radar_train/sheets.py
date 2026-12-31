# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 5 with sheets: six strips on one picture, once with numbered boxes and once without, because boxes hide things. The
corrections are short lines in a file, see apply.py.
"""
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from .classes import LETTERS, ROUND_CLASSES
from .common import Problem, by_id, load_picture, read_json, read_lines, save_picture, write_json

PER_SHEET = 6
COLUMNS = 2
STRIP = (750, 250)
LEFT, TITLE, LOW, GAP, HEAD = 24, 19, 17, 10, 20
CELL = (LEFT + STRIP[0] + GAP, TITLE + STRIP[1] + LOW)
SHEET = (COLUMNS * CELL[0], HEAD + PER_SHEET // COLUMNS * CELL[1])
COLOURS = dict(zip(ROUND_CLASSES, (
    (255, 80, 80), (255, 240, 60), (255, 160, 30), (60, 255, 90), (70, 210, 255), (120, 150, 255), (215, 120, 255),
    (255, 110, 200), (255, 255, 255), (230, 180, 120), (190, 255, 190), (170, 170, 170))))
DARK = 60       # mean grey below which the picture without boxes is made brighter
FONT = ImageFont.load_default(12)
BOLD = ImageFont.load_default(14)


def name_of(folder, number, kind=""):
    return folder / f"sheet-{number:04d}{kind}"


def to_pixels(box):
    return [box[0] * STRIP[0], box[1] * STRIP[1], box[2] * STRIP[0], box[3] * STRIP[1]]


def crossing(spots, boxes):
    """Shared area of each spot with each box."""
    a, b = np.asarray(spots, float).reshape(-1, 1, 4), np.asarray(boxes, float).reshape(1, -1, 4)
    return (np.clip(np.minimum(a[..., 2], b[..., 2]) - np.maximum(a[..., 0], b[..., 0]), 0, None)
            * np.clip(np.minimum(a[..., 3], b[..., 3]) - np.maximum(a[..., 1], b[..., 1]), 0, None))


def apart(spots, boxes):
    """Pixels between each spot and each box, 0 if they touch."""
    a, b = np.asarray(spots, float).reshape(-1, 1, 4), np.asarray(boxes, float).reshape(1, -1, 4)
    return np.maximum(np.maximum(b[..., 0] - a[..., 2], a[..., 0] - b[..., 2]), np.maximum(b[..., 1] - a[..., 3], a[..., 1] - b[..., 3])).clip(0)


def place_labels(boxes, sizes):
    """
    @param boxes in pixels of the strip @param sizes width and height of each label
    @return for each box the place of its label: outside of all boxes when there is room, as near as possible
    """
    out = [None] * len(boxes)
    areas = np.array([max(1, (b[2] - b[0]) * (b[3] - b[1])) for b in boxes])
    for i in np.argsort(areas, kind="stable"):  # Small boxes first: they have no room inside.
        (l, t, r, b), (w, h) = boxes[i], sizes[i]
        places = []
        for away in (1, 8, 16, 26, 38, 52, 70, 90):
            places += [(x, y, away) for y in (t - h - away, b + away) for x in (l, r - w, (l + r - w) / 2, l - w / 2, r - w / 2)]
            places += [(x, y, away) for x in (l - w - away, r + away) for y in (t, b - h, (t + b - h) / 2)]
        if r - l > 2 * w and b - t > 3 * h:
            places += [(x, y, 1) for x in (l + 2, r - w - 2) for y in (t + 2, b - h - 2)]
        places = np.array(places, float)
        x, y = np.clip(places[:, 0], 0, STRIP[0] - w), np.clip(places[:, 1], 0, STRIP[1] - h)
        spots = np.stack([x, y, x + w, y + h], 1)
        # Inside of a big box a label hides little; over a small one it hides the thing.
        cost = 0.25 * places[:, 2] + (crossing(spots, boxes) / (w * h) * (5 + 40 * np.minimum(1, 20 * w * h / areas))).sum(1)
        # A label at the edge of another box looks as if it belonged to that one.
        far = apart(spots, boxes)
        cost += 8 * (np.delete(far, i, 1) < np.minimum(5, far[:, [i]])).sum(1) + (np.delete(far, i, 1) < 4).sum(1)
        taken = [o for o in out if o]
        if taken:
            cost += 200 * crossing(spots, taken).sum(1) / (w * h)
        out[i] = tuple(spots[cost.argmin()].tolist())
    return out


def text_of(box):
    return f"{box['number']} {LETTERS[box['class']]}" + ("?" + "/".join(LETTERS[m] for m in box["maybe"]) if box.get("maybe") else "")


def draw_boxes(cell, boxes):
    d = ImageDraw.Draw(cell)
    at = [to_pixels(b["box"]) for b in boxes]
    texts = [text_of(b) for b in boxes]
    spots = place_labels(at, [(d.textlength(t, FONT) + 4, 13) for t in texts])
    for b, p in zip(boxes, at):
        d.rectangle((LEFT + p[0], TITLE + p[1], LEFT + p[2] - 1, TITLE + p[3] - 1), outline=COLOURS[b["class"]], width=1)
    for b, p, s, t in zip(boxes, at, spots, texts):
        colour = COLOURS[b["class"]]
        # A line from the label to the box, unless it stands at it.
        x, y = min(max((s[0] + s[2]) / 2, p[0]), p[2]), min(max((s[1] + s[3]) / 2, p[1]), p[3])
        fx, fy = min(max(x, s[0]), s[2]), min(max(y, s[1]), s[3])
        if abs(x - fx) + abs(y - fy) > 4:
            d.line((LEFT + fx, TITLE + fy, LEFT + x, TITLE + y), fill=(0, 0, 0), width=3)
            d.line((LEFT + fx, TITLE + fy, LEFT + x, TITLE + y), fill=colour, width=1)
            d.ellipse((LEFT + x - 2, TITLE + y - 2, LEFT + x + 2, TITLE + y + 2), fill=colour)
        d.rectangle((LEFT + s[0], TITLE + s[1], LEFT + s[2] - 1, TITLE + s[3] - 1), fill=(0, 0, 0))
        d.text((LEFT + s[0] + 2, TITLE + s[1] + 6), t, fill=colour, font=FONT, anchor="lm")


def cell_of(pixels, title):
    """One strip with its title and a ruler from 0 to 1 at its left and lower edge."""
    cell = Image.new("RGB", CELL, (24, 24, 24))
    d = ImageDraw.Draw(cell)
    cell.paste(Image.fromarray(pixels).resize(STRIP, Image.Resampling.BOX if pixels.shape[1] == 2 * STRIP[0]
                                              else Image.Resampling.LANCZOS), (LEFT, TITLE))
    d.text((LEFT, TITLE // 2), title, fill=(255, 255, 255), font=BOLD, anchor="lm")
    for n in range(11):
        x, y = LEFT + min(STRIP[0] - 1, n * STRIP[0] // 10), TITLE + min(STRIP[1] - 1, n * STRIP[1] // 10)
        d.line((x, TITLE + STRIP[1], x, TITLE + STRIP[1] + 4), fill=(255, 255, 0))
        d.line((LEFT - 5, y, LEFT - 1, y), fill=(255, 255, 0))
        text = f".{n}" if n < 10 else "1"
        d.text((x, TITLE + STRIP[1] + 4), text, fill=(255, 255, 0), font=FONT, anchor="mt" if n < 10 else "rt")
        d.text((LEFT - 7, min(y, TITLE + STRIP[1] - 5)), text, fill=(255, 255, 0), font=FONT, anchor="rm")
        if n < 10:
            x += STRIP[0] // 20
            d.line((x, TITLE + STRIP[1], x, TITLE + STRIP[1] + 2), fill=(255, 255, 0))
            d.line((LEFT - 3, y + STRIP[1] // 20, LEFT - 1, y + STRIP[1] // 20), fill=(255, 255, 0))
    return cell


def ticks(cell):
    """Short marks inside of the strip as well, so that the eye finds a place in the middle."""
    d = ImageDraw.Draw(cell)
    for n in range(1, 10):
        for m in range(1, 5):
            x, y = LEFT + n * STRIP[0] // 10, TITLE + m * STRIP[1] // 5
            d.line((x - 2, y, x + 2, y), fill=(255, 255, 0))
            d.line((x, y - 2, x, y + 2), fill=(255, 255, 0))


def brighter(pixels):
    if pixels.mean() >= DARK:
        return pixels, ""
    return (255 * (pixels / 255.0) ** 0.6).astype(np.uint8), "  (made brighter)"


def draw(data, sheet, boxes=True, marks=None):
    """@param sheet as in its JSON file @param marks other boxes for each strip, for a look at what was corrected"""
    out = Image.new("RGB", SHEET, (24, 24, 24))
    d = ImageDraw.Draw(out)
    d.text((4, HEAD // 2), f"Sheet {sheet['sheet']:04d}", fill=(255, 255, 255), font=BOLD, anchor="lm")
    x = 96
    for c in ROUND_CLASSES if boxes else ():
        text = f"{LETTERS[c]} {c}"
        d.text((x, HEAD // 2), text, fill=COLOURS[c], font=FONT, anchor="lm")
        x += int(d.textlength(text, FONT)) + 16
    if not boxes:
        d.text((x, HEAD // 2), "without boxes; rulers and small crosses: shares of the strip, from the left and from the top",
               fill=(255, 255, 0), font=FONT, anchor="lm")
    for n, s in enumerate(sheet["strips"]):
        pixels = np.asarray(load_picture(data / "crops" / f"{s['id']}.jpg"))
        title = f"[{s['strip']}]  {s['view']}, {s['light']}"
        if boxes:
            cell = cell_of(pixels, title)
            draw_boxes(cell, s["boxes"] if marks is None else marks[n])
        else:
            pixels, note = brighter(pixels)
            cell = cell_of(pixels, title + note)
            ticks(cell)
        out.paste(cell, (n % COLUMNS * CELL[0], HEAD + n // COLUMNS * CELL[1]))
    return out


def save(image, path):
    save_picture(image, path)


def mix(items, seed=1):
    """Sessions and views take turns, so that no sheet shows one place six times, and each checker sees everything."""
    groups, rng = {}, random.Random(seed)
    for c in items:
        groups.setdefault((c["session"], c["view"]), []).append(c)
    for g in groups.values():
        rng.shuffle(g)
    # Each picture gets the share of its group that comes before it; sorted by that, all groups run out together.
    return [c for _, _, c in sorted(((n + rng.random()) / len(g), str(k), c) for k, g in groups.items() for n, c in enumerate(g))]


def run(data, first=("test", "day_test", "val", "train")):
    """Writes data/sheets from crops.jsonl, split.json and joined.jsonl. Sheets that are there already stay as they are."""
    crops, joined = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl"), by_id(read_lines(data / "joined.jsonl"), "joined.jsonl")
    plan, folder = read_json(data / "split.json")["sessions"], data / "sheets"
    known = [read_json(p) for p in sorted(folder.glob("sheet-*.json"))] if folder.is_dir() else []
    used = {s["id"] for k in known for s in k["strips"]}
    lost = [c["session"] for c in crops.values() if c["session"] not in plan]
    if lost:
        raise Problem(f"Session {lost[0]} is not in split.json")
    number, new = max((k["sheet"] for k in known), default=-1) + 1, 0
    waiting = [c for part in first for c in mix([c for k, c in crops.items() if plan[c["session"]] == part and k not in used])]
    for start in range(0, len(waiting), PER_SHEET):
        strips = []
        for n, c in enumerate(waiting[start:start + PER_SHEET], 1):
            j = joined.get(c["id"])
            if j is None:
                raise Problem(f"{c['id']} has no suggestions yet. Run teach.")
            strips.append({"strip": n, "id": c["id"], "view": c["view"], "light": c["light"], "part": plan[c["session"]],
                           "boxes": [{"number": i, **b} for i, b in enumerate(j["boxes"], 1)], "kept": j.get("kept", [])})
        sheet = {"sheet": number, "strips": strips}
        save(draw(data, sheet), name_of(folder, number, ".jpg"))
        save(draw(data, sheet, boxes=False), name_of(folder, number, "-plain.jpg"))
        write_json(name_of(folder, number, ".json"), sheet)
        number, new = number + 1, new + 1
    return {"sheets": number, "new_sheets": new, "strips": len(crops)}
