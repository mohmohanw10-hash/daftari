package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * ويدجت شبكة ٤×٢ (٥٫١٣): تمن رموز بس من غير أي نص، كل رمز بيفتح أداته:
 * ملاحظة، تسجيل، ماسح، أذكار، حاسبة، صلاة، بحث، كل الأدوات.
 * ويدجتس الأربعة القديمة زي ما هي.
 */
class GridWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {

        private data class Cell(val id: Int, val action: String)

        private val cells = listOf(
            Cell(R.id.wg_note, "note"),
            Cell(R.id.wg_record, "record"),
            Cell(R.id.wg_scan, "scan"),
            Cell(R.id.wg_adhkar, "adhkar"),
            Cell(R.id.wg_calc, "calc"),
            Cell(R.id.wg_prayer, "prayer"),
            Cell(R.id.wg_search, "search"),
            Cell(R.id.wg_tools, "tools")
        )

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_grid)
            cells.forEachIndexed { i, cell ->
                views.setOnClickPendingIntent(cell.id, pending(ctx, cell.action, 7500 + i))
            }
            manager.updateAppWidget(id, views)
        }

        private fun pending(ctx: Context, action: String, code: Int): PendingIntent {
            val intent = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                when (action) {
                    "note" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                        putExtra(MainActivity.EXTRA_NEW_NOTE, true)
                    }
                    "record" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
                        putExtra(MainActivity.EXTRA_AUTO_RECORD, true)
                    }
                    "scan" -> putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_SCANNER)
                    "prayer" -> putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_PRAYER)
                    "tools" -> putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                    "adhkar" -> {
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                        putExtra(MainActivity.EXTRA_SUBTAB, "adhkar")
                    }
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
            return PendingIntent.getActivity(
                ctx,
                code,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
