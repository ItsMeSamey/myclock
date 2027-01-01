package app.itsmesamey.myclock

import android.app.Activity
import android.media.AudioManager
import android.os.Bundle
import android.text.TextUtils
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import smallthingz.ui.common.ScreenControls
import smallthingz.ui.components.NativeMaterialButtonView
import smallthingz.ui.components.NativeText
import smallthingz.ui.components.NativeTextStyle
import smallthingz.ui.icons.MaterialRoundedIcon
import smallthingz.ui.icons.MaterialRoundedIconDrawable
import java.util.Date

class RingActivity : Activity() {
    private val store by lazy { ClockStore(this) }
    private var controls: ScreenControls? = null
    private var unsubscribe: (() -> Unit)? = null
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()


    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN)
            return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) RingService.quiet()
        return true
    }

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
        val ui = ScreenControls(this, clockTheme())
        controls = ui
        val alarms = store.alarms.associateBy { it.id }
        val timers = store.timers.associateBy { it.id }
        val config = resources.configuration
        val compact = config.screenHeightDp < 720 || config.screenWidthDp < 360
        val width = dp(minOf(config.screenWidthDp-32, 368))
        val dial = minOf(width, dp(if (compact) 260 else 312))
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        for ((id, at) in alerts.entries.sortedBy { it.key in timers }) {
            val timer = timers[id]
            val label = timer?.label ?: alarms[id]?.label.orEmpty()
            val kind = if (timer == null) "Alarm" else "Timer finished"
            val heading = NativeText(this, ui.colors.pageControls, NativeTextStyle(18f, weight = 500)).apply {
                text = label.ifBlank { kind }
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(ui.colors.onSurfaceVariant)
                val icon = getDrawable(if (timer == null) R.drawable.ic_alarm else R.drawable.ic_hourglass_empty)
                    ?.mutate()?.apply { setTint(ui.colors.onSurfaceVariant) }
                compoundDrawablePadding = dp(8)
                setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null)
            }
            body.addView(heading, LinearLayout.LayoutParams(-2, -2).apply {
                if (body.childCount > 0) topMargin = dp(48)
            })
            body.addView(NativeText(this, ui.colors.pageControls, NativeTextStyle(weight = 400,letterSpacing = -.045f)).apply {
                gravity = Gravity.CENTER
                maxLines = 1
                fontFeatureSettings = "tnum"
                setAutoSizeTextTypeUniformWithConfiguration(18, if (compact) 84 else 104, 1, TypedValue.COMPLEX_UNIT_SP)
                text = if (timer == null) DateFormat.getTimeFormat(this@RingActivity).format(Date(at)).clockFace(.34f) else DateUtils.formatElapsedTime(timer.duration / 1000)
            }, width, dp(if (compact) 106 else 132))
            val action = if (timer == null) ui.snoozePad { minutes ->
                if (store.alerts[id] == at) store.snooze(id,minutes)
            } else ui.command("Repeat timer",true) {
                if (store.alerts[id] == at) store.resume(id)
            }
            val size = if (timer == null) dial else width
            body.addView(action, LinearLayout.LayoutParams(size, if (timer == null) size else dp(64)).apply {
                topMargin = dp(if (compact) 20 else 36)
            })
            val dismiss = ui.ringTonal(this, "Dismiss") { if (store.alerts[id] == at) store.dismiss(id) }.apply {
                setLeadingIcon(MaterialRoundedIconDrawable(MaterialRoundedIcon.Close,
                    resources.displayMetrics.density, ui.colors.buttonPalette.onTonal))
            }
            body.addView(dismiss, LinearLayout.LayoutParams(width, dp(64)).apply {
                topMargin = dp(if (timer != null) 12 else if (compact) 28 else 44)
            })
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

internal fun ScreenControls.ringTonal(context: android.content.Context, label: String, click: () -> Unit) =
    NativeMaterialButtonView(context, appearance.buttons.tonal, theme.textDensity,
        theme.sharedFontResolver, onClick = click).apply {
        bind(label, true, colors.buttonPalette)
        doOnAttach { doOnDetach { close() } }
    }
