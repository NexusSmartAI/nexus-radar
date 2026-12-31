# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Moments from videos, the straight strip, suggestions, progress and lanes. All pictures are drawn by the test."""
import json
import re
import unittest

import numpy as np
from PIL import Image

from radar_train import crop, labels, lanes, moments, prepare, privacy, progress, split, strip, suggest
from radar_train.classes import MODEL_CLASSES
from radar_train.common import REPO, load_picture, read_json, read_lines, save_picture, write_json, write_lines, write_text

from .helper import FolderTest, jpeg, make_zip

try:
    import cv2
except ImportError:
    cv2 = None

NOON = 1_767_249_000_000  # 2026-01-01 06:30:00 UTC, 12:00:00 in the zone of the notes below


def note(t=NOON, **more):
    return {"t": t, "zone": 330, "exact": True, "view": "rec:front", "why": "plain", "word": "vehicle",
            "best": [["car", 0.3], ["truck", 0.28]], "box": [0.4, 0.4, 0.6, 0.6], "speed": "15-40", **more}


class StripTest(FolderTest):
    def test_the_numbers_are_those_of_the_app(self):
        java = (REPO / "radar-core/src/main/java/com/hadesvault/radar/core/detect/WideView.java").read_text("utf-8")
        found = [tuple(int(v) for v in m) for m in re.findall(r"new WideView\([\d.]+, (-?\d+), (-?\d+), (-?\d+),", java)]
        self.assertEqual([strip.VIEWS[v] for v in ("front", "rear", "left", "right")], found)
        self.assertEqual([strip.LENS[v] for v in ("front", "rear", "left", "right")],
                         [float(v) for v in re.findall(r"new WideView\(([\d.]+), ", java)])
        for name, value in (("SIDE", strip.SIDE), ("QUARTER", strip.QUARTER)):
            self.assertEqual(value, int(re.search(rf"double {name} = (\d+);", java)[1]))
        self.assertIn(f"W = {strip.SIZE[0]}, H = {strip.SIZE[1]};", java)
        self.assertIn(f"FROM_W = {strip.FROM[0]}, FROM_H = {strip.FROM[1]};", java)

    def test_metres(self):
        # 45 degrees below the horizon is as far away as the camera is high.
        self.assertAlmostEqual(1.2, strip.metres("rear", (0, 0, 1, (45 + 16) / (42 + 16))), 5)
        self.assertEqual(float("inf"), strip.metres("front", (0, 0, 1, 0.3)))

    def test_a_mark_lands_where_project_says(self):
        for view in strip.PLACES:
            x, y = strip.project(view, 0.6, 0.5)
            pixels = np.zeros((540, 960, 3), np.uint8)
            cx, cy = int(x * 960), int(y * 540)
            pixels[cy - 6:cy + 7, cx - 6:cx + 7] = 255
            out = strip.Strip(view, 960, 540)(pixels)
            self.assertEqual((480, 1440, 3), out.shape)
            rows, columns = np.nonzero(out[:, :, 0] > 128)
            self.assertAlmostEqual(0.6, columns.mean() / 1440, delta=0.01)
            self.assertAlmostEqual(0.5, rows.mean() / 480, delta=0.02)
            box = strip.to_strip(view, (x - 0.02, y - 0.03, x + 0.02, y + 0.03))
            self.assertTrue(box[0] < 0.6 < box[2] and box[1] < 0.5 < box[3])
        self.assertIsNone(strip.to_strip("rear", (0, 0, 0.001, 0.001)))

    def test_the_rear_view_is_mirrored_as_in_the_app(self):
        config = (REPO / "radar-core/src/main/java/com/hadesvault/radar/core/source/SourceConfig.java").read_text("utf-8")
        self.assertIn("mirror = place == Place.REAR;", config)
        whole = np.zeros((4, 8, 3), np.uint8)
        whole[:, 4], whole[:, 0] = 7, 9  # The left column of both.
        self.assertEqual([0, 0, 0, 7], strip.view_of(whole, "rear")[0, :, 0].tolist())
        self.assertEqual([9, 0, 0, 0], strip.view_of(whole, "front")[0, :, 0].tolist())

    def test_views_of_the_recorder(self):
        whole = np.zeros((4, 8, 3), np.uint8)
        whole[2:, 4:] = 9
        self.assertEqual(9, strip.view_of(whole, "right").min())
        self.assertEqual(0, strip.view_of(whole, "left").max())

    def test_the_own_car(self):
        self.assertTrue(strip.own_car("left", (0.8, 0.5, 1, 1)))
        self.assertFalse(strip.own_car("right", (0.8, 0.5, 1, 1)))
        self.assertTrue(strip.own_car("right", (0, 0.5, 0.2, 1)))
        self.assertTrue(strip.own_car("rear", (0.2, 0.5, 0.8, 1)))
        self.assertFalse(strip.own_car("front", (0.2, 0.5, 0.8, 1)))

    def test_the_own_car_as_in_the_app(self):
        """The same boxes and answers as in WideViewTest.java, so that neither of the two changes alone."""
        java = (REPO / "radar-core/src/test/java/com/hadesvault/radar/core/detect/WideViewTest.java").read_text("utf-8")
        groups = {"CAR": "vehicle", "VEHICLE": "vehicle", "PERSON": "person", "VEHICLE_OR_CYCLE": "cycle", "MOTORCYCLE": "cycle"}
        found = re.findall(r"assert(True|False)\((?:\"[^\"]*\", )?(?:WideView\.of\(Place\.)?(\w+)\)?\.ownCar\(box\(([^)]*)\), "
                           r"Kind\.(\w+)\)\)", java)
        self.assertEqual(java.count(".ownCar("), len(found))
        self.assertGreater(len(found), 15)
        for answer, view, box, kind in found:
            box = tuple(float(v.strip().rstrip("f")) for v in box.split(","))
            self.assertEqual(answer == "True", bool(strip.own_car(view.lower(), box, groups[kind])), (view, box, kind))


class MomentTest(FolderTest):
    def video(self, name):
        path = self.dir / "videos" / name
        path.parent.mkdir(exist_ok=True)
        path.write_bytes(name.encode())
        return path

    def test_drives_and_doubles(self):
        for n in ("N0000001_20260101_120000_3min.ts", "N0000002_20260101_120301_3min.ts", "N0000003_20260101_121500_3min.ts",
                  "N0000003_20260101_121500_3min-1a2b.ts", "other.ts"):
            self.video(n)
        found = moments.find_videos([self.dir / "videos"])
        self.assertEqual(["20260101-120000", "20260101-120000", "20260101-121500"], [v.session for v in found])
        self.stops("There is no", moments.find_videos, [self.dir / "none"])
        self.stops("no date", moments.find_videos, [self.video("N1_20261399_000000.ts")])

    def test_notes_are_checked(self):
        path = self.dir / "unsure.jsonl"
        good = [json.dumps(note(NOON + i)) for i in range(20)]
        write_text(path, "\n".join(good + [json.dumps(note(view="rec:roof")), '{"t":17672']))
        self.assertEqual(20, len(moments.read_log(path)))
        write_text(path, "\n".join(good + [json.dumps(note(word="lorry"))] * 9))
        self.stops("cannot be read", moments.read_log, path)
        z = make_zip(self.dir / "a.zip", [(moments.LOG, good[0])])
        self.assertEqual("vehicle", moments.read_log(z)[0]["word"])
        empty = make_zip(self.dir / "b.zip", [("x", "")])
        self.stops("has no radar-unsure", moments.read_log, empty)
        # A pattern, as Windows hands it over. One export without notes does not stop the others.
        lines, without = moments.read_logs([self.dir / "*.zip", z])
        self.assertEqual((1, ["b.zip"]), (len(lines), without))
        self.stops("None of the files", moments.read_logs, [empty])
        self.stops("There is no", moments.read_logs, [self.dir / "none-*.zip"])
        self.assertEqual(([], []), moments.read_logs([]))

    def test_the_time_of_a_note_is_the_time_in_the_video(self):
        self.video("N0000001_20260101_115950_3min.ts")
        self.video("N0000002_20260101_120251_3min.ts")
        videos = moments.find_videos([self.dir / "videos"])
        lines = [moments.check_line(note()), moments.check_line(note(NOON + 200_000, exact=False)),
                 moments.check_line(note(NOON - 60_000))]
        todo, without = moments.wanted(videos, lines, 0)
        self.assertEqual([10_000], [m[0] for m in todo["20260101-115950"]])
        self.assertEqual([27_500, 29_000, 30_500], [m[0] for m in todo["20260101-120251"]])
        self.assertEqual(1, without)
        self.assertEqual(3, len(moments.wanted(videos, [], 60_000)[0]["20260101-115950"][:3]))

    def test_one_cow_is_not_lost_among_cars(self):
        lines = [moments.check_line(note(NOON + i * 1000)) for i in range(500)]
        lines.append(moments.check_line(note(word="animal")))
        lines.append(moments.check_line(note(why="gone", word="person", view="rec:rear")))
        chosen = moments.choose(lines, 10)
        self.assertEqual(10, len(chosen))
        self.assertLessEqual({"animal", "person", "vehicle"}, {c["word"] for c in chosen})
        self.assertEqual("person", chosen[0]["word"])

    def test_light_by_the_clock(self):
        hour = 3_600_000
        self.assertEqual(["night", "dusk", "day", "dusk", "night"],
                         [moments.light(h * hour) for h in (3, 6, 12, 18, 22)])

    @unittest.skipIf(cv2 is None, "needs opencv-python")
    def test_from_a_video_to_strips(self):
        folder = self.dir / "videos"
        folder.mkdir()
        path = folder / "N0000001_20260101_115950_3min.ts"
        # OpenCV looks at the content, not at the name, so a small AVI file will do.
        out = cv2.VideoWriter(str(folder / "a.avi"), cv2.VideoWriter_fourcc(*"MJPG"), 10, (480, 270))
        for i in range(150):
            out.write(np.full((270, 480, 3), 250 if i >= 100 else 20, np.uint8))
        out.release()
        (folder / "a.avi").rename(path)
        log = self.dir / "unsure.jsonl"
        write_text(log, json.dumps(note(NOON + 50)) + "\n" + json.dumps(note(NOON - 5000, view="rec:left")))
        done = moments.run(self.data, [folder], [log], "car1")
        self.assertEqual((2, 0), (done["new_pictures"], done["notes_without_video"]))
        left, front = read_lines(self.data / "crops.jsonl")
        self.assertEqual("car1-20260101-115950-005000-left", left["id"])
        self.assertEqual(("front", "15-40", "day", "plain"), tuple(front[k] for k in ("view", "speed_band", "light", "why")))
        for c, dark in ((left, True), (front, False)):
            picture = np.asarray(load_picture(self.data / "crops" / f"{c['id']}.jpg"))
            self.assertEqual((480, 1440, 3), picture.shape)
            self.assertEqual(dark, picture[240, 720].mean() < 60)
        self.assertAlmostEqual(0.5, sum(front["mark"][0::2]) / 2, delta=0.02)
        # Again: nothing twice. Regular pictures: a standing picture counts once.
        self.assertEqual(0, moments.run(self.data, [folder], [log], "car1")["new_pictures"])
        done = moments.run(self.data, [folder], [], "car1", each=2)
        self.assertEqual((8, 5), (done["new_pictures"], done["still_pictures_left_out"]))
        # For a purely regular sample, the still ones too: 5 moments of 4 views, and one view is there from the notes.
        done = moments.run(self.data, [folder], [], "car1", each=2, keep_still=True)
        self.assertEqual((19, 0), (done["new_pictures"], done["still_pictures_left_out"]))
        self.stops("Give --log", moments.run, self.data, [folder], [], "car1")


class SuggestTest(FolderTest):
    def evidence(self, **values):
        out = np.zeros(len(MODEL_CLASSES), np.float32)
        for k, v in values.items():
            out[MODEL_CLASSES.index(k)] = v
        return out

    def test_the_plain_word_when_torn(self):
        self.assertEqual("vehicle", suggest.word(self.evidence(car=0.35, truck=0.3)))
        self.assertEqual("car", suggest.word(self.evidence(car=0.6, truck=0.2)))
        self.assertEqual("animal", suggest.word(self.evidence(dog=0.2, cow=0.2, sheep=0.1)))
        self.assertEqual("motorcycle", suggest.word(self.evidence(motorcycle=0.3, bicycle=0.29)))

    def raw(self, size, boxes):
        from radar_train.detect import grid
        g = grid(size)
        raw = np.zeros((len(g), 85), np.float32)
        for n, (box, values) in enumerate(boxes):
            l, t, r, b = (v * s for v, s in zip(box, size * 2))
            x, y, s = g[n]
            raw[n, :5] = ((l + r) / 2 / s - x, (t + b) / 2 / s - y, np.log((r - l) / s), np.log((b - t) / s), 1)
            for c, v in values.items():
                raw[n, 5 + c] = v
        return raw

    def test_runs_are_put_together(self):
        whole, mirrored, tile = suggest.CUTS[0], suggest.CUTS[1], suggest.CUTS[3]
        torn = {2: 0.3, 7: 0.28}  # car and truck
        runs = [suggest.found(self.raw(whole[1], [((0.1, 0.2, 0.3, 0.8), torn), ((0.6, 0.4, 0.7, 0.6), {0: 0.4})]), whole[1], whole),
                suggest.found(self.raw(mirrored[1], [((0.7, 0.2, 0.9, 0.8), torn)]), mirrored[1], mirrored),
                # In the left half everything is twice as wide; what touches the cut is left out.
                suggest.found(self.raw(tile[1], [((0.2, 0.2, 0.6, 0.8), {2: 0.2, 7: 0.3}), ((0.8, 0.2, 1, 0.8), {0: 0.9})]),
                              tile[1], tile)]
        found = suggest.merge(runs, "front")
        self.assertEqual(1, len(found))  # The person was seen once, and not surely.
        self.assertEqual(("vehicle", 3), (found[0]["class"], found[0]["runs"]))
        np.testing.assert_allclose((0.1, 0.2, 0.3, 0.8), found[0]["box"], atol=1e-3)
        self.assertEqual({"car", "truck"}, set(found[0]["best"]))

    @unittest.skipIf(cv2 is None, "needs opencv-python")
    def test_a_suggestion_is_not_a_label(self):
        key = "car1-a-front"
        save_picture(Image.new("RGB", strip.LARGE, (90, 90, 90)), self.data / "crops" / f"{key}.jpg")
        write_lines(self.data / "crops.jsonl", [{"id": key, "session": "a", "view": "front", "light": "day",
                                                 "speed_band": "0-5", "cut": ["strip", "front"], "video": True}])
        done = suggest.run(self.data, jobs=1)
        self.assertEqual((1, {}), (done["new_pictures"], done["suggested_boxes"]))
        self.assertEqual(0, suggest.run(self.data, jobs=1)["new_pictures"])
        labels.start(self.data)
        self.assertEqual({}, labels.check(self.data)[1])
        self.assertTrue(suggest.read_suggested(self.data)[key]["suggested_only"])


class ProgressTest(FolderTest):
    def setUp(self):
        super().setUp()
        self.items = []
        for n in range(12):
            view = "front" if n % 2 else "rear"
            c = {"id": f"car1-d{n // 3}-{n:03d}-{view}", "session": f"car1-d{n // 3}", "view": view, "light": "day", "tag": None,
                 "speed_band": "0-5", "size": [1440, 480], "cut": ["strip", view], "video": True, "why": "regular"}
            self.items.append(c)
            (self.data / "crops").mkdir(exist_ok=True)
            (self.data / "crops" / f"{c['id']}.jpg").write_bytes(jpeg((1440, 480), n))
        write_lines(self.data / "crops.jsonl", self.items)

    def draw(self, chosen):
        for c in chosen:
            write_text(self.data / "labels" / f"{c['id']}.txt",
                       labels.format_boxes([("van", 0.1, 0.2, 0.2, 0.9), ("sign_warning", 0.5, 0.1, 0.6, 0.2)]))
        write_text(self.data / "labels" / "classes.txt", labels.class_text())
        write_text(self.data / "labels" / "checked.txt", "".join(c["id"] + "\n" for c in chosen))

    def test_count(self):
        write_lines(self.data / "suggested.jsonl", [
            {"id": self.items[n]["id"], "boxes": [{"class": "vehicle"}]} for n in (0, 11)])
        self.draw(self.items[:6])
        rows = {r["class"]: r for r in progress.count(self.data)["classes"]}
        self.assertEqual((6, 2, 0), tuple(rows["van"][k] for k in ("drawn", "drives", "only_suggested")))
        self.assertIn("trained as vehicle", rows["van"]["state"])
        self.assertEqual(6, rows["road_sign"]["drawn"])
        self.assertEqual(1, rows["vehicle"]["only_suggested"])  # The other picture is checked already.
        self.assertEqual("usable, more is better", progress.state("van", 150, 6))
        self.assertEqual("enough for a first try", progress.state("van", 700, 12))
        self.assertEqual("too rare", progress.state("person", 9, 1))

    def test_the_useful_ones_come_first(self):
        self.items[7]["why"], self.items[9]["why"] = "plain", "gone"
        write_lines(self.data / "crops.jsonl", self.items)
        write_lines(self.data / "suggested.jsonl", [{"id": self.items[4]["id"], "boxes": [{"class": "animal"}]}])
        self.draw(self.items[:1])
        done = progress.following(self.data, 4)
        self.assertEqual([self.items[n]["id"] for n in (9, 7, 4, 1)], (self.data / "next.txt").read_text().split())
        self.assertEqual((4, 7), (len(list((self.data / "next").iterdir())), done["left_after_these"]))

    def test_corners_show_what_radar_was_unsure_of(self):
        self.items[9].update(why="gone", mark=[0.25, 0.25, 0.75, 1.0])
        write_lines(self.data / "crops.jsonl", self.items)
        name = f"{self.items[9]['id']}.jpg"
        clean = (self.data / "crops" / name).read_bytes()
        progress.following(self.data, 2)
        shown = np.asarray(load_picture(self.data / "next" / name)).astype(int)
        plain = np.asarray(load_picture(self.data / "crops" / name)).astype(int)
        differs = np.abs(shown - plain).max(axis=2) > 100
        self.assertTrue(differs[119, 365] and differs[125, 359])
        self.assertLess(differs.mean(), 0.01)
        self.assertEqual(clean, (self.data / "crops" / name).read_bytes())

    def test_strips_go_to_the_data_set_in_the_size_of_the_app(self):
        self.draw(self.items)
        self.assertIn("number plate", labels.check(self.data)[3][0])
        privacy.run(self.data)
        split.run(self.data)
        self.stops("None of the 12", prepare.run, self.data, form="stretch")
        self.assertEqual(["van"], prepare.run(self.data)["too_rare_and_trained_as_the_plain_word"])
        notes = read_json(self.data / "coco" / "annotations" / "train.json")
        self.assertEqual((480, 160), (notes["images"][0]["width"], notes["images"][0]["height"]))
        names = {MODEL_CLASSES[a["category_id"] - 1] for a in notes["annotations"]}
        self.assertEqual({"vehicle", "road_sign"}, names)
        self.assertEqual([48, 32, 48, 112], notes["annotations"][0]["bbox"])
        file = next((self.data / "coco" / "train").iterdir())
        self.assertEqual((480, 160), load_picture(file).size)

    def test_cutting_screen_pictures_keeps_what_came_from_videos(self):
        (self.data / "raw" / "pictures").mkdir(parents=True)
        (self.data / "raw" / "pictures" / "p1.jpg").write_bytes(jpeg())
        write_lines(self.data / "raw" / "pictures.jsonl", [{"id": "p1", "session": "x", "speed_band": "0-5", "light": "day",
                                                            "front": "home"}])
        views = self.dir / "views.json"
        write_json(views, {"layouts": [{"screen": [320, 200], "regions": [{"name": "a", "view": "rear", "rect": [0, 0, 90, 90]}]}]})
        self.draw(self.items[:2])
        self.assertEqual(0, crop.run(self.data, views)["dropped_labels"])
        self.assertEqual(13, len(read_lines(self.data / "crops.jsonl")))
        self.assertEqual(13, len(list((self.data / "crops").iterdir())))


class LaneTest(FolderTest):
    def test_draw_with_the_keys(self):
        pen = lanes.Pen()
        for x, y in ((0.4, 0.5), (0.3, 0.8), (0.2, 1.2)):
            pen.click(x, y)
        self.assertIsNone(pen.key("2"))
        self.assertIsNone(pen.key(" "))
        pen.click(0.5, 0.5)
        pen.key("u")
        self.assertEqual("next", pen.key("n"))
        self.assertEqual([("solid", [(0.2, 1.0), (0.3, 0.8), (0.4, 0.5)])], pen.lines)  # near first
        self.assertEqual(pen.lines, lanes.parse(lanes.text_of(pen.lines), "x"))
        pen.key("u")
        self.assertEqual([], pen.lines)
        self.assertEqual("stop", pen.key("q"))

    def test_check(self):
        write_lines(self.data / "crops.jsonl", [{"id": "a"}])
        write_text(self.data / "lanes" / "a.txt", "edge .1 .9 .3 .5\ndashed .5 .9 .5 .5 .5 .4\n")
        self.assertEqual({"pictures": 1, "lines": {"edge": 1, "dashed": 1}}, lanes.check(self.data))
        for words, text in (("kind must be", "kerb 0 0 1 1"), ("two points", "edge 0 0 1"), ("two points", "edge 0 0 1 2"),
                            ("not a number", "edge a 0 1 1")):
            self.stops(words, lanes.parse, text, "x")
        write_text(self.data / "lanes" / "b.txt", "")
        self.stops("belongs to no picture", lanes.check, self.data)
