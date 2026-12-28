# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Makes small trial exports and working folders with drawn pictures. Nothing here is a real recording."""
import io
import json
import tempfile
import unittest
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

SCREEN = (320, 200)


def jpeg(size=SCREEN, seed=0, colour=None):
    if colour is not None:
        image = Image.new("RGB", size, colour)
    else:
        rng = np.random.default_rng(seed)
        small = Image.fromarray(rng.integers(0, 255, (8, 8, 3), dtype=np.uint8))
        image = small.resize(size, Image.Resampling.BILINEAR)
        ImageDraw.Draw(image).rectangle((10, 10, 30, 30), fill=(255, 0, 0))
    out = io.BytesIO()
    image.save(out, "JPEG", quality=90)
    return out.getvalue()


def shot(session, number, up, band=0, light="d", tagged=0, grid="v"):
    return f"pictures/s{session:04d}/{number:06d}-{1700000000000 + up}-{up}-b{band}-{light}-{grid}12-t{tagged}.jpg"


BANDS = {0: "0-5", 1: "5-15", 2: "15-40", 3: "over_40", 9: "unknown"}
LIGHT = {"d": "day", "n": "night", "u": "unknown"}


def listed(name):
    """One line of pictures.jsonl, as Shot.line() writes it."""
    folder, file = name.split("/")[1:]
    p = file[:-4].split("-")
    return {"t": int(p[1]), "up": int(p[2]), "session": folder, "file": name, "speed_band": BANDS[int(p[3][1:])],
            "light": LIGHT[p[4]], "tagged": p[6] == "t1", "changed_cells": 12, "compared": "view" if p[5][0] == "v" else "screen"}


def lines(items):
    return "".join(json.dumps(i) + "\n" for i in items)


def make_zip(path, entries):
    """@param entries (name or ZipInfo, bytes or str)"""
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for name, value in entries:
            z.writestr(name, value)
    return path


def export_entries(names, tags=(), timeline=()):
    out = [("report.json", "{}"), ("pictures.jsonl", lines(listed(n) for n in names)), ("tags.jsonl", lines(tags)),
           ("timeline.jsonl", lines(timeline))]
    return out + [(n, jpeg(seed=i)) for i, n in enumerate(names)]


class FolderTest(unittest.TestCase):
    def setUp(self):
        self._temp = tempfile.TemporaryDirectory()
        self.addCleanup(self._temp.cleanup)
        self.dir = Path(self._temp.name)
        self.data = self.dir / "data"
        self.data.mkdir()

    def stops(self, words, call, *args, **more):
        from radar_train.common import Problem
        with self.assertRaises(Problem) as e:
            call(*args, **more)
        self.assertIn(words, str(e.exception))
