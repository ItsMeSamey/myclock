package dev.dayclock

import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ClockTest {
    @Test fun repeatingAlarmSurvivesSnoozeAndDismiss() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        var now = java.time.LocalDate.of(2026,3,2).atTime(6,59).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val store = ClockStore(app) { now }
        val alarm = Alarm(hour = 7, days = 127)
        store.save(alarm)
        now += 60_000
        store.fire()
        assertEquals(listOf(alarm.id), store.ringing)
        val tomorrow = store.alarms.single().next
        store.snooze(alarm.id)
        assertTrue(store.alarms.single().snoozed)
        assertTrue(store.ringing.isEmpty())
        assertEquals(now + 900_000,store.alarms.single().next)
        now += 900_000
        ClockStore(app) { now }.fire()
        assertEquals(listOf(alarm.id), store.ringing)
        store.dismiss(alarm.id)
        assertTrue(store.ringing.isEmpty())
        assertEquals(tomorrow, store.alarms.single().next)
    }

    @Test fun editorRejectsInvalidMinutesAndRestoresDraft() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val a = controller.get()
            a.editAlarm()
            val row = a.expandedCard!!
            val minutes = row.findViewWithTag<android.widget.EditText>("Minute")!!
            minutes.setText("66")
            assertFalse(row.findViewWithTag<android.view.View>("Save")!!.isEnabled)
            minutes.setText("43")
            assertTrue(row.findViewWithTag<android.view.View>("Save")!!.isEnabled)
            (row.findViewWithTag<android.widget.EditText>("Name")!!).setText("Flight")
            controller.recreate()
            assertEquals("Flight",controller.get().editing?.label)
            assertEquals(43,controller.get().editing?.minute)
            assertTrue(controller.get().store.alarms.isEmpty())
        }
    }

    @Test fun opensAllTabsAndAlarmEditor() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            activity.store.save(Alarm())
            activity.editAlarm(activity.store.alarms.single())
            assertNotNull(activity.expandedCard)
            activity.back()
            for (tab in 0..3) {
                controller.newIntent(Intent().putExtra("tab",tab))
                assertTrue(activity.body.childCount > 0)
            }
        }
    }

    @Test fun simultaneousTimersSnoozeAndDismissIndependently() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val store = controller.get().store
            store.start(1000,"Tea")
            store.start(1000,"Coffee")
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            store.fire()
            val ids = store.ringing
            assertEquals(2,ids.size)
            Robolectric.buildActivity(RingActivity::class.java).setup().use { ring ->
                store.snooze(ids[0])
                assertEquals(listOf(ids[1]),store.ringing)
                store.dismiss(ids[1])
                assertTrue(ring.get().isFinishing)
                assertEquals(1,store.timers.count { it.running })
            }
        }
    }
}
