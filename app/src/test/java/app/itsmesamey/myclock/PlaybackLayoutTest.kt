package app.itsmesamey.myclock

import android.graphics.Rect
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.EditText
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
import smallthingz.ui.components.NativeDurationWheelView
import smallthingz.ui.components.NativeGroupLayout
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
            val timer = root.bounds("Time ${a.store.timers.single().id}")
            assertEquals(timer.centerY(), root.bounds("Playback").centerY())
            assertEquals(timer.centerY(), root.bounds("Reset").centerY())
            assertTrue(timer.right <= root.bounds("Reset").left)
            a.addTimer()
            val editor = a.screen()
            val wheel = editor.bounds("Duration")
            val create = editor.bounds("Create timer")
            assertEquals(editor.width / 2f, wheel.exactCenterX(), a.dp(2).toFloat())
            assertEquals(editor.height / 2f, wheel.exactCenterY(), editor.height * .08f)
            val name = editor.bounds("Timer name")
            assertTrue(name.bottom <= wheel.top && create.top > wheel.bottom)
            assertTrue(create.centerY() > editor.height * .80f)
            val group = a.body.descendants.filterIsInstance<NativeGroupLayout>()
                .first { it.findViewWithTag<View>("Duration") != null }
            assertNotNull(group.findViewWithTag<View>("Timer name"))
        }
    }

    @Test fun createTimersWithoutStartingThenRunIndependently() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val a = controller.get()
            a.switchTab(2)
            fun save(label: String, minutes: Int) {
                val editor = a.screen()
                val before = a.store.timers
                val create = editor.findViewWithTag<View>("Create timer")
                val wheel = editor.findViewWithTag<NativeDurationWheelView>("Duration")
                assertNull(editor.findViewWithTag<View>("Playback"))
                wheel.onInteractionStart!!()
                assertFalse(create.isEnabled)
                wheel.onDurationChanged!!(0)
                wheel.onInteractionEnd!!()
                assertFalse(create.isEnabled)
                val preset = editor.descendants.filterIsInstance<NativeMaterialButtonView>()
                    .single { it.label.getText() == "${minutes}m" }
                assertTrue(preset.performClick())
                assertEquals(before, a.store.timers)
                editor.findViewWithTag<EditText>("Timer name").setText(" $label ")
                assertTrue(create.performClick())
                val timer = a.store.timers.last()
                assertEquals(label, timer.label)
                assertEquals(minutes * 60_000L, timer.duration)
                assertEquals(timer.duration, timer.left)
                assertFalse(timer.running)
                assertEquals(0L, timer.wallEnd)
            }
            save("Coffee", 3)
            assertTrue(a.screen().findViewWithTag<View>("Add timer").performClick())
            save("Tea", 5)
            val timers = ClockStore(a).timers
            assertEquals(2, timers.size)
            val (coffee, tea) = timers
            assertNotEquals(coffee.id, tea.id)
            fun toggle(timer: Countdown) {
                val card = a.screen().findViewWithTag<View>(timer.id)
                assertTrue(card.findViewWithTag<View>("Playback").performClick())
            }
            toggle(coffee)
            assertEquals(tea, a.store.timers.last())
            toggle(tea)
            assertTrue(a.store.timers.all { it.running })
            val runningTea = a.store.timers.last()
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            toggle(coffee)
            assertFalse(a.store.timers.first().running)
            assertEquals(runningTea, a.store.timers.last())
            a.store.delete(coffee.id)
            assertEquals(runningTea, a.store.timers.single())
        }
    }

    @Test fun timerSelectionAndConditionalReset() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val a=controller.get()
            a.store.createTimer(60000,"Tea")
            a.store.createTimer(80000,"Soup")
            a.switchTab(2)
            val saved=a.store.timers
            val (tea,soup)=saved
            fun find(tag:String)=requireNotNull(a.screen().findViewWithTag<View>(tag)) { tag }
            fun labels() = a.body.descendants.filter { it.tag == "Playback" || it.tag == "Reset" }
                .map { it.createAccessibilityNodeInfo().contentDescription.toString() }.toList()
            val root = a.screen()
            assertEquals(root.bounds("Time ${soup.id}").centerY(), root.bounds("Playback").centerY())
            assertTrue(root.bounds("Time ${soup.id}").right <= root.bounds("Playback").left)
            assertEquals(root.bounds(soup.id).bottom, root.bounds(tea.id).top)
            assertTrue(find("Time ${soup.id}").performClick())
            assertNotNull(find("Save timer"))
            a.back()
            assertEquals(listOf("Start","Start"),labels())
            find(tea.id).findViewWithTag<View>("Playback").performClick()
            assertTrue("Pause" in labels() && "Reset" in labels())
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            find(tea.id).findViewWithTag<View>("Playback").performClick()
            assertTrue("Resume" in labels())
            find("Reset").performClick()
            assertEquals(listOf("Start","Start"),labels())
            assertTrue(find(tea.id).performLongClick())
            a.back()
            assertFalse(a.selecting)
            assertTrue(find(tea.id).performLongClick())
            find("Select ${soup.id}").performClick()
            assertEquals(2,a.selectedIds.size)
            find("Delete selected").performClick()
            assertTrue(a.store.timers.isEmpty())
            find("Undo").performClick()
            assertEquals(saved,a.store.timers)
        }
    }

    @Test fun stopwatchKeepsControlsLowAndResetsRecordedLap() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { controller ->
            val a = controller.get()
            a.switchTab(3)
            fun action(name: String): View {
                val tag = if (name == "Reset" || name == "Lap") name else "Playback"
                val view = requireNotNull(a.screen().findViewWithTag<View>(tag))
                val node = requireNotNull(view.createAccessibilityNodeInfo())
                assertEquals(name, node.contentDescription.toString())
                assertEquals(view.isEnabled, node.isEnabled)
                assertNull(node.text)
                assertEquals(view.width, view.height)
                assertTrue(view.width >= a.dp(48))
                assertTrue((view.parent as View).clipToOutline)
                return view
            }
            fun hasSplit() = a.body.descendants.filterIsInstance<NativeText>().any { it.text.toString() == "Split" }
            val root = a.screen()
            val playback = root.bounds("Playback")
            assertTrue(playback.centerY() > root.height * .75f)
            assertFalse(action("Lap").isEnabled)
            assertFalse(action("Reset").isEnabled)
            assertTrue(playback.width() > action("Lap").width)
            assertTrue(playback.width() > action("Reset").width)
            assertTrue(action("Start").performClick())
            assertFalse(action("Reset").isEnabled)
            assertTrue(action("Lap").isEnabled)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            assertTrue(action("Lap").performClick())
            assertTrue(hasSplit())
            assertEquals(playback, a.screen().bounds("Playback"))
            assertTrue(action("Pause").performClick())
            assertFalse(action("Lap").isEnabled)
            assertTrue(action("Reset").isEnabled)
            assertTrue(action("Resume").performClick())
            assertTrue(action("Lap").isEnabled)
            assertTrue(action("Pause").performClick())
            assertTrue(action("Reset").performClick())
            assertFalse(hasSplit())
            assertTrue(action("Start").isEnabled)
            assertFalse(action("Reset").isEnabled)
            assertTrue(a.body.descendants.filterIsInstance<NativeText>().any { it.text.toString() == "00:00.00" })
        }
    }
}
