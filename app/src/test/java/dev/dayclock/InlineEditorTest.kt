package dev.dayclock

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
import smallthingz.ui.components.NativeColorScheme
import smallthingz.ui.components.NativeSegmentedChoice
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="en-rUS-w390dp-h844dp-xhdpi")
class InlineEditorTest {
    private fun ClockActivity.tap(tag: String) {
        val v = requireNotNull(window.decorView.findViewWithTag<View>(tag)) { tag }
        assertTrue("Tap $tag",v.performClick())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
    }

    @Test fun expandChangeSaveDeleteAndUndo() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarm = Alarm(label="Work",days=31)
            a.store.save(alarm)
            a.tap("Expand ${alarm.id}")
            val editor = a.expandedCard!!
            assertTrue(editor.height > 0)
            editor.findViewWithTag<EditText>("Name").setText("Class")
            editor.findViewWithTag<EditText>("Hour").setText("12")
            editor.findViewWithTag<NativeSegmentedChoice>("Period").choiceView("1")!!.performClick()
            a.tap("SATURDAY")
            assertEquals(63,a.editing!!.days)
            a.tap("Save")
            assertNull(a.expandedCard)
            val result = a.store.alarms.single()
            assertEquals("Class",result.label)
            assertEquals(12,result.hour)
            assertEquals(63,result.days)
            a.tap("Expand ${alarm.id}")
            a.tap("Delete")
            assertTrue(a.store.alarms.isEmpty())
            a.tap("Undo")
            assertEquals(result,a.store.alarms.single())
        }
    }

    @Test fun dragPresetsAndCancel() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarm = Alarm(days=31)
            a.store.save(alarm)
            a.tap("Expand ${alarm.id}")
            val editor = a.expandedCard!!
            val choices = editor.findViewWithTag<NativeSegmentedChoice>("Presets")
            choices.choiceView("96")!!.performClick()
            assertEquals(96,a.editing!!.days)
            choices.choiceView("0")!!.performClick()
            val week = editor.findViewWithTag<View>("Week")
            fun touch(action: Int, day: Int) {
                val e = MotionEvent.obtain(0,10,action,week.width * (day+.5f)/7,week.height/2f,0)
                week.dispatchTouchEvent(e)
                e.recycle()
            }
            touch(MotionEvent.ACTION_DOWN,1)
            touch(MotionEvent.ACTION_MOVE,5)
            assertEquals(31,a.editing!!.days)
            touch(MotionEvent.ACTION_MOVE,3)
            touch(MotionEvent.ACTION_UP,3)
            assertEquals(7,a.editing!!.days)
            a.tap("Cancel")
            assertNull(a.expandedCard)
            assertEquals(31,a.store.alarms.single().days)
        }
    }

    @Test @Config(qualifiers="en-rUS-w320dp-h640dp-xhdpi")
    fun compactSaveVisible() = lastAlarmScrollsIntoView()

    @Test fun lastAlarmScrollsIntoView() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val alarms = List(8) { Alarm(hour=it) }
            alarms.forEach(a.store::save)
            a.tap("Expand ${alarms.last().id}")
            val save = a.expandedCard!!.findViewWithTag<View>("Save")
            val rect = android.graphics.Rect()
            assertTrue(save.getGlobalVisibleRect(rect))
            assertEquals(save.height,rect.height())
        }
    }

    @Test fun materialPaletteAndMidnight() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            Settings.System.putString(a.contentResolver,Settings.System.TIME_12_24,"24")
            a.themeMode = smallthingz.ui.components.NativeThemeMode.DARK
            a.editAlarm()
            assertEquals(NativeColorScheme.resolve(a,true),a.ui.colors)
            val editor = a.expandedCard!!
            assertNull(editor.findViewWithTag<View>("Period"))
            editor.findViewWithTag<EditText>("Hour").setText("00")
            a.tap("Save")
            assertEquals(0,a.store.alarms.single().hour)
        }
    }
}
