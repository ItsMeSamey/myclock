package app.itsmesamey.myclock

import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.text.InputFilter
import android.text.InputType
import androidx.core.widget.doAfterTextChanged

internal fun ClockActivity.editTimer(timer: Countdown) = editTimerRow(if (timerDraft == timer.id) null else timer.id)

internal fun ClockActivity.timerEditor(timer: Countdown, update: (Countdown) -> Unit): LinearLayout {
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
    val units = listOf("Hours", "Minutes", "Seconds")
    val fields = units.mapIndexed { index, unit ->
        ui.field(unit).apply {
            tag = unit
            hint = "00"
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(2))
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(6), dp(2), dp(6))
            textSize = 28f / resources.configuration.fontScale.coerceAtLeast(1f)
            minimumHeight = dp(54)
            setSelectAllOnFocus(true)
            imeOptions = if (index == 2) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
            setOnEditorActionListener { _, id, _ ->
                if (id == EditorInfo.IME_ACTION_DONE) { hideKeyboard(); true } else false
            }
        }
    }
    fun show(value: Int) {
        val parts = intArrayOf(value / 3600, value / 60 % 60, value % 60)
        fields.forEachIndexed { i, field -> field.setText(parts[i].toString().padStart(2, '0')) }
    }
    show(initial)
    fields.forEach { field ->
        field.doAfterTextChanged {
            val (h, m, s) = fields.map { it.text.toString().toIntOrNull() ?: 0 }
            val seconds = h * 3600 + m * 60 + s
            if (m < 60 && s < 60 && seconds > 0) applyEdit(seconds * 1000L)
        }
    }
    val duration = line(*fields.mapIndexed { i, field ->
        stack(digits(units[i], 15, true).apply { gravity = Gravity.CENTER }, field, gap = 6)
    }.toTypedArray()).apply { tag = "Duration" }
    return stack(duration, name, gap = 4).apply {
        setPadding(dp(12), 0, dp(12), dp(8))
        post { if (isAttachedToWindow) requestRectangleOnScreen(android.graphics.Rect(0,0,width,height),false) }
    }
}
