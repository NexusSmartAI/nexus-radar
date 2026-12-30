# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 8a: start weights. Takes the published 80-class weights and keeps the answers for our classes."""
import math
import pickle

import numpy as np

from .classes import COCO80, MODEL_CLASSES, START_LIKE
from .common import Problem, sha256

PRIOR = 0.01


def pick(weight, bias):
    """
    @param weight 80 x N x 1 x 1 and @param bias 80, the last layer for the classes
    @return the same for MODEL_CLASSES; classes that COCO does not have start like a similar one, see
            START_LIKE, or at "very unlikely"
    """
    if weight.shape[0] != 80 or bias.shape != (80,):
        raise Problem(f"These are not weights for 80 classes: {weight.shape}")
    w = np.zeros((len(MODEL_CLASSES), *weight.shape[1:]), dtype=weight.dtype)
    b = np.full(len(MODEL_CLASSES), -math.log((1 - PRIOR) / PRIOR), dtype=bias.dtype)
    for i, name in enumerate(MODEL_CLASSES):
        like = name if name in COCO80 else START_LIKE.get(name)
        if like:
            w[i] = weight[COCO80[like]]
            b[i] = bias[COCO80[like]]
    return w, b


def convert(state):
    """@param state name to numpy array"""
    out, changed = dict(state), 0
    for name in state:
        if name.startswith("head.cls_preds.") and name.endswith(".weight"):
            other = name[:-len("weight")] + "bias"
            if other not in state:
                raise Problem(f"The weights have no {other}")
            out[name], out[other] = pick(state[name], state[other])
            changed += 1
    if changed != 3:
        raise Problem("These are not YOLOX weights: three layers head.cls_preds were expected")
    return out


def plain(value):
    """Numbers of numpy as numbers of Python, also inside tuples and lists."""
    if isinstance(value, np.generic):
        return value.item()
    if type(value) in (tuple, list):
        return type(value)(plain(v) for v in value)
    return value


def load_model(torch, path):
    """
    @return the tensors by name. A checkpoint may come from the internet and must not be able to run code, so only
            tensors and plain values are read, and the numpy numbers that YOLOX saves beside them (best_ap, curr_ap).
    """
    if not hasattr(torch.serialization, "safe_globals"):
        raise Problem("This torch is too old: 2.5 or later is needed")
    numbers = [np.float64(0).__reduce__()[0], np.dtype, type(np.dtype(np.float64)), type(np.dtype(np.float32))]
    try:
        with torch.serialization.safe_globals(numbers):
            state = torch.load(path, map_location="cpu", weights_only=True)
    except (pickle.UnpicklingError, RuntimeError, OSError, EOFError, ValueError, KeyError) as e:
        raise Problem(f"Cannot read the weights in {path}: {str(e)[:300]}") from None
    state = state.get("model", state) if isinstance(state, dict) else None
    if not isinstance(state, dict) or not state or not all(isinstance(v, torch.Tensor) for v in state.values()):
        raise Problem(f"{path} is not a file with weights of a model")
    return state


def run(source, target):
    try:
        import torch
    except ImportError:
        raise Problem("torch is not installed. See the guide, part 'PC for training'.") from None
    out = convert({k: v.numpy() for k, v in load_model(torch, source).items()})
    target.parent.mkdir(parents=True, exist_ok=True)
    torch.save({"model": {k: torch.from_numpy(np.array(v)) for k, v in out.items()}}, target)
    return {"source_sha256": sha256(source), "written": str(target)}
