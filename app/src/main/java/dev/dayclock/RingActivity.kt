package dev.dayclock

import android.app.Activity
import android.media.AudioManager
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import smallthingz.ui.common.ScreenControls
import smallthingz.ui.components.NativeText
import smallthingz.ui.components.NativeTextStyle
import smallthingz.ui.components.NativeThemeMode
import smallthingz.ui.text.NativeTypographyRole
import java.util.Date

class RingActivity : Activity() {
    private val store by lazy { ClockStore(this) }
    private var controls: ScreenControls? = null
    private var unsubscribe: (() -> Unit)? = null
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_ALARM
        unsubscribe = store.observe(::render)
        render()
    }

    private fun render() {
        val alerts = store.alerts
        if (alerts.isEmpty()) return finish()
        controls?.close()
        val ui = materialScreen(NativeThemeMode.DARK)
        controls = ui
        val alarms = store.alarms.associateBy { it.id }
        val timers = store.timers.associateBy { it.id }
        val time = DateFormat.getTimeFormat(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        if (alerts.size == 1) body.addView(android.widget.ImageView(this).apply { setImageDrawable(Dial(ui.colors).apply { this.time = java.time.Instant.ofEpochMilli(alerts.values.first()).atZone(java.time.ZoneId.systemDefault()).toLocalTime() }) },dp(150),dp(150))
        if (alerts.size > 1) body.addView(ui.text("${alerts.size} alerts", NativeTypographyRole.TITLE_MEDIUM))
        for ((id, at) in alerts.entries.sortedBy { it.key in timers }) {
            val timer = timers[id]
            val label = timer?.label ?: alarms[id]?.label.orEmpty()
            val kind = if (timer == null) "Alarm" else "Timer finished"
            body.addView(ui.text(kind, muted = true),
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(24) })
            body.addView(NativeText(this, ui.colors.pageControls, NativeTextStyle(weight = 500,letterSpacing = -.035f)).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(18, 72, 1, TypedValue.COMPLEX_UNIT_SP)
                text = if (timer == null) time.format(Date(at)) else DateUtils.formatElapsedTime(timer.duration / 1000)
            }, -1, dp(104))
            if (label.isNotBlank()) body.addView(NativeText(this,ui.colors.pageControls,
                NativeTextStyle(sizeSp=24f,weight=500)).apply {
                    text = label
                    gravity = Gravity.CENTER
                    maxLines = 3
                }, -1,-2)
            val action = if (timer == null) "Snooze ${alarms[id]?.snoozeMinutes ?: 10} min" else "Repeat timer"
            body.addView(ui.command(action, filled = true) {
                if (timer == null) store.snooze(id) else store.resume(id)
            },
                LinearLayout.LayoutParams(-1, dp(72)).apply { topMargin = dp(32) })
            body.addView(ui.command("Dismiss") { store.dismiss(id) },
                LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(12) })
        }
        ui.install(ScrollView(this).apply {
            isFillViewport = true
            addView(body, -1, -2)
        })
    }

    override fun onDestroy() {
        unsubscribe?.invoke()
        controls?.close()
        super.onDestroy()
    }
}
