package dev.dayclock

import android.content.Context
import android.text.format.DateFormat
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.text.NativeTypographyRole
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

internal fun String.city() = substringAfterLast('/').replace('_', ' ')

private fun Context.worldPrefs() = getSharedPreferences("world", Context.MODE_PRIVATE)

internal fun Context.worldZones(): List<String> {
    val available = ZoneId.getAvailableZoneIds()
    return worldPrefs().getString("zones", null)?.split(',')?.filter { it in available }
        ?: listOf("Europe/London", "Asia/Tokyo").filter { it != ZoneId.systemDefault().id }
}

private fun ClockActivity.saveZones(zones: List<String>) {
    worldPrefs().edit().putString("zones", zones.joinToString(",")).apply()
    ClockWidget.refresh(this)
}

private fun ZonedDateTime.difference(local: ZonedDateTime): String {
    val day = when (val days = toLocalDate().toEpochDay() - local.toLocalDate().toEpochDay()) {
        -1L -> "Yesterday"
        0L -> "Today"
        1L -> "Tomorrow"
        else -> "$days days"
    }
    val minutes = (offset.totalSeconds - local.offset.totalSeconds) / 60
    if (minutes == 0) return "$day · Same time"
    val hours = abs(minutes) / 60
    val remainder = abs(minutes) % 60
    val duration = listOfNotNull(if (hours > 0) "${hours}h" else null,
        if (remainder > 0) "${remainder}m" else null).joinToString(" ")
    return "$day · $duration " + if (minutes > 0) "ahead" else "behind"
}

fun ClockActivity.world() {
    val zones = worldZones()
    val time = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a")
    val date = DateTimeFormatter.ofPattern("EEEE, MMM d")
    val localTime = ui.text("", NativeTypographyRole.DISPLAY_LARGE)
    val localDate = ui.text("", muted = true)
    add(localTime)
    add(localDate, 0)
    add(ui.command("Add city", filled = true) { page("Add city") { chooseZone(zones) } }, 24)
    val rows = zones.map { id ->
        val label = ui.text("", NativeTypographyRole.HEADLINE_SMALL)
        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label)
            addView(ui.action(MaterialRoundedIcon.Close, "Remove ${id.city()}") {
                saveZones(zones - id)
                render()
            })
        }
        val row = ui.row(id.city(), accessory = controls)
        row.detailView.maxLines = 2
        Triple(ZoneId.of(id), row, label)
    }
    if (rows.isNotEmpty()) add(ui.group(*rows.map { it.second }.toTypedArray()))
    var lastMinute: ZonedDateTime? = null
    tick {
        val local = ZonedDateTime.now()
        val minute = local.truncatedTo(ChronoUnit.MINUTES)
        if (minute != lastMinute) {
            lastMinute = minute
            localTime.setText(time.format(local))
            localDate.setText("Local time · ${date.format(local)}")
            rows.forEach { (zone, row, label) ->
                val now = local.withZoneSameInstant(zone)
                row.bind(zone.id.city(), now.difference(local))
                label.setText(time.format(now))
            }
        }
    }
}

private fun ClockActivity.chooseZone(saved: List<String>) {
    val field = ui.searchField("Search city or time zone", "", suggestions = false)
    add(ui.clearableSearch(field) { back() })
    val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    add(results)
    val ids = (ZoneId.getAvailableZoneIds() - saved).sortedBy { it.city() }
    val now = ZonedDateTime.now()
    fun search(query: String) {
        results.removeAllViews()
        val matches = ids.filter { it.replace('_', ' ').contains(query.trim(), ignoreCase = true) }
        if (matches.isEmpty()) results.addView(ui.text("No matching cities available", muted = true))
        fun show(start: Int) {
            val chunk = matches.drop(start).take(24)
            results.addView(ui.group(*chunk.map { id ->
                val offset = now.withZoneSameInstant(ZoneId.of(id)).offset.id.removeSuffix("Z")
                ui.row(id.city(), "UTC$offset · $id") {
                    getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
                    saveZones(saved + id)
                    back()
                }
            }.toTypedArray()))
            if (start + chunk.size < matches.size) results.addView(ui.row("Show more") {
                results.removeViewAt(results.childCount - 1)
                show(start + chunk.size)
            })
        }
        if (matches.isNotEmpty()) show(0)
    }
    field.doAfterTextChanged { search(it.toString()) }
    search("")
}
