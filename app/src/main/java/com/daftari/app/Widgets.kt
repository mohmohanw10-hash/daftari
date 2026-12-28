package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import java.util.Calendar

/** أدوات مشتركة للويدجتس الأربعة. */
object Widgets {

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("daftari_widgets", Context.MODE_PRIVATE)

    fun tasbihCount(ctx: Context): Int = prefs(ctx).getInt("tasbih", 0)

    fun setTasbihCount(ctx: Context, value: Int) {
        prefs(ctx).edit().putInt("tasbih", value.coerceAtLeast(0)).apply()
    }

    fun bumpTasbih(ctx: Context, delta: Int) {
        setTasbihCount(ctx, tasbihCount(ctx) + delta)
    }

    private fun openActivity(ctx: Context, requestCode: Int, build: (Intent) -> Unit): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            build(this)
        }
        return PendingIntent.getActivity(
            ctx,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun broadcast(ctx: Context, requestCode: Int, action: String, cls: Class<*>): PendingIntent {
        val intent = Intent(ctx, cls).setAction(action)
        return PendingIntent.getBroadcast(
            ctx,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** بيحدّث كل الويدجتس (بيتنادى بعد تغيير إعدادات الصلاة أو المسبحة). */
    fun refreshAll(ctx: Context) {
        val manager = AppWidgetManager.getInstance(ctx) ?: return
        val prayer = ComponentName(ctx, PrayerWidgetProvider::class.java)
        manager.getAppWidgetIds(prayer)?.forEach { id ->
            PrayerWidgetProvider.render(ctx, manager, id)
        }
        val tasbih = ComponentName(ctx, TasbihWidgetProvider::class.java)
        manager.getAppWidgetIds(tasbih)?.forEach { id ->
            TasbihWidgetProvider.render(ctx, manager, id)
        }
        runCatching { V522Widgets.refreshAll(ctx) }
        runCatching { AudioTextWidget.updateAll(ctx) }
        runCatching { ImageOcrWidget.updateAll(ctx) }
        runCatching { V526Widgets.refreshAll(ctx) }
    }

    // ------------------------------------------------------- الصلاة القادمة

    data class NextPrayer(val name: String, val timeText: String, val remainingMs: Long)

    fun nextPrayer(ctx: Context): NextPrayer {
        val sp = ctx.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        val lat = sp.getFloat("lat", 4.05f).toDouble()
        val lng = sp.getFloat("lng", 9.70f).toDouble()
        val tz = sp.getFloat("tz", 1f).toDouble()
        val methodId = sp.getString("prayer_method", "mwl") ?: "mwl"
        val times = PrayerTimes.compute(lat, lng, tz, PrayerTimes.method(methodId))
        val now = PrayerTimes.nowMinutes()
        val next = times.next(now)
        val cal = Calendar.getInstance()
        val secondsIntoMinute = cal.get(Calendar.SECOND)
        val remaining = ((next.second - now) * 60_000L) - secondsIntoMinute * 1000L
        val name = PrayerTimes.names.firstOrNull { it.first == next.first }?.second ?: "الصلاة"
        return NextPrayer(
            name = name,
            timeText = Tools.hhmm(next.second),
            remainingMs = remaining.coerceAtLeast(0L)
        )
    }

    fun prayerPending(ctx: Context): PendingIntent = openActivity(ctx, 8101) { intent ->
        intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_PRAYER)
    }

    fun newNotePending(ctx: Context): PendingIntent = openActivity(ctx, 8102) { intent ->
        intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
        intent.putExtra(MainActivity.EXTRA_NEW_NOTE, true)
    }

    fun quickCapturePending(ctx: Context): PendingIntent = openActivity(ctx, 8103) { intent ->
        intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
        intent.putExtra(MainActivity.EXTRA_QUICK_CAPTURE, true)
    }

    fun recordPending(ctx: Context): PendingIntent = openActivity(ctx, 8104) { intent ->
        intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
        intent.putExtra(MainActivity.EXTRA_AUTO_RECORD, true)
    }
}

/** (أ) الصلاة القادمة مع العدّاد. */
class PrayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_prayer)
            val next = Widgets.nextPrayer(ctx)
            views.setTextViewText(R.id.w_prayer_name, next.name)
            views.setTextViewText(R.id.w_prayer_time, "الساعة " + next.timeText)
            if (next.remainingMs > 0L) {
                views.setTextViewText(R.id.w_prayer_label, "باقي")
                views.setChronometer(
                    R.id.w_prayer_count,
                    SystemClock.elapsedRealtime() + next.remainingMs,
                    "%s",
                    true
                )
                if (Build.VERSION.SDK_INT >= 24) {
                    views.setChronometerCountDown(R.id.w_prayer_count, true)
                }
            } else {
                views.setTextViewText(R.id.w_prayer_label, "حان الآن وقت")
                views.setTextViewText(R.id.w_prayer_count, next.name)
            }
            // ٥٫٣٥: الوقت الحالي بالساعة:الدقيقة:الثانية بيتحرك لوحده (TextClock)
            runCatching { views.setCharSequence(R.id.w_prayer_clock, "setFormat24Hour", "HH:mm:ss") }
            runCatching { views.setCharSequence(R.id.w_prayer_clock, "setFormat12Hour", "HH:mm:ss") }
            views.setOnClickPendingIntent(R.id.w_prayer_root, Widgets.prayerPending(ctx))
            manager.updateAppWidget(id, views)
        }
    }
}

/** (ب) المسبحة بزر عدّ. */
class TasbihWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_INC -> {
                Widgets.bumpTasbih(context, 1)
                updateAll(context)
            }
            ACTION_RESET -> {
                Widgets.setTasbihCount(context, 0)
                updateAll(context)
            }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        const val ACTION_INC = "com.daftari.app.WIDGET_TASBIH_INC"
        const val ACTION_RESET = "com.daftari.app.WIDGET_TASBIH_RESET"

        fun updateAll(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, TasbihWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, manager, id) }
        }

        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_tasbih)
            views.setTextViewText(R.id.w_tasbih_count, Widgets.tasbihCount(ctx).toString())
            views.setOnClickPendingIntent(
                R.id.w_tasbih_plus,
                Widgets.broadcast(ctx, 8201, ACTION_INC, TasbihWidgetProvider::class.java)
            )
            views.setOnClickPendingIntent(
                R.id.w_tasbih_reset,
                Widgets.broadcast(ctx, 8202, ACTION_RESET, TasbihWidgetProvider::class.java)
            )
            manager.updateAppWidget(id, views)
        }
    }
}

/** (ج) ملاحظة سريعة. */
class QuickNoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_quick_note)
            views.setOnClickPendingIntent(R.id.w_note_button, Widgets.quickCapturePending(ctx))
            views.setOnClickPendingIntent(R.id.w_note_root, Widgets.quickCapturePending(ctx))
            manager.updateAppWidget(id, views)
        }
    }
}

/** (د) التسجيل السريع. */
class QuickRecordWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(ctx.packageName, R.layout.widget_quick_record)
            views.setOnClickPendingIntent(R.id.w_record_button, Widgets.recordPending(ctx))
            views.setOnClickPendingIntent(R.id.w_record_root, Widgets.recordPending(ctx))
            manager.updateAppWidget(id, views)
        }
    }
}
