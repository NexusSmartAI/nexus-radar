# NexusRadar: guide

Radar is **only an aid**. It can miss things, react late or be wrong, and no alert never means that the way is clear. It is in early development, has not been tried
in a car, and it recognises people, vehicles and animals only with a small [general model](../models/MODEL_CARD.md). What that means for each feature is in the table [below](#features).

## Install

1. Download the APK from the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases). It is signed. Or [build it yourself](#build-and-sign).
2. Copy it to a USB stick, open it with the file manager of the player and allow the installation. Android may ask you to let the file manager install apps.
3. Play Protect may ask or warn, because the app does not come from the Play Store and Google does not know it. That is no sign that the app is good or bad.
   Go on only if the file is from the page above and you trust it.
4. Open **NexusRadar** and read the first notice.

A newer version is installed over the old one and keeps your settings. Android refuses that when the two are signed with different keys, for example your own build and a release;
then remove the old one first, which also removes its settings.

## Set up

Only while parked.

1. Open **Cameras** and allow the camera. Tap a camera in the list.
2. Follow the steps: where it looks, whether it is upright, whether left and right are swapped, and which area counts. Confirm while the picture is live.
3. For a 360 system whose cameras are not listed: show its picture as a small window, then choose **Add a part of the screen**. Android asks each time.
   Also mark a fixed place of that picture, such as a button or the drawn car, so that Radar notices when something else is on the screen.
4. For the lane, also draw the horizon and confirm that straight things look straight. In a strongly bent (fisheye) picture this feature cannot be used.
5. Allow the location. Without it, "Something moved near the car" and "Leaving the lane" do not work, because they need the speed.
6. **Test your reversing camera**, as described in [TEST_ON_CAR.md](TEST_ON_CAR.md#5-reversing-view-the-most-important-test). If the factory reversing picture is late or missing
   while Radar runs, remove that camera in Radar or do not use the app.
7. Go to **Live** and tap **Start**. While Radar runs there is a notification with **Stop**.

## Features

"Plain" features use ordinary image processing. "Model" features need the detector. It is a published model for everyday photos,
not made for car cameras, so all of them are **experimental**: they miss things, and they can warn about nothing.

| Feature | Camera | Speed | Kind | Status |
|---|---|---|---|---|
| Something moved near the car | any outside | standing | plain | written, tested with drawn pictures only |
| Leaving the lane | front | over 60 km/h | plain | written, tested with drawn pictures only; warns at wanted lane changes too |
| Lens dirty, covered, dazzled or too dark | all | any | plain | written, tested with drawn pictures only |
| Picture frozen or camera lost | all | any | plain | written, tested with drawn pictures only |
| People, animals, vehicles close to the car | any outside | up to 15 km/h | model | experimental, never tried with a real car camera |
| Crossing traffic while reversing | rear | up to 10 km/h | model | experimental, never tried with a real car camera |
| Vehicle beside you | left, right | over 20 km/h | model | experimental, never tried with a real car camera |
| Traffic from behind before opening a door | left, right, rear | standing | model | experimental, never tried with a real car camera |
| Car ahead has driven off | front | standing | model | experimental, never tried with a real car camera |
| Closing in fast on what is ahead | front | over 20 km/h | model | experimental, never tried with a real car camera |
| Too close behind the vehicle ahead | front | over 40 km/h | model | experimental, never tried with a real car camera |
| Low obstacle such as a pole or kerb | any outside | up to 10 km/h | model | not in this version; the model does not know them |
| Tired driver | inside | over 20 km/h | own face model | not in this version |

The speed comes from GPS, if you allow it, also to know that the car stands. Without it, for example in a garage, features that need the speed stop and say that it is not known.
Of the plain features only the two about the camera itself (lens, frozen or lost) work at any speed and without GPS.

**Symbols.** Each person, vehicle or animal that Radar finds gets a frame and a symbol: walking person, bicycle, motorcycle, car, bus, truck, train, dog, cat, cow, elephant, horse
or sheep. The symbol stands on the object, or beside it when it is small. A thicker frame in another colour means more urgent. A question mark with lines behind it means that something moved
and Radar does not know what it is. The model has no three-wheeler; it may be shown as a car or a truck, or not at all. No symbol never means that nothing is there.

**"Detection is off: it closed the app last time."** The detection library ended the app soon after it began. Radar leaves it off then, and everything else runs. Tap **Try again** on **Live** to
use it once more. If this comes again, leave it off and report it.

**"Detection is too slow. Fewer cameras can help."** All cameras share one detection. When each camera is looked at less than about every 2 seconds, Radar shows no frames and says this.
A warning can still come, but late or not at all. Remove a camera that you do not need, under **Cameras**. The features without the model are not affected.

Radar does not stitch single cameras into a top view, does not show distances in metres, and controls nothing in the car.

## Widget, floating window and panel

- **Widget:** add "Radar status" on any home screen that supports Android widgets. It shows the state, the last alert, Start or Stop and, when it is
  large enough, a small picture and the symbol of the last alert.
- **Floating window:** for launchers without widgets. Switch it on in Settings; Android asks for its permission.
- **Start with the car** (Settings) also allows the launchers that you approved to start Radar. Radar first asks you whether you have tested the reversing camera. After you add
  a camera, test it again. On Android 11 and later you must tap a notification.
- **Live panel:** launchers that support it can show the live picture and the alerts inside their own screen. You approve each app once. Developers:
  [LAUNCHER_API.md](LAUNCHER_API.md) and the small library `radar-client`.

All of them share one engine, so Radar never opens a camera twice.

## Limits

- Radar notices other apps only through Android's camera system. A reversing view that the player shows in another way cannot be noticed, so the floating
  window could cover it. Test this first.
- Radar closes all cameras when it hears that another app uses one. If the player refuses the reversing view its camera before that, Radar hears nothing.
- On many Android versions, Android 9 for example, only one app can read the screen at a time. If a screen recorder starts, Radar loses its part of the screen, says "Another app reads the screen now", and waits for your
  tap. Your cameras go on. End the recorder first, then tap **Allow screen**.
- Many players can open only one or two cameras at once. The cameras then take turns, and a resting camera sees nothing.
- All thresholds are first estimates. Speed, heat and memory use on real players are unknown.
- A picture that stands completely still is treated as stopped.
- A message or window that covers only the chosen part of the screen, and not the marked fixed place, can be taken for the 360 picture.
- Texts are in English only so far.

## Build and sign

Needs JDK 17, Gradle 8.11 and the Android SDK 35 with build-tools 34.0.0.

```sh
gradle testDebugUnitTest
gradle :radar-app:assembleDebug
gradle :radar-app:assembleRelease
```

The debug APK can be installed as it is. A release APK that you build yourself is unsigned, and Android does not install it, unless the signing variables are set;
see [ARCHITECTURE.md](ARCHITECTURE.md#1-build).

| Folder | What |
|---|---|
| `radar-core` | engine, features, cameras (Android library) |
| `radar-app` | the app, widget, panel service, floating window |
| `radar-client` | small library for launchers, no dependencies |
| `models` | the detection model and its description |
| `licenses` | licences of the works of others in the app |
| `training` | tools to train the model on your own PC, never run with real pictures yet |

## Licence

[Apache License 2.0](../LICENSE), without any warranty; see also [NOTICE](../NOTICE). Works of others in the app: ONNX Runtime (MIT, Microsoft) and the model YOLOX-Nano
(Apache 2.0, Megvii). All texts are inside the app: **Settings**, **About and notices**, **Read the licences**.
