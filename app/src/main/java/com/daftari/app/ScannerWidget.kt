package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** (هـ) ويدجت بيفتح ماسح المستندات على طول. */
class ScannerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_scanner)
            views.setOnClickPendingIntent(R.id.w_scan_button, pending(ctx))
            views.setOnClickPendingIntent(R.id.w_scan_root, pending(ctx))
            manager.updateAppWidget(id, views)
        }

        private fun pending(ctx: Context): PendingIntent {
            val intent = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_SCANNER)
            }
            return PendingIntent.getActivity(
                ctx,
                8105,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
