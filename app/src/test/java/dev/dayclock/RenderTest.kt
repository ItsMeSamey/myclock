package dev.dayclock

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
            val add = a.window.decorView.findViewWithTag<View>("Add alarm")
            val settings = a.window.decorView.findViewWithTag<View>("Alarm settings")
            assertEquals(a.dp(48),add.width)
            assertEquals(add.width,settings.width)
            assertEquals(add.height,settings.height)
            assertTrue(add.performClick())
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            capture(a.window.decorView,10)
            a.back()
            a.editAlarm(a.store.alarms.first())
            a.expandedCard!!.findViewWithTag<View>("Delete").performClick()
            capture(a.window.decorView,8)
            a.window.decorView.findViewWithTag<View>("Undo").performClick()
            a.addTimer()
            capture(a.window.decorView,5)
            a.back()
            a.store.start(1000,"Coffee")
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            a.store.fire()
            Robolectric.buildActivity(RingActivity::class.java).setup().use { ring ->
                capture(ring.get().window.decorView,7)
            }
        }
    }
}
