# NexusRadar: details

The [README](../README.md) shows it in pictures. Here are the words: what it does, what it misses, what it needs, and how to install and build it. Every setting: [guide](GUIDE.md).

## What you see

Your car on the road, from behind and above, in 3D. Everything in the pictures of the README is made up.

| In the picture | It means |
|---|---|
| white car | your own car |
| grey body | a vehicle. Its shape tells the size: two-wheeler, three-wheeler, car or van, long vehicle. It is not the exact kind |
| ring with a person | a person |
| ring with a paw | an animal |
| star | an object |
| white lamps on a vehicle | it comes towards you. Only while your own car stands, and most oncoming vehicles do not get them |
| wide pale patch | Radar is not sure of the lane. Take it as if it were yours |
| dashed outline | no camera has seen it for about two seconds, but it is expected there. It goes away after a moment |
| blue light beside your car | Radar has just looked there. It does **not** mean that nothing is there |
| dots beside your car, hatching, **Not watched** | Radar does not look at this side now |
| amber, **Careful** | something matters on this side |
| red, **Danger** | the same, more urgent |

More signs: [guide](GUIDE.md#the-car-from-above).

**The lanes are off at first.** They are right only in a car whose cameras sit like those of the one car that was measured, and Radar cannot find that out by itself. If yours do, say so under **Settings**, **Lanes and places in metres**.
Without them each thing is drawn at its side of your car, only roughly near or far.

> **It is only an aid, not a collision warning.** It misses things, it can react late, and it can be wrong. When it
> shows no figure and gives no alert, something can still be there. Always look around yourself.

## State

**Experimental. Do not rely on it.** The numbers below were measured with versions up to 0.5.2; the newer ones were not measured in a car.

- **One car.** Versions before 0.5.0 were tried in one car, on one player with Android 9, on several days. What is new from 0.5.0 on (the lanes, the 3D picture, the set-up of other recorders and
  much of the detection) was tested on a PC only, with recordings of that car.
- **It is late.** In that car each camera was checked about every 2 seconds, and what the screen showed was about a second old. In that time a car at 50 km/h drives 14 metres.
- **It misses a lot, and is sometimes wrong:**

| In recordings of that car, played on a PC | |
|---|---|
| Near things that had a mark at a given moment | about half by day, a third at night |
| Marks at a wrong place | 9 to 15 for each 100 views |
| Vehicles beside your lane, but drawn in it | up to 2 of 100 |
| Vehicles ahead in your lane, but drawn in another one | up to 4 of 100; within 10 m, while driving, 2 to 5 of 100 |
| Vehicles ahead in your lane, but drawn with "?" for "not sure of the lane" (a sign of earlier versions, no longer shown) | 5 to 15 of 100 |
| White arrows at oncoming vehicles, only while your car stood (a sign of earlier versions, no longer shown) | 33 of 49 were right |

No person judged these: the reference came from the same detection model and our own calculation, so what the model never sees is not even counted. More: [model card](../models/MODEL_CARD.md).

- The other two [ways to get pictures](#where-the-pictures-come-from) have not been shown to work in a car yet, and no recorder but the one of that car was tried.
- Nobody knows yet how it works in other cars, with other cameras, or in rain.

## What it does

- **Shows the road around your car in 3D** with one figure for each thing. When two cameras see the same thing, Radar tries to join them to one figure; that is a guess, and two can stay. The places are guessed from the picture; they are no distances. The lanes need the recorder that Radar knows and
  your word that the cameras sit as in the measured car. Else Radar shows only the side and a rough near or far.
- **Says what it does not know.** A side that is not watched is hatched and says so. A thing of an unsure kind is a Vehicle, an Animal or an Object.
- **Shows the camera pictures**, one large or all side by side, with a box and a name for each thing.
- **Gives hints** by picture and sound: someone or something close to the car, crossing traffic while reversing, a vehicle beside you, traffic from behind
  before you open a door, and the car ahead that drives off, comes near fast or is too close.
- **Notices movement** near the car while it stands, and trouble with a camera: dirty, covered, dazzled, frozen or lost.
- **Draws the lines of your lane** thinly on the front picture of a recorder that it knows. A warning when you leave the lane over 60 km/h is there too, but off.
- **Shows itself in other places:** a home screen widget, a small floating window, and a panel inside launchers that support it.
  It is also **built into our launcher [NexusDrive](https://github.com/NexusSmartAI/nexus-drive)**. Then you do not need this app: remove it, because only one of the two can run.

Each hint works only at certain speeds: people, animals and vehicles close to the car up to 22 km/h, closing in fast from 18 km/h on, **Too close** from 20 km/h on. [Table of all features](GUIDE.md#features).
**Too close** needs the picture of a 360 recorder that Radar knows and **Lanes and places in metres**, so it is not there at first. [How it works](GUIDE.md#limits).

### Where the pictures come from

| Your player | What Radar does |
|---|---|
| It has a recorder and a 360 app of its maker that Radar knows | Nothing to set up. Radar reads the **video that the recorder writes** to its USB stick or memory card, a moment later. It opens **no camera** there, so that it does not disturb the 360 app |
| It has another recorder | You choose **Use the recorder's video** and answer a few questions, see below. Again no camera is opened |
| It gives its cameras to other apps | Radar opens a camera **only after you have read a warning and allowed it**, chosen the camera and confirmed where it looks |
| Its 360 picture is only visible on the screen | Radar can read a part of the screen, if you allow it. Some players show that part as black |

**A player that Radar does not know** counts as one with a 360 app: Radar opens **no camera** and asks first. Choose the cameras only when your player has no 360 picture. Read the
warning: opening a camera beside a 360 app can stop its picture, also while you drive backwards.

**The set-up of another recorder** asks how the picture is divided, which side each part shows, and whether left and right are swapped. One to four views in one video work, and one video for each camera.
Radar marks what it has found, but you decide. A side without a view is not watched. [All steps](GUIDE.md#set-up).

Radar cannot look at all views at once. The most important one comes first: the rear while reversing, the front above about 20 km/h, all sides in slow traffic. With the recorder that Radar knows none is
left out for long. Elsewhere a slow player leaves out the sides that matter least at the moment; they are shown as not watched.

## What it does not do

- **It does not say that the way is clear.** It cannot know that.
- **It does not brake, steer or control anything**, and it does not measure distances.
- **It does not follow the road.** Your lane is always drawn straight, also in a bend.
- **It does not find everything.** Its [model](../models/MODEL_CARD.md) was made for everyday photos, not for car cameras. It practically never finds road signs, and it does not know poles, cones and kerbs.
- **It does not know every kind.** When it is not sure it says only Vehicle, Animal or Object. A three-wheeler or a van is a Vehicle, and the rider of a motorcycle is sometimes called a Person.
- **It does not work with every player.** Some keep their cameras for their own app, and some recorders write another form of video.
- **It does not replace your reversing camera.** Test that one first, as shown below.

## What you need

- A car player or other device with Android 8.0 or newer and an ARM processor.
- One of these: a recorder whose video can be read while it is written (`.ts`, or `.mp4` in pieces), with one to four views in one picture or one video for each camera; at least one camera that Android gives to apps; or a 360 picture on the screen.
- For the recorder's video: the permission for files, or for photos and videos from Android 13 on. Where Android keeps the video closed all the same, choose
  [the folder of the recorder](GUIDE.md#set-up) yourself. Only Android 9 was tried; the others follow from the rules of Android.
- GPS with reception. Most hints depend on the speed.

## Install

Only while parked.

1. Look on the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases) for the newest version (about 30 MB). If it is older than what is described here, you can [build it yourself](#build).
   Copy the APK to a USB stick.
2. Open it with the file manager of the player, and allow that app to install others if Android asks.
3. Play Protect may warn, because the app does not come from the Play Store. Go on only if the file is from the page above and you trust it.
4. Open **NexusRadar**, read the notice and tap **Agree and start**. Android then asks for the files (videos on Android 13 and newer) and the location.
5. With a recorder that Radar knows it now starts by itself. On other players choose next where the pictures come from: the recorder's video, or the cameras after a warning. Do this only while parked.
6. **Before you drive, do the [reversing camera test](TEST_ON_CAR.md#5-reversing-view-the-most-important-test).** If the reversing picture is late, black or missing while Radar runs, remove that camera in Radar or do not use the app.

Every step in detail: [guide](GUIDE.md).

## Build

You need JDK 17 and the Android SDK 35 with build-tools 34.0.0.

```sh
./gradlew testDebugUnitTest
./gradlew :radar-app:assembleDebug
```

The debug APK is in `radar-app/build/outputs/apk/debug`. More: [build and sign](GUIDE.md#build-and-sign).

## Privacy

- **No internet.** The app does not have that permission, and the build stops if a library brings it.
- **No recording.** Radar saves no pictures. The videos of the recorder are only read.
- **No account and no advertising.** Nothing is sent to us.
- Another app gets the pictures only after you allow it, or if you add the widget.
- NexusDrive itself uses the internet for weather and map, also when Radar is built in. Radar gives it no pictures to send.

Every permission: [privacy](PRIVACY.md). When you report a fault, do not post your location or pictures with licence plates or people.

## Licences of parts

The app contains ONNX Runtime (MIT, Microsoft) and the model YOLOX-Nano (Apache 2.0, Megvii). You can read all licences in the app: **Settings**, **About and
notices**, **Read the licences**. See also [NOTICE](../NOTICE).
