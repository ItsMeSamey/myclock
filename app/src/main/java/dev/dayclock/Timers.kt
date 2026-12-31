package dev.dayclock

import android.text.format.DateFormat
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import smallthingz.ui.components.NativeDeterminateLinearProgress
import smallthingz.ui.components.NativeDurationWheelView
import smallthingz.ui.components.NativeDurationWheelStyle
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole
import java.util.Date

private fun countdownText(seconds: Long): String {
    val clock = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "${seconds / 3600}:$clock"
}

private fun ClockActivity.presets(select: (Int) -> Unit) {
    for (row in listOf(listOf(1, 3, 5), listOf(10, 15, 25))) {
        add(line(*row.map { minutes ->
            tonal("$minutes min") { select(minutes) }
        }.toTypedArray()), 10)
    }
}

fun ClockActivity.timers() {
    val timers = store.timers.asReversed()
    if (timers.isEmpty()) {
        timerEditor()
        return
    }
    val time = DateFormat.getTimeFormat(this)
    timers.forEachIndexed { index, timer ->
        val ready = !timer.running && (timer.left == timer.duration || timer.left == 0L)
        val status = when {
            timer.running -> "Ends ${time.format(Date(timer.wallEnd))}"
            ready -> "Ready"
            else -> "Paused"
        }
        val duration = countdownText(timer.duration / 1000)
        val title = timer.label.ifBlank { "$duration timer" }
        val remaining = digits("", if (index == 0) 76 else 46).apply { gravity = Gravity.CENTER }
        val density = resources.displayMetrics.density
        val ink = ui.colors.primary
        val track = ui.colors.primaryContainer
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
        val controls = line(
            ui.command("Reset", enabled = !ready) { store.reset(timer.id) },
            ui.command(action, filled = true) {
                if (timer.running) store.pause(timer.id) else store.resume(timer.id)
            },
            ui.command("+1 min") { store.extend(timer.id) }
        )
        val detail = if (timer.label.isBlank()) status else "$status · $duration"
        val remove = ui.action(MaterialRoundedIcon.Delete, "Delete $title") { store.delete(timer.id) }
        add(panel(ui.row(title, detail, remove), remaining, progress, controls))
    }
    add(ui.text("Quick start", NativeTypographyRole.TITLE_MEDIUM), 24)
    presets { store.start(it * 60_000L) }
}

fun ClockActivity.addTimer() = page("New timer") { timerEditor() }

private fun ClockActivity.timerEditor() {
    var seconds = 300
    val name = ui.field("Timer name (optional)")
    val start = ui.command("Start timer", filled = true) {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(name.windowToken, 0)
        store.start(seconds * 1000L, name.text.toString().trim())
        back()
    }
    var moving = false
    val wheel = NativeDurationWheelView(this).apply {
        setAppearance(NativeDurationWheelStyle.Default, ui.colors)
        setAccessibilityLabel("Timer duration")
        setMaximumDurationSeconds(359999.0)
        setDurationSeconds(seconds.toDouble())
        onDurationChanged = { seconds = it }
        onInteractionStart = {
            moving = true
            start.bind("Start timer", false, ui.colors.buttonPalette)
        }
        onInteractionEnd = {
            moving = false
            start.bind("Start timer", seconds > 0, ui.colors.buttonPalette)
        }
    }
    add(panel(ui.text("Hours, minutes, seconds", muted = true), wheel))
    add(name)
    add(start,18)
    add(ui.text("Presets", NativeTypographyRole.TITLE_MEDIUM), 24)
    presets { minutes ->
        if (moving) return@presets
        seconds = minutes * 60
        wheel.setDurationSeconds(seconds.toDouble())
        start.bind("Start timer", true, ui.colors.buttonPalette)
    }
}
