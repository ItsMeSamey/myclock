package dev.dayclock

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import smallthingz.ui.components.*
import smallthingz.ui.text.NativeTypographyRole
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import kotlin.math.abs

internal fun DayOfWeek.bit() = 1 shl (value - 1)

internal fun ClockActivity.repeatDays(initial: Int, change: (Int) -> Unit): View {
    val compact = resources.configuration.screenHeightDp < 740
    val locale = resources.configuration.locales[0]
    val start = WeekFields.of(locale).firstDayOfWeek
    val days = List(7) { start.plus(it.toLong()) }
    val summary = ui.text("", NativeTypographyRole.BODY_MEDIUM, muted = true, singleLine = false)
    val style = NativeChoiceStyle(
        outlined = false, radiusDp = 0f, horizontalPaddingDp = 0f, minHeightDp = 48f,
        textStyle = NativeTextStyle(14f, weight = 500), selectedTextStyle = NativeTextStyle(14f, weight = 700)
    )
    val chips = days.map { day ->
        NativeChip(this,ui.colors.settingsControls,style).apply {
            tag = day.name
            contentDescription = day.getDisplayName(TextStyle.FULL,locale)
            val short = day.getDisplayName(TextStyle.SHORT,locale)
            bind(if (locale.language == "en") short.take(2) else short,initial and day.bit() != 0)
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            leases.add(this)
        }
    }
    var mask = initial
    fun select(value: Int) {
        mask = value
        chips.forEachIndexed { index, chip -> chip.bindChecked(mask and days[index].bit() != 0) }
        summary.setText(if (mask == 0) "Does not repeat" else repeatLabel(mask))
        change(mask)
    }
    chips.forEachIndexed { i, chip ->
        chip.onActivationRequest = { select(mask xor days[i].bit()); true }
    }
    val strip = ui.appearance.groupSurfaces.settingsChoices.create(this).apply {
        setRowOrientation(LinearLayout.HORIZONTAL)
        ui.appearance.groupSurfaces.settingsChoices.bindImmediately(this,ui.colors)
        chips.forEachIndexed { index, chip ->
            addRow(chip,NativeGroupLayout.LayoutParams(0,dp(50),1f).apply { dividerStart = index > 0 })
        }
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
                    if (crossed != 0 && mask != before) select(before)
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
                        select(value)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
            return cancelled || crossed != 0 || super.dispatchTouchEvent(e)
        }
    }
    sweep.tag = "Week"
    sweep.addView(strip,-1,-2)
    select(initial)
    if (compact) return sweep
    return stack(withEnd(ui.text("Repeat",NativeTypographyRole.TITLE_MEDIUM),summary),sweep,gap=10)
}
