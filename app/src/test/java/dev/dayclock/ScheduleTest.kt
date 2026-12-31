package dev.dayclock

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ScheduleTest {
    private val utc = ZoneId.of("UTC")
    private val ny = ZoneId.of("America/New_York")
    private fun at(time: String) = Instant.parse(time).toEpochMilli()

    @Test fun onceRollsForwardAndDisablesAfterRinging() {
        val alarm = Alarm().scheduled(at("2026-03-02T07:00:00Z"), utc)
        assertEquals(at("2026-03-03T07:00:00Z"), alarm.next)
        assertFalse(alarm.fired(alarm.next, utc).enabled)
    }

    @Test fun weeklyWrapsToSameWeekday() {
        val monday = at("2026-03-02T07:00:00Z")
        assertEquals(at("2026-03-09T07:00:00Z"), Alarm(days = 1).fired(monday, utc).next)
        assertEquals(at("2026-03-08T07:00:00Z"), Alarm(days = 65).fired(monday, utc).next)
    }

    @Test fun springGapAdvancesOneHour() {
        val alarm = Alarm(hour = 2, minute = 30).scheduled(at("2026-03-08T05:00:00Z"), ny)
        assertEquals(at("2026-03-08T07:30:00Z"), alarm.next)
    }

    @Test fun fallOverlapRingsOnlyOnce() {
        val alarm = Alarm(hour = 1, minute = 30, days = 127).scheduled(at("2026-11-01T04:00:00Z"), ny)
        assertEquals(at("2026-11-01T05:30:00Z"), alarm.next)
        assertEquals(at("2026-11-02T06:30:00Z"), alarm.fired(alarm.next, ny).next)
    }

    @Test fun rebootIncludesTimePoweredOff() {
        val timer = Countdown(duration = 60000).runFor(60000, 1000, 200000)
        assertEquals(30000L, timer.restored(true, 5000, 230000).remaining(5000))
        assertEquals(0L, timer.restored(true, 5000, 270000).remaining(5000))
    }

    @Test fun changingClockPreservesElapsedDuration() {
        val timer = Countdown(duration = 60000).runFor(60000, 1000, 200000)
        val restored = timer.restored(false, 11000, 900000)
        assertEquals(50000L, restored.remaining(11000))
        assertEquals(950000L, restored.wallEnd)
    }

    @Test fun newAlarmCanUseSecondFold() {
        val alarm = Alarm(hour = 1, minute = 30).scheduled(at("2026-11-01T05:45:00Z"), ny)
        assertEquals(at("2026-11-01T06:30:00Z"), alarm.next)
    }

    @Test fun skipOneWeekAndUndoInAnotherZone() {
        val now = at("2026-03-02T13:00:00Z")
        val skipped = Alarm(days = 1).scheduled(now, utc).skipping(now, utc)
        assertEquals("2026-03-09", skipped.skipDate)
        assertEquals(at("2026-03-16T07:00:00Z"), skipped.next)
        assertEquals(at("2026-03-16T11:00:00Z"), skipped.scheduled(now, ny).next)
        assertEquals(at("2026-03-09T11:00:00Z"), skipped.copy(skipDate = "").scheduled(now, ny).next)
        assertEquals("", skipped.scheduled(at("2026-03-09T12:00:00Z"), ny).skipDate)
    }

    @Test fun onlyActiveRepeatingAlarmsCanSkip() {
        val now = at("2026-03-02T06:00:00Z")
        val once = Alarm().scheduled(now, utc)
        assertEquals(once, once.skipping(now, utc))
        val disabled = Alarm(days = 31, enabled = false)
        assertEquals(disabled, disabled.skipping(now, utc))
        val snoozed = Alarm(days = 31).snooze(now, 100)
        assertEquals(snoozed, snoozed.skipping(now, utc))
    }

    @Test fun downtimeDoesNotLoseTodayOrRingStaleAlarm() {
        val alarm = Alarm(days = 127).scheduled(at("2026-03-02T06:00:00Z"), utc)
        val now = at("2026-03-05T06:00:00Z")
        val today = at("2026-03-05T07:00:00Z")
        assertNull(alarm.due(now, utc))
        assertEquals(today, alarm.fired(now, utc).next)
        assertEquals(today, alarm.due(today + 2000, utc))
        assertNull(alarm.due(today + RING_LIMIT, utc))
    }

    @Test fun snoozeOverMidnightPreservesNextOccurrence() {
        val now = at("2026-03-02T23:59:00Z")
        val alarm = Alarm(hour = 23, minute = 59, days = 127, snoozeMinutes = 5).fired(now, utc)
        val snoozed = alarm.snooze(now, 2000)
        assertEquals(now + 300000, snoozed.next)
        assertEquals(302000L, snoozed.snoozeEnd)
        assertEquals(alarm.next, snoozed.fired(snoozed.next, utc).next)
    }

    @Test fun extensionSurvivesRebootAndKeepsOriginalDuration() {
        val timer = Countdown(duration = 60000)
        assertEquals(120000L, timer.extended().remaining(0))
        val running = timer.runFor(60000, 1000, 200000).extended()
        assertEquals(90000L, running.restored(true, 5000, 230000).remaining(5000))
        assertEquals(60000L, running.duration)
    }
}
