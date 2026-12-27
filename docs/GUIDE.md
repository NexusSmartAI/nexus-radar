# Nexus Radar: guide

Radar is **only an aid**. It can miss things, react late or be wrong, and no alert never means that the way is clear. It is in early development, has not been tried
in a car, and has no trained model yet. What that means for each feature is in the table [below](#features).

## Install

1. Download the APK from the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases). It is signed. Or [build it yourself](#build-and-sign).
2. Copy it to a USB stick, open it with the file manager of the player and allow the installation. Android may ask you to let the file manager install apps.
3. Play Protect may ask or warn, because the app does not come from the Play Store and Google does not know it. That is no sign that the app is good or bad.
   Go on only if the file is from the page above and you trust it.
4. Open **Nexus Radar** and read the first notice.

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

"Plain" features use ordinary image processing. "Model" features need the trained detector, which does not exist yet.

| Feature | Camera | Speed | Kind | Status |
|---|---|---|---|---|
| Something moved near the car | any outside | standing | plain | written, tested with drawn pictures only |
| Leaving the lane | front | over 60 km/h | plain | written, tested with drawn pictures only; warns at wanted lane changes too |
| Lens dirty, covered, dazzled or too dark | all | any | plain | written, tested with drawn pictures only |
| Picture frozen or camera lost | all | any | plain | written, tested with drawn pictures only |
| People, animals, vehicles close to the car | any outside | up to 15 km/h | model | rules written, **not working without a model** |
| Crossing traffic while reversing | rear | up to 10 km/h | model | rules written, **not working without a model** |
| Vehicle beside you | left, right | over 20 km/h | model | rules written, **not working without a model** |
| Traffic from behind before opening a door | left, right, rear | standing | model | rules written, **not working without a model** |
| Car ahead has driven off | front | standing | model | rules written, **not working without a model** |
| Closing in fast on what is ahead | front | over 20 km/h | model | rules written, **not working without a model** |
| Too close behind the vehicle ahead | front | over 40 km/h | model | rules written, **not working without a model** |
| Low obstacle such as a pole or kerb | any outside | up to 10 km/h | model | not in this version |
| Tired driver | inside | over 20 km/h | own face model | not in this version |

The speed comes from GPS, if you allow it, also to know that the car stands. Without it, for example in a garage, features that need the speed stop and say that it is not known.
Of the plain features only the two about the camera itself (lens, frozen or lost) work at any speed and without GPS.

Radar does not stitch single cameras into a top view, does not show distances in metres, and controls nothing in the car.

## Widget, floating window and panel

- **Widget:** add "Radar status" on any home screen that supports Android widgets. It shows the state, the last alert, Start or Stop and, when it is
  large enough, a small picture.
- **Floating window:** for launchers without widgets. Switch it on in Settings; Android asks for its permission.
- **Live panel:** launchers that support it can show the live picture and the alerts inside their own screen. You approve each app once. Developers:
  [LAUNCHER_API.md](LAUNCHER_API.md) and the small library `radar-client`.

All of them share one engine, so Radar never opens a camera twice.

## Limits

- Radar notices other apps only through Android's camera system. A reversing view that the player shows in another way cannot be noticed, so the floating
  window could cover it. Test this first.
- Radar closes all cameras when it hears that another app uses one. If the player refuses the reversing view its camera before that, Radar hears nothing.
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
| `models` | place for the detection model and its description |
| `training` | tools to train the model on your own PC, never run with real pictures yet |

## Licence

[Apache License 2.0](../LICENSE), without any warranty; see also [NOTICE](../NOTICE). Both files are inside the app: **Settings**, **About and notices**, **Read the licence**.
