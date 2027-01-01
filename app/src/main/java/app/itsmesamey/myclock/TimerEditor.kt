package app.itsmesamey.myclock

import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import smallthingz.ui.components.NativeDurationWheelView
import androidx.core.widget.doAfterTextChanged

internal fun ClockActivity.editTimer(timer: Countdown) = editTimerRow(if (timerDraft == timer.id) null else timer.id)

internal fun ClockActivity.timerEditor(timer: Countdown, slot: TimeSlot, arrow: android.view.View, update: (Countdown) -> Unit): LinearLayout {
    val initial = ((timer.remaining() + 999) / 1000).toInt()
    val name = ui.appearance.joinedFields.createField(this, ui.colors, "Timer name").apply {
        editor.tag = "Timer name"
        editor.setSingleLine(true)
        editor.imeOptions = EditorInfo.IME_ACTION_DONE
        editor.setText(timer.label)
        editor.textSize = 20f
    }
    fun applyEdit(ms: Long?) {
        if (timerDraft != timer.id) return
        writeTimer { store.editTimer(timer.id, ms, name.editor.text.toString().trim()) }
        store.timers.find { it.id == timer.id }?.let(update)
    }
    name.editor.doAfterTextChanged { applyEdit(null) }
    val wheel = NativeDurationWheelView(this).apply {
        tag = "Duration"
        setAppearance(ui.appearance.durationWheel.copy(
            profileWidthFraction = 0f, profileGapDp = 0f, heightDp = 184f, radiusDp = 68f, rowDp = 52f,
            valueSp = 38f / resources.configuration.fontScale.coerceAtLeast(1f)), ui.colors)
        setAccessibilityLabel("Timer duration")
        setMaximumDurationSeconds(359999.0)
        setDurationSeconds(initial.toDouble())
        var moving = false
        var pending = initial
        var saved = initial
        fun settle() {
            if (pending == 0) {
                pending = saved
                setDurationSeconds(saved.toDouble())
            } else if (pending != saved) {
                saved = pending
                applyEdit(saved * 1000L)
            }
        }
        onInteractionStart = { moving = true; hideKeyboard() }
        onDurationChanged = { pending = it; if (!moving) settle() }
        onInteractionEnd = { moving = false; settle() }
    }
    slot.attachPicker(LinearLayout(this).apply {
        layoutDirection = resources.configuration.layoutDirection
        gravity = android.view.Gravity.CENTER_VERTICAL
        addView(wheel, LinearLayout.LayoutParams(0, -2, 1f))
        addView(arrow, dp(48), dp(52))
    }, !animateEditor)
    return stack(name, gap = 0).apply {
        setPadding(dp(12), 0, dp(12), dp(8))
    }
}
