package dev.dayclock

import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import smallthingz.ui.common.ScreenControls
import smallthingz.ui.components.NativeText
import smallthingz.ui.components.NativeTextStyle
import kotlin.math.abs
import kotlin.math.max

internal fun ScreenControls.snoozePad(commit: (Int) -> Unit): View {
    val center = command("", true) { commit(DEFAULT_SNOOZE) }
    val context = center.context
    val density = context.resources.displayMetrics.density
    fun dp(n: Int) = (n*density).toInt()
    val directions = linkedMapOf(45 to Gravity.TOP, 30 to Gravity.RIGHT, 5 to Gravity.BOTTOM, 10 to Gravity.LEFT)
    val choices = directions.keys.associateWith { minutes ->
        command(minutes.toString()) { commit(minutes) }.apply {
            tag = "Snooze $minutes"
            bind(minutes.toString(), true, colors.surfaceContainerHigh, colors.onSurface)
            contentDescription = "Snooze $minutes minutes"
        }
    }
    val compact = context.resources.configuration.run { screenHeightDp < 720 || screenWidthDp < 360 }
    val target = dp(if (compact) 52 else 60)
    val hub = dp(if (compact) 112 else 132)
    fun caption(label: String, size: Int, weight: Int) =
        NativeText(context,colors.pageControls,NativeTextStyle(weight = weight, letterSpacing = -.015f)).apply {
            text = label
            setTextColor(colors.onPrimary)
            gravity = Gravity.CENTER
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(12, size, 1, TypedValue.COMPLEX_UNIT_SP)
        }
    val duration = caption("$DEFAULT_SNOOZE min", if (compact) 23 else 26, 600)
    val captions = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(caption("Snooze", 15, 500), -1, dp(22))
        addView(duration, -1, dp(34))
    }
    var active = 0
    val pad = object : FrameLayout(context) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        override fun dispatchDraw(canvas: Canvas) {
            val radius = (width-target)/2f
            canvas.save()
            canvas.translate(width/2f,height/2f)
            repeat(60) { step ->
                if (step%15 == 0) {
                    val y = -(hub+width-2*target)/4f
                    pen.color = if (active == directions.keys.elementAt(step/15)) colors.primary else colors.onSurfaceVariant
                    pen.strokeWidth = 2*density
                    canvas.drawLine(-4*density,y+2*density,0f,y-2*density,pen)
                    canvas.drawLine(4*density,y+2*density,0f,y-2*density,pen)
                } else if (step%15 in 3..12) {
                    pen.color = colors.outlineVariant
                    pen.strokeWidth = 2*density
                    canvas.drawLine(0f,-radius,0f,-radius+if (step%5 == 0) 6*density else 2*density,pen)
                }
                canvas.rotate(6f)
            }
            canvas.restore()
            super.dispatchDraw(canvas)
        }
    }
    pad.layoutDirection = View.LAYOUT_DIRECTION_LTR
    pad.clipChildren = false
    for ((minutes, edge) in directions) {
        val position = if (edge == Gravity.TOP || edge == Gravity.BOTTOM)
            edge or Gravity.CENTER_HORIZONTAL else edge or Gravity.CENTER_VERTICAL
        pad.addView(choices.getValue(minutes), FrameLayout.LayoutParams(target,target,position))
    }
    pad.addView(center,FrameLayout.LayoutParams(hub,hub,Gravity.CENTER))
    pad.addView(captions,FrameLayout.LayoutParams(hub-dp(12),hub,Gravity.CENTER))

    fun highlight(next: Int) {
        if (active == next) return
        choices[active]?.apply {
            bind(active.toString(), true, colors.surfaceContainerHigh, colors.onSurface)
            animate().scaleX(1f).scaleY(1f).setDuration(110).start()
        }
        choices[next]?.apply {
            bind(next.toString(), true, colors.primary, colors.onPrimary)
            animate().scaleX(1.14f).scaleY(1.14f).setDuration(110).start()
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        active = next
        duration.text = "${if (next == 0) DEFAULT_SNOOZE else next} min"
        pad.invalidate()
    }
    val threshold = max(dp(28),2*ViewConfiguration.get(context).scaledTouchSlop)
    var startX = 0f
    var startY = 0f
    var cancelled = false
    var dragged = false
    center.tag = "Snooze $DEFAULT_SNOOZE"
    center.contentDescription = "Snooze $DEFAULT_SNOOZE minutes"
    center.setOnTouchListener { v,e ->
        fun press(down: Boolean) {
            v.parent?.requestDisallowInterceptTouchEvent(down)
            val scale = if (down) .94f else 1f
            v.animate().scaleX(scale).scaleY(scale).setDuration(100).start()
            if (!down) highlight(0)
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = e.x
                startY = e.y
                cancelled = false
                dragged = false
                press(true)
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                cancelled = true
                press(false)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (!cancelled) {
                val dx = e.x-startX
                val dy = e.y-startY
                val next = when {
                    max(abs(dx),abs(dy)) < threshold -> 0
                    abs(dx)>abs(dy) -> if (dx<0) 10 else 30
                    dy<0 -> 45
                    else -> 5
                }
                if (next != 0) dragged = true
                highlight(next)
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    press(false)
                    if (next != 0) choices.getValue(next).performClick()
                    else if (!dragged) v.performClick()
                }
            }
        }
        true
    }
    return pad
}
