# MyClock

Android 9+ clock using [SmallThingz/ui](https://github.com/SmallThingz/ui). The pinned submodule supplies screen controls, navigation, typography, palettes, selectors, duration wheel, sliders, switches and buttons. Home widgets use Android RemoteViews and the library palette.

| Screen | Features |
| --- | --- |
| Alarms | Inline editing, swipe to invert days, ten-second delete undo, one-time skip and undo, sound, vibration, snooze from 1 to 60 minutes, missed alerts and lock screen controls |
| World clock | Tap pins on the offline dotted map, trace routes and compare local times across dates |
| Timers | Duration wheel, presets, multiple named countdowns, pause, resume, add a minute, repeat and reset |
| Stopwatch | Live dial, lap history, fastest and slowest splits, pause and share |
| Widgets | Next alarm and world clocks |

## MyCal

Install [MyCal](https://github.com/ItsMeSamey/mycal) signed with the same certificate. Alarms shows up to three ongoing or upcoming events and their reminder offsets. Tap one to open it. MyCal sends reminders. Clock has no calendar write access or external account.

The map uses public-domain Natural Earth land and IANA zone coordinates. See [credits](app/src/main/assets/map-credit.txt). Fixed offsets have no pin. Daylight shading is approximate.

## Build

Use JDK 21, Android SDK Platform 37, Build Tools 37.0.0 and Python 3.

```sh
git clone --recurse-submodules https://github.com/ItsMeSamey/myclock.git
cd myclock
./gradlew :app:assembleDebug :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

Find APKs in `app/build/outputs/apk/`. The release build uses R8 and needs your signing key for distribution. Robolectric renders light, dark and compact previews in `app/build/screens/` when RenderTest runs.

## Alarm behavior

- Tap the time or arrow to expand an alarm. Tap a day to toggle it. Swipe to flip each day crossed once, even when you double back. Clear all days for a one-time alarm. Save keeps an off alarm off.
- Alarms fade from silent to the system alarm volume over 60 seconds, then ring for nine more minutes. Timers sound immediately. If both ring together, the wake alarm takes priority. The timer keeps its own deadline. If Android blocks the foreground service, the backup notification uses its channel sound without the fade.
- Colors use the SmallThingz Material 3 scheme with dynamic colors on Android 12 and later.
- Open the gear on Alarms to check notifications, exact scheduling, volume and lock screen permissions. Use the 15-second test with the screen locked. Android may delay alarms if exact scheduling is disabled.
- The app schedules the earliest deadline with AlarmManager. It keeps alarm and timer records in device-protected storage so alarms can ring before unlock.
- Repeats follow local time. A skipped hour moves forward by the gap. A repeated hour rings once. An alarm less than ten minutes late can still ring. Alerts stop after ten minutes.
- Timers and the stopwatch use elapsed time. After a reboot they recover from saved wall time.
- Android cancels alarms on force-stop. Reopen the app to restore them.

## Device checks

Before relying on a build, set an alarm two minutes ahead, lock the phone, snooze, then dismiss from the notification. Repeat across a reboot before unlocking. Check simultaneous timers, Do Not Disturb, a time zone change, both widgets and denied permissions.
