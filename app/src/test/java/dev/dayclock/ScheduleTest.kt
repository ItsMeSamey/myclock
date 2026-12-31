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
}
