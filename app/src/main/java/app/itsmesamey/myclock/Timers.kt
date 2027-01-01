package app.itsmesamey.myclock

import android.view.Gravity
import android.view.Choreographer
import android.view.View
import android.widget.LinearLayout
import smallthingz.ui.icons.MaterialRoundedIcon

private fun countdownText(seconds: Long): String {
    val clock = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "${seconds / 3600}:$clock"
}


fun ClockActivity.timers() {
    val timers = store.timers.asReversed()
    timerFills.keys.retainAll(timers.map { it.id }.toSet())
    if (timers.isEmpty()) {
        add(ui.row("Add timer") { addTimer() })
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
        val action = when {
            timer.running -> "Pause"
            ready -> "Start"
            else -> "Resume"
        }
        val description = timer.label.ifBlank { countdownText(timer.duration / 1000) }
        var current = timer
        val name = digits(timer.label, 18).apply {
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPaddingRelative(dp(4), 0, dp(4), 0)
        }
        val row = LinearLayout(this).apply {
            layoutDirection = resources.configuration.layoutDirection
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(16), dp(10), dp(if (selecting) 56 else 12), dp(10))
            setOnLongClickListener { selectCard(timer.id); true }
            addView(remaining, LinearLayout.LayoutParams(0, dp(52), 1.25f))
            addView(name, LinearLayout.LayoutParams(0, dp(52), 1f))
            if (!selecting) {
                if (ready) addView(android.widget.Space(context), dp(52), dp(52))
                else addView(roundControl("Reset", MaterialRoundedIcon.RestartAlt, size = 52) {
                    store.reset(timer.id)
                })
                val glyph = if (timer.running) MaterialRoundedIcon.Pause else MaterialRoundedIcon.PlayArrow
                addView(roundControl(action, glyph, primary = true, size = 52) {
                    if (timer.running) store.pause(timer.id) else store.resume(timer.id)
                }, LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginStart = dp(4) })
            }
        }
        val slot = TimeSlot(row)
        val header = LinearLayout(this).apply {
            layoutDirection = resources.configuration.layoutDirection
            gravity = Gravity.CENTER_VERTICAL
            addView(slot, LinearLayout.LayoutParams(0, -2, 1f))
            if (!selecting) {
                val open = timerDraft == timer.id
                addView(ui.action(MaterialRoundedIcon.ArrowDropDown, if (open) "Collapse timer" else "Expand timer") {
                    editTimer(timer)
                }.apply { rotation = if (open) 180f else 0f }, dp(48), dp(52))
            }
        }
        val card = itemSection(header).apply {
            tag = timer.id
            // The fill always retreats from the physical right. Content keeps the locale direction.
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            if (timerDraft == timer.id) addRow(disclosure(timerEditor(timer, slot) { updated ->
                current = updated
                name.text = updated.label
                remaining.text = countdownText((updated.remaining() + 999) / 1000)
            }.apply {
                layoutDirection = resources.configuration.layoutDirection
            }, header.getChildAt(1), slot, animateEditor))
        }
        val fill = androidx.core.graphics.ColorUtils.blendARGB(ui.colors.primaryContainer, android.graphics.Color.BLACK, 0.18f)
        val from = timerFills[timer.id]
        val transition = from != null && (if (ready) from > 0f else from == 0f && timer.running)
        val start = android.os.SystemClock.elapsedRealtime()
        var animating = transition
        var shown = -1L
        fun display(left: Long) {
            val seconds = (left + 999) / 1000
            if (seconds != shown) {
                remaining.text = countdownText(seconds)
                shown = seconds
            }
            val target = if (ready) 0f else left.toFloat() / maxOf(current.duration, current.left, 1L)
            val fraction = if (animating) {
                val t = ((android.os.SystemClock.elapsedRealtime() - start) / 240f).coerceAtMost(1f)
                animating = t < 1f
                target + (requireNotNull(from) - target) * (1f - t) * (1f - t)
            } else target
            timerFills[timer.id] = fraction
            if (!selecting) card.setBackgroundProgress(fraction, fill)
        }
        display(timer.remaining())
        if (timer.running || animating) {
            val frames = Choreographer.getInstance()
            val callback = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
                    val left = current.remaining()
                    if (card.isShown) display(left)
                    if (animating || (timer.running && left > 0)) frames.postFrameCallback(this)
                }
            }
            frames.postFrameCallback(callback)
            leases.add(AutoCloseable { frames.removeFrameCallback(callback) })
        }
        addItem(card, timer.id, description, index, timers.size)
    }
}
