package dev.dayclock

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.NotificationManager
import android.content.*
import android.os.Build
import android.os.SystemClock.elapsedRealtime
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

private const val FIRE = "dev.dayclock.FIRE"
internal const val SNOOZE = "dev.dayclock.SNOOZE"
internal const val DISMISS = "dev.dayclock.DISMISS"
internal const val RING_LIMIT = 10 * 60_000L
private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

// All commands run on the main thread. Each commit publishes one coherent snapshot.
class ClockStore(context: Context, private val wallTime: () -> Long = System::currentTimeMillis) {
    private val app = context.applicationContext
    private val prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("clock", 0)
    private val manager = app.getSystemService(AlarmManager::class.java)!!
    private val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
    val exact get() = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()

    private fun records(key: String): List<JSONObject> {
        val array = JSONArray(prefs.getString(key, "[]"))
        return List(array.length()) { array.getJSONObject(it) }
    }
    val alarms get() = records("alarms").map {
        Alarm(it.getString("id"), it.getInt("hour"), it.getInt("minute"), it.getInt("days"),
            it.getString("label"), it.getBoolean("enabled"), it.getBoolean("vibrate"),
            it.optString("sound"), it.getLong("next"), it.optBoolean("snoozed"))
    }
    val timers get() = records("timers").map {
        Countdown(it.getString("id"), it.getLong("duration"), it.getString("label"),
            it.getLong("end"), it.getLong("left"), it.getLong("wallEnd"))
    }
    internal val alerts get() = records("alerts").associate { it.getString("id") to it.getLong("at") }
    val ringing get() = alerts.keys.toList()

    fun observe(callback: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "revision") callback()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun write(a: List<Alarm>, t: List<Countdown>, r: Map<String, Long>, firing: Boolean = false) {
        for (id in alerts.keys - r.keys) {
            app.getSystemService(NotificationManager::class.java)!!.cancel(id, ALERT)
        }
        val cleared = alerts.keys - r.keys
        prefs.edit()
            .putString("alarms", JSONArray(a.map {
                JSONObject().put("id", it.id).put("hour", it.hour).put("minute", it.minute)
                    .put("days", it.days).put("label", it.label).put("enabled", it.enabled)
                    .put("vibrate", it.vibrate).put("sound", it.sound)
                    .put("next", it.next).put("snoozed", it.snoozed)
            }).toString())
            .putString("timers", JSONArray(t.map {
                JSONObject().put("id", it.id).put("duration", it.duration).put("label", it.label)
                    .put("end", it.end).put("left", it.left).put("wallEnd", it.wallEnd)
            }).toString())
            .putString("alerts", JSONArray(r.map { JSONObject().put("id", it.key).put("at", it.value) }).toString())
            .putInt("boot", boot).putLong("revision", prefs.getLong("revision", 0) + 1).commit()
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

    fun save(alarm: Alarm) {
        val updated = alarm.scheduled(wallTime())
        val list = alarms
        write(if (list.any { it.id == alarm.id }) list.map { if (it.id == alarm.id) updated else it }
            else list + updated, timers, alerts - alarm.id)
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
    fun delete(id: String) = write(alarms.filterNot { it.id == id }, timers.filterNot { it.id == id }, alerts - id)

    fun dismiss(id: String) {
        if (id in ringing) reset(id)
    }
    fun snooze(id: String) {
        if (id !in ringing) return
        val now = wallTime()
        write(alarms.map { if (it.id == id) it.copy(enabled = true, snoozed = true, next = now + RING_LIMIT) else it },
            timers.map { if (it.id == id) it.runFor(RING_LIMIT, elapsedRealtime(), now) else it }, alerts - id)
    }

    fun reconcile(timeChanged: Boolean = false) {
        val now = wallTime()
        val elapsed = elapsedRealtime()
        val reboot = prefs.getInt("boot", boot) != boot
        val a = alarms.map {
            if (it.enabled && !it.snoozed && (timeChanged || it.next == 0L)) it.scheduled(now) else it
        }
        val t = timers.map { if (timeChanged || reboot) it.restored(reboot, elapsed, now) else it }
        val r = alerts.filterValues { now - it in 0 until RING_LIMIT }
        if (reboot || a != alarms || t != timers || r != alerts) write(a, t, r) else arm()
    }

    internal fun fire() {
        val now = wallTime()
        val elapsed = elapsedRealtime()
        val r = alerts.toMutableMap()
        val a = alarms.map {
            if (it.enabled && it.next <= now) {
                if (now - it.next < RING_LIMIT) r[it.id] = now
                it.fired(now)
            } else it
        }
        val t = timers.map {
            if (it.running && it.end <= elapsed) {
                r[it.id] = now
                it.copy(end = 0, wallEnd = 0, left = 0)
            } else it
        }
        write(a, t, r, firing = true)
        if (r.isEmpty()) return
        try {
            app.startForegroundService(Intent(app, RingService::class.java))
        } catch (_: IllegalStateException) {
            // An inexact wakeup may lack permission to start a background service.
            val manager = app.getSystemService(NotificationManager::class.java)!!
            if (manager.areNotificationsEnabled()) for (id in r.keys) {
                manager.notify(id, ALERT, app.ringNotification(this, id, fallback = true))
            }
        }
    }
}

class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = ClockStore(context)
        when (intent.action) {
            FIRE -> store.fire()
            SNOOZE -> intent.data?.schemeSpecificPart?.let(store::snooze)
            DISMISS -> intent.data?.schemeSpecificPart?.let(store::dismiss)
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> store.reconcile(true)
            else -> store.reconcile()
        }
    }
}
