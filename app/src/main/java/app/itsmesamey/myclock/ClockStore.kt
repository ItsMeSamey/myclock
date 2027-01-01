package app.itsmesamey.myclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.NotificationManager
import android.content.*
import android.os.Build
import android.os.SystemClock.elapsedRealtime
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId

private const val FIRE = "app.itsmesamey.myclock.FIRE"
internal const val SNOOZE = "app.itsmesamey.myclock.SNOOZE"
internal const val REPEAT_TIMER = "app.itsmesamey.myclock.REPEAT_TIMER"
internal const val DISMISS = "app.itsmesamey.myclock.DISMISS"
private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

// All commands run on the main thread. Each edit publishes one coherent snapshot.
class ClockStore(context: Context, private val wallTime: () -> Long = System::currentTimeMillis) {
    private val app = context.applicationContext
    private val prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("clock", 0)
    private val manager = app.getSystemService(AlarmManager::class.java)!!
    private val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
    val exact get() = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()

    // Other stores can edit preferences. Cache only the exact string we decoded.
    private fun <T> records(key: String, decode: (JSONObject) -> T): () -> List<T> {
        var source: String? = null
        var rows = emptyList<T>()
        return {
            val raw = prefs.getString(key, "[]")!!
            if (raw != source) {
                val array = JSONArray(raw)
                rows = java.util.Collections.unmodifiableList(List(array.length()) { decode(array.getJSONObject(it)) })
                source = raw
            }
            rows
        }
    }
    private val alarmRows = records("alarms") {
        Alarm(it.getString("id"), it.getInt("hour"), it.getInt("minute"), it.getInt("days"),
            it.getString("label"), it.getBoolean("enabled"),
            it.optString("sound"), it.getLong("next"), it.optBoolean("snoozed"),
            it.optString("skipDate"),
            it.optString("lastDate"), it.optLong("snoozeEnd"))
    }
    private val timerRows = records("timers") {
        Countdown(it.getString("id"), it.getLong("duration"), it.getString("label"),
            it.getLong("end"), it.getLong("left"), it.getLong("wallEnd"))
    }
    private val alertRows = records("alerts") { it.getString("id") to it.getLong("at") }
    val alarms get() = alarmRows()
    val timers get() = timerRows()
    internal val alerts get() = alertRows().toMap()
    val ringing get() = alerts.keys.toList()

    fun observe(callback: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "revision") callback()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun write(a: List<Alarm>, t: List<Countdown>, r: Map<String, Long>, firing: Boolean = false) {
        val cleared = alerts.keys - r.keys
        prefs.edit()
            .putString("alarms", JSONArray(a.map {
                JSONObject().put("id", it.id).put("hour", it.hour).put("minute", it.minute)
                    .put("days", it.days).put("label", it.label).put("enabled", it.enabled)
                    .put("sound", it.sound)
                    .put("next", it.next).put("snoozed", it.snoozed)
                    .put("skipDate", it.skipDate)
                    .put("lastDate", it.lastDate).put("snoozeEnd", it.snoozeEnd)
            }).toString())
            .putString("timers", JSONArray(t.map {
                JSONObject().put("id", it.id).put("duration", it.duration).put("label", it.label)
                    .put("end", it.end).put("left", it.left).put("wallEnd", it.wallEnd)
            }).toString())
            .putString("alerts", JSONArray(r.map { JSONObject().put("id", it.key).put("at", it.value) }).toString())
            .putString("zone", ZoneId.systemDefault().id)
            .putInt("boot", boot).putLong("revision", prefs.getLong("revision", 0) + 1).apply()
        if (firing && r.isNotEmpty()) app.startRinging(this)
        arm(firing)
        cleared.forEach { app.getSystemService(NotificationManager::class.java)!!.cancel(it, ALERT) }
        runCatching { AlarmWidget.refresh(app) }
    }

    // One user-visible alarm avoids idle quotas and batches simultaneous deadlines.
    private fun arm(firing: Boolean = false) {
        val fire = PendingIntent.getBroadcast(app, 0, Intent(app, ClockReceiver::class.java).setAction(FIRE), FLAGS)
        val now = wallTime()
        val elapsed = elapsedRealtime()
        val target = listOfNotNull(
            alarms.filter { it.enabled }.minOfOrNull { it.next },
            timers.filter { it.running }.minOfOrNull { now + it.remaining(elapsed) },
            if (!firing && ringing.isNotEmpty() && !RingService.active) now else null
        ).minOrNull() ?: return manager.cancel(fire)
        val show = PendingIntent.getActivity(app, 0, Intent(app, ClockActivity::class.java), FLAGS)
        if (exact) try {
            return manager.setAlarmClock(AlarmManager.AlarmClockInfo(target, show), fire)
        } catch (_: SecurityException) { /* Permission revoked during scheduling. */ }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, fire)
    }

    // A draft can outlive a skip, a snooze or the firing of a one-shot alarm.
    private fun Alarm.edited(live: Alarm?, on: Boolean): Alarm {
        val now = wallTime()
        if (on && live?.enabled == true && live.hour == hour && live.minute == minute && live.days == days) {
            val updated = live.copy(label = label, sound = sound)
            // Leave pending deliveries to FIRE, including a snooze that just expired.
            if (live.snoozed || live.next <= now) return updated
            return updated.scheduled(now)
        }
        return copy(enabled = on, skipDate = "", lastDate = "").scheduled(now)
    }

    fun previewEdit(draft: Alarm): Alarm {
        val live = alarms.find { it.id == draft.id }
        return draft.edited(live, live?.enabled ?: true)
    }

    fun saveEdit(draft: Alarm) = putAlarm(draft, null)
    fun save(alarm: Alarm) = putAlarm(alarm, alarm.enabled)

    private fun putAlarm(draft: Alarm, enabled: Boolean?) {
        val list = alarms.toMutableList()
        val index = list.indexOfFirst { it.id == draft.id }
        val live = list.getOrNull(index)
        val updated = draft.edited(live, enabled ?: live?.enabled ?: true)
        if (index < 0) list.add(updated) else list[index] = updated
        write(list, timers, if (enabled == null) alerts else alerts - draft.id)
    }

    fun cancelSnooze(id: String) {
        val list = alarms
        val alarm = list.find { it.id == id && it.snoozed } ?: return
        val resumed = alarm.copy(enabled = alarm.days != 0).scheduled(wallTime())
        write(list.map { if (it.id == id) resumed else it }, timers, alerts)
    }

    fun skip(id: String) = changeSkip(id, true)
    fun undoSkip(id: String) = changeSkip(id, false)

    private fun changeSkip(id: String, skip: Boolean) {
        val now = wallTime()
        val list = alarms
        val updated = list.map {
            when {
                it.id != id || it.snoozed || id in ringing -> it
                skip -> it.skipping(now)
                it.skipDate.isNotEmpty() -> it.copy(skipDate = "").scheduled(now)
                else -> it
            }
        }
        if (updated != list) write(updated, timers, alerts)
    }

    fun createTimer(duration: Long, label: String = "") {
        if (duration > 0) write(alarms, timers + Countdown(duration = duration, label = label), alerts)
    }

    fun editTimer(id: String, duration: Long?, label: String) {
        if (duration != null && duration <= 0) return
        val list = timers
        val timer = list.find { it.id == id } ?: return
        val updated = timer.edited(duration, label, elapsedRealtime(), wallTime())
        if (updated != timer) write(alarms, list.map { if (it.id == id) updated else it },
            if (duration == null) alerts else alerts - id)
    }

    fun start(duration: Long, label: String = "") {
        if (duration <= 0) return
        val timer = Countdown(duration = duration, label = label)
        write(alarms, timers + timer.runFor(duration, elapsedRealtime(), wallTime()), alerts)
    }

    private fun edit(id: String, change: (Countdown) -> Countdown) =
        write(alarms, timers.map { if (it.id == id) change(it) else it }, alerts - id)

    fun pause(id: String) = edit(id) { it.copy(left = it.remaining(), end = 0, wallEnd = 0) }
    fun resume(id: String) = edit(id) {
        if (it.running) it else it.runFor(if (it.left > 0) it.left else it.duration, elapsedRealtime(), wallTime())
    }
    fun reset(id: String) = edit(id) { it.copy(left = it.duration, end = 0, wallEnd = 0) }
    fun restoreDeleted(batch: DeletedItems) {
        val existing = alarms
        val current = timers
        val now = wallTime()
        val restored = batch.alarms.filterNot { a -> existing.any { it.id == a.id } }.map {
            if (it.enabled && it.next <= now) it.scheduled(now) else it
        }
        val resumed = batch.timers.filterNot { t -> current.any { it.id == t.id } }.map {
            if (it.running && it.remaining() == 0L) it.copy(left=it.duration,end=0,wallEnd=0) else it
        }
        write(existing + restored, current + resumed, alerts)
    }

    fun delete(id: String) = delete(setOf(id))

    fun delete(ids: Set<String>) = write(alarms.filterNot { it.id in ids }, timers.filterNot { it.id in ids }, alerts - ids)

    fun dismiss(id: String) {
        if (id in ringing) reset(id)
    }
    fun snooze(id: String, minutes: Int = DEFAULT_SNOOZE) {
        if (id !in ringing) return
        val now = wallTime()
        write(alarms.map { if (it.id == id) it.snooze(now, elapsedRealtime(), minutes) else it },
            timers.map { if (it.id == id) it.runFor(RING_LIMIT, elapsedRealtime(), now) else it }, alerts - id)
    }

    fun reconcile(timeChanged: Boolean = false) {
        val now = wallTime()
        val elapsed = elapsedRealtime()
        val reboot = prefs.getInt("boot", boot) != boot
        val zoneChanged = prefs.getString("zone", null)?.let { it != ZoneId.systemDefault().id } == true
        val a = alarms.map {
            when {
                !it.enabled -> it
                it.snoozed && (reboot || it.snoozeEnd == 0L) -> it.copy(snoozeEnd = elapsed + it.next - now)
                it.snoozed -> if (timeChanged) it.copy(next = now + it.snoozeEnd - elapsed) else it
                zoneChanged || it.next == 0L -> it.scheduled(now)
                it.next <= now -> it // Preserve overdue deadlines until FIRE can report them.
                timeChanged || it.skipDate.isNotEmpty() -> it.scheduled(now)
                else -> it
            }
        }
        val t = timers.map { if (timeChanged || reboot) it.restored(reboot, elapsed, now) else it }
        val r = alerts.filterValues { now - it in 0 until RING_LIMIT }
        val missed = alerts - r.keys
        if (reboot || zoneChanged || a != alarms || t != timers || missed.isNotEmpty()) write(a, t, r) else arm()
        missed.forEach { (id, at) -> notifyMissed(id, at) }
    }

    private fun notifyMissed(id: String, at: Long) {
        val alarm = alarms.find { it.id == id }
        val timer = timers.find { it.id == id }
        app.missedNotification(id, at, alarm?.label ?: timer?.label.orEmpty(), alarm == null)
    }

    internal fun timeout(id: String, at: Long) {
        if (alerts[id] != at) return
        dismiss(id)
        notifyMissed(id, at)
    }

    internal fun fire() {
        val now = wallTime()
        val elapsed = elapsedRealtime()
        val r = alerts.filterValues { now - it in 0 until RING_LIMIT }.toMutableMap()
        val missed = (alerts - r.keys).toMutableMap()
        val a = alarms.map {
            if (it.enabled && it.next <= now) {
                if (it.due(now) != null) r[it.id] = now else missed[it.id] = it.next
                it.fired(now)
            } else it
        }
        val t = timers.map {
            if (it.running && it.end <= elapsed) {
                if (now - it.wallEnd < RING_LIMIT) r[it.id] = now else missed[it.id] = it.wallEnd
                it.copy(end = 0, wallEnd = 0, left = 0)
            } else it
        }
        if (a != alarms || t != timers || r != alerts || (r.isNotEmpty() && !RingService.active))
            write(a, t, r, firing = true)
        else arm()
        missed.forEach { (id, at) -> notifyMissed(id, at) }
    }
}

class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = ClockStore(context)
        when (intent.action) {
            FIRE -> store.fire()
            SNOOZE, REPEAT_TIMER, DISMISS -> {
                val id = intent.data?.lastPathSegment ?: return
                if (store.alerts[id] != intent.getLongExtra("at", -1)) return
                when (intent.action) {
                    SNOOZE -> store.snooze(id)
                    REPEAT_TIMER -> if (store.timers.any { it.id == id }) store.resume(id)
                    else -> store.dismiss(id)
                }
            }
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> store.reconcile(true)
            else -> store.reconcile()
        }
    }
}
