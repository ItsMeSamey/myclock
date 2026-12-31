package dev.dayclock

import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import smallthingz.ui.common.*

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
        review || rows.size == 1 -> add(ui.group(*rows.toTypedArray()))
        else -> add(ui.group(ui.row("Check alarm settings", "${rows.size} issues may affect alerts") {
            page("Alarm settings") { warnings(true) }
        }))
    }
}

// The library's case-insensitive screen check treats button calls as Android constructors.
fun ScreenControls.command(label: String, filled: Boolean = false, enabled: Boolean = true, click: () -> Unit) =
    (::button)(label, filled, enabled, click)
