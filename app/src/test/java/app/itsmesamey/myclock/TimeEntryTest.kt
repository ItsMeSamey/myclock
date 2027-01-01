package app.itsmesamey.myclock

import android.provider.Settings
import android.view.View
import smallthingz.ui.components.NativeDurationWheelView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
class TimeEntryTest {
    @Test fun wheelEditsScheduleOneAlarmWithoutActionRow() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            Settings.System.putString(a.contentResolver, Settings.System.TIME_12_24, "24")
            a.editAlarm()
            val editor = a.expandedCard!!
            for (tag in listOf("Save","Cancel")) assertNull(editor.findViewWithTag<View>(tag))
            fun select(tag: String, seconds: Int) {
                val wheel = editor.findViewWithTag<NativeDurationWheelView>(tag)
                assertFalse(wheel.onCheckIsTextEditor())
                wheel.onDurationChanged!!(seconds)
            }
            select("Hour", 23 * 3600)
            select("Minute", 59 * 60)
            val alarm = a.store.alarms.single()
            assertEquals(23, alarm.hour)
            assertEquals(59, alarm.minute)
            assertTrue(alarm.enabled)
            assertTrue(alarm.next > System.currentTimeMillis())
            a.back()
            assertEquals(alarm, a.store.alarms.single())
        }
    }

    @Test fun editingDisabledAlarmDoesNotTurnItOn() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            a.store.save(Alarm(enabled=false))
            a.editAlarm(a.store.alarms.single())
            val wheel = a.expandedCard!!.findViewWithTag<NativeDurationWheelView>("Minute")
            wheel.onDurationChanged!!(30 * 60)
            a.back()
            val updated = a.store.alarms.single()
            assertEquals(30,updated.minute)
            assertFalse(updated.enabled)
            assertEquals(0L,updated.next)
        }
    }
}
