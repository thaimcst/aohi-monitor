package com.thaimcst.aohimonitor.ble

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.thaimcst.aohimonitor.MainActivity
import com.thaimcst.aohimonitor.R

class AohiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context))
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(context, AohiWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildRemoteViews(context)
                for (id in ids) {
                    mgr.updateAppWidget(id, views)
                }
            } catch (_: Exception) {
            }
        }

        private fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_aohi_live)
            views.setTextViewText(R.id.widget_title, AohiLiveBridge.titleText)
            views.setTextViewText(R.id.widget_status, AohiLiveBridge.statusText)
            views.setTextViewText(
                R.id.widget_watts,
                if (AohiLiveBridge.isConnected || AohiLiveBridge.isDemo) "%.1f W".format(AohiLiveBridge.totalWatts) else "-- W"
            )
            views.setTextViewText(
                R.id.widget_temp,
                AohiLiveBridge.tempC?.let { "$it °C" } ?: "-- °C"
            )
            views.setTextViewText(R.id.widget_ports, AohiLiveBridge.portsSummary)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pi = PendingIntent.getActivity(context, 4202, launchIntent, flags)
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            return views
        }
    }
}
