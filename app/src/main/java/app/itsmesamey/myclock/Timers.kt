package app.itsmesamey.myclock

import android.text.format.DateFormat
import android.view.Gravity
import android.widget.LinearLayout
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.components.NativeDeterminateLinearProgress
import smallthingz.ui.text.NativeTypographyRole
import java.util.Date

private fun countdownText(seconds: Long): String {
    val clock = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "${seconds / 3600}:$clock"
}

internal fun ClockActivity.timerSpace(weight: Float) {
    body.addView(android.widget.Space(this),LinearLayout.LayoutParams(-1,0,weight))
}

fun ClockActivity.timers() {
    val timers = store.timers.asReversed()
    if (timers.isEmpty()) {
        timerEditor()
        return
    }
    val time = DateFormat.getTimeFormat(this)
    val single = timers.size == 1
    if (single) timerSpace(2f)
    for ((index, timer) in timers.withIndex()) {
        val ready = !timer.running && timer.left == timer.duration
        val remaining = digits("", if (single) 76 else 44).apply {
            gravity = Gravity.CENTER
            tag = "Time ${timer.id}"
            if (!selecting) {
                setOnClickListener { editTimer(timer) }
                setOnLongClickListener { selectCard(timer.id); true }
            }
        }
        val density = resources.displayMetrics.density
        val ink = ui.colors.primary
        val track = ui.colors.surfaceContainerHighest
        val progress = if (ready) null else NativeDeterminateLinearProgress(this, ink, track, density)
        var shown = -1L
        fun display() {
            val left = timer.remaining()
            val seconds = (left + 999) / 1000
            if (shown != seconds) {
                remaining.text = countdownText(seconds)
                shown = seconds
            }
            val fraction = left.toFloat() / maxOf(timer.duration, timer.left)
            progress?.bind(fraction, ink, track, density, timer.end, left == 0L)
        }
        if (timer.running) tick(200, ::display) else display()
        val action = when {
            timer.running -> "Pause"
            ready -> "Start"
            else -> "Resume"
        }
        val description = timer.label.ifBlank { countdownText(timer.duration / 1000) }
        val readout = stack(gap=0).apply {
            setOnLongClickListener { selectCard(timer.id); true }
            if (timer.label.isNotBlank()) addView(ui.text(timer.label, NativeTypographyRole.TITLE_LARGE).apply {
                gravity = Gravity.CENTER
            }, -1, -2)
            addView(remaining, -1, -2)
            if (timer.running) addView(ui.text("Ends ${time.format(Date(timer.wallEnd))}",
                NativeTypographyRole.BODY_MEDIUM, muted = true).apply { gravity = Gravity.CENTER }, -1, -2)
            if (progress != null) addView(progress, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(10) })
            setPaddingRelative(dp(16),dp(16),dp(if (selecting) 56 else 16),dp(12))
        }
        val card = itemSection(readout).apply { tag=timer.id }
        if (!selecting) {
            val glyph = if (timer.running) MaterialRoundedIcon.Pause else MaterialRoundedIcon.PlayArrow
            val toggle = roundControl(action, glyph, primary = true) {
                if (timer.running) store.pause(timer.id) else store.resume(timer.id)
            }
            val controls = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(16))
                if (!ready) addView(roundControl("Reset", MaterialRoundedIcon.RestartAlt) { store.reset(timer.id) })
                addView(toggle)
                if (!ready) addView(android.widget.Space(context), dp(56), 1)
            }
            if (single) {
                add(selectable(card, timer.id, description), 16)
                timerSpace(1f)
                add(controls, 16)
                continue
            }
            card.addRow(controls)
        }
        addItem(card, timer.id, description, index, timers.size)
    }
    if (single && selecting) timerSpace(2f)
}
