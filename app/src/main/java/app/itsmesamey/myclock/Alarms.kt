package app.itsmesamey.myclock

import android.text.format.DateFormat
import java.time.*
import java.time.format.TextStyle
import java.util.*
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import smallthingz.ui.icons.MaterialRoundedIcon
import android.widget.ImageView
import smallthingz.ui.components.*
import java.time.format.DateTimeFormatter

private val weekdays = DayOfWeek.values()
private val presets = mapOf(0 to "Once", 31 to "Weekdays", 96 to "Weekends", 127 to "Every day")
fun repeatLabel(mask: Int) = presets[mask] ?: weekdays.filter { mask and it.bit() != 0 }
    .joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }

fun ClockActivity.time(a: Alarm): String {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(),if (DateFormat.is24HourFormat(this)) "Hm" else "hm")
    return LocalTime.of(a.hour,a.minute).format(DateTimeFormatter.ofPattern(pattern))
}

fun until(target: Long): String {
    val minutes = (target - System.currentTimeMillis() + 59_999) / 60_000
    if (minutes <= 0) return "0m"
    return listOfNotNull((minutes / 1440).takeIf { it > 0 }?.let { "${it}d" },
        (minutes / 60 % 24).takeIf { it > 0 }?.let { "${it}h" },
        (minutes % 60).takeIf { it > 0 }?.let { "${it}m" }).joinToString(" ")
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

fun ClockActivity.alarms() {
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
        val schedule = repeatLabel(a.days)
        val label = a.label.trim().takeUnless { it.isBlank() || it.equals(schedule.trimEnd('s'),true) || it.equals(schedule,true) }
        val heading = listOfNotNull(label,schedule.takeIf { a.days != 0 || !a.enabled }).joinToString(" · ")
        val toggle = if (selecting) null else NativeToggleRow(this,View(this),null,NativeMaterialSwitchView(this,ui.colors,a.enabled)) { enabled ->
            if (open) updateAlarm((editing ?: a).copy(enabled = enabled)) else store.save(a.copy(enabled = enabled))
        }.apply {
            contentDescription = "Alarm $value ${a.label}"
            bindToggle(a.enabled,true,ui.colors)
            leases.add(this)
        }
        val row = NativeSettingsRow(this,ui.colors.settingsControls,NativeSettingsRowStyle(titleSizeSp=36f,minHeightDp=96f,endPaddingDp=0f,minTextWidthDp=88f)).apply {
            tag = "Expand ${a.id}"
            titleView.maxLines = 1
            titleView.setAutoSizeTextTypeUniformWithConfiguration(16,36,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            detailView.maxLines = 3
            if (toggle != null) setAccessory(toggle,FrameLayout.LayoutParams(dp(80),-2))
        }
        fun refreshTime(alarm: Alarm) {
            val due = if (alarm.snoozed) "Snoozed" else dueDay(alarm.next)
            val detail = listOfNotNull(heading.takeIf { it.isNotEmpty() },
                if (alarm.enabled) "$due · In ${until(alarm.next).replace(' ','\u00A0')}" else null).joinToString("\n")
            val title = time(alarm)
            row.bind(title.clockFace(.43f),detail) { if (selecting) selectCard(a.id) else toggleEditor() }
            row.contentDescription = "Edit $title, $detail"
        }
        row.setOnLongClickListener { selectCard(a.id); true }
        if (!open && a.enabled) tick(60_000) { refreshTime(a) } else refreshTime(a)
        val extras = when {
            a.snoozed -> ui.command("Cancel snooze  ·  " + DateFormat.getTimeFormat(this).format(Date(a.next))) {
                store.cancelSnooze(a.id)
            }
            a.skipDate.isNotEmpty() -> ui.command("Undo skip  ·  " + LocalDate.parse(a.skipDate).format(DateTimeFormatter.ofPattern("EEE, MMM d"))) {
                store.undoSkip(a.id)
            }
            a.days != 0 && a == next -> ui.command("Skip next") { store.skip(a.id) }
            else -> null
        }
        val header = if (selecting) withEnd(row,View(this),dp(48)) else alarmHeader(row,open,::toggleEditor)
        val card = if (selecting || extras == null) itemSection(header) else itemSection(header,extras)
        if (open) {
            val arrow = (header as android.widget.LinearLayout).getChildAt(1)
            addEditor(requireNotNull(draft), card, arrow, ::refreshTime)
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
