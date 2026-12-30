# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""
Settings for YOLOX: YOLOX-Nano with the classes of NexusRadar. Read by YOLOX (-f radar_nano.py), started by
"radar_train train". Not run yet: YOLOX and torch were not installed where this was written.
"""
import os
import sys
from pathlib import Path

from torch import nn
from yolox.exp import Exp as BaseExp

sys.path.insert(0, str(Path(__file__).resolve().parent))
from radar_train.classes import MODEL_CLASSES  # noqa: E402
from radar_train.strip import SIZE  # noqa: E402
from radar_train.weights import plain  # noqa: E402


def size():
    """Width and height of the input. "radar_train" sets it to what prepare has made."""
    text = os.environ.get("RADAR_SIZE")
    return tuple(int(v) for v in text.split("x")) if text else SIZE


class Exp(BaseExp):
    def __init__(self):
        super().__init__()
        self.exp_name = "radar_nano"
        self.num_classes = len(MODEL_CLASSES)
        # The Nano size of YOLOX.
        self.depth = 0.33
        self.width = 0.25
        width, height = size()
        self.input_size = self.test_size = (height, width)  # YOLOX says the height first.
        if height != width:
            # YOLOX changes the size while it trains, in steps of 32 in height. Its own range would begin at 0 for a strip.
            self.random_size = (max(3, height // 32 - 1), height // 32 + 2)
        self.mosaic_scale = (0.5, 1.5)
        self.mosaic_prob = 0.5
        self.enable_mixup = False
        # Pictures are already stretched, and cameras in a car do not lean.
        self.degrees = 5.0
        self.data_dir = os.environ.get("RADAR_DATA")
        self.output_dir = os.environ.get("RADAR_RUNS", "runs")
        self.train_ann = "train.json"
        self.val_ann = "val.json"
        # Few pictures and good start weights: shorter and gentler than for COCO. First estimates.
        self.max_epoch = 100
        self.no_aug_epochs = 15
        self.warmup_epochs = 3
        self.basic_lr_per_img = 0.005 / 64.0
        self.eval_interval = 5
        self.data_num_workers = 2
        self.save_history_ckpt = False

    def get_model(self, sublinear=False):
        if "model" not in self.__dict__:
            from yolox.models import YOLOPAFPN, YOLOX, YOLOXHead
            channels = [256, 512, 1024]
            backbone = YOLOPAFPN(self.depth, self.width, in_channels=channels, act=self.act, depthwise=True)
            head = YOLOXHead(self.num_classes, self.width, in_channels=channels, act=self.act, depthwise=True)
            self.model = YOLOX(backbone, head)
            for m in self.model.modules():
                if isinstance(m, nn.BatchNorm2d):
                    m.eps = 1e-3
                    m.momentum = 0.03
            self.model.head.initialize_biases(1e-2)
        return self.model

    def get_dataset(self, cache=False, cache_type="ram"):
        from yolox.data import COCODataset, TrainTransform
        return COCODataset(data_dir=self.data_dir, json_file=self.train_ann, name="train", img_size=self.input_size,
                           preproc=TrainTransform(max_labels=50, flip_prob=self.flip_prob, hsv_prob=self.hsv_prob),
                           cache=cache, cache_type=cache_type)

    def eval(self, *args, **more):
        # YOLOX saves these results in the checkpoint. As numbers of numpy they can stop torch from reading it again.
        return plain(super().eval(*args, **more))

    def get_eval_dataset(self, **kwargs):
        from yolox.data import COCODataset, ValTransform
        # Only the validation part. The test part is for "radar_train predict", once, at the end.
        return COCODataset(data_dir=self.data_dir, json_file=self.val_ann, name="val", img_size=self.test_size,
                           preproc=ValTransform(legacy=kwargs.get("legacy", False)))
