# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 4 with a large model: D-FINE-X (Apache 2.0, the file trained with COCO only) looks at each strip as a whole and in
overlapping cuts. It answers in the same form as the runs of suggest.py, so both can be joined, see join.py.
"""
import importlib
import io
import sys
import types
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

from .classes import COCO80
from .common import Problem, by_id, load_picture, read_lines, write_bytes
from .detect import overlap
from .strip import LARGE
from .suggest import KINDS, MEMBERS, SMALLEST
from .suggest import TABLE as SMALL_TABLE

FLOOR = 0.12
SAME = 0.6
# Part of the strip from left to right, size of the input, mirrored. The cuts are 640x480 of the strip, made larger.
CUTS = (((0, 1), LARGE, False), ((0, 1), LARGE, True),
        ((0, 4 / 9), (960, 704), False), ((5 / 18, 13 / 18), (960, 704), False), ((5 / 9, 1), (960, 704), False))
# Its "train" is mostly a bus or lorry that fills the view, not a wall as for the small model.
TABLE = SMALL_TABLE.copy()
TABLE[COCO80["train"]] = (TABLE[COCO80["train"]] > 0)


def load(source, weights):
    """
    Only the network of D-FINE. Its own start also loads its data readers and training tools, which need more packages, and
    downloads a file. So its folders are registered by hand, with a stand-in for its register().
    """
    try:
        import torch
    except ImportError:
        raise Problem("torch is not installed. See the guide, part 'PC for training'.") from None
    source = Path(source) / "src"
    if not (source / "zoo" / "dfine").is_dir():
        raise Problem(f"{source.parent} is not the source of D-FINE")
    for name in ("", "core", "nn", "nn/backbone", "zoo", "zoo/dfine"):
        module = types.ModuleType(".".join(["dfine_src", *name.split("/")]).rstrip("."))
        module.__path__ = [str(source / name)]
        sys.modules[module.__name__] = module
    sys.modules["dfine_src.core"].register = lambda *_, **__: lambda thing: thing

    def part(name):
        return importlib.import_module("dfine_src." + name)
    # The numbers of dfine_hgnetv2_x_coco.yml and of the files that it includes.
    model = part("zoo.dfine.dfine").DFINE(
        part("nn.backbone.hgnetv2").HGNetv2("B5", freeze_at=-1, pretrained=False),
        part("zoo.dfine.hybrid_encoder").HybridEncoder(hidden_dim=384, dim_feedforward=2048, enc_act="gelu"),
        part("zoo.dfine.dfine_decoder").DFINETransformer(
            hidden_dim=256, feat_channels=[384, 384, 384], num_layers=6, num_points=[3, 6, 3], reg_scale=8))
    state = torch.load(str(weights), map_location="cpu", weights_only=True)
    state = state["ema"]["module"] if "ema" in state else state["model"]
    # These two belong to a fixed size of the picture; without them the network makes them for each size.
    state = {k: v for k, v in state.items() if k not in ("decoder.anchors", "decoder.valid_mask")}
    try:
        model.load_state_dict(state)
    except RuntimeError as e:
        raise Problem(f"{weights} does not fit D-FINE-X: {str(e)[:300]}") from None
    return model.deploy()


class Teacher:
    def __init__(self, source, weights):
        self.model = load(source, weights)
        import torch
        self.torch = torch
        self.device = "cuda" if torch.cuda.is_available() else "cpu"
        self.model.to(self.device)
        # What the network knows about each thing just before it names it: 256 numbers, for names.py.
        self.inside = None
        self.model.decoder.dec_score_head[-1].register_forward_pre_hook(lambda _, given: setattr(self, "inside", given[0]))

    def __call__(self, strips, cut):
        """
        @param strips several, as RGB, height x width x 3
        @return for each one: scores for 80 classes, boxes in the cut, and 256 numbers for each box
        """
        torch, ((left, right), (w, h), mirrored) = self.torch, cut
        width = strips[0].shape[1]
        parts = np.stack([s[:, round(left * width):round(right * width)] for s in strips])
        with torch.inference_mode(), torch.autocast(self.device, enabled=self.device == "cuda"):
            x = torch.from_numpy(parts).to(self.device).permute(0, 3, 1, 2).float() / 255
            if mirrored:
                x = x.flip(3)
            if x.shape[2:] != (h, w):
                x = torch.nn.functional.interpolate(x, (h, w), mode="bilinear", align_corners=False)
            out = self.model(x)
        scores, boxes = out["pred_logits"].float().sigmoid().cpu().numpy(), out["pred_boxes"].float().cpu().numpy()
        half = boxes[..., 2:] / 2
        boxes = np.clip(np.concatenate([boxes[..., :2] - half, boxes[..., :2] + half], -1), 0, 1)
        return list(zip(scores, boxes, self.inside.half().cpu().numpy()))


def found(scores, boxes, inside, cut):
    """As suggest.found: (box in the strip, kind, evidence for that kind, evidence for each class), and the 256 numbers."""
    (left, right), _, mirrored = cut
    ours = scores @ TABLE
    kinds = np.minimum(ours @ MEMBERS.T, 1)
    out = []
    for i, k in zip(*np.nonzero(kinds >= FLOOR)):
        l, t, r, b = (float(v) for v in boxes[i])
        if mirrored:
            l, r = 1 - r, 1 - l
        # What the edge of a cut has divided is whole in another one.
        if left > 0 and l < 0.01 or right < 1 and r > 0.99:
            continue
        l, r = left + l * (right - left), left + r * (right - left)
        if r - l >= SMALLEST / 3 and b - t >= SMALLEST:
            out.append(((l, t, r, b), KINDS[k], float(kinds[i, k]), ours[i] * MEMBERS[k], inside[i]))
    kept = []
    for f in sorted(out, key=lambda f: -f[2]):
        if all(f[1] != o[1] or overlap(f[0], o[0]) <= SAME for o in kept):
            kept.append(f)
    return kept


def look(teacher, paths, cuts=CUTS, batch=4):
    """@return for each picture a list of runs, one after the other. The next pictures are read beside the network."""
    def read(group):
        return [np.asarray(load_picture(p)) for p in group]
    groups = [paths[n:n + batch] for n in range(0, len(paths), batch)]
    with ThreadPoolExecutor(1) as pool:
        ahead = [pool.submit(read, g) for g in groups[:2]]
        for n in range(len(groups)):
            strips = ahead.pop(0).result()
            if n + 2 < len(groups):
                ahead.append(pool.submit(read, groups[n + 2]))
            runs = [[found(*answer, cut) for answer in teacher(strips, cut)] for cut in cuts]
            yield from (list(r) for r in zip(*runs))


def save_runs(path, runs):
    """All answers for one picture. Kept apart from join.py, so that its rules can be changed without looking again."""
    flat = [(n, *f) for n, run_ in enumerate(runs) for f in run_]
    out = io.BytesIO()
    np.savez_compressed(out, runs=len(runs), run=np.array([f[0] for f in flat], np.int8),
                        box=np.array([f[1] for f in flat], np.float32).reshape(-1, 4),
                        kind=np.array([KINDS.index(f[2]) for f in flat], np.int8), score=np.array([f[3] for f in flat], np.float32),
                        values=np.array([f[4] for f in flat], np.float16).reshape(-1, TABLE.shape[1]),
                        inside=np.array([f[5] for f in flat], np.float16).reshape(len(flat), -1 if flat else 0))
    write_bytes(path, out.getvalue())


def load_runs(path):
    with np.load(path) as f:
        a = {k: f[k] for k in f.files}
    out = [[] for _ in range(int(a["runs"]))]
    for n, box, kind, score, values, inside in zip(a["run"], a["box"], a["kind"], a["score"], a["values"], a["inside"]):
        out[n].append((tuple(box.tolist()), KINDS[kind], float(score), values, inside))
    return out


def run(data, source, weights, batch=4):
    """Looks at all strips that it has not seen yet."""
    crops, folder = by_id(read_lines(data / "crops.jsonl"), "crops.jsonl"), data / "looked"
    todo = [k for k, c in crops.items() if c["cut"][0] == "strip" and not (folder / f"{k}.npz").exists()]
    if todo:
        for n, (key, runs) in enumerate(zip(todo, look(Teacher(source, weights), [data / "crops" / f"{k}.jpg" for k in todo],
                                                       batch=batch)), 1):
            save_runs(folder / f"{key}.npz", runs)
            if n % 100 == 0:
                print(f"{n} of {len(todo)}", flush=True)
    return {"strips": len(crops), "new": len(todo)}
