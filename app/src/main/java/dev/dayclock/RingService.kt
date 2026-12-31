package dev.dayclock

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.*

private const val CHANNEL = "ringing"
internal const val ALERT = 41

internal fun Context.startRinging(store: ClockStore) {
    try {
        startForegroundService(Intent(this, RingService::class.java))
    } catch (_: IllegalStateException) {
        // An inexact wakeup may lack permission to start a foreground service.
        val manager = getSystemService(NotificationManager::class.java)!!
        if (manager.areNotificationsEnabled()) for (id in store.ringing) {
            manager.notify(id, ALERT, ringNotification(store, id, fallback = true))
        }
    }
}

internal fun Context.missedNotification(id: String, at: Long, label: String, timer: Boolean) {
    val manager = getSystemService(NotificationManager::class.java)!!
    if (!manager.areNotificationsEnabled()) return
    val channel = NotificationChannel("missed", "Missed alerts", NotificationManager.IMPORTANCE_LOW)
    manager.createNotificationChannel(channel)
    val tab = if (timer) 2 else 0
    val open = Intent(this, ClockActivity::class.java).putExtra("tab", tab)
    val notice = Notification.Builder(this, channel.id).setSmallIcon(R.drawable.ic_clock)
        .setContentTitle(if (timer) "Missed timer" else "Missed alarm")
        .setContentText(label.ifBlank { android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(at)) })
        .setWhen(at).setShowWhen(true).setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(this, 100 + tab, open, PendingIntent.FLAG_IMMUTABLE))
        .build()
    manager.notify(id, 42, notice)
}

private fun Context.ringNotification(store: ClockStore, id: String, fallback: Boolean = false): Notification {
    val channel = NotificationChannel(if (fallback) "backup" else CHANNEL,
        if (fallback) "Backup alerts" else "Alarms and timers", NotificationManager.IMPORTANCE_HIGH)
    if (fallback) {
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    } else channel.setSound(null, null)
    getSystemService(NotificationManager::class.java)!!.createNotificationChannel(channel)
    val alarm = store.alarms.find { it.id == id }
    val timer = store.timers.find { it.id == id }
    val title = alarm?.label?.ifBlank { "Alarm" } ?: timer?.label?.ifBlank { "Timer" } ?: "Clock"
    val alerts = store.alerts
    val others = alerts.size - 1
    val minutes = alarm?.snoozeMinutes ?: 10
    val detail = if (alarm == null) "Time’s up" else "Alarm ringing"
    val open = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
    fun action(name: String, text: String): Notification.Action {
        val intent = Intent(this, ClockReceiver::class.java).setAction(name).setData(Uri.parse("clock://alert/${alerts[id]}").buildUpon().appendPath(id).build())
            .putExtra("at", alerts.getValue(id))
        return Notification.Action.Builder(null, text,
            PendingIntent.getBroadcast(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)).build()
    }
    return Notification.Builder(this, channel.id)
        .setSmallIcon(R.drawable.ic_clock).setContentTitle(title)
        .setContentText(if (fallback || others == 0) detail else "$detail · $others more")
        .apply {
            if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC)
        .setContentIntent(open).setFullScreenIntent(open, true).setOngoing(true).setTimeoutAfter(if (fallback) RING_LIMIT else 0L)
        .addAction(action(SNOOZE, "Snooze $minutes min")).addAction(action(DISMISS, "Dismiss")).build()
}

class RingService : Service() {
    companion object {
        var active = false
            private set
    }
    private lateinit var store: ClockStore
    private lateinit var unsubscribe: () -> Unit
    private val handler = Handler(Looper.getMainLooper())
    private val wake by lazy { getSystemService(PowerManager::class.java)!!
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dayclock:ring").apply { setReferenceCounted(false) } }
    private val vibrator by lazy { getSystemService(Vibrator::class.java)!! }
    private val audio = HandlerThread("Alarm sound").apply { start() }
    private val player = Handler(audio.looper)
    private var sound: Ringtone? = null
    private var beeper: ToneGenerator? = null
    @Volatile private var current: String? = null
    private var count = 0

    override fun onCreate() {
        super.onCreate()
        active = true
        store = ClockStore(this)
        unsubscribe = store.observe { update() }
    }

    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        update()
        return START_STICKY
    }

    private fun update() {
        val alerts = store.alerts
        val alert = alerts.entries.firstOrNull() ?: return stopSelf()
        val id = alert.key
        if (current != id || count != alerts.size) {
            count = alerts.size
            startForeground(ALERT, ringNotification(store, id))
        }
        if (current == id) return
        current = id
        wake.acquire(RING_LIMIT + 5000)
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ store.timeout(id, alert.value) },
            (alert.value + RING_LIMIT - System.currentTimeMillis()).coerceIn(0L, RING_LIMIT))
        val alarm = store.alarms.find { it.id == id }
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        vibrator.cancel()
        if (alarm?.vibrate != false) vibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0), attributes)
        // Custom sounds may require slow provider I/O. Keep dismiss and vibration responsive.
        player.post {
            stopAudio()
            if (current == id) play(id, alarm, attributes)
        }
    }

    private fun play(id: String, alarm: Alarm?, attributes: AudioAttributes) {
        val sources = listOfNotNull(alarm?.sound?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        for (uri in sources.distinct()) {
            val tone = runCatching { RingtoneManager.getRingtone(this, uri) }.getOrNull() ?: continue
            if (current != id) return
            val playing = runCatching {
                tone.audioAttributes = attributes
                tone.isLooping = true
                tone.play()
                tone.isPlaying
            }.getOrDefault(false)
            if (playing && current == id) {
                sound = tone
                return
            }
            runCatching { tone.stop() }
        }
        // No usable alarm sounds, including before first unlock.
        val fallback = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 90) }.getOrNull() ?: return
        beeper = fallback
        fun beep() {
            if (current != id || beeper !== fallback) return
            fallback.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
            player.postDelayed({ beep() }, 1000)
        }
        beep()
    }

    private fun stopAudio() {
        runCatching { sound?.stop() }
        sound = null
        beeper?.release()
        beeper = null
    }

    override fun onDestroy() {
        active = false
        unsubscribe()
        handler.removeCallbacksAndMessages(null)
        current = null
        player.post { stopAudio() }
        audio.quitSafely()
        vibrator.cancel()
        if (wake.isHeld) wake.release()
        super.onDestroy()
    }
}
