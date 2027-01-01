# NexusRadar: architecture

Requirement: [SPEC.md](SPEC.md). This file says who owns what and which contracts connect the parts.
The Java sources are the exact contract; this is the map to them.

## 1. Build

| Command | Result |
|---|---|
| `./gradlew testDebugUnitTest` | all unit tests |
| `./gradlew :radar-app:assembleDebug` | debug APK |
| `./gradlew :radar-app:assembleRelease` | shrunk release APK |
| `./gradlew :radar-client:assembleRelease :radar-core:assembleRelease :radar-host:assembleRelease` | libraries (AAR) for launchers |

- Needs Java 17 and Android SDK 35 with build-tools 34.0.0. `./gradlew` brings the right Gradle. Versions are in `gradle/libs.versions.toml`.
- Several builds at once: `-PradarBuildDir=<folder>/build --project-cache-dir <folder>/cache`, one folder per task. A project that includes this one must name an own folder
  too, with `gradle.ext.radarBuildDir` in its `settings.gradle`; its lock does not cover the folders here.
- Release signing is used only when `RADAR_KEYSTORE`, `RADAR_KEYSTORE_PASSWORD`, `RADAR_KEY_ALIAS` and `RADAR_KEY_PASSWORD` are all
  set. Otherwise the release APK is unsigned.
- `LICENSE`, `NOTICE` and the folder `licenses` are copied by `radar-host` into the APK of each app that has Radar built in, as assets (`legal/`); the page behind "About" shows them.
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

`radar-core` (library) <- `radar-host` (library) <- `radar-app` (application); `radar-client` (library, knows nothing of the
other three) is used by `radar-host` (compile only) and by `radar-app` (runtime). `radar-host` is the shared radar host: all
pages, the foreground service, the live panel, the widget, the floating window and the drawing. Both `radar-app` and the NexusDrive
launcher build it in, so the launcher runs Radar by itself while this app stays separate. `radar-host` re-exports `radar-core`
(`api`) so its users get the engine, ONNX Runtime and the model; it depends on `radar-client` as `compileOnly`, so the app that
builds it in brings the one copy of the AIDL contract (no duplicate classes).

| Owner | Files |
|---|---|
| architect | Gradle files, manifests, `core/*.java`, `core/detect/`, `radar-host`: `Names`, `Symbols`, `Marks`, `RadarHost`, resources starting with `kind_`, `strings_shared.xml`, `colors.xml`, `themes.xml`; `radar-app`; this file |
| sources | `core/source/`, `core/recorder/`, `core/Stats*.java`, `core/AutoSetUp.java` |
| features | `core/feature/`, `core/car/` |
| surfaces | `radar-host`: `ui/`, `strings_ui.xml`, resources starting with `ui_` |
| car | `radar-host`: `car/`, the drawing of the car on its road, seen from behind and above |
| outside | `radar-host`: `outside/`, `strings_outside.xml`, resources starting with `outside_`; the whole `radar-client/` |

`core` stands for `radar-core/src/main/java/com/hadesvault/radar/core`. Tests are in the same package below `src/test`; each owner
has the tests of the own package. All classes of `radar-host` kept their Java packages
(`com.hadesvault.radar`, `.car`, `.ui` and `.outside`) but live in `radar-host`, so they name their resources with
`com.hadesvault.radar.host.R`. `radar-app` holds only its manifest, `RadarApp` and its icon.
`ui` may call `RadarService.start/stop`.

**What differs between the apps** is in `RadarHost`; the class itself stands for the separate app. A launcher calls `RadarHost.use()` in `Application.onCreate()`:
- `ownApp()` true: the owner chooses one of the three dark themes (`ui/Skin`) in the settings. False: no choice of a theme, no approvals, no name, version or licence of a separate app on the pages. The launcher opens them with `RadarPages.intent()`, which says
  the colours and the wanted page; the separate app ignores such extras, because its activity is exported. The floating window hides while the card of the launcher shows the picture.
- `otherRadar()`: the separate app is installed too. Then nothing starts here, and the live page says why. The running service asks once a minute and ends itself when that app has come.
- `started()` and `startsWithCar()` tell the launcher about a start and about the owner's switch.
- Words: a text of the launcher with the same name replaces the one here. Renaming a text here needs the same change there; a test of NexusDrive finds it.

A launcher should run all of Radar in a process of its own (`android:process`), because native code can end the whole process. Then nothing else may read Radar's settings.

## 3. One engine

```
 SourceHub --RawFrame--> Radar --> Engine.offer --(newest only, Turns)-----> worker thread
 (one thread             |                     |                             follow the objects, features, arbiter
  per camera)            |                     +--(LookPlan, LookStore)----> detector thread --(answer)--> worker thread
                         +-------> PictureSink: app screen, widget, panel, floating window
                                                                                      |
 RadarState <--- main thread, on each change and 4 times a second <--------------------+
```

- `Radar.get(context)` is the only engine of the process. **Main thread only.** A camera is opened once, whatever shows it.
- `Engine` has a worker and a thread for the detector. While the worker is busy, pictures are dropped for it, never queued.
  So a slow detection holds up neither the plain features nor the marks.
- For the detector **one picture waits ready**: during a look the source thread already makes the picture of the view that comes next, so the next look begins at once. `LookStore` has two sets of buffers and knows who owns each one; every
  change of the owner is under one lock. The picture is made just before the detector is free, so it is new and the work is done once. Nothing is made for a view that does not come next, and no view is looked at twice in the same picture.
  A picture that hangs in a source is given up after 3 s, and its buffers are not used again until that thread is back. A view whose picture throws rests for 1 s, so that the others go on.
- **Grey pictures** come on another way (`GreyStore`, also two buffers): `Turns` gives each view a turn, the source thread fills one while the worker still works, and may use half of its time for that. A recorder writes several pictures at once and then nothing, so
  the last picture is offered again until each view has had its grey one. In `PaceTest` each view gets one about every 0.2 s with even pictures, and 0.4 s when the recorder writes every 0.4 s; the marks can follow only so often. `Engine.place` first brings the tracks to the picture of the look or beyond it, then takes the
  answer; one that is older than 3 s is not used.
- **Everybody gets copies of the picture; nobody gives a Surface to the camera.** So one camera output feeds analysis and all displays, old
  players with few camera outputs work, and screen parts work the same way as cameras. The price is processor time for converting: take small
  sizes and low rates.
- `RadarService` is the only one that calls `Radar.start()` and `Radar.stop()`. Its life is the run.
- `beginSetUp(source)` / `endSetUp()`: one source alone for the set-up screen, also while Radar is stopped. No features, no alerts.

### Threads

| Thread | Calls |
|---|---|
| main | everything without another note |
| source (one per camera, one for the recorder) | `SourceHub.Listener.onFrame`, `PictureSink.onPicture`, reading a `RawFrame` |
| worker | `Feature.look/reset`, `Arbiter`, `Tracker`, `BoxMover` |
| detector | `Detector`, `WideView`; the library has 2 to 4 threads of its own that sleep between two looks |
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
    void car(Supplier<Reversing> car);       // who knows whether the car drives backwards; UNKNOWN in the separate app
    void ownCamera(String cameraId);         // the camera that the launcher around Radar shows itself, or null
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
- Source IDs: `cam:<Android ID>`, `screen:<number>` and `rec:front`, `rec:rear`, `rec:left`, `rec:right`. A camera that Android calls "front" gets `mirror = true` as first value, because
  Android shows such cameras like a mirror and Radar must not swap left and right.
- `CameraGuard` is the only place that calls `openCamera`. It refuses on a player with a 360 app of its maker (`MakerApp`: a property of the player or a known package, add new ones there and in the manifest), on a
  player whose camera service has crashed after our opening (`CameraWatch`: all cameras busy, then all free within a second; remembered until the system of the player changes), and while another app uses any camera.
- `CameraRule` is the rule that `CameraGuard` asks at **each** opening: a maker's 360 app, then a crash, then the choice of the owner, then an app that looks like a 360 app (`LooksLike360`: apps of the player only, by package name, looked through only after
  the owner has said yes). Without the choice the answer is `ASK_OWNER`: an unknown player is treated like one with a 360 app. `CameraConsent` keeps the choice in one small file, together with the fingerprint of the system, so a launcher reads the same
  in its own process and an update of the player asks again. A crash of the camera service is kept in a file as well, so that the other process knows it at once. Only `CameraQuestion` (and the settings of a launcher, with the same warning) may write it. Tests read the sources: `openCamera` is called in one place only.
- Every start asks `RadarNeeds.cameras`: tap, widget, launcher, start with the player. While no camera may be opened, a chosen camera counts as none there, and the camera permission is not asked for.
- `RawFrame.takenMs()` is the latest moment at which the picture can have been taken, or 0.
- `CameraPlan` (no Android, tested against a simulated player) opens cameras one after the other, measures how many fit, and lets them take turns of
  at least 4 s (`RESTING`). When another app takes one of our cameras, or uses any camera that was free at the start, **all** cameras are closed at once
  (`PAUSED`), because some players refuse one camera too many instead of taking ours away. Only a tap opens them again. Any camera app triggers this, a dashcam too.
  Where the player tells whether the car drives backwards (`Reversing`, only through a `RadarHost` that can read it), a clear "no" for 5 s counts like that tap, except when one of our
  own cameras was taken or refused. Started without a tap, no camera is opened while it says "yes" and for 5 s after it. A Radar that has begun does not close for it: the owner has tested that.
  The camera of the launcher itself (`ownCamera`) is no other app.
  If the very first opening of the factory app is refused, Radar hears nothing; only the test in the car shows that.
- Only sources that the user has confirmed (`RadarSettings.confirmed()`) are opened and shown. An unfinished one is open only inside its set-up.
- Started with the car, cameras that are busy from the start count too, because the car may have been started in reverse gear.
- `ScreenLink` is the one screen capture for all parts. Android 9 lets only one app read the screen, and a new one ends the old. Then the state is `SCREEN_TAKEN`: Radar says so,
  gives no alert tone, and asks again only after a tap, so it never fights with a recorder. A black part is `BLOCKED`; a part without any change for 3 s gives no pictures.
- Each screen part has a **fixed place** that the user marks, for example a button or the drawn car of the 360 picture. `Anchor` keeps a coarse print of it
  in the settings, and `AnchorWatch` compares it before each picture. When it does not fit, the state is `NOT_SHOWN` and nobody gets a picture. A part without a
  print cannot be confirmed. **Limits:** something that covers only the part and not its fixed place is not noticed, and other day or night colours of the 360 app
  look like another picture. The limits of the print were tried with drawn screens only.
- `MemoryCare` hears Android's `onTrimMemory` for the whole process: conversion tables are made anew, and after a serious warning the pictures for the screen have half of their sides for a minute. The detection stays as it is.
- `StrainMeter` lowers the rate, and leaves one camera open when the player is hot (known from Android 10) or short of memory.
- **Limit:** a reversing view that does not use Android's camera system cannot be noticed.

### Recorder: `core/recorder`
The player's recorder writes one video after the other, on the first player H.264 in a transport stream with four views in one picture. `RecorderLink` owns one thread; `RecorderLoop` does everything on it and knows no Android.
- `VideoSearch` looks at names and sizes only. A video counts when it **grows**, so neither the clock nor the counter in the names matters; empty ones are left out. It looks again only when the present one has stopped growing.
- `TailReader` reads the tables at the begin once, then goes to the last key picture. When it is more than about 1.2 MB behind it skips to a newer one. Without new bytes it sleeps 15 ms.
- `TsParser` copies each coded picture once into one buffer. A picture is complete by its length or by the filled up last packet, so it need not wait for the next one.
- `HardDecoder` gets every picture, because each one needs those before it, but at most four wait in it (more only for a decoder that needs it). When the recorder has written several at once, only the newest one is read out, at most 150 ms after the first.
- The decoder keeps the last picture until a newer one is there. `again()` offers it meanwhile, only for the detector: when that is quicker than the recorder, it goes on with a view that it has not looked at in this picture.
- `PartReader` takes only the pixels that the wanted small size needs, right from the memory of the decoder. An unknown form of that memory is a fault, never a guess.
- Pictures older than 1 s are not handed over. `VideoClock` knows the age only from below: the fastest picture counts as not late at all, so the time in the recorder's own buffers is missing. `hiddenMs` says how much
  that can be, when the clock of the player and the name of the video fit together.
- **The player sleeps** instead of starting again: all threads stand still, and the clocks jump by hours. `VideoSearch.forget()` begins again after a gap, so growth from before the night is not taken for a running recording, and the
  loop opens a video that goes on again, because its clock may have stood still. `HangWatch` and the engine count only the time awake, and `Nap` keeps such times out of the averages. `DriveTest` plays whole days with all of this.
- States: `BLOCKED` (permission), `NO_STICK` (see below), `NOT_RECORDING`, `UNAVAILABLE` (cannot be read or another form), `FAILED` (decoder; again after 1, 2, 4 ... 60 s). After three faults Android's own decoder shows only key pictures; after 20 s, then 40, 80 ... s the usual one is tried again, and when it works everything is as before.
- Without a recorder the folders are looked at every 0.3 s for one minute, then every 2 s. Empty files (0 bytes) are never taken for the newest video.
- **Why the recorder gives nothing** (`RecorderCause`): the driver gets the reason when it is known. It has stopped less than 60 s ago; the app around Radar copies to its stick (`CopyMark`: a file `files/radar/copy.on` not older than 90 s, because one slow call can hold up a copy for a minute); less than 300 MB are free, asked only when nothing has grown for 10 s; the newest 5 videos are empty; or nothing was recorded within 45 s of the start.
- **A stick that does not answer** (`StickCalls`): all calls to a stick are timed. While one of them waits, `HangWatch` gives the thread 60 s and not 6, because a new thread would only wait behind the old one; after 3 s the driver reads that the stick does not answer. Such a wait is no sleep of the player, and the first picture comes at once after it. `StickPauseTest` plays 56 measured breaks.
- **No side is watched** (`Outage`, asked with each tick of `Radar`): 3 s after the last picture `RadarState.outage` is `NO_PICTURES`, and 5 s after the last moment in which at least one view was watched it is `NOT_WATCHED`: pictures come, but the detector is dead, hangs or is far too slow. It stays so until that is over. A surface shows **one** clear sign for
  it, not one for each side. `Sounder.outage()` plays one short sound for each outage: at once while the car surely moves, else after 15 s, because the recorder also ends with the engine, before the player. Stutters within 10 s are one outage.
  A frozen picture is no picture. There is no sound when a warning about a lost camera has just rung, or when all sources are away for a reason that the driver sees himself (`Outage.away`), for example the reversing view of the car.
  The views of the recorder are always lost together, so `PictureLost` says nothing for one side then (`Sight.blind`).
  After a start of the player, a sleep or a dark screen in a standing car there are 45 s without a sign (`STARTING`); meanwhile `NOT_RECORDING` and `NO_STICK` are shown as `OPENING`. After a tap these 45 s are 10 s, and the reason is shown at once.
- `VideoAccess` knows which permission each Android wants. `Volumes.allowed()` is true only with it or with a chosen folder. A choice of single videos (Android 14) is not enough.
- `Shelf` is how folders are listed and videos are read; there is no way to write. `Shelf.PLAIN` works by paths. `TreeShelf` works in the folder that the owner has chosen in Android's page (`FolderAccess`, `ChosenDocs`), under made-up paths that begin with
  `/chosen`. The series of a video is made from the place where the folder really lies, so a set-up stays good when the folder is chosen later. Each list there is a question to another app, so it is asked again only after four times the time that the last one took (at least 0.25 s, at most 5 s). Up to Android 10 the same folder is read by its path where that works, because it costs less. From Android 11 on it is not: a list by the path has only files that Android's index of media knows, and the newest video can be missing there.
- Never call `getExternalFilesDirs()`: Android creates folders on the stick for it, and nothing may be written while the recorder writes.
- One description of the views is saved: `SourceConfig.laid` with the part, the mirror, the lens, the shape and the series of the videos, all confirmed by the owner. Without it a view is one of the four measured quarters of the first player.
  `AutoSetUp.useRecorder` puts the four in, `AutoSetUp.useViews` saves what the owner has said in the set-up below. A view that went through the set-up has lost the measured lens, so the first player is not sent there.
- When Android tells that a stick goes, the file is closed at once: Android ends apps that keep one open.
- `MakerApp` is the one rule for "a player with a 360 app of its maker", for Radar and for a launcher that it is built into.
- `AutoSetUp` puts the four views in on a player with a maker's 360 app and lets the notice come once more, because it is another one now, unless a notice about the recorder was read already (`recorderNoticeRead`); `SettingsStore.read` calls it. A launcher with a welcome page of its own shows the notice there and tells `SetUpReceiver`, which it declares in the process of Radar; Radar saves it and starts. The rear view is mirrored there, because the video is not.

- `Sticks.roots()` are the sticks and cards, `Sticks.inside()` is the storage of the player itself (`/storage/emulated/0`). A video that grows in `DCIM/Camera` counts on any of them, so a recorder that writes inside of
  the player needs no stick. `NO_STICK` is told only when none is in **and** no video of the recorder lies inside. Whether the first player can record inside is not known.

#### Other recorders
The first player is known: its folder, its names, its four views and its lens. Nothing else is ever taken for it. For any other recorder the user goes through a set-up (`LayoutLook`), and Radar then follows only what he has said yes to.
- **Which video:** `FolderWalk` goes through all readable folders, at most four deep and a few in each look, by the path or in the chosen folder. `AnyName` reads the time and the camera out of many forms of names; its `series` is the same text for all videos of one camera, without the name of the stick, so another stick changes nothing. A
  recorder that writes one video for each camera has several series, and `SourceHub` opens one `RecorderLink` for each. When two videos of the same series grow together for five seconds, the names do not tell the cameras apart; then nothing can be
  confirmed, because a picture of the wrong side is worse than none.
- **Which kind:** `VideoKind` looks at the first bytes. `AnyTail` reads transport streams (188 or 192 bytes) and mp4 in pieces (`Mp4Tail`), with H.264 or H.265. **Not possible:** an mp4 with its index at the end (nobody can read it before
  it is finished), AVI, Matroska, and files whose full size is taken before they are written, because these never grow. `SetUpWords` says so. A new video whose first
  packets are not all there yet is no other kind; and a kind that was refused is tried again after a minute, so one damaged video does not stop Radar until its next start.
- **How the picture is divided:** `LayoutFinder` tests joins at the half and at the thirds in up to 16 pictures or more, each half of a join alone: a step of the brightness from one point to the next that is not there beside the join, or a
  dark valley between the round pictures of two lenses. It searches again inside of each part. Black parts are places without a camera. Two finders with different pictures must agree and both be sure (`LayoutSession`); else the user is
  asked, and while the car stands it is never sure. `OtherLines` looks for straight lines anywhere else: a small picture inside of a big one, a wide line between two views, or views of unusual sizes are not found, but they are noticed, and
  then it is not sure either. A choice belongs to the video it was made for, also when Radar has gone on with another one.
- **Which side:** the user has to say it for each view, and a view counts only then. `LayoutChoice` gives a hint for the question, from the way things move while the car drives forward (`MoveSense`) or from the name of the video. In
  tests the movement was clear for few views only, and some of these hints were wrong; so a page must never offer one "yes" for all of them. Whether a view is mirrored cannot be
  found out, so the user is asked. A side without a view is "not watched".
- **Which lens:** `LensShape` has three ready choices, and `WideView` makes the strip from them. Nobody has measured these cameras, so `SourceConfig.measured()` is false: no metres and no road lines, only "near" and the side.

- **The page** (`RecorderSetUp`, one for both apps): one question at a time beside the live picture (`WholePane`). `RecorderSteps` holds what was said and what is still to be asked, `Borders` the frames that the owner moves himself when the views have
  unequal sizes; both are free of Android and tested. The division that Radar found is only marked, and the page never goes on by itself. Views may not lie over each other: of a small picture in a large one only the free part of the large one can be used.
  "Yes, use it" is there only while the picture is live and other videos had 8 s to be seen, and all videos are saved together, because `useViews` replaces the whole list, also cameras and screen parts; the page says so before (`AutoSetUp.takesOut`). Another folder, or none any more, begins the set-up anew, also when Android says it before the page is visible again. Where a maker's app was found and the video has the usual name and folder, the
  page offers the four measured views first.
- **Never two readers:** the page empties Radar's list of sources before its own reader opens (`Radar.beginSetUp` without sources), and `ReaderTurn` makes the new reader wait up to 2 s until the thread of the old one has ended. `endSetUp` starts Radar's own readers
  again. All readers of Radar itself, one for each series, may run together as before.

#### Speed of the player
`SpeedMeter` counts the looks that are possible within Radar's share of the processor, not in the first five minutes and not while the player is hot. `PlayerSpeed` says what follows: on a slow one only the views that matter most are looked at
regularly and the others count as not watched. The limits are estimated; only the first player was measured, and it is a middle one.
The engine leaves views out only when every source is a view of another recorder or a camera (`Engine.mayLeaveOut`): with one measured view or a part of the screen all are looked at in turns as before. So nothing changes on the first player, however slow it is
(`EngineTest.noViewOfTheFirstPlayerIsEverLeftOut`). A view that is left out has a state of its own, `StallWatch.State.SELDOM` and `Banner.SELDOM`: its side is not watched, but nothing is broken. It is looked at again when the situation makes it more important.
The speed is measured anew after each start; it is not saved.

#### Videos or live view?
Radar looks at the live view, but it gets it through the recorder's video. "Live" means here: Radar reads the video stream **while it is being written**. It never waits for a finished file, always jumps to the newest
picture, drops everything older than 1 s, and stores nothing.

How late is it? In tests on a PC with real videos the reader itself needed about a tenth of a second. The time that the recorder keeps a picture in its own buffers comes on top. It is not known exactly, and
Radar cannot measure all of it (`hiddenMs` is the most that it can be). On the first player, with version 0.4.1, an answer of the detector came 0.8 to 0.9 s after its picture was written; with the recorder's own part that is about a second.

| Other way | Why it is not used |
|---|---|
| Open the cameras (`camera2`) beside the 360 app | tried on the first player: the camera service crashed, and all cameras failed for a moment. Radar opens none there |
| Copy the window of the 360 app from the screen | works only while that window is visible, and shows only the small picture from above, not the four cameras. Android 9 asks at each start and allows one copy at a time. It is still there as "Part of the screen" |
| Private services of the maker | not public and not known. A wrong call could disturb the reversing view. Radar never talks to them |

What remains bad: the recorder must run, and it needs its stick unless it can write inside of the player; the delay; and an update of the 360 app can change the form of the video. A library such as OpenCV would not change this:
it also needs pictures from somewhere. The recognising itself is done by a small trained network, see [Detector](#detector-coredetect).

### The live page: `ui.LivePane`
One large picture with a box and a name for each found thing, and a small picture of each view to choose from. Or all of them side by side.
- **Boxes on the right place.** The answer of the detector belongs to an older picture than the one on the screen. Drawing that old picture would fit exactly, but it would jump a few times in a second and be later than it has to be. So the
  newest picture is drawn, and the engine keeps the boxes with it: `BoxMover` moves them with each grey picture. The view that stands large (`Radar.watched`) gets such a picture in between the turns of the others (`Turns`), so its boxes are
  about one or two pictures behind at the most. **Only the engine moves boxes.** The live page, the car from above and the panel draw the same `Scene`: `placedMs` is the time of the picture that the places belong to, `seenMs` the
  last time the detector saw the thing. What was not seen for 1 s gets paler (`Scene.strength`), and after 5 s it is left out, for all of them; at once when `BoxMover` has lost it, because then nobody knows where it is. `BoxPlaces` only lets boxes get old: paler from 0.5 s on, gone after 1 s.
- `NamePlan` places the names: above the box, else inside, below, or at the right end. Never outside of the picture, on another name or under the border of an alert. Without room only the name is left out. The most urgent thing comes first.
- Colours are those of `Marks`. A near thing without an alert is drawn as "seen". There is no green, because it could be read as "all is well".
- **Cost.** `ReadPlan`: a large picture at most every 80 ms, a small one every 250 ms, and never more than about a quarter of one core for a picture. The picture is read in its real size, or a half, a third and so on, straight into 16 bits a point
  (`RawFrame.rgb565`), and the graphics chip brings it to its size. Two bitmaps take turns, so no memory is taken for a picture. A large one comes after the detector has taken its small one (`PictureSink.last`).
  Drawing the decoder's memory with an own OpenGL program would cost less processor time, but needs a second drawing thread and the player's own graphics code for its private picture forms. It can come later when the numbers from the car ask for it.
- `Page.stop()` takes all panes out of `Radar.addSink`; then nothing is read out any more.
- **Which view.** `ViewChooser`: a tap wins for 20 s, then `RadarHost.wantedView()` decides: rear while reversing, else front. The turn signal does not change it, because nobody knows its side. A launcher that knows more about reversing overrides only `reversing()`. With "Auto view" off the page never changes by itself.
- **Not live:** the cover says "Front: not watched"; why stands in the list of the cameras. A live picture that nobody looks at keeps this as its name. The pane covers a picture older than 1 s by itself, and writes "late" beside the name of the view from 0.5 s on. The real age can be higher, see above.

### Numbers: `Stats`
One line of JSON a minute in `files/radar/stats.jsonl`, at most 1 MB. Pairs are middle and worst. `cpu` is in percent of one core. `age_ms` is the age of a picture when it was used, from below; `age_hidden_max` is the most that can be missing. `road_ms` is one look for the lines of the lane.
For each view: `looks_s`, `gap_ms` (from one answer to the next), `look_age_ms` (age of the picture when its run began), `answer_ms` (age when the answer was there), `grey_gap_ms` (from one grey picture that moved the marks to the next) and `unwatched_s` (so long the detection did not really watch it). For the detector: `wait_ms` (from the
picture to its run), `idle_ms` (so long it rested or had nothing to do before a run), `after_ms` (from the run to the answer) and `lost` (runs without an answer that could be used). `situation_s` has the seconds of each situation, `decoder_waiting` the newer pictures that were still in the decoder.
`rec` is about the recorder's video: `kb_s`; `grow_gap_ms` (from one growth to the next: middle, the value that 5 of 100 exceed, longest); `grow_gaps` (how many were longer than 0.5, 1, 3 and 10 s); `pts_gap_ms` (between two pictures by their own times: the longest, and all above 0.2 s together); `too_old` (pictures left out because of their age); `read_ms`, `scan_ms`, `open_ms` (the longest call of each kind to the stick); `free_mb` (asked only while nothing grows); `copy` (the app around Radar was copying to the stick); `state_s` (seconds in each state or with each reason). A gap in both: the recorder has lost pictures. Only in the file: it writes in bursts. Only `too_old`: Radar was late.
`grey_s` is the number of grey pictures a second for each view, `stands_s` how long the pictures and the GPS have said that the own car stands, `step_faults` the pictures lost to a fault, and `process_s` the age of the process: a small one in the middle of a drive means that it had ended.
Fixed `events` about being there: `start_tap`, `start_car`, `start_again` (after its process had ended), `first_answer_<view>_<ms since the player started>`, `no_pictures` and `pictures_again_after_<seconds>_s`, `not_watched` and `watched_again_after_<seconds>_s`.

`UnsureLog` makes the lines for `files/radar/unsure.jsonl`, also at most 1 MB: a thing that stayed "vehicle", "animal" or "object", changed its name, or vanished near the car. A line has the time of the picture, the view, the box, the best three names with their values and the speed band; no picture and no place. At most 8 lines a minute, and 3 of them are kept for people, animals and two-wheelers that vanished. The app around Radar must also make the file `files/radar/unsure.on`; without it nothing is written. The training cuts these moments out of the videos, see `training/README.md`.

### Signals of the car: `core/car`
- `PlayerProps` is the one reader of system properties in a process: an answer is used again for 0.2 s, and nothing is read while nobody asks.
- `TurnSignal` reads `sys.xy.backcar.lrstatus` with each tick of `Radar`, 0.25 s, only while Radar runs. "0" is rest. On the first player it is "1" for **both** sides: the videos show the lamps blinking on the left as well as
  on the right. So a value means "on" and never a side; nothing is learned and nothing is saved. After 3 minutes without a change it counts as no signal.
- `Radar.attention()` gives `Attention`: which views are urgent now. The rear while reversing, both sides while the signal is on. It is only a hint for the order of the looks, see `LookPlan`.
- `SituationWatch` decides between reversing, fast, all around and parked, for the same order. Fast: from 22 km/h on for a second, and until it is slower than 17 km/h; in recorded drives this changed 1.5 times a minute, a plain limit of 20 km/h 1.9 times. Parked: standing for 5 minutes. Without a speed it looks all around.
- The signal is not drawn: an arrow would need a side.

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
interface Hints { void add(AlertLevel level, Kind kind, int objectId); } // quiet(..): no tone for a warning, one for a danger
```
- Add a feature: write the class, put it into `Features.create()`. A feature that is not in this list is shown as "not in this version".
- `FeatureId` holds views, speed range and "needs model"; its order is the urgency. `Thresholds` holds every limit.
- `Sight`: source settings, state, `Motion`, time, followed `objects` (model features) and `grey` 320x180 (plain features).
- The engine asks `FrozenWatch` for each picture, whatever is switched on. A frozen source has the flow `FROZEN`: `live()` is false, every surface covers it, and
  only PICTURE_LOST still looks at it. 1.5 s and 6 pictures while the car moves or reversing is chosen, else 10 s.
- `FeatureStatus.missing` names chosen views that are not watched now; then the feature works only partly and must not be shown as "Working".
- `InMetres`: in a queue vehicles stand close on all sides. With a place in metres an alert about a vehicle is lowered when the picture shows that it does not come nearer (growth below 0.25), nothing comes in from the side, its speed is known and it does not touch. A growth of 0.1 is enough to keep the alert when it is in the own way and would be reached in a moment: the growth is smoothed, so what cuts in shows only a part of it at first. Never for persons and two-wheelers, and not when one of the other cameras has seen one there (`Track.unprotected`), never in reverse, while parking or without the own speed. What the metres say can also add an alert; for a vehicle a red one only when it also gets bigger, because a place can jump.
  What was seen once has no growth. It keeps its alert within 1.1 m, and while the own car drives within 3 m when its box is as narrow as that of a two-wheeler (`NEW_NARROW_M`): a motorcycle that comes out from behind something is often called "vehicle" at first. This makes more amber, and it is meant so.
  Played on a PC, amber or red was shown in 11.6 % of the pictures of 20 clips of heavy traffic instead of 26.2 %. The limits were chosen with these clips, so this is no general figure: in 6 other clips of dense jams it was 55 to 64 % (52 to 69 % before), so there a warning still stands nearly all the time. On open roads it was about 5 % instead of 6 %.
  Faster than 15 km/h a vehicle that is not in the own way counts only when it comes into it, touches or will touch: all that stands or drives in the next lane gets bigger there and is past a moment later. One that is narrow and nearer than 1.1 m keeps its alert, because it can be a two-wheeler.
  No clip has a near miss in it; `ApproachAlertTest` has made-up ones, also with things that are seen for the first time close to the car. There the warning comes at most one picture (250 ms) later than without metres, but for 2 of 5040 runs, where it comes one look later.
- `TooClose`: with places in metres the gap to the nearest vehicle before the car, divided by the own speed. Its limits for the begin and the end differ, so the level does not change all the time. The tracker can give the same vehicle a new number, and is not sure of it at the first look: one at nearly the same place lets the time go on, but only a confirmed one starts an alert. Who comes in nearer has his own time. One look beyond a limit ends nothing, the second does, and while the vehicle drives away no time runs. Its hints are quiet: `Arbiter` finds the tones as if they were not there, so they never take away or delay the tone of another alert.
- `FeatureGate` alone decides about working, needs set-up, not possible, stopped. It first asks for what the user can not change.
- `Arbiter` makes the one `Alert` of all hints: highest level, then the shown one, then the order of `FeatureId`; hold time, cool-down, tones.
  A hint lives until the next look at the same source, 1 s per open source or longer when the detection is slow (4 s at most).
- A feature that throws three times in a row is stopped until the next start, and is shown as "it had a fault".
- `Motion`: speed or NaN, plus the driver's choice PARKING or REVERSING. A known speed counts more than the choice. The choice replaces a missing speed
  for slow features, but not for "standing". GPS does not know the direction, so crossing traffic needs REVERSING.
- Conditions of each feature are in `package-info.java`. `LOW_OBSTACLE` works only with a model that has such classes, see `LabelMap.knowsLowThings`; `TIRED_DRIVER` is not built.
- **Open:** a model trained for car cameras, and tuning every threshold with pictures from a car.

### Road: `core/road`
Finds the painted lines of the own lane in the recorder's front view, without set-up and without the model.
- `RoadWatch` belongs to the view (`Slot.road`). The source thread reads only the grey rows 170 to 335 of a view of exactly 960x540, on average every 200 ms and after the detector had its chance; the worker does the rest. A worker that was still busy as the picture came gets none; the plain part of the same picture does not count as busy. It rests 19 times as long as it worked, so it takes at most a twentieth of one core. It runs only while somebody uses the lines, forward: from 20 km/h when the front view stands large on the live page (`Radar.watched`), or from 50 km/h when the warning is on. Its buffers are made at the first look. `road_ms` in `Stats` is reading and looking together.
- `GroundView`: the road from straight above, in heights of the camera (22 degrees down at first). `LineFinder`: narrow bright ridges, a vote for straight lines, a fit; `paint()` keeps what is surely paint. `LaneWatch`: three looks before a line counts, not shown 300 ms after the last look that saw it; learns the angle from two parallel lines, at most 4 degrees.
- `LaneCross`: a line was 1.9 or more to the side for 2 s and is then at 1.25 or less for 0.2 s (half the car is about 1.3). `LaneLeaving` makes the warning of it over 60 km/h. For other cameras `LaneLeaving` works as before, with `LaneFinder` and a drawn horizon.
- `RoadMarks` is filled again and again, so each side has its own one and copies; `ui.LanePainter` draws it on the large live picture when both belong to nearly the same moment.
- Measured on 4018 pictures of one drive (16 minutes, daylight, partly wet; judged by eye): a line in 32 % of all pictures, with every picture looked at in a row. Of 96 random ones 42 had usable paint and 30 of these got a right line; 3 had a line in a wrong place. So one of 11 shown lines was wrong. One leaving was told: the car did cross the line, but to overtake. One drive over a middle line was not told. That is why `LANE_LEAVING` is experimental and off at first. The speed of that drive is not known.
- **Rear view:** more pictures had a line than in front (33 % against 22 % of the same single pictures, each looked at alone and without the memory of `LaneWatch`), but about a quarter of 58 were barriers, fences or buses. Not used.

**Tried and left out**
- *Road signs by colour and shape:* 41 finds in 4017 pictures, none of them a sign; for yellow diamonds up to 84 finds, none right, and the only real one was missed. In 161 moments looked at there were two signs. The published model said "stop sign" never and "traffic light" 6 times, once right, in 1005 pictures: so do not expect them; as they need no extra work, a sure one is still shown. A model needs many pictures of each Sri Lankan sign, also small, tilted and blurred.
- *Standing obstacles by movement:* how the ground moves between two pictures, from above, in 280 pairs of slow driving. Smooth walls behind the car, gates and bushes counted as ground, flat concrete as an obstacle. Needs a model trained for "free ground" with slow parking by day, at night and in rain, at walls, posts, gates, bars and kerbs; or distance sensors.

### Places in metres: `core/around`
`Around` holds one record for each thing around the car, whichever camera sees it: x to the right and y ahead in metres from the middle of the car.
- `Engine` has the only `Around` and puts only views with `SourceConfig.measured()` into it (the four views of the recorder picture, not laid by hand), and only with `Engine.metres(true)`: `RadarSettings.metres` is what the owner has said about his car, because the maker's 360 app is the same in cars with other cameras. `R.bool.radar_measured_car` lets an edition for the measured car say it (the private trial); never against the owner, and it is saved. Order in `answer`: `InTheWay.keep`, `Around.look` (boxes are still shares of the strip), `straighten`, `Tracker.update`, `Around.linked`, and at once `Around.followed`, because the boxes belong to the newest picture already. In `step`: the boxes move with the picture, then `Around.followed`; not while the picture is frozen.
  A view that stops, freezes or goes takes only its own things (`Around.clear(Place)`). `Radar` hands on each answer of GPS that `SpeedFilter` took (`Engine.gps`), with the time at which it was measured; a refused one gives no course either. `RadarState.around` is null without such a view, and then everything is as without this package.
- A drawing uses `Places`: `read` for one moment, and `look`, a number that stays the same while nothing would look different. `AroundThing.marked(view, track)` says which boxes of the pictures are this thing. `aside` is the place beside the own way, for a drawing with a straight road.
- `Ground` makes a place out of a box in a strip: its lower edge gives the distance, its sides the direction, and a flat shape of the usual size (`Sizes`) is moved until it fits. It also says how sure that is. What does not fit gets a rough place; it is never left out for that. A vehicle without a sure name has one of four forms (usual, three-wheeler, lorry, long bus); the record learns it over some looks. The form of a box never turns a thing across the road. A box over more than 110 degrees is around something long beside the camera, a bus for example: its ends say little, or it would come out before the own car.
- `CarCameras` holds how the cameras of one car are built in. `first()` is only for the car that was measured; another car needs its own numbers. Without numbers a view is not used, and the owner is asked whether his car has them (`SettingsPage`). The strips of the detector do not use them. It also has a small table of how far down each camera sees the road in each direction, without the own body (`CameraNumbers.sees`). It chooses the next look (`Around.expected`), and what has left one view into another one that has not looked since stays in the drawing for up to 2.5 s (`Around.between`). It never takes anything away.
- `Twins` says when two records are one thing: when one shape of a usual size explains what the cameras have seen of both in the last looks (`Around.joinTwins`). Two looks must say so, or one that fits clearly. It never joins a person, an animal or a two-wheeler with a vehicle; only a young record with the plain name vehicle can turn out to be a two-wheeler. Two people are never joined by what one camera sees. Two boxes in one look are two things for 4 s, also for what is joined to one of them later; only one box inside another, or a rider on his machine, is not two. Two boxes of two-wheelers must lie over each other nearly as wide as they are for that, and a rider's box near the middle of the machine: somebody who stands beside it is not its rider. The same two rules hold when a box looks for its record (`Around.cost`): the kinds must fit, and a box at another place still belongs to a vehicle when one shape explains it. The number of a box in one camera joins two records too, but never a two-wheeler with a vehicle (`Twins.sameSort`): a number can go over to the thing beside it. Only what it says about the speed still counts then, so that no alert comes later. After every join the figure goes on from where the older one was, and is at the new place after 1.5 s at most; the alerts use the new place at once.
  After a join the nearer of both places counts for the alerts for 1 s. A vehicle of one look that may be a double is not drawn for at most 1.6 s, once in its life; its boxes belong to the other one until then (`AroundThing.marked`), and its alerts are not touched.
- **Long vehicles:** a record with a name that says little is drawn 11 m long only with a proof: two looks in which it is higher and wider than any car (`Tall`, the numbers of `WideView`; what the upper edge of a side view cuts off is at least as high as the part that is seen), or two cameras that saw one end each. `Outline` is the figure: it grows away from the end that is known, and slides when the place of the record jumps. `openFront` and `openRear` say which end was never seen; front is ahead of the own car. Places, gaps and alerts do not use this proof: they keep the form that fits the boxes best, which can be a long one. Without the proof such a record is drawn short, at the part that is nearest to the own car. What the detector itself calls a bus or a lorry has the usual length of that name.
- `Body` is a Kalman filter for place and speed; `OwnWay` takes off the own driving and turning. `Around.gps` needs each answer of GPS, also when the speed stays the same, and `Course` makes the turning out of the courses from 8 km/h on. Without the own speed it works with the movement against the own car. After 1.5 s without a new picture a thing is gone, 1 s when its picture was lost and no other camera follows it. While the tracker of a view still follows its box, it stays as long as its mark in the picture (5 s at most), with a rough place: a calm side can wait more than 2 s for its next look. When another thing takes over its box, it is lost.
- A vehicle that keeps its distance stands still in the picture, so its box proves its speed: `Track.still` is true when `BoxMover` found the thing clearly at the same place, and then it counts as a measurement. When the picture tells nothing (dark, without a pattern), the box is only a weak hint and the place stays rough. Before the second look a vehicle in the own lane is taken for half as fast as the own car. What is before or behind the own car in its way is never calculated through it. When a tracker joins two records, the speed comes out of both places (`Body.speed`).
- **While the own car stands** a thing stands too until its picture proves that it moves (`Proof`: its box moves or grows in two pictures, or two looks put it clearly nearer). Two cameras put the same standing thing about a metre apart, always the same way; so each camera has one vote (`Votes`), and the place changes only when they together are clearly elsewhere. Only such a proved way across, 0.7 s and 1.5 m long, turns a figure across the road; never while the own car drives.
  `OwnStill` says from the pictures of two views that the own car stands. It never says that it drives, never counts in reverse, and two answers of GPS above 5 km/h are stronger. Only `Around` uses it, never an alert or the order of the looks. On recorded drives it was wrong in 1.1 % of the time in which the car drove, all of it in one of 14 clips.
  In those clips, with which it was made, 27.5 % of the standing things moved more than half a metre on the drawing within a second, now 2.5 %; in other clips 20.6 % before and 5.8 % now, more in busy jams. Across the road were 20 % of all figures, now 0.1 %. The price: of really moving things 30 % are shown, as before, and fewer of them as fast as they are. For a person or a two-wheeler one nearer look is enough to move it, for others it takes two (`Votes.comes`).
- `Around.measure` gives each box its gap in metres and the time until it touches (`Track.gap`, `reach`), for the alerts. A place that is only calculated gives none. The side of a bus or a lorry hangs above the road between and behind its wheels, so beside the car it is nearer than its lower edge says. A box that goes on over the upper edge of a side view and would be as high as a bus at its place (`Tall.nearest`) therefore gets the smallest possible gap, and below 1.5 m no time: then the alert of the picture counts, and metres do not take it away. When the tracker of a view has gone on with another thing, and the record is more than 20 degrees beside the box, the two are parted (`Around.elsewhere`), so that an alert is not drawn on another side of the car.
- `LaneRule` says the lane with a memory; `UNCLEAR` when it is not sure. The own way is straight, or the bend in which the car turns now; painted lines are not used. `Traffic` says on which side one drives: `RadarSettings.traffic`, or by itself what the app around Radar has written with `TrafficSide.tell` (a small file, because a launcher runs in another process; read every 30 s, and when the settings are opened). Never guessed.
- `AroundThing.exact` is only true within 10 m and when the usual error is small. A place that was carried on (`State.CARRIED`) must never be the reason for an alert. An empty place in the list does not mean that nothing is there.

### Detector: `core/detect`
From the values of the model to a name: `Naming` (one line: group and exact kind) - `PostProcess` (one box for one thing, a rider and his two-wheeler are one; a two-wheeler that `YoloxOutput` saw only weakly gives its name to the person above it and is never handed on itself) - `SizeProof` (a bus must be big, a car low and not tiny, a person not a wall; also notes in `Detection` what a thing is surely not and how much surer the model must be) - `InTheWay` (an Object must be near; works in the strip, so before `toPicture`) -
`Tracker` and `Name` (the word is voted over the looks). `Kind.plain` is the word of a group.

```java
interface DetectorRuntime { String name(); Detector open(Assets assets, ModelFile model, Way way, int width, int height); static DetectorRuntime installed(); }   // now OrtRuntime
interface Detector { int inputWidth(); int inputHeight(); boolean keepsShape(); int detect(byte[] rgb, int width, int height, Detection[] out);
    default void shape(int width, int height); default void calm(boolean now); default String way(); default int threads(); }
```
- `ModelFile` checks the files in the assets, see [models/README.md](../models/README.md). With `fit=letterbox` the engine gives a picture in its own shape, and the detector fills
  the rest; boxes are always shares of the picture.
- **Straight pictures** (`WideView`): a view of the player's recorder (`rec:`) is made into a strip of 480x160 with a table: 176 degrees wide, upright things upright. It costs less than half of 416x416 and finds
  more than twice as many near objects; the numbers are in the [model card](../models/MODEL_CARD.md). Boxes come back as shares of the picture, and boxes on the own car are left out. For the size and the forms of memory of the first player `DirectMap` makes the strip straight from the picture of the decoder; its first strip is compared with the usual one. A difference closes this way for good, a fault only at the third time in a row. Other cameras have unknown lenses:
  their picture goes to the network as it is, in an input of 480x256. Only when all sources are strips the input is 480x160.
- **Which view when** (`LookPlan`, `Situation`): the situation gives each side its share of all looks. The view goes next for which the time since its last look, times its share, is the longest. When fast at the most two looks in a row go to other views than the front, while reversing one to others than the rear. A view without a new picture is passed over while another one has one.

  | Situation | Front | Left | Right | Rear |
  |---|---|---|---|---|
  | Reversing | 10 % | 20 % | 20 % | 50 % |
  | Fast | 48 % | 19 % | 16 % | 17 % |
  | All around | 27 % | 26 % | 24 % | 23 % |
  | Parked | 25 % | 25 % | 25 % | 25 % |

  With fewer views each one gets more; several views of the same side divide its share. These are shares; whole looks make about 41 % for the front out of 48. A share counts 1.43 times: for a view that stands large on the live page (`Radar.watched`), for both sides with the turn signal on,
  because the signal does not tell the side, when it is not fast for 1.5 s after something close, approaching or moving was there, and for the front in the first 3 s after a stop. While reversing none of this counts; there the side from which something comes nearer (`Around.side`) gets 28 % and the other one 12 %.
  What another camera has seen and what should be in this view by now (`Around.expected`) makes it count 2.5 times from 0.6 s after its last look on, so that a look confirms it soon; not while another view has waited for 2.5 s.
  Front first was the wish of the owner. How far was chosen with replays at 3.5 looks a second: with 60 % for the front and always one look in between, 2 points fewer of the near things were shown on the second set of clips; with these shares 0.7 points fewer there and as many as before on the first one. The longest time without a look behind fell from 3.0 to 2.4 s in the middle of 40 timings (3.0 s in the worst one).
- **Nothing new, no look:** in a standing car a view that is still the same as at its last look (`Stir.still`) is left out, but for 2.5 s at the most, and never while reversing. In the dark a much smaller change counts.
- **The limit of the processor:** after each look the detector rests until all threads of the app stay below a quarter of all cores on average, so two of eight; at most 10 looks a second. When the runs get more than a quarter longer than usual, others need the player, and it rests longer.
- **Between two looks** `BoxMover` moves the known objects with each grey picture and makes them bigger or smaller with it, and an answer is moved from its own picture to the newest one. On recordings of a drive this raised the overlap with a new detection
  from 0.64 to 0.69 after 0.4 s. Moving is not seeing: `Track.lastMs` and `Scene.seenMs` only change with a look, and an object that is not seen for 1.2 s, or 1.5 times of the pace if that is longer, vanishes. One that `BoxMover` has lost (`Track.lost`) is not drawn from that picture on, and is forgotten when the next look does not find it again.
- **Lost** means: at the best place that `BoxMover` finds, the average miss of a point is above 0.75 of the detail of the thing (`MOST_OF_DETAIL`), or above 30. An answer whose thing was lost between its own picture and the newest one is left out, but a vehicle in it still counts as close for the order of the looks, because it was there.
  `BoxMover` also tries the thing a tenth bigger and smaller, so a thing that comes nearer is not lost, and it takes no place that lies mostly outside of the picture. What can be followed stays for at least 1.2 s without a new look.
  Replays of recorded drives, compared with version 0.4.1 (2.3 looks a second, the same for each side, pictures 0.65 s old). Now with 3.5 looks a second, more of them to the front, and pictures 0.55 s old. How often a view gets a grey picture depends on
  how the recorder writes, which is not known for the player, so both were played. All limits were chosen with the first set (35 minutes); the second one (18 minutes of other drives) only checks them.

  | While driving, day / dusk / night | Grey picture each | 0.4.1 | Now |
  |---|---|---|---|
  | Marks at a wrong place for 100 views, first set | 0.2 s | 40 / 45 / 21 | 11 / 15 / 10 |
  | | 0.4 s | 39 / 45 / 20 | 10 / 14 / 9 |
  | the same, second set | 0.2 s | 33 / 40 / 21 | 12 / 13 / 9 |
  | | 0.4 s | 30 / 38 / 18 | 12 / 13 / 9 |
  | Near things that have a mark at a given moment, first set | 0.2 s | 54 / 43 / 35 % | 53 / 39 / 36 % |
  | | 0.4 s | 51 / 40 / 33 % | 50 / 36 / 33 % |
  | the same, second set | 0.2 s | 60 / 58 / 34 % | 57 / 56 / 34 % |
  | | 0.4 s | 58 / 55 / 32 % | 51 / 53 / 30 % |

  So the wrong marks are a quarter to a half of what they were, and the price is up to 4 points of the near things, 7 by day when the grey pictures come seldom. With 3 looks a second instead of 3.5 the wrong marks are up to 3 higher and the near things about the same.
  "Wrong" and "near" are judged by the same model on every picture, not by eye, and the pace of the looks was assumed, not measured in a car.
  Fast things close by were tried only with made-up pictures: one that crosses up to about a third of the picture in a second had a mark for 64 to 75 % of the time, one that crosses half of it or more for 0 to 4 %.
- **First sight**: what is 0.05 above the least score is drawn after the first look (`Track.shown`): in traffic many things are gone before the second one. Alerts wait for the second look (`Track.confirmed`), except for something near (a quarter of the picture) with a score from 0.65. An answer that is up to 0.15 below the least score keeps a known object
  alive but starts none, so marks do not blink.
- **The fastest way** (`AutoDetector`, `Way`, `WayTrial`, `WayStore`): the processor code of ONNX Runtime or XNNPACK, with 2, 3 or 4 threads. The first start uses XNNPACK with two threads; `cpu2` is the fallback. Five minutes after the detector is ready, in a calm time and not
  while reversing, the ways are compared in turns with the first one, in blocks of 5 ordinary looks: A B A B. So a load that comes and goes meets both. Another way must be 15 % faster and win once more at the end; `xnnpack2+2`, which has a second thread only for the few steps outside of XNNPACK, needs 5 % in 5 turns when it is compared with `xnnpack2`. Nobody knows yet whether it helps; when the times jump too much nothing is changed. The result is kept in `radar_ways.txt` with the version of the app, the checksum of the model and its time. It is
  measured again when the looks need 1.5 times of the kept time for 10 minutes. A way that fails, or that ended the app twice, is not used again.
- A look that does not come back after 20 s means a hanging library: the detection is `FAILED`, the plain features go on. The same after three faults in a row. A detector that has worked before is then opened again by itself, after 10 s, 30 s, 2 min and 10 min, and no more after that;
  10 good minutes begin the count anew. After a hang this waits until the library comes back: when it never does, only a new process helps. `ModelGuard` still decides whether the model may be used at all.
- `OrtRuntime`: processor only, threads that sleep between pictures, buffers made once, the file is read into memory outside of Java's heap. ONNX Runtime sends reports about its use to its maker by default. Here
  `ORT_DISABLE_TELEMETRY` is set **before** the library is loaded, and `setTelemetry(false)` after it; if the first fails, there is no detection. Its provider and its
  two internet permissions are taken out of the manifest. The library works without them.
- **A library cannot take them out for the app that includes it.** `radar-host` carries the `tools:node="remove"` for the
  onnxruntime provider, so every app that builds the host in gets it. For the two internet permissions, each app decides:
  `radar-app` removes both in its own manifest (it has no network); the NexusDrive launcher keeps them (maps and weather) but
  keeps the provider removal, so nothing from the detector leaves the player. The `check<Variant>Privacy` guard runs only on
  `radar-app`, so there is no automatic guard on the launcher side.
- `ModelGuard`: native code can end the whole app. A file is on the disk only while the model is opened and during each of the first 10 detections, never between them, so a
  player that loses its power without a picture is no reason. If the app ended while the file was there, the way that the file names
  is suspected; the second time it is given up. When that was the safe way itself, detection stays off (`Banner.DETECTION_OFF`), the plain features run, and only "Try again" or another version uses the model again.
  Once is no proof, because the power goes off with the engine. So the app cannot fall into a loop. The player
  may also end the app for another reason in that moment; then detection is off without need.
- The sources share one detector. `AnswerWatch` knows the time between two answers for the same source, as the middle of the last five. 1.5 times of it goes to `Tracker` (but always enough until the answer of the next look is there, at most 5 s); with a fixed time a slow player would never see an object twice and so never
  show one. While the picture of a view does not change, its objects stay up to 5 s.
- **Too slow** (`StallWatch.State.TOO_SLOW`): a view counts as not watched when the middle of its last five times is longer than an answer is of use (`LookPlan.lateMs`: a view with few looks gets the time of one more look, because its gaps go up in whole looks), or when no answer came for 1.5 s longer than that. That time is 2 s, and longer for a view that has few looks by plan (half a second divided by its share, at most 4 s) or that was
  left out because nothing had changed. One stall does not count, and the first answer in time ends it. In numbers: the front on a normal road counts as not watched after 3.5 s without an answer, a view with few looks after up to 5.5 s, one that was left out in a standing car after 6 s. In `PaceTest` no view does so while a run of the network takes 350 ms or less; at about 500 ms some do. Meanwhile there are no boxes, except for the thing of an alert that is still told (`CarState.Camera.onlyUrgent`), the side counts as not watched (`Watch`), and the model features say "too slow". Their warnings still come, but late or not at all.
  `SELDOM` is not this: such a view is left out by plan, see "Speed of the player".
  Below that limit, something that moves fast can still be missed, because it is somewhere else at the next look.
- `PaceTest` plays the recorder, the loop, the gates and the engine with a simulated clock and the times of a slow player; `RADAR_PACE=1` prints its table. It compares two versions of the code; it does not tell how fast a player is.

### Symbols
- `Symbols` has one drawing for each `Kind` (`kind_*.xml`, own work), and one for "something moved". `Marks` draws boxes and symbols on Radar's screen, in panel, window and widget,
  so all look the same. The car from above has grey bodies and signs of its own, because an orange bus would look like an alert there. `Painter` draws the symbol of the alert beside its words only when no picture on the surface has marked that thing (`Shown.marked`). `MarkSpot` decides the place: on a big box, beside a small one.
- `Scene.placedMs` is the time of the picture that the boxes fit to, `seenMs` the last look at each object. A surface can compare them with the picture it draws.
- `Scene` has the most urgent object first; it is drawn last, on top. The level shows in the colour **and** in the width of the line.
- No text of `Painter` and `CarDrawing` is smaller than 18 sp. `TextFit` first makes a text smaller, then takes the brief one of `Names.brief`, and only then cuts it. The reason for missing boxes
  stands once for all views; it gives way to an alert when there is no room.
- `onDraw` and `Painter.draw` allocate nothing for a picture of the same size and content.

### Watched or not: `Watch`, `Watched`
- `Watch.of(live, banner)` is the one answer for one camera, on every surface: YES, PARTLY (only for a side with several cameras), STARTING or NOT. A live picture that is looked at too seldom, or not at all, is NOT.
- `Watched.of(state)` has it for each side and gives the title: `Names.title`. The title says that Radar is running only when nothing is missing. `NO_PICTURES` means that no source has a picture and none is on its way.
  With `RadarState.outage` this sign waits until there has been no picture for 3 s (before that: "No side is watched now"), and then stays until the first picture, also while Radar opens the video again.
- The driver sees only these words. The reasons (`Names.of(SourceView)`) stand in the list of the cameras; `Names.help` gives the one thing to do when all sources of the recorder have the same fault, for example "Put the recorder's USB stick in".

### The car from above: `car`
```
RadarState --CarReading--> CarState --+--> CarDrawing.ground (road, lanes, hatching) --> kept bitmap --+--> Canvas
                                      +--> Placed (metres), Ring (ages), Light (alert), Figures (bitmaps) --> CarDrawing.live --+
```
- The normal display of panel, widget and window (`RadarSettings.display`). The live page shows it after a tap on **Show car**. `Shown.car` is null for camera pictures. With the car, `Shown.ids()` is empty, so no picture is
  converted for the surface; `Shown.tiles` has all outside views, so `STATE_LIVE`, `STATE_NO_PICTURE` and `onDetection` speak of all of them.
- `Eye` looks from behind and above, 34 degrees below the horizon. All places are in **metres** on the road (x to the right, y ahead); it turns them into pixels last, so the drawing is the same on each size. `Stage` is the view for one size: the road, and the words in a column at its right side from 0.7 of 720x488 on, else in a band below it. There is no second, flat drawing for small surfaces.
- `CarDrawing.ground` draws the road; a side that nobody watches gets hatching. `live` adds the dots of its halo, a crossed-out camera and "Not watched". On a side that is too slow the figure of an alert that is still told takes the place of the words; the hatching stays. INSIDE never appears. TOP counts for each side that has no camera of its own.
- **The ring** (`Ring`): the blue light of each part of the `Halo` shows how long ago the last look there gave an answer (`SourceView.answeredMs`; a view that was left out because nothing changed does not renew it). Full up to 1.2 s, then 75, 50 and 25 % at 1.8, 2.4 and 3 s, then only the grey line; each step fades in 0.3 s, so nothing blinks. It never means that nothing is there, so it is blue in every theme, never teal or green. With one look a second at each view it stands still; with fewer than about 3 looks a second in all it changes between two looks.
- `Form` says what a thing looks like: vehicles are grey bodies of four sizes, pulled to the size that was measured (`wide`, `along`), and persons, animals and objects are signs above a ring. `Bodies` and `Signs` draw them. Only the own car is white.
- `Figures` keeps all parts as bitmaps. A body looks different at each place, so there is one for each step of 1 m aside and 2 m along, made on a thread of its own and pulled exactly to its place by three of its points. Until it is ready the nearest step is used, and without any a plain form in one colour, so an alert never waits. Amber and red of what is near the car are prepared, one for about two steps around. Without memory (`Shortage`) the small parts, such as signs, plate and own car, are drawn without pictures until there is some again. At most 7 MB; with the ground of a whole screen (ARGB_8888, because fewer colours give stripes in its soft areas) less than 12 MB.
- From far to near (`CarDrawing.live`): halo, rings and outlines, bodies, posts. Then all two-wheelers that something covers once more, also the dashed outline of one that is only expected, and the signs over everything; the "+2" of things without room lies below them and goes to a free spot; the thing of an alert is last. So nobody without a body of metal around him is ever hidden.
- `Posts` puts a sign above its place, beside a body that it would hide, and apart from other signs. `Light` is the colour of an alert: 40 % of it is there in the first drawing, all after 0.3 s, and it goes in 0.4 s. From "Careful" to "Danger" it never gets paler.
- Two views (`Stage.Scale`): driving, and reversing, where two thirds of the room are behind the car. Reversing comes at once; back it waits for 5 s or 12 km/h.
- **How sure:** seen in the last 1.9 s is the body (`Seats.EXPECTED_MS`, so that nothing flickers between two looks); `CARRIED` for longer only a dashed outline, with a dark body in it where the side is not watched; a rough place a pale body on a pale patch. An end of a long vehicle that was never seen (`AroundThing.openFront`, `openRear`) fades away. What is less sure is always paler.
- **Themes:** `Palette` has all colours, for Graphite, Dusk and Teal. The launcher tells its theme with `RadarPanel.theme()` or `RadarPages.intent()`, and `KeptTheme` keeps it for all surfaces.
- `CarState`, `Stage` (places for one size), `Things`, `Words`, `Form` and `CarDrawing` have no Android classes. `LookTest` writes pages with them to `radar-host/build/pictures`. They draw through `Pen`; `CanvasPen` is the one for Android, and a test or a tool on a PC can bring another.
- **With places in metres** (`CarState.places`, all four recorder views in the measured car) each thing stands at its place. Other sources use the same drawing with rough places, see below.
  - `Press` puts metres on the drawing: true to scale nearly up to the end of the drawn road, then pressed together. It only goes up, so order and side are always right. The size of a figure never changes with its distance.
  - One figure for each record. A thing never leaves the band of its lane: OWN stays inside, the others outside. A rough place gets a pale patch as wide as its usual error (`errorAside`, `errorAlong`), at least 0.7 m around it. UNCLEAR stands at its place on a wide pale patch; so does LEFT or RIGHT before the car when `ownPossible` says that it could be in the own lane. Own lane bright, the others a little darker. A two-wheeler may stand on the line, where it rides in a queue.
  - A figure stands across only with `AroundThing.across`. A figure is turned round only for `Way.ONCOMING`, confirmed, seen now, before the car, with the side of the road known, and while the own car stands (`Places.stands`): on the bench 28 of 37 were right then, and 3 of 11 while it drove. Front and rear of a body look nearly alike, only the front has white lamps, so one that is not turned says nothing about its way.
  - A mark of a picture without a record is drawn as well: rough, at its side, lane unclear. The level of a figure is the highest of its marks. On a side that is too slow or left out only the mark of an alert that is still told counts, as without metres.
  - Warnings first, then the nearest: each goes to the next place with room in its lane, a little aside or farther away; two may touch a little. People, animals and two-wheelers are never moved for a vehicle, because they are drawn in front of it. What has no room is counted in a corner of its side ("+2"), never an alert.
  - **Calm** (`Seats`, used by `CarPainter`): only the own lane and the next strip on each side are drawn (also the edge of the road or the first lane of the others): the nearest vehicle and the nearest person or two-wheeler before and behind in each, and all that is beside the car. While the car reverses all within 9 m is drawn. What has an alert is always drawn, at once. Nothing else is counted or drawn.
    Each view is looked at about once a second, so each figure has a seat that goes on with the smoothed speed between two looks, and a correction is spread over about a second. A seat outlives a lost record by 1.3 s and takes over a new one nearby. Another name must last 1.5 s. What the lane or other figures move is an offset that gets less smoothly (`Placed.glide`). On its way a figure goes around the own car, not over it (`Placed.around`), and it grows or gets shorter at 7 m/s at most.
    This is for the eyes only: `Around` and the alerts do not know it, and the colour of an alert ends with its mark. Measured on ten minutes of traffic, at the pace of a player, four of them not used for the settings: figures appearing per minute 339 before, 50 now; steps of more than 40 cm within a drawing, per figure and minute, 27 before, 0.75 now; the usual error of the places 1.6 m before and 1.5 m now; the drawings with an alert are the same.
  - Brightness changes in 0.5 s, and the wide patch of an unclear lane comes after 1 s and only while driving. The colour of an alert is there at once. All colours are in `Palette`.
  - `Placed` needs no memory for a drawing. It says `moving` only while a figure moves by 3 cm or more.
- **Without them places are rough.** `Placed.guess` says which edge of the picture is which side of the car. The boxes come from the picture that the driver has confirmed, so turn and mirror are done already. A big or low box is near. The figures are pale on a patch, because their place is not sure.
  In the view from above a vehicle over the middle of the picture is the own car (`Scene.ownCar`) and is left out. The first sight is at once, later movement is smoothed (250 ms), and a thing without a track is gone at once.
- `CarPainter` keeps the ground as a bitmap and draws it again only when the state of a camera, the view, the theme or the size changes. While something moves the surface is drawn again soon; otherwise only when `CarState.same` says that something differs, or `Drawn` that time alone changes the blue light, the lines of the lane or the view, and every 2 s. `Scene.changes` counts what can be seen. `Radar` tells its listeners at most every 60 ms.
- **How often** (`Pace`): up to 25 pictures a second on panel and live page and 15 in the floating window, but the pictures may take only a third of the time of one thread (half where the graphics chip draws), so a slow player gets fewer, at least 5, and the detector keeps most of its share. An alert that comes, changes or goes does not wait for this. `Redraw` does it for the views: one waiting order at a time, because Android would keep each delayed one. Camera pictures: 10.
  Not in this third: the pictures of vehicles that `Figures` makes on its own thread of low priority. With six vehicles passing at 5 m/s these were about 21 a second (39 before amber and red were prepared for fewer steps), and on a PC they took half to two thirds as much time as the drawing itself, without its ground. When nothing passes there are none. Not measured on a player.
- **Panel of the own launcher** (`PanelCanvas`): drawn by the graphics chip (`Surface.lockHardwareCanvas`) where that works. `ChipTrial` counts starts of the process whose first pictures (three, and three seconds) had no good end: after two of them, after an exception, or when more than half of 40 pictures take longer than 60 ms, the processor draws until the app is installed anew. The way back needs a second `Surface` object of the same surface, because one that the chip has used cannot be locked for the processor. Panels of other apps are always drawn by the processor.
- "Something moved" comes from the one alert (`MOVED_NEAR`). While a more urgent alert is shown, its sign is not.
- `ui.CarScene` is the still picture for an app that has Radar built in: `new CarScene(context)`, `setDim(0..1)`, and the colours `GROUND`, `TEXT` and `TEXT_DIM`. It needs no running Radar and no process of Radar.

### Surfaces and outside: what they get
```java
Radar.get(c).listen(listener) / unlisten(listener)      // RadarState on the main thread
Radar.get(c).addSink(sink)   / removeSink(sink)         // pictures; only while visible
Radar.get(c).settings();  save();  retry(id);  choose(motion);  cameras(answer);  screenAllowed(code, data);
```
- `RadarState` does not change: `running`, `settingUp`, `sources` (`SourceView`), `alert`, `features`, `motion`, `model`, `outage`.
- **Starting.** A side is `STARTING` from its first picture to its first answer, for up to 20 s; only then it is "stopped". `RadarState.starting()` is true until every side has had its answer. No surface may say "running" before.
- Show a picture only while `SourceView.live()`, and boxes only while `banner.live()`. Cover old pictures. A live picture without boxes needs its word of `Watch`,
  for example "Front: not watched".
- `state.soundFailed`: the player did not play the last tone. Do not show the sound as switched on without a word about it. `Sounder` tries again with a later alert.
- `scene.copyTo(own)`; never read the fields of a shared `Scene`.
- `Names` has the texts for alerts, places, states and features, the same on all surfaces.
- `Alert.NONE` means "nothing to report". No surface may say clear, safe or free.
- Screens and windows with pictures use `FLAG_SECURE`.

- `state.otherApp`: do not cover the screen now. The floating window goes away then, and also while the driver has chosen reversing.
- Texts for a source come from `Names.of(SourceView)`, because a part of the screen needs other words than a camera.
- The camera set-up does not open, and closes, while the speed is known and above `STANDING_MAX`.
- `RadarService.startWithScreen` hands over the answer to Android's screen question. `startSetUp` does it for an open set-up while Radar is stopped; nothing is saved for that. `Radar.start(false, ...)` is only for "start with the car" and `startRadar()`.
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
- For the launcher that Radar is built into (same UID, since version 4): no approval; `startNow()` starts after a tap without the owner's switch; `ownCamera()` names the camera that the launcher opens itself; `startRadar()` works once in
  each start of the car (`StartOnce`; a sleep of the player of a minute or more counts as one), because Android's message about the start and the card both ask; `night()` has no effect on the pages any more. `onSetUp()` tells every launcher whether anything is set up.
- **Radar comes back.** The service is `START_STICKY`. When the process was ended while Radar ran, by Android, a pulled stick or an update, Radar goes on without a tap (`StartOnce.mayComeBack`), at most five times in ten minutes.
  A stop by the user, or by Radar itself, clears that. After it no camera is opened that "start with the car" would not open. Three ways lead there, and none of them looks again and again:
  - Android starts the service again after 1 s, then 4, 16 and 64 s; but after the second fault within a minute only after half an hour.
  - A launcher that has Radar built in holds a connection to `RadarService` without `BIND_AUTO_CREATE`. It starts nothing and keeps nothing alive, it only tells when the process ends. Then the launcher calls `RadarService.again()` after a pause that grows.
  - `StartReceiver.ask()`: the launcher asks each time when its **own** process starts, also when another app is in front. A player that ends all apps with the engine also throws away the restart by Android,
    and the card on the home screen can ask only while it is seen.
  - From Android 11 on all this ends in the notification to tap, unless a page of the app is in front (`OpenScreens.inFront`), see `RunPlan.comeBack`.
  - `StartOnce.Memory` counts how often Radar has come back. A tap, the start with the car and each new start of the player forget the old count, so what went wrong in one drive says nothing about the next.
- When Radar's process ends, `PanelLink` unbinds and binds again after a pause of 1 s that grows to 30 s. A connection left alone would start the process again at once, each time.
- Two screens of one app share one session, and the newest surface counts. `closeMine()` (version 4) ends the panel only when it is still the caller's own, and waits until his surface is not drawn any more (`DrawLoop.awaitGone`).
- Draw with a `PictureSink` into the surface, at a low rate.
- `RadarPanel` in `radar-client` binds without lifting the priority of Radar, so that Android can still give the camera to the app with the reversing view, reconnects and hands over a `SurfaceView`; the sample is in [LAUNCHER_API.md](LAUNCHER_API.md).

### Switching parts on
`outside_flags.xml` switches panel, widget and start receiver on in the manifest. All three are on. A build for one launcher can switch parts off.

## 5. Permissions

| Permission | Why |
|---|---|
| `CAMERA` | pictures; not asked for and not used with the recorder |
| `READ_EXTERNAL_STORAGE` (up to Android 12), `READ_MEDIA_VIDEO` (from 13) | the newest video of the player's recorder; `RadarNeeds.atFirst` tells a launcher what its first page has to ask for |
| `READ_MEDIA_VISUAL_USER_SELECTED` (from 14) | only so that Android says honestly when the user has picked some videos; Radar then explains why that is not enough |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | speed, only while Radar runs; Android wants both together |
| `FOREGROUND_SERVICE`, `..._CAMERA`, `..._LOCATION`, `..._MEDIA_PROJECTION` | the visible service and what it may use |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Android 14 and newer want a type for each service; used only when Radar reads the recorder's video and the location was refused |
| `POST_NOTIFICATIONS` | its notification with Stop, from Android 13 |
| `SYSTEM_ALERT_WINDOW` | small floating window; the user allows it in the Android settings |
| `RECEIVE_BOOT_COMPLETED` | "start with the car", off at first |

There is no `INTERNET` permission, and none may be added; the build checks it. No permission to write files: reports go where the user saves them.
The folder that the owner chooses for the recorder is a right of Android for this one folder, only for reading. `requestLegacyExternalStorage` lets Android 10 read by paths; newer ones ignore it.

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
