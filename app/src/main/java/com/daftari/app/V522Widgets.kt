package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** ٥٫٢٢: أربع ويدجتس جديدة بنفس الشكل الداكن الموحّد. */
object V522Widgets {

    fun refreshAll(ctx: Context) {
        runCatching { TodayBoardWidgetProvider.updateAll(ctx) }
        runCatching { TodayRemindersWidgetProvider.updateAll(ctx) }
        runCatching { LatestNotesWidgetProvider.updateAll(ctx) }
        runCatching { QuickSearchWidgetProvider.updateAll(ctx) }
    }

    fun openTodayPending(ctx: Context, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TODAY)
        }
        return PendingIntent.getActivity(
            ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun openDocPending(ctx: Context, code: Int, docId: String): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
            putExtra(MainActivity.EXTRA_OPEN_DOC, docId)
        }
        return PendingIntent.getActivity(
            ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/** ويدجت «لوحة اليوم» ٤×٢: ملخص اليوم + أقرب صلاة، والدوس يفتح اللوحة. */
class TodayBoardWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, TodayBoardWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_today_board)
            val (notes, rems) = runCatching { TodayData.counts(ctx) }.getOrDefault(0 to 0)
            views.setTextViewText(R.id.w_tb_summary, "النهاردة: $notes ملاحظات و$rems تذكيرات")
            val remList = runCatching { TodayData.todayReminders(ctx) }.getOrDefault(emptyList())
            val first = remList.firstOrNull()
            views.setTextViewText(
                R.id.w_tb_reminders,
                if (first != null) "⏰ أقرب تذكير: " + first.title.ifBlank { "ملاحظة" } + " " + Tools.clock(first.at)
                else "⏰ مفيش تذكيرات النهاردة"
            )
            val prayer = runCatching { Widgets.nextPrayer(ctx) }.getOrNull()
            views.setTextViewText(
                R.id.w_tb_prayer,
                if (prayer != null) "🕌 الصلاة الجاية: " + prayer.name + " " + prayer.timeText
                else "🕌 الصلاة الجاية: —"
            )
            views.setOnClickPendingIntent(R.id.w_tb_root, V522Widgets.openTodayPending(ctx, 8510))
            manager.updateAppWidget(id, views)
        }
    }
}

/** ويدجت «تذكيرات النهاردة» ٤×٢: قائمة، والدوس على الدايرة يعلّمها تم. */
class TodayRemindersWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DONE) {
            val key = intent.getStringExtra(EXTRA_KEY) ?: ""
            if (key.isNotBlank()) {
                runCatching { TodayData.completeByKey(context, key) }
                updateAll(context)
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_DONE = "com.daftari.app.V522_TODAY_REM_DONE"
        const val EXTRA_KEY = "key"

        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, TodayRemindersWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_today_reminders)
            val rems = runCatching { TodayData.todayReminders(ctx) }.getOrDefault(emptyList())
            views.setViewVisibility(R.id.w_tr_empty, if (rems.isEmpty()) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.w_tr_root, V522Widgets.openTodayPending(ctx, 8520))
            for (i in 0 until 4) {
                val rowId = when (i) {
                    0 -> R.id.w_tr_row1
                    1 -> R.id.w_tr_row2
                    2 -> R.id.w_tr_row3
                    else -> R.id.w_tr_row4
                }
                val dotId = when (i) {
                    0 -> R.id.w_tr_dot1
                    1 -> R.id.w_tr_dot2
                    2 -> R.id.w_tr_dot3
                    else -> R.id.w_tr_dot4
                }
                val titleId = when (i) {
                    0 -> R.id.w_tr_title1
                    1 -> R.id.w_tr_title2
                    2 -> R.id.w_tr_title3
                    else -> R.id.w_tr_title4
                }
                val rem = rems.getOrNull(i)
                if (rem == null) {
                    views.setViewVisibility(rowId, View.GONE)
                } else {
                    views.setViewVisibility(rowId, View.VISIBLE)
                    views.setTextViewText(titleId, Tools.clock(rem.at) + "  " + rem.title.ifBlank { "ملاحظة" })
                    views.setTextViewText(dotId, "○")
                    val doneIntent = Intent(ctx, TodayRemindersWidgetProvider::class.java).apply {
                        action = ACTION_DONE
                        putExtra(EXTRA_KEY, rem.key)
                    }
                    val donePi = PendingIntent.getBroadcast(
                        ctx,
                        8530 + i,
                        doneIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(dotId, donePi)
                    views.setOnClickPendingIntent(
                        titleId,
                        V522Widgets.openDocPending(ctx, 8540 + i, rem.noteId)
                    )
                }
            }
            manager.updateAppWidget(id, views)
        }
    }
}

/** ويدجت «آخر الملاحظات» ٤×٢. */
class LatestNotesWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, LatestNotesWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_latest_notes)
            val docs = runCatching {
                Documents.list(ctx).sortedByDescending { it.updatedAt }.take(4)
            }.getOrDefault(emptyList())
            views.setViewVisibility(R.id.w_ln_empty, if (docs.isEmpty()) View.VISIBLE else View.GONE)
            views.setOnClickPendingIntent(R.id.w_ln_root, V522Widgets.openTodayPending(ctx, 8550))
            for (i in 0 until 4) {
                val titleId = when (i) {
                    0 -> R.id.w_ln_title1
                    1 -> R.id.w_ln_title2
                    2 -> R.id.w_ln_title3
                    else -> R.id.w_ln_title4
                }
                val d = docs.getOrNull(i)
                if (d == null) {
                    views.setViewVisibility(titleId, View.GONE)
                } else {
                    views.setViewVisibility(titleId, View.VISIBLE)
                    views.setTextViewText(titleId, "• " + d.displayTitle.take(34) + "  (" + Tools.clock(d.updatedAt) + ")")
                    views.setOnClickPendingIntent(
                        titleId,
                        V522Widgets.openDocPending(ctx, 8560 + i, d.id)
                    )
                }
            }
            manager.updateAppWidget(id, views)
        }
    }
}

/** ويدجت «بحث سريع» ٢×١: يفتح البحث والكيبورد جاهز. */
class QuickSearchWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, QuickSearchWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_quick_search)
            val i = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "searchall")
            }
            val pi = PendingIntent.getActivity(
                ctx, 8570, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.w_qs_root, pi)
            views.setOnClickPendingIntent(R.id.w_qs_label, pi)
            manager.updateAppWidget(id, views)
        }
    }
}
