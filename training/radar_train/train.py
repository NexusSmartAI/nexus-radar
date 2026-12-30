# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""Step 8b: checks that everything is there and starts the training program of YOLOX."""
import importlib.util
import os
import subprocess
import sys

from .common import TRAINING, Problem
from .prepare import read_form

EXP = TRAINING / "radar_nano.py"


def command(checkpoint, batch, resume, fp16):
    if not 1 <= batch <= 256:
        raise Problem("The batch size must be 1 to 256")
    out = [sys.executable, "-m", "yolox.tools.train", "-f", str(EXP), "-d", "1", "-b", str(batch)]
    if fp16:
        out.append("--fp16")
    if resume:
        out.append("--resume")
    if checkpoint is not None:
        out += ["-c", str(checkpoint)]
    return out


def run(data, runs, checkpoint, scratch, batch, resume, fp16, dry):
    for f in ("annotations/train.json", "annotations/val.json"):
        if not (data / "coco" / f).exists():
            raise Problem(f"coco/{f} is missing. Run prepare.")
    width, height = read_form(data)["size"]
    if not resume and not scratch and checkpoint is None:
        raise Problem("Give --weights, or --scratch to begin without published weights")
    if scratch and checkpoint is not None:
        raise Problem("--scratch and --weights exclude each other")
    if checkpoint is not None and not checkpoint.is_file():
        raise Problem(f"There is no file {checkpoint}")
    cmd = command(checkpoint, batch, resume, fp16)
    if dry:
        return {"command": " ".join(cmd), "input": f"{width}x{height}"}
    for module in ("torch", "yolox"):
        if importlib.util.find_spec(module) is None:
            raise Problem(f"{module} is not installed. See the guide, part 'PC for training'.")
    runs.mkdir(parents=True, exist_ok=True)
    env = {**os.environ, "RADAR_DATA": str(data / "coco"), "RADAR_RUNS": str(runs), "RADAR_SIZE": f"{width}x{height}"}
    code = subprocess.run(cmd, env=env, cwd=TRAINING, check=False).returncode
    if code:
        raise Problem(f"YOLOX stopped with code {code}. Its messages are above.")
    return {"best": str(runs / "radar_nano" / "best_ckpt.pth")}
