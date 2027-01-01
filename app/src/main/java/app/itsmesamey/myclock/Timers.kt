package app.itsmesamey.myclock

import android.text.format.DateFormat
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import smallthingz.ui.components.NativeDeterminateLinearProgress
import smallthingz.ui.components.NativeDurationWheelView
import smallthingz.ui.components.NativeGroupLayout
import smallthingz.ui.text.NativeTypographyRole
import java.util.Date

private fun countdownText(seconds: Long): String {
    val clock = "%02d:%02d".format(seconds / 60 % 60, seconds % 60)
    return if (seconds < 3600) clock else "${seconds / 3600}:$clock"
}

private fun ClockActivity.presets(select: (Int) -> Unit): LinearLayout {
    val buttons = listOf(1, 3, 5, 10, 15, 25).map { minutes ->
        ui.command("${minutes}m") { select(minutes) }.apply { contentDescription = "$minutes min" }
    }
    val width = dp(minOf(620, resources.configuration.screenWidthDp) - 32)
    val cell = buttons.maxOf { it.preferredWidth(false) }
    val columns = listOf(6, 3, 2).firstOrNull { it * cell <= width } ?: 1
    return stack(*buttons.chunked(columns).map { row ->
        LinearLayout(this).apply {
            for (preset in row) addView(preset, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
    }.toTypedArray(), gap = 0)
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
    for (timer in timers) {
        val ready = !timer.running && timer.left == timer.duration
        val title = listOfNotNull(
            timer.label.takeIf { it.isNotBlank() },
            if (timer.running) "Ends ${time.format(Date(timer.wallEnd))}" else null
        ).joinToString(" · ")
        val remaining = digits("", if (single) 76 else 44)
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
            if (title.isNotEmpty()) addView(ui.text(title, NativeTypographyRole.BODY_MEDIUM, muted=true), -1, -2)
            addView(remaining,-1,-2)
            if (progress != null) addView(progress,-1,-2)
            setPaddingRelative(dp(18),dp(14),dp(if (selecting) 56 else 18),dp(14))
        }
        val card = itemSection(readout).apply { tag=timer.id }
        if (!selecting) {
            val toggle = playControl(action, timer.running) {
                if (timer.running) store.pause(timer.id) else store.resume(timer.id)
            }
            val controls = if (ready) toggle else line(ui.command("Reset") { store.reset(timer.id) },toggle)
            if (!single) {
                card.addRow(stack(controls).apply { setPadding(dp(12),0,dp(12),dp(12)) })
            } else {
                add(selectable(card,timer.id,description),16)
                timerSpace(1f)
                add(controls,16)
                continue
            }
        }
        add(selectable(card,timer.id,description),12)
    }
    if (single && selecting) timerSpace(2f)
}

fun ClockActivity.addTimer() = page("New timer") { timerEditor() }

private fun ClockActivity.timerEditor() {
    var seconds = 300
    var moving = false
    val name = ui.appearance.joinedFields.createField(this, ui.colors, "Timer name").apply {
        editor.tag = "Timer name"
        editor.setSingleLine(true)
        editor.imeOptions = EditorInfo.IME_ACTION_DONE
    }
    val create = ui.command("Create timer", true) {
        if (moving || seconds <= 0) return@command
        hideKeyboard()
        store.createTimer(seconds * 1000L, name.editor.text.toString().trim())
        finishTimerCreation()
    }.apply {
        tag = "Create timer"
        minimumHeight = dp(56)
    }
    fun validate() = create.bind("Create timer", !moving && seconds > 0, ui.colors.buttonPalette)
    val wheel = NativeDurationWheelView(this).apply {
        setAppearance(ui.appearance.durationWheel.copy(
            profileWidthFraction=0f, profileGapDp=0f, heightDp=184f, radiusDp=68f, rowDp=52f,
            valueSp=38f / resources.configuration.fontScale.coerceAtLeast(1f)), ui.colors)
        setAccessibilityLabel("Timer duration")
        setMaximumDurationSeconds(359999.0)
        setDurationSeconds(seconds.toDouble())
        onDurationChanged = { seconds = it; validate() }
        onInteractionStart = { moving = true; validate() }
        onInteractionEnd = { moving = false; validate() }
    }
    wheel.tag = "Duration"
    val choices = presets { minutes ->
        if (moving) return@presets
        seconds = minutes * 60
        wheel.setDurationSeconds(seconds.toDouble())
        validate()
    }
    body.setPadding(dp(16),dp(8),dp(16),controlInset())
    timerSpace(4f)
    add(itemSection(wheel, choices).apply {
        addRow(name, NativeGroupLayout.LayoutParams(-1, -2).apply { dividerTop = true })
    }, 0)
    timerSpace(1f)
    add(create, 20)
}
