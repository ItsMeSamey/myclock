package dev.dayclock

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.*

private const val CHANNEL = "ringing"
internal const val ALERT = 41

internal fun Context.ringNotification(store: ClockStore, id: String, fallback: Boolean = false): Notification {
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
    val others = store.ringing.size - 1
    val detail = if (alarm == null) "Time’s up" else "Alarm ringing"
    val open = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
    fun action(name: String, text: String): Notification.Action {
        val intent = Intent(this, ClockReceiver::class.java).setAction(name).setData(Uri.fromParts("clock", id, null))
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
        .addAction(action(SNOOZE, "Snooze 10 min")).addAction(action(DISMISS, "Dismiss")).build()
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
    private var sound: Ringtone? = null
    private var current: String? = null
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
        handler.postDelayed({ store.dismiss(id) },
            (alert.value + RING_LIMIT - System.currentTimeMillis()).coerceIn(0L, RING_LIMIT))
        val alarm = store.alarms.find { it.id == id }
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        vibrator.cancel()
        if (alarm?.vibrate != false) vibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0), attributes)
        sound?.stop()
        val sources = listOfNotNull(alarm?.sound?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        sound = sources.firstNotNullOfOrNull { uri ->
            runCatching {
                RingtoneManager.getRingtone(this, uri)?.apply {
                    audioAttributes = attributes
                    isLooping = true
                    play()
                }?.takeIf { it.isPlaying }
            }.getOrNull()
        }
    }

    override fun onDestroy() {
        active = false
        unsubscribe()
        handler.removeCallbacksAndMessages(null)
        sound?.stop()
        vibrator.cancel()
        if (wake.isHeld) wake.release()
        super.onDestroy()
    }
}
