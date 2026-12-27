# Detection model

There is no model yet, and no runtime that could run one. The app says "Detection is not available"; the plain features do not need it.

The weights will be stored here together with a model card (training data, classes, results including misses, limits, licence).
Private pictures never go into this repository. How to train one: [training/README.md](../training/README.md).

| File | What |
|---|---|
| `MODEL_CARD_TEMPLATE.md` | the card; filled in by `radar_train package` |
| `MODEL_CARD.md`, `SHA256SUMS`, `assets/detector/` | written by the same step. Not there yet |

Check the files: `python -m radar_train checksums` in `training`, or `sha256sum -c SHA256SUMS` here.

## Files that go into the app: `models/assets/detector/`

`model.properties` names the others. File names: small letters, digits, `_`, `-`, one dot. At most 64 MB each.

```
format=1
runtime=ncnn
labels=labels.txt
labels.sha256=<64 small hex digits>
file.1=radar.param
sha256.1=<...>
file.2=radar.bin
sha256.2=<...>
```

`labels.txt` has one class name per line; line n, counted from 0, names class n **of this model's output**. Names that the app uses are
in `Kind.java`; use `???` for unused numbers. "person" must be there. Everything is checked before each start; one wrong byte gives "The model cannot be used".

## Input and output of the planned model

- Input blob `in0`: 416x416, values 0 to 255 without any scaling, **blue first**. The app gives red first, so swap (ncnn: `PIXEL_RGB2BGR`).
- Output blob `out0`: 3549 lines of 5 + number of labels values. The lines are the cells of three grids, row by row: 52x52 with step 8, 26x26 with
  step 16, 13x13 with step 32.
- In each line x, y, w, h, object, then one value for each class. Object and classes are already 0 to 1.
  - Centre: `(x + column) * step`, `(y + row) * step`. Size: `exp(w) * step`, `exp(h) * step`. In pixels of the input; divide by 416.
  - Score: object * highest class value.
- The same in Python, with tests: `decode` in `training/radar_train/detect.py`.
- The labels `cone`, `pole` and `kerb` are not in `Kind.java` yet, so the app ignores them.

## Adding the runtime

1. Write `NcnnRuntime implements DetectorRuntime` in `com.hadesvault.radar.core.detect`:
   - `name()` returns `ncnn`, the same word as in `model.properties`.
   - `open()` loads `ModelFile.files` and returns a `Detector`. All its calls come from one thread.
   - `detect(rgb, out)` gets 0 to 255, red first, stretched to the input size (at most 1024 each), and fills `out` with boxes as shares 0 to 1.
     Removing doubles, tracking and alerts happen later.
   - Turn library errors into `DetectorException`.
2. Return it from `DetectorRuntime.installed()`.
3. Check the licences of library and model. No AGPL code and no non-commercial data.
4. Measure on the player. With several cameras the time for one picture counts for each of them.
5. Set the values in `Thresholds.java` with real pictures of the car.
