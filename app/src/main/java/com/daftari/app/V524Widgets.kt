package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** ويدجت «استخراج نص ملف صوتي» (٥٫٢٤): دوسة تفتح اختيار ملف صوتي وتفرّغه لنص. */
class AudioTextWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) AudioTextWidget.render(context, manager, id)
    }
}

object AudioTextWidget {
    fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_audio_text)
        val pending = PendingIntent.getActivity(
            ctx,
            7951,
            Intent(ctx, AudioTextActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(AudioTextActivity.EXTRA_MODE, AudioTextActivity.MODE_FILE)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.w_audio_root, pending)
        manager.updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, AudioTextWidgetProvider::class.java))
            ids?.forEach { render(ctx, manager, it) }
        }
    }
}

/** ٥٫٥٨: ويدجت «تحويل مباشر» — دوسة تفتح التسجيل المباشر (كلام → نص وهو بيتكلم). */
class AudioLiveWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) AudioLiveWidget.render(context, manager, id)
    }
}

object AudioLiveWidget {
    fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_audio_live)
        val pending = PendingIntent.getActivity(
            ctx,
            7955,
            Intent(ctx, AudioTextActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(AudioTextActivity.EXTRA_MODE, AudioTextActivity.MODE_LIVE)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.w_audio_live_root, pending)
        manager.updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, AudioLiveWidgetProvider::class.java))
            ids?.forEach { render(ctx, manager, it) }
        }
    }
}

/** ويدجت «OCR من الصور» (٥٫٢٤): دوسة تاخد صورة (كاميرا/معرض) وتقرأ نصها. */
class ImageOcrWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) ImageOcrWidget.render(context, manager, id)
    }
}

object ImageOcrWidget {
    fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_image_ocr)
        val pending = PendingIntent.getActivity(
            ctx,
            7952,
            Intent(ctx, ImageOcrActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.w_ocr_root, pending)
        manager.updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(ctx, ImageOcrWidgetProvider::class.java))
            ids?.forEach { render(ctx, manager, it) }
        }
    }
}
