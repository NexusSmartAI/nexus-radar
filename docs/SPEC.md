# NexusRadar: specification, version 1

Extra hints from the cameras of a car, on any Android car player. By Hades Vault - Sri Lanka. Public, Apache 2.0. This is what Radar shall do, not what works already; for that see the [guide](GUIDE.md#features).

## Promise
Radar gives extra hints from the cameras that are there. It cannot see everything, never says the way is clear or safe, never controls the car, shows no distance in metres.
Every feature shows one of: working, needs set-up, not possible here (with the reason), stopped. Never fake or guessed results.

## Where it runs
- Any Android player from 8.0 (API 26), any brand or car, left- or right-hand drive. No Google services, no root, no INTERNET permission.
- Alone as a normal app, next to any launcher, or delivered together with one. Never depends on them.
- Weak CPU: one worker, newest frame only, cameras shared in turns, rate lowered when slow or hot.

## Cameras: 0 to 8, whatever the player has
Sources: (1) cameras Android exposes, also USB ones; (2) a chosen part of the screen through Android's screen capture, for 360 systems whose picture is only on the screen,
with Android's own question each time and only that part processed. The user gives each source a place: front, rear, left, right, inside, top view (stitched), and checks it is not mirrored.
Never open a camera Android reports as in use. Never disturb the factory reversing view: give the camera up at once, reopen only after a tap.
Only one or two cameras may open at a time on many players: measure, then take turns or say so.

## Features
Each is separate, can be switched off, and has written conditions. "Model" needs the trained detector, "plain" works with ordinary image processing.
| Feature | Views | Speed | Needs |
|---|---|---|---|
| People, animals, vehicles close to the car | any outside | 0-15 km/h | model |
| Something moved near the parked or just starting car | any outside | standing | plain |
| Crossing traffic while reversing | rear | 0-10, moving back or chosen by the driver | model |
| Vehicle beside you (blind spot) | left, right | over 20 | model |
| Vehicle or bicycle coming from behind before opening a door | left, right, rear | standing | model |
| Car ahead has driven off | front | standing | model |
| Closing in fast on what is ahead | front | over 20 | model |
| Too close behind the vehicle ahead, as a time gap estimate class (low, very low), only after set-up | front | over 40 | model |
| Leaving the lane | front, straight view | over 60 | plain, lane lines seen |
| Low obstacle (cone, pole, kerb stone), experimental | any outside | 0-10 | model |
| Tired driver, experimental | inside | over 20 | separate face model, not in version 1: show as not available |
| Lens dirty, covered, dazzled or too dark | all | any | plain |
| Picture frozen or camera lost | all | any | plain |
Speed from GPS if allowed; without it features that need speed are off and say so. Fisheye views need their own set-up (area of interest and horizon lines drawn by the user).
Alerts: one at a time, the most urgent first; border and place sign plus short tone; cool-down; tones by urgency; mute. Thresholds in one documented file.

## Ways to use it
1. Full app: 1, 2 or 4 pictures or top view, status and alerts.
2. Android home screen widget (AppWidget) for any launcher that supports widgets: status, last alert, start/stop, small picture at a low rate only while running. Sizes from 2x1 to 4x3.
3. Live panel for launchers that support it: a documented bound service. The launcher gives a Surface and size, Radar draws the live picture and alerts into it. Needs an approval by the user per calling app
   (package and signing certificate). Versioned interface, small client library module `radar-client` without dependencies, with a sample in the docs.
4. Small floating window, if the user allows it, for launchers without widgets.
Radar runs in a visible foreground service only after the user starts it (or chose "start with the car"), with a Stop button. All ways share one engine; the cameras are never opened twice.

## Modules
`radar-core` (Android library: engine, features, sources), `radar-app` (application `com.hadesvault.radar`), `radar-client` (Android library for launchers). So a launcher can bundle it or use the separate app.

## Model
Behind the `Detector` interface. Weights live in `models/` in this repository with a model card (what it was trained on, classes, test results including misses, limits, licence) and a SHA-256 checked at load time.
Now: the published YOLOX-Nano for the 80 COCO classes, run with ONNX Runtime, experimental. A model of our own is not trained yet. Without a model that can be used the app says so for the model features, and the plain ones work.
Each found object has a box and a symbol of its kind, on every surface the same. If the library ends the app, the next start leaves detection off until the user tries again. Detection gets slower before the live picture does; when it looks at a camera less than about every 2 seconds, the app says that it is too slow and does not call it running.
`training/`: scripts to import exports of the trial recorder, blur faces and number plates, pre-label, split by session, train, test (misses per class, view, light) and export; plus a guide. Planned: YOLOX-Nano fine-tuned. No AGPL code or non-commercial datasets.
Private pictures are never put in the repository, only the weights and results.

## Quality
Same rules for memory, drawing, threads, untrusted input, permissions, FLAG_SECURE, crash report without private data. Unit tests for every feature rule with made-up tracks and synthetic pictures. English texts in resources, ready for translation. Large touch targets, day and night, 800x480 to 1920x1080, portrait too.
