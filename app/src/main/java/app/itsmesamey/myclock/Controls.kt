package app.itsmesamey.myclock

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import smallthingz.ui.common.*
import smallthingz.ui.components.*

private fun Context.alarmSettings() = createDeviceProtectedStorageContext().getSharedPreferences("alarm_settings", 0)

fun Context.alarmVibration(): Boolean = alarmSettings().getBoolean("vibrate", true)

fun ClockActivity.warnings(review: Boolean = false) {
    val rows = mutableListOf<View>()
    if (review) rows.add(ui.toggle("Vibrate for alarms", alarmVibration()) {
        alarmSettings().edit().putBoolean("vibrate", it).apply()
    }.apply { tag = "Alarm vibration" })
    val nm = getSystemService(NotificationManager::class.java)!!
    val uri = Uri.parse("package:$packageName")
    fun open(intent: Intent) {
        runCatching { startActivity(intent) }
            .recoverCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)) }
            .onFailure { add(ui.text("Open Clock in system settings")) }
    }
    fun warn(label: String, action: String) {
        rows.add(ui.row(label) { open(Intent(action, uri)) })
    }
    fun needed() = review || rows.isEmpty()
    if (!store.exact) warn("Allow exact alarms", Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    val muted = getSystemService(AudioManager::class.java)!!.getStreamVolume(AudioManager.STREAM_ALARM) == 0
    if (review || (rows.isEmpty() && muted)) {
        rows.add(ui.row(if (muted) "Turn up alarm volume" else "Alarm volume") {
            open(Intent(Settings.ACTION_SOUND_SETTINGS))
        })
    }
    if (needed() && !nm.areNotificationsEnabled()) rows.add(ui.row("Allow notifications") {
        if (Build.VERSION.SDK_INT >= 33 && !getPreferences(0).getBoolean("asked",false)) {
            getPreferences(0).edit().putBoolean("asked",true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1)
        } else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
    })
    if (needed() && nm.areNotificationsEnabled() &&
        (nm.getNotificationChannel(RING_CHANNEL)?.importance ?: NotificationManager.IMPORTANCE_HIGH) < NotificationManager.IMPORTANCE_HIGH) {
        rows.add(ui.row("Enable alarm pop-ups") {
            open(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID,RING_CHANNEL))
        }.apply { tag = "Alarm channel" })
    }
    if (needed() && Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent())
        warn("Allow lock screen alarms", Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
    if (review) add(joined(*rows.toTypedArray()), 8)
    else rows.firstOrNull()?.let { add(ui.group(it).apply { tag = "Alarm fix" }, 8) }
}

// The library's case-insensitive screen check treats button calls as Android constructors.
fun ScreenControls.command(label: String, filled: Boolean = false, enabled: Boolean = true, click: () -> Unit) =
    (::button)(label, filled, enabled, click)

fun ClockActivity.digits(value: String, size: Int, muted: Boolean = false) =
    NativeText(this, ui.colors.pageControls, NativeTextStyle(sizeSp = size.toFloat(), weight = 500, letterSpacing = -.035f),
        if (muted) NativeTextRole.MUTED else NativeTextRole.CONTENT).apply {
        gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
        maxLines = 1
        fontFeatureSettings = "tnum"
        minimumHeight = dp((size * 1.22f).toInt())
        setAutoSizeTextTypeUniformWithConfiguration(minOf(14,size), size, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        text = value
    }

fun ClockActivity.stack(vararg items: View, gap: Int = 6) = android.widget.LinearLayout(this).apply {
    orientation = android.widget.LinearLayout.VERTICAL
    items.forEachIndexed { index, v ->
        addView(v, android.widget.LinearLayout.LayoutParams(-1,-2).apply { if (index > 0) topMargin = dp(gap) })
    }
}

fun ClockActivity.panel(vararg children: View) = ui.group(stack(*children, gap = 10).apply {
    setPadding(dp(18),dp(16),dp(18),dp(16))
})

fun ClockActivity.withEnd(main: View, end: View, width: Int = -2) = android.widget.LinearLayout(this).apply {
    gravity = android.view.Gravity.CENTER_VERTICAL
    addView(main, android.widget.LinearLayout.LayoutParams(0,-2,1f))
    addView(end, android.widget.LinearLayout.LayoutParams(width,-2).apply { marginStart = dp(8) })
}

fun ClockActivity.tonal(label: String, click: () -> Unit) =
    NativeMaterialButtonView(this,ui.appearance.buttons.tonal,ui.theme.textDensity,
        ui.theme.sharedFontResolver,onClick = click).apply {
        bind(label,true,ui.colors.buttonPalette)
        leases.add(this)
    }

fun Context.clockTheme() = NativeThemeMode.valueOf(alarmSettings().getString("theme", "SYSTEM")!!)

fun Context.setClockTheme(mode: NativeThemeMode) {
    alarmSettings().edit().putString("theme", mode.name).apply()
    ClockWidget.refresh(this)
    AlarmWidget.refresh(this)
}

fun ClockActivity.joined(vararg rows: View): NativeGroupLayout {
    val surface = ui.appearance.groupSurfaces.settingsGroup
    return surface.create(this).apply {
        surface.bindImmediately(this, ui.colors)
        rows.forEachIndexed { i, view ->
            addRow(view, NativeGroupLayout.LayoutParams(-1,-2).apply { dividerTop = i > 0 })
        }
    }
}

// Scale the localized day period without changing the time read by TalkBack.
internal fun String.clockFace(scale: Float = .5f): CharSequence {
    for (period in java.text.DateFormatSymbols.getInstance().amPmStrings) {
        if (period.isEmpty()) continue
        val start = indexOf(period, ignoreCase=true)
        if (start<0) continue
        val left = if (start>0 && this[start-1].isWhitespace()) start-1 else start
        val end = start+period.length
        val right = if (end<length && this[end].isWhitespace()) end+1 else end
        return android.text.SpannableString(this).apply {
            setSpan(android.text.style.RelativeSizeSpan(scale),left,right,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    return this
}

fun ClockActivity.outlinedSection(vararg children: View) = ui.group(*children).apply {
    setPaletteImmediately(ui.colors.background, ui.colors.border)
    elevation = resources.displayMetrics.density * 1.5f
}

internal fun ClockActivity.playControl(label: String, running: Boolean = false, click: () -> Unit) =
    ui.command(label, true, click = click).apply {
        tag = "Playback"
        minimumHeight = dp(56)
        compactPadding = true
        val glyph = if (running) smallthingz.ui.icons.MaterialRoundedIcon.Pause else smallthingz.ui.icons.MaterialRoundedIcon.PlayArrow
        setLeadingIcon(smallthingz.ui.icons.MaterialRoundedIconDrawable(glyph, resources.displayMetrics.density, ui.colors.onPrimary))
    }

internal fun ClockActivity.controlInset() = dp(((resources.configuration.screenHeightDp - 480) / 5).coerceIn(20,88))

internal fun ClockActivity.itemSection(vararg rows: View) = ui.group(*rows).apply {
    setPaletteImmediately(ui.colors.surfaceContainer, ui.colors.border)
}

internal fun ClockActivity.selectable(card: NativeGroupLayout, id: String, label: String): View {
    card.setOnLongClickListener { selectCard(id); true }
    if (!selecting) return card
    val checked = id in selectedIds
    if (checked) card.setPaletteImmediately(ui.colors.primaryContainer,ui.colors.primary)
    card.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    return object : android.widget.FrameLayout(this) {
        override fun onInterceptTouchEvent(event: android.view.MotionEvent) = true
    }.apply {
        tag = "Select $id"
        contentDescription = label
        isSelected = checked
        descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        addView(card,-1,-2)
        val icon = if (checked) smallthingz.ui.icons.MaterialRoundedIcon.CheckCircle else smallthingz.ui.icons.MaterialRoundedIcon.RadioButtonUnchecked
        addView(ui.action(icon,"Select $label") { selectCard(id) }.apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }, android.widget.FrameLayout.LayoutParams(dp(48),dp(48),android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END).apply { marginEnd=dp(4) })
        setOnClickListener { selectCard(id) }
        setOnLongClickListener { selectCard(id); true }
    }
}
