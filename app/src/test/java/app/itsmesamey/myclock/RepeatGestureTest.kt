package app.itsmesamey.myclock

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_UP
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
class RepeatGestureTest {
    private val mixed = 0b1010101 // Monday, Wednesday, Friday, Sunday

    private class Gesture(val activity: ClockActivity, val week: View) {
        private var start = 0L
        fun touch(action: Int, cell: Int, y: Float = .5f) {
            val now = SystemClock.uptimeMillis()
            if (action == ACTION_DOWN) start = now
            val event = MotionEvent.obtain(start, now, action, week.width * (cell + .5f) / 7, week.height * y, 0)
            try {
                val handled = week.dispatchTouchEvent(event)
                if (action == ACTION_DOWN) assertTrue("Week did not accept touch", handled)
            } finally {
                event.recycle()
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(if (action == ACTION_UP) 250 else 16))
        }
        fun expect(days: Int) = assertEquals(days, activity.editing!!.days)
    }

    private fun editor(test: Gesture.() -> Unit) {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val alarm = Alarm(days = mixed)
            activity.store.save(alarm)
            assertTrue(activity.window.decorView.findViewWithTag<View>("Expand ${alarm.id}").performClick())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val week = activity.expandedCard!!.findViewWithTag<View>("Week")
            assertTrue(week.width > 0 && week.height > 0)
            Gesture(activity, week).test()
            assertEquals(activity.editing!!.days, activity.store.alarms.single().days)
        }
    }

    @Test fun reversalKeepsVisitedDaysAndAddsNewOnes() = editor {
        touch(ACTION_DOWN, 3)
        touch(ACTION_MOVE, 5)
        expect(mixed xor 28)
        touch(ACTION_MOVE, 4)
        expect(mixed xor 28)
        touch(ACTION_MOVE, 1)
        expect(mixed xor 31)
        touch(ACTION_UP, 6)
        expect(mixed xor 63)
    }

    @Test fun fastReleaseOnlySwipesInBothDirections() = editor {
        touch(ACTION_DOWN, 0)
        touch(ACTION_UP, 2)
        expect(mixed xor 67) // US week begins Sunday.
        touch(ACTION_DOWN, 2)
        touch(ACTION_UP, 0)
        expect(mixed)
    }

    @Test @Config(qualifiers = "en-rGB-w390dp-h844dp-xhdpi")
    fun mondayFirstWeek() = editor {
        touch(ACTION_DOWN, 0)
        touch(ACTION_MOVE, 2)
        touch(ACTION_UP, 2)
        expect(mixed xor 7)
    }

    @Test fun cancelRollsBackAndAllowsAnotherSwipe() = editor {
        touch(ACTION_DOWN, 2)
        touch(ACTION_MOVE, 6)
        expect(mixed xor 62)
        touch(ACTION_CANCEL, 6)
        expect(mixed)
        touch(ACTION_DOWN, 2)
        touch(ACTION_UP, 3)
        expect(mixed xor 6)
    }

    @Test fun verticalScrollDoesNotChangeDays() = editor {
        touch(ACTION_DOWN, 2)
        touch(ACTION_MOVE, 3, -1.5f)
        touch(ACTION_UP, 3, -2f)
        expect(mixed)
    }

    @Test fun realTapsToggleOnlyOneChipEachTime() = editor {
        touch(ACTION_DOWN, 1)
        touch(ACTION_UP, 1)
        expect(mixed xor 1)
        touch(ACTION_DOWN, 1)
        touch(ACTION_UP, 1)
        expect(mixed)
    }
}
