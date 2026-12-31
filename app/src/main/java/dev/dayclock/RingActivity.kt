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
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        for ((id, at) in alerts.entries.sortedBy { it.key in timers }) {
            val timer = timers[id]
            val label = timer?.label ?: alarms[id]?.label.orEmpty()
            val kind = if (timer == null) "Alarm" else "Timer finished"
            body.addView(ui.text(label.ifBlank { kind }, NativeTypographyRole.TITLE_LARGE, muted = true),
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(24) })
            body.addView(NativeText(this, ui.colors.pageControls, NativeTextStyle(weight = 500,letterSpacing = -.035f)).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(18, 72, 1, TypedValue.COMPLEX_UNIT_SP)
                text = if (timer == null) time.format(Date(at)) else DateUtils.formatElapsedTime(timer.duration / 1000)
            }, -1, dp(104))
            val action = if (timer == null) ui.snoozePad { minutes ->
                if (store.alerts[id] == at) store.snooze(id,minutes)
            } else ui.command("Repeat timer",true) {
                if (store.alerts[id] == at) store.resume(id)
            }
            val width = if (resources.configuration.screenWidthDp > 440) dp(390) else -1
            body.addView(action, LinearLayout.LayoutParams(width,if(timer==null) -2 else dp(72)).apply { topMargin=dp(24) })
            body.addView(ui.command("Dismiss") { if (store.alerts[id] == at) store.dismiss(id) },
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
