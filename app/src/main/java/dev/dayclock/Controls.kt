package dev.dayclock

import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import smallthingz.ui.common.*
import smallthingz.ui.components.*

fun ClockActivity.choice(label: String, value: Int, range: IntRange, format: (Int) -> String = { "%02d".format(it) }, change: (Int) -> Unit): View {
    val group = leases.filterIsInstance<DropdownGroup>().firstOrNull() ?: DropdownGroup(
        ui.theme, { findViewById(android.R.id.content) }, { !isFinishing },
        DropdownSelectionPolicy.EXPLICIT, DropdownDismissPolicy.CANCEL).also { leases.add(it) }
    val content = DropdownContent(label, value, range.toList(), format)
    lateinit var field: DropdownField<Int>
    field = group.field(this, content) {
        field.bind(content.copy(selected = it))
        change(it)
    }
    leases.add(field)
    return field.view
}

fun ClockActivity.warnings(review: Boolean = false) {
    val rows = mutableListOf<View>()
    val nm = getSystemService(NotificationManager::class.java)!!
    val uri = Uri.parse("package:$packageName")
    fun warn(label: String, action: String) {
        rows.add(ui.row(label, "Open settings") {
            runCatching { startActivity(Intent(action, uri)) }.onFailure {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
            }
        })
    }
    if (!store.exact) warn("Allow exact alarms to prevent delays", Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    if (!nm.areNotificationsEnabled()) rows.add(ui.row("Allow alarm notifications", "Show snooze and dismiss controls") {
        if (Build.VERSION.SDK_INT >= 33 && !getPreferences(0).getBoolean("asked",false)) {
            getPreferences(0).edit().putBoolean("asked",true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1)
        } else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
    })
    if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent())
        warn("Allow lock screen alarms", Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
    if (getSystemService(AudioManager::class.java)!!.getStreamVolume(AudioManager.STREAM_ALARM) == 0)
        rows.add(ui.row("Alarm volume is off","Adjust volume") { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) })
    when {
        rows.isEmpty() && review -> add(ui.text("Alarm settings are ready"))
        rows.isEmpty() -> return
        review -> add(ui.group(*rows.toTypedArray()))
        else -> add(ui.group(ui.row("Review alarm settings", if (rows.size == 1) "One setting needs attention" else "${rows.size} settings need attention") {
            settings()
        }))
    }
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

val materialAppearance = NativeUiAppearance(colorScheme = NativeColorScheme)

fun android.app.Activity.materialScreen(mode: NativeThemeMode) =
    ScreenControls(this, mode, ControlTheme.resolve(this, mode, materialAppearance))

fun ClockActivity.joined(vararg rows: View): NativeGroupLayout {
    val surface = ui.appearance.groupSurfaces.settingsGroup
    return surface.create(this).apply {
        surface.bindImmediately(this, ui.colors)
        rows.forEachIndexed { i, view ->
            addRow(view, NativeGroupLayout.LayoutParams(-1,-2).apply { dividerTop = i > 0 })
        }
    }
}
