# NexusRadar

<p align="center">
  <img src="docs/pictures/logo.svg" alt="NexusRadar" width="180" />
</p>

<div align="center">

<b>Extra hints from the cameras of your car, on the Android player it already has</b>

[![Android](https://img.shields.io/badge/Android-8.0%2B-6A2FD6)](#what-you-need)
[![No internet](https://img.shields.io/badge/internet-not%20used-6A2FD6)](#privacy)
[![License](https://img.shields.io/badge/license-Apache%202.0-B07CFF)](LICENSE)
[![Status](https://img.shields.io/badge/status-experimental-orange)](#state)

[What it does](#what-it-does) / [What it does not do](#what-it-does-not-do) / [Install](#install) / [Build](#build) / [Privacy](#privacy) / [Documents](#documents) / [Releases](https://github.com/NexusSmartAI/nexus-radar/releases)

</div>

NexusRadar is a free, open source app for Android car players that looks at the pictures of your car's cameras and shows
which people, vehicles and animals it has noticed around you.

<p align="center">
  <img src="docs/pictures/car-view.png" alt="The Live page: the road from behind and above, with your white car in the middle of a queue. Grey cars stand ahead and behind, a bus on the left, cars on the right, motorcycles between the lanes, and a person beside the road is a round sign. Around your car lie four blue lines; the right one is paler, because the last look there is longer ago. A dashed outline stands where a vehicle is expected. At the right side: Radar can miss things. Always look yourself" />
  <br /><sub><b>Your car on the road</b>, while it waits in traffic. All of it is an example: nothing here was seen by a real camera. Drawn on a PC
  with the drawing code, words and colours of the app.</sub>
</p>

| In the picture | It means |
|---|---|
| grey body | a vehicle: two-wheeler, three-wheeler, car or van, bus or lorry. In your own lane it is a little brighter |
| round sign above a ring | a person or an animal. The ring is the place |
| wide pale patch | Radar is not sure of the lane. Take it as if it were yours |
| white lamps | it comes towards you. Only while your own car stands, and most oncoming vehicles do not get them |
| blue line around your car | Radar has just looked at this side. It does **not** mean that nothing is there |

**The lanes are off at first.** They are right only in a car whose cameras sit like those of the one car that was measured, and Radar cannot find that out by itself. If yours do, say so under **Settings**, **Lanes and places in metres**.
Without them each thing is drawn at its side of your car, only roughly near or far.

> **It is only an aid, not a collision warning.** It misses things, it can react late, and it can be wrong. When it
> shows no figure and gives no alert, something can still be there. Always look around yourself.

## State

**Experimental. Do not rely on it.** This page describes version 0.5.2.

- **One car.** Versions before 0.5.0 were tried in one car, on one player with Android 9, on several days. What is new from 0.5.0 on (the lanes, the set-up of other recorders and
  much of the detection) was tested on a PC only, with recordings of that car.
- **It is late.** In that car each camera was checked about every 2 seconds, and what the screen showed was about a second old. In that time a car at 50 km/h drives 14 metres.
- **It misses a lot, and is sometimes wrong:**

| In recordings of that car, played on a PC | |
|---|---|
| Near things that had a mark at a given moment | about half by day, a third at night |
| Marks at a wrong place | 9 to 15 for each 100 views |
| Vehicles beside your lane, but drawn in it | up to 2 of 100 |
| Vehicles ahead in your lane, but drawn in another one | up to 4 of 100; within 10 m, while driving, 2 to 5 of 100 |
| Vehicles ahead in your lane, but drawn with "?" | 5 to 15 of 100 |
| White arrows, which are only there while your car stands | 33 of 49 were right |

No person judged these: the reference came from the same detection model and our own calculation, so what the model never sees is not even counted. More: [model card](models/MODEL_CARD.md).

- The other two [ways to get pictures](#where-the-pictures-come-from) have not been shown to work in a car yet, and no recorder but the one of that car was tried.
- Nobody knows yet how it works in other cars, with other cameras, or in rain.

## What it does

- **Shows the road around your car**, seen from behind and above, with one figure for each thing, also when two cameras see it. It shows your lane and one strip on each side, and farther away only what has an alert. The places are guessed from the picture; they are no distances. The lanes need the recorder that Radar knows and
  your word that the cameras sit as in the measured car. Else Radar shows only the side and a rough near or far.
- **Says what it does not know.** A side that is not watched is hatched and says so. A thing of an unsure kind is a Vehicle, an Animal or an Object.
- **Shows the camera pictures**, one large or all side by side, with a box and a name for each thing.
- **Gives hints** by picture and sound: someone or something close to the car, crossing traffic while reversing, a vehicle beside you, traffic from behind
  before you open a door, and the car ahead that drives off, comes near fast or is too close.
- **Notices movement** near the car while it stands, and trouble with a camera: dirty, covered, dazzled, frozen or lost.
- **Draws the lines of your lane** thinly on the front picture of a recorder that it knows. A warning when you leave the lane over 60 km/h is there too, but off.
- **Shows itself in other places:** a home screen widget, a small floating window, and a panel inside launchers that support it.
  It is also **built into our launcher [NexusDrive](https://github.com/NexusSmartAI/nexus-drive)**. Then you do not need this app: remove it, because only one of the two can run.

Each hint works only at certain speeds: [table of all features](docs/GUIDE.md#features).

<table align="center">
  <tr>
    <td align="center" width="50%">
      <img src="docs/pictures/car-reversing.png" alt="The same page while reversing: most of the road is behind the car. The line behind it swells red towards the red sign of a person, and a red plate says Danger, Person, rear. Vehicles stand left and right" />
      <br /><sub>Reversing: a person behind the car</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/pictures/car-alert.png" alt="The same page with an amber line in front of the car, an amber sign of a person, the plate Careful, Person, front, and stripes on the right side that is not watched" />
      <br /><sub>A hint in front, and a side that is not watched</sub>
    </td>
  </tr>
</table>

<p align="center">
  <img src="docs/pictures/live-boxes.png" width="75%" alt="The Live page with a large picture of a road, a box and a name on each thing, and four small pictures" />
  <br /><sub>The camera pictures with boxes and names. The road is a drawing: real pictures look different, and Radar finds less in them.</sub>
</p>

### Where the pictures come from

| Your player | What Radar does |
|---|---|
| It has a recorder and a 360 app of its maker that Radar knows | Nothing to set up. Radar reads the **video that the recorder writes** to its USB stick or memory card, a moment later. It opens **no camera** there, so that it does not disturb the 360 app |
| It has another recorder | You choose **Use the recorder's video** and answer a few questions, see below. Again no camera is opened |
| It gives its cameras to other apps | Radar opens a camera **only after you have read a warning and allowed it**, chosen the camera and confirmed where it looks |
| Its 360 picture is only visible on the screen | Radar can read a part of the screen, if you allow it. Some players show that part as black |

**A player that Radar does not know** counts as one with a 360 app: Radar opens **no camera** and asks first. Choose the cameras only when your player has no 360 picture. Read the
warning: opening a camera beside a 360 app can stop its picture, also while you drive backwards.

<p align="center">
  <img src="docs/pictures/set-up.png" width="75%" alt="The set-up of a recorder: its video with four pictures at the left, and the question How is the picture divided? with eight drawings at the right. The drawing with four parts is marked" />
  <br /><sub>The set-up of another recorder, with drawn camera pictures</sub>
</p>

**The set-up of another recorder** asks how the picture is divided, which side each part shows, and whether left and right are swapped. One to four views in one video work, and one video for each camera.
Radar marks what it has found, but you decide. A side without a view is not watched. [All steps](docs/GUIDE.md#set-up).

Radar cannot look at all views at once. The most important one comes first: the rear while reversing, the front above about 20 km/h, all sides in slow traffic. With the recorder that Radar knows none is
left out for long. Elsewhere a slow player leaves out the sides that matter least at the moment; they are shown as not watched.

## What it does not do

- **It does not say that the way is clear.** It cannot know that.
- **It does not brake, steer or control anything**, and it does not measure distances.
- **It does not follow the road.** Your lane is always drawn straight, also in a bend.
- **It does not find everything.** Its [model](models/MODEL_CARD.md) was made for everyday photos, not for car cameras. It practically never finds road signs, and it does not know poles, cones and kerbs.
- **It does not know every kind.** When it is not sure it says only Vehicle, Animal or Object. A three-wheeler or a van is a Vehicle, and the rider of a motorcycle is sometimes called a Person.
- **It does not work with every player.** Some keep their cameras for their own app, and some recorders write another form of video.
- **It does not replace your reversing camera.** Test that one first, as shown below.

## What you need

- A car player or other device with Android 8.0 or newer and an ARM processor.
- One of these: a recorder whose video can be read while it is written (`.ts`, or `.mp4` in pieces), with one to four views in one picture or one video for each camera; at least one camera that Android gives to apps; or a 360 picture on the screen.
- For the recorder's video: the permission for files, or for photos and videos from Android 13 on. Where Android keeps the video closed all the same, choose
  [the folder of the recorder](docs/GUIDE.md#set-up) yourself. Only Android 9 was tried; the others follow from the rules of Android.
- GPS with reception. Most hints depend on the speed.

## Install

Only while parked.

1. Look on the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases) for version 0.5.2 (about 30 MB). If only older ones are there, [build it yourself](#build): this page does not describe them.
   Copy the APK to a USB stick.
2. Open it with the file manager of the player, and allow that app to install others if Android asks.
3. Play Protect may warn, because the app does not come from the Play Store. Go on only if the file is from the page above and you trust it.
4. Open **NexusRadar**, read the notice and tap **Agree and start**. Android then asks for the files (videos on Android 13 and newer) and the location.
5. With a recorder that Radar knows it now starts by itself. On other players choose next where the pictures come from: the recorder's video, or the cameras after a warning. Do this only while parked.
6. **Before you drive, do the [reversing camera test](docs/TEST_ON_CAR.md#5-reversing-view-the-most-important-test).** If the reversing picture is late, black or missing while Radar runs, remove that camera in Radar or do not use the app.

Every step in detail: [guide](docs/GUIDE.md).

## Build

You need JDK 17 and the Android SDK 35 with build-tools 34.0.0.

```sh
./gradlew testDebugUnitTest
./gradlew :radar-app:assembleDebug
```

The debug APK is in `radar-app/build/outputs/apk/debug`. More: [build and sign](docs/GUIDE.md#build-and-sign).

## Privacy

- **No internet.** The app does not have that permission, and the build stops if a library brings it.
- **No recording.** Radar saves no pictures. The videos of the recorder are only read.
- **No account and no advertising.** Nothing is sent to us.
- Another app gets the pictures only after you allow it, or if you add the widget.
- NexusDrive itself uses the internet for weather and map, also when Radar is built in. Radar gives it no pictures to send.

Every permission: [privacy](docs/PRIVACY.md). When you report a fault, do not post your location or pictures with licence plates or people.

## Documents

- [Guide: set up, all features, limits](docs/GUIDE.md) and [test in the car](docs/TEST_ON_CAR.md)
- [Model card: what the detector can and cannot do](models/MODEL_CARD.md), [the model files](models/README.md) and [how to train one](training/README.md)
- [Specification](docs/SPEC.md), [architecture](docs/ARCHITECTURE.md) and [the panel for launchers](docs/LAUNCHER_API.md)
- [Contributing](CONTRIBUTING.md) and [security](SECURITY.md)

## Licence

Copyright 2026 Prasad Madusanka, Gampaha, Sri Lanka. [Apache License 2.0](LICENSE), without any warranty. See also [NOTICE](NOTICE).
The app contains ONNX Runtime (MIT, Microsoft) and the model YOLOX-Nano (Apache 2.0, Megvii). You can read all licences in the app: **Settings**, **About and
notices**, **Read the licences**.

A project of [Hades Vault - Sri Lanka](https://hadesvault.com)
