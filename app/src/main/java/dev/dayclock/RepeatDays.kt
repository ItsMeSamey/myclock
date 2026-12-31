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
    val options = listOf(NativeChoice("0","Once"), NativeChoice("127","Daily"),
        NativeChoice("31","Weekdays"), NativeChoice("96","Weekends"))
    val presets = NativeSegmentedChoice(this,ui.colors.settingsControls,
        style.copy(radiusDp=18f, minHeightDp=40f, textSizeSp=12f,
            textStyle=NativeTextStyle(12f,weight=500),selectedTextStyle=NativeTextStyle(12f,weight=650)),
        gapDp=0f, maxColumns=4,singleRow=resources.configuration.fontScale <= 1.12f,
        movingSelectionBackground = true)
    presets.tag = "Presets"
    leases.add(presets)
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
        presets.bind(options,mask.toString())
        summary.setText(if (mask == 0) "Does not repeat" else repeatLabel(mask))
        change(mask)
    }
    presets.onSelectionRequest = { select(it.toInt()); true }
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
    // NativeChip handles taps, keyboard and accessibility. A drag sets or clears a range.
    val slop = ViewConfiguration.get(this).scaledTouchSlop
    val sweep = object : LinearLayout(this) {
        var origin = 0
        var before = 0
        var downX = 0f
        var downY = 0f
        var dragging = false
        fun index(at: Float): Int {
            val cell = (at * 7 / width.coerceAtLeast(1)).toInt().coerceIn(0,6)
            return if (layoutDirection == LAYOUT_DIRECTION_RTL) 6-cell else cell
        }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = false
                    downX = e.x
                    downY = e.y
                    origin = index(downX)
                    before = mask
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && abs(e.x-downX) > slop && abs(e.x-downX) > abs(e.y-downY)) {
                        dragging = true
                        parent.requestDisallowInterceptTouchEvent(true)
                        val cancel = MotionEvent.obtain(e)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                    if (dragging) {
                        val end = index(e.x)
                        val bits = (minOf(origin,end)..maxOf(origin,end)).sumOf { days[it].bit() }
                        val value = if (before and days[origin].bit() == 0) before or bits else before and bits.inv()
                        if (value != mask) {
                            select(value)
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    }
                }
                MotionEvent.ACTION_CANCEL -> if (dragging) select(before)
            }
            return dragging || super.dispatchTouchEvent(e)
        }
    }
    sweep.tag = "Week"
    sweep.addView(strip,-1,-2)
    select(initial)
    if (compact) return stack(sweep,presets,gap=2)
    return stack(withEnd(ui.text("Repeat",NativeTypographyRole.TITLE_MEDIUM),summary),
        sweep,presets,gap=10)
}
