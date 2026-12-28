package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** ٥٫٢٦: ويدجتس «روابطي»: حفظ رابط من الحافظة (٢×١) وقائمة آخر الروابط (٤×٢). */
object V526Widgets {

    fun refreshAll(ctx: Context) {
        runCatching { LinksWidgetProvider.updateAll(ctx) }
        runCatching { SaveLinkWidgetProvider.updateAll(ctx) }
    }

    fun openLinksPending(ctx: Context, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, "links")
        }
        return PendingIntent.getActivity(
            ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun openLinkPending(ctx: Context, code: Int, url: String): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, "links")
            putExtra(MainActivity.EXTRA_OPEN_LINK, url)
        }
        return PendingIntent.getActivity(
            ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/** ويدجت «حفظ رابط» ٢×١: يقرا الحافظة ويحفظ الرابط على طول. */
class SaveLinkWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, SaveLinkWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_save_link)
            val i = Intent(ctx, QuickSaveLinkActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(
                ctx, 8601, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.w_sl_root, pi)
            manager.updateAppWidget(id, views)
        }
    }
}

/** ويدجت «روابطي» ٤×٢: آخر ٤ روابط، والدوس يفتح القارئ. */
class LinksWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, LinksWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_links)
            val links = runCatching {
                Links.all(ctx).sortedByDescending { it.date }.take(4)
            }.getOrDefault(emptyList())
            views.setViewVisibility(R.id.w_lk_empty, if (links.isEmpty()) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.w_lk_root, V526Widgets.openLinksPending(ctx, 8610))
            for (i in 0 until 4) {
                val titleId = when (i) {
                    0 -> R.id.w_lk_title1
                    1 -> R.id.w_lk_title2
                    2 -> R.id.w_lk_title3
                    else -> R.id.w_lk_title4
                }
                val l = links.getOrNull(i)
                if (l == null) {
                    views.setViewVisibility(titleId, View.GONE)
                } else {
                    views.setViewVisibility(titleId, View.VISIBLE)
                    val shown = if (l.title.isBlank() || l.title == l.url) l.domain else l.title
                    views.setTextViewText(titleId, "• " + shown.take(34) + "  (" + l.domain + ")")
                    views.setOnClickPendingIntent(
                        titleId,
                        V526Widgets.openLinkPending(ctx, 8620 + i, l.url)
                    )
                }
            }
            manager.updateAppWidget(id, views)
        }
    }
}
