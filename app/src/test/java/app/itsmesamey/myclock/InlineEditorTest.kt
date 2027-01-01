package app.itsmesamey.myclock

import android.os.Looper
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import smallthingz.ui.components.NativeUiAppearance
import smallthingz.ui.components.NativeDurationWheelView
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="en-rUS-w390dp-h844dp-xhdpi")
class InlineEditorTest {
    @Test fun dropdownStaysPutAndEditsSurviveClosing() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            a.store.save(Alarm())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            fun center(tag:String): List<Int> {
                val view=a.window.decorView.findViewWithTag<View>(tag)!!
                val rect=android.graphics.Rect()
                assertTrue(view.getGlobalVisibleRect(rect))
                return listOf(rect.centerX(),rect.centerY())
            }
            val position=center("Open dropdown")
            a.tap("Open dropdown")
            assertEquals(position,center("Done"))
            assertNull(a.window.decorView.findViewWithTag<View>("Delete"))
            a.tap("SATURDAY")
            a.tap("Done")
            assertEquals(32,a.store.alarms.single().days)
            assertEquals(position,center("Open dropdown"))
        }
    }
    @Test fun longPressSelectsAlarmsWithoutChangingTheirSwitches() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a=c.get()
            a.store.save(Alarm(enabled=false))
            a.store.save(Alarm(hour=8))
            val saved=a.store.alarms
            val (first,second)=saved
            assertTrue(a.window.decorView.findViewWithTag<View>("Expand ${first.id}").performLongClick())
            a.tap("Select ${second.id}")
            assertEquals(saved,a.store.alarms)
            a.tap("Delete selected")
            assertTrue(a.store.alarms.isEmpty())
            a.tap("Undo")
            assertEquals(saved,a.store.alarms)
        }
    }

    @Test fun quietChannelLinksToItsSystemSettings() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val nm = a.getSystemService(android.app.NotificationManager::class.java)!!
            shadowOf(nm).setNotificationsEnabled(true)
            nm.createNotificationChannel(android.app.NotificationChannel(RING_CHANNEL,"Alarms",android.app.NotificationManager.IMPORTANCE_LOW))
            a.settings()
            a.tap("Alarm channel")
            val intent = shadowOf(a).nextStartedActivity
            assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS,intent.action)
            assertEquals(RING_CHANNEL,intent.getStringExtra(Settings.EXTRA_CHANNEL_ID))
        }
    }
    @Test fun mutedAlarmActionOnlyAppearsForEnabledAlarm() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val audio = a.getSystemService(android.media.AudioManager::class.java)!!
            audio.setStreamVolume(android.media.AudioManager.STREAM_ALARM,0,0)
            fun fix() = a.body.findViewWithTag<View>("Alarm fix")
            a.render()
            assertNull(fix())
            val alarm = Alarm()
            a.store.save(alarm)
            a.render()
            assertNotNull(fix())
            a.editAlarm(a.store.alarms.single())
            assertNotNull(fix())
            a.back()
            a.store.delete(alarm.id)
            a.render()
            assertNull(fix())
        }
    }
    private fun ClockActivity.tap(tag: String) {
        val v = requireNotNull(window.decorView.findViewWithTag<View>(tag)) { tag }
        assertTrue("Tap $tag",v.performClick())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
    }

    @Test fun expandAutoSaveDeleteAndUndo() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarm = Alarm(label="Work",days=31)
            a.store.save(alarm)
            a.tap("Expand ${alarm.id}")
            val editor = a.expandedCard!!
            assertTrue(editor.height > 0)
            editor.findViewWithTag<EditText>("Name").setText("Class")
            editor.findViewWithTag<NativeDurationWheelView>("Hour").onDurationChanged!!(0)
            val period=editor.findViewWithTag<smallthingz.ui.components.NativeSegmentedChoice>("Period")
            val am=period.choiceView("0")!!
            val pm=period.choiceView("1")!!
            assertTrue(am.height>0)
            assertEquals(am.bottom,pm.top)
            assertEquals(0f,period.choiceStyle.radiusDp,0f)
            assertTrue(period.movingSelectionBackground)
            pm.performClick()
            a.tap("SATURDAY")
            assertEquals(63,a.editing!!.days)
            a.tap("Done")
            assertNull(a.expandedCard)
            val result = a.store.alarms.single()
            assertEquals("Class",result.label)
            assertEquals(12,result.hour)
            assertEquals(63,result.days)
            a.tap("Expand ${alarm.id}")
            assertTrue(a.expandedCard!!.performLongClick())
            a.tap("Delete selected")
            assertTrue(a.store.alarms.isEmpty())
            a.tap("Undo")
            assertEquals(result,a.store.alarms.single())
        }
    }

    @Test fun invertWeekdaysOnceAndPersist() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarm = Alarm(days=31)
            a.store.save(alarm)
            a.tap("Expand ${alarm.id}")
            val editor = a.expandedCard!!
            assertNull(editor.findViewWithTag<View>("Presets"))
            val week = editor.findViewWithTag<View>("Week")
            fun touch(action: Int, day: Int) {
                val e = MotionEvent.obtain(0,10,action,week.width * (day+.5f)/7,week.height/2f,0)
                week.dispatchTouchEvent(e)
                e.recycle()
            }
            touch(MotionEvent.ACTION_DOWN,1)
            touch(MotionEvent.ACTION_MOVE,5)
            assertEquals(0,a.editing!!.days)
            touch(MotionEvent.ACTION_MOVE,3)
            touch(MotionEvent.ACTION_UP,3)
            assertEquals(0,a.editing!!.days)
            a.back()
            assertNull(a.expandedCard)
            assertEquals(0,a.store.alarms.single().days)
        }
    }

    @Test @Config(qualifiers="en-rUS-w320dp-h640dp-xhdpi")
    fun compactWheelVisible() = lastAlarmScrollsIntoView()

    @Test fun lastAlarmScrollsIntoView() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarms = List(8) { Alarm(hour=it) }
            alarms.forEach(a.store::save)
            a.tap("Expand ${alarms.last().id}")
            val wheel = a.expandedCard!!.findViewWithTag<View>("Minute")
            val rect = android.graphics.Rect()
            assertTrue(wheel.getGlobalVisibleRect(rect))
            assertEquals(wheel.height,rect.height())
        }
    }

    @Test fun switchingCardsPersistsTimeAndDays() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val first = Alarm(days=31)
            val second = Alarm(hour=9)
            a.store.save(first)
            a.store.save(second)
            a.tap("Expand ${first.id}")
            a.expandedCard!!.findViewWithTag<NativeDurationWheelView>("Minute").onDurationChanged!!(43 * 60)
            a.tap("SATURDAY")
            a.tap("Expand ${second.id}")
            assertEquals(43,a.store.alarms.first().minute)
            a.tap("Expand ${first.id}")
            assertEquals(43,a.editing!!.minute)
            assertEquals(63,a.editing!!.days)
            assertNull(a.expandedCard!!.findViewWithTag<View>("Save"))
            a.back()
            assertEquals(63,a.store.alarms.first().days)
        }
    }

    @Test fun addAfterCollapsingPreservesChanges() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarm = Alarm(label="Work")
            a.store.save(alarm)
            a.tap("Expand ${alarm.id}")
            a.tap("SATURDAY")
            a.tap("Done")
            a.tap("Add alarm")
            assertNotEquals(alarm.id,a.editing!!.id)
            assertNull(a.window.decorView.findViewWithTag<View>("Add alarm"))
            a.tap("Done")
            assertEquals(2,a.store.alarms.size)
            assertEquals(32,a.store.alarms.first().days)
            a.tap("Expand ${alarm.id}")
            assertEquals(32,a.editing!!.days)
        }
    }

    @Test @Config(qualifiers="en-rUS-w320dp-h640dp-xhdpi")
    fun compactAddFromExpandedAlarm() = addAfterCollapsingPreservesChanges()

    @Test fun libraryPaletteAndMidnight() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            Settings.System.putString(a.contentResolver,Settings.System.TIME_12_24,"24")
            a.themeMode = smallthingz.ui.components.NativeThemeMode.DARK
            a.editAlarm()
            assertEquals(NativeUiAppearance.Default.resolveColorScheme(a,true),a.ui.colors)
            val editor = a.expandedCard!!
            assertNull(editor.findViewWithTag<View>("Period"))
            editor.findViewWithTag<NativeDurationWheelView>("Hour").onDurationChanged!!(0)
            a.tap("Done")
            assertEquals(0,a.store.alarms.single().hour)
        }
    }

    @Test fun vibrationIsGlobalAndAvailableBeforeUnlock() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            assertTrue(activity.alarmVibration())
            activity.tap("Alarm settings")
            activity.tap("Alarm vibration")
            assertFalse(activity.applicationContext.alarmVibration())
            assertFalse(activity.createDeviceProtectedStorageContext()
                .getSharedPreferences("alarm_settings", 0).getBoolean("vibrate", true))
            activity.tap("Back")
            activity.editAlarm()
            assertNull(activity.expandedCard!!.findViewWithTag<View>("Alarm vibration"))
            activity.closeEditor()
            activity.tap("Alarm settings")
            activity.tap("Alarm vibration")
            assertTrue(activity.alarmVibration())
        }
    }
}
