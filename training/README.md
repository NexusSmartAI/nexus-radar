# Training the detector

From pictures recorded in the car to a model in the app. Everything runs on your own PC; nothing is uploaded.
**No model of our own has been trained yet.** The app has a published general one, see [its card](../models/MODEL_CARD.md). What has
been tried so far is in the last section.

**The labels of the first round were not made by a person.** They were suggested by a larger model and checked by machine-assisted review:
an AI model looked at each picture and corrected the boxes. This also holds for the test part. So a result with them says how
well the detector agrees with such labels, not with a person. A person should check at least the test part before anybody relies on the numbers.

## Rules
- Pictures show people and number plates. They stay in `training/data/`, which git ignores. Only weights, the model card and numbers are published.
- **Faces and number plates are only blurred when you ask for it** (`--heads`, see step 6). Our own rounds since the second one were trained with clear pictures, because a model that
  learned from blurred people does not see clear ones. Such pictures must never leave the PC: not into a repository, a cloud or a chat. The finished model file holds no pictures. Delete `training/data/` and the ZIP files when the model is finished.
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
and `requirements-train.txt`. YOLOX: `git clone https://github.com/Megvii-BaseDetection/YOLOX`, then either `pip install -v -e .` in it, or only put its
folder into the variable `PYTHONPATH`. Only its network and its loss are used, so its tensorboard is not needed.
`measure` also needs a JDK (`javac` and `java`).
A graphics card with 6 GB should do for YOLOX-Nano; if memory runs out, use a smaller `--batch`.

## The short way, with videos of the player's recorder
```
python -m radar_train moments --videos E:/nexus-trial-videos --log nexus-trial-*.zip --trial car1 --each 60
python -m radar_train suggest
python -m radar_train start-labels
python -m radar_train next --count 100
labelImg data/next data/labels/classes.txt data/labels
```
This works on Windows too: the program itself looks for the files of a pattern like `nexus-trial-*.zip`. ZIP files without notes of Radar are named in `files_without_notes` and left out.
1. `moments` cuts out the pictures at which Radar was not sure, see step 2a. 2. `suggest` lets the model of the app look slowly and draw boxes.
3. `next` puts the 100 most useful pictures that nobody has checked into one folder. 4. Correct them (step 5), write the names of the finished ones into
`data/labels/checked.txt`, and call `next` again. `python -m radar_train count` says how many there are of each class and what is too rare.
Then go on with step 6. Steps 2 and 3 are only for pictures of the screen from older editions of the recorder.

## 2a. Pictures from videos
- **Pink corners** in the pictures of `data/next` show what Radar was not sure of. They are only in these copies, not in the pictures for the training. Still draw all things, not only this one.
- The rear view is mirrored, as in the app. Writing in it stands the wrong way round.
- Give **all videos of a drive together**: a drive is known by its videos following each other within 5 minutes, and is one session for the split.
- `--log` takes `radar-unsure.jsonl` or the ZIP files that hold it. Radar writes one short line when a thing stayed "vehicle", "animal" or "object"
  (`plain`), changed its name (`renamed`) or vanished near the car (`gone`). There is no picture and no place in it.
- The time fits: time in the name of the video plus time inside of it. For 13 videos of the first car this came out within 2 s of the time
  at which the player had written the end of the file, on average 0.0 s; the stick itself counts only in steps of 2 s. In a line with `"exact":true` Radar has
  used the same two times, so the picture is the one it saw. Without it three pictures are cut out, 1.5 s apart.
- `--each 60`: also one picture of all four views each minute, unless nothing has moved. **The test part needs these.** Pictures from the notes alone show only
  what the present model finds hard, so a result with them says nothing about a normal drive.
- Each view becomes a straight strip, as in the app (`strip.py`, the same numbers as `WideView.java`), but three times as large, so that a person can see something.
- Reading the videos takes the time: one hour of video in about 3 minutes.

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

## 4. Suggest boxes, can be left out
```
python -m radar_train suggest
python -m radar_train start-labels
```
`suggest` works for strips and needs no training PC. It runs the model of the app in six sizes and cuts, keeps what two runs agree on, and says "vehicle" or "animal"
when it is torn. `data/suggested.jsonl` has the values. **These are suggestions, not labels**: only a picture that a person has put into `checked.txt` is used.
The model has never seen the word three-wheeler, van, pole, kerb or most signs: these must be drawn or renamed by hand each time. It also draws things that are not there.

Measured with the first car. Reference: one look by eye at the strips, so the numbers are about right, not exact.

| | First rules | Rules now |
|---|---|---|
| Boxes that are wrong or double, for 100 views (144 views looked at) | about 140 | about 60 |
| 77 views of a three-wheeler: something is drawn around it | 65 | 58 |
| 42 views of a van: something is drawn around it | 40 | 40 |

- The rules now leave out most walls and gates. The price: a thing so near that it fills the view, such as a bus beside the car, often gets no box. **Look for these yourself.**
- None of the 58 was called three-wheeler: 21 were "object", 18 "truck", 9 "bus", 5 "vehicle", 4 "car", 1 "motorcycle". A van was called truck, car or bus in 35 of 40. **Check the name of each box.**
- 872 strips took about 5 minutes with 12 processes.

With a bigger model, also for other pictures **[PC for training]**:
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
- **Not sure? Take the plain word.** `vehicle`: something that drives, but which? Also tractors, hand tractors, diggers. `animal`: also goat, buffalo, monkey, peacock.
  `object`: something in the way without a class of its own. `road_sign`: each sign except a stop sign. A wrong exact name does more harm than a plain word.
- But take the exact name when you know it. A car called `vehicle` teaches the model to be unsure about cars.
- `three_wheeler` has a class of its own now. `van`: a box on wheels for people or goods up to the size of a Hiace. `truck`: lorries of each size, also small ones with an open
  back. A car with an open back is a `truck` too. A rider and the motorcycle are two boxes: `person` and `motorcycle`.
- `sign_warning`, `sign_order`, `sign_direction`: draw them if you like. They are trained as `road_sign` until there are 400 of each.
- `kerb`: only a clear kerb stone edge near the car. `barrier`: wall, fence, rail or gate near the car, only the part that could be hit. `pole`: also posts and thin trees at the road.
  `pothole`: also broken road. `speed_hump`: the whole hump. `traffic_light`: the box with the lamps.
- `unclear`: when you cannot even tell which plain word fits. It is painted over in training and test.
- Nothing there: the label file must exist and be empty. Such pictures matter, they prevent false alarms.
- **Your own car is not an object.** Its drawing in the view from above is not one either.
- After a picture is right, add its name without `.jpg` as a line to `data/labels/checked.txt`. Only these pictures are used.
```
python -m radar_train check-labels
```
If labelImg stops with a `TypeError`, it does not fit this Python; run it with Python 3.9, or take another tool that writes YOLO text files with this class list.
`FAULT` must be repaired. `LOOK` means that a tag from the car and the boxes do not fit; look again, either may be wrong.

## 5b. The first round: a large model, and sheets instead of labelImg **[PC for training]**
For many strips at once. D-FINE-X (Apache 2.0, the file trained with COCO only: `dfine_x_coco.pth`) suggests, and the checker sees six strips on
one sheet and writes only what is wrong.
```
python -m radar_train moments --videos E:/nexus-trial-videos --trial car1 --each 6
python -m radar_train suggest
python -m radar_train look --source D-FINE --weights dfine_x_coco.pth
python -m radar_train join
python -m radar_train sheets
python -m radar_train apply --show
```
- **Write `data/split.json` before `sheets`**, `{"sessions": {"car1-20260101-120000": "test", ...}}` with `train`, `val`, `test`. The test part comes on the first sheets.
  `day_test` is a second test part whose drive is also in the training, the end of a long drive after a gap. It is weaker proof and is reported apart.
- `moments --keep-still` also takes pictures in which nothing has moved. For the test part take regular moments with it, all four views:
  hard cases alone say nothing about a normal drive. `why` in `crops.jsonl` says `regular` or something else.
- `look` keeps all answers in `data/looked`, `join` puts them together with those of `suggest`. **Where the two disagree about the name, it takes the plain word.**
  Rare names of COCO that make no sense here, such as train or elephant, become the plain word too.
- Only these classes: person, bicycle, motorcycle, three_wheeler, car, van, truck, bus, vehicle, animal, object, unclear. `object` is here only something that can be moved or stands in the
  way: cone, bin, barrier post, big stone. Poles, kerbs, walls and signs are not labelled in this round, so **a model must not be trained with these classes from these labels**.
  People inside vehicles and the own car are not labelled. Rider and two-wheeler stay two boxes.
- Neither model knows three-wheelers and vans. A box that could be one has a mark, such as `7 VH?3W/V`. With `data/named.jsonl`, lines like `{"id": "...", "box": [...], "name": "van"}`
  for some hundred vehicles **of the training part**, `names` learns to suggest these names, too. `nothing` is a name as well, for walls and shadows, and `cycle` for a motorcycle
  that looks like a car to the large model. It prints how often it is right.
- `sheets` writes `sheet-0012.jpg` with boxes, `sheet-0012-plain.jpg` without, because boxes hide things, and `sheet-0012.json`. Sheets that are there never change.

The corrections, `data/corrections/sheet-0012.json`:
```
{"sheet": 12, "checker": "name", "strips": {
  "1": "ok",
  "2": "drop",
  "3": [["delete", 4], ["rename", 5, "van"], ["move", 2, [0.10, 0.35, 0.18, 0.60]], ["add", "car", [0.40, 0.30, 0.50, 0.50]]],
  "4": "ok", "5": "ok", "6": "ok"}}
```
- Each strip must be there. `drop` is for a useless strip. A box is left, top, right, bottom in shares of the strip; the rulers of the sheet without boxes show them.
- `apply` refuses a wrong number, a class that does not exist, a box that is doubled or far from the one it moves, and says where. With `--check` it writes nothing. `--only 12` takes one sheet.
- An added or moved box that nearly fits one that the large model had seen, but was not sure of, takes its edges. A last word `"exact"` stops that.
- `--show` draws the sheets as they are now into `data/corrected`. **Look at them.**
- `labels/checked_by.jsonl` says who checked each picture, and how.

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
- `prepare` makes strips of 480x160, as soft as those that the app gives to the network. `--form stretch` is for views from the screen: 416x416, stretched.
  One model learns one form. `package` writes `fit=letterbox` for strips, because such a model has only seen true shapes, and `fit=stretch` for the other form.
- `--classes round`: the model learns only the 11 classes of the sheets, see 5b. Use it for labels from sheets: with all 27 classes it would learn that poles, kerbs and signs are nothing.
- `--heads none` needs no step `blur` and changes nothing. Only for pictures that never leave the PC, and say so in the model card.
- `--heads large` needs no step `blur`. It blurs a head only when it could be recognised in the small strip (a person of half its height or more). The usual `all` blurs each head in the large
  picture. **With it the model unlearns people:** it takes the blurred field as the sign of a person, and the app never shows it one. Use it only when the pictures must be given to somebody. See "What has been run".
- Only the training pictures are blurred and painted over. What is measured stays as the app sees it, else the numbers would be too good.
- `--parts train val` leaves the test part away until it is needed.
- A class with fewer than 100 boxes in the training part, or from fewer than 5 drives, is **trained as its plain word** (`van` as `vehicle`, `cat` as `animal`, `pothole` as
  `object`). `prepare` names these classes; `--fewest` and `--fewest-drives` change the numbers. So the model does not guess a name that it has hardly seen.

## How many examples
Boxes that a person has checked, estimated. Only the test report decides.

| Class | About | Why |
|---|---|---|
| person, motorcycle, three_wheeler, car | 1500 each | They matter most and look different from each side, near and far, by day and night. Three-wheelers are not in the start weights |
| bicycle, van, truck, bus, dog, cow | 600 each | The start weights know most of them; vans and lorries differ here from the ones they know |
| vehicle, animal, road_sign, object, traffic_light, cone, pole, kerb, barrier, pothole, speed_hump | 400 each | Few forms, or new to the network. Poles, kerbs and walls are on nearly each picture, so this is quick; potholes and humps are flat and hard to see, so this is the least |
| stop_sign, train, cat, elephant, horse, sheep | 300 each | Rare here. Until then they stay `road_sign`, `vehicle` or `animal` |

- From at least 10 drives for each class, better 20, a third of it at dusk or night, some with rain. A hundred boxes of the same parked lorry count as one.
### What the first videos hold
26 files, a bit more than an hour, one car, one day; a moment every 8 s while something moved. 190 of the 218 moments were looked at by eye, all four views together.
About 45 of them are parked, without traffic, and 26 are one stop at the roadside. Each thing is counted once for each moment, so a parked one counts many times.

| Seen | Times | Remark |
|---|---|---|
| three-wheeler | about 110 | 26 of them are one and the same, parked behind the car |
| van | about 55 | |
| lorry, also small ones | about 45 | one container lorry in 5 moments |
| bus | about 50 | |
| dog | 9 | about 4 dogs; 6 times the same one |
| bicycle | 6 | |
| traffic sign | about 8 | mostly yellow warning signs, small; no sure stop sign |
| traffic light | 7 | all at one crossing |
| cow, cat, elephant, horse, sheep, train, cone, speed hump | 0 | |

Cars, persons and motorcycles are plenty. **Too rare now:** all animals, signs, traffic lights, bicycles, cones, potholes, speed humps, trains; and there is no drive at night.
These would be trained as their plain word. **And all the traffic comes from one single drive**; the other four sessions are parked. For a name of its own a class needs 5 drives,
and without other drives there is no honest test. So a training with these videos alone makes no sense, not even for three-wheelers.
**To record next:** ten more drives on other roads, three or more of them after dark, some in rain, and roads with cows, dogs, road works and speed humps.

- Together about 3000 checked pictures. Also 500 with nothing in them: they prevent false alarms.
- A model of one car and one street works for that car and that street only.
- Lanes are lines, not boxes: `python -m radar_train lanes` draws them on the front and rear strips into `data/lanes`, `lanes --check` counts them.
  This is a task of its own. No model learns them yet; 300 pictures are enough to measure whether a way of finding lanes is right.

## 7. Train [PC for training]
```
python -m radar_train start-weights --weights yolox_nano.pth
python -m radar_train train --weights runs/start.pth --name first --freeze first --epochs 40
```
`yolox_nano.pth` comes from the YOLOX releases page. `start-weights` keeps what it knows about our classes. Three-wheeler and van begin as a copy of car, vehicle of truck,
animal of cow, road_sign of stop sign; what is in no published class, such as cone, pole, kerb, pothole, begins at zero.
With `--scratch --freeze none` instead of `--weights` nothing published is used (see licences), but then far more pictures are needed.
- Network and loss are those of YOLOX, the loop is ours (`train.py`): all pictures lie on the graphics card and are changed there (`augment.py`), so there are no helper programs.
- `--freeze`: `always` keeps the part that sees shapes as it was after 118000 photos, `first` for the first fifth of the time, `none` never.
- The answers are the mean of the weights of the last epochs. In the last 15 % the pictures are only mirrored and a bit brighter or darker.
- Pictures with something rare come up to three times as often. `--mosaics 0.5` puts four strips together in half of the batches.
- `--minutes 25` ends in time: the plan of the learning rate is shortened, not cut off.
- `blend --start runs/start.pth --weights runs/first/last.pth --share 0.75 --out runs/first-75/last.pth` goes a part of the way back to the start weights. What the few pictures did not
  show, such as cows, is remembered better so.
- `runs/NAME/last.pth` are the weights, `training.json` the loss of each epoch.

## 8. Export, compare and test [PC for training]
```
python -m radar_train to-onnx --weights runs/first/last.pth --name first
python -m radar_train calibrate --radar .. --models present/yolox_nano.onnx runs/onnx/first/radar.onnx --weights runs/first/last.pth --out runs/first-even/last.pth
python -m radar_train to-onnx --weights runs/first-even/last.pth --name first-even
python -m radar_train measure --radar .. --models present/yolox_nano.onnx runs/onnx/first-even/radar.onnx
python -m radar_train prepare ...                                              (now with the test parts)
python -m radar_train measure --radar .. --models present/yolox_nano.onnx runs/onnx/first-even/radar.onnx --parts test day_test --final
python -m radar_train predict --model runs/onnx/first-even/radar.onnx
python -m radar_train report
```
- `to-onnx` writes `radar.onnx` and `labels.txt`. The file has the same steps inside as the published one. It also makes the sizes free, as the app needs it, and compares the answers
  of both forms on validation pictures and stops if they differ.
- `start-weights` and `to-onnx` need torch 2.5 or later.
- `calibrate`: the limits of the app are fixed, so a model that is always surer sees more and also has more wrong boxes. This moves one number of the new model until it has no more
  wrong boxes than the present one, in no light of the validation part. Only then the numbers of things seen can be compared.
- `measure` compares models by what **the app** makes of their answers. It compiles the Java classes of the folder `--radar` and asks them: names, riders, own car, doubles, objects that are
  in the way, and the real limits. So a model with 80 classes and one with 11 can be compared. The first model is the present one; copy it with its `labels.txt` into a folder of its own.
  It prints which one is the best by a fixed rule, see `choose` in `measure.py`, and writes `runs/measured/val.md`.
  The rule: near people on foot not worse in any light that has at least 20 of them; riders, two-wheelers and vehicles better, also when whole minutes are taken by lot; no more wrong
  boxes by day, at dusk or by night.
- The test parts can be measured once: `--final`. Everything must be decided before.
- `free-shape --model a.onnx --out b.onnx` lets a finished file take pictures of each size, without any library. The published model in the app was changed with it.
- `predict` tests the exported file with the library of the app, so exactly what the app will run.
- `runs/report.md`: misses for each class, view, light and speed, with the rate that is still possible for so few objects.
  "Only the plain word" (a lorry called vehicle) is counted apart from a wrong name.
  "Near" is counted as in the app: a dog counts as near with a smaller box than a person.
  `data/misses.txt` (private) lists the pictures with misses.

If the split has a `day_test`, `prepare` writes this part, too, and `predict` and `report` take only the real test part.

The report counts single pictures. The app follows objects over several pictures and warns by its own rules, so a drive test is still needed.
**Do not publish** when people near the car are often missed. More labelled pictures of exactly these cases help most. After looking at the
test part for improvements, it is no longer a fair test: collect new test sessions.

## 9. Put it into the app
A class that was trained as its plain word also stands under this word in `labels.txt`, so the app does not believe that the model knows it.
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
| OpenCV | reading videos, `suggest`, `lanes`; also needed by YOLOX | Apache 2.0 |
| PyTorch, torchvision | training | BSD-3-Clause |
| D-FINE, code and `dfine_x_coco.pth` | suggestions, `look` | Apache 2.0 for the repository; nothing separate is stated for the weights. Not the `obj365` and `obj2coco` files |
| YOLOX, code and published weights | training, suggestions | Apache 2.0 for the repository; nothing separate is stated for the weights |
| pycocotools | needed by YOLOX | BSD-2-Clause |
| onnx, ONNX Runtime | export; ONNX Runtime also in the app | Apache 2.0, MIT |
| labelImg | drawing boxes | MIT |
| COCO, only inside the published weights | start weights, suggestions | annotations CC BY 4.0; the pictures belong to their authors, under various Flickr licences |

Check them again before publishing; packages that these need have licences of their own.

**Open question for the owner:** the published YOLOX weights were trained with COCO, and some COCO pictures have licences for non-commercial use.
Weights like these are widely used, but whether that is free of doubt is not settled. If it must be, train with `--scratch`,
leave out `prelabel`, and write "none" for the start weights in the model card.

## What has been run
- Run: all unit tests, with Python 3.12.10, numpy 2.4.6, Pillow 12.2.0 and OpenCV 5.1.0 on Windows, with drawn pictures and small made-up ZIP files.
- Run once: import up to `prepare` with ZIP files that the recorder's own code had written on a PC, with drawn pictures; and the import of such an
  export of 4 GB with 15000 pictures in four parts, about 2 minutes.
- Run with real videos of one car (about an hour, 26 files): `moments --each`, `suggest`, `start-labels`, `next`, `count`. The notes of Radar were not there yet, so `moments --log`
  has only run with made-up lines.
- Run for the first round, with about six hours of video of one car on three days (126 files): `moments --each 3 --keep-still`, `suggest`, `look`, `names`, `join`, `sheets`, `apply`,
  with torch 2.11 and a laptop card with 6 GB. `look` took about 0.7 s for each strip while other programs were running. 2887 strips were chosen from 28016, without near doubles except in the regular part.
- `names`, learned from 811 things that were named by eye, mostly hard cases, and tested with other videos than it had learned from: 74 of 74 things that it surely called three-wheeler were some,
  but it was that sure of less than half of them; at the limit that `join` uses about nine of ten are right. Vans stay hard: 34 of 66 found.
- Two sheets (12 strips) were corrected as a trial: 46 changes for 92 suggested boxes. So the suggestions alone are not good enough for training.
- Run with torch 2.11, onnx 1.24, onnxruntime 1.32 and a laptop card with 6 GB: `start-weights`, `train`, `blend`, `to-onnx`, `calibrate`, `measure`, `predict` and `report`.
  An epoch of 2000 strips took 26 seconds with two trainings side by side, each with 0.7 GB on the card and a batch of 16.
- Windows 11 slows programs without a window down. The steps switch this off for themselves (`full_speed`); else a training takes about eight times as long.
- A trained model gives many people on foot a small score for a two-wheeler. With `YoloxOutput.WEAK` = 0.05 the app then calls half of the surely seen ones BICYCLE or MOTORCYCLE. With 0.3 for
  a model of ours it does not, and riders are seen as often as before. The published model needs its 0.05.
- **First round, 1868 strips, all heads blurred: no model was good enough, so the published one stays.** On 431 validation strips, with as many wrong boxes (23 for 100 strips), the best of six saw
  81 instead of 47 % of the near riders and 61 instead of 37 % of the near vehicles, but only 6 instead of 24 % of the near people on foot. The others saw 3 to 16 % of them.
  The cause was the blur: with the heads blurred as in the training the same model found 64 % of these people, with clear heads 6 %; the published one 13 and 30 %.
  Making the blurred fields smooth and putting others where nobody is did not help.
  The test parts were not used.
- **Second round, the same strips with clear heads: better at finding, but still not good enough, so the published model stays.** One of four models was chosen on validation, where it passed the
  whole rule, and was then measured once on the test parts. Near things seen and wrong boxes for 100 strips, published model and ours, each with the limits of the app:

  | | On foot | Riders | Two-wheelers alone | Vehicles | Wrong boxes |
  |---|---|---|---|---|---|
  | Dusk, 170 strips | 24, 27 % | 16, 48 % | 5, 19 % | 22, 40 % | 20, **32** |
  | Night, 197 strips | 7, 9 % | 14, 69 % | 1, 14 % | 9, 26 % | 24, 23 |
  | Day, 134 strips of a drive that is also in the training | 10, 10 % | 61, 86 % | 10, 26 % | 42, 63 % | 34, **54** |

  More wrong boxes at dusk and by day are against the rule. On validation there had been none, so 431 strips of so few drives are not enough to set how sure a model may be.
  These test parts are used up: another round needs new drives for its test, and more drives for validation.
- **Never run:** the window of `lanes`; labelImg; the import of an export from a car; `prelabel`; `package` with a model of our own.
- The numbers for training length, learning rate and amount of pictures are estimates.
