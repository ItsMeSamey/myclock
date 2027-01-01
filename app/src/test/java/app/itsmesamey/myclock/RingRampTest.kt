package app.itsmesamey.myclock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RingRampTest {
    @Test fun volumeKeyRestartsBothRampsWithoutExtendingDeadline() {
        for (timer in listOf(true, false)) {
            val ramp = RingRamp(0, 90000, 0, timer)
            val remaining = ramp.remaining
            ramp.quiet(1000)
            assertEquals(0f, ramp.gain(5999), 0f)
            assertEquals(.5f, ramp.gain(36000), 0f)
            ramp.quiet(36000)
            assertEquals(0f, ramp.gain(41000), 0f)
            assertEquals(1f, ramp.gain(101000), 0f)
            assertEquals(remaining, ramp.remaining)
        }
    }

    @Test fun alarmReachesFullGainAtOneMinuteAndStaysThere() {
        val ramp = RingRamp(1000, 1000, 500, timer = false)
        assertEquals(0f, ramp.gain(500), 0f)
        assertEquals(.5f, ramp.gain(30_500), 0f)
        assertTrue(ramp.gain(60_499) < 1f)
        assertEquals(1f, ramp.gain(60_500), 0f)
        assertEquals(600_000L, ramp.remaining)
        assertEquals(1f, ramp.gain(500 + ramp.remaining - 1), 0f)
    }

    @Test fun restartUsesOriginalDeadlineAndGain() {
        val ramp = RingRamp(10_000, 55_000, 2000, timer = false)
        assertEquals(.75f, ramp.gain(2000), 0f)
        assertEquals(1f, ramp.gain(17_000), 0f)
        assertEquals(555_000L, ramp.remaining)
        assertTrue(ramp.remaining - 15_000 >= 4 * 60_000L)
        assertEquals(1f, RingRamp(0, 300_000, 50, false).gain(50), 0f)
    }

    @Test fun timersAreImmediateAndExpiredAlertsGetNoExtraTime() {
        assertEquals(1f, RingRamp(100, 100, 0, true).gain(0), 0f)
        assertEquals(0L, RingRamp(0, 700_000, 0, false).remaining)
        assertEquals(0f, RingRamp(2000, 1000, 0, false).gain(0), 0f)
    }
}
