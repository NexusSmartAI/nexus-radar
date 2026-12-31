# Privacy

NexusRadar works only on the device. By Hades Vault - Sri Lanka.

- **No internet.** The app does not have Android's internet permission, so it cannot send anything.
- **Detection** runs on the device with ONNX Runtime, a library from Microsoft. By default that library reports its use to its maker. Radar takes out its internet
  permissions and its start part, and switches the reports off before the library is loaded. The build stops if one of them comes back.
- **Pictures** of the cameras, or of the part of the screen you chose, are read only while Radar runs or while you set up a camera. They stay in memory
  for a moment and are not recorded or saved. Screens of Radar with pictures cannot be captured in screenshots.
- **Recorder.** On players with their own 360 app, and where you choose it, Radar reads the newest video that the player's recorder writes to its USB stick, memory card or the storage of the player, only while Radar runs or you change its set-up. For this it
  needs Android's permission to read files (videos from Android 13 on), or one folder that you choose yourself in Android's page. With a 360 app it looks only for the names of recorder videos in the folder `DCIM/Camera`, or in the folder that you have chosen.
  While you set up another recorder, and later while Radar uses it, it goes through the names in all folders that it may read, at most four deep, and opens only videos that are growing or have just been written, to find the one of the recorder. The names are not kept, only the pattern of the chosen one. It never writes, copies, renames or deletes anything there, and keeps no picture.
- **Other apps.** When you allow the cameras, Radar looks once in each run through the names of the apps that came with the player, to find a 360 app. The names are not kept and not shown.
- **Screen.** For a part of the screen Android hands over the whole screen and asks you each time. Radar reads only the chosen part and the small
  fixed place that you mark; during the set-up it shows you the whole screen, so that you can choose. That is never shown outside of the set-up.
- **Other things on that part of the screen.** Before each picture Radar checks whether the fixed place still looks like the 360 picture, and shows nothing if it does
  not. For this a coarse grey pattern of that place (12 x 8 points) is saved in the settings. The check is not perfect: a message or window that covers only the
  chosen part, and not the fixed place, can be seen in Radar, in the widget and in apps that you have allowed.
- **Location** is used only for the speed and the direction of travel (to know the bends of the road), only while Radar runs, and only if you allow it. No place is kept or sent.
- **Turn signal.** If the player tells apps about it, Radar reads while it runs whether the signal is on. It does not know the side, and it keeps nothing about it.
- **Other apps** get the live pictures of the outside views and the alerts only if you allow it for each app. What such an app does with them is not under
  Radar's control. You can take this back in Radar under Settings, "Apps that may show the pictures".
- **Widget.** If you add the Radar widget in a larger size, your home screen app receives a small picture of an outside camera every two seconds while
  Radar runs. A camera inside the car is never shown in widget, panel or floating window.
- **Settings** stay in the private storage of the app and are excluded from Android's backup.
- **Detection mark.** While the detection library opens the model and looks at its first pictures, a small file with a number notes that it is working. It holds nothing else.
- **Alerts** on the "Alerts" screen are kept in memory only.
- **Numbers about the speed.** While Radar runs it writes one line a minute into its private storage: pictures per second, their age, time of the detection, processor time, memory and
  events such as "stick out". No picture, place or found object. At most 1 MB; the oldest lines go first.
- **Notes about unsure things.** Off in NexusRadar. An app that has Radar built in can switch them on and off; it must say so. Then one line is written into the private storage when a thing got only a plain word, changed its
  name or vanished nearby: time, view, name, place in the picture and a rough band of the speed. No picture and no place on the map. At most 1 MB.
- **Fault report.** The app keeps error traces without their messages in its private storage. The report also holds the app and Android version, the
  device type and the camera types. You can read all of it in the app. It leaves the app only if you save it.

Removing the app removes its data, except for reports that you saved elsewhere.
