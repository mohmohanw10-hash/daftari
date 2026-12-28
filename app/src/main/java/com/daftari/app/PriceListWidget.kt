package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * ٥٫١٨: ويدجت «قائمة أسعار» المستقلة — كارت صغير بأصغر حجم:
 * بيعرض عدد الأصناف وآخر صنف اتضاف/اتحدّث، والدوسة بتفتح الأداة.
 */
class PriceListWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) PriceListWidget.render(context, manager, id)
    }

    override fun onEnabled(context: Context) {
        PriceListWidget.updateAll(context)
    }
}

object PriceListWidget {

    fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_pricelist)
        val lists = runCatching { PriceStore.load(ctx) }.getOrDefault(emptyList())
        val all = lists.flatMap { l -> l.items.map { l.name to it } }
        val latest = all.maxByOrNull { it.second.updated }
        if (all.isEmpty()) {
            views.setTextViewText(R.id.wp_main, "🏷 قائمة أسعار")
            views.setTextViewText(R.id.wp_sub, "دوس للإضافة")
        } else {
            views.setTextViewText(R.id.wp_main, "🏷 " + all.size + " صنف")
            if (latest != null) {
                val it = latest.second
                val cur = PricePrefs.currency(ctx)
                views.setTextViewText(
                    R.id.wp_sub,
                    latest.first + " • " + it.name + " " + num(it.sell, 2) + " " + cur
                )
            }
        }
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, "pricelist")
        }
        val pi = PendingIntent.getActivity(
            ctx,
            7800,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.wp_root, pi)
        manager.updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) {
        try {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, PriceListWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        } catch (e: Exception) {
        }
    }
}
