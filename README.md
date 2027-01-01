# NexusRadar

**Extra hints from the cameras your car already has,** on its Android player. Free, open source, no internet.

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/pictures/radar-normal.webp" />
  <img src="docs/pictures/radar.webp" width="100%" alt="Moving picture with made-up traffic: your car on the road in 3D, with grey vehicles around it. A person steps onto the road, the words say Careful, then Danger, and the road view gets calm again" />
</picture>

<p align="center"><sub>Screens drawn on a PC by the app's own code, with made-up traffic and example data. The lanes of Radar are switched on. <a href="docs/pictures/radar-normal.webp">Still picture</a></sub></p>

<p align="center">
  <b><a href="#install">Install</a></b> &nbsp;·&nbsp; <a href="https://nexus.hadesvault.com/nexus-radar/">Website</a> &nbsp;·&nbsp; <a href="docs/DETAILS.md">Details</a> &nbsp;·&nbsp; <a href="https://github.com/NexusSmartAI/nexus-radar/releases">Releases</a>
</p>

> [!WARNING]
> **Experimental. Only an aid.** Radar can miss things. Always look yourself.

## What you see

<p align="center">
  <img width="270" src="docs/pictures/radar-careful.webp" alt="An amber plate beside the road: Careful, person, front. An amber arc at the front of the white car points to a person" />
  <img width="270" src="docs/pictures/radar-danger.webp" alt="A red plate: Danger, person, front. The person is right in front of the white car" />
  <img width="270" src="docs/pictures/radar-not-watched.webp" alt="The left side is hatched and dotted, with the words Left: Not watched" />
</p>

White is your car. Blue means that Radar has just looked there, not that nothing is there. [All signs](docs/DETAILS.md#what-you-see)

| Camera pictures | Set-up of a recorder |
|:---:|:---:|
| <img width="400" src="docs/pictures/live-boxes.png" alt="A drawn road with a box and a name on each thing, and four small pictures" /> | <img width="400" src="docs/pictures/set-up.png" alt="Four drawn camera pictures and the question: How is the picture divided?" /> |

## What it does

- **Around you:** one figure for each person, vehicle or animal that it noticed
- **Hints:** by picture and sound, for example crossing traffic while reversing
- **Honest:** a side that it does not watch says so
- **Where you want it:** app, widget, floating window, and built into [NexusDrive](https://github.com/NexusSmartAI/nexus-drive)
- **Private:** no internet permission, no recording

## Install

Only while parked. You need Android 8.0 or newer and [cameras that Radar can read](docs/DETAILS.md#what-you-need). With NexusDrive you do not need this app.

1. Copy the APK from the [releases](https://github.com/NexusSmartAI/nexus-radar/releases) to a USB stick.
2. Open it on the player and install it.
3. Open **NexusRadar**, read the notice and tap **Agree and start**.

**Before you drive,** [test your reversing camera](docs/TEST_ON_CAR.md#5-reversing-view-the-most-important-test). [All steps](docs/DETAILS.md#install)

## Honest limits

- Only earlier versions were tried, in **one car**.
- In recordings of that car, earlier versions marked only about half of the near things by day, and a third at night. What you saw was about a second old.
- The lanes are off at first. They need cameras that sit as in that car.
- It measures no distances and controls nothing.

[All limits and numbers](docs/DETAILS.md#state)

## Build

JDK 17 and Android SDK 35.

```sh
./gradlew testDebugUnitTest
./gradlew :radar-app:assembleDebug
```

## More

[Details](docs/DETAILS.md) · [Guide](docs/GUIDE.md) · [Test in the car](docs/TEST_ON_CAR.md) · [Privacy](docs/PRIVACY.md) · [Model card](models/MODEL_CARD.md) · [Model files](models/README.md) · [Training](training/README.md) · [Specification](docs/SPEC.md) · [Architecture](docs/ARCHITECTURE.md) · [Panel for launchers](docs/LAUNCHER_API.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

[Apache License 2.0](LICENSE), without any warranty. With ONNX Runtime (MIT, Microsoft) and YOLOX-Nano (Apache 2.0, Megvii). [Notice](NOTICE)

© 2026 Prasad Madusanka. A project of [Hades Vault - Sri Lanka](https://hadesvault.com)
