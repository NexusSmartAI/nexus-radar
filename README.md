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

[What it does](#what-it-does) / [What it does not do](#what-it-does-not-do) / [Install](#install) / [Build](#build) / [Privacy](#privacy) / [Documents](#documents) / [Download](https://github.com/NexusSmartAI/nexus-radar/releases)

</div>

NexusRadar is a free, open source app for Android car players that looks at the pictures of your car's cameras and shows
which people, vehicles and animals it has noticed around you.

<p align="center">
  <img src="docs/pictures/car-view.png" alt="The Live page: your car from above with four cones of light. A car and a person in front, a vehicle on the left, a motorcycle on the right and a vehicle behind" />
  <br /><sub><b>The car from above.</b> The data shown is an example: nothing here was seen by a real camera. Drawn on a PC
  with the drawing code, words and colours of the app.</sub>
</p>

> **It is only an aid, not a collision warning.** It misses things, it can react late, and it can be wrong. When it
> shows no figure and gives no alert, something can still be there. Always look around yourself.

## State

**Experimental. Do not rely on it.** This page describes version 0.5.0.

- It was tried in **one car**, on one player with Android 9, on several days, with the version before this one. What is new in 0.5.0 was
  tested on a PC, with recordings of that car.
- There each camera was checked about every 2 seconds, and what the screen showed was about a second old. In that time a car at 50 km/h drives 14 metres.
- In those recordings a large part of the near people and vehicles got no mark, and some marks had nothing under them. The numbers are in the
  [model card](models/MODEL_CARD.md).
- All of this was with the video of the player's recorder. The other two [ways to get pictures](#where-the-pictures-come-from) have not been shown to work in a car yet.
- Nobody knows yet how it works in other cars, with other cameras, or in rain. At night it finds clearly less.

## What it does

- **Shows your car from above**, with a cone of light for each side that is watched and one figure for each thing it noticed. The places are rough.
  A side that is not watched is hatched and says so.
- **Shows the camera pictures**, one large or all side by side, with a box and a name for each thing.
- **Gives hints** by picture and sound: someone or something close to the car, crossing traffic while reversing, a vehicle beside you, traffic from behind
  before you open a door, and the car ahead that drives off, comes near fast or is too close.
- **Notices movement** near the car while it stands, and trouble with a camera: dirty, covered, dazzled, frozen or lost.
- **Draws the lines of your lane** thinly on the front picture of the recorder. A warning when you leave the lane over 60 km/h is there too, but off.
- **Shows itself in other places:** a home screen widget, a small floating window, and a panel inside launchers that support it.
  It is also **built into our launcher [NexusDrive](https://github.com/NexusSmartAI/nexus-drive)**. Then you do not need this app: remove it, because only one of the two can run.

Each hint works only at certain speeds: [table of all features](docs/GUIDE.md#features).

<table align="center">
  <tr>
    <td align="center" width="50%">
      <img src="docs/pictures/car-alert.png" alt="The same page with an amber cone in front, the words Careful: Person, front, and a hatched side that says Right: not watched" />
      <br /><sub>A hint, and a side that is not watched</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/pictures/live-boxes.png" alt="The Live page with a large picture of a road, a box and a name on each thing, and four small pictures" />
      <br /><sub>The camera pictures with boxes and names</sub>
    </td>
  </tr>
</table>

<p align="center"><sub>The data shown is an example, and the road is a drawing. Real camera pictures look different, and Radar finds less in them.</sub></p>

### Where the pictures come from

| Your player | What Radar does |
|---|---|
| It has a recorder and a 360 app of its maker that Radar knows | Radar reads the **video that the recorder writes** to its USB stick or memory card, a moment later. It opens **no camera** there, so that it does not disturb the 360 app |
| It gives its cameras to other apps | Radar opens a camera **only after you have read a warning and allowed it**, chosen the camera and confirmed where it looks |
| Its 360 picture is only visible on the screen | Radar can read a part of the screen, if you allow it. Some players show that part as black |

**Does Radar not know your player?** Then it treats it as one with a 360 app: it opens **no camera** and asks where the pictures come from. Choose **Use the recorder's video**
if the player has a recorder. Its picture can hold one, two, three or four views, and you say which side each one shows; a side without a view is not watched. Choose the cameras only when your player has no 360 picture. Read the
warning first: opening a camera beside a 360 app can stop its picture, also while you drive backwards.

With several views Radar cannot look at all of them at once. The most important view comes first: the rear while reversing, the sides in heavy traffic,
the front on an open road. The other views follow; none is left out for long.

## What it does not do

- **It does not say that the way is clear.** It cannot know that.
- **It does not brake, steer or control anything**, and it does not measure distances.
- **It does not find everything.** Its [model](models/MODEL_CARD.md) was made for everyday photos, not for car cameras. It practically never finds road signs, and it does not know poles, cones and kerbs.
- **It does not know every kind.** When it is not sure it says only Vehicle, Animal or Object. A three-wheeler or a van is a Vehicle.
- **It does not work with every player.** Some keep their cameras for their own app, and some recorders write another form of video.
- **It does not replace your reversing camera.** Test that one first, as shown below.

## What you need

- A car player or other device with Android 8.0 or newer and an ARM processor.
- One of these: a recorder that writes its views as one H.264 picture into `.ts` files, with day and time in their names, in the folder `DCIM/Camera` or one that you choose; at least one camera that Android gives to apps; or a 360 picture on the screen.
- For the recorder's video: the permission for files, or for photos and videos from Android 13 on. Where Android keeps the video closed all the same, choose
  [the folder of the recorder](docs/GUIDE.md#set-up) yourself. Only Android 9 was tried; the others follow from the rules of Android.
- GPS with reception. Most hints depend on the speed.

## Install

Only while parked.

1. Download the signed APK (about 30 MB) from the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases) and copy it to a USB stick. If version 0.5.0 is not there yet, build it yourself.
2. Open it with the file manager of the player, and allow that app to install others if Android asks.
3. Play Protect may warn, because the app does not come from the Play Store. Go on only if the file is from the page above and you trust it.
4. Open **NexusRadar**, read the notice and tap **Agree and start**. Android then asks for the files (videos on Android 13 and newer) and the location.
5. With the recorder of a 360 app Radar now starts by itself. On other players choose next where the pictures come from: the recorder's video, or the cameras after a warning. Then tap **Start** on **Live**.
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
