# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 8a: start weights. Takes the published 80-class weights and keeps the answers for our classes."""
import math
import pickle

import numpy as np

from .classes import COCO80, MODEL_CLASSES, START_LIKE
from .common import Problem, sha256

PRIOR = 0.01


def pick(weight, bias, names=MODEL_CLASSES):
    """
    @param weight 80 x N x 1 x 1 and @param bias 80, the last layer for the classes
    @return the same for these names; classes that COCO does not have start like a similar one, see
            START_LIKE, or at "very unlikely"
    """
    if weight.shape[0] != 80 or bias.shape != (80,):
        raise Problem(f"These are not weights for 80 classes: {weight.shape}")
    w = np.zeros((len(names), *weight.shape[1:]), dtype=weight.dtype)
    b = np.full(len(names), -math.log((1 - PRIOR) / PRIOR), dtype=bias.dtype)
    for i, name in enumerate(names):
        like = name if name in COCO80 else START_LIKE.get(name)
        if like:
            w[i] = weight[COCO80[like]]
            b[i] = bias[COCO80[like]]
    return w, b


def convert(state, names=MODEL_CLASSES):
    """@param state name to numpy array"""
    out, changed = dict(state), 0
    for name in state:
        if name.startswith("head.cls_preds.") and name.endswith(".weight"):
            other = name[:-len("weight")] + "bias"
            if other not in state:
                raise Problem(f"The weights have no {other}")
            out[name], out[other] = pick(state[name], state[other], names)
            changed += 1
    if changed != 3:
        raise Problem("These are not YOLOX weights: three layers head.cls_preds were expected")
    return out


def blend(first, second, share):
    """
    Between the start weights and the trained ones. What the few pictures of a training did not show is remembered better so.
    @param first, second name to numpy array  @param share of the second one, 0 to 1
    """
    if first.keys() != second.keys() or any(first[k].shape != second[k].shape for k in first):
        raise Problem("These two files are not of the same model")
    # Counters, such as the number of batches seen, are whole numbers.
    return {k: (first[k] + (second[k] - first[k]) * share).astype(v.dtype) if v.dtype.kind == "f" else second[k]
            for k, v in first.items()}


def surer(state, by):
    """The same network, but the logit of "there is a thing" is moved by so much for every cell. @return a new state"""
    return {k: v + np.asarray(by, v.dtype) if k.startswith("head.obj_preds.") and k.endswith(".bias") else v for k, v in state.items()}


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


def _save(torch, state, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    torch.save({"model": {k: torch.from_numpy(np.array(v)) for k, v in state.items()}}, target)


def _torch():
    try:
        import torch
    except ImportError:
        raise Problem("torch is not installed. See the guide, part 'PC for training'.") from None
    return torch


def _numbers(torch, path):
    return {k: v.numpy() for k, v in load_model(torch, path).items()}


def run(source, target, names):
    torch = _torch()
    _save(torch, convert(_numbers(torch, source), names), target)
    return {"source_sha256": sha256(source), "written": str(target)}


def run_surer(source, by, target):
    torch = _torch()
    _save(torch, surer(_numbers(torch, source), by), target)
    return {"surer_by": by, "written": str(target)}


def run_blend(start, trained, share, target):
    if not 0 < share < 1:
        raise Problem("The share must be between 0 and 1")
    torch = _torch()
    _save(torch, blend(_numbers(torch, start), _numbers(torch, trained), share), target)
    return {"written": str(target)}
