package app.itsmesamey.myclock

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClockStoreSnapshotTest {
    @Test fun anotherStoreInvalidatesOnlyChangedRows() {
        val app = RuntimeEnvironment.getApplication()
        val reader = ClockStore(app)
        val writer = ClockStore(app)
        val timers = reader.timers
        val alarm = Alarm(enabled = false)
        writer.save(alarm)
        val saved = reader.alarms
        assertTrue(alarm in saved)
        assertSame(saved, reader.alarms)
        assertSame(timers, reader.timers)
        writer.delete(alarm.id)
        assertFalse(alarm in reader.alarms)
        assertTrue(alarm in saved)
    }
}
