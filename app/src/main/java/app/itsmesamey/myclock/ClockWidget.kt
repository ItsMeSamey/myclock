package app.itsmesamey.myclock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import smallthingz.ui.components.NativeThemeMode
import smallthingz.ui.components.NativeColorScheme
import smallthingz.ui.components.NativeUiAppearance
import android.os.Build

private class WidgetColors(context: Context) {
    private val mode = context.clockTheme()
    private val light = NativeUiAppearance.Default.resolveColorScheme(context, mode == NativeThemeMode.DARK)
    private val dark = NativeUiAppearance.Default.resolveColorScheme(context, mode != NativeThemeMode.LIGHT)
    private val current = if (NativeThemeMode.SYSTEM.isDark(context.resources.configuration)) dark else light

    // Android 12+ lets the host switch palettes without a provider update.
    fun paint(views: RemoteViews, id: Int, color: (NativeColorScheme) -> Int) {
        val method = if (id == R.id.widget_surface) "setColorFilter" else "setTextColor"
        if (Build.VERSION.SDK_INT >= 31) views.setColorInt(id, method, color(light), color(dark))
        else views.setInt(id, method, color(current))
    }
}

class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val colors = WidgetColors(context)
        val open = Intent(context, ClockActivity::class.java).putExtra("tab", 1)
        val views = RemoteViews(context.packageName, R.layout.clock_widget)
        colors.paint(views, R.id.widget_surface) { it.surfaceContainerHigh }
        views.setOnClickPendingIntent(R.id.widget_clocks, PendingIntent.getActivity(context, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        colors.paint(views, R.id.widget_local) { it.primary }
        colors.paint(views, R.id.widget_date) { it.onSurfaceVariant }
        views.removeAllViews(R.id.widget_cities)
        for (zone in context.worldZones().take(2)) {
            val row = RemoteViews(context.packageName, R.layout.widget_clock_row)
            row.setTextViewText(R.id.widget_city, zone.city())
            colors.paint(row, R.id.widget_city) { it.onSurfaceVariant }
            colors.paint(row, R.id.widget_time) { it.onSurface }
            row.setString(R.id.widget_time, "setTimeZone", zone.zoneId())
            views.addView(R.id.widget_cities, row)
        }
        manager.updateAppWidget(ids, views)
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            ClockWidget().onUpdate(context, manager,
                manager.getAppWidgetIds(ComponentName(context, ClockWidget::class.java)))
        }
    }
}

class AlarmWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val alarm = ClockStore(context).alarms.filter { it.enabled }.minByOrNull { it.next }
        val colors = WidgetColors(context)
        val views = RemoteViews(context.packageName, R.layout.alarm_widget)
        colors.paint(views, R.id.widget_surface) { it.surfaceContainerHigh }
        val open = Intent(context, ClockActivity::class.java).putExtra("tab", 0)
        views.setOnClickPendingIntent(R.id.widget_clocks, PendingIntent.getActivity(context, 2, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        val time = alarm?.let { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(it.next)) }
        val label = if (alarm == null) "Tap to set an alarm" else {
            val day = android.text.format.DateFormat.format("EEE, MMM d", alarm.next)
            "$day\n" + alarm.label.ifBlank { "Next alarm" }
        }
        views.setTextViewText(R.id.widget_alarm_time, time ?: "No alarm")
        views.setTextViewText(R.id.widget_alarm_label, label)
        colors.paint(views, R.id.widget_alarm_time) { it.primary }
        colors.paint(views, R.id.widget_alarm_label) { it.onSurface }
        manager.updateAppWidget(ids, views)
    }

    companion object {
        fun refresh(context: Context) {
            if (!context.getSystemService(android.os.UserManager::class.java)!!.isUserUnlocked) return
            val manager = AppWidgetManager.getInstance(context)
            AlarmWidget().onUpdate(context, manager, manager.getAppWidgetIds(ComponentName(context, AlarmWidget::class.java)))
        }
    }
}
