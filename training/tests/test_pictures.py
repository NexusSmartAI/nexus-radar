# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Cutting, labels, blurring, split and the data set."""
import json
import random
from pathlib import Path

import numpy as np
from PIL import Image

from radar_train import crop, labels, prepare, privacy, split
from radar_train.classes import LABEL_CLASSES, MODEL_CLASSES
from radar_train.common import load_picture, read_json, read_lines, save_picture, write_json, write_lines, write_text

from .helper import SCREEN, FolderTest, jpeg


def region(name="rear", rect=(0, 0, 160, 200), view="rear", **more):
    return {"name": name, "view": view, "rect": list(rect), **more}


class CropTest(FolderTest):
    def setUp(self):
        super().setUp()
        self.views = self.dir / "views.json"

    def layouts(self, *layouts):
        write_json(self.views, {"layouts": [{"screen": list(SCREEN), **lay} for lay in layouts]})
        return crop.read_views(self.views)

    def raw(self, *pictures):
        items = []
        for key, front, data in pictures:
            (self.data / "raw" / "pictures").mkdir(parents=True, exist_ok=True)
            (self.data / "raw" / "pictures" / f"{key}.jpg").write_bytes(data)
            items.append({"id": key, "session": "car1-s0001", "speed_band": "0-5", "light": "day", "front": front,
                          "clock": 1, "up": 1})
        write_lines(self.data / "raw" / "pictures.jsonl", items)

    def test_example_file_is_valid(self):
        self.assertEqual(2, len(crop.read_views(Path(__file__).parents[1] / "views.example.json")))

    def test_cuts_by_app_in_front_and_drops_the_rest(self):
        self.layouts({"front": "home", "regions": [region()]},
                     {"front": "camera", "regions": [region("a", (160, 0, 320, 200)), region("b", view="top")]})
        self.raw(("p1", "home", jpeg()), ("p2", "camera", jpeg(seed=1)), ("p3", "unknown", jpeg()),
                 ("p4", "home", jpeg(colour=(0, 0, 0))), ("p5", "home", jpeg((400, 200))))
        done = crop.run(self.data, self.views)
        self.assertEqual({"views": 3, "pictures_without_layout": 2, "camera_pictures_without_layout": 0, "blank_views": 1,
                          "dropped_labels": 0}, done)
        items = read_lines(self.data / "crops.jsonl")
        self.assertEqual(["p1-rear", "p2-a", "p2-b"], [i["id"] for i in items])
        self.assertNotIn("clock", items[0])
        # A second run with other areas leaves nothing of the first one.
        self.layouts({"front": "home", "regions": [region("new")]})
        crop.run(self.data, self.views)
        self.assertEqual(["p1-new.jpg"], [p.name for p in (self.data / "crops").iterdir()])

    def test_changed_area_does_not_keep_old_labels(self):
        self.layouts({"regions": [region("a"), region("b", (160, 0, 320, 200), "left")]})
        self.raw(("p1", "home", jpeg()), ("p2", "home", jpeg(seed=1)))
        crop.run(self.data, self.views)
        folder = self.data / "labels"
        labels.start(self.data)
        for key in ("p1-a", "p1-b", "p2-a"):
            write_text(folder / f"{key}.txt", "0 .5 .5 .5 .5\n")
        write_text(self.data / "prelabels" / "p2-a.txt", "")
        write_text(folder / "checked.txt", "p1-a\np1-b\n")
        # The same areas again, with another view: labels stay, but it must be blurred again.
        privacy.run(self.data)
        self.layouts({"regions": [region("a"), region("b", (160, 0, 320, 200), "right")]})
        self.assertEqual(0, crop.run(self.data, self.views)["dropped_labels"])
        self.stops("p1-b was not blurred", privacy.require_blurred, self.data, *labels.read_checked(self.data))
        before = {p: p.read_bytes() for p in self.data.rglob("*") if p.is_file()}
        for change in ({"rect": (0, 0, 150, 200)}, {"turn": 180}, {"mirrored": True}, {"name": "c"}):
            with self.subTest(change):
                self.layouts({"regions": [region(**{"name": "a", **change}), region("b", (160, 0, 320, 200), "right")]})
                self.stops("Nothing was changed", crop.run, self.data, self.views)
                self.assertEqual(before, {p: p.read_bytes() for p in self.data.rglob("*") if p.is_file()})
        self.assertEqual(2, crop.run(self.data, self.views, True)["dropped_labels"])
        self.assertEqual(["p1-b"], list(labels.read_checked(self.data)[1]))
        self.assertEqual("p1-a\n", (self.data / "labels.old-1" / "checked.txt").read_text())
        self.assertTrue((self.data / "labels.old-1" / "p2-a.txt").exists())
        self.assertFalse((self.data / "prelabels" / "p2-a.txt").exists())
        self.assertFalse((self.data / "crops.new").exists())

    def test_turn_is_clockwise_and_mirror_comes_last(self):
        pixels = np.zeros((100, 60, 3), np.uint8)
        pixels[:10, :10] = 255  # mark at the top left
        image = Image.fromarray(pixels)
        r = {"rect": [0, 0, 60, 100], "turn": 90, "mirrored": False}
        out = np.asarray(crop.cut(image, r))
        self.assertEqual((60, 100, 3), out.shape)
        self.assertEqual(255, out[0, -1, 0])
        out = np.asarray(crop.cut(image, {**r, "mirrored": True}))
        self.assertEqual(255, out[0, 0, 0])

    def test_anchor_tells_two_layouts_apart(self):
        Image.new("RGB", SCREEN, (200, 200, 200)).save(self.dir / "menu.png")
        layouts = self.layouts({"name": "menu", "regions": [region()],
                                "anchor": {"rect": [0, 0, 50, 50], "picture": "menu.png"}},
                               {"name": "other", "regions": [region()]})
        facts = {"front": "home", "session": "x"}
        self.assertEqual("menu", crop.choose(layouts, facts, Image.new("RGB", SCREEN, (190, 190, 190)))["name"])
        self.assertEqual("other", crop.choose(layouts, facts, Image.new("RGB", SCREEN, (20, 20, 20)))["name"])

    def test_faults_in_views(self):
        for words, lay in (("inside the screen", {"regions": [region(rect=(0, 0, 321, 200))]}),
                           ("smaller than", {"regions": [region(rect=(0, 0, 20, 200))]}),
                           ("view must be", {"regions": [region(view="roof")]}),
                           ("turn must be", {"regions": [region(turn=45)]}),
                           ("must differ", {"regions": [region(), region()]}),
                           ("unknown entry 'mirror'", {"regions": [region(mirror=True)]}),
                           ("part must be", {"part": "half", "regions": [region()]}),
                           ("camera must be", {"camera": 0, "regions": [region()]}),
                           ("no regions", {"regions": []})):
            with self.subTest(words):
                self.stops(words, self.layouts, lay)


def number(name):
    return LABEL_CLASSES.index(name)


class LabelTest(FolderTest):
    def crops(self, count=2, session="car1-s0001", **more):
        items = []
        for i in range(count):
            key = f"{session}-{i:06d}-rear"
            (self.data / "crops").mkdir(exist_ok=True)
            (self.data / "crops" / f"{key}.jpg").write_bytes(jpeg((200, 100), i))
            items.append({"id": key, "session": session, "view": "rear", "light": "day", "speed_band": "0-5", **more})
        self.items = getattr(self, "items", []) + items
        write_lines(self.data / "crops.jsonl", self.items)
        return [i["id"] for i in items]

    def label(self, texts):
        folder = self.data / "labels"
        write_text(folder / "classes.txt", labels.class_text())
        listed = folder / "checked.txt"
        before = listed.read_text() if listed.exists() else ""
        for key, text in texts.items():
            write_text(folder / f"{key}.txt", text)
        write_text(listed, before + "".join(k + "\n" for k in texts))

    def test_parse(self):
        self.assertEqual([("car", 0.25, 0.375, 0.75, 0.625)], labels.parse(f"{number('car')} .5 .5 .5 .25\n\n", "x"))
        self.assertEqual([], labels.parse("", "x"))
        for words, text in (("5 numbers", "0 .5 .5 .5"), ("no class 99", "99 .5 .5 .5 .5"), ("no class -1", "-1 .5 .5 .1 .1"),
                            ("not a number", "0 nan .5 .5 .5"), ("not a number", "a .5 .5 .5 .5"),
                            ("outside", "0 .9 .5 .5 .5"), ("too small", "0 .5 .5 0 .5"),
                            ("line 2: the same box twice", "0 .5 .5 .5 .5\n0 .5 .5 .5 .5")):
            with self.subTest(text):
                self.stops(words, labels.parse, text, "x")

    def test_format_and_back(self):
        boxes = [("person", 0.1, 0.2, 0.3, 0.9), ("plate", 0.0, 0.0, 1.0, 1.0)]
        for a, b in zip(boxes, labels.parse(labels.format_boxes(boxes), "x")):
            self.assertEqual(a[0], b[0])
            np.testing.assert_allclose(a[1:], b[1:], atol=1e-5)

    def test_start_never_overwrites(self):
        a, b = self.crops()
        write_text(self.data / "prelabels" / f"{a}.txt", "0 .5 .5 .5 .5\n")
        write_text(self.data / "prelabels" / f"{b}.txt", "0 .5 .5 .5 .5\n")
        write_text(self.data / "labels" / f"{b}.txt", "")
        self.assertEqual(1, labels.start(self.data)["new_label_files"])
        self.assertEqual("", (self.data / "labels" / f"{b}.txt").read_text())
        # Suggestions alone are not labels: nobody has checked them.
        self.stops("No picture is in", labels.read_checked, self.data)

    def test_check(self):
        a, b = self.crops(tag={"where": "back", "what": "person", "rain": False})
        self.label({a: "0 .5 .5 .5 .5", b: ""})
        crops, found, faults, notes = labels.check(self.data)
        self.assertEqual((2, 2, []), (len(crops), len(found), faults))
        self.assertEqual(1, len(notes))
        self.assertIn("tag says person", notes[0])
        write_text(self.data / "labels" / "classes.txt", "car\nperson\n")
        write_text(self.data / "labels" / "stranger.txt", "")
        write_text(self.data / "labels" / "checked.txt", f"{a}\n{a}\nnobody\n")
        faults = " ".join(labels.check(self.data)[2])
        for words in ("not the class list", "ID twice", "no picture 'nobody'", "stranger.txt belongs to no picture"):
            self.assertIn(words, faults)
        self.stops("faults in the labels", labels.read_checked, self.data)

    def test_blur_areas(self):
        person = ("person", 0.1, 0.0, 0.3, 1.0)
        self.assertEqual([("face", 0.1, 0.0, 0.3, privacy.HEAD_PART)], privacy.areas([person], "rear"))
        face = ("face", 0.15, 0.05, 0.25, 0.15)
        self.assertEqual([face], privacy.areas([person, face], "rear"))
        self.assertEqual([], privacy.areas([person], "top"))
        # The face of one person does not cover for another one.
        self.assertEqual(2, len(privacy.areas([person, ("person", 0.6, 0, 0.8, 1), face], "rear")))
        self.assertEqual([("plate", 0, 0, 1, 1)], privacy.areas([("plate", 0, 0, 1, 1), ("car", 0, 0, 1, 1)], "rear"))

    def test_blur_leaves_no_detail(self):
        rng = np.random.default_rng(1)
        pixels = rng.integers(0, 255, (100, 200, 3), dtype=np.uint8)
        before = pixels.copy()
        privacy.blur(pixels, "face", (0.25, 0.2, 0.5, 0.6))
        inside = pixels[20:60, 50:100].reshape(-1, 3)
        self.assertLessEqual(len(np.unique(inside, axis=0)), 16)
        np.testing.assert_array_equal(before[:, 120:], pixels[:, 120:])
        np.testing.assert_array_equal(before[70:], pixels[70:])
        tiny = pixels.copy()
        privacy.blur(tiny, "plate", (0.999, 0.99, 1, 1))  # one pixel at the edge must not fail
        self.assertEqual(pixels.shape, tiny.shape)

    def ready(self, sessions=4):
        for s in range(sessions):
            keys = self.crops(2, f"car1-s{s:04d}")
            self.label({keys[0]: f"0 .5 .5 .4 .8\n{number('three_wheeler')} .1 .5 .1 .2",
                        keys[1]: f"{number('unclear')} .25 .5 .5 1\n{number('plate')} .8 .8 .1 .1"})

    def test_whole_way_to_the_data_set(self):
        self.ready()
        self.stops("Try --form", prepare.run, self.data)
        self.stops("was not blurred", prepare.run, self.data, form="stretch")
        self.assertEqual(8, privacy.run(self.data)["pictures"])
        self.stops("no split", prepare.run, self.data, form="stretch")
        split.run(self.data)
        done = prepare.run(self.data, form="stretch")
        self.assertEqual(["three_wheeler"], done["too_rare_and_trained_as_the_plain_word"])
        self.assertEqual([416, 416], prepare.read_form(self.data)["size"])
        done = done["parts"]
        self.assertEqual(8, sum(p["pictures"] for p in done.values()))
        self.assertEqual(8, sum(p["objects"] for p in done.values()))
        seen = {}
        for part in split.PARTS:
            for t in read_lines(self.data / "coco" / f"{part}.jsonl"):
                self.assertEqual(part, seen.setdefault(t["session"], part))
            notes = read_json(self.data / "coco" / "annotations" / f"{part}.json")
            self.assertEqual({1, MODEL_CLASSES.index("vehicle") + 1}, {a["category_id"] for a in notes["annotations"]})
            image = notes["images"][1]["file_name"]
            picture = np.asarray(load_picture(self.data / "coco" / part / image))
            self.assertEqual((416, 416, 3), picture.shape)
            # What nobody can tell is painted over for the training. What is measured stays as the app sees it.
            self.assertEqual(part == "train", np.abs(picture[:, :200].astype(int) - 114).max() < 4)
        key = self.items[0]["id"]
        write_text(self.data / "labels" / f"{key}.txt", "")
        self.stops("was not blurred with its present labels", prepare.run, self.data, form="stretch")

    def test_the_classes_of_the_first_round(self):
        self.ready()
        privacy.run(self.data)
        split.run(self.data)
        done = prepare.run(self.data, form="stretch", fewest=1, fewest_sessions=1, learn="round", only=("train", "val"))
        self.assertEqual({"train", "val"}, set(done["parts"]))
        self.assertFalse((self.data / "coco" / "test").exists())
        names = prepare.read_form(self.data)["classes"]
        self.assertEqual((11, "three_wheeler"), (len(names), names[3]))
        notes = read_json(self.data / "coco" / "annotations" / "train.json")
        self.assertEqual({1, 4}, {a["category_id"] for a in notes["annotations"]})
        self.assertEqual([[0, 0, 0.5, 1]], read_lines(self.data / "coco" / "val.jsonl")[1]["unclear"])
        self.label({self.crops(1, "car1-s0009")[0]: f"{number('kerb')} .5 .5 .2 .2"})
        self.stops("does not have: kerb", prepare.run, self.data, form="stretch", learn="round")

    def test_only_heads_that_could_be_recognised(self):
        self.ready()
        split.run(self.data)
        prepare.run(self.data, form="stretch", heads="large", only=("train",))  # without the step blur
        key = next(t["id"] for t in read_lines(self.data / "coco" / "train.jsonl") if t["boxes"])
        small = np.asarray(prepare.stretch(load_picture(self.data / "crops" / f"{key}.jpg"), (416, 416))).astype(int)
        made = np.asarray(load_picture(self.data / "coco" / "train" / f"{key}.jpg")).astype(int)
        # The person is 0.8 of the picture high, so the upper part of the box is without detail; the rest is not touched.
        self.assertGreater(np.abs(small - made)[60:120, 140:270].mean(), 1)
        self.assertLess(np.abs(small - made)[200:].mean(), 1)
        self.assertTrue(privacy.recognisable(("face", 0, 0, 0.1, 0.15), 160))
        self.assertFalse(privacy.recognisable(("face", 0, 0, 0.1, 0.14), 160))

    def test_a_blurred_place_says_nothing(self):
        pixels = np.random.default_rng(1).integers(0, 255, (160, 480, 3), np.uint8)
        box = (0.25, 0.25, 0.35, 0.5)
        privacy.blur(pixels, "face", box)
        before = pixels.copy()
        privacy.soften(pixels, box)
        steps = [np.abs(np.diff(p[42:78, 122:166].astype(int), axis=1)).max() for p in (before, pixels)]
        self.assertLess(steps[1], steps[0] / 2)
        self.assertTrue((before[:, 200:] == pixels[:, 200:]).all())
        boxes = [("person", 0.2, 0.2, 0.4, 0.9), ("car", 0.5, 0.5, 0.9, 0.9)]
        heads = privacy.areas(boxes, "rear")
        found = privacy.decoys(heads * 9, boxes, random.Random(1))
        self.assertEqual(9, len(found))
        for _, l, t, r, b in found:
            self.assertAlmostEqual(0.2, r - l)
            self.assertTrue(l >= 0.4 or r <= 0.2 or t >= 0.9 or b <= 0.2)

    def test_nothing_with_a_name_is_painted_over(self):
        pixels = np.zeros((100, 200, 3), np.uint8)
        prepare.cover_unclear(pixels, [("unclear", 0, 0, 0.5, 1), ("car", 0.25, 0, 0.75, 0.5)])
        self.assertEqual((114, 0, 114, 0), (pixels[10, 10, 0], pixels[10, 60, 0], pixels[80, 60, 0], pixels[80, 150, 0]))

    def test_metadata_does_not_survive(self):
        key = self.crops(1)[0]
        image = Image.open(self.data / "crops" / f"{key}.jpg")
        exif = Image.Exif()
        exif[0x010E] = "a secret place"
        image.load()
        image.save(self.data / "crops" / f"{key}.jpg", exif=exif)
        self.label({key: ""})
        privacy.run(self.data)
        self.assertIn(b"secret", (self.data / "crops" / f"{key}.jpg").read_bytes())
        self.assertNotIn(b"secret", (self.data / "blurred" / f"{key}.jpg").read_bytes())

    def test_coco_numbers(self):
        out = prepare.coco([("a.jpg", [("bicycle", 0.25, 0.5, 0.75, 1.0), ("face", 0, 0, 1, 1)])], 416)
        self.assertEqual(1, len(out["annotations"]))
        self.assertEqual([104, 208, 208, 208], out["annotations"][0]["bbox"])
        self.assertEqual("bicycle", out["categories"][out["annotations"][0]["category_id"] - 1]["name"])
        json.dumps(out)


class SplitTest(FolderTest):
    def sessions(self, n):
        return {f"s{i}": {"pictures": 10 + i, "class person": 5, **({"light night": 3} if i % 4 == 0 else {})}
                for i in range(n)}

    def test_shares_and_night_in_each_part(self):
        s = self.sessions(24)
        plan = split.make(s)
        total = sum(p["pictures"] for p in s.values())
        for part, share in split.SHARES.items():
            mine = [s[k] for k in s if plan[k] == part]
            self.assertAlmostEqual(share, sum(p["pictures"] for p in mine) / total, delta=0.08)
            self.assertTrue(any("light night" in p for p in mine), part)
        self.assertEqual(plan, split.make(s))

    def test_old_sessions_stay(self):
        plan = split.make(self.sessions(5), {"s0": split.UNUSED, "s1": split.LATE})
        self.assertEqual((split.UNUSED, split.LATE), (plan["s0"], plan["s1"]))
        self.assertEqual(plan, split.check_plan({"sessions": plan}))
        first = split.make(self.sessions(10))
        second = split.make(self.sessions(20), first)
        self.assertEqual(first, {k: second[k] for k in first})

    def test_small_numbers(self):
        self.stops("At least 3", split.make, self.sessions(2))
        self.assertEqual({"train", "val", "test"}, set(split.make(self.sessions(3)).values()))
