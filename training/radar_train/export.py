"""Steps 9 and 11: PyTorch to ncnn, and the folder that goes into the app with its checksums."""
import re
import shutil
import subprocess
from pathlib import Path

import numpy as np

from . import card
from .classes import MODEL_CLASSES
from .common import REPO, Problem, load_picture, read_bytes, read_json, sha256, write_bytes, write_text
from .detect import NcnnModel, TorchModel, to_input
from .prepare import SIZE

ASSETS = REPO / "models" / "assets" / "detector"
SUMS = "SHA256SUMS"
# The same limits as ModelFile.java.
MAX_FILE = 64 * 1024 * 1024
MAGIC = b"7767517"


def focus_kernel():
    """
    YOLOX begins by taking every second pixel in four ways. Written as a 2x2 convolution with stride 2 it gives
    the same numbers and needs no special layer in ncnn. Shape 12 x 3 x 2 x 2.
    """
    kernel = np.zeros((12, 3, 2, 2), dtype=np.float32)
    # Order of YOLOX: top left, bottom left, top right, bottom right.
    for part, (row, col) in enumerate(((0, 0), (1, 0), (0, 1), (1, 1))):
        for channel in range(3):
            kernel[part * 3 + channel, channel, row, col] = 1
    return kernel


def model_mark(param, weights):
    """One checksum for both files; ties report, card and app to the same model."""
    return f"{sha256(param)}-{sha256(weights)}"


def to_ncnn(checkpoint, pnnx, out):
    """Not run yet: needs torch, YOLOX and the pnnx program."""
    from .train import EXP
    model = TorchModel(checkpoint, exp_file=EXP)
    torch = model.torch

    class Focus(torch.nn.Module):
        def __init__(self, old):
            super().__init__()
            self.take = torch.nn.Conv2d(3, 12, 2, 2, bias=False)
            self.take.weight.data = torch.from_numpy(focus_kernel())
            self.conv = old.conv

        def forward(self, x):
            return self.conv(self.take(x))

    net = model.model.cpu()
    net.backbone.backbone.stem = Focus(net.backbone.backbone.stem)
    out.mkdir(parents=True, exist_ok=True)
    traced = out / "radar.pt"
    with torch.no_grad():
        torch.jit.trace(net.eval(), torch.zeros(1, 3, SIZE, SIZE)).save(str(traced))
    try:
        code = subprocess.run([str(pnnx), traced.name, f"inputshape=[1,3,{SIZE},{SIZE}]"], cwd=out,
                              check=False).returncode
    except OSError as e:
        raise Problem(f"Cannot start pnnx: {e.strerror}") from None
    param, weights = out / "radar.ncnn.param", out / "radar.ncnn.bin"
    if code or not param.exists() or not weights.exists():
        raise Problem(f"pnnx failed with code {code}")
    check_param(param)
    return {"param": str(param), "weights": str(weights)}


def largest_difference(a, b):
    """Of two outputs, where at least one of them sees something: box in pixels, and score."""
    if a.shape != b.shape:
        raise Problem(f"The two models give different shapes: {a.shape} and {b.shape}")
    seen = np.maximum(a[:, 4], b[:, 4]) > 0.1
    if not seen.any():
        return 0.0, float(np.abs(a[:, 4:] - b[:, 4:]).max())
    return float(np.abs(a[seen, :4] - b[seen, :4]).max()), float(np.abs(a[:, 4:] - b[:, 4:]).max())


def compare(data, checkpoint, param, weights, pictures=20):
    """The exported model must give the same answers as the trained one. Not run yet."""
    from .train import EXP
    first, second = TorchModel(checkpoint, exp_file=EXP), NcnnModel(param, weights, SIZE)
    files = sorted((data / "coco" / "val").glob("*.jpg"))[:pictures]
    if not files:
        raise Problem("There are no validation pictures")
    worst = [0.0, 0.0]
    for f in files:
        x, _ = to_input(load_picture(f), SIZE, keep_shape=False)
        d = largest_difference(first(x), second(x))
        worst = [max(w, v) for w, v in zip(worst, d)]
    if worst[0] > 0.1 or worst[1] > 0.05:
        raise Problem(f"The exported model answers differently: box {worst[0]:.3f}, score {worst[1]:.3f}")
    return {"pictures": len(files), "largest_box_difference": worst[0], "largest_score_difference": worst[1]}


def check_param(path):
    text = read_bytes(path, MAX_FILE)
    if text.split(b"\n", 1)[0].strip() != MAGIC:
        raise Problem(f"{path} is not an ncnn param file")
    words = set(re.split(rb"\s+", text))
    if b"in0" not in words or b"out0" not in words:
        raise Problem(f"{path} has no in0 and out0")


def package(param, weights, report, facts, target=ASSETS):
    """
    Writes the asset folder, the model card and the checksums. Refuses a model without a test report of exactly
    this model. target is models/assets/detector; card and checksums go into models.
    """
    for f in (param, weights):
        size = Path(f).stat().st_size if Path(f).is_file() else 0
        if not 0 < size <= MAX_FILE:
            raise Problem(f"{f}: the size must be 1 byte to 64 MB")
    check_param(param)
    result = read_json(report)
    mark = model_mark(param, weights)
    if not isinstance(result, dict) or result.get("model") != mark:
        raise Problem("The test report is of another model. Run predict and report with these files.")
    models = target.parent.parent
    text = card.fill(models / "MODEL_CARD_TEMPLATE.md", result, facts, mark)
    shutil.rmtree(target, ignore_errors=True)
    write_bytes(target / "radar.param", read_bytes(param, MAX_FILE))
    write_bytes(target / "radar.bin", read_bytes(weights, MAX_FILE))
    write_text(target / "labels.txt", "\n".join(MODEL_CLASSES))
    write_text(target / "model.properties", "\n".join([
        "format=1", "runtime=ncnn", "labels=labels.txt", f"labels.sha256={sha256(target / 'labels.txt')}",
        "file.1=radar.param", f"sha256.1={sha256(target / 'radar.param')}",
        "file.2=radar.bin", f"sha256.2={sha256(target / 'radar.bin')}"]) + "\n")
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
        return {"files": 0, "note": "There is no model yet"}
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
