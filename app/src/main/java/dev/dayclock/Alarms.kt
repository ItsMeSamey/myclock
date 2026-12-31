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

fun ClockActivity.whenDue(target: Long): String {
    val date = Instant.ofEpochMilli(target).atZone(ZoneId.systemDefault()).toLocalDate()
    val day = when(date) {
        LocalDate.now() -> "Today"
        LocalDate.now().plusDays(1) -> "Tomorrow"
        else -> DateFormat.format("EEE, MMM d",target)
    }
    return "$day  ·  " + DateFormat.getTimeFormat(this).format(Date(target))
}

private fun ClockActivity.overview(next: Alarm?) {
    val label = ui.text(when {
        next == null -> "Local time"
        next.snoozed -> "Snoozed for"
        else -> "Next alarm in"
    },TITLE_MEDIUM)
    val big = digits("",46)
    val detail = ui.text("",BODY_MEDIUM,singleLine = false)
    val dial = Dial(ui.colors)
    val side = if (resources.configuration.screenWidthDp < 365) 90 else 116
    val face = ImageView(this).apply { setImageDrawable(dial); minimumHeight = dp(side) }
    val info = stack(label,big,detail,gap = 2)
    val card = panel(withEnd(info,face,dp(side)))
    ui.appearance.groupSurfaces.rangeBufferPill.copy(cornerRadiusDp = 26f,fillAlpha = .58f).bindImmediately(card,ui.colors)
    add(card,8)
    val format = DateFormat.getTimeFormat(this)
    tick {
        dial.time = LocalTime.now()
        val value = next?.let { until(it.next) } ?: format.format(Date())
        if (big.text.toString() != value) {
            big.text = value
            detail.setText(next?.let { whenDue(it.next) } ?: DateFormat.format("EEEE, MMM d",Date()).toString())
        }
    }
}

fun ClockActivity.alarms() {
    val all = store.alarms.sortedBy { it.hour * 60 + it.minute }
    val next = all.filter { it.enabled }.minByOrNull { it.next }
    val draft = editing
    if (draft != null && all.none { it.id == draft.id }) addEditor(draft,null)
    if (hasDraft("")) add(ui.command("Resume unsaved alarm") { editAlarm(animate=true) },8)
    if (all.isEmpty() && draft != null) return
    if (all.isEmpty()) {
        val dial = Dial(ui.colors)
        val side = minOf(264,resources.configuration.screenHeightDp / 3)
        val face = ImageView(this).apply {
            setImageDrawable(dial)
            minimumHeight = dp(side)
        }
        val local = digits("",56).apply { gravity = Gravity.CENTER }
        val date = digits("",17,true).apply { gravity = Gravity.CENTER }
        val format = DateFormat.getTimeFormat(this)
        tick {
            dial.time = LocalTime.now()
            val now = Date()
            if (local.text.toString() != format.format(now)) {
                local.text = format.format(now)
                date.text = DateFormat.format("EEEE, MMMM d",now)
            }
        }
        add(face,24)
        add(local,16)
        add(date,0)
        add(ui.command("Set your first alarm",true) { editAlarm(animate=true) }.apply {
            setLeadingIcon(getDrawable(R.drawable.ic_alarm))
        },32)
        return
    }
    if (draft == null || all.any { it.id == draft.id }) overview(next)
    add(ui.text(if (next == null) "All alarms off" else "Your alarms",TITLE_MEDIUM, muted = true),24)
    all.forEach { a ->
        if (draft?.id == a.id) {
            addEditor(draft,a)
            return@forEach
        }
        val value = time(a)
        val title = digits(value,39,!a.enabled)
        val summary = listOf(if (hasDraft(a.id)) "Unsaved changes" else a.label,repeatLabel(a.days)).filter(String::isNotBlank).joinToString("  ·  ")
        val info = stack(title,ui.text(summary,BODY_MEDIUM,singleLine = false,muted = true),gap = 2).apply {
            tag = "Expand ${a.id}"
            contentDescription = "Edit $value, $summary"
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
            a.days != 0 && a == next -> ui.command("Skip next alarm") { store.skip(a.id) }
            else -> null
        }
        val saved = if (a.id == savedId) {
            savedId = null
            ui.text(if (a.enabled) "Saved · Rings in " + until(a.next) else "Saved · Alarm is off", BODY_MEDIUM).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                postDelayed({ visibility = View.GONE },4000)
            }
        } else null
        val card = stack(*listOfNotNull(content,saved,extras).toTypedArray(),gap = 4).apply {
            if (saved != null) tag = "Saved alarm"
            setPadding(dp(20),dp(14),dp(4),dp(if (extras == null) 16 else 6))
        }
        add(ui.group(card),10)
    }
}
