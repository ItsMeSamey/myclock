package app.itsmesamey.myclock

import android.appwidget.AppWidgetManager
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WidgetThemeTest {
    @Test @Config(qualifiers = "notnight")
    fun lightWidgets() = checkWidgets(false)

    @Test @Config(qualifiers = "night")
    fun darkWidgets() = checkWidgets(true)

    private fun checkWidgets(dark: Boolean) {
        val app = RuntimeEnvironment.getApplication()
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val palette = smallthingz.ui.components.NativeUiAppearance.Default.resolveColorScheme(app, dark)
        val clock = manager.createWidget(ClockWidget::class.java, R.layout.clock_widget)
        val alarm = manager.createWidget(AlarmWidget::class.java, R.layout.alarm_widget)
        for ((id, time, label) in listOf(
            Triple(clock, R.id.widget_local, R.id.widget_time),
            Triple(alarm, R.id.widget_alarm_time, R.id.widget_alarm_label)
        )) {
            val root = manager.getViewFor(id)
            val surface = root.findViewById<ImageView>(R.id.widget_surface)
            assertEquals(PorterDuffColorFilter(palette.surfaceContainerHigh, PorterDuff.Mode.SRC_ATOP), surface.colorFilter)
            assertEquals(palette.primary, root.findViewById<TextView>(time).currentTextColor)
            assertEquals(palette.onSurface, root.findViewById<TextView>(label).currentTextColor)
        }
    }
}
