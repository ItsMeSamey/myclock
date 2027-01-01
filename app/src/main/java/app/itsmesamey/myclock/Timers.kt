package app.itsmesamey.myclock

import android.view.Gravity
import android.view.Choreographer
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageButton
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ColorDrawable
import android.content.res.ColorStateList
import smallthingz.ui.icons.MaterialRoundedIconDrawable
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
        val size = dp(72)
        fun control(label: String, icon: MaterialRoundedIcon, click: () -> Unit) = ImageButton(this).apply {
            tag = if (label == "Reset") label else "Playback"
            contentDescription = label
            background = RippleDrawable(ColorStateList.valueOf(ui.colors.onSurface and 0xffffff or 0x26000000),
                null, ColorDrawable(android.graphics.Color.WHITE))
            setImageDrawable(MaterialRoundedIconDrawable(icon, resources.displayMetrics.density, ui.colors.onSurface))
            setPadding(dp(21), dp(21), dp(21), dp(21))
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setOnClickListener { click() }
        }
        val row = LinearLayout(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                layoutDirection = resources.configuration.layoutDirection
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(if (selecting) 56 else 0), 0)
                if (!selecting) {
                    setOnClickListener { editTimer(timer) }
                    setOnLongClickListener { selectCard(timer.id); true }
                }
                addView(remaining, LinearLayout.LayoutParams(0, size, 1.25f))
                addView(name, LinearLayout.LayoutParams(0, size, 1f))
            }, LinearLayout.LayoutParams(0, size, 1f))
            if (!selecting) {
                if (!ready) addView(control("Reset", MaterialRoundedIcon.RestartAlt) {
                    store.reset(timer.id)
                }, size, size)
                val glyph = if (timer.running) MaterialRoundedIcon.Pause else MaterialRoundedIcon.PlayArrow
                addView(control(action, glyph) {
                    if (timer.running) store.pause(timer.id) else store.resume(timer.id)
                }, size, size)
            }
        }
        val slot = TimeSlot(row)
        val card = itemSection(slot).apply {
            tag = timer.id
            // The fill always retreats from the physical right. Content keeps the locale direction.
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            if (timerDraft == timer.id) {
                val arrow = ui.action(MaterialRoundedIcon.ArrowDropDown, "Collapse timer") { editTimer(timer) }
                val details = timerEditor(timer, slot, arrow) { updated ->
                    current = updated
                    name.text = updated.label
                    remaining.text = countdownText((updated.remaining() + 999) / 1000)
                }
                details.layoutDirection = resources.configuration.layoutDirection
                addRow(disclosure(details, arrow, slot, animateEditor))
            }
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
