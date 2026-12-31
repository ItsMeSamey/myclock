package dev.dayclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View.MeasureSpec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import smallthingz.ui.components.NativeThemeMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorldMapTest {
    @Test fun map() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            a.themeMode = NativeThemeMode.DARK
            val cities = "Europe/London,America/New_York,Asia/Tokyo"
            val prefs = a.getSharedPreferences("world", 0)
            prefs.edit().putString("zones", cities).commit()
            a.switchTab(1)
            val root = a.window.decorView
            root.measure(MeasureSpec.makeMeasureSpec(780, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(1688, MeasureSpec.EXACTLY))
            root.layout(0, 0, 780, 1688)
            val bitmap = Bitmap.createBitmap(780, 1688, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            val output = File("build/screens/map.png")
            output.parentFile!!.mkdirs()
            output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val map = a.body.findViewWithTag<WorldMap>("World map")
            assertTrue(map.width > 0)
            assertEquals("Europe/London", map.selected)
            map.illuminate(java.time.ZonedDateTime.parse("2026-06-21T18:00Z"))
            assertEquals(true, map.daylight("Europe/London"))
            assertEquals(false, map.daylight("Asia/Tokyo"))
            map.illuminate(java.time.ZonedDateTime.parse("2026-12-21T16:30Z"))
            assertEquals(false, map.daylight("Europe/London"))
            // New York as projected from London with the 23.44 degree camera roll.
            val scale = map.height * .445f
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(0, 10, action, map.width * .5f - scale * .50f, map.height * .5f - scale * .67f, 0)
                assertTrue(map.onTouchEvent(e))
                e.recycle()
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals("America/New_York", map.selected)
            map.select("Asia/Tokyo")
            assertEquals("Asia/Tokyo", map.selected)
            assertTrue(map.contentDescription.contains("Tokyo"))
            assertEquals(cities, prefs.getString("zones", null))
        }
    }
}
