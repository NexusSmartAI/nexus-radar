# NexusRadar: architecture

Requirement: [SPEC.md](SPEC.md). This file says who owns what and which contracts connect the parts.
The Java sources are the exact contract; this is the map to them.

## 1. Build

| Command | Result |
|---|---|
| `gradle testDebugUnitTest` | all unit tests |
| `gradle :radar-app:assembleDebug` | debug APK |
| `gradle :radar-app:assembleRelease` | shrunk release APK |
| `gradle :radar-client:assembleRelease :radar-core:assembleRelease` | libraries (AAR) for launchers |

- Needs Gradle 8.11, Java 17, Android SDK 35 with build-tools 34.0.0.
- Several builds at once: `-PradarBuildDir=<folder>/build --project-cache-dir <folder>/cache`, one folder per task.
- Release signing is used only when `RADAR_KEYSTORE`, `RADAR_KEYSTORE_PASSWORD`, `RADAR_KEY_ALIAS` and `RADAR_KEY_PASSWORD` are all
  set. Otherwise the release APK is unsigned.
- `LICENSE`, `NOTICE` and the folder `licenses` are copied into the APK as assets (`legal/`); the page behind "About" shows them.
- One runtime dependency: `com.microsoft.onnxruntime:onnxruntime-android` in `radar-core`, for the detector. No other without an issue. Only arm64-v8a and
  armeabi-v7a go into the APK, compressed; Android unpacks them when it installs the app.
- `check<Variant>Privacy` stops the build when the merged manifest contains `INTERNET`, `ACCESS_NETWORK_STATE` or anything of onnxruntime. It runs with each
  `assemble` and `check` and writes the permissions to `radar-app/privacy/<variant>.txt` in the build folder.
- `-PradarOrtTest=true` adds the desktop version of ONNX Runtime to the tests, so that `RealModelTest` runs the real model on the PC; else it skips itself.
  `-PradarTestJava=<java program>` chooses another Java for the tests: on Windows the library needs a newer msvcp140.dll than some JDKs bring.
  The variable `RADAR_PICTURES` names a folder with `.ppm` pictures to look at; the found kinds are printed. `RADAR_SCORE` is the least score. With them the
  test always runs again. Never add private pictures to the repository.
- Tests are plain JVM tests with JUnit 4; Android classes are empty stubs there, so keep rules free of Android.
- Lint does not run offline. Check "Added in API level" of every call: the app starts at API 26, the first real player has API 28.

## 2. Modules and owners

`radar-core` (library) <- `radar-app` (application) -> `radar-client` (library, knows nothing of the other two).

| Owner | Files |
|---|---|
| architect | Gradle files, manifests, `core/*.java`, `core/detect/`, `radar-app`: `RadarApp`, `Names`, `Symbols`, `Marks`, resources starting with `kind_`, `strings_shared.xml`, `colors.xml`, `themes.xml`, this file |
| sources | `core/source/` |
| features | `core/feature/` |
| surfaces | `radar-app`: `ui/`, `strings_ui.xml`, resources starting with `ui_` |
| outside | `radar-app`: `outside/`, `strings_outside.xml`, resources starting with `outside_`; the whole `radar-client/` |

`core` stands for `radar-core/src/main/java/com/hadesvault/radar/core`. Tests are in the same package below `src/test`; each owner has the
tests of the own package. The names in this table only say which files belong together.
`ui` may call `RadarService.start/stop`; `outside` may open `MainActivity`. Otherwise these two do not use each other.

## 3. One engine

```
 SourceHub --RawFrame--> Radar --> Engine.offer --(newest only, in turns)--> worker thread
 (one thread             |                                                   detector, tracker, features, arbiter
  per camera)            +-------> PictureSink: app screen, widget, panel, floating window
                                                                                      |
 RadarState <--- main thread, on each change and 4 times a second <--------------------+
```

- `Radar.get(context)` is the only engine of the process. **Main thread only.** A camera is opened once, whatever shows it.
- `Engine` has one worker, one RGB buffer and one grey buffer for all sources. While it is busy, pictures are dropped.
- **Everybody gets copies of the picture; nobody gives a Surface to the camera.** So one camera output feeds analysis and all displays, old
  players with few camera outputs work, and screen parts work the same way as cameras. The price is processor time for converting: take small
  sizes and low rates. Whether this is fast enough on the first player has to be measured there.
- `RadarService` is the only one that calls `Radar.start()` and `Radar.stop()`. Its life is the run.
- `beginSetUp(source)` / `endSetUp()`: one source alone for the set-up screen, also while Radar is stopped. No features, no alerts.

### Threads

| Thread | Calls |
|---|---|
| main | everything without another note |
| source (one per camera) | `SourceHub.Listener.onFrame`, `PictureSink.onPicture`, reading a `RawFrame` |
| worker | `Feature.look/reset`, `Arbiter`, `Detector` |
| io (`Base.io`) | short disk work, camera list; never long work |

Do not add threads or timers without a reason in a comment. Faults go to `Base.report(tag, throwable)`; tags are fixed words, because the
report is exported. Exception messages are never stored.

## 4. Contracts

### Sources: `core/source`
```java
class SourceHub {                      // main thread
    void apply(List<SourceConfig> wanted);   // open new ones, close missing ones, use changed values
    void retry(String id);  void forgetError(String id);  void forgetErrors();   // only after a tap
    void startsAlone();                      // started with the car, not by a tap
    boolean otherApp();                      // another app uses a camera: maybe the reversing view
    void prefer(Set<Place> places);          // these views rest last; REAR while reversing is chosen
    void screenAllowed(int resultCode, Intent data);
    interface Listener { void onSource(String id, SourceState state); void onFrame(String id, RawFrame frame); }
}
interface RawFrame { int width(); int height(); void rgb(byte[],w,h); void grey(byte[],w,h); void argb(int[],w,h); }
class Turns { void offered(id, now); boolean due(id, now); void finished(startMs, endMs); void remove(id); long averageMs(); }
```
- `apply` with an empty list returns after the cameras are closed, or after 400 ms at most.
- Every opened source must tell each change of its state. After `needsTap()` it stays closed until `retry` or `forgetError(s)`.
- `RawFrame` is upright and mirrored as the user chose; it is valid only inside the call.
- Source IDs: `cam:<Android ID>` and `screen:<number>`. A camera that Android calls "front" gets `mirror = true` as first value, because
  Android shows such cameras like a mirror and Radar must not swap left and right.
- `CameraPlan` (no Android, tested against a simulated player) opens cameras one after the other, measures how many fit, and lets them take turns of
  at least 4 s (`RESTING`). When another app takes one of our cameras, or uses any camera that was free at the start, **all** cameras are closed at once
  (`PAUSED`), because some players refuse one camera too many instead of taking ours away. Only a tap opens them again. Any camera app triggers this, a dashcam too.
  If the very first opening of the factory app is refused, Radar hears nothing; only the test in the car shows that.
- Only sources that the user has confirmed (`RadarSettings.confirmed()`) are opened and shown. An unfinished one is open only inside its set-up.
- Started with the car, cameras that are busy from the start count too, because the car may have been started in reverse gear.
- `ScreenLink` is the one screen capture for all parts. Android 9 lets only one app read the screen, and a new one ends the old. Then the state is `SCREEN_TAKEN`: Radar says so,
  gives no alert tone, and asks again only after a tap, so it never fights with a recorder. A black part is `BLOCKED`; a part without any change for 3 s gives no pictures.
- Each screen part has a **fixed place** that the user marks, for example a button or the drawn car of the 360 picture. `Anchor` keeps a coarse print of it
  in the settings, and `AnchorWatch` compares it before each picture. When it does not fit, the state is `NOT_SHOWN` and nobody gets a picture. A part without a
  print cannot be confirmed. **Limits:** something that covers only the part and not its fixed place is not noticed, and other day or night colours of the 360 app
  look like another picture. The limits of the print were tried with drawn screens only.
- `StrainMeter` lowers the rate, and leaves one camera open when the player is hot (known from Android 10) or short of memory.
- **Limit:** a reversing view that does not use Android's camera system cannot be noticed.

### Features: `core/feature`
```java
interface Feature {
    FeatureId id();
    void look(Sight sight, Hints out);          // worker; only when switch, view and speed fit
    default void reset(String sourceId) {}      // forget what earlier pictures showed
    default boolean onTick() { return false; }  // true: called 4 times a second instead of once per picture
    default boolean linesReady(SourceConfig s) { return true; }
    default Reason waitsFor() { return NONE; }  // for example lane lines; shown as waiting, not as working
}
interface Hints { void add(AlertLevel level, Kind kind, int objectId); }
```
- Add a feature: write the class, put it into `Features.create()`. A feature that is not in this list is shown as "not in this version".
- `FeatureId` holds views, speed range and "needs model"; its order is the urgency. `Thresholds` holds every limit.
- `Sight`: source settings, state, `Motion`, time, followed `objects` (model features) and `grey` 320x180 (plain features).
- The engine asks `FrozenWatch` for each picture, whatever is switched on. A frozen source has the flow `FROZEN`: `live()` is false, every surface covers it, and
  only PICTURE_LOST still looks at it. 1.5 s and 6 pictures while the car moves or reversing is chosen, else 10 s.
- `FeatureStatus.missing` names chosen views that are not watched now; then the feature works only partly and must not be shown as "Working".
- `FeatureGate` alone decides about working, needs set-up, not possible, stopped. It first asks for what the user can not change.
- `Arbiter` makes the one `Alert` of all hints: highest level, then the shown one, then the order of `FeatureId`; hold time, cool-down, tones.
  A hint lives until the next look at the same source, 1 s per open source or longer when the detection is slow (4 s at most).
- A feature that throws three times in a row is stopped until the next start, and is shown as "it had a fault".
- `Motion`: speed or NaN, plus the driver's choice PARKING or REVERSING. A known speed counts more than the choice. The choice replaces a missing speed
  for slow features, but not for "standing". GPS does not know the direction, so crossing traffic needs REVERSING.
- Conditions of each feature are in `package-info.java`. `LOW_OBSTACLE` has a rule but waits for the classes cone, pole and kerb in `Kind`; `TIRED_DRIVER` is not built.
- **Open:** a model trained for car cameras, and tuning every threshold with pictures from a car.

### Detector: `core/detect`
```java
interface DetectorRuntime { String name(); Detector open(ModelFile model); static DetectorRuntime installed(); }   // now OrtRuntime
interface Detector { int width(); int height(); boolean keepsShape(); int detect(byte[] rgb, int width, int height, Detection[] out); }
```
- `ModelFile` checks the files in the assets, see [models/README.md](../models/README.md). With `fit=letterbox` the engine gives a picture in its own shape, and the detector fills
  the rest; boxes are always shares of the picture.
- `OrtRuntime`: processor only, two threads that rest between pictures, buffers made once. ONNX Runtime sends reports about its use to its maker by default. Here
  `ORT_DISABLE_TELEMETRY` is set **before** the library is loaded, and `setTelemetry(false)` after it; if the first fails, there is no detection. Its provider and its
  two internet permissions are taken out of the manifest. The library works without them.
- **A library cannot take them out for the app that includes it.** Who uses `radar-core` must copy the three lines with `tools:node="remove"` from the manifest of `radar-app`.
- `ModelGuard`: native code can end the whole app. A file is on the disk only while the model is opened and during each of the first 10 detections, never between them, so a
  player that loses its power without a picture is no reason. If the app ended while the file was there, the next start
  leaves detection off (`Banner.DETECTION_OFF`), the plain features run, and only "Try again" uses the model again. So the app cannot fall into a loop. The player
  may also end the app for another reason in that moment; then detection is off without need.
- The pace: pictures go to the sinks first. `Engine` has its own turns for detections, which rest longer after a slow one, up to 1.5 s. The plain features go on between them.
- The sources share one detector. `Engine.pace` measures the time between two looks at the same source and gives 1.5 times of it, at least 700 ms and at most 4 s, to `Tracker` and
  `TrackMemory`; with a fixed time a slow player would never see an object twice and so never show one. Above `USEFUL_MS` (2 s) the flow is `TOO_SLOW`: `Banner.TOO_SLOW` instead of
  "running", no boxes, and the model features say "Too slow". Their warnings still come, but late or not at all. With four sources that is about 300 ms for one detection.
  Below that limit, something that moves fast can still be missed, because it is somewhere else at the next look.

### Symbols
- `Symbols` has one drawing for each `Kind` (`kind_*.xml`, own work), and one for "something moved". `Marks` draws boxes and symbols on Radar's screen, in panel, window and widget,
  so all look the same. `MarkSpot` decides the place: on a big box, beside a small one.
- `Scene` has the most urgent object first; it is drawn last, on top. The level shows in the colour **and** in the width of the line.
- No text of `Painter` is smaller than 18 sp. `TextFit` first makes a text smaller, then takes the brief one of `Names.brief`, and only then cuts it. The reason for missing boxes
  stands once for all views; it gives way to an alert when there is no room.
- `onDraw` and `Painter.draw` allocate nothing for a picture of the same size and content.

### Surfaces and outside: what they get
```java
Radar.get(c).listen(listener) / unlisten(listener)      // RadarState on the main thread
Radar.get(c).addSink(sink)   / removeSink(sink)         // pictures; only while visible
Radar.get(c).settings();  save();  retry(id);  choose(motion);  cameras(answer);  screenAllowed(code, data);
```
- `RadarState` does not change: `running`, `settingUp`, `sources` (`SourceView`), `alert`, `features`, `motion`, `model`.
- Show a picture only while `SourceView.live()`, and boxes only while `banner.live()`. Cover old pictures. A live picture without boxes needs the text of its banner,
  for example "Detection is starting".
- `state.soundFailed`: the player did not play the last tone. Do not show "Sound on" then. `Sounder` tries again with a later alert.
- `scene.copyTo(own)`; never read the fields of a shared `Scene`.
- `Names` has the texts for alerts, places, states and features, the same on all surfaces.
- `Alert.NONE` means "nothing to report". No surface may say clear, safe or free.
- Screens and windows with pictures use `FLAG_SECURE`.

- `state.otherApp`: do not cover the screen now. The floating window goes away then, and also while the driver has chosen reversing.
- Texts for a source come from `Names.of(SourceView)`, because a part of the screen needs other words than a camera.
- The camera set-up does not open, and closes, while the speed is known and above `STANDING_MAX`.
- `RadarService.startWithScreen` hands over the answer to Android's screen question. `startSetUp` does it for an open set-up while Radar is stopped; nothing is saved for that. `Radar.start(false)` is only for "start with the car" and `startRadar()`.
- A player that uses only a part of the screen works without the camera permission.
- **Not done:** no screen, widget, panel or window has been seen on a device yet; see [TEST_ON_CAR.md](TEST_ON_CAR.md).

### Live panel: `radar-client`
- `RadarContract` has all names and numbers, `IRadarPanel.aidl` and `IRadarPanelEvents.aidl` the calls. Method numbers are fixed; only add at the end.
- `PanelService` is exported, so **every call** checks the caller: `Binder.getCallingUid()` -> packages of this UID -> approved package **and** SHA-256
  of its signing certificate. Without approval: no picture, only `STATE_NOT_APPROVED`. Shared UIDs: refuse when more than one package fits.
- Approval: the launcher calls `ACTION_APPROVE` with `startActivityForResult`; `ApproveActivity` takes the name from `getCallingPackage()`, never from
  the intent. Without a result request it refuses. The user can take approvals back. A tap on a button that another window covers does not count. When a window
  lies only somewhere else on the screen, a short question comes once more, because some players always have a small window of their own.
- Treat surface, size and callback as untrusted: limits for the size, released surfaces, dead callers (`linkToDeath`), one panel per app.
- `startRadar()` (version 3) starts Radar only for an approved caller and only as "start with the car" would: `RunPlan.withCar` decides. That needs the owner's switch
  **and** `RadarSettings.reverseChecked`, his word that the reversing picture came every time while Radar ran. A new camera takes that word back.
- Draw with a `PictureSink` into the surface, at a low rate.
- `RadarPanel` in `radar-client` binds without lifting the priority of Radar, so that Android can still give the camera to the app with the reversing view, reconnects and hands over a `SurfaceView`; the sample is in [LAUNCHER_API.md](LAUNCHER_API.md).

### Switching parts on
`outside_flags.xml` switches panel, widget and start receiver on in the manifest. All three are on. A build for one launcher can switch parts off.

## 5. Permissions

| Permission | Why |
|---|---|
| `CAMERA` | pictures |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | speed, only while Radar runs; Android wants both together |
| `FOREGROUND_SERVICE`, `..._CAMERA`, `..._LOCATION`, `..._MEDIA_PROJECTION` | the visible service and what it may use |
| `POST_NOTIFICATIONS` | its notification with Stop, from Android 13 |
| `SYSTEM_ALERT_WINDOW` | small floating window; the user allows it in the Android settings |
| `RECEIVE_BOOT_COMPLETED` | "start with the car", off at first |

There is no `INTERNET` permission, and none may be added; the build checks it. No storage permission: reports go where the user saves them.

Android limits to know:
- Service types: `camera` exists from API 30, `mediaProjection` and `location` from 29. From 34 a type may be used only when its permission is granted.
- From API 30 a service that was started in the background gets no camera, and from 35 it may not be started at boot at all. There
  "start with the car" can only show a notification to tap. On Android 9 the direct start works, as far as the player sends the event.
- Screen capture: Android asks each time, and one answer serves one capture. From API 29 the service must have the type `mediaProjection` first.
- Windows with `FLAG_SECURE`, our own included, and protected video are black in the capture. So a screen part works only while the 360 picture itself is
  visible and allows it. **Whether it does on the first player is not known**; test this before building more on it.

## 6. Differences to the owner's earlier, unpublished vision module

- One camera and one page became `SourceHub`, `Engine` and `Radar`. `AlertEngine` became `Arbiter` with the same hold and tone rules.
- The `TextureView` preview was replaced by drawn copies, see section 3. `Geometry.viewTurn` and its test went away with it.
- The model slot checks SHA-256 of all files and is not bound to TFLite any more.
- "Close objects" now needs a slow speed or the driver's choice, as the specification says; before it warned at any speed.
