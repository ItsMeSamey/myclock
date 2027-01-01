package app.itsmesamey.myclock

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

internal const val RING_CHANNEL = "ringing"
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
    val channel = NotificationChannel(if (fallback) "backup" else RING_CHANNEL,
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
        .addAction(if (timer == null) action(SNOOZE, "Snooze $DEFAULT_SNOOZE min") else action(REPEAT_TIMER, "Repeat timer"))
        .addAction(action(DISMISS, "Dismiss")).build()
}

// Recover the persisted age once, then ignore wall-clock adjustments during playback.
internal class RingRamp(firedAt: Long, now: Long, private val started: Long, private val timer: Boolean) {
    private val age = (now - firedAt).coerceIn(0L, RING_LIMIT)
    val remaining = RING_LIMIT - age
    @Volatile private var restartAt = Long.MIN_VALUE
    fun quiet(now: Long) { restartAt = now + 5000L }
    fun gain(elapsed: Long): Float {
        val restart = restartAt
        if (restart != Long.MIN_VALUE) return ((elapsed - restart) / 60_000f).coerceIn(0f, 1f)
        return if (timer) 1f
        else ((age + (elapsed - started).coerceAtLeast(0)) / 60_000f).coerceAtMost(1f)
    }
}

// A timer must not mask a wake alarm. Preemption never changes the original deadlines.
internal fun Map<String, Long>.audibleAlert(alarms: List<Alarm>): Map.Entry<String, Long>? =
    entries.firstOrNull { alert -> alarms.any { it.id == alert.key } } ?: entries.firstOrNull()

class RingService : Service() {
    companion object {
        private var instance: RingService? = null
        val active get() = instance != null
        fun quiet() = instance?.quietCurrent()
    }
    private lateinit var store: ClockStore
    private lateinit var unsubscribe: () -> Unit
    private val handler = Handler(Looper.getMainLooper())
    private val wake by lazy { getSystemService(PowerManager::class.java)!!
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "myclock:ring").apply { setReferenceCounted(false) } }
    private val vibrator by lazy { getSystemService(Vibrator::class.java)!! }
    private val audio = HandlerThread("Alarm sound").apply { start() }
    private val player = Handler(audio.looper)
    private var sound: Ringtone? = null
    private var beeper: ToneGenerator? = null
    @Volatile private var current: Map.Entry<String, Long>? = null
    private var expiring: Map.Entry<String, Long>? = null
    private var count = 0
    private var currentRamp: RingRamp? = null

    private fun quietCurrent() {
        val alert = current ?: return
        currentRamp?.quiet(SystemClock.elapsedRealtime())
        vibrate()
        player.post {
            if (current === alert) {
                runCatching { sound?.volume = 0f }
                runCatching { beeper?.stopTone() }
            }
        }
    }

    private fun vibrate() {
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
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
        val alarms = store.alarms
        val alert = alerts.audibleAlert(alarms) ?: return stopSelf()
        val oldest = alerts.entries.first()
        if (expiring != oldest) {
            expiring = oldest
            handler.removeCallbacksAndMessages(null)
            val remaining = (oldest.value + RING_LIMIT - System.currentTimeMillis()).coerceIn(0L, RING_LIMIT)
            handler.postDelayed({ store.timeout(oldest.key, oldest.value) }, remaining)
        }
        val id = alert.key
        if (current != alert || count != alerts.size) {
            count = alerts.size
            startForeground(ALERT, ringNotification(store, id))
        }
        if (current == alert) return
        current = alert
        wake.acquire(RING_LIMIT + 5000)
        val alarm = alarms.find { it.id == id }
        val ramp = RingRamp(alert.value, System.currentTimeMillis(), SystemClock.elapsedRealtime(), alarm == null)
        currentRamp = ramp
        if (ramp.remaining == 0L) return
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        vibrator.cancel()
        if (alarm == null || alarmVibration()) vibrate()
        // Custom sounds may require slow provider I/O. Keep dismiss and vibration responsive.
        player.post {
            stopAudio()
            if (current === alert) play(alert, alarm, attributes, ramp)
        }
    }

    private fun play(alert: Map.Entry<String, Long>, alarm: Alarm?, attributes: AudioAttributes, ramp: RingRamp) {
        val sources = listOfNotNull(alarm?.sound?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
        fun gain() = ramp.gain(SystemClock.elapsedRealtime())
        fun monitor(tone: Ringtone) {
            if (current !== alert || sound !== tone) return
            val volume = gain()
            val playing = runCatching {
                if (tone.volume != volume) tone.volume = volume
                tone.isPlaying
            }.getOrDefault(false)
            if (playing) player.postDelayed({ monitor(tone) }, if (volume < 1f) 250L else 1000L)
            else {
                stopAudio()
                play(alert, alarm, attributes, ramp)
            }
        }
        for (uri in sources.distinct()) {
            if (current !== alert) return
            val tone = runCatching { RingtoneManager.getRingtone(this, uri) }.getOrNull() ?: continue
            val playing = runCatching {
                tone.audioAttributes = attributes
                tone.isLooping = true
                tone.volume = gain()
                if (current === alert) tone.play()
                tone.isPlaying
            }.getOrDefault(false)
            if (playing && current === alert) {
                sound = tone
                player.postDelayed({ monitor(tone) }, 250)
                return
            }
            runCatching { tone.stop() }
        }
        // ToneGenerator has no gain setter. Replace it between beeps only while ramping.
        var level = -1
        fun beep() {
            if (current !== alert) return
            val next = (gain() * 100).toInt()
            if (beeper == null || next != level) {
                stopAudio()
                level = next
                beeper = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, level) }.getOrNull()
            }
            val played = runCatching { beeper?.startTone(ToneGenerator.TONE_PROP_BEEP2, 500) == true }
                .getOrDefault(false)
            if (played) player.postDelayed({ beep() }, 1000)
            else {
                stopAudio()
                player.postDelayed({ if (current === alert) play(alert, alarm, attributes, ramp) }, 1000)
            }
        }
        beep()
    }

    private fun stopAudio() {
        runCatching { sound?.stop() }
        sound = null
        runCatching { beeper?.release() }
        beeper = null
    }

    override fun onDestroy() {
        instance = null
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
