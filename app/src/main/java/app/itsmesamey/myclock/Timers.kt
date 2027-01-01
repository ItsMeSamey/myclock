package app.itsmesamey.myclock

import android.view.Gravity
import android.widget.LinearLayout
import smallthingz.ui.icons.MaterialRoundedIcon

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
    for ((index, timer) in timers.withIndex()) {
        val ready = !timer.running && timer.left == timer.duration
        val remaining = digits("", 32).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            minimumHeight = dp(52)
            tag = "Time ${timer.id}"
            if (!selecting) {
                setOnClickListener { editTimer(timer) }
                setOnLongClickListener { selectCard(timer.id); true }
            }
        }
        var shown = -1L
        fun display() {
            val left = timer.remaining()
            val seconds = (left + 999) / 1000
            if (shown != seconds) {
                remaining.text = countdownText(seconds)
                shown = seconds
            }
        }
        if (timer.running) tick(200, ::display) else display()
        val action = when {
            timer.running -> "Pause"
            ready -> "Start"
            else -> "Resume"
        }
        val description = timer.label.ifBlank { countdownText(timer.duration / 1000) }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(16), dp(10), dp(if (selecting) 56 else 12), dp(10))
            setOnLongClickListener { selectCard(timer.id); true }
            addView(remaining, LinearLayout.LayoutParams(0, -2, 1.25f))
            if (timer.label.isNotBlank()) {
                val name = digits(timer.label, 19).apply {
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPaddingRelative(dp(4), 0, dp(6), 0)
                }
                addView(name, LinearLayout.LayoutParams(0, -2, 1f))
            }
            if (!selecting) {
                if (!ready) addView(roundControl("Reset", MaterialRoundedIcon.RestartAlt, size = 48) {
                    store.reset(timer.id)
                })
                val glyph = if (timer.running) MaterialRoundedIcon.Pause else MaterialRoundedIcon.PlayArrow
                addView(roundControl(action, glyph, primary = true, size = 52) {
                    if (timer.running) store.pause(timer.id) else store.resume(timer.id)
                }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginStart = dp(8) })
            }
        }
        val card = itemSection(row).apply { tag = timer.id }
        addItem(card, timer.id, description, index, timers.size)
    }
}
