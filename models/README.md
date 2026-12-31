# Detection model

The app contains a **general, published model**: YOLOX-Nano, trained by its makers with everyday photos. It is a start, not a good answer: read the
[model card](MODEL_CARD.md) with its limits. A model of our own, trained with pictures from car cameras, does not exist yet; how to make one:
[training/README.md](../training/README.md). Private pictures never go into this repository.

| File | What |
|---|---|
| `MODEL_CARD.md` | where the model comes from, classes, limits, what was tried |
| `assets/detector/` | the files that go into the app |
| `SHA256SUMS` | checksums of all of them |
| `MODEL_CARD_TEMPLATE.md` | the card for a model of our own; filled in by `radar_train package` |

Check the files: `python -m radar_train checksums` in `training`, or `sha256sum -c SHA256SUMS` here.

## Files that go into the app: `models/assets/detector/`

`model.properties` names the others. File names: small letters, digits, `_`, `-`, one dot. At most 64 MB each.

```
format=1
runtime=onnxruntime
fit=letterbox
labels=labels.txt
labels.sha256=<64 small hex digits>
file.1=yolox_nano.onnx
sha256.1=<...>
```

- `python -m radar_train free-shape --model a.onnx --out b.onnx` in `training` makes the sizes of a YOLOX file free. It changes no weight.
- `fit=letterbox` keeps the shape of the picture and fills the rest at the right or bottom with grey (114). `fit=stretch` fills the whole input. Take what the
  model was trained with; ours is trained with strips in their true shape, so `letterbox` too. Without this line it is `stretch`.
- `labels.txt` has one class name per line; line n, counted from 0, names class n **of this model's output**. Names that the app uses are
  in `Kind.java`; use `???` for unused numbers. "person" must be there. Everything is checked before each start; one wrong byte gives "The model cannot be used".

## Input and output

`OrtRuntime` runs any model of this form, whatever the names inside are:

- One input of 1 x 3 x height x width, float, 0 to 255 without any scaling, **blue first**. At most 1024 each, and a multiple of 32. The two sizes are fixed numbers,
  or free with the names `height` and `width`; then the app chooses them: 480x160 for the views of the player's recorder, 480x256 for all others. Here `images`, both free.
- One output of 1 x lines x (5 + number of labels), float. Here `output`. The lines are the cells of three grids, row by row, with step 8, 16 and 32. For 480x160 that is
  60x20, 30x10 and 15x5 cells, so 1575 lines.
- In each line x, y, w, h, object, then one value for each class. Object and classes are already 0 to 1; the boxes are **not** decoded:
  - Centre: `(x + column) * step`, `(y + row) * step`. Size: `exp(w) * step`, `exp(h) * step`. In pixels of the input.
  - Score: object * the sum of the best group of classes, see `Naming`.
- The same in Python, with tests: `decode` in `training/radar_train/detect.py`. In Java: `YoloxOutput`.
- The names in the label file are those of `Kind.java`, with `_` or a blank between words: also `van`, `three_wheeler`, `vehicle`, `animal`, `road_sign`, `cone`, `pole`, `kerb`, `barrier`, `pothole`, `speed_hump`
  and `object`. The app uses them as soon as a model has them. With `van` and `three_wheeler` it believes the exact names without a proof by size; with `cone`, `pole`, `kerb` or `barrier` the low obstacle feature works.

## Another model or library

- Another library: write a `DetectorRuntime` in `com.hadesvault.radar.core.detect` and return it from `DetectorRuntime.installed()`. `name()` is the word in
  `model.properties`. Library errors become a `DetectorException`.
- Check the licences of library and model, and add them to `NOTICE` and `licenses/`. No AGPL code and no non-commercial data.
- Look at what the library adds to the manifest. The build stops if it brings a permission for the internet.
- Measure on the player. With several cameras the time for one picture counts for each of them.
- Set the values in `Thresholds.java` with real pictures of the car.
