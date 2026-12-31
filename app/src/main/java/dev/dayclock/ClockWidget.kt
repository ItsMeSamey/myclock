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
        views.setInt(R.id.widget_clocks, "setBackgroundColor", palette.surface)
        views.removeAllViews(R.id.widget_clocks)
        for (zone in listOf<String?>(null) + context.worldZones().take(2)) {
            val row = RemoteViews(context.packageName, R.layout.widget_clock_row)
            row.setTextViewText(R.id.widget_city, zone?.city() ?: "Local time")
            row.setTextColor(R.id.widget_city, palette.onSurfaceVariant)
            row.setTextColor(R.id.widget_time, palette.onSurface)
            row.setString(R.id.widget_time, "setTimeZone", zone)
            views.addView(R.id.widget_clocks, row)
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
        val views = RemoteViews(context.packageName, R.layout.clock_widget)
        val open = Intent(context, ClockActivity::class.java).putExtra("tab", 0)
        views.setOnClickPendingIntent(R.id.widget_clocks, PendingIntent.getActivity(context, 2, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        views.setInt(R.id.widget_clocks, "setBackgroundColor", palette.surface)
        views.removeAllViews(R.id.widget_clocks)
        val row = RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
        val label = if (alarm == null) "No upcoming alarms" else {
            val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(alarm.next))
            val day = android.text.format.DateFormat.format("EEE", alarm.next)
            "$day  $time   ·   " + alarm.label.ifBlank { "Next alarm" }
        }
        row.setTextViewText(android.R.id.text1, label)
        row.setTextColor(android.R.id.text1, palette.onSurface)
        views.addView(R.id.widget_clocks, row)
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
