package dev.dayclock

import android.text.format.DateFormat
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import smallthingz.ui.components.NativeDeterminateLinearProgress
import smallthingz.ui.components.NativeDurationWheelView
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole
import java.util.Date

private fun countdownText(seconds: Long): String {
    val clock = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "${seconds / 3600}:$clock"
}

private fun ClockActivity.presets(select: (Int) -> Unit) {
    val buttons = listOf(1, 3, 5, 10, 15, 25).map { minutes ->
        ui.command("${minutes}m") { select(minutes) }.apply { contentDescription = "$minutes min" }
    }
    val width = dp(resources.configuration.screenWidthDp - 32)
    val cell = buttons.maxOf { it.preferredWidth(false) }
    val columns = listOf(6, 3, 2).firstOrNull { it * cell <= width } ?: 1
    for (row in buttons.chunked(columns)) {
        add(LinearLayout(this).apply {
            for (preset in row) addView(preset, LinearLayout.LayoutParams(0, dp(48), 1f))
        }, 0)
    }
}

private fun ClockActivity.timerSpace(weight: Float) {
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
    timers.forEachIndexed { index, timer ->
        val ready = !timer.running && (timer.left == timer.duration || timer.left == 0L)
        val title = listOfNotNull(
            timer.label.takeIf { it.isNotBlank() },
            when {
                timer.running -> "Ends ${time.format(Date(timer.wallEnd))}"
                !ready -> "Paused"
                else -> null
            }
        ).joinToString(" · ")
        val remaining = digits("", if (single) 76 else 44)
        val density = resources.displayMetrics.density
        val ink = ui.colors.primary
        val track = ui.colors.surfaceContainerHighest
        val progress = NativeDeterminateLinearProgress(this, ink, track, density)
        var shown = -1L
        fun display() {
            val left = timer.remaining()
            val seconds = (left + 999) / 1000
            if (shown != seconds) {
                remaining.text = countdownText(seconds)
                shown = seconds
            }
            val fraction = left.toFloat() / maxOf(timer.duration, timer.left)
            progress.bind(fraction, ink, track, density, timer.end, left == 0L)
        }
        if (timer.running) tick(200, ::display) else display()
        val action = when {
            timer.running -> "Pause"
            ready -> "Start"
            else -> "Resume"
        }
        val reset = ui.command("Reset", enabled = !ready) { store.reset(timer.id) }
        val toggle = playControl(action, timer.running) {
            if (timer.running) store.pause(timer.id) else store.resume(timer.id)
        }
        val extend = ui.command("+1 min") { store.extend(timer.id) }
        val cell = maxOf(reset.preferredWidth(false), toggle.preferredWidth(true), extend.preferredWidth(false))
        val controls = if (cell * 3 <= dp(resources.configuration.screenWidthDp - 48))
            line(reset, toggle, extend) else stack(toggle, line(reset, extend))
        val description = timer.label.ifBlank { countdownText(timer.duration / 1000) }
        val remove = ui.action(MaterialRoundedIcon.Delete, "Delete timer $description") { store.delete(timer.id) }
        val readout = if (title.isEmpty()) remaining else stack(
            ui.text(title, NativeTypographyRole.BODY_MEDIUM, muted = true), remaining, gap = 0)
        add(withEnd(readout, remove, dp(48)), if (index == 0) 16 else 28)
        add(progress, 8)
        if (single) {
            add(ui.text("Quick start", NativeTypographyRole.TITLE_MEDIUM), 32)
            presets { store.start(it * 60_000L) }
            timerSpace(1f)
        }
        add(controls.apply { gravity = Gravity.CENTER_VERTICAL }, 16)
    }
    if (single) return
    add(ui.text("Quick start", NativeTypographyRole.TITLE_MEDIUM), 32)
    presets { store.start(it * 60_000L) }
}

fun ClockActivity.addTimer() = page("New timer") { timerEditor() }

private fun ClockActivity.timerEditor() {
    var seconds = 300
    val name = ui.field("Name (optional)")
    val start = playControl("Start") {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(name.windowToken, 0)
        store.start(seconds * 1000L, name.text.toString().trim())
        back()
    }
    var moving = false
    val wheel = NativeDurationWheelView(this).apply {
        setAppearance(ui.appearance.durationWheel.copy(
            profileWidthFraction=0f, profileGapDp=0f, heightDp=184f, radiusDp=68f, rowDp=52f,
            valueSp=38f / resources.configuration.fontScale.coerceAtLeast(1f)), ui.colors)
        setAccessibilityLabel("Timer duration")
        setMaximumDurationSeconds(359999.0)
        setDurationSeconds(seconds.toDouble())
        onDurationChanged = { seconds = it }
        onInteractionStart = {
            moving = true
            start.bind("Start", false, ui.colors.buttonPalette)
        }
        onInteractionEnd = {
            moving = false
            start.bind("Start", seconds > 0, ui.colors.buttonPalette)
        }
    }
    wheel.tag = "Duration"
    body.setPadding(dp(16),dp(8),dp(16),controlInset())
    timerSpace(2.4f)
    add(wheel,0)
    presets { minutes ->
        if (moving) return@presets
        seconds = minutes * 60
        wheel.setDurationSeconds(seconds.toDouble())
        start.bind("Start", true, ui.colors.buttonPalette)
    }
    timerSpace(1f)
    add(name)
    add(start, 20)
}
