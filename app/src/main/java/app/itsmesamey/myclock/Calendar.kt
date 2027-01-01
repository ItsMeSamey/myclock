package app.itsmesamey.myclock

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import smallthingz.ui.text.NativeTypographyRole
import java.util.concurrent.Executors

private const val CALENDAR = "app.itsmesamey.mycal"
private val upcoming = Uri.parse("content://app.itsmesamey.mycal.events/upcoming")
private val calendarWorker = Executors.newSingleThreadExecutor()

internal fun Context.trustedCalendar(): Boolean {
    val pm = packageManager
    return pm.resolveContentProvider(upcoming.authority!!, 0)?.packageName == CALENDAR &&
        pm.checkSignatures(packageName, CALENDAR) == PackageManager.SIGNATURE_MATCH
}

internal data class CalendarEntry(val id: String, val title: String, val start: Long,
                                  val end: Long, val reminder: Int) {
    fun reminderText() = when (reminder) {
        -1 -> "No reminder"
        0 -> "At start"
        else -> when {
            reminder % 1440 == 0 -> "${reminder / 1440}d before"
            reminder % 60 == 0 -> "${reminder / 60}h before"
            else -> "$reminder min before"
        }
    }

    fun intent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(CALENDAR, "$CALENDAR.MainActivity")
        .putExtra("eventId", id).putExtra("occurrenceStart", start).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

internal fun Cursor.upcomingEntries(now: Long): List<CalendarEntry> = buildList {
    val id = getColumnIndexOrThrow("id")
    val title = getColumnIndexOrThrow("title")
    val start = getColumnIndexOrThrow("start")
    val end = getColumnIndexOrThrow("end")
    val reminder = getColumnIndexOrThrow("reminder")
    while (size < 3 && moveToNext()) {
        if (getLong(end) > now) add(CalendarEntry(getString(id), getString(title),
            getLong(start), getLong(end), getInt(reminder)))
    }
}

fun ClockActivity.calendarEvents() {
    if (!trustedCalendar()) return
    val section = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
    add(section, 24)
    val handler = Handler(Looper.getMainLooper())
    val app = applicationContext
    var generation = 0
    fun display(entries: List<CalendarEntry>) {
        section.removeAllViews()
        section.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
        if (entries.isEmpty()) return
        section.addView(ui.text("MyCal", NativeTypographyRole.TITLE_MEDIUM, muted = true))
        val now = System.currentTimeMillis()
        val rows = entries.map { event ->
            val time = if (event.start <= now) "Now · Ends ${whenDue(event.end)}" else whenDue(event.start)
            ui.row(event.title, "$time  ·  ${event.reminderText()}") {
                if (trustedCalendar()) runCatching { startActivity(event.intent()) }
            }
        }
        section.addView(ui.group(*rows.toTypedArray()), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }
    fun refreshEvents() {
        val token = ++generation
        calendarWorker.execute {
            val entries = runCatching {
                if (!app.trustedCalendar()) return@runCatching emptyList<CalendarEntry>()
                app.contentResolver.query(upcoming, null, null, null, null)?.use {
                    it.upcomingEntries(System.currentTimeMillis())
                }.orEmpty()
            }.getOrDefault(emptyList())
            handler.post { if (token == generation) display(entries) }
        }
    }
    val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) { if (generation > 0) refreshEvents() }
    }
    runCatching { contentResolver.registerContentObserver(upcoming, false, observer) }
    leases.add(AutoCloseable {
        generation = 0
        contentResolver.unregisterContentObserver(observer)
    })
    tick(60_000) { refreshEvents() }
}
