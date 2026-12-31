package dev.dayclock

import android.content.Context
import android.text.format.DateFormat
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import smallthingz.ui.icons.MaterialRoundedIcon as Icon
import smallthingz.ui.icons.MaterialRoundedIconDrawable
import smallthingz.ui.components.NativeMenuAction
import smallthingz.ui.components.NativeSlider
import androidx.lifecycle.lifecycleScope
import android.widget.SeekBar
import android.view.View
import smallthingz.ui.text.NativeTypographyRole as Role
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

internal fun String.zoneId() = substringBefore('|')
internal fun String.city() = substringAfterLast('|').substringAfterLast('/').replace('_', ' ')

private fun Context.worldPrefs() = getSharedPreferences("world", Context.MODE_PRIVATE)

internal fun Context.worldZones(): List<String> {
    val available = ZoneId.getAvailableZoneIds()
    return worldPrefs().getString("zones", null)?.split(',')?.filter { it.zoneId() in available }
        ?: listOf("Europe/London", "Asia/Tokyo").filter { it != ZoneId.systemDefault().id }
}

private fun ClockActivity.saveZones(zones: List<String>) {
    worldPrefs().edit().putString("zones", zones.joinToString(",")).apply()
    ClockWidget.refresh(this)
}

private fun ZonedDateTime.difference(local: ZonedDateTime): String {
    val day = when (toLocalDate().toEpochDay() - local.toLocalDate().toEpochDay()) {
        -1L -> " · Yesterday"
        0L -> ""
        1L -> " · Tomorrow"
        else -> " · " + format(DateTimeFormatter.ofPattern("MMM d"))
    }
    val minutes = (offset.totalSeconds - local.offset.totalSeconds) / 60
    if (minutes == 0) return "Same time"
    val remainder = abs(minutes) % 60
    val sign = if (minutes < 0) "−" else "+"
    return sign + "${abs(minutes) / 60}h" + (if (remainder == 0) "" else " ${remainder}m") + day
}

private fun Context.clockFormat() =
    DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a")

fun ClockActivity.world() {
    val zones = worldZones()
    val time = clockFormat()
    val date = DateTimeFormatter.ofPattern("EEE, MMM d")
    val localTime = digits("", 56)
    val localDate = ui.text("", Role.BODY_MEDIUM, muted = true)
    val action = if (zones.isEmpty()) ui.command("Add city", true) { addCity() }
        else tonal("Compare") { page("Compare times") { compare(zones) } }
    add(withEnd(stack(localTime, localDate, gap = 0), action), 0)
    val map = WorldMap(this, ui.colors, zones)
    add(ui.group(map))
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    add(list, 4)
    val cards = zones.associateWith { id ->
        val zone = ZoneId.of(id.zoneId())
        val clock = ui.text("", Role.HEADLINE_SMALL)
        lateinit var more: View
        more = ui.action(Icon.MoreVert, "Options for ${id.city()}") {
            ui.menu(more, lifecycleScope,
                NativeMenuAction("Move to top", Icon.Forward, enabled = id != zones.first()) {
                    saveZones(listOf(id) + (zones - id))
                    render()
                },
                NativeMenuAction("Remove city", Icon.Delete) {
                    saveZones(zones - id)
                    render()
                })
        }
        val row = ui.row(id.city(), accessory = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(clock)
            addView(more, dp(48), dp(48))
        }) { map.select(id) }
        val card = ui.group(row)
        list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        fun update(local: ZonedDateTime) {
            val now = local.withZoneSameInstant(zone)
            val glyph = if (now.hour in 6..17) Icon.LightMode else Icon.DarkMode
            val active = id == map.selected
            val tint = if (active) ui.colors.primary else ui.colors.onSurfaceVariant
            val icon = MaterialRoundedIconDrawable(glyph, resources.displayMetrics.density, tint)
            row.bind(id.city(), now.difference(local), icon, onClick = { map.select(id) })
            clock.setText(time.format(now))
            clock.setTextColor(if (active) ui.colors.primary else ui.colors.onSurface)
            if (active) map.contentDescription = "World map, ${id.city()}, ${time.format(now)}"
        }
        card to ::update
    }
    map.onSelect = { id ->
        val selected = cards.getValue(id).first
        list.removeView(selected)
        list.addView(selected, 0)
        val now = ZonedDateTime.now()
        cards.values.forEach { it.second(now) }
    }
    var lastMinute: ZonedDateTime? = null
    tick {
        val local = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        if (local != lastMinute) {
            lastMinute = local
            localTime.text = time.format(local)
            localDate.setText(date.format(local))
            map.illuminate(local)
            cards.values.forEach { it.second(local) }
        }
    }
}

private fun ClockActivity.compare(zones: List<String>) {
    val time = clockFormat()
    val date = DateTimeFormatter.ofPattern("EEE, MMM d")
    val now = ZonedDateTime.now()
    var day = now.toLocalDate()
    val localTime = digits("", 52)
    val localDate = ui.text("", Role.TITLE_MEDIUM, muted = true)
    val rows = zones.map { ZoneId.of(it.zoneId()) to ui.row(it.city()) }
    val slider = NativeSlider(this, ui.colors.pageControls).apply {
        contentDescription = "Local time in 15 minute steps"
        max = 95
        progress = now.toLocalTime().toSecondOfDay() / 900
    }
    fun show() {
        val local = day.atTime(slider.progress / 4, slider.progress % 4 * 15).atZone(ZoneId.systemDefault())
        localTime.text = time.format(local)
        localDate.setText(date.format(local))
        rows.forEachIndexed { i, (zone, row) ->
            val there = local.withZoneSameInstant(zone)
            row.bind(zones[i].city(), date.format(there), value = time.format(there))
        }
    }
    slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) = show()
        override fun onStartTrackingTouch(bar: SeekBar) {}
        override fun onStopTrackingTouch(bar: SeekBar) {}
    })
    add(panel(localDate, localTime, slider, line(
        ui.command("Prev day") { day = day.minusDays(1); show() },
        ui.command("Today") { day = java.time.LocalDate.now(); show() },
        ui.command("Next day") { day = day.plusDays(1); show() }
    )))
    add(ui.group(*rows.map { it.second }.toTypedArray()))
    show()
}

// Optional suffix preserves the chosen name when cities share an IANA zone.
private val popular = linkedMapOf(
    "America/New_York" to "NYC USA Eastern", "Europe/London" to "UK England",
    "Asia/Tokyo" to "Japan", "America/Los_Angeles" to "LA USA California Pacific",
    "Europe/Paris" to "France", "Asia/Dubai" to "UAE", "Asia/Singapore" to "",
    "Asia/Kolkata|New Delhi" to "India", "Australia/Sydney" to "Australia",
    "Europe/Berlin" to "Germany", "America/Chicago" to "USA Central",
    "Asia/Shanghai|Beijing" to "China", "Asia/Hong_Kong" to "China",
    "America/Toronto" to "Canada", "America/Los_Angeles|San Francisco" to "SF USA California",
    "Asia/Kolkata|Mumbai" to "India Bombay", "Asia/Kolkata|Bengaluru" to "India Bangalore",
    "America/Los_Angeles|Seattle" to "USA Washington", "America/New_York|Boston" to "USA",
    "America/New_York|Washington DC" to "USA", "America/New_York|Miami" to "USA Florida",
    "America/Chicago|Dallas" to "USA Texas", "Asia/Seoul" to "South Korea",
    "Europe/Madrid" to "Spain", "Europe/Rome" to "Italy", "Europe/Amsterdam" to "Netherlands",
    "America/Sao_Paulo" to "Brazil", "Africa/Johannesburg" to "South Africa", "UTC" to "GMT"
)

private val separators = Regex("[^\\p{L}\\d]")
private fun String.searchKey() = java.text.Normalizer.normalize(lowercase(), java.text.Normalizer.Form.NFD)
    .replace(separators, "")

fun ClockActivity.addCity() = page("Add city") {
    val saved = worldZones()
    val available = ZoneId.getAvailableZoneIds()
    val index = (popular.keys + available.sortedBy { it.city() } - saved)
        .filter { it.zoneId() in available }
        .associateWith { "${it.city()} $it ${popular[it].orEmpty()}".searchKey() }
    val time = clockFormat()
    val field = ui.searchField("Search city or time zone", "", suggestions = false)
    add(ui.clearableSearch(field) { back() })
    val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    add(results)
    val now = ZonedDateTime.now()
    fun search(query: String) {
        results.removeAllViews()
        val key = query.searchKey()
        val matches = index.filterValues { key in it }.keys.sortedBy { !index.getValue(it).startsWith(key) }
        if (matches.isEmpty()) results.addView(ui.text("No matching cities available", muted = true))
        fun show(start: Int) {
            val chunk = matches.drop(start).take(24)
            results.addView(ui.group(*chunk.map { id ->
                val there = now.withZoneSameInstant(ZoneId.of(id.zoneId()))
                val offset = there.offset.id.removeSuffix("Z")
                ui.row(id.city(), "UTC$offset · ${id.zoneId()}", ui.text(time.format(there))) {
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
