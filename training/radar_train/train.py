# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Step 7: trains. The network and its loss are those of YOLOX. The loop is our own: the one of YOLOX needs more libraries, forgets the
start weights within the first hundred steps, and cannot hold a part of the network still.
"""
import json
import math
import random
import time
from collections import Counter

import numpy as np

from .common import Problem, by_id, load_picture, read_json, read_lines, write_json
from .network import build, need
from .prepare import read_form
from .weights import load_model

# Epochs until the full speed, and the speed at the end as a share of the full one.
WARM_EPOCHS, SLOWEST = 1.0, 0.05
MOMENTUM, DECAY = 0.9, 5e-4
# The last part of the training: pictures as the camera makes them, and one more loss for exact boxes, as in YOLOX.
CALM = 0.15
# The answers are the mean of the weights of about so many epochs.
MEAN_EPOCHS = 4
# A strip with a class that is on fewer than this share of the strips is taken more often, at most so many times.
OFTEN, MOST_OFTEN = 0.05, 3
FREEZE = ("none", "first", "always")
FROZEN_FIRST = 0.2


def read_part(data, part, form):
    """@return pictures as n x 3 x h x w, blue first, and for each one its boxes as class, left, top, right, bottom in points"""
    folder = data / "coco"
    notes = read_json(folder / "annotations" / f"{part}.json")
    names = [c["name"] for c in notes["categories"]]
    if names != form["classes"]:
        raise Problem(f"coco/annotations/{part}.json has other classes than form.json. Run prepare.")
    boxes = {i["id"]: [] for i in notes["images"]}
    for a in notes["annotations"]:
        x, y, w, h = a["bbox"]
        boxes[a["image_id"]].append([a["category_id"] - 1, x, y, x + w, y + h])
    width, height = form["size"]
    pictures = np.empty((len(boxes), 3, height, width), np.uint8)
    for n, i in enumerate(notes["images"]):
        pictures[n] = np.asarray(load_picture(folder / part / i["file_name"]))[:, :, ::-1].transpose(2, 0, 1)
    return pictures, [np.array(boxes[i["id"]], np.float32).reshape(-1, 5) for i in notes["images"]]


def repeats(boxes):
    """How often each picture comes in one epoch, 1 or more: more often when it shows something rare."""
    share = Counter(int(c) for b in boxes for c in set(b[:, 0]))
    out = []
    for b in boxes:
        rarest = min((share[int(c)] / len(boxes) for c in b[:, 0]), default=1)
        out.append(min(MOST_OFTEN, max(1.0, math.sqrt(OFTEN / rarest))))
    return out


def epoch_order(often, rng):
    """@param often from repeats @return the numbers of the pictures of one epoch, mixed"""
    out = [n for n, r in enumerate(often) for _ in range(int(r) + (rng.random() < r - int(r)))]
    rng.shuffle(out)
    return out


def speed(progress, warm):
    """@param progress of the whole training, 0 to 1 @return share of the full learning rate"""
    if progress < warm:
        return (progress / warm) ** 2
    return SLOWEST + (1 - SLOWEST) * (1 + math.cos(math.pi * (progress - warm) / (1 - warm))) / 2


def targets(torch, boxes):
    """The form that YOLOX wants: class, middle, width and height, filled up with zeros."""
    most = max(1, max(len(b) for b in boxes))
    out = torch.zeros(len(boxes), most, 5, device=boxes[0].device)
    for i, b in enumerate(boxes):
        out[i, :len(b)] = torch.stack([b[:, 0], (b[:, 1] + b[:, 3]) / 2, (b[:, 2] + b[:, 4]) / 2, b[:, 3] - b[:, 1], b[:, 4] - b[:, 2]], 1)
    return out


def groups(torch, model):
    """Weights of layers get smaller by themselves, thresholds and the values of the normalisation do not."""
    decay, others = [], []
    for m in model.modules():
        for name, p in m.named_parameters(recurse=False):
            (decay if name == "weight" and not isinstance(m, torch.nn.BatchNorm2d) else others).append(p)
    return [{"params": decay, "weight_decay": DECAY}, {"params": others, "weight_decay": 0.0}]


def hold(model, still):
    """The part that sees shapes, trained with 118000 photos, stays as it is, or learns too."""
    part = model.backbone.backbone
    model.train()
    for p in part.parameters():
        p.requires_grad_(not still)
    if still:
        part.eval()


def run(data, runs, name, checkpoint, scratch=False, freeze="first", epochs=40, batch=16, rate=0.01, mosaics=0.0, seed=1, minutes=0,
        log=print):
    """
    @param rate learning rate for 64 pictures at once; it is made smaller for a smaller batch
    @param freeze "first": the shapes begin to learn after a fifth of the time
    @param minutes the training is over by then, and its plan is shortened from the beginning; 0 for no limit
    """
    if not 1 <= batch <= 256 or epochs < 1 or not 0 < rate <= 0.1 or not 0 <= mosaics <= 1 or minutes < 0:
        raise Problem("Batch 1 to 256, at least 1 epoch, rate above 0 and up to 0.1, mosaics 0 to 1, minutes 0 or more")
    if freeze not in FREEZE:
        raise Problem(f"--freeze is one of {', '.join(FREEZE)}")
    if scratch == (checkpoint is not None):
        raise Problem("Give either --weights, or --scratch to begin without published weights")
    if scratch and freeze != "none":
        raise Problem("Without start weights nothing may stand still: use --freeze none")
    if checkpoint is not None and not checkpoint.is_file():
        raise Problem(f"There is no file {checkpoint}")
    if not (data / "coco" / "annotations" / "train.json").exists():
        raise Problem("coco/annotations/train.json is missing. Run prepare.")
    form = read_form(data)
    torch, _ = need()
    from . import augment
    if not torch.cuda.is_available():
        raise Problem("torch finds no graphics card")
    begun = time.monotonic()
    torch.manual_seed(seed)
    rng = random.Random(seed)
    # YOLOX empties the store of the card for each picture. That only costs time here.
    empty, torch.cuda.empty_cache = torch.cuda.empty_cache, lambda: None
    try:
        return _run(torch, augment, data, runs / name, form, checkpoint, freeze, epochs, batch, rate, mosaics, seed, minutes, begun, rng, log)
    finally:
        torch.cuda.empty_cache = empty
        torch.cuda.empty_cache()


def _run(torch, augment, data, out, form, checkpoint, freeze, epochs, batch, rate, mosaics, seed, minutes, begun, rng, log):
    device = "cuda"
    pictures, boxes = read_part(data, "train", form)
    often = repeats(boxes)
    # All of them fit on the card: 2000 strips are half a gigabyte.
    pictures, boxes = torch.from_numpy(pictures).to(device), [torch.from_numpy(b).to(device) for b in boxes]
    model = build(len(form["classes"]))
    if checkpoint is not None:
        try:
            model.load_state_dict(load_model(torch, checkpoint))
        except RuntimeError as e:
            raise Problem(f"{checkpoint} does not fit this model. Run start-weights. {str(e)[:200]}") from None
    model.to(device)
    mean = {k: v.detach().clone() for k, v in model.state_dict().items()}
    # Of the same memory as in the model, so one call for all of them is enough at each step.
    now, means = ([s[k] for k, v in mean.items() if v.dtype.is_floating_point] for s in (model.state_dict(), mean))
    full = rate * batch / 64
    optimizer = torch.optim.SGD(groups(torch, model), lr=full, momentum=MOMENTUM, nesterov=True)
    scaler = torch.amp.GradScaler("cuda")
    steps = max(1, round(sum(often) / batch))
    keep = 1 - 1 / (MEAN_EPOCHS * steps)
    done, notes, progress, epoch, held = 0, [], 0.0, 0, None
    out.mkdir(parents=True, exist_ok=True)
    began = time.monotonic()
    while progress < 1:
        epoch += 1
        sums, count, epoch_began = torch.zeros(4, device=device), 0, time.monotonic()
        order = epoch_order(often, rng)
        for at in range(0, len(order) - batch + 1, batch):
            taken = time.monotonic() - begun
            progress = max(done / (epochs * steps), taken / (minutes * 60) if minutes else 0)
            if progress >= 1:
                break
            still = freeze == "always" or freeze == "first" and progress < FROZEN_FIRST
            if still != held:
                hold(model, still)
                held = still
            calm = progress >= 1 - CALM
            model.head.use_l1 = calm
            for g in optimizer.param_groups:
                g["lr"] = full * speed(progress, WARM_EPOCHS / epochs)
            chosen = order[at:at + batch]
            with torch.no_grad():
                x, b = augment.change(pictures[chosen].float(), [boxes[i] for i in chosen], not calm, mosaics)
                y = targets(torch, b)
            with torch.amp.autocast("cuda"):
                loss = model(x, y)
            total = loss["total_loss"]
            optimizer.zero_grad(set_to_none=True)
            scaler.scale(total).backward()
            scaler.step(optimizer)
            scaler.update()
            done += 1
            count += 1
            # At first the mean follows quickly, else the start would count for a long time.
            d = min(keep, (1 + done) / (10 + done))
            with torch.no_grad():
                torch._foreach_lerp_(means, now, 1 - d)
                sums += torch.stack([loss[k].detach().float() for k in ("total_loss", "iou_loss", "conf_loss", "cls_loss")])
        if not count:
            break
        if not torch.isfinite(sums).all():
            raise Problem(f"The loss is not a number any more in epoch {epoch}. Try a smaller --rate.")
        note = {"epoch": epoch, "progress": round(progress, 3), **dict(zip(("loss", "box", "thing", "class"), (round(v, 3) for v in (sums / count).tolist()))),
                "calm": calm, "seconds": round(time.monotonic() - epoch_began, 1), "gpu_mb": round(torch.cuda.max_memory_reserved() / 2 ** 20)}
        notes.append(note)
        log(json.dumps(note), flush=True)
        progress = max(done / (epochs * steps), (time.monotonic() - begun) / (minutes * 60) if minutes else 0)
    path = out / "last.pth"
    torch.save({"model": {k: v.cpu() for k, v in mean.items()}}, path)
    facts = {"weights": str(path), "pictures": len(boxes), "epochs": epoch, "wanted_epochs": epochs, "steps": done, "batch": batch, "rate": rate,
             "freeze": freeze, "mosaics": mosaics, "seed": seed, "torch": torch.__version__, "minutes": round((time.monotonic() - began) / 60, 1)}
    write_json(out / "training.json", {**facts, "log": notes})
    return facts
