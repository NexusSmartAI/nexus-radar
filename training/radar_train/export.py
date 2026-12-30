# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Steps 8 and 9: PyTorch to ONNX, and the folder that goes into the app with its checksums."""
import re
import shutil
from pathlib import Path

import numpy as np

from . import card, free_shape
from .classes import plain
from .common import REPO, Problem, load_picture, read_bytes, read_json, sha256, write_bytes, write_text
from .detect import INPUT, OUTPUT, OnnxModel, TorchModel, to_input
from .prepare import read_form

ASSETS = REPO / "models" / "assets" / "detector"
SUMS = "SHA256SUMS"
# The same limits as ModelFile.java.
MAX_FILE = 64 * 1024 * 1024
# The same version of the format as the published file that the app has run on the players.
OPSET = 11


def model_mark(model):
    """The checksum ties report, card and app to the same model."""
    return sha256(model)


def labels_text(form):
    """The names for the app. @param form of read_form"""
    return "\n".join(plain(c) if c in form["plain_instead"] else c for c in form["classes"])


def tidy(path, lines_length):
    """
    Gives the file the form of the published one, with the same steps: the three Reshape at the end get their size as a number and
    not by a calculation, and what is always the same is no step of its own.
    @param lines_length 5 + number of classes
    """
    import onnx
    model = onnx.load(str(path))
    graph = model.graph
    graph.initializer.append(onnx.numpy_helper.from_array(np.array([1, lines_length, -1], np.int64), "lines_shape"))
    for n in graph.node:
        if n.op_type == "Reshape":
            n.input[1] = "lines_shape"
        elif n.op_type == "Constant":
            tensor = onnx.TensorProto()
            tensor.CopyFrom(n.attribute[0].t)
            tensor.name = n.output[0]
            graph.initializer.append(tensor)
    left = [n for n in graph.node if n.op_type != "Constant"]
    while True:
        used = {i for n in left for i in n.input} | {o.name for o in graph.output}
        needed = [n for n in left if used & set(n.output)]
        if len(needed) == len(left):
            break
        left = needed
    values = [i for i in graph.initializer if i.name in used]
    del graph.node[:], graph.initializer[:]
    graph.node.extend(left)
    graph.initializer.extend(values)
    onnx.checker.check_model(model)
    onnx.save(model, str(path))


def to_onnx(checkpoint, out, form):
    """@param out folder, gets radar.onnx and labels.txt  @param form of read_form"""
    size = form["size"]
    model = TorchModel(checkpoint, len(form["classes"]))
    out.mkdir(parents=True, exist_ok=True)
    path = out / "radar.onnx"
    with model.torch.no_grad():
        model.torch.onnx.export(model.model.cpu(), model.torch.zeros(1, 3, size[1], size[0]), str(path), opset_version=OPSET,
                                input_names=[INPUT], output_names=[OUTPUT], dynamo=False)
    tidy(path, 5 + len(form["classes"]))
    check_onnx(path)
    # The app asks for another size when a view is not from the player's recorder.
    free_shape.run(path, path)
    write_text(out / "labels.txt", labels_text(form))
    return path


def largest_difference(a, b):
    """Of two outputs, where at least one of them sees something: box in pixels, and score."""
    if a.shape != b.shape:
        raise Problem(f"The two models give different shapes: {a.shape} and {b.shape}")
    seen = np.maximum(a[:, 4], b[:, 4]) > 0.1
    if not seen.any():
        return 0.0, float(np.abs(a[:, 4:] - b[:, 4:]).max())
    return float(np.abs(a[seen, :4] - b[seen, :4]).max()), float(np.abs(a[:, 4:] - b[:, 4:]).max())


def compare(data, checkpoint, exported, pictures=20):
    """The exported model must give the same answers as the trained one."""
    form = read_form(data)
    size = tuple(form["size"])
    # On the processor: a graphics card counts a little less exactly by itself, up to 0.01 in a score.
    first, second = TorchModel(checkpoint, len(form["classes"]), device="cpu"), OnnxModel(exported, size)
    files = sorted((data / "coco" / "val").glob("*.jpg"))[:pictures]
    if not files:
        raise Problem("There are no validation pictures")
    worst = [0.0, 0.0]
    for f in files:
        x, _ = to_input(load_picture(f), size, keep_shape=False)
        d = largest_difference(first(x), second(x))
        worst = [max(w, v) for w, v in zip(worst, d)]
    if worst[0] > 0.01 or worst[1] > 0.001:
        raise Problem(f"The exported model answers differently: box {worst[0]:.3f}, score {worst[1]:.3f}")
    return {"pictures": len(files), "largest_box_difference": worst[0], "largest_score_difference": worst[1]}


def check_onnx(path):
    """A rough look only, without a library for ONNX; the app and predict open it for real."""
    data = read_bytes(path, MAX_FILE)
    if data[:1] != b"\x08":  # The version number of the format comes first.
        raise Problem(f"{path} is not an ONNX file")
    if INPUT.encode() not in data or OUTPUT.encode() not in data:
        raise Problem(f"{path} has no {INPUT} and {OUTPUT}")


def package(model, report, facts, form, target=ASSETS):
    """
    Writes the asset folder, the model card and the checksums. Refuses a model without a test report of exactly
    this model. target is models/assets/detector; card and checksums go into models. What was in target is removed.
    @param form of read_form. Classes that were trained as their plain word stand under this word in labels.txt: the app must
                not believe that the model knows them. With three-wheeler and van it would no longer ask for the size, and
                with kerb and pole it would call the warning of low obstacles working.
    """
    size = Path(model).stat().st_size if Path(model).is_file() else 0
    if not 0 < size <= MAX_FILE:
        raise Problem(f"{model}: the size must be 1 byte to 64 MB")
    check_onnx(model)
    result = read_json(report)
    mark = model_mark(model)
    if not isinstance(result, dict) or result.get("model") != mark:
        raise Problem("The test report is of another model. Run predict and report with this file.")
    models = target.parent.parent
    text = card.fill(models / "MODEL_CARD_TEMPLATE.md", result, facts, mark, form)
    content = read_bytes(model, MAX_FILE)
    shutil.rmtree(target, ignore_errors=True)
    write_bytes(target / "radar.onnx", content)
    write_text(target / "labels.txt", labels_text(form))
    # A strip has the shape of the input. Whatever else the app looks at must keep its shape too, for a model that has never
    # seen anything stretched. Only the other form was trained with stretched views.
    fit = "letterbox" if form["form"] == "strip" else "stretch"
    write_text(target / "model.properties", "\n".join([
        "format=1", "runtime=onnxruntime", f"fit={fit}", "labels=labels.txt",
        f"labels.sha256={sha256(target / 'labels.txt')}",
        "file.1=radar.onnx", f"sha256.1={sha256(target / 'radar.onnx')}"]) + "\n")
    write_text(models / "MODEL_CARD.md", text)
    write_sums(models)
    return {"model": mark, "folder": str(target)}


def _summed(models):
    found = [p for p in (models / "assets").rglob("*") if p.is_file()]
    if (models / "MODEL_CARD.md").exists():
        found.append(models / "MODEL_CARD.md")
    return sorted(p.relative_to(models).as_posix() for p in found)


def write_sums(models):
    """The usual format, so "sha256sum -c SHA256SUMS" in the folder models works too."""
    write_text(models / SUMS, "".join(f"{sha256(models / n)}  {n}\n" for n in _summed(models)))


def check_sums(models):
    path = models / SUMS
    if not path.exists():
        if _summed(models):
            raise Problem(f"There are model files, but no {SUMS}")
        return {"files": 0, "note": "There is no model"}
    wanted = {}
    for line in path.read_text("utf-8").splitlines():
        m = re.fullmatch(r"([0-9a-f]{64})  (\S.*)", line)
        if not m or m[2] in wanted:
            raise Problem(f"{SUMS} is damaged")
        wanted[m[2]] = m[1]
    if sorted(wanted) != _summed(models):
        raise Problem(f"{SUMS} does not list exactly the files that are there")
    for name, value in wanted.items():
        if sha256(models / name) != value:
            raise Problem(f"{name} has changed")
    return {"files": len(wanted)}
