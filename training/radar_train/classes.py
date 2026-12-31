# Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
# SPDX-License-Identifier: Apache-2.0

"""The class lists. Order matters: the numbers are in label files and in the trained weights."""

# What the model answers: exactly the names of Kind.java in radar-core. The app ignores names that it does not know.
# "vehicle", "animal", "road_sign" and "object" are plain words. They are real classes: for a tractor or a goat, and for
# everything where a person who draws can say what kind of thing it is, but not which.
MODEL_CLASSES = (
    "person", "bicycle", "motorcycle", "three_wheeler", "car", "van", "truck", "bus", "train", "vehicle",
    "dog", "cat", "cow", "elephant", "horse", "sheep", "animal", "traffic_light", "stop_sign", "road_sign",
    "cone", "pole", "kerb", "barrier", "pothole", "speed_hump", "object")

# Drawn by people, but not an answer of the model of its own.
SIGN_KINDS = ("sign_warning", "sign_order", "sign_direction")  # trained as road_sign until there are enough of each
FACE = "face"                    # blurred, then forgotten
PLATE = "plate"                  # blurred, then forgotten
UNCLEAR = "unclear"              # painted over: nobody can even tell what kind of thing it is
LABEL_CLASSES = MODEL_CLASSES + SIGN_KINDS + (FACE, PLATE, UNCLEAR)
PRIVATE = (FACE, PLATE)

# The first round of training with strips learns only these. Everything else is neither labelled nor trained in it: kerbs,
# poles, walls, signs. "object" is here only what stands in the way or can be moved: cone, bin, barrier post, big stone.
ROUND_CLASSES = ("person", "bicycle", "motorcycle", "three_wheeler", "car", "van", "truck", "bus", "vehicle", "animal",
                 "object", UNCLEAR)
# What a model learns: everything, or only what was labelled in the first round. The order is the one of the answers of the model.
SETS = {"all": MODEL_CLASSES, "round": tuple(c for c in ROUND_CLASSES if c != UNCLEAR)}
# On the sheets for checking.
LETTERS = dict(zip(ROUND_CLASSES, ("P", "BI", "M", "3W", "C", "V", "T", "B", "VH", "A", "O", "U")))

VIEWS = ("front", "rear", "left", "right", "top", "inside")
LIGHTS = ("day", "dusk", "night", "unknown")
BANDS = ("0-5", "5-15", "15-40", "over_40", "unknown")

# Same groups as in Kind.java: a truck called a car is still seen. Signs and low things have names of our own here.
GROUPS = {
    "person": "person", "bicycle": "cycle", "motorcycle": "cycle",
    **dict.fromkeys(("three_wheeler", "car", "van", "truck", "bus", "train", "vehicle"), "vehicle"),
    **dict.fromkeys(("dog", "cat", "cow", "elephant", "horse", "sheep", "animal"), "animal"),
    **dict.fromkeys(("traffic_light", "stop_sign", "road_sign", *SIGN_KINDS), "sign"),
    **dict.fromkeys(("cone", "pole", "kerb", "barrier", "pothole", "speed_hump", "object"), "thing")}

# The word for a thing whose kind is known, but not more.
PLAIN = {"vehicle": "vehicle", "animal": "animal", "sign": "road_sign", "thing": "object"}

# sizeFactor of Kind.java: the app multiplies the box size by it before it decides whether something is near.
# Not listed: 1.
SIZE_FACTORS = {
    "bus": 0.7, "truck": 0.7, "train": 0.7, "van": 0.9, "dog": 1.8, "cat": 2.5, "elephant": 0.6, "horse": 0.9, "sheep": 1.5,
    "animal": 1.3}

# Class numbers of the 80-class COCO weights that YOLOX publishes. What is missing here is not in COCO.
COCO80 = {
    "person": 0, "bicycle": 1, "car": 2, "motorcycle": 3, "bus": 5, "train": 6, "truck": 7, "traffic_light": 9,
    "stop_sign": 11, "cat": 15, "dog": 16, "horse": 17, "sheep": 18, "cow": 19, "elephant": 20}
# More classes of COCO that say only the plain word: bird, bear, zebra, giraffe; fire hydrant, parking meter, bench,
# suitcase, chair, potted plant. For suggestions, never without a person who looks.
COCO_PLAIN = {**dict.fromkeys((14, 21, 22, 23), "animal"), **dict.fromkeys((10, 12, 13, 28, 56, 58), "object")}
# Classes without COCO weights begin as a copy of what looks most like them. The others begin at zero.
START_LIKE = {"three_wheeler": "car", "van": "car", "vehicle": "truck", "animal": "cow", "road_sign": "stop_sign"}

# How many drawn boxes are needed roughly, see README.md. An estimate; the test report decides.
ENOUGH = {
    **dict.fromkeys(("person", "motorcycle", "three_wheeler", "car"), 1500),
    **dict.fromkeys(("bicycle", "van", "truck", "bus", "dog", "cow"), 600),
    **dict.fromkeys(("vehicle", "animal", "road_sign", "object", "traffic_light", "pole", "kerb", "barrier", "cone"), 400),
    **dict.fromkeys(("pothole", "speed_hump"), 400),
    **dict.fromkeys(("stop_sign", "train", "cat", "elephant", "horse", "sheep"), 300)}
# With fewer in the training part, or from fewer sessions, a class gets no name of its own: it is trained as the plain word.
FEWEST = 100
FEWEST_SESSIONS = 5

# Tag of the parked session -> classes of which at least one box is expected in the view of that side.
TAG_CLASSES = {
    "person": ("person",), "motorcycle": ("motorcycle",), "bicycle": ("bicycle",),
    "car_or_van": ("car", "van", "truck", "vehicle"), "three_wheeler": ("three_wheeler",),
    "dog_or_cow": ("dog", "cow", "animal"), "pole_or_cone": ("pole", "cone", "object"), "kerb": ("kerb",),
    "wall": ("barrier",)}
# Tags without a class: a box is not a child.
OTHER_TAGS = ("child_size_object", "nothing_near")
TAG_VIEWS = {"front": "front", "back": "rear", "left": "left", "right": "right", "none": None}


def model_class(name):
    """Class name that the model learns for a drawn class, or None when it learns nothing from it."""
    if name in SIGN_KINDS:
        return "road_sign"
    return name if name in MODEL_CLASSES else None


def plain(name):
    """The plain word of its kind; persons and cycles have none, so they stay what they are."""
    return PLAIN.get(GROUPS[name], name)


def too_rare(boxes, sessions, fewest=FEWEST, fewest_sessions=FEWEST_SESSIONS):
    """@param boxes, sessions how many of each class are in the training part @return the classes that learn the plain word"""
    return {c for c in MODEL_CLASSES if plain(c) != c
            and (boxes.get(c, 0) < fewest or sessions.get(c, 0) < fewest_sessions)}
