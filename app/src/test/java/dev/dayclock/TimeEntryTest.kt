package dev.dayclock

import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
class TimeEntryTest {
    @Test fun rejectsInvalidAndOverlongInput() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            Settings.System.putString(a.contentResolver, Settings.System.TIME_12_24, "24")
            a.editAlarm()
            fun field(tag: String) = a.expandedCard!!.findViewWithTag<EditText>(tag)
            fun save() = a.expandedCard!!.findViewWithTag<View>("Save")
            for ((h, m) in listOf("24" to "10", "" to "11", "125" to "30", "12" to "60", "12" to "003")) {
                field("Hour").setText(h)
                field("Minute").setText(m)
                assertFalse(save().isEnabled)
                save().performClick()
                assertTrue(a.store.alarms.isEmpty())
            }
            a.expandedCard!!.findViewWithTag<View>("SATURDAY").performClick()
            a.render()
            assertEquals("003", field("Minute").text.toString())
            assertFalse(save().isEnabled)
            field("Hour").setText("23")
            field("Minute").setText("59")
            assertTrue(save().isEnabled)
            save().performClick()
            val saved = a.store.alarms.single()
            assertEquals(23, saved.hour)
            assertEquals(59, saved.minute)
            assertEquals(32, saved.days)
        }
    }

    @Test fun nextSelectsMinutesAndDoneKeepsInvalidTimeOpen() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            Settings.System.putString(a.contentResolver, Settings.System.TIME_12_24, "12")
            a.editAlarm()
            val editor = a.expandedCard!!
            val hour = editor.findViewWithTag<EditText>("Hour")
            val minute = editor.findViewWithTag<EditText>("Minute")
            hour.requestFocus()
            hour.setText("00")
            hour.onEditorAction(EditorInfo.IME_ACTION_NEXT)
            assertTrue(hour.hasFocus())
            hour.setText("7")
            hour.onEditorAction(EditorInfo.IME_ACTION_NEXT)
            assertTrue(minute.hasFocus())
            assertEquals(0, minute.selectionStart)
            assertEquals(2, minute.selectionEnd)
            minute.setText("76")
            minute.onEditorAction(EditorInfo.IME_ACTION_DONE)
            assertTrue(minute.hasFocus())
            assertFalse(editor.findViewWithTag<View>("Save").isEnabled)
        }
    }
}
