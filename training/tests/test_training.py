# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""The plan of the training, the changed pictures, and measuring with the classes of the app. No network is trained here."""
import importlib.util
import os
import random
import shutil
import tempfile
import unittest

import numpy as np

from radar_train import classes, measure, train, weights
from radar_train.common import REPO, full_speed, write_text

from .helper import FolderTest

TORCH = importlib.util.find_spec("torch") is not None
ROUND = classes.SETS["round"]


class PlanTest(FolderTest):
    def test_windows_does_not_slow_it_down(self):
        self.assertEqual(os.name == "nt", full_speed())

    def test_rare_things_come_more_often(self):
        car, cow = np.array([[4, 0, 0, 9, 9]], np.float32), np.array([[4, 0, 0, 9, 9], [9, 0, 0, 9, 9]], np.float32)
        often = train.repeats([car] * 398 + [cow] * 2 + [np.zeros((0, 5), np.float32)])
        self.assertEqual((1, 1), (often[0], often[-1]))
        self.assertAlmostEqual(train.MOST_OFTEN, often[398], 5)
        order = train.epoch_order([1, 2.5, 1], random.Random(1))
        self.assertIn(order.count(1), (2, 3))
        self.assertEqual((1, 1), (order.count(0), order.count(2)))

    def test_speed(self):
        self.assertEqual(0, train.speed(0, 0.1))
        self.assertAlmostEqual(1, train.speed(0.1, 0.1))
        self.assertAlmostEqual(train.SLOWEST, train.speed(1, 0.1))
        values = [train.speed(p / 100, 0.1) for p in range(10, 101)]
        self.assertEqual(sorted(values, reverse=True), values)


@unittest.skipUnless(TORCH, "torch is not installed")
class AugmentTest(FolderTest):
    def setUp(self):
        super().setUp()
        import torch
        from radar_train import augment
        self.torch, self.augment = torch, augment
        torch.manual_seed(3)

    def test_boxes_move_with_the_pictures(self):
        t = self.torch
        pictures, boxes = t.zeros(6, 3, 160, 480), []
        for i in range(6):
            pictures[i, :, 60:100, 200 + 10 * i:240 + 10 * i] = 255
            boxes.append(t.tensor([[3.0, 200 + 10 * i, 60, 240 + 10 * i, 100]]))
        zoom, right, down = t.tensor([1, .8, 1.25, 1, 1.1, 1]), t.tensor([0, 20, -20, 5, 0, 0.0]), t.tensor([0, 5, -5, 0, 9, 0.0])
        out, moved = self.augment.move(pictures, boxes, zoom, right, down, t.tensor([False, False, True, True, True, False]))
        for i in range(6):
            ys, xs = t.nonzero(out[i, 0] > 127, as_tuple=True)
            seen = [xs.min(), ys.min(), xs.max() + 1, ys.max() + 1]
            for a, b in zip(seen, moved[i][0, 1:].tolist()):
                self.assertAlmostEqual(float(a), b, delta=1.1)
        t.testing.assert_close(pictures[0], out[0], atol=0.01, rtol=0)

    def test_what_is_nearly_gone_is_not_learned(self):
        boxes = self.torch.tensor([[1.0, -80, 10, 20, 50], [2, -20, 10, 60, 50], [3, 10, 10, 12, 50]])
        self.assertEqual([[2, 0, 10, 60, 50]], self.augment.cut(boxes, (0, 0, 480, 160)).tolist())

    def test_light_and_mosaic_keep_the_form(self):
        t = self.torch
        pictures, boxes = t.full((4, 3, 160, 480), 128.0), [t.tensor([[0.0, 100, 40, 200, 120]])] * 4
        for strong, mosaics in ((True, 1.0), (True, 0.0), (False, 0.0)):
            out, moved = self.augment.change(pictures, boxes, strong, mosaics)
            self.assertEqual(pictures.shape, out.shape)
            self.assertTrue(0 <= float(out.min()) <= float(out.max()) <= 255)
            for b in moved:
                self.assertTrue(((b[:, 1:3] >= 0) & (b[:, 3:] <= t.tensor([480.0, 160.0]))).all())
        y = train.targets(t, [t.tensor([[2.0, 10, 20, 30, 60]]), t.zeros(0, 5)])
        self.assertEqual(([[2, 20, 40, 20, 40]], 0), (y[0].tolist(), float(y[1].sum())))


class MeasureTest(FolderTest):
    BIKE, MAN = ("motorcycle", 0.4, 0.4, 0.5, 0.8), ("person", 0.42, 0.2, 0.49, 0.7)

    def test_a_rider_is_one_thing(self):
        true = measure.things([self.BIKE, self.MAN, ("person", 0.8, 0.2, 0.85, 0.7), ("object", 0, 0.5, 0.1, 0.6)], "rear", [False] * 4)
        self.assertEqual(["rider", "person", "thing"], [t["group"] for t in true])
        self.assertEqual([0.4, 0.2, 0.5, 0.8], true[0]["boxes"][2])
        self.assertEqual([True, True, False], [t["asked"] for t in true])

    def test_judge(self):
        true = measure.things([self.BIKE, self.MAN, ("car", 0.6, 0.4, 0.8, 0.6)], "rear", [False] * 3)
        car = [0.6, 0.4, 0.8, 0.6]
        words, wrong = measure.judge(true, [("MOTORCYCLE", self.MAN[1:]), ("BUS", car), ("CAR", car), ("PERSON", car),
                                            ("CAR", [0, 0, 0.1, 0.1]), ("CAR", [0.9, 0, 1, 0.1])], [[0.9, 0, 1, 0.2]])
        self.assertEqual((["MOTORCYCLE", "BUS"], ["double", "other kind", "nothing"]), (words, wrong))
        self.assertEqual(["exact", "plain", "wrong", "plain"], [measure.says(*w) for w in (
            ("car", "CAR"), ("car", "VEHICLE"), ("three_wheeler", "BUS"), ("motorcycle", "VEHICLE_OR_CYCLE"))])

    def test_limits_and_choice(self):
        truth = {f"s{i}": {"view": "rear", "light": "night", "why": "regular", "session": "x", "boxes": [["person", 0.4, 0.2, 0.5, 0.8]]}
                 for i in range(20)}
        box, away = [0.4, 0.2, 0.5, 0.8], [0.7, 0.2, 0.8, 0.8]

        def model(seen, wrong, score=0.6):
            return {k: ([False], [("PERSON", score, 0.4, box)] * (i < seen) + [("CAR", 0.5, 0.4, away)] * (i < wrong))
                    for i, k in enumerate(truth)}
        models = {"today": model(8, 4), "better": model(16, 3), "wilder": model(20, 8), "blinder": model(4, 0), "good": model(12, 4)}
        new = {n: measure.count(truth, a, "new") for n, a in models.items()}
        self.assertEqual((0.4, 20), (measure.recall(new["today"], "person"), measure.wrong_rate(new["today"])))
        self.assertEqual(0, measure.recall(measure.count(truth, model(9, 0, 0.42), "clear"), "person"))
        self.assertEqual(0.45, measure.recall(measure.count(truth, model(9, 0, 0.3), "held"), "person"))
        same = {n: measure.same_wrong(truth, a, 20) for n, a in models.items()}
        self.assertAlmostEqual(0.11, same["wilder"][0])
        self.assertEqual(1, measure.recall(same["wilder"][1], "person"))
        chosen = measure.choose(list(models), new, same)
        self.assertEqual(("better", {"wilder", "blinder"}), (chosen["best"], set(chosen["not_taken"])))
        lots = {n: measure.chance(truth, models["today"], models[n]) for n in ("better", "good")}
        self.assertTrue(0 < lots["better"]["mean"][0] < 40 < lots["better"]["mean"][1] <= 100)
        self.assertEqual([0, 0], lots["good"]["wrong boxes"])
        lit = {n: measure.count(truth, model(*a), "new") for n, a in (("today", (8, 4)), ("same", (8, 4)), ("wilder", (9, 5)))}
        self.assertEqual({"wilder": "more wrong boxes: night"}, measure.choose(["today", "same", "wilder"], lit, {"same": same["good"]})["not_taken"])
        cars = {k: {**t, "boxes": [["car", 0.4, 0.2, 0.5, 0.8]]} for k, t in truth.items()}
        seen = {n: {k: ([], [("CAR", 0.6, 0.4, box)] * (i < s)) for i, k in enumerate(cars)} for n, s in (("today", 8), ("new", 12))}
        counts = {n: measure.count(cars, a, "new") for n, a in seen.items()}
        self.assertEqual("new", measure.choose(["today", "new"], counts, {"new": same["good"]}, {"new": {"vehicle": [1, 30]}})["best"])
        self.assertEqual({"new": "not surely more: vehicle"},
                         measure.choose(["today", "new"], counts, {"new": same["good"]}, {"new": {"vehicle": [-1, 30]}})["not_taken"])
        self.assertEqual([("car1-20260101-120000", 2), "p1"], [measure._block(k) for k in ("car1-20260101-120000-179000-rear", "p1")])
        self.assertIn("| person | 40 % of 20 |", measure.report(list(models), {k: new for k in measure.LIMITS}, same))

    def test_the_test_part_is_measured_once(self):
        self.stops("one single measurement", measure.run, self.data, self.dir / "runs", REPO, [], ("val", "test"))
        write_text(self.dir / "runs" / "final" / "tested.json", "{}")
        self.stops("measured already", measure.run, self.data, self.dir / "runs", REPO, [], ("day_test",), True)

    def test_calibrate(self):
        # Fewer wrong boxes the less sure it is made: the highest change that is allowed is taken.
        self.assertAlmostEqual(0.5, measure.least(lambda by: 20 + 10 * by, 25), delta=0.03)
        self.assertLessEqual(measure.least(lambda by: 20 + 10 * by, 25), 0.5)
        self.assertEqual(2, measure.least(lambda by: 0, 25))
        self.stops("too many wrong boxes", measure.least, lambda by: 90, 25)
        raw = np.array([[0, 0, 0, 0, 0.5, 0.9]], np.float32)
        self.assertAlmostEqual(1 / (1 + np.e), measure.moved(raw, -1)[0, 4], 5)
        self.assertEqual(0.5, raw[0, 4])
        state = weights.surer({"head.obj_preds.0.bias": np.zeros(1, np.float32), "head.cls_preds.0.bias": np.zeros(1, np.float32)}, -1)
        self.assertEqual([-1, 0], [float(v[0]) for v in state.values()])

    @unittest.skipUnless(shutil.which("javac"), "no JDK")
    def test_the_classes_of_the_app_answer(self):
        from PIL import Image

        from radar_train.common import save_picture
        labels = self.dir / "labels.txt"
        write_text(labels, "\n".join(ROUND))
        save_picture(Image.new("RGB", (480, 160)), self.dir / "a.jpg")
        # One person in cell 10, 10 of the first grid: middle 84, 84, and 16 x 48 points; and an object high above the road.
        raw = np.zeros((1575, 5 + len(ROUND)), np.float32)
        raw[10 * 60 + 10] = [0.5, 0.5, np.log(2), np.log(6), 0.9, 0.8] + [0] * 10
        raw[3 * 60 + 40] = [0.5, 0.5, np.log(4), np.log(4), 0.9] + [0] * 10 + [0.9]
        truth = {"a": {"view": "front", "boxes": [["object", 0.4, 0.5, 0.6, 0.99], ["object", 0.4, 0.1, 0.6, 0.2]]}}
        with tempfile.TemporaryDirectory() as folder:
            measure.compile_java(REPO, folder)
            (near, found), = measure.ask_app(folder, lambda x: raw, labels, truth, self.dir, (480, 160)).values()
        self.assertEqual([True, False], near)
        (kind, score, needed, box), = found
        self.assertEqual(("PERSON", 0.4), (kind, needed))
        self.assertAlmostEqual(0.72, score, 3)
        np.testing.assert_allclose([76 / 480, 60 / 160, 92 / 480, 108 / 160], box, atol=1e-3)
