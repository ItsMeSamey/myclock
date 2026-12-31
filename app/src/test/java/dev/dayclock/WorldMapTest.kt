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
import java.time.ZonedDateTime
import kotlin.math.atan2

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorldMapTest {
    @Test @Config(qualifiers="en-rUS-w320dp-h640dp-xhdpi")
    fun compactPagesKeepAllFiveClocksReachable() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a=c.get()
            val zones="Europe/London,America/New_York,Asia/Tokyo,Europe/Berlin,Asia/Kolkata"
            a.getSharedPreferences("world",0).edit().putString("zones",zones).commit()
            a.switchTab(1)
            val root=a.window.decorView
            fun item(tag:String)=requireNotNull(root.findViewWithTag<android.view.View>(tag))
            root.measure(MeasureSpec.makeMeasureSpec(640,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(1280,MeasureSpec.EXACTLY))
            root.layout(0,0,640,1280)
            val first=item("Clock Europe/London")
            val third=item("Clock Asia/Tokyo")
            fun pos(view:android.view.View)=IntArray(2).also { view.getLocationOnScreen(it) }
            assertEquals(pos(first)[1],pos(third)[1])
            assertTrue(pos(third)[1]+third.height <= pos(item("Add city"))[1])
            item("Next cities").performClick()
            item("Clock Europe/Berlin")
            item("Clock Asia/Kolkata")
            item("Previous cities").performClick()
            item("Clock Europe/London")
            assertEquals(zones,a.worldZones().joinToString(","))
        }
    }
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
            // London lies directly north of the initial view center. Its screen
            // direction measures the apparent roll independently of globe size.
            fun tilt(time: String): Double {
                map.illuminate(ZonedDateTime.parse(time))
                val london = requireNotNull(map.projectedPin("Europe/London"))
                return Math.toDegrees(atan2(london.x-map.width*.5, map.height*.5-london.y))
            }
            val spring = tilt("2026-03-20T12:00Z")
            assertEquals(28.1, spring, .3)
            assertEquals(spring, tilt("2026-03-20T21:00+09:00"), .001)
            assertEquals(-27.7, tilt("2026-03-21T00:00Z"), .3)
            assertEquals(0.0, tilt("2026-06-21T12:00Z"), .5)
            map.illuminate(ZonedDateTime.parse("2026-06-21T18:00Z"))
            assertEquals(true, map.daylight("Europe/London"))
            assertEquals(false, map.daylight("Asia/Tokyo"))
            map.illuminate(ZonedDateTime.parse("2026-12-21T16:30Z"))
            assertEquals(false, map.daylight("Europe/London"))
            assertNull(map.projectedPin("Asia/Tokyo"))
            val ny = requireNotNull(map.projectedPin("America/New_York"))
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(0, 10, action, ny.x, ny.y, 0)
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
