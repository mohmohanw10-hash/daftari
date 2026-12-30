package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * ويدجتس الأدوات (٥٫١٥): بطاقة غامقة مدوّرة برموز بس، من غير أي كتابة ولا هوامش فاضية.
 * واحد صف واحد (٤×١) بأربع رموز، وواحد صفين (٤×٢) بتمن رموز، وواحد عريض (٦×٢) بـ١٢ رمز (٥٫٤٩).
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


/** ٥٫٤٩: ويدجت الأدوات العريض ٦×٢ — ١٢ رمز: ٦ فوق و٦ تحت. */
class IconsWideWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_icons_grid12)
            IconWidgets.bind(ctx, views, IconWidgets.grid12)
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

    /** ٥٫٤٩: الويدجت العريض ٦×٢ — ١٢ رمز. */
    val grid12: List<Pair<Int, String>> = listOf(
        R.id.wi12_note to "note",
        R.id.wi12_camera to "camera",
        R.id.wi12_gallery to "gallery",
        R.id.wi12_record to "record",
        R.id.wi12_scan to "scan",
        R.id.wi12_tasbih to "tasbih",
        R.id.wi12_calc to "calc",
        R.id.wi12_search to "search",
        R.id.wi12_tasks to "tasks",
        R.id.wi12_journal to "journal",
        R.id.wi12_clipboard to "clipboard",
        R.id.wi12_accounts to "accounts"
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
                    "tasks" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                        putExtra(MainActivity.EXTRA_TASKS, true)
                    }
                    "journal" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                        putExtra(MainActivity.EXTRA_JOURNAL, true)
                    }
                    "clipboard" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                        putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
                    }
                    "accounts" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                        putExtra(MainActivity.EXTRA_SUBTAB, "accounts")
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
