package app.itsmesamey.myclock

import android.content.Context
import android.text.format.DateFormat
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import smallthingz.ui.icons.MaterialRoundedIcon as Icon
import smallthingz.ui.icons.MaterialRoundedIconDrawable
import smallthingz.ui.components.NativeMenuAction
import androidx.lifecycle.lifecycleScope
import android.view.MotionEvent
import android.view.ViewConfiguration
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
    val day = if (toLocalDate() == local.toLocalDate()) "" else " · " + format(DateTimeFormatter.ofPattern("EEE"))
    val minutes = (offset.totalSeconds - local.offset.totalSeconds) / 60
    if (minutes == 0) return "Same time"
    val remainder = abs(minutes) % 60
    val sign = if (minutes < 0) "−" else "+"
    return sign + "${abs(minutes) / 60}h" + (if (remainder == 0) "" else " ${remainder}m") + day
}

private fun Context.clockFormat() =
    DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a")

private fun cityPages(zones: List<String>, wide: Boolean): List<List<String>> {
    val count = when {
        zones.size <= 3 -> 1
        wide && zones.size % 3 == 1 -> zones.size / 3
        else -> (zones.size + 2) / 3
    }
    var start = 0
    return List(count) { i ->
        val length = zones.size / count + if (i < zones.size % count) 1 else 0
        zones.subList(start, start + length).also { start += length }
    }
}

private class CityStrip(context: Context, val turn: (Int) -> Unit) : LinearLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val dx = abs(e.x - downX)
                if (dx > slop && dx > abs(e.y - downY)) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    dragging = true
                }
            }
        }
        if (e.actionMasked == MotionEvent.ACTION_UP && dragging) {
            val cancel = MotionEvent.obtain(e)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            if (abs(e.x - downX) > slop * 3) {
                val next = (e.x < downX) != (layoutDirection == LAYOUT_DIRECTION_RTL)
                turn(if (next) 1 else -1)
            }
            return true
        }
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = dragging
    override fun onTouchEvent(e: MotionEvent) = true
}

fun ClockActivity.world() {
    val zones = worldZones()
    val time = clockFormat()
    val date = DateTimeFormatter.ofPattern("EEE, MMM d")
    val home = ZoneId.systemDefault().id
    val map = WorldMap(this, ui.colors, zones, home)
    val localTime = digits("",44).apply { gravity = Gravity.CENTER }
    val localDate = ui.text("",Role.BODY_MEDIUM)
    val localClock = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        tag = "Local clock"
        addView(localTime,-1,-2)
        addView(localDate,-2,-2)
        if (map.daylight(home) != null) setOnClickListener { map.select(home) }
    }
    add(localClock, 4)
    swipeOwners.add(map)
    body.clipToPadding = false
    body.addView(map, LinearLayout.LayoutParams(-1, -2, 1f).apply {
        leftMargin = -body.paddingLeft
        rightMargin = -body.paddingRight
    })
    val pages = cityPages(zones, resources.configuration.screenWidthDp >= 440)
    val pageNumber = ui.text("", Role.LABEL_LARGE, muted = true)
    var index = 0
    val updates = mutableListOf<(ZonedDateTime) -> Unit>()
    fun updateClocks() {
        val local = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)
        localTime.text = time.format(local).clockFace()
        localDate.setText(date.format(local))
        localClock.isSelected = map.selected == home
        localClock.contentDescription = "Local time, ${time.format(local)}, ${date.format(local)}"
        map.contentDescription = "World map, local time ${time.format(local)}"
        updates.forEach { it(local) }
    }
    fun turn(step: Int) {
        if (pages.size < 2) return
        val page = pages[Math.floorMod(index + step, pages.size)]
        val pin = page.firstOrNull { map.daylight(it) != null }
        if (pin == null) map.onSelect(page.first()) else map.select(pin)
    }
    val strip = CityStrip(this, ::turn)
    if (zones.isNotEmpty()) add(strip, 12)
    if (pages.size > 1) {
        swipeOwners.add(strip)
        fun arrow(label: String, step: Int) = ui.action(Icon.ArrowBack, label) { turn(step) }.apply {
            accessibilityAction.tag = label
            if (step > 0) rotation = 180f
        }
        add(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(arrow("Previous cities", -1), dp(48), dp(48))
            addView(pageNumber)
            addView(arrow("Next cities", 1), dp(48), dp(48))
        }, 0)
    }

    fun showPage(target: Int) {
        strip.removeAllViews()
        updates.clear()
        index = target
        pageNumber.setText("  ${index + 1} / ${pages.size}  ")
        for (id in pages[index]) {
            val zone = ZoneId.of(id.zoneId())
            val city = digits(id.city(), 17).apply {
                gravity = Gravity.CENTER
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val clock = digits("", 31).apply { gravity = Gravity.CENTER; setPadding(dp(5),0,dp(5),0) }
            val offset = digits("", 15, true).apply { gravity = Gravity.CENTER }
            lateinit var more: View
            fun options() {
                ui.menu(more, lifecycleScope,
                    NativeMenuAction("Move to front", Icon.Forward, enabled = id != zones.first()) {
                        saveZones(listOf(id) + (zones - id))
                        render()
                    },
                    NativeMenuAction("Remove city", Icon.Delete) {
                        saveZones(zones - id)
                        render()
                    })
            }
            more = ui.action(Icon.MoreVert, "Options for ${id.city()}", click = ::options)
            val face = stack(city, clock, offset, gap = 2).apply {
                tag = "Clock $id"
                isFocusable = true
                setOnClickListener { if (map.daylight(id) != null) map.select(id) else options() }
                setOnLongClickListener { options(); true }
            }
            offset.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL }
            strip.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(face, -1, -2)
                addView(more, dp(48), dp(48))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            updates.add { local ->
                val now = local.withZoneSameInstant(zone)
                val active = id == map.selected
                val formatted = time.format(now)
                face.isSelected = active
                clock.text = formatted.clockFace()
                clock.setTextColor(if (active) ui.colors.primary else ui.colors.onSurface)
                val delta = now.difference(local)
                offset.text = delta
                val glyph = if (map.daylight(id) ?: (now.hour in 6..17)) Icon.LightMode else Icon.DarkMode
                val icon = MaterialRoundedIconDrawable(glyph, resources.displayMetrics.density, ui.colors.muted)
                icon.setBounds(0, 0, dp(15), dp(15))
                offset.compoundDrawablePadding = dp(4)
                offset.setCompoundDrawablesRelative(icon, null, null, null)
                face.contentDescription = "${id.city()}, $formatted, $delta"
                if (active) map.contentDescription = "World map, ${id.city()}, $formatted"
            }
        }
    }
    map.onSelect = { id ->
        val target = pages.indexOfFirst { id in it }
        if (target >= 0 && index != target) {
            val direction = if (target > index) 1 else -1
            showPage(target)
            strip.alpha = .3f
            strip.translationX = direction * dp(64).toFloat()
            strip.animate().translationX(0f).alpha(1f).setDuration(360).start()
        }
        updateClocks()
    }
    showPage(0)
    tick(60_000) {
        map.illuminate(ZonedDateTime.now())
        updateClocks()
    }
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
