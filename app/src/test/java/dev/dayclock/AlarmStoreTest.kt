package dev.dayclock

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlarmStoreTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var now = LocalDate.of(2026, 3, 2).atTime(6, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun openStore() = ClockStore(app) { now }

    @Test fun skipPersistsAndEditingScheduleResetsSkip() {
        val alarm = Alarm(days = 127)
        val store = openStore()
        store.save(alarm)
        val first = store.alarms.single().next
        store.skip(alarm.id)
        openStore().reconcile()
        assertEquals("2026-03-02", openStore().alarms.single().skipDate)
        openStore().undoSkip(alarm.id)
        assertEquals(first, store.alarms.single().next)
        store.skip(alarm.id)
        store.save(alarm.copy(minute = 15))
        assertEquals("", store.alarms.single().skipDate)
        assertEquals(first + 900000, store.alarms.single().next)
    }

    @Test fun previousDismissCannotClearNewAlert() {
        val alarm = Alarm(snoozeMinutes = 3)
        val store = openStore()
        store.save(alarm)
        now += 60000
        store.fire()
        val old = Intent(DISMISS, Uri.parse("clock://alert/$now/${alarm.id}")).putExtra("at", now)
        store.snooze(alarm.id)
        assertEquals(now + 180000, openStore().alarms.single().next)
        now += 180000
        openStore().fire()
        ClockReceiver().onReceive(app, old)
        assertEquals(listOf(alarm.id), store.ringing)
    }

    @Test fun missedAlarmPostsOnceAndDisablesOneShot() {
        val alarm = Alarm()
        val store = openStore()
        store.save(alarm)
        now += 60000 + RING_LIMIT
        store.fire()
        store.fire()
        assertFalse(store.alarms.single().enabled)
        assertTrue(store.ringing.isEmpty())
        val manager = app.getSystemService(NotificationManager::class.java)!!
        assertEquals(1, manager.activeNotifications.count { it.tag == alarm.id })
    }

    @Test fun rebootUsesWallTimeThenSnoozeTracksElapsedTime() {
        val alarm = Alarm(snoozeMinutes = 5)
        val store = openStore()
        store.save(alarm)
        now += 60000
        store.fire()
        store.snooze(alarm.id)
        val deadline = now + 300000
        now += 60000
        android.provider.Settings.Global.putInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 100)
        val fresh = openStore()
        fresh.reconcile()
        assertEquals(deadline, fresh.alarms.single().next)
        now += 3600000
        fresh.reconcile(timeChanged = true)
        assertEquals(deadline + 3600000, fresh.alarms.single().next)
    }
}
