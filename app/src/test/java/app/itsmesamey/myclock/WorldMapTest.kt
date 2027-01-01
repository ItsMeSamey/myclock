package app.itsmesamey.myclock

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
    @Test fun twilightIsContinuousOnLandAndSea() {
        for (ramp in listOf(Twilight.land,Twilight.ocean)) {
            for (i in 1 until ramp.size) {
                for (shift in 0..16 step 8) {
                    val a = ramp[i-1] shr shift and 255
                    val b = ramp[i] shr shift and 255
                    assertTrue(kotlin.math.abs(b-a) <= 2)
                }
            }
            val light = listOf(-.35,-.18,0.0,.18,.35).map { altitude ->
                androidx.core.graphics.ColorUtils.calculateLuminance(ramp[((1+altitude)*Twilight.HALF).toInt()])
            }
            assertTrue(light.zipWithNext().all { (a,b) -> b > a })
        }
        val red = android.graphics.Color.red(Twilight.ocean[Twilight.HALF])
        assertTrue(red <= android.graphics.Color.red(Twilight.ocean.last()))
    }
    private val originalZone = java.util.TimeZone.getDefault()
    @org.junit.Before fun london() { java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/London")) }
    @org.junit.After fun restoreZone() { java.util.TimeZone.setDefault(originalZone) }

    @Test fun localPinExistsWithoutSavedCitiesAndAliasesShareOneStop() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            val home = "Europe/London"
            val localOnly = WorldMap(a,a.ui.colors,emptyList(),home)
            localOnly.layout(0,0,720,720)
            assertNotNull(localOnly.projectedPin(home))
            val globe = WorldMap(a,a.ui.colors,listOf("GB",home,"Asia/Tokyo"),home)
            assertEquals(home,globe.selected)
            globe.performClick()
            assertEquals("Asia/Tokyo",globe.selected)
            globe.performClick()
            assertEquals(home,globe.selected)
            assertEquals(globe.daylight(home),globe.daylight("GB"))
        }
    }
    @Test fun verticalDragKeepsDetailAndBlendsIntoThePage() {
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val activity=c.get()
            val city="Europe/London"
            val globe=WorldMap(activity,activity.ui.colors,listOf(city))
            globe.layout(0,0,720,720)
            fun draw()=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888).apply { globe.draw(Canvas(this)) }
            fun touch(action:Int,y:Float) {
                val event=MotionEvent.obtain(0,32,action,360f,y,0)
                assertTrue(globe.onTouchEvent(event))
                event.recycle()
            }
            val initial=globe.projectedPin(city)!!
            touch(MotionEvent.ACTION_DOWN,360f)
            touch(MotionEvent.ACTION_MOVE,500f)
            assertTrue(kotlin.math.abs(globe.projectedPin(city)!!.y-initial.y)>60)
            val moving=draw()
            touch(MotionEvent.ACTION_CANCEL,500f)
            val still=draw()
            assertTrue(moving.sameAs(still))
            fun alpha(y:Int)=android.graphics.Color.alpha(still.getPixel(360,y))
            assertTrue(alpha(36) in 1..120 && alpha(684) in 1..120)
            assertEquals(255,alpha(360))
            moving.recycle()
            still.recycle()
        }
    }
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
            val local = a.body.findViewWithTag<android.view.View>("Local clock")
            assertSame(map.parent,local.parent)
            assertTrue(local.bottom <= map.top)
            assertEquals(a.body.width, map.width)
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
            assertTrue(local.performClick())
            assertEquals("Europe/London",map.selected)
            assertEquals(cities, prefs.getString("zones", null))
        }
    }
}
