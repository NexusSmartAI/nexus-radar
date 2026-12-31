# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
The straight strip that the app makes of each view of the player's recorder. The same numbers as WideView.java, so a model
learns exactly what it will see. People draw on a strip that is three times as large.
"""
import math

import numpy as np

# The network's input for a strip, and the size that people draw on.
SIZE = (480, 160)
LARGE = (1440, 480)
# Where each view is in the picture of the recorder, as shares: left, top.
PLACES = {"front": (0, 0), "rear": (0.5, 0), "left": (0, 0.5), "right": (0.5, 0.5)}
# How far each camera looks down, and what the strip shows above and below the horizon, in degrees.
VIEWS = {"front": (24, -22, 34), "rear": (48, -16, 42), "left": (42, -22, 36), "right": (42, -22, 36)}
# The app shows this view like the mirror of a car, so its network and the notes of Radar have left and right swapped too.
MIRRORED = ("rear",)
# Height of each camera above the road, in metres.
LENS = {"front": 0.68, "rear": 1.2, "left": 1.1, "right": 1.1}
SIDE = 88
QUARTER = 215
FROM = (480, 270)


def project(view, column, row):
    """Where a place in the strip is in the view; both as shares."""
    down, top, bottom = VIEWS[view]
    down = math.radians(down)
    turn = np.radians((np.asarray(column) * 2 - 1) * SIDE)
    low = np.radians(top + (bottom - top) * np.asarray(row))
    dx, dy, dz = np.cos(low) * np.sin(turn), np.sin(low), np.cos(low) * np.cos(turn)
    cy, cz = math.cos(down) * dy - math.sin(down) * dz, math.sin(down) * dy + math.cos(down) * dz
    flat = np.hypot(dx, cy)
    away = np.arctan2(flat, cz) / (math.pi / 2) * QUARTER / np.maximum(flat, 1e-9)
    return 0.5 + dx * away / FROM[0], 0.5 + cy * away / FROM[1]


class Strip:
    """Makes strips of one view. The table is made once."""

    def __init__(self, view, width, height, size=LARGE):
        """@param width, height of the view that is read"""
        self.shape = (height, width)
        rows, columns = np.mgrid[0:size[1], 0:size[0]]
        x, y = project(view, (columns + 0.5) / size[0], (rows + 0.5) / size[1])
        x, y = x * width - 0.5, y * height - 0.5
        left, top = np.floor(x).astype(int), np.floor(y).astype(int)
        self.outside = (left < 0) | (top < 0) | (left >= width - 1) | (top >= height - 1)
        self.at = np.where(self.outside, 0, top * width + left)
        self.right = (x - left)[..., None].astype(np.float32)
        self.low = (y - top)[..., None].astype(np.float32)

    def __call__(self, pixels):
        """@param pixels height x width x 3 @return the strip in the same order of colours"""
        if pixels.shape[:2] != self.shape:
            raise ValueError("another size")
        flat, w = pixels.reshape(-1, 3), self.shape[1]
        upper = flat[self.at] * (1 - self.right) + flat[self.at + 1] * self.right
        lower = flat[self.at + w] * (1 - self.right) + flat[self.at + w + 1] * self.right
        out = (upper * (1 - self.low) + lower * self.low).astype(np.uint8)
        out[self.outside] = 0
        return out


def view_of(pixels, view):
    """@param pixels the whole picture of the recorder, with all four views @return the view as the app sees it"""
    h, w = pixels.shape[0] // 2, pixels.shape[1] // 2
    left, top = (int(v * 2) for v in PLACES[view])
    part = pixels[top * h:(top + 1) * h, left * w:(left + 1) * w]
    return part[:, ::-1] if view in MIRRORED else part


def to_strip(view, box):
    """A box in the view as the smallest box around it in the strip, for a mark. Shares; found by trying a grid."""
    columns, rows = np.meshgrid((np.arange(240) + 0.5) / 240, (np.arange(80) + 0.5) / 80)
    x, y = project(view, columns, rows)
    inside = (x >= box[0]) & (x <= box[2]) & (y >= box[1]) & (y <= box[3])
    if not inside.any():
        return None
    return (float(columns[inside].min()), float(rows[inside].min()), float(columns[inside].max()), float(rows[inside].max()))


def metres(view, box):
    """How far away the lower edge of a box in the strip stands on a flat road."""
    _, top, bottom = VIEWS[view]
    low = top + box[3] * (bottom - top)
    return LENS[view] / math.tan(math.radians(low)) if low > 0.5 else math.inf


def own_car(view, box, group="vehicle"):
    """Whether a box in the strip is the own car, or the empty road. The same rule as WideView.ownCar."""
    big, person = group in ("vehicle", "thing"), group == "person"
    down, top, bottom = VIEWS[view]
    upper, lower = (top + v * (bottom - top) for v in (box[1], box[3]))
    if view in ("front", "rear"):
        across = box[2] - box[0]
        if down <= 40:
            return big and across > 0.7 and lower > 30 and upper > -10
        # The own tail lamp in the lower left corner looks like somebody.
        return across > 0.45 and lower > 30 or person and box[0] < 0.01 and across < 0.15 and lower > 39 and upper > 0
    # The left camera sees the own front at its right edge.
    outer, inner = (box[2], box[0]) if view == "left" else (1 - box[0], 1 - box[2])
    if outer <= 0.977 or lower <= 25:
        return False
    if inner > 0.784 and (upper > -1 or person and upper > -4 and lower > 33):
        return True
    return big and (inner > 0.75 and upper > 0.7 or inner > 0.64 and lower > 35 and upper > -9)
