package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.widget.RemoteViews
import java.io.File

/** إضافة تسجيل أو صورة لملاحظة موجودة (من ويدجت الملاحظة). */
object NoteAttach {

    fun appendAudio(ctx: Context, docId: String, file: File, name: String): Boolean {
        val doc = runCatching { Documents.load(ctx, docId) }.getOrNull() ?: return false
        val block = Block(
            type = BlockType.AUDIO,
            audioName = name,
            audioPath = file.absolutePath
        )
        return try {
            Documents.save(
                ctx,
                doc.copy(blocks = doc.blocks + block, updatedAt = System.currentTimeMillis())
            )
            NoteWidgets.refreshFor(ctx, docId)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun appendImage(ctx: Context, docId: String, file: File, name: String): Boolean {
        val doc = runCatching { Documents.load(ctx, docId) }.getOrNull() ?: return false
        val block = Block(
            type = BlockType.IMAGE,
            imagePath = file.absolutePath,
            imageName = name
        )
        return try {
            Documents.save(
                ctx,
                doc.copy(blocks = doc.blocks + block, updatedAt = System.currentTimeMillis())
            )
            NoteWidgets.refreshFor(ctx, docId)
            runCatching { AutoOcr.start(ctx, docId, block.id, file.absolutePath) }
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** ٥٫١٧: ويدجتس الملاحظة — لكل ملاحظة ويدجت ٤×١ وواحد ١×١ بأزرار فتح/تسجيل/صورة. */
object NoteWidgets {

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_note_widgets", Context.MODE_PRIVATE)

    fun noteIdOf(ctx: Context, widgetId: Int): String =
        prefs(ctx).getString("note_$widgetId", "") ?: ""

    fun bind(ctx: Context, widgetId: Int, noteId: String) {
        prefs(ctx).edit().putString("note_$widgetId", noteId).apply()
    }

    fun unbind(ctx: Context, widgetId: Int) {
        prefs(ctx).edit().remove("note_$widgetId").apply()
    }

    fun setPendingNote(ctx: Context, noteId: String) {
        prefs(ctx).edit().putString("pending_note", noteId).apply()
    }

    private fun pendingNote(ctx: Context): String =
        prefs(ctx).getString("pending_note", "") ?: ""

    private fun clearPending(ctx: Context) {
        prefs(ctx).edit().remove("pending_note").apply()
    }

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun openPending(ctx: Context, code: Int, noteId: String): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
            putExtra(MainActivity.EXTRA_OPEN_DOC, noteId)
        }
        return PendingIntent.getActivity(ctx, code, intent, flags())
    }

    private fun recordPending(ctx: Context, code: Int, noteId: String): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
            putExtra(MainActivity.EXTRA_AUTO_RECORD, true)
            putExtra(MainActivity.EXTRA_ATTACH_NOTE, noteId)
        }
        return PendingIntent.getActivity(ctx, code, intent, flags())
    }

    private fun imagePending(ctx: Context, code: Int, noteId: String): PendingIntent {
        val intent = Intent(ctx, QuickImageCaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickImageCaptureActivity.EXTRA_MODE, QuickImageCaptureActivity.MODE_CHOOSE)
            putExtra(QuickImageCaptureActivity.EXTRA_NOTE_ID, noteId)
        }
        return PendingIntent.getActivity(ctx, code, intent, flags())
    }

    private fun titleOf(ctx: Context, noteId: String): String {
        if (noteId.isBlank()) return "ملاحظة"
        val doc = runCatching { Documents.load(ctx, noteId) }.getOrNull() ?: return "الملاحظة مش موجودة"
        return doc.displayTitle
    }

    fun renderBig(ctx: Context, manager: AppWidgetManager, id: Int) {
        var noteId = noteIdOf(ctx, id)
        if (noteId.isBlank()) {
            val pending = pendingNote(ctx)
            if (pending.isNotBlank()) {
                bind(ctx, id, pending)
                clearPending(ctx)
                noteId = pending
            }
        }
        val views = RemoteViews(ctx.packageName, R.layout.widget_note)
        views.setTextViewText(R.id.wn_title, titleOf(ctx, noteId))
        views.setOnClickPendingIntent(R.id.wn_root, openPending(ctx, id * 10 + 1, noteId))
        views.setOnClickPendingIntent(R.id.wn_open, openPending(ctx, id * 10 + 2, noteId))
        views.setOnClickPendingIntent(R.id.wn_record, recordPending(ctx, id * 10 + 3, noteId))
        views.setOnClickPendingIntent(R.id.wn_image, imagePending(ctx, id * 10 + 4, noteId))
        manager.updateAppWidget(id, views)
    }

    fun renderSmall(ctx: Context, manager: AppWidgetManager, id: Int) {
        var noteId = noteIdOf(ctx, id)
        if (noteId.isBlank()) {
            val pending = pendingNote(ctx)
            if (pending.isNotBlank()) {
                bind(ctx, id, pending)
                clearPending(ctx)
                noteId = pending
            }
        }
        val views = RemoteViews(ctx.packageName, R.layout.widget_note_small)
        views.setTextViewText(R.id.ws_title, titleOf(ctx, noteId).take(18))
        views.setOnClickPendingIntent(R.id.ws_root, openPending(ctx, id * 10 + 5, noteId))
        views.setOnClickPendingIntent(R.id.ws_open, openPending(ctx, id * 10 + 6, noteId))
        views.setOnClickPendingIntent(R.id.ws_record, recordPending(ctx, id * 10 + 7, noteId))
        views.setOnClickPendingIntent(R.id.ws_image, imagePending(ctx, id * 10 + 8, noteId))
        manager.updateAppWidget(id, views)
    }

    /** يحدّث ويدجتس الملاحظة اللي بتعرض الملاحظة دي. */
    fun refreshFor(ctx: Context, docId: String) {
        try {
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val big = manager.getAppWidgetIds(ComponentName(ctx, NoteWidgetProvider::class.java))
            big?.forEach { id ->
                if (noteIdOf(ctx, id) == docId) renderBig(ctx, manager, id)
            }
            val small = manager.getAppWidgetIds(ComponentName(ctx, NoteSmallWidgetProvider::class.java))
            small?.forEach { id ->
                if (noteIdOf(ctx, id) == docId) renderSmall(ctx, manager, id)
            }
        } catch (e: Exception) {
        }
    }

    /** تثبيت اختصار على الشاشة الرئيسية يفتح الملاحظة. */
    fun pinShortcut(ctx: Context, doc: Doc): Boolean {
        return try {
            val sm = ctx.getSystemService(Context.SHORTCUT_SERVICE) as? android.content.pm.ShortcutManager
            if (sm == null || !sm.isRequestPinShortcutSupported) {
                false
            } else {
                val intent = Intent(ctx, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                    putExtra(MainActivity.EXTRA_OPEN_DOC, doc.id)
                }
                val info = android.content.pm.ShortcutInfo.Builder(ctx, "note_" + doc.id)
                    .setShortLabel(doc.displayTitle.take(24))
                    .setLongLabel(doc.displayTitle.take(48))
                    .setIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
                    .setIntent(intent)
                    .build()
                sm.requestPinShortcut(info, null)
            }
        } catch (e: Exception) {
            false
        }
    }

    /** تثبيت ويدجت الملاحظة (٤×١ أو ١×١) على الشاشة الرئيسية. */
    fun pinWidget(ctx: Context, noteId: String, small: Boolean): Boolean {
        return try {
            val manager = AppWidgetManager.getInstance(ctx)
            if (manager == null || !manager.isRequestPinAppWidgetSupported) {
                false
            } else {
                setPendingNote(ctx, noteId)
                val provider = ComponentName(
                    ctx,
                    if (small) NoteSmallWidgetProvider::class.java else NoteWidgetProvider::class.java
                )
                manager.requestPinAppWidget(provider, Bundle(), null)
            }
        } catch (e: Exception) {
            false
        }
    }
}

/** ويدجت الملاحظة ٤×١: العنوان + أزرار فتح/تسجيل/صورة. */
class NoteWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) NoteWidgets.renderBig(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) NoteWidgets.unbind(context, id)
        super.onDeleted(context, ids)
    }
}

/** ويدجت الملاحظة ١×١ الصغير. */
class NoteSmallWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) NoteWidgets.renderSmall(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) NoteWidgets.unbind(context, id)
        super.onDeleted(context, ids)
    }
}
