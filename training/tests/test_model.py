# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Boxes, report, start weights, packaging and the command line."""
import contextlib
import io
import pickle
import re
import shutil
import types
from pathlib import Path

import numpy as np
from PIL import Image

from radar_train import __main__ as program
from radar_train import card, classes, detect, export, report, weights
from radar_train.common import REPO, Problem, data_dir, read_json, read_lines, save_picture, sha256, write_json, write_lines, write_text

from .helper import FolderTest


N = len(classes.MODEL_CLASSES)


class ClassTest(FolderTest):
    def test_names_and_groups_are_those_of_the_app(self):
        java = (REPO / "radar-core/src/main/java/com/hadesvault/radar/core/detect/Kind.java").read_text("utf-8")
        kinds, sizes = {}, {}
        for m in re.finditer(r'^    [A-Z_]+\("([a-z ]+)", Group\.(\w+), ([\d.]+)f', java, re.M):
            name = m[1].replace(" ", "_")  # VEHICLE_OR_CYCLE is the same word as VEHICLE, and no class of its own.
            kinds[name], sizes[name] = m[2].lower(), float(m[3])
        self.assertEqual(set(classes.MODEL_CLASSES), set(kinds))
        self.assertEqual({c: classes.GROUPS[c] for c in classes.MODEL_CLASSES}, kinds)
        self.assertEqual({c: classes.SIZE_FACTORS.get(c, 1) for c in classes.MODEL_CLASSES}, sizes)
        plain = {m[1].lower(): m[2].lower() for m in re.finditer(r"case (\w+): return (\w+);", java)}
        for group, word in classes.PLAIN.items():
            if group != "thing":  # The default of Kind.plain.
                self.assertEqual(word, plain[group])
        limits = (REPO / "radar-core/src/main/java/com/hadesvault/radar/core/feature/Thresholds.java").read_text("utf-8")
        self.assertEqual(report.NEAR, float(re.search(r"float MEDIUM = ([\d.]+)f", limits)[1]))

    def test_every_label_has_a_meaning(self):
        self.assertEqual(len(set(classes.LABEL_CLASSES)), len(classes.LABEL_CLASSES))
        for c in classes.LABEL_CLASSES:
            if c not in ("face", "plate", "unclear"):
                self.assertIn(classes.model_class(c), classes.MODEL_CLASSES)
            else:
                self.assertIsNone(classes.model_class(c))
        self.assertEqual(set(classes.MODEL_CLASSES), set(classes.ENOUGH))
        for c in classes.MODEL_CLASSES:
            self.assertIn(classes.plain(c), classes.MODEL_CLASSES)
            self.assertEqual(classes.GROUPS[c], classes.GROUPS[classes.plain(c)])

    def test_a_rare_class_gets_the_plain_word(self):
        many = dict.fromkeys(classes.MODEL_CLASSES, 1000)
        self.assertEqual(set(), classes.too_rare(many, many))
        rare = classes.too_rare({**many, "van": 99}, {**many, "cow": 4})
        self.assertEqual({"van", "cow"}, rare)
        # A person or a cycle has no plain word, and a plain word has no plainer one.
        self.assertEqual(set(), classes.too_rare({}, {}) & {"person", "bicycle", "motorcycle", "vehicle", "object"})


class DetectTest(FolderTest):
    def raw(self, size, boxes, n_classes):
        """Writes boxes (left, top, right, bottom, class, score) in pixels the way the YOLOX head does."""
        g = detect.grid(size)
        out = np.zeros((len(g), 5 + n_classes), np.float32)
        for l, t, r, b, c, score in boxes:
            x, y, s = (l + r) / 2, (t + b) / 2, 16
            line = np.flatnonzero((g[:, 2] == s) & (g[:, 0] == int(x / s)) & (g[:, 1] == int(y / s)))[0]
            out[line, :4] = x / s - g[line, 0], y / s - g[line, 1], np.log((r - l) / s), np.log((b - t) / s)
            out[line, 4], out[line, 5 + c] = 1, score
        return out

    def test_grid(self):
        g = detect.grid(416)
        self.assertEqual(3549, len(g))
        self.assertEqual([1, 0, 8], g[1].tolist())
        self.assertEqual([12, 12, 32], g[-1].tolist())

    def test_decode_and_select(self):
        car, truck = (classes.MODEL_CLASSES.index(c) for c in ("car", "truck"))
        raw = self.raw(416, [(104, 208, 208, 416, car, 0.9), (120, 208, 216, 416, truck, 0.7), (10, 10, 60, 60, 0, 0.2)], N)
        found = detect.select(*detect.decode(raw, 416), dict(enumerate(classes.MODEL_CLASSES)), 0.05)
        # The truck is the same object as the car.
        self.assertEqual(["car", "person"], [f["class"] for f in found])
        np.testing.assert_allclose([0.25, 0.5, 0.5, 1.0], found[0]["box"], atol=1e-4)
        self.assertEqual(1, len(detect.select(*detect.decode(raw, 416), dict(enumerate(classes.MODEL_CLASSES)), 0.5)))

    def test_bad_output_is_refused(self):
        good = self.raw(416, [], N)
        self.stops("shape", detect.decode, good[:-1], 416)
        good[5, 1] = np.nan
        self.stops("not numbers", detect.decode, good, 416)

    def test_input(self):
        image = Image.new("RGB", (200, 100), (10, 20, 30))
        x, filled = detect.to_input(image, 416, keep_shape=True)
        self.assertEqual(((3, 416, 416), (1.0, 0.5)), (x.shape, filled))
        self.assertEqual([30, 20, 10], x[:, 0, 0].tolist())  # blue first
        self.assertEqual([114] * 3, x[:, 300, 0].tolist())
        x, filled = detect.to_input(image, 416, keep_shape=False)
        self.assertEqual((1.0, 1.0), filled)
        self.assertEqual([30, 20, 10], x[:, 415, 415].tolist())

    def test_padding_is_taken_out_of_the_box(self):
        raw = self.raw(416, [(0, 0, 208, 208, 0, 0.9)], 80)
        found = detect.select(*detect.decode(raw, 416, (1.0, 0.5)), detect.COCO_NAMES, 0.5)
        np.testing.assert_allclose([0, 0, 0.5, 1.0], found[0]["box"], atol=1e-4)

    def test_a_wide_input(self):
        self.assertEqual(1575, len(detect.grid((480, 160))))
        raw = np.zeros((1575, 5 + N), np.float32)
        raw[60 * 5 + 30, :6] = 0.5, 0.5, np.log(48 / 8), np.log(32 / 8), 1, 0.9  # middle at 244, 44
        boxes, scores, _ = detect.decode(raw, (480, 160))
        best = scores.argmax()
        np.testing.assert_allclose([220 / 480, 28 / 160, 268 / 480, 60 / 160], boxes[best], atol=1e-4)
        x, _ = detect.to_input(Image.new("RGB", (1440, 480)), (480, 160), keep_shape=False)
        self.assertEqual((3, 160, 480), x.shape)

    def test_coco_numbers(self):
        self.assertEqual("person", detect.COCO_NAMES[0])
        self.assertNotIn(4, detect.COCO_NAMES)  # airplane
        self.assertEqual(("animal", "object"), (detect.COCO_NAMES[21], detect.COCO_NAMES[10]))  # bear, fire hydrant

    def test_predict_and_report(self):
        folder = self.data / "coco"
        truth = [{"id": "a", "session": "s1", "view": "rear", "light": "night", "speed_band": "0-5",
                  "boxes": [["person", 0.25, 0.25, 0.5, 0.75], ["car", 0.6, 0.1, 0.9, 0.3]]}]
        write_lines(folder / "test.jsonl", truth)
        save_picture(Image.new("RGB", (416, 416)), folder / "test" / "a.jpg")
        raw = self.raw(416, [(104, 104, 208, 312, 0, 0.8), (300, 300, 400, 400, classes.MODEL_CLASSES.index("dog"), 0.6)], N)

        class Fixed:
            size = 416

            def __call__(self, chw):
                return raw

        self.assertEqual(2, detect.predict(self.data, Fixed(), "p-b")["boxes"])
        done = report.run(self.data, self.dir / "runs")
        self.assertEqual((2, 1, 1), (done["objects"], done["missed"], done["false_alarms"]))
        body = (self.dir / "runs" / "report.md").read_text("utf-8")
        self.assertIn("### View: front\n\nNot tested.", body)
        self.assertIn("| car | 1 (too few to judge) | 1 (100 %)", body)
        self.assertIn("### Never tested", body)
        self.assertNotIn("s1", body)
        self.assertEqual("a car\n", (self.data / "misses.txt").read_text())
        write_lines(folder / "test.jsonl", truth + [{**truth[0], "id": "b"}])
        self.stops("Run predict again", report.run, self.data, self.dir / "runs")


class ReportTest(FolderTest):
    def answer(self, name, box, score=0.9):
        return {"class": name, "box": list(box), "score": score}

    def test_match(self):
        box = (0.1, 0.1, 0.5, 0.5)
        truth = [("three_wheeler", *box), ("person", *box)]
        found, false = report.match(truth, [self.answer("truck", box), self.answer("car", box)])
        self.assertEqual((["truck", None], ["car"]), (found, false))
        found, false = report.match(truth, [self.answer("person", (0.1, 0.1, 0.2, 0.2))])
        self.assertEqual(([None, None], ["person"]), (found, false))

    def test_counts(self):
        box = [0.1, 0.1, 0.5, 0.5]
        truth = {"a": {"view": "rear", "light": "night", "speed_band": "0-5",
                       "boxes": [["three_wheeler", *box], ["person", 0.9, 0.9, 0.95, 0.95]]}}
        counts, _, false, misses = report.evaluate(truth, {"a": [self.answer("car", box), self.answer("dog", box, 0.4)]})
        self.assertEqual({"objects": 1, "missed": 0, "plain_word": 0, "wrong_kind": 1, "near": 1, "near_missed": 0},
                         counts[("light", "night", "three_wheeler")])
        self.assertEqual((1, 0), (counts[("all", "all", "person")]["missed"], counts[("all", "all", "person")]["near"]))
        self.assertEqual((0, {"a": ["person"]}), (false[("all", "all")], misses))
        self.stops("do not belong", report.evaluate, truth, {})
        # The plain word says too little, but nothing wrong.
        for answer, plain, wrong in (("vehicle", 1, 0), ("three_wheeler", 0, 0), ("truck", 0, 1)):
            c = report.evaluate(truth, {"a": [self.answer(answer, box)]})[0][("all", "all", "three_wheeler")]
            self.assertEqual((plain, wrong), (c["plain_word"], c["wrong_kind"]))

    def test_near_depends_on_the_kind(self):
        self.assertTrue(report.is_near("dog", (0, 0, 0.1, 0.2)))
        self.assertFalse(report.is_near("person", (0, 0, 0.1, 0.2)))
        self.assertFalse(report.is_near("truck", (0, 0, 0.1, 0.35)))
        self.assertTrue(report.is_near("three_wheeler", (0, 0, 0.1, 0.35)))
        truth = {"a": {"view": "rear", "light": "day", "speed_band": "0-5", "boxes": [["dog", 0, 0, 0.1, 0.2]]}}
        self.assertEqual(1, report.evaluate(truth, {"a": []})[0][("all", "all", "dog")]["near_missed"])

    def test_highest_rate(self):
        self.assertEqual(1, report.highest_rate(0, 0))
        self.assertAlmostEqual(0.278, report.highest_rate(0, 10), 2)
        self.assertAlmostEqual(0.0038, report.highest_rate(0, 1000), 3)
        self.assertAlmostEqual(1, report.highest_rate(5, 5))


class WeightTest(FolderTest):
    def test_rows_go_to_the_right_class(self):
        w = np.arange(80 * 2, dtype=np.float32).reshape(80, 2, 1, 1)
        b = np.arange(80, dtype=np.float32)
        state = {"backbone.x": w}
        for i in range(3):
            state[f"head.cls_preds.{i}.weight"], state[f"head.cls_preds.{i}.bias"] = w, b
        out = weights.convert(state)
        new_w, new_b = out["head.cls_preds.1.weight"], out["head.cls_preds.1.bias"]
        self.assertEqual((N, 2, 1, 1), new_w.shape)
        three_wheeler = classes.MODEL_CLASSES.index("three_wheeler")
        self.assertEqual(2, new_b[three_wheeler])  # begins as a car
        cow = classes.MODEL_CLASSES.index("cow")
        self.assertEqual((19, 38), (new_b[cow], new_w[cow, 0, 0, 0]))
        self.assertAlmostEqual(-4.595, float(new_b[classes.MODEL_CLASSES.index("cone")]), 2)
        self.assertIs(w, out["backbone.x"])
        self.stops("not YOLOX weights", weights.convert, {"x": w})
        self.stops("80 classes", weights.pick, w[:5], b[:5])
        few = weights.convert(state, classes.SETS["round"])["head.cls_preds.1.bias"]
        self.assertEqual([0, 1, 3, 2, 2, 2, 7, 5, 7, 19], few[:10].tolist())  # person, bicycle, motorcycle, three-wheeler as car ...

    def test_blend(self):
        a = {"w": np.array([0, 4], np.float32), "n": np.array(3)}
        b = {"w": np.array([2, 0], np.float32), "n": np.array(9)}
        out = weights.blend(a, b, 0.75)
        self.assertEqual(([1.5, 1.0], 9, np.float32), (out["w"].tolist(), int(out["n"]), out["w"].dtype))
        self.stops("not of the same model", weights.blend, a, {"w": b["w"]}, 0.5)


class Tensor:
    """Stands for a tensor in FakeTorch."""


class FakeTorch:
    """Refuses unknown names in a pickle, like torch.load with weights_only. It does not replace a run with torch."""
    Tensor = Tensor

    def __init__(self):
        self.allowed = {}
        self.serialization = types.SimpleNamespace(safe_globals=self.safe_globals)

    @contextlib.contextmanager
    def safe_globals(self, items):
        self.allowed = {(i.__module__, i.__name__): i for i in items}
        yield
        self.allowed = {}

    def load(self, path, map_location, weights_only):
        assert weights_only
        known = {("_codecs", "encode"): __import__("codecs").encode, (Tensor.__module__, "Tensor"): Tensor,
                 ("copyreg", "_reconstructor"): __import__("copyreg")._reconstructor, ("builtins", "object"): object,
                 **self.allowed}

        class Reader(pickle.Unpickler):
            def find_class(self, module, name):
                module = {"__builtin__": "builtins", "copy_reg": "copyreg"}.get(module, module)
                if (module, name) not in known:
                    raise pickle.UnpicklingError(f"Unsupported global: {module}.{name}")
                return known[module, name]
        with open(path, "rb") as f:
            return Reader(f).load()


class CheckpointTest(FolderTest):
    def load(self, value):
        path = self.dir / "best_ckpt.pth"
        path.write_bytes(value if isinstance(value, bytes) else pickle.dumps(value, 2))
        return weights.load_model(FakeTorch(), path)

    def test_numbers_of_numpy_beside_the_weights(self):
        for ap in (np.float64(0.5), np.float32(0.5), 0.5):
            with self.subTest(type(ap)):
                self.assertEqual(["a"], list(self.load({"model": {"a": Tensor()}, "best_ap": ap, "curr_ap": ap})))
        self.assertEqual(["a"], list(self.load({"a": Tensor()})))

    def test_everything_else_is_refused(self):
        self.stops("Unsupported global", self.load, {"model": {"a": Tensor()}, "x": Path("x")})
        self.stops("Cannot read", self.load, b"")
        for bad in ({"model": {"a": 1}}, {"model": {}}, {"model": 3}, [1]):
            self.stops("not a file with weights", self.load, bad)

    def test_plain(self):
        out = weights.plain(((np.float64(0.5), np.float32(0.25), "text"), [np.int64(3)]))
        self.assertEqual(((0.5, 0.25, "text"), [3]), out)
        self.assertEqual([float, float], [type(v) for v in out[0][:2]])


class ExportTest(FolderTest):
    def test_difference(self):
        a = np.zeros((3, 6), np.float32)
        a[0, 4] = 0.9
        b = a.copy()
        b[0, 1], b[1, 0] = 0.5, 9  # line 1 sees nothing, so its box does not matter
        box, score = export.largest_difference(a, b)
        self.assertEqual((0.5, 0), (box, score))

    def setUp(self):
        super().setUp()
        self.models = self.dir / "models"
        self.models.mkdir()
        shutil.copy(REPO / "models" / "MODEL_CARD_TEMPLATE.md", self.models)
        self.target = self.models / "assets" / "detector"
        self.model = self.dir / "x.onnx"
        self.model.write_bytes(b"\x08\x08 images output, made for a test")
        self.report = self.dir / "report.json"
        write_json(self.report, {"model": export.model_mark(self.model), "text": "| person | 3 |"})
        self.facts = self.dir / "card.json"
        self.form = {"form": "strip", "size": [480, 160], "classes": list(classes.MODEL_CLASSES), "plain_instead": []}
        self.card(licence="Apache 2.0")

    def card(self, **more):
        write_json(self.facts, {**dict.fromkeys(card.FACTS, "made for a test"), **more})

    def pack(self):
        return export.package(self.model, self.report, self.facts, self.form, self.target)

    def test_package_and_checksums(self):
        self.pack()
        p = dict(line.split("=") for line in (self.target / "model.properties").read_text().splitlines())
        self.assertEqual(sha256(self.target / "radar.onnx"), p["sha256.1"])
        # The app must not stretch what it shows to a model that has only seen true shapes.
        self.assertEqual("letterbox", p["fit"])
        self.assertEqual(sha256(self.target / "labels.txt"), p["labels.sha256"])
        self.assertNotIn(b"\r", (self.target / "model.properties").read_bytes())
        self.assertIn("| person | 3 |", (self.models / "MODEL_CARD.md").read_text("utf-8"))
        self.assertEqual({"files": 4}, export.check_sums(self.models))
        extra = self.target / "extra"
        extra.write_text("x")
        self.stops("exactly the files", export.check_sums, self.models)
        extra.unlink()
        (self.target / "radar.onnx").write_bytes(b"other")
        self.stops("radar.onnx has changed", export.check_sums, self.models)

    def test_a_class_that_was_not_learned_is_not_in_the_labels(self):
        self.form.update(form="stretch", size=[416, 416], plain_instead=["kerb", "van"])
        self.pack()
        self.assertIn("fit=stretch\n", (self.target / "model.properties").read_text())
        names = (self.target / "labels.txt").read_text().split("\n")
        self.assertEqual(len(classes.MODEL_CLASSES), len(names))
        self.assertEqual(("vehicle", "object"), tuple(names[classes.MODEL_CLASSES.index(c)] for c in ("van", "kerb")))
        self.assertNotIn("van", names)
        card_text = (self.models / "MODEL_CARD.md").read_text("utf-8")
        self.assertIn("van (as vehicle)", card_text)
        self.assertIn("416x416", card_text)

    def test_the_classes_of_the_first_round(self):
        self.form["classes"] = list(classes.SETS["round"])
        self.pack()
        self.assertEqual("person bicycle motorcycle three_wheeler car van truck bus vehicle animal object",
                         " ".join((self.target / "labels.txt").read_text().split("\n")))

    def test_refuses_other_reports_and_files(self):
        self.model.write_bytes(b"\x08\x08 images")
        self.stops("no images and output", self.pack)
        self.model.write_bytes(b"MZ images output")
        self.stops("not an ONNX file", self.pack)
        self.model.write_bytes(b"\x08\x08 images output, changed")
        self.stops("of another model", self.pack)
        self.assertFalse(self.target.exists())

    def test_card_must_be_complete_and_public(self):
        for words, fact in (("not filled in", "TODO"), ("not filled in", " "), ("local path", "D:\\photos"),
                            ("local path", "from a@example.org")):
            self.card(limits=fact)
            self.stops(words, self.pack)
        self.card(limits="see https://example.org")
        self.pack()

    def test_checksums_in_the_repository(self):
        export.check_sums(REPO / "models")
        for f in (REPO / "models" / "assets" / "detector").glob("*.onnx"):
            export.check_onnx(f)


class ProgramTest(FolderTest):
    def call(self, *args):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = program.main(["--data", str(self.data), "--runs", str(self.dir / "runs"), *args])
        return code, out.getvalue() + err.getvalue()

    def test_private_pictures_stay_out_of_the_repository(self):
        self.stops("inside the repository", data_dir, REPO / "docs")
        self.stops("inside the repository", data_dir, REPO / "training" / "data" / ".." / "tests")
        data_dir(REPO / "training" / "data")
        self.assertIn("training/data/", (REPO / ".gitignore").read_text().split())

    def test_messages_instead_of_stack_traces(self):
        for args in (["crop", "--views", str(self.dir / "none.json")], ["check-labels"], ["split"], ["report"], ["train"],
                     ["import", "none.zip", "--trial", "x"]):
            with self.subTest(args):
                code, text = self.call(*args)
                self.assertEqual(1, code)
                self.assertTrue(text.startswith("Stopped: "), text)

    def test_what_train_refuses(self):
        for words, args in (("--weights, or --scratch", []), ("use --freeze none", ["--scratch"]), ("no file", ["--weights", "none.pth"]),
                            ("Batch 1 to 256", ["--scratch", "--batch", "0"]), ("Not a usable name", ["--scratch", "--name", "../x"]),
                            ("train.json is missing", ["--scratch", "--freeze", "none"])):
            with self.subTest(args):
                self.assertIn(words, self.call("train", *args)[1])
        write_json(self.data / "coco" / "annotations" / "train.json", {})
        self.assertIn("form.json is missing", self.call("train", "--scratch", "--freeze", "none")[1])
        write_json(self.data / "coco" / "form.json", {"form": "strip", "size": [480, 160], "plain_instead": []})
        self.assertIn("form.json is damaged", self.call("train", "--scratch", "--freeze", "none")[1])
