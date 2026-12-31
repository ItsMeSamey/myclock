package dev.dayclock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import smallthingz.ui.components.NativeThemeMode
import smallthingz.ui.components.NativeUiAppearance

class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val dark = NativeThemeMode.SYSTEM.isDark(context.resources.configuration)
        val palette = NativeUiAppearance.Default.resolveColorScheme(context, dark)
        val open = Intent(context, ClockActivity::class.java).putExtra("tab", 1)
        val views = RemoteViews(context.packageName, R.layout.clock_widget)
        views.setOnClickPendingIntent(R.id.widget_clocks, PendingIntent.getActivity(context, 1, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        views.setTextColor(R.id.widget_local, palette.primary)
        views.setTextColor(R.id.widget_date, palette.onSurfaceVariant)
        views.removeAllViews(R.id.widget_cities)
        for (zone in context.worldZones().take(2)) {
            val row = RemoteViews(context.packageName, R.layout.widget_clock_row)
            row.setTextViewText(R.id.widget_city, zone.city())
            row.setTextColor(R.id.widget_city, palette.onSurfaceVariant)
            row.setTextColor(R.id.widget_time, palette.onSurface)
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
        val dark = NativeThemeMode.SYSTEM.isDark(context.resources.configuration)
        val palette = NativeUiAppearance.Default.resolveColorScheme(context, dark)
        val views = RemoteViews(context.packageName, R.layout.alarm_widget)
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
        views.setTextColor(R.id.widget_alarm_time, palette.primary)
        views.setTextColor(R.id.widget_alarm_label, palette.onSurface)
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
