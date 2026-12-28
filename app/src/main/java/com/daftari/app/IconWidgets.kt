package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * ويدجتس الأدوات (٥٫١٥): بطاقة غامقة مدوّرة برموز بس، من غير أي كتابة ولا هوامش فاضية.
 * واحد صف واحد (٤×١) بأربع رموز، وواحد صفين (٤×٢) بتمن رموز — كلهم بيتكبّروا ويتصغّروا.
 */
class IconsRowWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_icons_row)
            IconWidgets.bind(ctx, views, IconWidgets.row)
            manager.updateAppWidget(id, views)
        }
    }
}

/** الويدجت اللي صفين: نفس الأربعة فوق + ماسح ومسبحة وحاسبة وبحث تحت. */
class IconsGridWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_icons_grid)
            IconWidgets.bind(ctx, views, IconWidgets.grid)
            manager.updateAppWidget(id, views)
        }
    }
}

internal object IconWidgets {

    val row: List<Pair<Int, String>> = listOf(
        R.id.wi_note to "note",
        R.id.wi_camera to "camera",
        R.id.wi_gallery to "gallery",
        R.id.wi_record to "record"
    )

    val grid: List<Pair<Int, String>> = row + listOf(
        R.id.wi_scan to "scan",
        R.id.wi_tasbih to "tasbih",
        R.id.wi_calc to "calc",
        R.id.wi_search to "search"
    )

    fun bind(ctx: Context, views: RemoteViews, cells: List<Pair<Int, String>>) {
        cells.forEachIndexed { i, cell ->
            views.setOnClickPendingIntent(cell.first, pending(ctx, cell.second, 7700 + i))
        }
    }

    private fun pending(ctx: Context, action: String, code: Int): PendingIntent {
        val intent = if (action == "camera" || action == "gallery") {
            Intent(ctx, QuickImageCaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(QuickImageCaptureActivity.EXTRA_MODE, action)
            }
        } else {
            Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                when (action) {
                    "note" -> putExtra(MainActivity.EXTRA_NEW_NOTE, true)
                    "record" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
                        putExtra(MainActivity.EXTRA_AUTO_RECORD, true)
                    }
                    "scan" -> putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_SCANNER)
                    "tasbih" -> putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TASBIH)
                    "calc" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                        putExtra(MainActivity.EXTRA_SUBTAB, "calc")
                    }
                    "search" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                        putExtra(MainActivity.EXTRA_SUBTAB, "searchall")
                    }
                }
            }
        }
        return PendingIntent.getActivity(
            ctx,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
