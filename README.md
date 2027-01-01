# MyClock

Android 9+ clock using [SmallThingz/ui](https://github.com/SmallThingz/ui). The pinned submodule supplies screen controls, navigation, typography, palettes, selectors, duration wheel, sliders, switches and buttons. Home widgets use Android RemoteViews and the library palette.

| Screen | Features |
| --- | --- |
| Alarms | Inline editing, swipe to invert days, long-press selection and ten-second delete undo, one-time skip and undo, sound, vibration, directional snooze choices, missed alerts and lock screen controls |
| World clock | Local time over the offline globe, home pin, drag to rotate, tap pins, trace routes and swipe between city groups |
| Timers | Create multiple named timers without starting them, inline time and name editing, automatic saving, pause, resume, reset and long-press selection |
| Stopwatch | Live dial, lap history, fastest and slowest splits, pause and reset |
| Widgets | Next alarm and world clocks |

## MyCal

Install [MyCal](https://github.com/ItsMeSamey/mycal) signed with the same certificate. Alarms shows up to three ongoing or upcoming events and their reminder offsets. Tap one to open it. MyCal sends reminders. Clock has no calendar write access or external account.

The globe uses public-domain Natural Earth land and IANA zone coordinates. See [credits](app/src/main/assets/map-credit.txt). Fixed offsets have no pin. Daylight shading is approximate.

Solar position follows the UTC date and time using the USNO approximation. The apparent axial tilt follows the projected ecliptic pole at the viewing longitude and latitude. Android 13 and later shade the globe at display resolution with a cached land mask. The CPU fallback uses the same resolution during and after movement. AtlasTest rasterizes the coastline data offline into app/build/earth.z. Copy that file into app/src/main/assets after updating land.geojson.

## Build

Use JDK 21, Android SDK Platform 37, Build Tools 37.0.0 and Python 3 for the upstream SmallThingz UI asset verification step only.

```sh
git clone --recurse-submodules https://github.com/ItsMeSamey/myclock.git
cd myclock
./gradlew :app:assembleDebug :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

Find APKs in `app/build/outputs/apk/`. The release build uses R8. Robolectric renders light, dark and compact previews in `app/build/screens/` when RenderTest runs.

## Alarm behavior

- Tap Snooze for 15 minutes or swipe from its center. Up selects 45, right 30, left 10 and down 5. Release to confirm or drag back to cancel. Tap any number directly. Notification snooze uses 15 minutes. Alarm vibration is a global switch in Settings.

- Tap the time or arrow to expand an alarm. Tap a day to toggle it. Swipe to flip each day crossed once, even when you double back. Clear all days for a one-time alarm. Spin the hour and minute wheels. Changes apply immediately. Editing an off alarm keeps it off. Tap the trash icon to remove an alarm.
- Launchers supporting the Launcher3 clock metadata can move the icon hands. Other launchers display the static mark.
- Alarms fade from silent to the system alarm volume over 60 seconds, then ring for nine more minutes. Timers sound immediately. If both ring together, the wake alarm takes priority. The timer keeps its own deadline. If Android blocks the foreground service, the backup notification uses its channel sound without the fade.
- Colors use the SmallThingz Material 3 scheme with dynamic colors on Android 12 and later.
- Open the gear on Alarms to check notifications, exact scheduling, volume and lock screen permissions. Use the 15-second test with the screen locked. Android may delay alarms if exact scheduling is disabled.
- The app schedules the earliest deadline with AlarmManager. It keeps alarm and timer records in device-protected storage so alarms can ring before unlock.
- Repeats follow local time. A skipped hour moves forward by the gap. A repeated hour rings once. An alarm less than ten minutes late can still ring. Alerts stop after ten minutes.
- Timers and the stopwatch use elapsed time. After a reboot they recover from saved wall time.
- Android cancels alarms on force-stop. Reopen the app to restore them.

## Device checks

Before relying on a build, set an alarm two minutes ahead, lock the phone, snooze, then dismiss from the notification. Repeat across a reboot before unlocking. Check simultaneous timers, Do Not Disturb, a time zone change, both widgets and denied permissions.

Release builds use `~/.gradle/release.env` and `RELEASE_STORE_FILE` (default `~/.gradle/release.key`). Without the environment file, release APKs are unsigned.
