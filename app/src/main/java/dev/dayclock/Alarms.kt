package dev.dayclock

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import smallthingz.ui.common.SegmentOption
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole.*
import java.time.*
import java.time.format.TextStyle
import java.util.*

private val weekdays = DayOfWeek.values()
private val presets = linkedMapOf(0 to "Once", 31 to "Weekdays", 127 to "Daily")
private fun DayOfWeek.bit() = 1 shl (value - 1)
private fun repeatLabel(mask: Int) = presets[mask] ?: weekdays.filter { mask and it.bit() != 0 }
    .joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }

private fun ClockActivity.time(a: Alarm) = DateFormat.getTimeFormat(this).format(
    Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,a.hour); set(Calendar.MINUTE,a.minute) }.time)

private fun until(target: Long): String {
    val minutes = (target - System.currentTimeMillis() + 59_999) / 60_000
    if (minutes <= 0) return "Due now"
    return "In " + listOfNotNull((minutes / 1440).takeIf { it > 0 }?.let { "${it}d" },
        (minutes / 60 % 24).takeIf { it > 0 }?.let { "${it}h" },
        (minutes % 60).takeIf { it > 0 }?.let { "${it}m" }).joinToString(" ")
}

fun ClockActivity.alarms() {
    val all = store.alarms.sortedBy { it.hour * 60 + it.minute }
    val next = all.filter { it.enabled }.minByOrNull { it.next }
    if (next == null) {
        val clock = ui.text("", DISPLAY_MEDIUM)
        add(clock,28)
        tick { clock.setText(DateFormat.getTimeFormat(this).format(Date())) }
        add(ui.text("No upcoming alarms", BODY_LARGE, muted = true),4)
        add(ui.command("Add alarm",true) { editAlarm() },20)
    } else {
        add(ui.text(if (next.snoozed) "Snoozed" else "Next alarm", LABEL_LARGE, muted = true),24)
        add(ui.text(DateFormat.getTimeFormat(this).format(Date(next.next)), DISPLAY_MEDIUM),4)
        val detail = ui.text("", BODY_LARGE, muted = true)
        add(detail,4)
        tick { detail.setText(until(next.next) + "  ·  " + DateFormat.format("EEE, MMM d", next.next)) }
    }
    all.forEachIndexed { i, a ->
        val edit = ui.action(MaterialRoundedIcon.Edit, "Edit ${time(a)}") { editAlarm(a) }
        val title = listOf(time(a),a.label).filter { it.isNotBlank() }.joinToString("   ")
        add(ui.group(
            ui.toggle(title,a.enabled) { enabled -> body.post { store.save(a.copy(enabled = enabled)) } },
            ui.row(repeatLabel(a.days), if (a.snoozed) "Snoozed until " + DateFormat.getTimeFormat(this).format(Date(a.next)) else null, edit) { editAlarm(a) }
        ), if (i == 0) 28 else 12)
    }
}

fun ClockActivity.editAlarm(original: Alarm? = null) {
    var draft = original ?: Alarm()
    page(if (original == null) "New alarm" else "Edit alarm") {
        val preview = ui.text(time(draft), DISPLAY_MEDIUM)
        val schedule = ui.text("", BODY_MEDIUM, muted = true)
        fun update() {
            preview.setText(time(draft))
            val next = draft.copy(enabled = true).scheduled(System.currentTimeMillis()).next
            schedule.setText(until(next) + "  ·  " + DateFormat.format("EEE, MMM d", next))
        }
        add(preview)
        add(schedule,2)
        tick(10000) { update() }
        val full = DateFormat.is24HourFormat(this)
        val hour = choice("Hour", if (full) draft.hour else (draft.hour+11)%12+1, if (full) 0..23 else 1..12) {
            draft = draft.copy(hour = if (full) it else it % 12 + draft.hour / 12 * 12)
            update()
        }
        val minute = choice("Minute", draft.minute, 0..59) { draft = draft.copy(minute = it); update() }
        add(if (full) line(hour,minute) else line(hour,minute,choice("Period",draft.hour/12,0..1,
            { if (it == 0) "AM" else "PM" }) {
            draft = draft.copy(hour = draft.hour % 12 + it * 12)
            update()
        }),20)
        add(ui.field("Alarm label").apply {
            setText(draft.label)
            doAfterTextChanged { draft = draft.copy(label = it.toString()) }
        })
        add(ui.text("Repeat", TITLE_MEDIUM),20)
        if (draft.days in presets) {
            add(ui.segments(presets.map { SegmentOption(it.key,it.value) },draft.days) { mask ->
                draft = draft.copy(days = mask)
                update()
            })
        }
        add(ui.group(ui.row("Choose days", if (draft.days in presets) null else repeatLabel(draft.days),
            ui.action(MaterialRoundedIcon.Edit,"Edit days") { pickDays(draft.days) { draft = draft.copy(days = it) } }) {
            pickDays(draft.days) { draft = draft.copy(days = it) }
        }))
        if (draft.days !in presets) add(ui.command("Clear repeat") {
            draft = draft.copy(days = 0)
            render()
        })
        val picker = activityResultRegistry.register("sound", ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == android.app.Activity.RESULT_OK) {
                @Suppress("DEPRECATION")
                val uri = it.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                draft = draft.copy(sound = uri?.toString().orEmpty())
                render()
            }
        }
        leases.add(AutoCloseable { picker.unregister() })
        val sound = draft.sound.takeIf { it.isNotBlank() }?.let(Uri::parse)
        val name = sound?.let { runCatching { RingtoneManager.getRingtone(this,it)?.getTitle(this) }.getOrNull() }
        add(ui.group(ui.row("Sound",name ?: "Default alarm") {
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,sound ?: android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI)
            runCatching { picker.launch(intent) }.onFailure { startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
        },ui.toggle("Vibrate",draft.vibrate) { draft = draft.copy(vibrate = it) }))
        add(ui.command("Save alarm",true) { store.save(draft.copy(enabled = true)); back() },20)
        if (original != null) add(ui.command("Delete alarm") {
            page("Delete alarm?") {
                add(ui.text(time(draft),DISPLAY_SMALL))
                add(line(ui.command("Cancel") { back() },ui.command("Delete",true) {
                    store.delete(draft.id)
                    back()
                    back()
                }))
            }
        })
    }
}

private fun ClockActivity.pickDays(initial: Int, accept: (Int) -> Unit) {
    var mask = initial
    page("Repeat on") {
        add(ui.group(*weekdays.map { d ->
            ui.toggle(d.getDisplayName(TextStyle.FULL,Locale.getDefault()),mask and d.bit() != 0) {
                mask = if (it) mask or d.bit() else mask and d.bit().inv()
            }
        }.toTypedArray()))
        add(ui.command("Done",true) { accept(mask); back() })
    }
}
