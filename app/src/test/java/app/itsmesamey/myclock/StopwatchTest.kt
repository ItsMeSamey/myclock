package app.itsmesamey.myclock

import org.junit.Assert.assertEquals
import org.junit.Test

class StopwatchTest {
    @Test fun splitsExcludePausedTime() {
        val paused = Stopwatch().toggle(100).lap(1250).toggle(2000)
        assertEquals(1900L, paused.elapsed(6000))
        assertEquals(paused, paused.lap(6000))
        val done = paused.toggle(6500).lap(7300).toggle(8000)
        assertEquals(1150L, done.split(0))
        assertEquals(1550L, done.split(1))
    }

    @Test fun rebootPreservesLastSavedLap() {
        val watch = Stopwatch().toggle(100).lap(1100)
        assertEquals(2200L, watch.reboot(50, 2000).elapsed(250))
        assertEquals(1000L, watch.reboot(50, -500).elapsed(50))
    }

    @Test fun timeDoesNotWrapAtMidnight() {
        assertEquals("00:00.00", watchTime(0))
        assertEquals("59:59.99", watchTime(3599999))
        assertEquals("01:00:00.00", watchTime(3600000))
        assertEquals("100:00:00.00", watchTime(360000000))
    }
}
