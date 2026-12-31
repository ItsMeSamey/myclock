package dev.dayclock

import android.text.format.DateFormat
import smallthingz.ui.text.NativeTypographyRole.*
import java.time.*
import java.time.format.TextStyle
import java.util.*
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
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


fun ClockActivity.alarms() {
    val all = store.alarms.sortedBy { it.hour * 60 + it.minute }
    val next = all.filter { it.enabled }.minByOrNull { it.next }
    val draft = editing
    if (draft != null && all.none { it.id == draft.id }) addEditor(draft,null)
    if (hasDraft("")) add(ui.command("Resume draft") { editAlarm(animate=true) },8)
    if (all.isEmpty() && draft != null) return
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
    if (draft == null) {
        if (next != null) warnings()
    }
    all.forEach { a ->
        if (draft?.id == a.id) {
            addEditor(draft,a)
            return@forEach
        }
        val value = time(a)
        val title = digits(value,if(a==next) 48 else 40,!a.enabled).apply {
            text = value.clockFace(.43f)
            if (a==next) setTextColor(ui.colors.primary)
        }
        val schedule = repeatLabel(a.days)
        val name = if (hasDraft(a.id)) "Draft" else a.label.trim()
        val label = name.takeUnless { it.isBlank() || it.equals(schedule.trimEnd('s'),true) || it.equals(schedule,true) }
        val info = title.apply {
            tag = "Expand ${a.id}"
            contentDescription = listOfNotNull("Edit $value",label,schedule).joinToString(", ")
            setOnClickListener { editAlarm(a,animate=true) }
        }
        val toggle = NativeToggleRow(this,View(this),null,NativeMaterialSwitchView(this,ui.colors,a.enabled)) { enabled ->
            store.save(a.copy(enabled = enabled))
        }.apply {
            contentDescription = "Alarm $value ${a.label}"
            bindToggle(a.enabled,true,ui.colors)
            leases.add(this)
        }
        val open = ui.action(smallthingz.ui.icons.MaterialRoundedIcon.ArrowDropDown,"Expand $value") { editAlarm(a,animate=true) }
        val actions = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(toggle,dp(80),-2)
            addView(open,dp(44),dp(48))
        }
        val content = withEnd(info,actions)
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
        val heading = listOfNotNull(label,schedule.takeIf { a.days!=0 || !a.enabled }).joinToString("  ·  ")
        val caption = heading.takeIf { it.isNotEmpty() }?.let { ui.text(it,TITLE_MEDIUM,muted=!a.enabled) }
        caption?.setOnClickListener { editAlarm(a,animate=true) }
        val details = ui.text("",BODY_MEDIUM,singleLine=false,muted=true)
        if (a.enabled) tick(60_000) {
            val due=if(a.snoozed) "Snoozed" else dueDay(a.next)
            details.setText("$due  ·  In ${until(a.next)}")
        }
        details.setOnClickListener { editAlarm(a,animate=true) }
        val footer=if(extras==null) details else withEnd(details,extras)
        val card = stack(*listOfNotNull(caption,content,footer.takeIf { a.enabled }).toTypedArray(),gap=0).apply {
            if (a.id == savedId) {
                savedId = null
                tag = "Saved alarm"
                post { announceForAccessibility("Alarm saved") }
            }
            setPadding(dp(20),dp(16),dp(8),dp(if (extras == null) 18 else 8))
        }
        add(ui.group(card),10)
    }
}
