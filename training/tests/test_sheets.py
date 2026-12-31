# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""The large model's answers, the joining, the sheets and the corrections. All pictures and answers are made up."""
import os
import shutil
import tempfile
import unittest
from unittest import mock

import numpy as np

from radar_train import apply, join, labels, names, prepare, sheets, split, strip, teacher
from radar_train.classes import COCO80, LETTERS, MODEL_CLASSES, ROUND_CLASSES
from radar_train.common import read_json, read_lines, read_text, write_bytes, write_json, write_lines, write_text

from .helper import FolderTest, jpeg

WHOLE = teacher.CUTS[0]


def answer(*things):
    """@param things (COCO name, score, box) @return what the large model gives for one cut"""
    scores, boxes = np.zeros((300, 80), np.float32), np.tile(np.float32([0, 0, 0.001, 0.001]), (300, 1))
    for n, (name, score, box) in enumerate(things):
        scores[n, COCO80[name] if isinstance(name, str) else name] = score
        boxes[n] = box
    return scores, boxes, np.arange(300, dtype=np.float16)[:, None].repeat(4, 1)


def run_of(*things):
    return teacher.found(*answer(*things), WHOLE)


def suggested(name, box, score=0.8):
    from radar_train.classes import GROUPS
    return {"class": name, "kind": GROUPS[name], "score": score, "runs": 2, "box": list(box)}


class TeacherTest(FolderTest):
    def test_a_cut_is_put_back_in_its_place(self):
        cut = ((0.5, 1), (960, 704), True)
        got = teacher.found(*answer(("car", 0.9, (0.1, 0.2, 0.3, 0.6)), ("car", 0.9, (0.995, 0.2, 1, 0.6))), cut)
        self.assertEqual(1, len(got))  # The other one was divided by the edge: mirrored, 0.995 is at the left.
        np.testing.assert_allclose((0.85, 0.2, 0.95, 0.6), got[0][0], atol=1e-6)
        self.assertEqual("vehicle", got[0][1])

    def test_cuts_overlap_and_cover_everything(self):
        cuts = [c[0] for c in teacher.CUTS if c[0] != (0, 1)]
        self.assertEqual((0, 1), (cuts[0][0], cuts[-1][1]))
        for a, b in zip(cuts, cuts[1:]):
            self.assertLess(b[0], a[1] - 0.1)
        self.assertTrue(all(w % 32 == 0 and h % 32 == 0 for _, (w, h), _ in teacher.CUTS))

    def test_answers_are_kept(self):
        runs = [run_of(("car", 0.9, (0.1, 0.2, 0.3, 0.6)), ("person", 0.5, (0.5, 0.2, 0.55, 0.6))), []]
        teacher.save_runs(self.dir / "a.npz", runs)
        back = teacher.load_runs(self.dir / "a.npz")
        self.assertEqual([2, 0], [len(r) for r in back])
        self.assertEqual("vehicle", back[0][0][1])
        self.assertEqual(4, len(back[0][0][4]))
        teacher.save_runs(self.dir / "b.npz", [[], []])
        self.assertEqual([[], []], teacher.load_runs(self.dir / "b.npz"))

    def test_a_folder_without_the_source_stops(self):
        try:
            import torch  # noqa: F401
        except ImportError:
            self.skipTest("needs torch")
        self.stops("is not the source", teacher.load, self.dir, "x.pth")


class JoinTest(unittest.TestCase):
    BOX = (0.3, 0.4, 0.45, 0.7)

    def join(self, things, app=(), **more):
        return join.join([run_of(*things)] * 2, list(app), "front", **more)

    def test_both_agree(self):
        shown, _ = self.join([("car", 0.9, self.BOX)], [suggested("car", self.BOX)])
        self.assertEqual([("car", "both")], [(s["class"], s["from"]) for s in shown])
        self.assertIn("van", shown[0]["maybe"])

    def test_the_plain_word_when_they_disagree(self):
        self.assertEqual("vehicle", self.join([("car", 0.9, self.BOX)], [suggested("truck", self.BOX)])[0][0]["class"])
        self.assertEqual("car", self.join([("car", 0.9, self.BOX)], [suggested("vehicle", self.BOX)])[0][0]["class"])

    def test_names_that_make_no_sense_here(self):
        self.assertEqual("vehicle", self.join([("train", 1.0, self.BOX)])[0][0]["class"])
        self.assertEqual("animal", self.join([("elephant", 0.9, self.BOX)])[0][0]["class"])
        self.assertEqual("object", self.join([(10, 0.9, self.BOX)])[0][0]["class"])  # Fire hydrant.
        self.assertEqual([], self.join([("traffic_light", 0.9, self.BOX)])[0])
        self.assertLessEqual({c for c in ROUND_CLASSES if c != "unclear"}, set(MODEL_CLASSES))

    def test_car_and_motorcycle_at_once_is_one_vehicle(self):
        shown, _ = self.join([("car", 0.5, self.BOX), ("motorcycle", 0.6, self.BOX)])
        self.assertEqual(["vehicle"], [s["class"] for s in shown])
        self.assertIn("three_wheeler", shown[0]["maybe"])

    def test_rider_and_motorcycle_stay_two(self):
        shown, _ = self.join([("person", 0.9, (0.3, 0.3, 0.35, 0.6)), ("motorcycle", 0.8, (0.29, 0.45, 0.36, 0.75))])
        self.assertEqual({"person", "motorcycle"}, {s["class"] for s in shown})
        # So near that both fill the same place, and somebody sits behind the rider.
        near = [("person", 0.9, (0.1, 0.05, 0.7, 0.98)), ("person", 0.8, (0.1, 0.02, 0.36, 0.98)), ("motorcycle", 0.8, (0.12, 0.17, 0.73, 0.98))]
        self.assertEqual(["motorcycle", "person", "person"], sorted(s["class"] for s in self.join(near)[0]))

    def test_people_inside_are_left_out_but_not_those_in_front(self):
        bus = ("bus", 0.9, (0.3, 0.2, 0.6, 0.8))
        shown, kept = self.join([bus, ("person", 0.9, (0.4, 0.3, 0.44, 0.45))])
        self.assertEqual((["bus"], ["person"]), ([s["class"] for s in shown], [s["class"] for s in kept]))
        self.assertEqual(2, len(self.join([bus, ("person", 0.9, (0.4, 0.4, 0.45, 0.79))])[0]))

    def test_unsure_and_tiny_things(self):
        shown, kept = self.join([("car", 0.2, self.BOX), ("car", 0.9, (0.8, 0.5, 0.805, 0.52))])
        self.assertEqual(([], 1), (shown, len(kept)))

    def test_only_a_sure_answer_of_the_app_alone_counts(self):
        self.assertEqual([], self.join([], [suggested("car", self.BOX, 0.5)])[0])
        self.assertEqual("app", self.join([], [suggested("car", self.BOX, 0.9)])[0][0]["from"])

    def test_the_own_car_is_found_by_its_place(self):
        rng = np.random.default_rng(1)
        own = np.array([0.0, 0.66, 0.08, 1.0])
        boxes = [own + rng.normal(0, 0.004, 4) for _ in range(60)] + [rng.uniform(0, 0.5, 4) + [0, 0, 0.5, 0.5] for _ in range(60)]
        places = join.own_places(boxes, 100)
        self.assertEqual(1, len(places))
        np.testing.assert_allclose(own, places[0], atol=0.01)
        self.assertEqual([], self.join([("car", 0.9, own)], places=places)[0])
        self.assertEqual([], join.own_places([], 100))

    def test_one_box_for_one_thing(self):
        """The large model often gives a part of a thing, or two neighbours together, a box of its own."""
        part = ("car", 0.6, (0.3, 0.42, 0.4, 0.68))
        self.assertEqual(1, len(self.join([("car", 0.9, self.BOX), part])[0]))
        pots = [(58, 0.9, (0.6, 0.3, 0.8, 0.8)), (58, 0.8, (0.62, 0.35, 0.66, 0.5))]  # COCO number of a flower pot.
        self.assertEqual(1, len(self.join(pots)[0]))
        self.assertEqual(["car"], [s["class"] for s in self.join([("car", 0.9, self.BOX), ("dog", 0.8, (0.32, 0.45, 0.4, 0.65))])[0]])
        self.assertEqual([], self.join([(10, 0.9, (0.01, 0.1, 0.99, 0.9))])[0])  # The whole strip is no thing.

    def test_a_three_wheeler_in_front_of_a_bus(self):
        bus, front = ("bus", 0.9, (0.1, 0.2, 0.4, 0.6)), ("car", 0.7, (0.2, 0.3, 0.35, 0.6))
        with mock.patch("radar_train.names.describe", lambda _, box: box):
            def guess(box):
                return {"nothing": 0, **({"bus": 1.0} if box[0] < 0.15 else {"three_wheeler": 0.9, "bus": 0.1})}
            self.assertEqual(["bus", "three_wheeler"], [s["class"] for s in self.join([bus, front], guess=guess)[0]])
            self.assertEqual(["bus"], [s["class"] for s in self.join([bus, front], guess=lambda _: {"nothing": 0, "bus": 1.0})[0]])

    def test_a_big_motorcycle_is_no_vehicle(self):
        both = [("motorcycle", 0.8, self.BOX), ("car", 0.7, self.BOX)]
        torn = self.join(both, guess=lambda _: {"nothing": 0.1, "three_wheeler": 0.4, "car": 0.5})[0]
        self.assertEqual(["motorcycle"], [s["class"] for s in torn])
        sure = self.join(both, guess=lambda _: {"nothing": 0, "three_wheeler": 0.95, "car": 0.05})[0]
        self.assertEqual(["three_wheeler"], [s["class"] for s in sure])
        cycle = self.join(both[1:], guess=lambda _: {"nothing": 0, "cycle": 0.9, "car": 0.1})[0]
        self.assertEqual(["motorcycle"], [s["class"] for s in cycle])

    def test_what_is_not_shown_hides_nothing(self):
        def guess(d):
            return {"nothing": 0.95, "car": 0.05} if d[1] else {"nothing": 0, "car": 1.0}
        big, small = ("car", 0.9, (0.3, 0.3, 0.5, 0.7)), ("car", 0.7, (0.3, 0.35, 0.42, 0.7))
        with mock.patch("radar_train.names.describe", lambda _, box: (box, box[2] > 0.45)):
            shown, _ = self.join([big, small], guess=guess)
        self.assertEqual([0.42], [s["box"][2] for s in shown])

    def test_a_learned_name(self):
        def guess(_):
            return {"van": 0.9, "car": 0.1}
        self.assertEqual("van", self.join([("car", 0.9, self.BOX)], guess=guess)[0][0]["class"])
        likely = self.join([("car", 0.9, self.BOX)], guess=lambda _: {"car": 0.6, "van": 0.4})[0][0]
        self.assertEqual(("car", ["van"]), (likely["class"], likely["maybe"]))
        torn = self.join([("car", 0.9, self.BOX)], guess=lambda _: {"van": 0.5, "car": 0.4, "bus": 0.1})[0][0]
        self.assertEqual(("vehicle", ["van", "car"]), (torn["class"], torn["maybe"]))
        shown, kept = self.join([("car", 0.9, self.BOX)], guess=lambda _: {"nothing": 0.9, "car": 0.1})
        self.assertEqual(([], 1), (shown, len(kept)))
        half = self.join([("car", 0.9, self.BOX)], guess=lambda _: {"nothing": 0.5, "car": 0.45, "van": 0.05})[0][0]
        self.assertEqual("car", half["class"])


class NamesTest(FolderTest):
    def test_learns_and_checks(self):
        rng = np.random.default_rng(1)
        words = ["car", "van", "three_wheeler"] * 40
        middle = {"car": 0, "van": 3, "three_wheeler": -3}
        x = [rng.normal(middle[w], 1, 6) for w in words]
        model = names.fit(x, words)
        self.assertEqual("van", max((g := names.guess(model, [np.full(6, 3.0)])[0]), key=g.get))
        self.assertAlmostEqual(1, sum(g.values()))
        out = names.check(x, words, [str(n // 6) for n in range(120)])
        self.assertEqual(40, out["van"][0])
        self.assertGreater(out["van"][1], 36)
        self.stops("Too few", names.fit, x[:9], words[:9])


class SheetTest(FolderTest):
    KEYS = [f"p-{n:02d}-front" for n in range(8)]

    ready = None

    def setUp(self):
        super().setUp()
        if self.ready:  # Drawing the sheets takes the time; once is enough.
            shutil.copytree(self.ready[0].name, self.data, dirs_exist_ok=True)
            self.made = self.ready[1]
            return
        self.make()
        folder = tempfile.TemporaryDirectory()
        type(self).addClassCleanup(folder.cleanup)
        shutil.copytree(self.data, folder.name, dirs_exist_ok=True)
        type(self).ready = folder, self.made

    def make(self):
        for n, k in enumerate(self.KEYS):
            write_bytes(self.data / "crops" / f"{k}.jpg", jpeg(strip.LARGE, seed=n))
        write_lines(self.data / "crops.jsonl", [
            {"id": k, "source": "v", "view": "front", "size": list(strip.LARGE), "cut": ["strip", "front"], "light": "day",
             "session": "p-a" if n < 6 else "p-b", "speed_band": "unknown", "tag": None, "why": "regular"} for n, k in enumerate(self.KEYS)])
        write_json(self.data / "split.json", {"written": "before", "sessions": {"p-a": "test", "p-b": "train"}})
        boxes = [{"class": "car", "box": [0.1, 0.4, 0.2, 0.6], "maybe": ["van"], "score": 0.9, "from": "both"},
                 {"class": "person", "box": [0.5, 0.4, 0.53, 0.7], "score": 0.8, "from": "large"}]
        kept = [{"class": "truck", "box": [0.7, 0.3, 0.9, 0.8], "score": 0.2, "from": "large"}]
        write_lines(self.data / "joined.jsonl", [{"id": k, "boxes": boxes, "kept": kept} for k in self.KEYS])
        self.made = sheets.run(self.data)

    def correct(self, number=0, name=None, **more):
        strips = {str(n): "ok" for n in range(1, 7 if number == 0 else 3)}
        value = {"sheet": number, "checker": "tester", "strips": {**strips, **more.pop("strips", {})}, **more}
        write_json(self.data / "corrections" / (name or f"sheet-{number:04d}.json"), value)

    def test_sheets(self):
        self.assertEqual({"sheets": 2, "new_sheets": 2, "strips": 8}, self.made)
        first = read_json(self.data / "sheets" / "sheet-0000.json")
        self.assertEqual({"test"}, {s["part"] for s in first["strips"]})
        self.assertEqual([1, 2], [b["number"] for b in first["strips"][0]["boxes"]])
        self.assertTrue((self.data / "sheets" / "sheet-0001-plain.jpg").exists())
        self.assertLessEqual(max(sheets.SHEET), 1568)  # So that nothing is made smaller for the one who looks.
        self.assertEqual(0, sheets.run(self.data)["new_sheets"])
        self.stops("There are sheets already", join.run, self.data)

    def test_labels_do_not_hide_each_other(self):
        boxes = [[100 + 14 * n, 100, 112 + 14 * n, 125] for n in range(12)] + [[10, 60, 400, 240]]
        spots = sheets.place_labels(boxes, [(34, 13)] * len(boxes))
        self.assertEqual(0, np.triu(sheets.crossing(spots, spots), 1).sum())
        self.assertEqual(0, sheets.crossing(spots, boxes[:12]).sum())
        self.assertTrue(all(0 <= s[0] and s[2] <= sheets.STRIP[0] and 0 <= s[1] and s[3] <= sheets.STRIP[1] for s in spots))

    def test_a_label_does_not_stand_at_a_strange_box(self):
        small, big = (90, 125, 98, 140), (40, 100, 74, 165)
        spots = sheets.place_labels([small, big], [(60, 13), (60, 13)])
        far = sheets.apart(spots, [small, big])
        self.assertLessEqual(far[0, 0], far[0, 1])
        self.assertLessEqual(far[1, 1], far[1, 0])

    def test_letters_are_clear(self):
        self.assertEqual(len(ROUND_CLASSES), len(set(LETTERS.values())))

    def test_corrections_become_labels(self):
        self.correct(strips={
            "2": "drop",
            "3": [["delete", 2], ["rename", 1, "3W"], ["move", 1, [0.11, 0.4, 0.21, 0.62]], ["add", "bus", [0.71, 0.32, 0.9, 0.8]]],
            "4": [["add", "bus", [0.71, 0.32, 0.9, 0.8], "exact"]]})
        out = apply.run(self.data, show=True)
        self.assertEqual((6, 1, {"delete": 1, "rename": 1, "move": 1, "add": 2}), (out["strips"], out["dropped"], out["changes"]))
        strips = read_json(self.data / "sheets" / "sheet-0000.json")["strips"]
        _, found, faults, _ = labels.check(self.data)
        self.assertEqual(([], 5), (faults, len(found)))
        self.assertNotIn(strips[1]["id"], found)
        third = found[strips[2]["id"]]
        self.assertEqual(["three_wheeler", "bus"], [b[0] for b in third])
        np.testing.assert_allclose((0.11, 0.4, 0.21, 0.62), third[0][1:], atol=1e-5)
        np.testing.assert_allclose((0.7, 0.3, 0.9, 0.8), third[1][1:], atol=1e-5)  # The edges of the large model.
        np.testing.assert_allclose((0.71, 0.32, 0.9, 0.8), found[strips[3]["id"]][2][1:], atol=1e-5)
        by = {b["id"]: b for b in read_lines(self.data / "labels" / "checked_by.jsonl")}
        self.assertEqual(("tester", "dropped"), (by[strips[1]["id"]]["by"], by[strips[1]["id"]]["result"]))
        self.assertIn("machine", by[strips[0]["id"]]["way"])
        self.assertTrue((self.data / "corrected" / "sheet-0000.jpg").exists())
        # A second time with other corrections: the dropped one comes back, nothing is doubled.
        self.correct()
        self.assertEqual(0, apply.run(self.data)["dropped"])
        self.assertEqual(6, len(read_text(self.data / "labels" / "checked.txt").split()))

    def test_a_label_changed_by_hand_is_not_lost(self):
        self.correct()
        apply.run(self.data)
        write_text(self.data / "labels" / f"{read_json(self.data / 'sheets' / 'sheet-0000.json')['strips'][0]['id']}.txt", "")
        self.stops("changed by hand", apply.run, self.data)

    def test_mistakes_in_the_corrections(self):
        for words, change in (
                ("has no box 7", ["delete", 7]), ("has no box", ["delete", "2"]), ("begin with one of", ["remove", 1]),
                ("no class", ["rename", 1, "lorry"]), ("is car already", ["rename", 1, "car"]), ("needs 2 values", ["rename", 1]),
                ("far from box", ["move", 1, [0.6, 0.4, 0.7, 0.6]]), ("order left, top", ["add", "car", [0.4, 0.4, 0.3, 0.6]]),
                ("from 0 to 1", ["add", "car", [30, 40, 50, 60]]), ("a box is [left", ["add", "car", [0.1, 0.2, 0.3]]),
                ("at this place already", ["add", "van", [0.1, 0.4, 0.2, 0.6]])):
            self.correct(strips={"3": [change]})
            with self.subTest(words):
                sheet = read_json(self.data / "sheets" / "sheet-0000.json")
                self.stops(words, apply.one_sheet, sheet, read_json(self.data / "corrections" / "sheet-0000.json"), "x")
                self.stops("1 faults", apply.run, self.data, only=[0])
        for change in ([["delete", 1], ["rename", 1, "van"]], [["rename", 1, "van"], ["delete", 1]], [["delete", 1], ["delete", 1]]):
            self.correct(strips={"3": change})
            self.stops("changed twice", apply.one_sheet, sheet, read_json(self.data / "corrections" / "sheet-0000.json"), "x")
        self.assertFalse((self.data / "labels").exists())

    def test_the_form_of_the_file(self):
        sheet = read_json(self.data / "sheets" / "sheet-0000.json")
        good = {"sheet": 0, "checker": "a", "strips": {str(n): "ok" for n in range(1, 7)}}
        apply.one_sheet(sheet, good, "x")
        for words, bad in (("exactly", {**good, "note": 1}), ("number of the sheet", {**good, "sheet": 1}),
                           ("short name", {**good, "checker": "A B"}), ("each of the strips", {**good, "strips": {"1": "ok"}}),
                           ('write "ok"', {**good, "strips": {**good["strips"], "2": []}})):
            with self.subTest(words):
                self.stops(words, apply.one_sheet, sheet, bad, "x")
        path = self.data / "corrections" / "sheet-0000.json"
        write_text(path, '{"sheet": 0, "checker": "a", "strips": {"1": "ok", "1": "drop"}}')
        self.stops("twice", apply.read_correction, path)
        self.correct(name="sheet-0000.json")
        self.correct(name="sheet-9.json")
        self.assertEqual(1, apply.run(self.data)["sheets_with_faults"])  # The good one is written all the same.

    def test_a_file_that_another_program_holds_is_written_a_moment_later(self):
        path, real, calls = self.data / "held.txt", os.replace, []

        def held(a, b):
            calls.append(a)
            if len(calls) < 3:
                raise PermissionError("held")
            real(a, b)
        with mock.patch("radar_train.common.os.replace", held), mock.patch("radar_train.common.time.sleep"):
            write_text(path, "new")
        self.assertEqual(("new", 3), (read_text(path), len(calls)))
        with mock.patch("radar_train.common.os.replace", side_effect=PermissionError), mock.patch("radar_train.common.time.sleep"):
            self.assertRaises(PermissionError, write_text, path, "other")

    def test_the_late_part_stays_apart(self):
        plan = split.make({f"s{n}": {"pictures": 1} for n in range(4)}, {"s0": split.LATE})
        self.assertEqual(split.LATE, plan["s0"])
        self.assertEqual({"train", "val", "test"}, set(plan.values()) - {split.LATE})
        self.assertEqual({"a": split.LATE}, split.check_plan({"sessions": {"a": split.LATE}}))
        self.assertIn("strip", prepare.FORMS)


if __name__ == "__main__":
    unittest.main()
