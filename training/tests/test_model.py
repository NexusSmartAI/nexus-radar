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
from radar_train import card, classes, detect, export, report, train, weights
from radar_train.common import REPO, Problem, data_dir, read_json, read_lines, save_picture, sha256, write_json, write_lines, write_text

from .helper import FolderTest


class ClassTest(FolderTest):
    def test_names_and_groups_are_those_of_the_app(self):
        java = (REPO / "radar-core/src/main/java/com/hadesvault/radar/core/detect/Kind.java").read_text("utf-8")
        kinds = {m[1]: m[2].lower() for m in re.finditer(r'\("(\w+)", Group\.(\w+)', java)}
        self.assertGreater(len(kinds), 5)
        ours = {c: classes.GROUPS[c] for c in classes.MODEL_CLASSES if classes.GROUPS[c] != "low"}
        self.assertEqual(kinds, ours)
        sizes = {m[1]: float(m[2]) for m in re.finditer(r'\("(\w+)", Group\.\w+, ([\d.]+)f', java)}
        self.assertEqual(sizes, {c: classes.SIZE_FACTORS.get(c, 1) for c in ours})
        limits = (REPO / "radar-core/src/main/java/com/hadesvault/radar/core/feature/Thresholds.java").read_text("utf-8")
        self.assertEqual(report.NEAR, float(re.search(r"float MEDIUM = ([\d.]+)f", limits)[1]))

    def test_every_label_has_a_meaning(self):
        self.assertEqual(len(set(classes.LABEL_CLASSES)), len(classes.LABEL_CLASSES))
        for c in classes.LABEL_CLASSES:
            if c not in ("face", "plate", "unclear"):
                self.assertIn(classes.model_class(c), classes.MODEL_CLASSES)
            else:
                self.assertIsNone(classes.model_class(c))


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
        raw = self.raw(416, [(104, 208, 208, 416, 2, 0.9), (120, 208, 216, 416, 5, 0.7), (10, 10, 60, 60, 0, 0.2)], 16)
        found = detect.select(*detect.decode(raw, 416), detect.OWN_NAMES, 0.05)
        # The truck is the same object as the car.
        self.assertEqual(["car", "person"], [f["class"] for f in found])
        np.testing.assert_allclose([0.25, 0.5, 0.5, 1.0], found[0]["box"], atol=1e-4)
        self.assertEqual(1, len(detect.select(*detect.decode(raw, 416), detect.OWN_NAMES, 0.5)))

    def test_bad_output_is_refused(self):
        good = self.raw(416, [], 16)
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

    def test_coco_numbers(self):
        self.assertEqual("person", detect.COCO_NAMES[0])
        self.assertNotIn(4, detect.COCO_NAMES)  # airplane

    def test_predict_and_report(self):
        folder = self.data / "coco"
        truth = [{"id": "a", "session": "s1", "view": "rear", "light": "night", "speed_band": "0-5",
                  "boxes": [["person", 0.25, 0.25, 0.5, 0.75], ["car", 0.6, 0.1, 0.9, 0.3]]}]
        write_lines(folder / "test.jsonl", truth)
        save_picture(Image.new("RGB", (416, 416)), folder / "test" / "a.jpg")
        raw = self.raw(416, [(104, 104, 208, 312, 0, 0.8), (300, 300, 400, 400, 7, 0.6)], 16)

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
        self.assertEqual({"objects": 1, "missed": 0, "wrong_kind": 0, "near": 1, "near_missed": 0},
                         counts[("light", "night", "three_wheeler")])
        self.assertEqual((1, 0), (counts[("all", "all", "person")]["missed"], counts[("all", "all", "person")]["near"]))
        self.assertEqual((0, {"a": ["person"]}), (false[("all", "all")], misses))
        self.stops("do not belong", report.evaluate, truth, {})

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
        self.assertEqual((16, 2, 1, 1), new_w.shape)
        cow = classes.MODEL_CLASSES.index("cow")
        self.assertEqual((19, 38), (new_b[cow], new_w[cow, 0, 0, 0]))
        self.assertAlmostEqual(-4.595, float(new_b[classes.MODEL_CLASSES.index("cone")]), 2)
        self.assertIs(w, out["backbone.x"])
        self.stops("not YOLOX weights", weights.convert, {"x": w})
        self.stops("80 classes", weights.pick, w[:5], b[:5])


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
    def test_focus_is_the_same_as_taking_every_second_pixel(self):
        x = np.random.default_rng(3).random((3, 8, 6), dtype=np.float32)
        wanted = np.concatenate([x[:, ::2, ::2], x[:, 1::2, ::2], x[:, ::2, 1::2], x[:, 1::2, 1::2]])
        kernel = export.focus_kernel()
        blocks = x.reshape(3, 4, 2, 3, 2)
        np.testing.assert_array_equal(wanted, np.einsum("kcij,cyixj->kyx", kernel, blocks))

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
        self.param, self.bin = self.dir / "x.param", self.dir / "x.bin"
        self.param.write_bytes(b"7767517\n2 2\nInput in0 0 1 in0\nReLU r 1 1 in0 out0\n")
        self.bin.write_bytes(b"weights for a test")
        self.report = self.dir / "report.json"
        write_json(self.report, {"model": export.model_mark(self.param, self.bin), "text": "| person | 3 |"})
        self.facts = self.dir / "card.json"
        self.card(licence="Apache 2.0")

    def card(self, **more):
        write_json(self.facts, {**dict.fromkeys(card.FACTS, "made for a test"), **more})

    def pack(self):
        return export.package(self.param, self.bin, self.report, self.facts, self.target)

    def test_package_and_checksums(self):
        self.pack()
        p = dict(line.split("=") for line in (self.target / "model.properties").read_text().splitlines())
        self.assertEqual(sha256(self.target / "radar.bin"), p["sha256.2"])
        self.assertEqual(sha256(self.target / "labels.txt"), p["labels.sha256"])
        self.assertNotIn(b"\r", (self.target / "model.properties").read_bytes())
        self.assertIn("| person | 3 |", (self.models / "MODEL_CARD.md").read_text("utf-8"))
        self.assertEqual({"files": 5}, export.check_sums(self.models))
        extra = self.target / "extra"
        extra.write_text("x")
        self.stops("exactly the files", export.check_sums, self.models)
        extra.unlink()
        (self.target / "radar.bin").write_bytes(b"other")
        self.stops("radar.bin has changed", export.check_sums, self.models)

    def test_refuses_other_reports_and_files(self):
        self.param.write_bytes(b"7767517\nin0\n")
        self.stops("no in0 and out0", self.pack)
        self.param.write_bytes(b"MZ in0 out0")
        self.stops("not an ncnn param file", self.pack)
        self.param.write_bytes(b"7767517\nin0 out0 changed\n")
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

    def test_train_command(self):
        for part in ("train", "val"):
            write_json(self.data / "coco" / "annotations" / f"{part}.json", {})
        self.assertIn("--weights, or --scratch", self.call("train", "--dry")[1])
        code, text = self.call("train", "--scratch", "--batch", "8", "--dry")
        self.assertEqual(0, code)
        self.assertIn("-b 8 --fp16", text)
        self.stops("batch", train.command, None, 0, False, True)

    def test_scripts_for_the_other_pc_are_valid_python(self):
        path = Path(train.EXP)
        compile(path.read_text("utf-8"), path.name, "exec")
