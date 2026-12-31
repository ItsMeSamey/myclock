package dev.dayclock

import android.view.*
import android.widget.LinearLayout
import smallthingz.ui.common.ScreenControls
import kotlin.math.abs
import kotlin.math.max

internal fun ScreenControls.snoozePad(commit: (Int)->Unit): View {
    val center = command("Snooze · $DEFAULT_SNOOZE min",true) { commit(DEFAULT_SNOOZE) }
    val context = center.context
    fun dp(n:Int) = (n*context.resources.displayMetrics.density).toInt()
    val choices = listOf(45,10,30,5).associateWith { minutes ->
        command(minutes.toString()) { commit(minutes) }.apply {
            tag="Snooze $minutes"
            bind(minutes.toString(),true,colors.surfaceContainerHigh,colors.onSurface)
            contentDescription="Snooze $minutes minutes"
        }
    }
    var active = 0
    fun highlight(next:Int) {
        if (active==next) return
        choices[active]?.bind(active.toString(),true,colors.surfaceContainerHigh,colors.onSurface)
        choices[next]?.bind(next.toString(),true,colors.primaryContainer,colors.onPrimaryContainer)
        if (next!=0) center.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        active=next
    }
    val threshold=max(dp(28),2*ViewConfiguration.get(context).scaledTouchSlop)
    var startX=0f
    var startY=0f
    var cancelled=false
    var dragged=false
    center.tag="Snooze 15"
    center.contentDescription="Snooze 15 minutes"
    center.setOnTouchListener { v,e ->
        fun stop() {
            v.parent.requestDisallowInterceptTouchEvent(false)
            v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
            highlight(0)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX=e.x
                startY=e.y
                cancelled=false
                dragged=false
                v.parent.requestDisallowInterceptTouchEvent(true)
                v.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start()
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                cancelled=true
                stop()
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!cancelled) {
                val dx=e.x-startX
                val dy=e.y-startY
                val next=when {
                    max(abs(dx),abs(dy))<threshold -> 0
                    abs(dx)>abs(dy) -> if (dx<0) 10 else 30
                    dy<0 -> 45
                    else -> 5
                }
                if (next!=0) dragged=true
                highlight(next)
                if (e.actionMasked==MotionEvent.ACTION_UP) {
                    stop()
                    if (next!=0) choices.getValue(next).performClick()
                    else if (!dragged) v.performClick()
                }
            }
        }
        true
    }
    return LinearLayout(context).apply {
        orientation=LinearLayout.VERTICAL
        layoutDirection=View.LAYOUT_DIRECTION_LTR
        gravity=Gravity.CENTER
        addView(choices.getValue(45),dp(60),dp(50))
        val middle=LinearLayout(context).apply {
            gravity=Gravity.CENTER
            addView(choices.getValue(10),dp(56),dp(54))
            addView(center,LinearLayout.LayoutParams(0,dp(72),1f).apply { setMargins(dp(6),0,dp(6),0) })
            addView(choices.getValue(30),dp(56),dp(54))
        }
        addView(middle,LinearLayout.LayoutParams(-1,-2).apply { setMargins(0,dp(10),0,dp(10)) })
        addView(choices.getValue(5),dp(60),dp(50))
    }
}
