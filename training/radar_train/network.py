# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""YOLOX-Nano with our number of classes, built from the parts of YOLOX. Needs torch and YOLOX."""
from .common import Problem

DEPTH, WIDTH = 0.33, 0.25
CHANNELS = [256, 512, 1024]
# As in the published settings of YOLOX-Nano.
NORM_EPS, NORM_MOMENTUM = 1e-3, 0.03


def need():
    """@return torch and the package with the parts of YOLOX"""
    try:
        import torch
        from yolox import models
    except ImportError as e:
        raise Problem(f"{e.name} is not installed. See the guide, part 'PC for training'.") from None
    return torch, models


def build(classes):
    """@param classes how many @return the model, with weights that say nothing yet"""
    torch, models = need()
    neck = models.YOLOPAFPN(DEPTH, WIDTH, in_channels=CHANNELS, depthwise=True)
    head = models.YOLOXHead(classes, WIDTH, in_channels=CHANNELS, depthwise=True)
    model = models.YOLOX(neck, head)
    for m in model.modules():
        if isinstance(m, torch.nn.BatchNorm2d):
            m.eps, m.momentum = NORM_EPS, NORM_MOMENTUM
    head.initialize_biases(1e-2)
    return model
