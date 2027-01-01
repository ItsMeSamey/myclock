package app.itsmesamey.myclock

import android.graphics.Canvas
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import smallthingz.ui.components.*
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlin.math.abs

internal fun DayOfWeek.bit() = 1 shl (value - 1)

internal fun ClockActivity.repeatDays(initial: Int, change: (Int, Boolean) -> Unit): View {
    val locale = resources.configuration.locales[0]
    val start = WeekFields.of(locale).firstDayOfWeek
    val days = List(7) { start.plus(it.toLong()) }
    var mask = initial
    val style = NativeChoiceStyle(horizontalPaddingDp=0f,outlined=false,animateSelection=false)
    val radius = style.radiusDp * resources.displayMetrics.density
    fun selected(index: Int) = index in days.indices && mask and days[index].bit() != 0
    val chips = days.mapIndexed { index, day ->
        NativeChip(this,ui.colors.settingsControls,style).apply {
            tag = day.name
            contentDescription = day.getDisplayName(TextStyle.FULL,locale)
            val short = day.getDisplayName(TextStyle.SHORT,locale)
            bind(if (locale.language == "en") short.take(2) else short,selected(index))
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            leases.add(this)
        }
    }
    val strip = object : LinearLayout(this) {
        private val shape = Path()
        private val fill = NativeForeground.foregroundDrawable(ui.colors.settingsSelection,ui.colors.settingsControls)
        override fun dispatchDraw(canvas: Canvas) {
            // One continuous library surface per run, with independent touch and accessibility targets.
            shape.rewind()
            for (i in chips.indices) {
                if (!selected(i) || selected(i-1)) continue
                var end = i
                while (selected(end+1)) end++
                val left = minOf(chips[i].left,chips[end].left)
                val right = maxOf(chips[i].right,chips[end].right)
                shape.addRoundRect(left.toFloat(),0f,right.toFloat(),height.toFloat(),radius,radius,Path.Direction.CW)
            }
            if (!shape.isEmpty) {
                val save = canvas.save()
                canvas.clipPath(shape)
                fill.setBounds(0,0,width,height)
                fill.draw(canvas)
                canvas.restoreToCount(save)
            }
            super.dispatchDraw(canvas)
        }
    }
    chips.forEach { strip.addView(it,LinearLayout.LayoutParams(0,dp(48),1f)) }
    fun select(value: Int, commit: Boolean = true) {
        mask = value
        chips.forEachIndexed { index, chip -> chip.bindChecked(selected(index)) }
        strip.invalidate()
        change(mask,commit)
    }
    chips.forEachIndexed { i, chip ->
        chip.onActivationRequest = { select(mask xor days[i].bit()); true }
    }
    val slop = ViewConfiguration.get(this).scaledTouchSlop
    val sweep = object : LinearLayout(this) {
        private var downX = 0f
        private var downY = 0f
        private var before = 0
        private var crossed = 0
        private var cancelled = false

        // Actual chip bounds also handle RTL and uneven column widths.
        private fun index(x: Float) = chips.indices.minBy { abs(chips[it].left + chips[it].right - 2*(x-strip.left)) }

        private fun cancelTap(e: MotionEvent) {
            val cancel = MotionEvent.obtain(e)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }

        private fun sample(e: MotionEvent, x: Float, y: Float) {
            if (cancelled) return
            if (crossed == 0) {
                val dx = abs(x - downX)
                val dy = abs(y - downY)
                if (maxOf(dx,dy) <= slop) return
                cancelTap(e)
                if (dy >= dx) {
                    cancelled = true
                    parent.requestDisallowInterceptTouchEvent(false)
                    return
                }
            }
            val start = index(downX)
            val end = index(x)
            for (i in minOf(start,end)..maxOf(start,end)) crossed = crossed or days[i].bit()
        }

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    downY = e.y
                    before = mask
                    crossed = 0
                    cancelled = false
                    parent.requestDisallowInterceptTouchEvent(true)
                    super.dispatchTouchEvent(e)
                    return true
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    if (!cancelled && crossed == 0) cancelTap(e)
                    if (crossed != 0 && mask != before) select(before,false)
                    cancelled = true
                    parent.requestDisallowInterceptTouchEvent(false)
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    if (cancelled) return true
                    for (i in 0 until e.historySize) sample(e,e.getHistoricalX(i),e.getHistoricalY(i))
                    sample(e,e.x,e.y)
                    if (e.actionMasked == MotionEvent.ACTION_UP) parent.requestDisallowInterceptTouchEvent(false)
                    val value = before xor crossed
                    if (crossed != 0 && value != mask) {
                        select(value,false)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    if (crossed != 0 && e.actionMasked == MotionEvent.ACTION_UP) change(mask,true)
                }
            }
            return cancelled || crossed != 0 || super.dispatchTouchEvent(e)
        }
    }
    sweep.tag = "Week"
    sweep.addView(strip,-1,-2)
    return sweep
}
