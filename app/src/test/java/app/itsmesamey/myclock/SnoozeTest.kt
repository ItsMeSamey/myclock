package app.itsmesamey.myclock

import android.graphics.*
import android.view.View
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*
import java.io.File
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],qualifiers="en-rUS-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SnoozeTest {
    private fun gesture(dx:Int,dy:Int,minutes:Int,capture:Boolean=false) {
        val now=System.currentTimeMillis()
        val store=ClockStore(RuntimeEnvironment.getApplication()) { now }
        val alarm=Alarm(label="Wake up",hour=7)
        ClockStore(RuntimeEnvironment.getApplication()) {
            Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().atTime(6,59)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.also { early ->
            early.save(alarm)
            val due=early.alarms.single().next
            ClockStore(RuntimeEnvironment.getApplication()) { due }.fire()
        }
        Robolectric.buildActivity(RingActivity::class.java).setup().use { c ->
            val root=c.get().window.decorView
            val pad=root.findViewWithTag<View>("Snooze 15")
            val scale=root.resources.displayMetrics.density
            fun send(action:Int,x:Int=0,y:Int=0) {
                val event=MotionEvent.obtain(0,32,action,pad.width/2f+x*scale,pad.height/2f+y*scale,0)
                pad.dispatchTouchEvent(event)
                event.recycle()
            }
            if(capture) {
                val compact=root.resources.configuration.screenWidthDp<360
                val w=if(compact) 640 else 780
                val h=if(compact) 1280 else 1688
                root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                root.layout(0,0,w,h)
                val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                root.draw(Canvas(image))
                val file=File("build/screens/snooze$w.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                image.recycle()
            }
            send(MotionEvent.ACTION_DOWN)
            send(MotionEvent.ACTION_MOVE,88,0)
            send(MotionEvent.ACTION_CANCEL)
            assertTrue(store.ringing.contains(alarm.id))
            send(MotionEvent.ACTION_DOWN)
            send(MotionEvent.ACTION_MOVE,-80,0)
            send(MotionEvent.ACTION_UP)
            assertTrue(store.ringing.contains(alarm.id))
            send(MotionEvent.ACTION_DOWN)
            send(MotionEvent.ACTION_MOVE,dx,dy)
            assertTrue(store.ringing.contains(alarm.id))
            val before=System.currentTimeMillis()
            send(MotionEvent.ACTION_UP,dx,dy)
            assertTrue(store.ringing.isEmpty())
            assertTrue(store.alarms.single().next-minutes*60000L in before..System.currentTimeMillis())
        }
    }
    @Test fun tap()=gesture(0,0,15,true)
    @Test fun left()=gesture(-80,2,10)
    @Test fun right()=gesture(80,3,30)
    @Test fun up()=gesture(-4,-75,45)
    @Test @Config(qualifiers="en-rUS-w320dp-h640dp-xhdpi")
    fun down()=gesture(3,75,5,true)
}
