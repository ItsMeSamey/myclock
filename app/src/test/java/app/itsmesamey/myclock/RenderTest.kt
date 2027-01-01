package app.itsmesamey.myclock

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.MotionEvent
import android.view.View.MeasureSpec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import smallthingz.ui.components.NativeThemeMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderTest {
    @Test fun stopwatchTrailDoesNotResetAtMinuteBoundary() {
        val app=org.robolectric.RuntimeEnvironment.getApplication()
        val dial=Dial(smallthingz.ui.components.NativeUiAppearance.Default.resolveColorScheme(app,false))
        dial.setBounds(0,0,480,480)
        fun frame(at:Long): Bitmap {
            dial.sweep=watchPhase(at)
            return Bitmap.createBitmap(480,480,Bitmap.Config.ARGB_8888).also { dial.draw(Canvas(it)) }
        }
        val start=frame(0)
        val minute=frame(60_000)
        // The trailing arc still crosses nine o'clock as the head passes twelve.
        assertNotEquals(start.getPixel(12,240),minute.getPixel(12,240))
        assertEquals(minute.getPixel(12,240),frame(120_000).getPixel(12,240))
        assertEquals(1f,watchPhase(59_999),.0001f)
        assertEquals(1f,watchPhase(60_001),.0001f)
    }
    @Test fun launcherClockHandsMoveIndependently() {
        val context=org.robolectric.RuntimeEnvironment.getApplication()
        val clock=context.getDrawable(R.drawable.launcher_clock) as android.graphics.drawable.AdaptiveIconDrawable
        val layers=clock.foreground as android.graphics.drawable.LayerDrawable
        layers.setBounds(0,0,216,216)
        fun at(hour:Int,minute:Int): Bitmap {
            for(index in 1..2) layers.getDrawable(index).level=hour*60+minute
            return Bitmap.createBitmap(216,216,Bitmap.Config.ARGB_8888).also { layers.draw(Canvas(it)) }
        }
        val noon=at(0,0)
        val three=at(3,0)
        assertNotEquals(noon.getPixel(130,116),three.getPixel(130,116))
        assertNotEquals(three.getPixel(108,88),at(3,15).getPixel(108,88))
    }
    @Test fun light() = preview("light",NativeThemeMode.LIGHT)
    @Test fun dark() = preview("dark",NativeThemeMode.DARK)
    @Test @Config(qualifiers = "en-rUS-w320dp-h640dp-xhdpi")
    fun compact() = preview("compact",NativeThemeMode.LIGHT,640,1280)

    private fun preview(name: String, mode: NativeThemeMode, w: Int = 780, h: Int = 1688) {
        fun capture(view: View, id: Int) {
            view.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)
            val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val output = File("build/screens/$name$id.png")
            output.parentFile!!.mkdirs()
            output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
        }
        Robolectric.buildActivity(ClockActivity::class.java).setup().use { c ->
            val a = c.get()
            a.themeMode = mode
            a.render()
            capture(a.window.decorView,6)
            a.store.save(Alarm(label="Wake up",days=31))
            a.store.save(Alarm(hour=9,minute=30,label="Weekend",days=96))
            a.store.start(300000,"Tea")
            for (tab in 0..3) {
                c.newIntent(Intent().putExtra("tab",tab))
                capture(a.window.decorView,tab)
                assertTrue(a.body.measuredWidth in 1..w)
            }
            a.editAlarm(a.store.alarms.first())
            capture(a.window.decorView,4)
            assertTrue(a.expandedCard!!.isShown)
            val week = a.expandedCard!!.findViewWithTag<View>("Week")
            fun touch(action: Int, day: Int) {
                val event = MotionEvent.obtain(0,10,action,week.width*(day+.5f)/7,week.height/2f,0)
                week.dispatchTouchEvent(event)
                event.recycle()
            }
            touch(MotionEvent.ACTION_DOWN,3)
            touch(MotionEvent.ACTION_MOVE,5)
            touch(MotionEvent.ACTION_UP,6)
            assertEquals(35,a.editing!!.days)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            capture(a.window.decorView,9)
            a.back()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val add = a.window.decorView.findViewWithTag<View>("Add alarm")
            val settings = a.window.decorView.findViewWithTag<View>("Alarm settings")
            assertEquals(a.dp(60),add.width)
            assertEquals(add.width,add.height)
            assertEquals(a.dp(48),settings.width)
            assertTrue(add.performClick())
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            capture(a.window.decorView,10)
            a.back()
            a.editAlarm(a.store.alarms.first())
            assertTrue(a.expandedCard!!.performLongClick())
            capture(a.window.decorView,12)
            a.window.decorView.findViewWithTag<View>("Delete selected").performClick()
            capture(a.window.decorView,8)
            a.window.decorView.findViewWithTag<View>("Undo").performClick()
            a.addTimer()
            capture(a.window.decorView,5)
            a.back()
            a.store.createTimer(720000,"Pasta")
            a.store.createTimer(240000,"Coffee")
            a.switchTab(2)
            capture(a.window.decorView,11)
            a.store.start(1000,"Coffee")
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            a.store.fire()
            Robolectric.buildActivity(RingActivity::class.java).setup().use { ring ->
                capture(ring.get().window.decorView,7)
            }
        }
    }
}
