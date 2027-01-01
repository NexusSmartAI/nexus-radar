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
(3) the video that the player's own recorder writes while driving, to a USB stick, a memory card or the storage of the player: its newest picture holds four views, front and rear above, left and right below. Read only, nothing is written there.
On a player with a 360 app of its maker only (2) and (3) are used, and (3) is set up by itself: no question, no choice of cameras. Opening a camera beside such an app ends the camera service of the first tested player, so Radar never does it.
A player that is not known counts as one with a 360 app: Radar opens no camera there before its owner has chosen this after a plain warning. A known 360 app, an app of the player that looks like one, and a crash of the camera service cannot be overruled.
Any other recorder needs a set-up of a few taps, while parked: one to four views in one video, or one video for each camera. Radar finds the video that grows and may propose how it is divided; the owner says the side of each view, whether it is swapped, and its lens. Only what he has seen live and
confirmed is used. A side without a view is "not watched". Views of unequal sizes: he moves the borders with a finger; they may not lie over each other. What cannot be read, or whose names do not tell the cameras apart, is refused with a plain reason. During the set-up nothing else of Radar reads the stick.
On a slow player views that matter least now may be left out; they are shown as not watched, with the reason. The four views of the first player are never left out.
When the camera service of a player crashes just after Radar has opened a camera, Radar never opens one on that player again. With four like and free cameras Radar proposes the usual order, and the user checks it on one page.
Every minute one line of numbers about speed, processor time and memory is kept in the private storage, at most 1 MB, without pictures, places or anything that was seen.
Never open a camera Android reports as in use. Never disturb the factory reversing view: give the camera up at once, reopen only after a tap. (Built into a launcher that can read from the player whether the car drives backwards, also some seconds after a clear "no".)
Only one or two cameras may open at a time on many players: measure, then take turns or say so.

## Features
Each is separate, can be switched off, and has written conditions. "Model" needs the trained detector, "plain" works with ordinary image processing.
| Feature | Views | Speed | Needs |
|---|---|---|---|
| People, animals, vehicles close to the car | any outside | 0-22 km/h | model |
| Something moved near the parked or just starting car | any outside | standing | plain |
| Crossing traffic while reversing | rear | 0-10, moving back or chosen by the driver | model |
| Vehicle beside you (blind spot) | left, right | over 20 | model |
| Vehicle or bicycle coming from behind before opening a door | left, right, rear | standing | model |
| Car ahead has driven off | front | standing | model |
| Closing in fast on what is ahead | front | over 18, so that no speed is without one of the two | model |
| Too close behind the vehicle ahead, as a time gap estimate class (low, very low): from the places in metres, amber without a tone and red with one; another straight camera only after set-up | front | over 20, with drawn lines over 40 | model |
| Leaving the lane | front: the recorder's view without set-up, another camera only when straight | over 60 | plain, lane lines seen; off until switched on |
| Low obstacle (cone, pole, kerb stone), experimental | any outside | 0-10 | model |
| Tired driver, experimental | inside | over 20 | separate face model, not in version 1: show as not available |
| Lens dirty, covered, dazzled or too dark | all | any | plain |
| Picture frozen or camera lost | all | any | plain |
Speed from GPS if allowed; without it features that need speed are off and say so. The recorder's views need no set-up; other fisheye views need their own (area of interest and horizon lines drawn by the user).
Lines of the own lane: in the recorder's front view, from 20 km/h, thin lines on the large live picture only while they are surely seen. Never a filled or green lane, and never on a late picture. No line never means that there is none.
Leaving the lane there: one line is enough, silent with the turn signal and 5 s after it (if the player tells the signal; it does not tell the side), once for each time.
Not in this version, because tests with real recordings failed: a search of our own for road signs and for standing obstacles such as walls, posts and gates. What the model itself is sure of is shown, see Names; with the present model that is hardly ever a sign. Both need a trained model, see ARCHITECTURE.md. Speed limits are never read.
Alerts: one at a time, the most urgent first; border and place sign plus short tone; cool-down; tones by urgency; mute. Thresholds in one documented file.

**Names.** An exact name is shown only when it is likely right. Else the word of the group: Vehicle, Animal, Road sign, Object. A wrong exact name is worse than a plain one. Vehicle and Animal count for alerts like
their group; when it can be a two-wheeler, the careful limits count. A plain Object is shown only near and in the way (2.5 m before and behind, 1.8 m beside), and like a sign it never gives an alert. A measured size that does not fit takes an exact name away.
Names that make no sense on a road (elephant, bear, zebra, giraffe) are not said: such a thing is an Animal, and after 10 s without moving an Object that keeps its mark. A surely seen thing is never left out because its kind is not sure. Low obstacle needs a model with such classes.

## Ways to use it
1. Full app: one large live picture with a box and a name for each found thing, and all views as small pictures to choose from; or all pictures side by side; or the car from above; status and alerts.
   The view changes by itself (rear while reversing, else front) unless the user has chosen one. Boxes belong to the picture that is shown; old ones vanish. A picture that is not live is never shown as live.
2. Android home screen widget (AppWidget) for any launcher that supports widgets: status, last alert, start/stop, small picture at a low rate only while running. Sizes from 2x1 to 4x3.
3. Live panel for launchers that support it: a documented bound service. The launcher gives a Surface and size, Radar draws the live picture and alerts into it. Needs an approval by the user per calling app
   (package and signing certificate). Versioned interface, small client library module `radar-client` without dependencies, with a sample in the docs.
4. Small floating window, if the user allows it, for launchers without widgets.
Panel, widget and window show **the car from above** at first; a setting changes them to camera pictures. Always dark. It is the road as seen from behind and above the own car, which is white; all others are grey bodies of four sizes, and persons and animals are round signs above their place. A halo of four parts on the road around the own car is blue at a side that was just looked at and fades with the age of the answer; amber and red mean an alert at that side and nothing else. The words stand beside the road, or below it where there is no room. A side is watched only while its picture is live **and** Radar looks at it often enough. Any other side is
hatched and says "Front: not watched"; the reason stands only in the list of the cameras. The other sides stay as they are. Each found thing is one body or sign; an alert colours it, and swells the halo towards it. People, animals and two-wheelers are never hidden behind something else. Nothing blinks.
Only in the car whose cameras were measured, which the owner says under **Settings**, **Lanes and places in metres** (the same 360 app is in many cars, and nothing tells them apart), and with the four views of that recorder picture, the drawing shows the road in metres: one figure for each thing in its lane, whichever cameras see it, near things true to scale and the farthest pressed together, real sizes.
What is not in the own lane is calmer. A rough place has a pale patch, an unclear lane a wide one. A vehicle shows its front only while the own car stands, when it that was surely seen coming towards us, and only when the side of the road is known: from the launcher, which knows the country, or from **Settings**. A thing without a place in metres is still drawn at its side. In any other car everything is drawn like that.
The places are rough, never distances, and nothing in the drawing may suggest that a side is clear. While Radar runs, one fixed sentence says that it can miss things.
A button says what a tap does; a switch shows whether it is on. Stop stands apart from the other tools.
Radar runs in a visible foreground service only after the user starts it (or chose "start with the car"), with a Stop button. When its process is ended while it runs, it comes back by itself within seconds, also under another app, but not again and again; stopped by the user it stays stopped.
It says "starting" until each side has had its first answer. When there has been no picture at all for 3 s, or no side has had an answer in time for 5 s, there is one clear sign that no side is watched, and one short sound for each outage; not at a normal start, and not when the player goes to sleep. A detector that has worked and then stopped is started again by itself, a few times, after pauses that grow. All ways share one engine; the cameras are never opened twice.

## Modules
`radar-core` (Android library: engine, features, sources), `radar-host` (Android library: pages, service, panel, widget, floating window), `radar-app` (application `com.hadesvault.radar`), `radar-client` (Android library for launchers). So a launcher can bundle it or use the separate app.

## Model
Behind the `Detector` interface. Weights live in `models/` in this repository with a model card (what it was trained on, classes, test results including misses, limits, licence) and a SHA-256 checked at load time.
Now: the published YOLOX-Nano for the 80 COCO classes, run with ONNX Runtime, experimental. Two rounds of training a model of our own gave more riders and vehicles, but also more wrong marks, so the published one stays. Without a model that can be used the app says so for the model features, and the plain ones work.
With four views the situation decides which one is looked at most: the rear while reversing, the front from about 20 km/h on, and all sides nearly alike when it is slower or the speed is not known. With the known recorder and its four views none is ever left out. With other sources a slow player looks at some views only now and then; they count as not watched and say that the player is too slow for all pictures. In a standing car a view in which nothing changes is looked at only every 2 to 3 seconds. Radar uses at most a quarter of the processor. The views of the player's recorder are made straight first. The fastest way to run the network is measured once on the player, without the user.
Each found object has one mark: a body or a sign in the car from above, a box and its name on the large live picture, a box and the symbol of its kind on small camera pictures. The symbol of an alert stands beside its words only when its thing has no mark in a picture. Between two looks the box moves with the picture; without a new sight it vanishes after a short time. If the library ends the app twice with one way, that way is given up; when it was the safest one, detection stays off until the user tries again. Detection gets slower before the live picture does; when the answers for a camera usually come too late to be of use (more than 2 seconds apart, up to 4.8 for a camera that has few looks in the present situation), or none has come for 1.5 seconds longer than an answer is of use, that side counts as not watched. Then only the thing of an alert that is still told is drawn there, in the place of the words.
`training/`: scripts to import recorded pictures, blur faces and number plates when it is asked for, pre-label, split by session, train, test (misses per class, view, light) and export; plus a guide. Planned: YOLOX-Nano fine-tuned. No AGPL code or non-commercial datasets.
Private pictures are never put in the repository, only the weights and results.

## Quality
Same rules for memory, drawing, threads, untrusted input, permissions, FLAG_SECURE, crash report without private data. Unit tests for every feature rule with made-up tracks and synthetic pictures. English texts in resources, ready for translation. Large touch targets, day and night, 800x480 to 1920x1080, portrait too.
