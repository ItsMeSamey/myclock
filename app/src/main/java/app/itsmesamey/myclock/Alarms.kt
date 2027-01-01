package app.itsmesamey.myclock

import android.text.format.DateFormat
import androidx.lifecycle.lifecycleScope
import java.time.*
import java.time.format.TextStyle
import java.util.*
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import smallthingz.ui.icons.MaterialRoundedIcon
import android.widget.ImageView
import smallthingz.ui.components.*
import java.time.format.DateTimeFormatter

private val weekdays = DayOfWeek.values()
private val presets = mapOf(0 to "Once", 31 to "Weekdays", 96 to "Weekends", 127 to "Every day")
fun repeatLabel(mask: Int): String {
    presets[mask]?.let { return it }
    fun DayOfWeek.chosen() = mask and bit() != 0
    fun DayOfWeek.short() = getDisplayName(TextStyle.SHORT, Locale.getDefault())
    return weekdays.filter { it.chosen() && (it == DayOfWeek.MONDAY || !it.minus(1).chosen()) }.joinToString(", ") { start ->
        var end = start
        while (end != DayOfWeek.SUNDAY && end.plus(1).chosen()) end = end.plus(1)
        when (end) {
            start -> start.short()
            start.plus(1) -> "${start.short()}, ${end.short()}"
            else -> "${start.short()} to ${end.short()}"
        }
    }
}

fun ClockActivity.time(a: Alarm): String {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(),if (DateFormat.is24HourFormat(this)) "Hm" else "hm")
    return LocalTime.of(a.hour,a.minute).format(DateTimeFormatter.ofPattern(pattern))
}

internal fun alarmCountdown(target: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = (target - now).coerceAtLeast(0).let { (it + 59_999) / 60_000 }
    val day = DateFormat.format("EEE", target)
    return "%s, %dd %02d:%02d".format(day, minutes / 1440, minutes / 60 % 24, minutes % 60)
}

fun ClockActivity.whenDue(target: Long) = dueDay(target) + " · " + DateFormat.getTimeFormat(this).format(Date(target))

fun dueDay(target: Long): String {
    val date = Instant.ofEpochMilli(target).atZone(ZoneId.systemDefault()).toLocalDate()
    return when(date) {
        LocalDate.now() -> "Today"
        LocalDate.now().plusDays(1) -> "Tomorrow"
        else -> DateFormat.format("EEE, MMM d",target).toString()
    }
}


internal fun ClockActivity.alarmHeader(content: View, expanded: Boolean, click: () -> Unit) = LinearLayout(this).apply {
    addView(content,LinearLayout.LayoutParams(0,-2,1f))
    val arrow = ui.action(MaterialRoundedIcon.ArrowDropDown,if (expanded) "Collapse alarm" else "Expand alarm",click=click)
    arrow.bindStyle(ui.appearance.toolbars.action.copy(sizeDp=52f,glyphDp=42f))
    arrow.accessibilityAction.tag = if (expanded) "Done" else "Open dropdown"
    if (expanded) {
        arrow.rotation = 180f
    }
    addView(arrow,LinearLayout.LayoutParams(dp(52),dp(52)).apply { topMargin=dp(22); marginEnd=dp(4) })
}

fun ClockActivity.alarms(preview: Boolean = false) {
    val previous = alarmActions.takeUnless { preview || selecting }
    val actions = mutableMapOf<String, String>()
    if (!preview && !selecting) alarmActions = actions
    val saved = store.alarms
    val unsaved = editing?.takeIf { draft -> saved.none { it.id == draft.id } }
    val all = (saved + listOfNotNull(unsaved?.let(store::previewEdit))).sortedBy { it.hour * 60 + it.minute }
    val next = all.filter { it.enabled }.minByOrNull { it.next }
    val draft = editing.takeUnless { selecting }
    if (all.isEmpty()) {
        val dial = Dial(ui.colors)
        val side = minOf(264,resources.configuration.screenHeightDp / 3)
        val face = ImageView(this).apply {
            setImageDrawable(dial)
            minimumHeight = dp(side)
        }
        val date = digits("",17,true).apply { gravity = Gravity.CENTER }
        tick {
            dial.time = LocalTime.now()
            val now = Date()
            date.text = DateFormat.format("EEEE, MMMM d",now)
        }
        add(face,24)
        add(date,0)
        return
    }
    if (next != null && !selecting) warnings()
    all.forEachIndexed { index, a ->
        val open = draft?.id == a.id
        fun toggleEditor() {
            if (open) closeEditor() else editAlarm(a, animate = true)
        }
        val value = time(a)
        val toggle = if (selecting) null else ui.toggle("", a.enabled) { enabled ->
            store.save((if (open) editing ?: a else a).copy(enabled = enabled))
        }.apply {
            contentDescription = "Alarm $value ${a.label}"
        }
        val title = digits("",36).apply {
            tag = "Expand ${a.id}"
            minimumHeight = dp(52)
            setOnClickListener { if (selecting) selectCard(a.id) else toggleEditor() }
            setOnLongClickListener { selectCard(a.id); true }
        }
        val slot = TimeSlot(title)
        val hint = digits("", 14, muted = true).apply {
            tag = "Time hint"
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val countdown = digits("", 14, muted = true).apply {
            tag = "Alarm countdown"
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val details = withEnd(hint, countdown).apply { layoutDirection = View.LAYOUT_DIRECTION_LTR }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(96)
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(16),dp(8),0,dp(8))
            addView(if (toggle == null) slot else withEnd(slot,toggle,dp(82)), -1,-2)
            addView(details,-1,-2)
            setOnClickListener { if (selecting) selectCard(a.id) else toggleEditor() }
        }
        fun refreshTime(alarm: Alarm) {
            val schedule = repeatLabel(alarm.days)
            val label = alarm.label.trim().takeUnless { it.isBlank() || it.equals(schedule.trimEnd('s'),true) }
            val heading = listOfNotNull(label, schedule.takeIf { open || alarm.days != 0 || !alarm.enabled }).joinToString(" · ")
            title.text = time(alarm).clockFace(.43f)
            hint.text = heading
            countdown.visibility = if (alarm.enabled) View.VISIBLE else View.GONE
            if (alarm.enabled) countdown.text = alarmCountdown(alarm.next)
        }
        row.setOnLongClickListener { selectCard(a.id); true }
        if (!open && a.enabled) tick(60_000) { refreshTime(a) } else refreshTime(a)
        val action = when {
            selecting -> null
            a.snoozed -> "Cancel snooze  ·  " + DateFormat.getTimeFormat(this).format(Date(a.next))
            a.skipDate.isNotEmpty() -> "Undo skip  ·  " + LocalDate.parse(a.skipDate).format(DateTimeFormatter.ofPattern("EEE, MMM d"))
            a.days != 0 && a == next -> "Skip next"
            else -> null
        }
        if (action != null) actions[a.id] = action
        val old = previous?.get(a.id)
        val extras = (action ?: old)?.let { label ->
            val button = ui.command(label) {
                when {
                    action == null -> Unit
                    a.snoozed -> store.cancelSnooze(a.id)
                    a.skipDate.isNotEmpty() -> store.undoSkip(a.id)
                    else -> store.skip(a.id)
                }
            }
            when {
                previous == null || old == action -> button
                old == null || action == null -> {
                    if (action == null) button.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    ui.expansion(lifecycleScope, old != null) { button }.apply { visible(action != null) }
                }
                else -> button.apply {
                    alpha = 0f
                    animate().alpha(1f).setDuration(220).start()
                }
            }
        }
        val header = if (selecting) withEnd(row,View(this),dp(48)) else alarmHeader(row,open,::toggleEditor)
        val card = if (selecting || extras == null) itemSection(header) else itemSection(header,extras)
        if (open) {
            val arrow = (header as android.widget.LinearLayout).getChildAt(1)
            addEditor(requireNotNull(draft), card, arrow, slot, ::refreshTime)
        }
        card.apply {
            if (a.id == savedId) {
                savedId = null
                tag = "Saved alarm"
                post { announceForAccessibility("Alarm saved") }
            }
        }
        addItem(card,a.id,"Alarm $value ${a.label}", index, all.size)
    }
}
