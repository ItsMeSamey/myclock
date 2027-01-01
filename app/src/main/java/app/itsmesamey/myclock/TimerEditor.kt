package app.itsmesamey.myclock

import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.text.InputFilter
import android.text.InputType
import androidx.core.widget.doAfterTextChanged

private fun ClockActivity.presets(select: (Int) -> Unit): LinearLayout {
    val buttons = listOf(1, 5, 10).map { minutes ->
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

fun ClockActivity.addTimer() = editTimerRow("")

internal fun ClockActivity.editTimer(timer: Countdown) = editTimerRow(if (timerDraft == timer.id) null else timer.id)

internal fun ClockActivity.timerEditor(timer: Countdown? = null): LinearLayout {
    val initial = timer?.let { ((it.remaining() + 999) / 1000).toInt() } ?: 300
    var seconds = initial

    val name = ui.appearance.joinedFields.createField(this, ui.colors, "Timer name").apply {
        editor.tag = "Timer name"
        editor.setSingleLine(true)
        editor.imeOptions = EditorInfo.IME_ACTION_DONE
        editor.setText(timer?.label.orEmpty())
        editor.textSize = 20f
    }
    val action = if (timer == null) "Create timer" else "Save timer"
    val save = ui.command(action, true) {
        if (seconds <= 0) return@command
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
    fun validate() {
        val (h, m, s) = fields.map { it.text.toString().toIntOrNull() ?: 0 }
        seconds = if (m < 60 && s < 60) h * 3600 + m * 60 + s else 0
        save.bind(action, seconds > 0, ui.colors.buttonPalette)
    }
    show(initial)
    fields.forEach { it.doAfterTextChanged { validate() } }
    validate()
    val duration = line(*fields.mapIndexed { i, field ->
        stack(digits(units[i], 15, true).apply { gravity = Gravity.CENTER }, field, gap = 6)
    }.toTypedArray()).apply { tag = "Duration" }
    val actions = if (timerDraft == null) save else line(ui.command("Cancel") { back() }, save)
    return stack(gap = 0).apply {
        setPadding(dp(12), dp(8), dp(12), dp(12))
        addView(duration, -1, -2)
        addView(name, -1, -2)
        if (timer == null) addView(presets { minutes ->
            hideKeyboard()
            show(minutes * 60)
            currentFocus?.clearFocus()
        }, -1, -2)
        addView(actions, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })
        if (timerDraft != null) post {
            if (isAttachedToWindow) requestRectangleOnScreen(android.graphics.Rect(0,0,width,height),false)
        }
    }
}
