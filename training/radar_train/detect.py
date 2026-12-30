# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Picture in, boxes out. The mathematics is plain numpy; only the two classes at the end need torch or onnxruntime."""
import os

import numpy as np
from PIL import Image

from .classes import COCO80, COCO_PLAIN, GROUPS, LABEL_CLASSES, MODEL_CLASSES
from .common import Problem, by_id, load_picture, need_name, read_lines, sha256, write_lines, write_text
from .labels import format_boxes
from .network import build, need
from .weights import load_model

# Names inside the ONNX file, the same as in the published YOLOX models.
INPUT = "images"
OUTPUT = "output"
STRIDES = (8, 16, 32)
MAX_BOXES = 32   # PostProcess.MAX of the app
SAME = 0.55      # PostProcess.SAME of the app


def pair(size):
    """@param size one number for a square, or (width, height) @return (width, height)"""
    return (size, size) if isinstance(size, int) else tuple(size)


def to_input(image, size, keep_shape):
    """
    @return float32 array 3 x height x width in the order blue, green, red, values 0 to 255, as YOLOX is trained,
            and the shares of width and height that the picture fills
    """
    width, height = pair(size)
    if keep_shape:
        r = min(width / image.width, height / image.height)
        w, h = max(1, int(image.width * r)), max(1, int(image.height * r))
        canvas = Image.new("RGB", (width, height), (114, 114, 114))
        canvas.paste(image.resize((w, h), Image.Resampling.BILINEAR), (0, 0))
    else:
        w, h = width, height
        canvas = image if image.size == (w, h) else image.resize((w, h), Image.Resampling.BILINEAR)
    pixels = np.asarray(canvas, dtype=np.float32)[:, :, ::-1]
    return np.ascontiguousarray(pixels.transpose(2, 0, 1)), (w / width, h / height)


def grid(size):
    """Column, row and stride of each output line, in the order of the YOLOX head."""
    width, height = pair(size)
    parts = []
    for s in STRIDES:
        ys, xs = np.mgrid[0:height // s, 0:width // s]
        parts.append(np.stack([xs.ravel(), ys.ravel(), np.full(xs.size, s)], axis=1))
    return np.concatenate(parts).astype(np.float32)


def boxes_of(raw, size, filled=(1.0, 1.0)):
    """
    @param raw output of the head without decoding: x, y, log w, log h, object, one value per class (sigmoid done)
    @return boxes as shares of the picture (left, top, right, bottom)
    """
    g = grid(size)
    if raw.ndim != 2 or raw.shape[0] != len(g) or raw.shape[1] < 6:
        raise Problem(f"The model gave an output of shape {raw.shape}; expected {len(g)} lines")
    if not np.isfinite(raw).all():
        raise Problem("The model gave values that are not numbers")
    width, height = pair(size)
    centre = (raw[:, :2] + g[:, :2]) * g[:, 2:]
    side = np.exp(np.minimum(raw[:, 2:4], 10)) * g[:, 2:]
    boxes = np.concatenate([centre - side / 2, centre + side / 2], axis=1)
    boxes /= np.array([width * filled[0], height * filled[1]] * 2, dtype=np.float32)
    return np.clip(boxes, 0, 1)


def decode(raw, size, filled=(1.0, 1.0)):
    """@return boxes as in boxes_of, score, class number"""
    raw = np.asarray(raw, dtype=np.float32)
    boxes = boxes_of(raw, size, filled)
    classes = raw[:, 5:].argmax(axis=1)
    scores = raw[:, 4] * raw[np.arange(len(raw)), 5 + classes]
    return boxes, scores, classes


def overlap(a, b):
    """Shared area divided by the area of both together."""
    w = min(a[2], b[2]) - max(a[0], b[0])
    h = min(a[3], b[3]) - max(a[1], b[1])
    if w <= 0 or h <= 0:
        return 0.0
    shared = w * h
    return shared / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - shared)


def select(boxes, scores, classes, names, min_score):
    """
    Like PostProcess in the app: best first, one box for each object of a group, at most 32.
    @param names class name for each class number; others are ignored
    """
    out = []
    wanted = [i for i in np.flatnonzero(scores >= min_score) if int(classes[i]) in names]
    for i in sorted(wanted, key=lambda i: -scores[i]):
        box = [float(v) for v in boxes[i]]
        if box[2] - box[0] < 0.01 or box[3] - box[1] < 0.01:
            continue
        name = names[int(classes[i])]
        if any(GROUPS[o["class"]] == GROUPS[name] and overlap(o["box"], box) > SAME for o in out):
            continue
        out.append({"class": name, "score": round(float(scores[i]), 4), "box": [round(v, 5) for v in box]})
        if len(out) == MAX_BOXES:
            break
    return out


COCO_NAMES = {**{number: name for name, number in COCO80.items()}, **COCO_PLAIN}


class TorchModel:
    """A YOLOX model in PyTorch: one of ours with so many classes, or a published one by its name."""

    def __init__(self, checkpoint, classes=None, exp_name=None, size=None, device=None):
        self.torch = torch = need()[0]
        self.device = device or ("cuda" if torch.cuda.is_available() else "cpu")
        if exp_name is None:
            self.size, model = size, build(classes)
        else:
            from yolox.exp import get_exp
            exp = get_exp(None, exp_name)
            self.size, model = size or tuple(exp.test_size[::-1]), exp.get_model()
        state = load_model(torch, checkpoint)
        try:
            model.load_state_dict(state)
        except RuntimeError as e:
            raise Problem(f"{checkpoint} does not fit this model: {str(e)[:300]}") from None
        model.head.decode_in_inference = False
        self.model = model.eval().to(self.device)

    def __call__(self, chw):
        with self.torch.no_grad():
            x = self.torch.from_numpy(chw)[None].to(self.device)
            return self.model(x)[0].float().cpu().numpy()


class OnnxModel:
    """The file that goes into the app, run with the same library as there."""

    def __init__(self, path, size, threads=0):
        """@param threads 0: as many as the library likes"""
        os.environ["ORT_DISABLE_TELEMETRY"] = "1"  # Before the library is loaded; it would report its use to its maker.
        try:
            import onnxruntime
        except ImportError:
            raise Problem("onnxruntime is not installed. See the guide, part 'PC for training'.") from None
        onnxruntime.disable_telemetry_events()
        self.size = size
        try:
            options = onnxruntime.SessionOptions()
            options.intra_op_num_threads = threads
            self.session = onnxruntime.InferenceSession(str(path), options, providers=["CPUExecutionProvider"])
        except Exception as e:  # The library has its own kinds of errors.
            raise Problem(f"onnxruntime cannot load the model: {str(e)[:300]}") from None

    def __call__(self, chw):
        return self.session.run([OUTPUT], {INPUT: chw[None]})[0][0]


def prelabel(data, model, min_score=0.35):
    """Step 4: suggestions from a model that knows the 80 COCO classes. A person corrects every one of them."""
    crops = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl")
    count = 0
    for key in crops:
        x, filled = to_input(load_picture(data / "crops" / f"{key}.jpg"), model.size, keep_shape=True)
        found = select(*decode(model(x), model.size, filled), COCO_NAMES, min_score)
        write_text(data / "prelabels" / f"{key}.txt", format_boxes([(f["class"], *f["box"]) for f in found]))
        count += len(found)
    return {"views": len(crops), "suggested_boxes": count}


def predict(data, model, model_mark, names=MODEL_CLASSES, part="test", min_score=0.05):
    """Step 9: the answers for one part of the data, for the report. Low scores stay, so that limits can be compared."""
    folder = data / "coco"
    truth = by_id(read_lines(folder / f"{part}.jsonl"), f"{part}.jsonl")
    out = [{"model": model_mark, "truth": sha256(folder / f"{part}.jsonl"), "part": part}]
    for key in truth:
        x, _ = to_input(load_picture(folder / part / f"{key}.jpg"), model.size, keep_shape=False)
        out.append({"id": key, "boxes": select(*decode(model(x), model.size), dict(enumerate(names)), min_score)})
    write_lines(data / f"predictions-{part}.jsonl", out)
    return {"pictures": len(truth), "boxes": sum(len(o["boxes"]) for o in out[1:])}


def read_predictions(path):
    lines = read_lines(path)
    if not lines or not isinstance(lines[0].get("model"), str) or "truth" not in lines[0]:
        raise Problem(f"{path} is not a file of predict")
    out = {}
    for line in lines[1:]:
        key, boxes = need_name(line.get("id")), line.get("boxes")
        if key in out or not isinstance(boxes, list):
            raise Problem(f"{path}: damaged at {key}")
        for b in boxes:
            if (not isinstance(b, dict) or b.get("class") not in LABEL_CLASSES or len(b.get("box", ())) != 4
                    or not isinstance(b.get("score"), (int, float))):
                raise Problem(f"{path}: damaged at {key}")
        out[key] = boxes
    return lines[0], out
