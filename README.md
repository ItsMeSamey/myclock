# MyClock

Android 9+ clock built with [SmallThingz/ui](https://github.com/SmallThingz/ui). The pinned submodule supplies ScreenControls, typography, palettes, dropdowns, segmented controls, switches, rows and buttons. Home widgets use Android RemoteViews with the library palette.

| Screen | Features |
| --- | --- |
| Alarms | One-time, weekdays, daily or selected days. Label, sound, vibration, next alarm, 10-minute snooze and lock screen controls. |
| Clocks | Local time, searchable time zones, day differences and offsets. |
| Timers | Multiple named countdowns, presets, pause, resume and reset. |
| Stopwatch | Laps, splits, pause and share. |
| Widgets | Next alarm and world clocks. |

## Build

Use JDK 21, Android SDK Platform 37, Build Tools 37.0.0 and Python 3.

```sh
git clone --recurse-submodules https://github.com/ItsMeSamey/myclock.git
cd myclock
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The debug APK is in `app/build/outputs/apk/debug/`.

## Alarm behavior

- Allow notifications, exact alarms and full-screen alerts when prompted. Check alarm volume and Do Not Disturb. Android can delay alarms if exact scheduling is disabled.
- The app schedules the earliest deadline with AlarmManager and restores schedules after reboot. It keeps alarm and timer records in device-protected storage so alarms can ring before unlock.
- Weekly alarms follow local time. A skipped hour moves forward by the gap. A repeated hour rings once. A missed alarm less than ten minutes late can still ring. Alerts stop after ten minutes.
- Timers and the stopwatch use elapsed time. After a reboot they recover from saved wall time.
- Android cancels alarms on force-stop. Reopen the app to restore them.

## Device checks

Before relying on a build, test with the phone locked. Set an alarm two minutes ahead, snooze it, then dismiss it from the notification. Repeat across a reboot before unlocking. Check simultaneous timers, a time zone change, both widgets and denied permissions.
