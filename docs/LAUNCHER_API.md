# NexusRadar in a launcher

A launcher can show the live panel of the separately installed app **NexusRadar**: the car from above with what its cameras see, or the camera pictures with boxes, and the alerts, drawn by Radar into a
surface of the launcher. The launcher needs no camera permission, and the cameras are opened only once, by Radar.

Launchers that only support Android widgets need nothing of this: the user adds the widget "Radar status".

## Rules

- Radar is an aid. Never write "clear", "safe" or "free" because there is no alert. `LEVEL_NONE` means only "nothing to report".
- Never show an old picture as a live one. The helper class takes care of this.
- The user starts Radar in Radar, in its widget or in its notification. A panel can stop it. It can start it only if the owner has switched on "Start with the car" in Radar.
- Do not put anything over the panel that hides the alert, and do not open the approval question without a tap by the user.
- A picture without boxes looks like "nothing there". Radar writes on it when detection is starting, off or stopped; do not cover that, and use `onDetection` for texts of your own.
- The view of a camera inside the car is never shown in panel, widget or floating window.

## With the helper class

Add the module `radar-client` (AAR, no dependencies, no permissions, from Android 8.0). Its manifest makes Radar visible to your app on Android 11 and later.

```java
public final class HomeActivity extends Activity implements RadarPanel.Listener {
    private static final int ASK = 1;
    private RadarPanel radar;
    private TextView text;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        SurfaceView picture = new SurfaceView(this);
        text = new TextView(this);
        FrameLayout panel = new FrameLayout(this); // Hide this frame, not the SurfaceView, to hide the panel.
        panel.addView(text);
        panel.addView(picture);
        setContentView(panel);
        radar = new RadarPanel(this, picture, this);
        panel.setOnClickListener(v -> onTap());
    }

    @Override protected void onStart() { super.onStart(); radar.start(); }
    @Override protected void onStop() { radar.stop(); super.onStop(); }

    private int state = RadarPanel.STATE_CONNECTING;

    @Override
    public void onState(int state) {
        this.state = state;
        switch (state) {
            case RadarContract.STATE_NOT_APPROVED: text.setText("Tap to allow the Radar picture"); break;
            case RadarContract.STATE_STOPPED: text.setText("Radar is stopped. Tap to open it"); break;
            case RadarPanel.STATE_NOT_INSTALLED: text.setText("NexusRadar is not installed"); break;
            default: text.setText("No live picture"); break; // Seen only while the picture is hidden.
        }
    }

    @Override
    public void onAlert(int level, String alert) {
        // Radar has drawn it already. Use it for a sign elsewhere on your screen; take that away with LEVEL_NONE.
    }

    private void onTap() {
        if (state == RadarContract.STATE_NOT_APPROVED) {
            startActivityForResult(RadarPanel.approveIntent(), ASK);
        } else {
            Intent open = RadarPanel.radarIntent(this);
            if (open != null) startActivity(open);
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code == ASK && result == RESULT_OK) radar.approved();
    }
}
```

`startActivityForResult` can throw `ActivityNotFoundException` when Radar was removed in the meantime; catch it in a real launcher.
The helper binds, connects again, waits longer after each refusal, makes big surfaces smaller, and hides the picture when Radar ends, hangs or closes the panel.
It marks the surface as secure, so the picture is black in screenshots.

## Approval

`ACTION_APPROVE` must be opened with `startActivityForResult`; otherwise Radar cannot know who asks, and refuses. Radar shows the user your app's name and package.
`RESULT_OK` means approved, also when it was approved before. The approval is for **package name and signing certificate**. After a change of the signing key the user is asked again.
An app that shares its Android user ID with another approved app is refused. The user can take the approval back in Radar at any time; the panel then gets `STATE_NOT_APPROVED`.

An approved app receives real camera pictures. Radar says so in the question, and has no control over what the app does with them.
If the user reads a 360 picture from the screen, Radar checks a fixed place of it before each picture. Something that covers only the chosen part can still be in the pictures.

## The interface itself

For launchers that do not use the helper. Copy the two AIDL files and `RadarContract` from `radar-client`, unchanged and in the same package.
Bind with `ACTION_PANEL` and `setPackage(RadarContract.PACKAGE)`, and add `<queries><package android:name="com.hadesvault.radar" /></queries>` to your manifest.
Do not make Radar more important than its own service does: bind with `BIND_AUTO_CREATE | BIND_WAIVE_PRIORITY` up to Android 9, and with `BIND_AUTO_CREATE | BIND_NOT_FOREGROUND | BIND_NOT_PERCEPTIBLE`
from Android 10 on. Otherwise Android may refuse a camera to the app with the reversing view while your launcher shows the panel. This comes from how Android works and has not been tested on a player.

| Call | Waits | Meaning |
|---|---|---|
| `version()` | yes | version of the installed Radar; the only call without approval |
| `open(surface, width, height, events)` | no | draws into this surface; a second call replaces the first surface |
| `resize(width, height)` | no | new size of the same surface |
| `close()` | yes, 0.4 s at most | Radar has stopped drawing; call it in `surfaceDestroyed` |
| `stopRadar()` | no | stops Radar with its notification |
| `startRadar()` | yes, short | since version 3; false: the owner has not allowed it, or no camera is set up. Open Radar itself then |
| `startNow()`, `night(on)`, `ownCamera(id)` | yes, short / no / no | since version 4, only for a launcher that has Radar built in; for others `startNow()` gives false. `night(on)` changes nothing on the pages any more: they are always dark, in the theme of the launcher, see `RadarPages.intent()` |
| `watch(events)`, `unwatch(events)`, `sound(on)` | no | since version 5, only for a launcher that has Radar built in; for others nothing happens. Warnings with their side and the sound switch, without a picture. `PanelWatch` uses them |
| `theme(name)` | no | since version 6, only for a launcher that has Radar built in: `GRAPHITE`, `DUSK` or `TEAL`, for the drawing and the pages of Radar. `RadarPanel.theme()` tells it again after each connection |
| `closeMine(events)` | yes, 0.4 s at most | since version 4; as `close()`, but nothing happens to a newer panel of your app. `RadarPanel` uses it |

| State | What to do |
|---|---|
| `STATE_NOT_APPROVED` | hide the surface; after a tap ask for the approval, then `open` again |
| `STATE_STOPPED` | after a tap call `startRadar()`; if it says false, open Radar |
| `STATE_LIVE` | at least one camera gives a live picture, and it or the car from above is drawn |
| `STATE_NO_PICTURE` | Radar runs and draws the reason |
| `STATE_CLOSED` | hide the surface; `open` again after a pause that grows, 1 to 30 s |

`onAlert(level, text)` comes when the alert changes. `onDetection(detection)` comes since version 2, when it changes and while there is a live picture: `DETECTION_NOT_AVAILABLE`, `DETECTION_STARTING`,
`DETECTION_RUNNING` or `DETECTION_STOPPED`. The worst of the shown pictures counts. Detection that is too slow for the number of cameras counts as stopped. Radar has a general model that misses things,
so `DETECTION_RUNNING` does not mean that everything is found.
`onSetUp(setUp)` comes since version 4, before the first state and after a change: with `SET_UP_NEEDED` no camera is chosen in Radar yet, so open Radar instead of calling `startRadar()`. With `SET_UP_NOTICE` everything is
chosen, but the user has not yet read what Radar cannot do: open Radar, it shows that first and does not start before. An older helper library takes it for `SET_UP_DONE`.

`onWarning(side, level, text)` and `onSound(on)` come since version 5, only after `watch()`. A warning is repeated each second while it stands; end it when nothing comes for 3 seconds.
`onWatched(front, rear, left, right)` comes since version 6, only after `watch()`: for each side `WATCH_UNKNOWN`, `WATCH_STARTING`, `WATCH_PARTLY`, `WATCH_YES` or `WATCH_NOT`, the same as in Radar's own picture.
It comes at once, after each change and each second while Radar runs. Nothing is known any more when nothing comes for 3 seconds or the connection is lost. An older Radar never sends it. `WATCH_YES` never means that nothing is there.

What you must handle:
- While Radar runs, `onState` comes about every second. If nothing comes for 3 seconds, or the connection is lost, **hide the surface and drop the alert**: the last picture stays on it.
- The connection ends whenever Radar ends or is updated. After `onServiceDisconnected` and `onBindingDied` unbind, and bind again after a pause that grows: if you stay bound, Android starts an ended Radar again at once, each time. `RadarPanel` does this and says `STATE_ENDED`. After a new connection call `open` again.
- Callbacks come on Binder threads. Calls with a wait may block, so do not make them on the main thread without a limit.
- `close()` that ran into its limit: Radar ends drawing as soon as your surface lets go. Until then `open` gives `STATE_CLOSED`.

Limits: sides from 64 to 2048 pixels and at most 1920 x 1200 pixels together; about 800 x 480 is enough, because the pictures are not bigger. One panel for each app, three in all,
at most 25 pictures a second of the car from above while something moves on it, and 10 with camera pictures; fewer on a slow player. The owner chooses in Radar between the car from above, which always shows all outside views, and camera pictures. As pictures Radar shows up to four views, as many as get at least 160 pixels of width, the most important ones first; below about 320 x 240 that is one or two. The format must allow drawing with `Surface.lockCanvas`.

## Starting Radar

`RadarPanel.startRadar(answer)` asks Radar to start. Radar does it only when its owner has switched on **Start with the car** in Radar, which also asks for the test of the reversing
camera. Call it after a tap, or once after each start of the player; never again and again, and never after the user has stopped Radar. Android may end your launcher and start it again,
so save `Settings.Global.BOOT_COUNT` with that one call. Radar cannot know whether you call after a tap. Its cameras stay closed while another app
uses one. From Android 11 on Radar shows a notification to tap instead, and the answer is true as well. The state then changes with `onState`.

```java
radar.startRadar(started -> {
    if (!started && tapped) startActivity(RadarPanel.radarIntent(this)); // Can be null, see above.
});
```

**Versions:** methods and numbers are only added, never changed. Before you use a method that is newer than version 1, compare `version()`.

**Is it the real Radar?** Any app can take a package name on a player where Radar is not installed. If this matters to you, compare the signing certificate of the installed package
with the one published for the releases.

## Delivered together with a launcher

Radar can be put on the player as a second APK next to the launcher; nothing changes in the interface, and the user is asked in the same way. A launcher may also contain `radar-core`
itself. Then it has its own engine, service, permissions and settings, and must not run at the same time as the separate app, because a camera serves only one of them.

## Widget and floating window

- The widget shows the state, the last alert of this run with its symbol, Start or Stop and, from a height of 150 dp, a small picture every two seconds with its time. The home screen app receives this picture.
  If Android ends Radar suddenly, the widget goes back to "stopped" after about 1.5 to 3 minutes, on newer Android versions later. Trust the time on the picture.
- The floating window is for launchers without widgets. It needs Android's permission to draw over other apps. It goes away while Radar's own screen is open, while the driver has chosen
  "Reversing" and while another app uses a camera that was free when Radar started, so that it does not cover a factory reversing view that works this way. Radar cannot notice a reversing view that the player shows without using an Android camera.
  It never stands on a part of the screen that Radar reads.
- "Start with the car" starts Radar directly up to Android 10. Its cameras then stay closed for as long as another app uses one, unless the user taps "Try again". From Android 11 on Android wants a tap, so Radar shows a notification. Players that only sleep instead of starting may not
  send the event at all; how they treat a running Radar has not been tested.
