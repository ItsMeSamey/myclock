package dev.dayclock

import android.graphics.Rect
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.core.view.descendants
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import smallthingz.ui.components.NativeMaterialButtonView
import smallthingz.ui.components.NativeText
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaybackLayoutTest {
    private fun ClockActivity.screen(): ViewGroup {
        val root = window.decorView as ViewGroup
        val w = dp(resources.configuration.screenWidthDp)
        val h = dp(resources.configuration.screenHeightDp)
        root.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        return root
    }

    private fun ViewGroup.bounds(tag: String): Rect {
        val control = requireNotNull(findViewWithTag<View>(tag)) { tag }
        val rect = Rect(0, 0, control.width, control.height)
        offsetDescendantRectToMyCoords(control, rect)
        assertTrue("$tag outside screen: $rect", !rect.isEmpty && Rect(0, 0, width, height).contains(rect))
        return rect
    }

    @Test fun timerWheelCenteredAndActionsWithinReach() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val a = controller.get()
            a.store.start(300_000, "Tea")
            a.switchTab(2)
            val root = a.screen()
            assertTrue(root.bounds("Playback").centerY() > root.height * .60f)
            a.addTimer()
            val editor = a.screen()
            val wheel = editor.bounds("Duration")
            val start = editor.bounds("Playback")
            assertEquals(editor.width / 2f, wheel.exactCenterX(), a.dp(2).toFloat())
            assertEquals(editor.height / 2f, wheel.exactCenterY(), editor.height * .08f)
            assertTrue(start.top > wheel.bottom && start.centerY() > editor.height * .80f)
        }
    }

    @Test fun stopwatchKeepsControlsLowAndResetsRecordedLap() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val a = controller.get()
            a.switchTab(3)
            fun buttons() = a.screen().descendants.filterIsInstance<NativeMaterialButtonView>()
            fun action(name: String) = buttons().single { it.label.getText() == name }
            fun hasSplit() = a.body.descendants.filterIsInstance<NativeText>().any { it.text.toString() == "Split" }
            val root = a.screen()
            val playback = root.bounds("Playback")
            assertTrue(playback.centerY() > root.height * .75f)
            assertFalse(action("Lap").isEnabled)
            assertFalse(action("Reset").isEnabled)
            assertTrue(action("Start").performClick())
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            assertTrue(action("Lap").performClick())
            assertTrue(hasSplit())
            assertEquals(playback, a.screen().bounds("Playback"))
            assertTrue(action("Pause").performClick())
            assertFalse(buttons().any { it.label.getText() == "Share" })
            assertFalse(action("Lap").isEnabled)
            assertTrue(action("Reset").performClick())
            assertFalse(hasSplit())
            assertTrue(action("Start").isEnabled)
            assertFalse(action("Reset").isEnabled)
            assertTrue(a.body.descendants.filterIsInstance<NativeText>().any { it.text.toString() == "00:00.00" })
        }
    }
}
