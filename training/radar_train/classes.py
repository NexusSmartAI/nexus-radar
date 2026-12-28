# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""The class lists. Order matters: the numbers are in label files and in the trained weights."""

# What the model answers. The first 13 are the names of Kind.java in radar-core; the app ignores names it does not know.
MODEL_CLASSES = (
    "person", "bicycle", "car", "motorcycle", "bus", "truck", "train", "dog", "cat", "cow", "elephant", "horse",
    "sheep", "cone", "pole", "kerb")

# Drawn by people, but not an answer of the model of its own.
THREE_WHEELER = "three_wheeler"  # trained as a car, reported separately
FACE = "face"                    # blurred, then forgotten
PLATE = "plate"                  # blurred, then forgotten
UNCLEAR = "unclear"              # painted over: nobody can tell what it is
LABEL_CLASSES = MODEL_CLASSES + (THREE_WHEELER, FACE, PLATE, UNCLEAR)
PRIVATE = (FACE, PLATE)

VIEWS = ("front", "rear", "left", "right", "top", "inside")
LIGHTS = ("day", "dusk", "night", "unknown")
BANDS = ("0-5", "5-15", "15-40", "over_40", "unknown")

# Same groups as in Kind.java: a truck called a car is still seen.
GROUPS = {
    "person": "person", "bicycle": "cycle", "motorcycle": "cycle",
    "car": "vehicle", "bus": "vehicle", "truck": "vehicle", "train": "vehicle", THREE_WHEELER: "vehicle",
    "dog": "animal", "cat": "animal", "cow": "animal", "elephant": "animal", "horse": "animal", "sheep": "animal",
    "cone": "low", "pole": "low", "kerb": "low"}

# sizeFactor of Kind.java: the app multiplies the box size by it before it decides whether something is near.
# Not listed: 1. A three-wheeler is a car for the app; cone, pole and kerb are not in Kind.java yet.
SIZE_FACTORS = {
    "bus": 0.7, "truck": 0.7, "train": 0.7, "dog": 1.8, "cat": 2.5, "elephant": 0.6, "horse": 0.9, "sheep": 1.5}

# Class numbers of the 80-class COCO weights that YOLOX publishes. Cone, pole and kerb are not in COCO.
COCO80 = {
    "person": 0, "bicycle": 1, "car": 2, "motorcycle": 3, "bus": 5, "train": 6, "truck": 7, "cat": 15, "dog": 16,
    "horse": 17, "sheep": 18, "cow": 19, "elephant": 20}

# Tag of the parked session -> classes of which at least one box is expected in the view of that side.
TAG_CLASSES = {
    "person": ("person",), "motorcycle": ("motorcycle",), "bicycle": ("bicycle",), "car_or_van": ("car", "truck"),
    "three_wheeler": (THREE_WHEELER,), "dog_or_cow": ("dog", "cow"), "pole_or_cone": ("pole", "cone"),
    "kerb": ("kerb",)}
# Tags without a class: a wall is not detected, and a box is not a child.
OTHER_TAGS = ("child_size_object", "wall", "nothing_near")
TAG_VIEWS = {"front": "front", "back": "rear", "left": "left", "right": "right", "none": None}


def model_class(name):
    """Class name that the model learns for a drawn class, or None when it learns nothing from it."""
    if name == THREE_WHEELER:
        return "car"
    return name if name in MODEL_CLASSES else None
