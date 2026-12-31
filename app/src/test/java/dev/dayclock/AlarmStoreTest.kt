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

    @Test fun editorKeepsDisabledAlarmOffUntilExplicitToggle() {
        val store = openStore()
        val alarm = Alarm(enabled = false, days = 127)
        store.save(alarm)
        val draft = alarm.copy(enabled = true, minute = 5, label = "Work")
        val preview = store.previewEdit(draft)
        assertFalse(preview.enabled)
        assertEquals(0L, preview.next)
        store.saveEdit(draft)
        assertEquals(preview, store.alarms.single())
        store.save(preview.copy(enabled = true))
        assertEquals(now + 360000, store.alarms.single().next)
    }

    @Test fun editorTracksLiveSkipAndClearsItOnScheduleChange() {
        val store = openStore()
        val draft = Alarm(days = 127)
        store.saveEdit(draft)
        store.skip(draft.id)
        val skipped = store.alarms.single()
        assertTrue(skipped.skipDate.isNotEmpty())
        store.saveEdit(draft.copy(label = "Work"))
        assertEquals(skipped.copy(label = "Work"), store.alarms.single())
        val changed = draft.copy(days = 31)
        val preview = store.previewEdit(changed)
        assertEquals("", preview.skipDate)
        assertEquals(now + 60000, preview.next)
        store.saveEdit(changed)
        assertEquals(preview, store.alarms.single())
    }

    @Test fun staleEditCannotSwallowPendingDeliveryOrReactivateCompletedAlarm() {
        val store = openStore()
        val draft = Alarm()
        store.saveEdit(draft)
        now += 60001
        store.saveEdit(draft.copy(label = "Due"))
        store.fire()
        assertEquals(listOf(draft.id), store.ringing)
        store.saveEdit(draft.copy(label = "Ringing"))
        assertFalse(store.alarms.single().enabled)
        assertEquals(listOf(draft.id), store.ringing)
        store.dismiss(draft.id)
        assertTrue(store.ringing.isEmpty())
    }

    @Test fun metadataEditPreservesSnoozeDeadlineAndCancelResumesRepeat() {
        val store = openStore()
        val alarm = Alarm(days = 127)
        store.saveEdit(alarm)
        now += 60000
        store.fire()
        val tomorrow = store.alarms.single()
        store.snooze(alarm.id)
        val snoozed = store.alarms.single()
        val draft = alarm.copy(label = "Wake", snoozeMinutes = 3)
        val preview = store.previewEdit(draft)
        assertEquals(snoozed.copy(label = "Wake", snoozeMinutes = 3), preview)
        store.saveEdit(draft)
        assertEquals(preview, store.alarms.single())
        store.cancelSnooze(alarm.id)
        assertEquals(tomorrow.copy(label = "Wake", snoozeMinutes = 3), store.alarms.single())
    }

    @Test fun changingTimeCancelsSnoozeAndAllowsSameDayAlarm() {
        val store = openStore()
        val alarm = Alarm(days = 127)
        store.saveEdit(alarm)
        now += 60000
        store.fire()
        store.snooze(alarm.id)
        store.saveEdit(store.alarms.single().copy(minute = 15))
        val next = store.alarms.single()
        assertFalse(next.snoozed)
        assertEquals("", next.lastDate)
        assertEquals(now + 900000, next.next)
    }

    @Test fun cancellingOneShotSnoozeDisablesIt() {
        val store = openStore()
        val alarm = Alarm()
        store.saveEdit(alarm)
        now += 60000
        store.fire()
        store.snooze(alarm.id)
        store.cancelSnooze(alarm.id)
        val cancelled = store.alarms.single()
        assertFalse(cancelled.enabled)
        assertFalse(cancelled.snoozed)
        assertEquals(0L, cancelled.next)
    }
}
