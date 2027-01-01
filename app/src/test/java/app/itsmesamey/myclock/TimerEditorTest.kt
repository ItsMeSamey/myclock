package app.itsmesamey.myclock

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerEditorTest {
    private val ready = Countdown(duration = 60_000, label = "Tea")
    private val running = ready.runFor(60_000, 1_000, 100_000)

    @Test fun readyAndFinishedTimersGetANewDuration() {
        for (timer in listOf(ready, ready.copy(left = 0))) {
            assertEquals(ready.copy(label = "Pasta", duration = 90_000, left = 90_000),
                timer.edited(90_000, "Pasta", 2_000, 101_000))
        }
    }

    @Test fun pausedTimerStaysPausedAndKeepsResetDuration() {
        val paused = ready.copy(left = 20_000)
        assertEquals(paused.copy(left = 45_000), paused.edited(45_000, "Tea", 2_000, 101_000))
    }

    @Test fun runningTimerCountsFromSaveAndKeepsResetDuration() {
        val edited = running.edited(30_000, "Egg", 9_000, 108_000)
        assertEquals(ready.copy(label = "Egg", left = 30_000, end = 39_000, wallEnd = 138_000), edited)
        assertEquals(29_000L, edited.remaining(10_000))
    }

    @Test fun renamingDoesNotResetTheDeadline() {
        assertEquals(running.copy(label = "Soup"), running.edited(null, "Soup", 9_000, 108_000))
    }
}
