package dev.dayclock

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.SystemClock
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import smallthingz.ui.components.*
import smallthingz.ui.icons.MaterialRoundedIcon as Icon
import smallthingz.ui.text.NativeTypographyRole.*

fun ClockActivity.undoBar(): View? {
    val alarm = deleted ?: return null
    val left = undoUntil - SystemClock.elapsedRealtime()
    if (left <= 0) { deleted = null; return null }
    val undo = ui.command("Undo") {
        deleted = null
        store.restoreDeleted(alarm)
    }
    undo.tag = "Undo"
    val row = ui.row("Deleted ${time(alarm)}",accessory=undo)
    row.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    return ui.group(row).apply {
        postDelayed({
            if (deleted === alarm && isAttachedToWindow) {
                deleted = null
                visibility = View.GONE
            }
        },left)
    }
}

fun ClockActivity.addEditor(initial: Alarm, original: Alarm?) {
    var draft = initial
    val compact = resources.configuration.screenHeightDp < 740
    val full = DateFormat.is24HourFormat(this)
    val pending = pendingTime
    var period = pending?.get(2)?.toInt() ?: (draft.hour / 12)
    val hint = NativeText(this,ui.colors.settingsControls,NativeTextStyle(14f,weight=500),NativeTextRole.MUTED).apply {
        tag = "Time hint"
        gravity = Gravity.CENTER
        setPadding(dp(8),0,dp(8),dp(if (compact) 8 else 14))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val size = if (full) 74f else if (resources.configuration.screenWidthDp < 360) 48f else 64f
    val numbers = NativeTextStyle(sizeSp=size / resources.configuration.fontScale.coerceAtLeast(1f),
        weight=500,letterSpacing=-.045f)
    fun field(name: String, value: Int) = ui.field(name,false).apply {
        applyStyle(NativeTextFieldStyle(horizontalPaddingDp=0f,verticalPaddingDp=0f,
            textStyle=numbers,outlined=false,filled=false))
        gravity = if (name == "Hour") Gravity.END or Gravity.CENTER_VERTICAL else Gravity.START or Gravity.CENTER_VERTICAL
        setRawInputType(InputType.TYPE_CLASS_NUMBER)
        setHorizontallyScrolling(false)
        filters = arrayOf(android.text.InputFilter.LengthFilter(3))
        fontFeatureSettings = "tnum"
        maxLines = 1
        id = View.generateViewId()
        setText("%02d".format(value))
        setSelectAllOnFocus(true)
        tag = name
    }
    val hour = field("Hour",if (full) draft.hour else (draft.hour + 11) % 12 + 1)
    val minute = field("Minute",draft.minute)
    if (pending != null) {
        hour.setText(pending[0])
        minute.setText(pending[1])
    }
    val hours = if (full) 0..23 else 1..12
    fun CharSequence?.number(range: IntRange): Int? {
        if (this == null || length !in 1..2 || !all { it.isDigit() }) return null
        return toString().toIntOrNull()?.takeIf { it in range }
    }
    fun readTime(): Alarm? {
        val h = hour.text.number(hours) ?: return null
        val m = minute.text.number(0..59) ?: return null
        return draft.copy(hour = if (full) h else h % 12 + period * 12, minute = m)
    }
    val save = ui.command("Save",true) {
        draft = readTime() ?: return@command
        finishEdit()
        savedId = draft.id
        store.saveEdit(draft.copy(label=draft.label.trim()))
    }.apply { tag = "Save" }
    fun update() {
        val value = readTime()
        if (save.isEnabled != (value != null)) save.bind("Save",value != null,ui.colors.buttonPalette)
        if (value == null) {
            pendingTime = arrayOf(hour.text.toString(), minute.text.toString(), period.toString())
            editing = draft
            val warning = if (hour.text.number(hours) == null)
                if (full) "Hour must be 00 to 23" else "Hour must be 1 to 12"
            else "Minutes must be 00 to 59"
            if (hint.text.toString() != warning) hint.text = warning
            return
        }
        pendingTime = null
        draft = value
        editing = draft
        val preview = store.previewEdit(draft)
        val label = when {
            !preview.enabled -> "Alarm is off"
            preview.snoozed -> "Snoozed until " + DateFormat.getTimeFormat(this).format(java.util.Date(preview.next))
            else -> whenDue(preview.next).substringBefore("  ·") + "  ·  In " + until(preview.next)
        }
        if (hint.text.toString() != label) hint.text = label
    }
    hour.imeOptions = EditorInfo.IME_ACTION_NEXT
    hour.nextFocusForwardId = minute.id
    minute.imeOptions = EditorInfo.IME_ACTION_DONE
    fun focusTime() {
        val target = if (hour.text.number(hours) == null) hour else minute
        target.requestFocus()
        target.selectAll()
    }
    hour.setOnEditorActionListener { _, action, _ ->
        if (action != EditorInfo.IME_ACTION_NEXT) false else {
            focusTime()
            true
        }
    }
    minute.setOnEditorActionListener { _, action, _ ->
        if (action != EditorInfo.IME_ACTION_DONE) false else {
            if (readTime() == null) focusTime() else hideKeyboard()
            true
        }
    }
    hour.doAfterTextChanged {
        update()
        if (hour.hasFocus() && it?.length == 2 && it.number(hours) != null) focusTime()
    }
    minute.doAfterTextChanged { update() }
    val clock = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setPadding(dp(12),dp(if (compact) 5 else 12),dp(16),dp(4))
        val height = dp(if (compact) 88 else 102)
        addView(hour,LinearLayout.LayoutParams(0,height,1f))
        addView(NativeText(context,ui.colors.settingsControls,numbers).apply { text = ":"; setPadding(dp(4),0,dp(6),0) },-2,-2)
        addView(minute,LinearLayout.LayoutParams(0,height,1f))
        if (!full) {
            val options = listOf(NativeChoice("0","AM"),NativeChoice("1","PM"))
            val choice = NativeSegmentedChoice(context,ui.colors.settingsControls,
                NativeChoiceStyle(radiusDp=0f,outlined=false,horizontalPaddingDp=0f,minHeightDp=if (compact) 42f else 48f),
                gapDp=0f,fixedColumns=1,maxColumns=1)
            choice.tag = "Period"
            leases.add(choice)
            choice.bind(options,period.toString())
            choice.onSelectionChange = { period = it.toInt(); update() }
            addView(ui.group(choice),LinearLayout.LayoutParams(dp(70),-2).apply { marginStart=dp(6) })
        }
    }
    tick(15000) { update() }
    val days = repeatDays(draft.days) { draft = draft.copy(days=it); update() }.apply {
        setPadding(dp(12),dp(if (compact) 6 else 12),dp(12),dp(8))
    }
    val label = ui.appearance.joinedFields.createField(this,ui.colors,"Alarm name").apply {
        setPadding(0,dp(5),0,0)
        editor.tag = "Name"
        editor.setSingleLine(true)
        editor.imeOptions = EditorInfo.IME_ACTION_DONE
        editor.setText(draft.label)
        editor.doAfterTextChanged { draft = draft.copy(label=it.toString()); editing=draft }
    }
    val sound = ui.row("Sound")
    fun soundUri() = draft.sound.takeIf(String::isNotEmpty)?.let(Uri::parse)
    val picker = activityResultRegistry.register("sound-${draft.id}",ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = it.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            draft = draft.copy(sound=uri?.toString().orEmpty())
            editing = draft
            sound.valueView.text = uri?.let { runCatching { RingtoneManager.getRingtone(this,it)?.getTitle(this) }.getOrNull() } ?: "Default"
        }
    }
    leases.add(AutoCloseable { picker.unregister() })
    val title = soundUri()?.let { runCatching { RingtoneManager.getRingtone(this,it)?.getTitle(this) }.getOrNull() }
    sound.bind("Sound","Fades in over 60 seconds",value=title ?: "Default") {
        hideKeyboard()
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,soundUri() ?: android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI)
        runCatching { picker.launch(intent) }.onFailure { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
    }
    val vibrate = ui.toggle("Vibrate",draft.vibrate) { draft=draft.copy(vibrate=it); editing=draft }
    val snooze = choice("Snooze",draft.snoozeMinutes,1..60,{ "$it min" }) {
        draft=draft.copy(snoozeMinutes=it)
        editing=draft
    }
    val options = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(snooze,LinearLayout.LayoutParams(0,-2,.43f))
        addView(vibrate,LinearLayout.LayoutParams(0,-2,.57f))
    }
    val actions = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8),dp(8),dp(12),dp(8))
        if (original != null) {
            val remove = ui.action(Icon.Delete,"Delete alarm") {
                deleted = store.alarms.find { it.id == original.id }
                undoUntil = SystemClock.elapsedRealtime() + 10000
                finishEdit()
                store.delete(original.id)
            }
            remove.accessibilityAction.tag = "Delete"
            addView(remove,dp(52),dp(48))
        }
        addView(View(context),LinearLayout.LayoutParams(0,1,1f))
        addView(ui.command("Cancel") { closeEditor() }.apply { tag = "Cancel" },-2,dp(48))
        addView(save,dp(98),dp(48))
    }
    val editor = joined(stack(clock,hint,gap=0),days,label,sound,options,actions)
    val wrap = ui.expansion(lifecycleScope,!animateEditor) { editor }
    expandedCard = wrap
    add(wrap,10)
    if (animateEditor) wrap.visible(true)
}
