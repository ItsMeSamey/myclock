package app.itsmesamey.myclock

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import smallthingz.ui.components.*
import smallthingz.ui.text.NativeTypographyRole

data class DeletedItems(val alarms: List<Alarm>, val timers: List<Countdown>) : java.io.Serializable {
    val count get() = alarms.size + timers.size
}

fun ClockActivity.undoBar(tab: Int): View? {
    val batch = deleted ?: return null
    if ((tab == 0) != batch.alarms.isNotEmpty()) return null
    val left = undoUntil - SystemClock.elapsedRealtime()
    if (left <= 0) { deleted = null; return null }
    val undo = ui.command("Undo") {
        deleted = null
        store.restoreDeleted(batch)
    }
    undo.tag = "Undo"
    val label = batch.alarms.singleOrNull()?.let { time(it) }
        ?: batch.timers.singleOrNull()?.label?.ifBlank { "timer" }
        ?: "${batch.count} " + if (tab == 0) "alarms" else "timers"
    val row = ui.row("Deleted $label",accessory=undo)
    row.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    return ui.group(row).apply {
        postDelayed({
            if (deleted === batch && isAttachedToWindow) {
                deleted = null
                visibility = View.GONE
            }
        },left)
    }
}

private fun ClockActivity.timeColumn(hours: Boolean, full: Boolean, initial: Int, changed: (Int) -> Unit): View {
    val label = if (hours) "Hour" else "Minute"
    val unit = if (hours) 3600 else 60
    val count = if (!hours) 60 else if (full) 24 else 12
    val style = ui.appearance.durationWheel.copy(heightDp=112f, radiusDp=50f, faceVisibleLimit=1.5f, faceEdgeFadeSpan=.85f, valueSp=32f / resources.configuration.fontScale.coerceAtLeast(1f))
    var value = initial % count
    return NativeDurationWheelView(this,style).apply {
        tag = label
        isFocusable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        setAppearance(style,ui.colors)
        setAccessibilityLabel(label)
        setClockColumn(hours)
        setTwelveHourClock(!full && hours)
        setMaximumDurationSeconds((count-1)*unit.toDouble())
        setDurationSeconds(value*unit.toDouble())
        onInteractionStart = { hideKeyboard() }
        onDurationChanged = {
            value = it / unit
            changed(value)
        }
        fun step(delta: Int): Boolean {
            value = Math.floorMod(value+delta,count)
            setDurationSeconds(value*unit.toDouble())
            changed(value)
            announceForAccessibility(contentDescription)
            return true
        }
        setOnKeyListener { _, key, event ->
            event.action == android.view.KeyEvent.ACTION_DOWN && when (key) {
                android.view.KeyEvent.KEYCODE_DPAD_UP -> step(-1)
                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> step(1)
                else -> false
            }
        }
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host,info)
                info.className = "android.widget.NumberPicker"
                info.isScrollable = true
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            }
            override fun performAccessibilityAction(host: View, action: Int, args: android.os.Bundle?) = when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> step(1)
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> step(-1)
                else -> super.performAccessibilityAction(host,action,args)
            }
        }
    }
}

fun ClockActivity.addEditor(initial: Alarm, index: Int = 0, count: Int = 1) {
    var draft = initial
    val full = DateFormat.is24HourFormat(this)
    val hint = ui.text("",NativeTypographyRole.BODY_MEDIUM,singleLine=false,muted=true).apply {
        tag = "Time hint"
        setPadding(dp(16),0,dp(16),dp(8))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    fun preview() {
        val alarm = store.previewEdit(draft)
        hint.setText(when {
            !alarm.enabled -> "Alarm is off"
            alarm.snoozed -> "Snoozed until " + DateFormat.getTimeFormat(this).format(java.util.Date(alarm.next))
            else -> dueDay(alarm.next) + " · In " + until(alarm.next)
        })
    }
    fun change(next: Alarm, commit: Boolean = true) {
        draft = next
        if (commit) updateAlarm(next) else editing = next
        preview()
    }
    val clock = LinearLayout(this).apply {
        setOnLongClickListener { selectCard(draft.id); true }
        gravity = Gravity.CENTER
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        addView(timeColumn(true,full,draft.hour) {
            change(draft.copy(hour=if (full) it else it + draft.hour/12*12))
        },LinearLayout.LayoutParams(0,-2,1f))
        addView(ui.text(":",NativeTypographyRole.HEADLINE_LARGE))
        addView(timeColumn(false,full,draft.minute) { change(draft.copy(minute=it)) },LinearLayout.LayoutParams(0,-2,1f))
        if (!full) {
            val choice = NativeSegmentedChoice(context,ui.colors.settingsControls,
                NativeChoiceStyle(radiusDp=0f,horizontalPaddingDp=0f,verticalPaddingDp=2f,textSizeSp=13f,outlined=false),
                gapDp=0f,fixedColumns=1,maxColumns=1,movingSelectionBackground=true)
            choice.tag = "Period"
            leases.add(choice)
            choice.bind(listOf(NativeChoice("0","AM"),NativeChoice("1","PM")),(draft.hour/12).toString())
            choice.onSelectionChange = { change(draft.copy(hour=draft.hour%12+it.toInt()*12)) }
            repeat(choice.childCount) { i ->
                choice.getChildAt(i).apply { minimumHeight=dp(40); (this as NativeChip).minHeight=minimumHeight }
            }
            val shell=ui.appearance.groupSurfaces.settingsGroup.copy(cornerRadiusDp=10f,outlined=true)
            addView(shell.create(context).apply {
                shell.bindImmediately(this,ui.colors)
                addRow(choice)
            },LinearLayout.LayoutParams(dp(48),-2).apply { marginEnd=dp(8) })
        }
    }
    tick(60_000,::preview)
    val days = repeatDays(draft.days) { mask, commit -> change(draft.copy(days=mask),commit) }.apply {
        setPadding(dp(8),dp(6),dp(8),dp(6))
    }
    val label = ui.appearance.joinedFields.createField(this,ui.colors,"Alarm name").apply {
        editor.tag = "Name"
        editor.setSingleLine(true)
        editor.imeOptions = EditorInfo.IME_ACTION_DONE
        editor.setText(draft.label)
        editor.doAfterTextChanged { change(draft.copy(label=it.toString())) }
    }
    val sound = ui.row("Sound")
    fun soundUri() = draft.sound.takeIf(String::isNotEmpty)?.let(Uri::parse)
    val picker = activityResultRegistry.register("sound-${draft.id}",ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = it.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            change(draft.copy(sound=uri?.toString().orEmpty()))
            sound.valueView.text = uri?.let { runCatching { RingtoneManager.getRingtone(this,it)?.getTitle(this) }.getOrNull() } ?: "Default"
        }
    }
    leases.add(AutoCloseable { picker.unregister() })
    val title = soundUri()?.let { runCatching { RingtoneManager.getRingtone(this,it)?.getTitle(this) }.getOrNull() }
    sound.bind("Sound",value=title ?: "Default") {
        hideKeyboard()
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,soundUri() ?: android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI)
        runCatching { picker.launch(intent) }.onFailure { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
    }
    val details = stack(hint,days,label,sound,gap=0)
    val wrap = ui.expansion(lifecycleScope,!animateEditor) { details }
    editorDetails = wrap
    val header = alarmHeader(clock,true,::closeEditor)
    val editor = itemSection(header,wrap)
    wrap.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        val fraction = (wrap.height.toFloat() / details.height.coerceAtLeast(1)).coerceIn(0f,1f)
        header.getChildAt(1).rotation = 180f * fraction
        details.translationY = -dp(18) * (1f - fraction)
    }
    editor.setOnLongClickListener { selectCard(draft.id); true }
    hint.setOnLongClickListener { selectCard(draft.id); true }
    expandedCard = editor
    addItem(editor, draft.id, "Alarm", index, count)
    if (animateEditor) wrap.visible(true)
}
