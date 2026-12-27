# Training the detector

From pictures recorded in the car to a model in the app. Everything runs on your own PC; nothing is uploaded.
**No model of our own has been trained yet.** The app has a published general one, see [its card](../models/MODEL_CARD.md). What has
been tried so far is in the last section.

## Rules
- Pictures show people and number plates. They stay in `training/data/`, which git ignores. Only weights, the model card and numbers are published.
- Faces and plates are blurred before training. Delete `training/data/` and the ZIP files when the model is finished.
- Split by session (one engine start), never by picture. The test part is for one honest test at the end, not for tuning.
- No AGPL code and no data sets for non-commercial use only.

## 1. Prepare the PC
Python 3.12. In the folder `training`:
```
python -m venv .venv
.venv\Scripts\activate            (Linux: source .venv/bin/activate)
pip install -r requirements.txt
python -m unittest discover -t . -s tests
```
All commands below are run in this folder. `python -m radar_train STEP --help` explains each step.

For the steps marked **[PC for training]** also install, in this order: torch for your graphics card (command on pytorch.org),
YOLOX from its source (`git clone https://github.com/Megvii-BaseDetection/YOLOX`, then `pip install -v -e .` in it),
and `requirements-train.txt`.
A graphics card with 6 GB should do for YOLOX-Nano; if memory runs out, use a smaller `--batch`.

## 2. Import
Copy all ZIP files of one export (Settings, Trial, Save to USB) to the PC.
```
python -m radar_train import nexus-trial-*.zip --trial car1
```
(On Windows write the names of all parts.) Use a new `--trial` name for each car, and after the recorder was installed anew.
The recorder is a separate app of the project owner and is not part of this repository; without its exports this step cannot be used. Both formats of the recorder are read. If the form of the picture names or lists has changed again,
the import stops and says where.
- Files: `nexus-trial-DATE-TIME.zip`, or parts `-part1of4` of at most 1 GB each. `-day1` has all facts but only some pictures, so
  `listed_but_missing` is high; import the whole export later under the same `--trial` name. `-report` has no pictures and is refused.
- Limits: 2 GB for each file, 8 GB of data together. The recorder keeps at most 4 GB, so its biggest export has four or five parts.
- `camera_pictures`: pictures that the camera test took from a camera itself, by camera number. They go to `data/raw/cameras/` without any tag, and
  `crop` uses them only if you ask for it, see step 3. All under one `--trial` name count as one session. They may show the same place as other pictures of that day.
- Not imported: player report, logs, pages of the 360 app, and `.nv21` files (the first camera picture once more, without compression).
  `camera_files_not_imported` counts the `.nv21` files and camera pictures with an unknown name. `unknown_files` names files that this version does not know.
- `picture_parts`: `view_360` (only the marked 360 view was saved), `camera_app` (a camera app filled the screen), `whole_screen`. The first format does not have it.
- `damaged` pictures are left out. `unclear_tags`: marked as tagged, but no line of `tags.jsonl` fits, so no tag is used.
- `broken_lines`: lines of `tags.jsonl` and `timeline.jsonl` that were cut off when the player lost its power. Only these lines are left out.
- Light is day, dusk, night or unknown. Dusk comes only from a tag. Unknown stays unknown and is reported separately.
- `marked_views`: where the owner has marked the 360 view on the screen, `[left, top, right, bottom]`, with the number of pictures.
  Several places mean that the window has moved. For each picture it is `view_area` in `data/raw/pictures.jsonl`.

## 3. Cut out the camera views
The recorder saves the whole screen, or only the marked 360 view (`part` in `data/raw/pictures.jsonl`). Copy `views.example.json` to `data/views.json` and measure your own areas in an image editor, in
pixels of the pictures in `data/raw/pictures`. The `marked_views` of the import help to find them. They were tapped with a finger
and hold the whole 360 view, so still measure each camera view. For each area:
- `view`: `front`, `rear`, `left`, `right`, `top` (seen from above) or `inside`.
- `turn`: clockwise, 0, 90, 180 or 270, so that people stand upright. `mirrored`: true if writing is mirrored.

`screen` is the size of the picture. For a `view_360` picture this is the size of the marked view, and the areas are measured inside it. After a new
mark the size is usually another one, so it needs a layout of its own.

A layout may have conditions: `part` (`view_360`, `camera_app`, `whole_screen`, `any`), `front` (which app was open: `home`, `camera`, `unknown`, `any`), `sessions` (list), and `anchor`:
`{"rect": [..], "picture": "menu.jpg", "max_difference": 20}`, a part of the screen that looks like in this example picture, such as a menu
of the 360 app. With `"camera": "0"` a layout is for the pictures of the camera test from camera 0, and only for them. The first layout that fits is used; pictures that fit none are left out.
```
python -m radar_train crop --views data/views.json
```
**Look through `data/crops/` now.** A wrong area cannot be noticed later. If all views are blank, Android did not allow the 360
picture in the screen capture; then this way of collecting does not work on that player.

If you correct an area after labelling, `crop` stops, because the boxes would no longer fit. With `--drop-labels` it goes on: the
labels of the changed views are put aside in `data/labels.old-1`, and these views must be labelled again. The others stay.

## 4. Suggest boxes [PC for training], can be left out
```
python -m radar_train prelabel --weights yolox_x.pth --model yolox-x
python -m radar_train start-labels
```
Without prelabel, still run `start-labels`: it writes the class list.

## 5. Correct the boxes by hand
This decides how good the model gets. Use labelImg (MIT), set to **YOLO**:
```
labelImg data/crops data/labels/classes.txt data/labels
```
- Draw every object of the list, also partly hidden ones, tightly around what is visible.
- `face` and `plate`: draw **all** that can be read or recognised. The program cannot find plates by itself, and in the view from
  above it cannot find heads.
- `three_wheeler`: trained as a car, but reported separately. `kerb`: only a clear kerb stone edge near the car.
- `unclear`: when you cannot tell what it is. It is painted over in training and test.
- Nothing there: the label file must exist and be empty. Such pictures matter, they prevent false alarms.
- **Your own car is not an object.** Its drawing in the view from above is not one either.
- After a picture is right, add its name without `.jpg` as a line to `data/labels/checked.txt`. Only these pictures are used.
```
python -m radar_train check-labels
```
`FAULT` must be repaired. `LOOK` means that a tag from the car and the boxes do not fit; look again, either may be wrong.

## 6. Blur, split, prepare
```
python -m radar_train blur
python -m radar_train split
python -m radar_train prepare
```
- `blur` covers drawn faces and plates, and the upper 30 % of each person without a drawn face. **Look through `data/blurred/`.** Repeat
  it after each change of the labels; `prepare` insists on it.
- `split` shares out whole sessions, about 70 % training, 10 % validation, 20 % test, and tries to have each class, view and light everywhere.
  At least 3 sessions are needed. Later sessions are added; earlier ones never change place. Collect what is in `not_in_test`.
- `prepare` stretches each view to 416x416, and `package` writes `fit=stretch`, so that the app does the same. (The published model in the app is used
  with `fit=letterbox`, because it was trained in that way.)

How much is enough? A first estimate: 2000 checked pictures of 20 sessions, with 300 objects for each important class, a third at night.
A model of one car and one street works for that car and that street only.

## 7. Train [PC for training]
```
python -m radar_train start-weights --weights yolox_nano.pth
python -m radar_train train --weights runs/start.pth
```
`yolox_nano.pth` comes from the YOLOX releases page. `start-weights` keeps what it knows about our classes; cone, pole and kerb begin at zero.
With `--scratch` instead of `--weights` nothing published is used (see licences), but then far more pictures are needed.
Settings are in `radar_nano.py`. The best model is `runs/radar_nano/best_ckpt.pth`.

## 8. Export and test [PC for training]
```
python -m radar_train to-onnx --weights runs/radar_nano/best_ckpt.pth
python -m radar_train predict --model runs/onnx/radar.onnx
python -m radar_train report
```
- `to-onnx` also compares the answers of both forms on validation pictures and stops if they differ.
- `start-weights` and `to-onnx` need torch 2.5 or later.
- `predict` tests the exported file with the library of the app, so exactly what the app will run.
- `runs/report.md`: misses for each class, view, light and speed, with the rate that is still possible for so few objects.
  "Near" is counted as in the app: a dog counts as near with a smaller box than a person.
  `data/misses.txt` (private) lists the pictures with misses.

The report counts single pictures. The app follows objects over several pictures and warns by its own rules, so a drive test is still needed.
**Do not publish** when people near the car are often missed. More labelled pictures of exactly these cases help most. After looking at the
test part for improvements, it is no longer a fair test: collect new test sessions.

## 9. Put it into the app
Copy `card.example.json` to `data/card.json` and fill in everything.
```
python -m radar_train package --model runs/onnx/radar.onnx --facts data/card.json
python -m radar_train checksums
```
This writes `models/assets/detector/`, `models/MODEL_CARD.md` and `models/SHA256SUMS`. What was in that folder
is removed. A file without a test report of exactly this file is refused. Read the card before you publish. How the app runs the model is in
[models/README.md](../models/README.md). If you began with YOLOX weights, its licence still applies: put `yolox_license.txt` back into the folder and
run `python -c "from radar_train import export; export.write_sums(export.REPO / 'models')"`.

## Licences
Code of this folder: the licence of this repository. Nothing below is copied into it.

| Used | For | Licence |
|---|---|---|
| Python, numpy, Pillow | all steps | PSF, BSD-3-Clause, MIT-CMU |
| PyTorch, torchvision | training | BSD-3-Clause |
| YOLOX, code and published weights | training, suggestions | Apache 2.0 for the repository; nothing separate is stated for the weights |
| OpenCV, pycocotools | needed by YOLOX | Apache 2.0, BSD-2-Clause |
| onnx, ONNX Runtime | export; ONNX Runtime also in the app | Apache 2.0, MIT |
| labelImg | drawing boxes | MIT |
| COCO, only inside the published weights | start weights, suggestions | annotations CC BY 4.0; the pictures belong to their authors, under various Flickr licences |

Check them again before publishing; packages that these need have licences of their own.

**Open question for the owner:** the published YOLOX weights were trained with COCO, and some COCO pictures have licences for non-commercial use.
Weights like these are widely used, but whether that is free of doubt is not settled. If it must be, train with `--scratch`,
leave out `prelabel`, and write "none" for the start weights in the model card.

## What has been run
- Run: all unit tests, with Python 3.12.10, numpy 2.4.6 and Pillow 12.2.0 on Windows, with drawn pictures and small made-up ZIP files.
- Run once: import up to `prepare` with ZIP files that the recorder's own code had written on a PC, with drawn pictures; and the import of such an
  export of 4 GB with 15000 pictures in four parts, about 2 minutes.
- **Never run:** the import of an export from a car; `prelabel`, `start-weights`, `train`, `to-onnx`, `predict` with a real model, and `radar_nano.py`.
  torch, YOLOX and onnxruntime for Python were not installed. Only their plain mathematics is tested, and reading a checkpoint only with a stand-in for
  torch. Expect small repairs at the first run.
- The numbers for training length, learning rate and amount of pictures are estimates.
