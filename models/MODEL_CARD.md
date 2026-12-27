# Model card: YOLOX-Nano, the published one

A small general detection model, input 416x416, run with ONNX Runtime. It was made and trained by Megvii, not by us, and it is not changed.

**It misses things, and it sees things that are not there.** It gives extra hints and never means that the way is clear or safe. Do not use it to
control a vehicle. In NexusRadar it is **experimental**: it was never tried in a car or on a car player.

| | |
|---|---|
| Source | `yolox_nano.onnx` of the release 0.1.1rc0 of [YOLOX](https://github.com/Megvii-BaseDetection/YOLOX) |
| Trained with | [COCO](https://cocodataset.org), 80 classes of everyday photos |
| Licence | Apache 2.0, `assets/detector/yolox_license.txt`. Nothing separate is stated for the weights |
| Accuracy | about 26 % mAP on COCO, as its makers state. That is low; bigger models reach twice as much. Not checked by us |

## Classes that Radar uses
person, bicycle, car, motorcycle, bus, truck, train, dog, cat, cow, elephant, horse, sheep. The others of the 80 are ignored.

## Limits
- It was **not trained with pictures of wide-angle car cameras**, 360 systems or pictures taken from the height of a bumper. Expect it to be much worse there.
- **No three-wheeler** in its classes. One may be seen as a car or a truck, or not at all.
- **No cones, poles or kerb stones**, so the feature for low obstacles does not work.
- Small, far, cut off, dark or blurred objects are often missed. So are people who are partly hidden, lie down or carry big things.
- Animals are mixed up: a deer can become a cow or a horse, and other animals of the forest can become any of the animals above.
- Nothing is known about night, rain, dirt on the lens or infrared light.

## What we have tried
On a PC, with the desktop version of the same library and the app's own way from the picture to the shown object.

**66 photos of wild animals, birds and plants** (45 whole photos and 21 close pictures of eyes; not published). None shows a person, a vehicle or one of
the animals above, so **every kind that came here is wrong**. Each photo was tried in two sizes, longest side 1280 and 640 pixels:

| "Number of alerts" | Least score | 1280 pixels | 640 pixels |
|---|---|---|---|
| Fewer | 0.65 | 1 wrong: a deer in mist as **cow** | 2 wrong: the same, and a small monkey in a tree as **sheep** |
| Normal, as at first | 0.5 | 3 wrong: the same cow, and the close faces of a monkey and of a deer as **dog** | 3 wrong: cow, sheep, monkey as dog |
| More | 0.4 | 8 wrong: 4 dogs, 1 cat, 1 cow, 1 sheep, and the outline of a deer as **elephant** | 6 wrong: 3 dogs, 1 cow, 1 sheep, 1 elephant |

- So **wrong animals come at every setting, also at "Fewer"**, and some of them fill the whole picture. The same photo in another size can give another answer.
- Persons, in an earlier run with a few other local pictures at 0.5: found in the 3 pictures with bigger persons, scores up to 0.92. In a photo of an office with small
  people the score was only 0.26, so they are missed. This is far too little for a rate of misses.
- **Not tried with any real photo: vehicles, bicycles, elephants, cattle, dogs, cats.** We had no such pictures. Only their class numbers were checked.

The picture is made smaller without changing its shape, and the rest is filled with grey (`fit=letterbox`), as in the training of this model. In our tries this found
people in wide pictures better than stretching did (for example 0.63 instead of 0.40 in 16:9). In upright pictures stretching was slightly better.

## Files
`assets/detector/yolox_nano.onnx`: SHA-256 `c789161ed43c8269fcd4e67c67eeeb4e80c622da2eb296a20bc6007bd18a0b7d`
