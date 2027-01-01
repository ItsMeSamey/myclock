package app.itsmesamey.myclock

import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import smallthingz.ui.components.NativeDurationWheelView
import smallthingz.ui.text.NativeTypographyRole

private fun ClockActivity.presets(select: (Int) -> Unit): LinearLayout {
    val buttons = listOf(1, 3, 5, 10, 15, 25).map { minutes ->
        tonal("${minutes}m") { select(minutes) }.apply { contentDescription = "$minutes min" }
    }
    val width = dp(minOf(620, resources.configuration.screenWidthDp) - 32)
    val cell = buttons.maxOf { it.preferredWidth(false) } + dp(8)
    val columns = listOf(3, 2).firstOrNull { it * cell <= width } ?: 1
    return stack(*buttons.chunked(columns).map { row ->
        LinearLayout(this).apply {
            row.forEachIndexed { i, preset ->
                addView(preset, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (i > 0) marginStart = dp(8) })
            }
        }
    }.toTypedArray(), gap = 8)
}

fun ClockActivity.addTimer() = page("New timer") { timerEditor() }

internal fun ClockActivity.editTimer(timer: Countdown) = page("Edit timer") { timerEditor(timer) }

internal fun ClockActivity.timerEditor(timer: Countdown? = null) {
    val initial = timer?.let { ((it.remaining() + 999) / 1000).toInt() } ?: 300
    var seconds = initial
    var moving = false
    val name = ui.appearance.joinedFields.createField(this, ui.colors, "Timer name").apply {
        editor.tag = "Timer name"
        editor.setSingleLine(true)
        editor.imeOptions = EditorInfo.IME_ACTION_DONE
        editor.setText(timer?.label.orEmpty())
        editor.textSize = 20f
    }
    val action = if (timer == null) "Create timer" else "Save timer"
    val save = ui.command(action, true) {
        if (moving || seconds <= 0) return@command
        val label = name.editor.text.toString().trim()
        val duration = seconds * 1000L
        if (timer == null) {
            hideKeyboard()
            store.createTimer(duration, label)
            finishTimerCreation()
        } else {
            store.editTimer(timer.id, duration.takeIf { seconds != initial }, label)
            back()
        }
    }.apply {
        tag = action
        minimumHeight = dp(56)
    }
    fun validate() = save.bind(action, !moving && seconds > 0, ui.colors.buttonPalette)
    val units = line(*listOf("Hours", "Minutes", "Seconds").map {
        ui.text(it, NativeTypographyRole.BODY_MEDIUM, muted = true).apply { gravity = Gravity.CENTER }
    }.toTypedArray()).apply { setPadding(0, dp(16), 0, 0) }
    val wheel = NativeDurationWheelView(this).apply {
        tag = "Duration"
        setAppearance(ui.appearance.durationWheel.copy(
            profileWidthFraction = 0f, profileGapDp = 0f, heightDp = 160f, radiusDp = 64f, rowDp = 52f,
            valueSp = 42f / resources.configuration.fontScale.coerceAtLeast(1f)), ui.colors)
        setAccessibilityLabel(if (timer != null && timer.left != timer.duration || timer?.running == true)
            "Time remaining" else "Timer duration")
        setMaximumDurationSeconds(359999.0)
        setDurationSeconds(seconds.toDouble())
        onDurationChanged = { seconds = it; validate() }
        onInteractionStart = { hideKeyboard(); moving = true; validate() }
        onInteractionEnd = { moving = false; validate() }
    }
    val choices = presets { minutes ->
        if (moving) return@presets
        seconds = minutes * 60
        wheel.setDurationSeconds(seconds.toDouble())
        validate()
    }
    validate()
    body.setPadding(dp(16), dp(8), dp(16), controlInset())
    timerSpace(2f)
    add(itemSection(name, stack(units, wheel, gap = 0)), 0)
    add(choices, 16)
    timerSpace(1f)
    add(save, 20)
}
