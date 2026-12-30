# NexusRadar

<p align="center">
  <img src="docs/pictures/logo.svg" alt="NexusRadar" width="180" />
</p>

<div align="center">

<b>Extra hints from the cameras of your car, on the Android player it already has</b>

[![Android](https://img.shields.io/badge/Android-8.0%2B-6A2FD6)](#what-you-need)
[![No internet](https://img.shields.io/badge/internet-not%20used-6A2FD6)](#why-nexusradar)
[![License](https://img.shields.io/badge/license-Apache%202.0-B07CFF)](LICENSE)
[![Status](https://img.shields.io/badge/status-early%20development-orange)](#good-to-know)

[Quick start](#quick-start) / [What you get](#what-you-get) / [Why NexusRadar](#why-nexusradar) / [Guides](#documentation) / [Download](https://github.com/NexusSmartAI/nexus-radar/releases)

</div>

## Description

NexusRadar is a free, open source app for Android car players. It uses the cameras that are there, from one reversing
camera to a 360 system, shows their pictures and tells you what it notices.

> **It is only an aid.** It can miss things, react late or be wrong. No alert never means that the way is clear. Always
> look around yourself.

**This is early development. Do not rely on it.**

- It has **not been tried in a car**, on a car player or with a real camera yet.
- People, vehicles and animals are looked for with a **small general model** that was not made for car cameras. It misses
  things and sees things that are not there. [What we know about it](models/MODEL_CARD.md).
- **Test your reversing camera first.** Radar may use the same camera. If the reversing picture is late, black or missing
  while Radar runs, remove that camera in Radar and test again, or do not use the app.

## Quick start

Only while parked.

1. Download the signed APK from the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases) and copy it to
   a USB stick.
2. Open it with the file manager of the player, and allow that app to install others if Android asks.
3. Play Protect may ask or warn, because the app does not come from the Play Store and Google does not know it. We cannot
   switch that off. Go on only if the file is from the page above and you trust it, or build the app yourself.
4. Open **NexusRadar**, read the first notice and tap **Agree and start**. On a player with its own 360 app and recorder that is
   the only tap: after Android's questions Radar starts and reads the recorder's video from the USB stick. On other players you choose next where the pictures come from: the recorder's video, or the cameras after a warning.
5. There tap **Start** on **Live**. Then do the [reversing camera test](docs/TEST_ON_CAR.md#5-reversing-view-the-most-important-test)
   before you drive.

Every step in detail: [guide](docs/GUIDE.md).

To build it yourself you need JDK 17 and the Android SDK 35 with build-tools 34.0.0:

```sh
./gradlew testDebugUnitTest
./gradlew :radar-app:assembleDebug
```

The debug APK is in `radar-app/build/outputs/apk/debug`. More: [build and sign](docs/GUIDE.md#build-and-sign).

<table align="center">
  <tr>
    <td align="center" colspan="2">
      <img src="docs/pictures/car-view.png" width="540" alt="Drawing: a car from above with four glowing cones. A person and a car in front, a vehicle on the left, a motorcycle on the right and another vehicle behind, each as one figure seen from above" />
      <br /><i><b>The car from above</b>: the normal display</i>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/pictures/live-boxes.png" alt="Drawing of the Live screen: a large picture of the road with a box and a name around each thing, an amber warning about a vehicle in front, four small pictures and the tools" />
      <i><b>Live</b> with the camera pictures: one alert at a time, and the tools</i>
    </td>
    <td align="center" width="50%">
      <img src="docs/pictures/car-from-above.svg" alt="Drawing of a car from above with four cameras and the ground that each of them watches" />
      <i><b>Views</b>: what each camera is for. * experimental</i>
    </td>
  </tr>
</table>

<p align="center"><sub>These are drawings, not screenshots.</sub></p>

## What you get

Written, but so far tried only in tests on a PC. These work with ordinary image processing:

- **Your car from above**, with a cone of light for each side that is watched and one figure for each thing that Radar noticed. A side that is not watched looks clearly different. The places are rough.
- **Your cameras on one screen.** One large live picture with a box and a name for each found thing, or all of them side by side.
- **Something moved near the car**, while you stand. It needs the speed from GPS, so it does not work without reception.
- **Lines of your lane**, thin, on the front picture of the recorder, and, if you switch it on, a warning when you leave the lane over 60 km/h.
  It needs GPS and good paint. It is silent with the turn signal only if the player tells Radar the signal.
- **Camera trouble.** A lens that is dirty, covered or dazzled, a frozen picture, a lost camera. One sign and one tone when there is no picture at all.
- **Three more places to see it.** A home screen widget, a small floating window, and a live panel inside launchers that
  support it.

**Experimental**, because they need the detection model:

- a symbol on each person, vehicle or animal that is found: walking person, bicycle, motorcycle, car, bus, lorry, train, dog,
  cat, cow, horse or sheep. When it is not sure which one, the plain word Vehicle, Animal, Road sign or Object;
  a three-wheeler is a Vehicle until a model is trained for it
- people, animals and vehicles close to the car, and crossing traffic while reversing
- a vehicle beside you, and traffic from behind before you open a door
- the car ahead: it has driven off, you close in fast, or you are too close

All features with their cameras and speeds: [feature table](docs/GUIDE.md#features).

## Why NexusRadar

- **Honest.** Each feature says whether it works now, waits, needs set-up, is stopped or is not possible, and why. Radar
  never says that the way is clear.
- **Private.** The app has no internet permission, and the build stops if a library brings one. Pictures are not recorded or saved. Another app gets them only if you
  allow it, or if you add the widget.
- **Leaves the 360 app alone.** On a player with such an app Radar never opens a camera. It reads the video of the recorder instead. On an unknown player it opens none before you have read a warning and allowed it.
- **Reversing comes first.** Radar closes its cameras when it notices that another app uses one, and waits for your tap.
  It cannot notice every reversing view, so test yours.
- **For any car.** No root, no Google services, no account and no advertising.
- **Hands off the car.** It never brakes, steers or controls anything.

## What you need

- A car player or other device with Android 8.0 or newer.
- A recorder of the player that writes the four 360 views to a USB stick, or at least one camera that Android gives to apps, or a 360 picture that is visible on the screen. Many players keep their
  360 cameras for their own app. Radar can then try to read a part of the screen, but some players show that part as black.
- GPS with reception. Without it, only the camera trouble notices, the pictures and the symbols work by themselves.

## Documentation

#### Using NexusRadar

- [Guide: install, set up, all features, limits](docs/GUIDE.md)
- [Test in the car](docs/TEST_ON_CAR.md)
- [Privacy](docs/PRIVACY.md)

#### How it is made

- [Architecture](docs/ARCHITECTURE.md) and [specification](docs/SPEC.md)
- [Show the panel in your launcher](docs/LAUNCHER_API.md)
- [The model](models/README.md), [its limits](models/MODEL_CARD.md) and [how to train one](training/README.md)
- [Contributing](CONTRIBUTING.md) and [security](SECURITY.md)

## Good to know

- Nobody knows yet how fast, how hot or how reliable Radar is on a real player. All limits for alerts are first estimates.
- Many players can open only one or two cameras at once. The cameras then take turns, and a resting camera sees nothing.
- The floating window could cover a reversing view that Radar cannot notice. Test this before you use it.
- Our sister project [NexusDrive](https://github.com/NexusSmartAI/nexus-drive) is a launcher for car players. Radar does not
  need it. A launcher shows the live panel only if its version supports it, and only after you allow it.
- Texts are in English only so far.
- When you report a fault, do not post your location or pictures with licence plates or people.

## License

Copyright 2026 Prasad Madusanka, Gampaha, Sri Lanka. [Apache License 2.0](LICENSE), without any warranty. See also [NOTICE](NOTICE). In the app: **Settings**, **About and
notices**, **Read the licences**. The app also contains ONNX Runtime (MIT, Microsoft) and
YOLOX-Nano (Apache 2.0, Megvii).

Developed and maintained by [Hades Vault - Sri Lanka](https://hadesvault.com)
