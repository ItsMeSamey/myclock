package dev.dayclock

import android.text.format.DateFormat
import android.view.inputmethod.InputMethodManager
import smallthingz.ui.text.NativeTypographyRole
import java.util.Date

private fun countdownText(seconds: Long): String {
    val clock = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "${seconds / 3600}:$clock"
}

fun ClockActivity.timers() {
    add(ui.command("New timer", filled = true) { page("New timer") { newTimer() } })
    add(line(*listOf(1, 5, 10).map { minutes ->
        ui.command("$minutes min") { store.start(minutes * 60_000L) }
    }.toTypedArray()), 4)
    val time = DateFormat.getTimeFormat(this)
    for (timer in store.timers.asReversed()) {
        val ready = !timer.running && (timer.left == timer.duration || timer.left == 0L)
        val status = when {
            timer.running -> "Ends ${time.format(Date(timer.wallEnd))}"
            ready -> "Ready"
            else -> "Paused"
        }
        val duration = countdownText(timer.duration / 1000)
        val title = timer.label.ifBlank { "$duration timer" }
        fun secondsLeft() = (timer.remaining() + 999) / 1000
        var shown = secondsLeft()
        val remaining = ui.text(countdownText(shown), NativeTypographyRole.HEADLINE_MEDIUM)
        if (timer.running) tick(200) {
            val left = secondsLeft()
            if (left != shown) {
                shown = left
                remaining.setText(countdownText(left))
            }
        }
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
            ui.command("Delete") { store.delete(timer.id) }
        )
        val detail = if (timer.label.isBlank()) status else "$status · $duration"
        add(ui.group(ui.row(title, detail, remaining), controls))
    }
}

private fun ClockActivity.newTimer() {
    var hours = 0
    var minutes = 5
    var seconds = 0
    fun duration() = ((hours * 60 + minutes) * 60 + seconds) * 1000L
    val name = ui.field("Timer name (optional)")
    val start = ui.command("Start timer", filled = true) {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(name.windowToken, 0)
        store.start(duration(), name.text.toString().trim())
        back()
    }
    fun validate() = start.bind("Start timer", duration() > 0, ui.colors.buttonPalette)
    add(line(
        choice("Hours", hours, 0..99) { hours = it; validate() },
        choice("Min", minutes, 0..59) { minutes = it; validate() },
        choice("Sec", seconds, 0..59) { seconds = it; validate() }
    ))
    add(name)
    add(start, 20)
}
