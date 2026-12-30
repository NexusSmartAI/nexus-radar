# NexusRadar: guide

Radar is **only an aid**. It can miss things, react late or be wrong, and no alert never means that the way is clear. It is in early development.
Earlier versions were tried in one car, and the detection was tested with recordings of its cameras. This version has not been tried in a car yet.
People, vehicles and animals are recognised only with a small [general model](../models/MODEL_CARD.md). What that means for each feature is in the table [below](#features).

## Install

1. Download the APK from the [releases page](https://github.com/NexusSmartAI/nexus-radar/releases). It is signed. Or [build it yourself](#build-and-sign).
2. Copy it to a USB stick, open it with the file manager of the player and allow the installation. Android may ask you to let the file manager install apps.
3. Play Protect may ask or warn, because the app does not come from the Play Store and Google does not know it. That is no sign that the app is good or bad.
   Go on only if the file is from the page above and you trust it.
4. Open **NexusRadar**, read the first notice and tap **Agree and start**.

A newer version is installed over the old one and keeps your settings. Android refuses that when the two are signed with different keys, for example your own build and a release;
then remove the old one first, which also removes its settings.

## Set up

Only while parked.

**Players with a 360 app of their own.** Nothing has to be set up. Read the notice, tap **Agree and start**, and answer Android's questions about files and location once. Then Radar starts by itself. Radar opens no camera there, so the
360 app works as before. Radar reads the video that the recorder of the player writes, and it starts with the car.
- The recorder must be switched on, and its USB stick must be in. If your recorder can write inside of the player, Radar finds the video there too, and no stick is needed; whether a player can do that is up to its maker. If not, Radar says so: "Put the recorder's USB stick in" or "The recorder does not write a video now".
- If the recorder stops writing while you drive, or its stick is gone, Radar shows that it has no pictures and makes one short sound. No side of the car is watched then. Radar tries again by itself. "Sound off" also switches this sound off.
- The picture comes from a file, so it is a little late. On a PC with real videos it was about 0.1 seconds. On a player it is not measured yet, and Radar cannot measure all of it itself.
- Cameras that were chosen by hand in an older version are replaced by the four views. Under **Cameras** you can change the area of each view or take one out.
- It was made for a recorder that writes `.ts` videos with H.264 to `DCIM/Camera`, four views in one picture. On Android 10 and newer, Android may keep such files closed for other apps.

**Players with free cameras:**

1. Open **Cameras** and allow the camera. Tap a camera in the list.
2. Follow the steps: where it looks, whether it is upright, whether left and right are swapped, and which area counts. Confirm while the picture is live.
3. For a 360 system whose cameras are not listed: show its picture as a small window, then choose **Add a part of the screen**. Android asks each time.
   Also mark a fixed place of that picture, such as a button or the drawn car, so that Radar notices when something else is on the screen.
4. For the lane, also draw the horizon and confirm that straight things look straight. In a strongly bent (fisheye) picture this feature cannot be used. The front view of the recorder is different: Radar knows its lens and needs no set-up.
5. Allow the location. Without it, "Something moved near the car" and "Leaving the lane" do not work, because they need the speed.
6. **Test your reversing camera**, as described in [TEST_ON_CAR.md](TEST_ON_CAR.md#5-reversing-view-the-most-important-test). If the factory reversing picture is late or missing
   while Radar runs, remove that camera in Radar or do not use the app.
7. Go to **Live** and tap **Start**. While Radar runs there is a notification with **Stop**.

If Radar finds four like cameras, it proposes the usual order on one page: tap two pictures to swap them, then confirm. If the camera service of the player fails right after Radar has opened a camera, Radar
never opens one there again.

## Features

"Plain" features use ordinary image processing. "Model" features need the detector. It is a published model for everyday photos,
not made for car cameras, so all of them are **experimental**: they miss things, and they can warn about nothing.

| Feature | Camera | Speed | Kind | Status |
|---|---|---|---|---|
| Something moved near the car | any outside | standing | plain | needs no set-up with the recorder; in recordings of a standing car all 36 reports were real movement, but small or far things are missed |
| Leaving the lane | front | over 60 km/h | plain | experimental: **off** until you switch it on under **Features**; never tried at this speed |
| Lens dirty, covered, dazzled or too dark | all | any | plain | tested with drawn pictures only |
| Picture frozen or camera lost | all | any | plain | tested with drawn pictures only |
| People, animals, vehicles close to the car | any outside | up to 15 km/h | model | experimental, not tried in a car in this version |
| Crossing traffic while reversing | rear | up to 10 km/h | model | experimental, not tried in a car in this version |
| Vehicle beside you | left, right | over 20 km/h | model | experimental, not tried in a car in this version |
| Traffic from behind before opening a door | left, right, rear | standing | model | experimental, not tried in a car in this version |
| Car ahead has driven off | front | standing | model | experimental, not tried in a car in this version |
| Closing in fast on what is ahead | front | over 20 km/h | model | experimental, not tried in a car in this version |
| Too close behind the vehicle ahead | front | over 40 km/h | model | experimental, not tried in a car in this version |
| Low obstacle such as a pole or kerb | any outside | up to 10 km/h | model | not in this version; the model does not know them |
| Tired driver | inside | over 20 km/h | own face model | not in this version |

The speed comes from GPS, if you allow it, also to know that the car stands. Without it, for example in a garage, features that need the speed stop and say that it is not known.
Of the plain features only the two about the camera itself (lens, frozen or lost) work at any speed and without GPS.

**The plain words.** Radar says an exact name only when it is likely right. Else it says what kind of thing it is:

| Word | It means | Examples |
|---|---|---|
| **Vehicle** | something that drives, but Radar is not sure what | three-wheeler, van, small lorry, bus from behind, every vehicle that is far away |
| **Animal** | an animal, but not sure which | goat, calf, monkey, elephant |
| **Road sign** | a sign or a light beside the road. Radar cannot read it. The word is prepared for a later model; with this one it does not appear | |
| **Object** | something stands low and near, and Radar does not know what: up to about 2.5 m before or behind the car in its way, or beside a door. Also something that looked like a big animal but has not moved for 10 seconds | box, chair, flower pot |

Vehicle and Animal warn just like an exact name. A plain word is no fault: more exact names come with a model that is trained with pictures from the car.

**Boxes, names and symbols.** Each person, vehicle or animal that Radar finds has **one** mark. Which one depends on the place:

- In the car from above it is a figure seen from above. In a very small window it is a small symbol instead, in calm blue-grey.
- On the large live picture it is a box with the name above it.
- On the small camera pictures it is a box with a symbol: walking person, bicycle, motorcycle, car, bus, lorry, train, dog, cat, cow, horse or sheep. The plain words have symbols of their own.
  The symbol stands on the thing, or beside it when it is small.

A thicker line in amber or red means an alert. A question mark with lines behind it means that something moved
and Radar does not know what it is. The model does not know three-wheelers and vans: they are shown as Vehicle, sometimes wrongly as a car, a bus or a lorry, or not at all. About one of nine exact names of vehicles is wrong, mostly a van called Car, and such a mistake can stay as long as the thing is seen.
An exact name can come a moment after the plain one.
An Object never gives an alert, and this model finds no road signs. In moving traffic Radar misses many things: in a test with recordings only about half of the near ones had a frame at a given moment. No symbol never means that nothing is there.

**Lines of the lane.** With the recorder nothing has to be set up. Three things are needed: Radar may use the location, the front picture stands large on **Live**, and the car drives at least 20 km/h. Then Radar puts thin light lines over the painted lines of your lane in the large front picture, and only while it surely sees them. One line is enough.
The warning **Leaving the lane** is off at first. Switch it on under **Features** if you want to try it. Over 60 km/h it then warns once when the car runs over such a line, **also when you overtake or change the lane on purpose**. It is silent when the turn signal is on, or was on in the last 5 seconds, if your player tells Radar the signal. Radar does not know which side the signal is for.
In one daylight drive it found the lines in about 7 of 10 pictures that had some; about one of 11 shown lines was in a wrong place, mostly on a kerb. Wet roads, worn paint, short dashes and bends are often missed. Night was not tested. No line, or no warning, says nothing about the road.

**Road signs and other obstacles.** Do not count on Radar for road signs, walls, posts, gates or kerbs: it finds nearly none of them. Simple ways to find them were tried with real recordings: the sign finder marked shop boards and vehicles and no real sign, and walls behind the car were taken for ground. This needs a model trained with such pictures.
Do not wait for a mark when you park.

**"Detection is off: it closed the app last time."** The detection library ended the app twice soon after it began. Radar leaves it off then, and everything else runs. Tap **Try again** on **Live** to
use it once more. If this comes again, leave it off and report it.

**"Front: not watched".** Radar does not look at this side now, or too seldom to help you: there is no picture, the picture stands still, the detection is off, or the player is too slow at the moment. Look yourself. The other sides go on.
Tap **Show why** or the line of text on **Live**: **Cameras** then says the reason for each camera.
"Too slow" means that the answers for this camera usually come too late to be of use, or that none has come for a while: 3.5 seconds for a view with many looks, up to 5.5 seconds for one with few, for example the rear on a normal road, and 6 seconds in a standing car.
**So Radar needs some seconds to notice that it does not watch a side.** A warning can still come from there, but late or not at all.

**"Radar has no pictures".** Nothing at all is watched. After 3 seconds Radar shows one large sign and makes one short sound. In a standing car the sound comes after 15 seconds, and after a start of the player both wait up to 45 seconds. With a recorder, look whether its stick is in and whether it records.

**"No side is watched now".** The pictures come, but the detection does not answer. Radar shows the same large sign with one short sound, and tries a few times to start the detection again by itself. If the sign stays, park and start Radar again.

**What Radar often does not show, even near the car.** It looks at one view after the other, so each view waits for its turn.
- **Fast things close by.** In a test with made-up pictures, a thing that crossed the picture in two seconds or less had almost never a mark. One that took three seconds or more had one for about two thirds of the time. A motorcycle that comes past can be gone before Radar has looked.
- **Near things in general.** In recordings only about half of the near ones had a mark at a given moment by day, and about a third at night.
- **Close behind the left rear corner of your car.** The rear camera sees your own tail lamp there, and the detection takes it for a person, so Radar leaves out what it finds in that small corner. A child of less than about 1.2 m there can be hidden by this. Look yourself.

Radar does not stitch single cameras into a top view, does not show distances in metres, and controls nothing in the car.

## The live picture

**Live** shows one large camera picture with a box around each found thing and its name above it: Car, Vehicle, Person and so on. In NexusDrive a tap on the card of Radar opens it.

![Drawing of the live page: a large picture of a road with boxes around vehicles, a motorcycle, an animal and a person, and four small pictures beside it](pictures/live-boxes.png)

*A drawing, not a screenshot.*

- **Another view:** tap a small picture, or swipe over the large one. **Show all** shows the pictures side by side, **Show one** goes back.
- **Larger:** tap the large picture. Tap it again to go back.
- **Auto view:** rear while reversing, else front, as far as the player tells Radar. A view that you tap stays for 20 seconds. Tap **Auto view** to switch it off; then the view stays.
- **Buttons and switches:** a word on a button says what a tap does. The tools with a small switch beside the icon are on or off: **Sound**, **Auto view**, **Parking** and **Reversing**. Choose the last two only when Radar cannot know it, for example in a garage without GPS. **Stop** stands apart.
- **Colours:** white: found. Blue: near. Amber or red with a thicker line: careful or danger.
- Recognising takes longer than showing a picture, so the boxes are moved along with the things. They can be a bit beside them. An old box gets paler and goes away.
- "late" beside the name of the view means that the picture is more than half a second old. A picture that is not live is covered and says "not watched"; **Cameras** says why.
- No box never means that nothing is there.

## The car from above

The normal display of panel, widget and floating window: your car in the middle, front up, and a cone of blue-grey light for each side that is watched.

| You see | It means |
|---|---|
| a blue-grey cone | Radar looks there now. It does **not** mean that nothing is there |
| a dark, hatched cone and "Front: not watched" | Radar does not look there now. **Cameras** says why |
| a figure: person, two-wheeler, car, bus, lorry, animal, box | something was recognised, which is experimental. One figure for each thing |
| a plain block with one window | a vehicle, and Radar is not sure which kind |
| a question mark between two waves | something moved there, and Radar does not know what |
| an amber or red cone, and the same colour around a figure | "Careful" or "Danger" at this side, because of that figure; the line below says it in words |
| a crossed-out camera | Radar has no pictures at all |

**The places are rough.** Radar guesses them from the picture; they are no distances. At most three things are drawn on each side, or two in a small window, the most urgent first.
"+2" there means that two more were recognised.

**Settings**, **Display** changes panel, widget and floating window to the camera pictures. On **Live**, tap **Show car** to see the car, and **Show pictures** to go back.

## Widget, floating window and panel

- **Widget:** add "Radar status" on any home screen that supports Android widgets. It shows the state, the last alert, Start or Stop and, when it is
  large enough, a small car from above or picture, and the symbol of the last alert.
- **Floating window:** for launchers without widgets. Switch it on in Settings; Android asks for its permission.
- **Start with the car** (Settings) also allows the launchers that you approved to start Radar. Radar first asks you whether you have tested the reversing camera. After you add
  a camera, test it again. On Android 11 and later you must tap a notification.
- **Live panel:** launchers that support it can show the car from above, or the live pictures, and the alerts inside their own screen. You approve each app once. Developers:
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

Needs JDK 17 and the Android SDK 35 with build-tools 34.0.0.

```sh
./gradlew testDebugUnitTest
./gradlew :radar-app:assembleDebug
./gradlew :radar-app:assembleRelease
```

The debug APK can be installed as it is. A release APK that you build yourself is unsigned, and Android does not install it, unless the signing variables are set;
see [ARCHITECTURE.md](ARCHITECTURE.md#1-build).

| Folder | What |
|---|---|
| `radar-core` | engine, features, cameras (Android library) |
| `radar-host` | pages, service, widget, panel, floating window; also built into NexusDrive |
| `radar-app` | the app: its manifest and icon |
| `radar-client` | small library for launchers, no dependencies |
| `models` | the detection model and its description |
| `licenses` | licences of the works of others in the app |
| `training` | tools to train the model on your own PC, never run with real pictures yet |

## Licence

[Apache License 2.0](../LICENSE), without any warranty; see also [NOTICE](../NOTICE). Works of others in the app: ONNX Runtime (MIT, Microsoft) and the model YOLOX-Nano
(Apache 2.0, Megvii). All texts are inside the app: **Settings**, **About and notices**, **Read the licences**.
