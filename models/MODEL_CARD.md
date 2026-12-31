# Model card: YOLOX-Nano, the published one

A small general detection model, run with ONNX Runtime. It was made and trained by Megvii, not by us. **We changed the file:** the size of the picture, 416x416, was taken out of
it, so that the app can choose one. No weight and no step of the network is changed; see "The changed file" below.

**It misses things, and it sees things that are not there.** It gives extra hints and never means that the way is clear or safe. Do not use it to
control a vehicle. In NexusRadar it is **experimental**: it was tried in one car only.

| | |
|---|---|
| Source | `yolox_nano.onnx` of the release 0.1.1rc0 of [YOLOX](https://github.com/Megvii-BaseDetection/YOLOX) |
| Trained with | [COCO](https://cocodataset.org), 80 classes of everyday photos |
| Licence | Apache 2.0, `assets/detector/yolox_license.txt`. Nothing separate is stated for the weights |
| Accuracy | about 26 % mAP on COCO, as its makers state. That is low; bigger models reach twice as much. Not checked by us |

## Classes that Radar uses
person, bicycle, car, motorcycle, bus, truck, train, dog, cat, cow, horse, sheep, traffic light, stop sign. Bird, elephant, bear, zebra and giraffe only count as "Animal".
The others of the 80 have no name here. When the model is sure that there is a thing (object value 0.5 or more) but gives all classes above together less than 0.25, it is an "Object",
and it is only shown when it stands low, near and in the way.

## Exact name or plain word
The model is often sure and wrong about which vehicle it sees, so an exact name needs a proof. Else the plain word is shown: **Vehicle**, **Animal**, **Road sign**, **Object**.
- `Naming`: the values of a group are added up, and the sum decides that something is there. The exact name needs 70 % of that sum. Between car and two-wheeler: Vehicle, with the careful limits.
- `SizeProof`: a car must be at least 8 degrees high in the view, at most 1.65 m high and 4.2 m long, lower than 0.85 of its width, and its own value 0.7 or more. A bus must be at least 2.2 m high and 3 m wide with a value of 0.85, a lorry 2.6 m high, both with a score of 0.5.
  A cow or horse must be 1.2 m high, and a sheep or elephant is always "Animal". "Train" is never said: all long ones were walls. A "person" over more than 0.8 of the view is a wall: Object. A traffic light or sign must hang above the horizon and be seen twice.
  Vehicles over more than 0.6 of the view need 0.15 more, because they are mostly walls, shops or the road. The sizes come from the angles in the straightened view and are rough. All this is left out as soon as a model has the classes `van` and `three_wheeler`.
- `Name`: an exact name of a vehicle needs two looks that agree. It goes away after clearly more doubt, or as soon as the measured size speaks against it. A thing that looked like a two-wheeler once keeps the careful limits for some looks.
- `Track`: walls and pillars are called elephant, bear, zebra or giraffe, with values up to 0.89, and stay so as long as the car stands there. After 10 s at the same place such an "Animal" is only an "Object": it keeps its mark, wherever it stands, and warns of nothing.
  When it moves it is an animal again. Dogs, cows and all other animals are not touched by this. Tested with made-up looks only: neither a real elephant nor such a wall was found in our recordings; the player had reported it.
- `InTheWay`: an Object is only shown up to 2.5 m before or behind the car and in its way, or up to 1.8 m beside it, and never over more than 0.6 of the view.

## Limits
- It was **not trained with pictures of wide-angle car cameras**, 360 systems or pictures taken from the height of a bumper. It is much worse there; numbers below.
- **No three-wheeler** in its classes. It is shown as Vehicle, rarely still wrongly as a car, a bus or a lorry, or not at all.
- **No van** either, and **no cones, poles or kerb stones**, so the feature for low obstacles does not work.
- Small, far, cut off, dark or blurred objects are often missed. So are people who are partly hidden, lie down or carry big things.
- Animals are mixed up: a deer can become a cow or a horse, and other animals of the forest can become any of the animals above.
- **Road signs are practically never found.** At a limit of 0.4 "traffic light" came 7 times in one drive (four views, one picture a second), and none was clearly one: a person at the roadside, a small vehicle with its lamp on, a board. In 28900 views the present rules show no sign at all. How many real ones were missed was not counted. This needs training.
- At night it finds clearly less, see the table by light below. Nothing is known about rain, dirt on the lens or infrared light.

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

## Pictures of a real car
Recordings of the four cameras of one car by day (960x540 each, wide-angle), one drive: 265 moments, 1060 views. On a PC, only the network, one picture at a time. Compared with
**reference boxes that the same network made** from much bigger pictures (960x544 to 1408x640, also mirrored; at least two had to agree). All near vehicles and all doubtful boxes were
checked by eye. So things that this network never sees are **not** counted as missed, and the real shares are lower. Part of the reference comes from straightened pictures; of the near objects that the big pictures
found also without that, the old input finds 43 % and the new one 75 % (score 0.5).

"Near" is a height of at least 12 degrees: 268 persons, 55 cycles, 463 vehicles; "middle" 5 to 12 degrees. Wrong ones per 100 views, near size. Work compared with 416x416.

| Input | Least score | Work | Near found (persons, cycles, vehicles) | Middle found | Wrong |
|---|---|---|---|---|---|
| 416x416, whole picture, **as before** | 0.5 | 1.00 | 29 % (20, 27, 35) | 7 % | 10.6 |
| the same | 0.35 | 1.00 | 41 % | | 25.9 |
| 512x288, whole picture | 0.5 | 0.85 | 35 % | | 15.0 |
| 416x256, whole picture | 0.5 | 0.62 | 29 % (20, 25, 35) | 7 % | 11.3 |
| 320x192, whole picture | 0.5 | 0.36 | 19 % | | 4.4 |
| 448x128, straightened | 0.5 | 0.33 | 60 % (50, 65, 65) | 23 % | 1.7 |
| 512x192, straightened | 0.5 | 0.57 | 67 % | | 2.3 |
| 480x160, straightened | 0.5 | 0.44 | 66 % (57, 75, 70) | 26 % | 2.7 |
| **480x160, straightened: now** | **0.4** | 0.44 | **75 %** (65, 87, 80) | 37 % | 4.8 |
| the same | 0.35 | 0.44 | 79 % (69, 87, 85) | 44 % | 6.1 |

- **Straightened** means: `WideView` makes an upright strip of 176 degrees out of the picture. That helps more than any bigger input, because in the picture itself people lean and are bent.
- "Number of alerts" gives the score 0.65, 0.5 or 0.4. In a straightened view 0.1 less is enough. That still gives half as many wrong near ones as before; small wrong ones, below 12 degrees, rise from 0.5 to 1.8 per 100 views.
- The whole engine of the app on 532 of these views: near found 75 %, wrong 5.6 per 100 views, old input on the same views 30 % and 10.3.
- No reported train was real (walls, fences), so a train needs 0.3 more and is never called one.
- The own car stands in the pictures of the left, right and rear cameras and was found in about every fifth view. Boxes at just these places are left out (`WideView.ownCar`).
  Something real that lies fully inside this area is lost too.
- The own tail lamp in the lower left corner of the rear view, and the corners at the mirrors, were called Person (9 of 181 marks). Two narrow corners more are left out for a Person: that removed 8 of the 9 and none of 109 real people and 44 riders; of new marks 2 of 3, and none of 81 people and 19 riders. Who is lower than about 1.2 m and stands exactly there is not seen in this view.
  The lamp was seen at the left edge only, so the other corner stays watched. These corners fit the first car.
- Three-wheelers were counted as vehicles; the model calls most of them car, bus or truck. **They have no name of their own, and with this model they cannot get one.** That needs a model trained with pictures of them.

### The names
26 recordings of the same car, by day and at dusk, a look every half second: 7225 moments, 28900 views, with the real classes of the app from the values of the network to the shown word. "Before" is the version without plain words.
Reference: 504 things that the network had called car, bus or truck, **named by eye by one person**, without the unclear ones. What the network never sees at all is not counted, so the real shares are lower.

| By eye | Things | Found: before, now | Exact name right: before, now | Plain word now | Wrong exact name: before, now |
|---|---|---|---|---|---|
| car | 74 | 71, 72 | 71, 26 | 46 | 0, 0 |
| pickup | 6 | 6, 6 | 5, 0 | 6 | 1, 0 |
| van | 69 | 65, 67 | - | 63 | 65, **4** |
| three-wheeler | 60 | 52, 57 | - | 57 | 52, **0** |
| bus | 100 | 91, 98 | 62, 18 | 78 | 29, **2** |
| lorry | 65 | 56, 57 | 45, 10 | 47 | 11, **0** |

- **How often a shown exact name of a vehicle is wrong**, each class counted as often as it comes: 44 % before, about 10 % now (Car 13 %, Bus and Lorry none of 28 here). In another 117 marks with an exact name about 14 were wrong (12 %).
  **So about one of nine is still wrong**, mostly a van called Car, now and then a van or lorry called Bus, or a three-wheeler. The rules were made with these same recordings; elsewhere expect worse.
- The price: most cars, buses and lorries are only a Vehicle. A name of a near and clear one comes most often from the side.
- A mistake that the model repeats stays as long as the thing is seen, which can be many seconds. Voting helps only against single mistakes.
- **Wrong marks** in 10108 views of the drive. 384 marks before and 379 now, without Object, were picked by chance and looked at, from about 350 moments each: 23 before and 12 now had nothing or the own car under them, and about 1 and 3 more were unclear. With 111 marks for each 100 views before and 123 now this is about **6.6 before and 3.9 now for each 100 views**.
  Left: shops and filling stations as Vehicle, a green pillar and a stall under a tree as Person, and rarely the corner of the own car as Person (6 times).
- **Riders:** 38 more marks, nearly all of a rider whose motorcycle was hardly seen; an earlier form of the rules lost them. 53 marks of persons from before are missing now, most of them riders sitting among others at a crossing.
- **Riders called Person:** seen from before or behind, the model is sure of the rider and gives his two-wheeler less than 0.25. In 1800 views by chance, 44 of 181 marks "Person" were riders. A two-wheeler of only 0.05 (`YoloxOutput.WEAK`) at the lower part of a Person now gives him its name:
  20 of the 44 are right, and 3 of 109 people on foot got a two-wheeler. 0.03 gives 28 and 4, 0.08 gives 17 and 3. On 135 new marks, judged by eye before the rule was tried on them, 11 of 19 riders were right and 2 of 81 people got a two-wheeler. The mark, its place and its warnings stay the same. When three looks in a row see only a person, it is a Person again.
- **Alerts:** Vehicle counts as big as a car, while Bus and Lorry count as 0.7 of it because they look near from farther away. Many buses and lorries are called Vehicle now, so there are more warnings about vehicles: 1067 instead of 888 looks (+20 %). With the persons, where false ones have gone, 1294 instead of 1184 (+9 %).
  This is the careful side on purpose: before, three-wheelers were often called Bus or Lorry, which made the warning later.
- "Object" beside or behind the car: 198 looks on the drive and 2200 with the car parked, without traffic, nearly all the same few things beside it. None gives an alert. **There was no real obstacle on the road in the recordings, so nobody knows how often one is found.**
- On the 1060 views of the table above, with an earlier form of these rules: near found 74 % before and 77 % then (persons 65 and 62, cycles 87 and 85, vehicles 77 and 85), wrong 4.8 and 4.8.
- Over time, 192 sequences of 3 to 12 s with two looks a second, also with an earlier form: an exact name never changed directly into another one (before: 46 times), 2 of 557 things had two exact names one after the other (before: 29 of 503).
  Many begin as Vehicle and get their exact name once.

**These shares are for still pictures, looked at one by one. They are not what the driver sees.** While driving, each view is looked at only now and then, and things move away between two looks.
Measured on a PC with six short scenes of the same drive and the whole engine on a simulated clock: of the near things that the network finds in the picture of this very moment, so many have a box on the screen:

| One look needs | With a box | Boxes with nothing under them |
|---|---|---|
| 60 ms | 61 % | 22 % |
| 150 ms | 55 % | 25 % |
| 250 ms | 42 % | 26 % |

Things that the network misses come on top of that, so the real shares are lower. A box with nothing under it mostly belongs to something that has just gone. 
**On the player itself** (one car, Android 9, eight cores, version 0.4.1 of NexusRadar): one run of the network took 0.2 to 0.29 s, each of the four views was looked at every 1.7 to 2.6 s, and an answer came 0.8 to 0.9 s after its picture was written.
That is slower than all lines of the table above. How often the marks were right was not counted in the car, only on a PC with recordings.

**By light.** Recordings of the same car, 35 minutes in all, played on a PC as version 0.5.0 of NexusRadar works on the player (3.5 looks a second, pictures 0.55 s old, a grey picture each 0.2 s; with one each 0.4 s up to 6 points fewer near things have a mark):

| | Near things that have a mark at a given moment | Marks at a wrong place, for each 100 views |
|---|---|---|
| Day | 53 %, other drives 57 % | 11, other drives 12 |
| Dusk | 39 %, other drives 56 % | 15, other drives 13 |
| Night | 36 %, other drives 34 % | 10, other drives 9 |

A limit of the app was chosen with the first recordings. "Other drives" are 18 minutes of the same car that were not used for that. What is near and what is wrong was judged by the same network on every picture, not by eye.
Things that the network misses come on top here too.
- **Unknown:** rain, dirt on the lens, other cars and other cameras. The lens numbers in `WideView` belong to this set of cameras.

## The changed file
Made with `python -m radar_train free-shape` from the file of its makers, SHA-256 `c789161ed43c8269fcd4e67c67eeeb4e80c622da2eb296a20bc6007bd18a0b7d`. Removed: the notes about the sizes inside.
Changed: height and width of the input and the number of lines of the output have names instead of numbers. At 416x416 both files gave exactly the same 3277 boxes and scores
in 532 pictures (ONNX Runtime 1.32 for PC); the test is `RealModelTest.saysTheSameAsTheOriginal`.

## Files
`assets/detector/yolox_nano.onnx`: SHA-256 `d322428c4c63e70bea2ce05aec8e4551f7764e02721f852857826e787b1b4c3f`
