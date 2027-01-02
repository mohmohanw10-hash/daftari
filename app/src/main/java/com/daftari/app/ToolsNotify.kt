package com.daftari.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * إشعار الأدوات (٥٫١٥) — «شريط الأدوات (الإشعار)» (٥٫٢٩):
 * إشعار ثابت، صامت، بأولوية واطية، رموز صغيرة بس من غير كلام.
 * ٥٫٢٩: المستخدم يختار الأدوات اللي تظهر (تشغيل/إخفاء)، يرتّبها (▲▼)، يحدد الحد الأقصى
 * (٥ / ٧ / ١٠ / الكل)، ويختار «رموز بس» أو أسماء مختصرة تحت كل رمز.
 * الأدوات: ملاحظة، تسجيل، تذكيرات ومهام، كاميرا، معرض، بحث شامل، مفكرة، روابطي،
 * قارئ PDF (بيفتح آخر PDF أو يختار ملف)، وملاحظة سريعة.
 * بيتشغّل ويتقفل من مفتاح «إشعار الأدوات» في الإعدادات (افتراضيًا مقفول)،
 * والاختيار محفوظ وبيتعاد بعد إعادة التشغيل وبعد تحديث التطبيق.
 */
object ToolsNotify {

    const val ID = 9130
    const val CHANNEL = "tools_v514"
    const val ACTION_TOGGLE_RECORD = "com.daftari.app.TOOLS_TOGGLE_RECORD"
    const val MAX_SLOTS = 16

    /** 5.29: أداة واحدة في شريط الأدوات. */
    data class StripTool(val id: String, val label: String, val short: String, val icon: Int)

    /** كل أدوات الشريط — الثمانية القديمة + «قارئ PDF» و«ملاحظة سريعة». */
    val allTools: List<StripTool> = listOf(
        StripTool("note", "ملاحظة جديدة", "ملاحظة", R.drawable.ic_daf_note),
        StripTool("record", "تسجيل صوتي", "تسجيل", R.drawable.ic_daf_mic),
        StripTool("recordings", "قائمة التسجيلات", "تسجيلات", R.drawable.ic_daf_recordings),
        StripTool("tasks", "تذكيرات ومهام", "تذكير", R.drawable.ic_daf_tasks),
        StripTool("camera", "صورة من الكاميرا", "كاميرا", R.drawable.ic_daf_camera),
        StripTool("gallery", "صورة من المعرض", "معرض", R.drawable.ic_daf_gallery),
        StripTool("search", "بحث شامل", "بحث", R.drawable.ic_daf_search),
        StripTool("journal", "المفكرة اليومية", "مفكرة", R.drawable.ic_daf_journal),
        StripTool("link", "روابطي", "روابط", R.drawable.ic_daf_link),
        StripTool("pdf", "قارئ PDF", "PDF", R.drawable.ic_daf_pdf),
        StripTool("quick_note", "ملاحظة سريعة", "سريعة", R.drawable.ic_daf_quicknote),
        StripTool("accounts", "الحسابات", "حساب", R.drawable.ic_daf_accounts),
        StripTool("clipboard", "حافظة النصوص", "نصوص", R.drawable.ic_daf_clipboard),
        StripTool("tasbih", "المسبحة", "مسبحة", R.drawable.ic_daf_tasbih),
        StripTool("calc", "الحاسبة", "حاسبة", R.drawable.ic_daf_calc),
        StripTool("scan", "الماسح", "ماسح", R.drawable.ic_daf_scan),
        StripTool("audio_file", "ملف صوتي → نص", "صوت", R.drawable.ic_daf_audio_text),
        StripTool("audio_live", "تحويل مباشر (كلام → نص)", "مباشر", R.drawable.ic_daf_mic)
    )

    /** ٥٫٥١: صفين — الصف الأول ٨ رموز (٠–٧) والصف التاني ٨ رموز (٨–١٥) = ١٦ أداة. */
    private val slotIds = intArrayOf(
        R.id.nt_slot0, R.id.nt_slot1, R.id.nt_slot2, R.id.nt_slot3, R.id.nt_slot4,
        R.id.nt_slot5, R.id.nt_slot6, R.id.nt_slot7, R.id.nt_slot8, R.id.nt_slot9,
        R.id.nt_slot10, R.id.nt_slot11, R.id.nt_slot12, R.id.nt_slot13, R.id.nt_slot14,
        R.id.nt_slot15
    )
    private val iconIds = intArrayOf(
        R.id.nt_icon0, R.id.nt_icon1, R.id.nt_icon2, R.id.nt_icon3, R.id.nt_icon4,
        R.id.nt_icon5, R.id.nt_icon6, R.id.nt_icon7, R.id.nt_icon8, R.id.nt_icon9,
        R.id.nt_icon10, R.id.nt_icon11, R.id.nt_icon12, R.id.nt_icon13, R.id.nt_icon14,
        R.id.nt_icon15
    )
    private val labelIds = intArrayOf(
        R.id.nt_label0, R.id.nt_label1, R.id.nt_label2, R.id.nt_label3, R.id.nt_label4,
        R.id.nt_label5, R.id.nt_label6, R.id.nt_label7, R.id.nt_label8, R.id.nt_label9,
        R.id.nt_label10, R.id.nt_label11, R.id.nt_label12, R.id.nt_label13, R.id.nt_label14,
        R.id.nt_label15
    )

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun isOn(ctx: Context): Boolean = prefs(ctx).getBoolean("tools_notify", false)

    /** المفتاح في الإعدادات: بيسجّل الاختيار وينفّذه في الحال. */
    fun setOn(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("tools_notify", on).apply()
        if (on) show(ctx) else cancel(ctx)
    }

    /** بيتنادى بعد إعادة التشغيل أو تحديث التطبيق: يرجّع الإشعار لو المفتاح شغال. */
    fun applyIfOn(ctx: Context) {
        try {
            if (isOn(ctx)) show(ctx) else cancel(ctx)
        } catch (e: Exception) {
        }
    }

    // ------------------------------------------------ 5.29: تخصيص الأدوات

    private fun savedOrder(ctx: Context): List<String> {
        val raw = prefs(ctx).getString("tools_strip_order", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** كل الأدوات بترتيب المستخدم (والمخفية كمان) — للإعدادات. */
    fun ordered(ctx: Context): List<StripTool> {
        val saved = savedOrder(ctx)
        return allTools.sortedBy { t ->
            val i = saved.indexOf(t.id)
            if (i < 0) Int.MAX_VALUE else i
        }
    }

    fun hidden(ctx: Context): Set<String> {
        val raw = prefs(ctx).getString("tools_strip_hidden", "") ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun move(ctx: Context, id: String, up: Boolean) {
        val list = ordered(ctx).map { it.id }.toMutableList()
        val idx = list.indexOf(id)
        if (idx < 0) return
        val to = if (up) idx - 1 else idx + 1
        if (to < 0 || to >= list.size) return
        val tmp = list[idx]
        list[idx] = list[to]
        list[to] = tmp
        prefs(ctx).edit().putString("tools_strip_order", list.joinToString("|")).apply()
    }

    fun setHidden(ctx: Context, id: String, hide: Boolean) {
        val cur = hidden(ctx).toMutableSet()
        if (hide) cur.add(id) else cur.remove(id)
        val orderNow = ordered(ctx).map { it.id }.joinToString("|")
        prefs(ctx).edit()
            .putString("tools_strip_order", orderNow)
            .putString("tools_strip_hidden", cur.joinToString("|"))
            .apply()
    }

    /** الحد الأقصى: "5" / "7" / "8" / "10" / "all" (الكل = ١٦). */
    fun maxOption(ctx: Context): String {
        val v = prefs(ctx).getString("tools_strip_max", "all") ?: "all"
        return if (v == "5" || v == "7" || v == "8" || v == "10") v else "all"
    }

    fun setMaxOption(ctx: Context, v: String) {
        val m = if (v == "5" || v == "7" || v == "8" || v == "10") v else "all"
        prefs(ctx).edit().putString("tools_strip_max", m).apply()
    }

    /** ٥٫٥١: عدد الأزرار في الصف — 6 / 7 / 8 (افتراضي 8 = صفين ٨+٨ = ١٦ أداة). */
    fun perRow(ctx: Context): Int {
        val v = prefs(ctx).getString("tools_strip_per_row", "8") ?: "8"
        return when (v) { "6" -> 6; "7" -> 7; else -> 8 }
    }

    fun setPerRow(ctx: Context, v: String) {
        val m = if (v == "6" || v == "7") v else "8"
        prefs(ctx).edit().putString("tools_strip_per_row", m).apply()
    }

    /** رموز بس من غير أسماء تحت الرموز (افتراضيًا مفتوح). */
    fun iconsOnly(ctx: Context): Boolean =
        prefs(ctx).getBoolean("tools_strip_icons_only", true)

    fun setIconsOnly(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("tools_strip_icons_only", on).apply()
    }

    /** الأدوات اللي فعلاً بتظهر في الشريط بترتيبها وبالحد الأقصى. */
    fun visible(ctx: Context): List<StripTool> {
        val limit = when (maxOption(ctx)) {
            "5" -> 5
            "7" -> 7
            "8" -> 8
            "10" -> 10
            else -> MAX_SLOTS
        }
        val rowLimit = perRow(ctx) * 2
        val h = hidden(ctx)
        return ordered(ctx).filter { it.id !in h }.take(minOf(limit, rowLimit))
    }

    fun reset(ctx: Context) {
        prefs(ctx).edit()
            .remove("tools_strip_order")
            .remove("tools_strip_hidden")
            .remove("tools_strip_max")
            .remove("tools_strip_icons_only")
            .remove("tools_strip_per_row")
            .apply()
    }

    // ------------------------------------------------------ الإشعار

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(
            CHANNEL,
            "إشعار الأدوات",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "شريط أدوات صغير ثابت في صفين (٨+٨ = ١٦ أداة، أو ٧+٧، أو ٦+٦): ملاحظة، تسجيل، تذكيرات، كاميرا، معرض، بحث، مفكرة، روابطي، قارئ PDF، ملاحظة سريعة، حسابات، نصوص، مسبحة، حاسبة، ماسح — تختار منهم وترتّب"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(ch)
    }

    fun cancel(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(ID)
        } catch (e: Exception) {
        }
    }

    fun show(ctx: Context) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(ID, build(ctx))
        } catch (e: Exception) {
        }
    }

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun open(ctx: Context, code: Int, build: ((Intent) -> Unit)? = null): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_FROM_STRIP, true)
            build?.invoke(this)
        }
        return PendingIntent.getActivity(ctx, code, intent, flags())
    }

    /** زر صورة: بيفتح الكاميرا أو المعرض وبعدها بيتعمل ملاحظة فيها الصورة. */
    private fun shot(ctx: Context, code: Int, mode: String): PendingIntent {
        val intent = Intent(ctx, QuickImageCaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickImageCaptureActivity.EXTRA_MODE, mode)
            putExtra(MainActivity.EXTRA_FROM_STRIP, true)
        }
        return PendingIntent.getActivity(ctx, code, intent, flags())
    }

    private fun pendingFor(ctx: Context, toolId: String, code: Int): PendingIntent {
        return when (toolId) {
            "note" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                i.putExtra(MainActivity.EXTRA_NEW_NOTE, true)
            }
            "record" -> PendingIntent.getBroadcast(
                ctx,
                9132,
                Intent(ctx, ToolsNotifyReceiver::class.java).setAction(ACTION_TOGGLE_RECORD),
                flags()
            )
            "recordings" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
            }
            "tasks" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                i.putExtra(MainActivity.EXTRA_TASKS, true)
            }
            "camera" -> shot(ctx, code, QuickImageCaptureActivity.MODE_CAMERA)
            "gallery" -> shot(ctx, code, QuickImageCaptureActivity.MODE_GALLERY)
            "search" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "searchall")
            }
            "journal" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                i.putExtra(MainActivity.EXTRA_JOURNAL, true)
            }
            "link" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "links")
            }
            "pdf" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "pdfreader")
                i.putExtra(MainActivity.EXTRA_PDF_LAST, true)
            }
            "accounts" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "accounts")
            }
            "clipboard" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
            }
            "tasbih" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TASBIH)
            }
            "calc" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "calc")
            }
            "scan" -> open(ctx, code) { i ->
                i.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                i.putExtra(MainActivity.EXTRA_SUBTAB, "scan")
            }
            "audio_file" -> PendingIntent.getActivity(
                ctx,
                code,
                Intent(ctx, AudioTextActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(AudioTextActivity.EXTRA_MODE, AudioTextActivity.MODE_FILE)
                    putExtra(MainActivity.EXTRA_FROM_STRIP, true)
                },
                flags()
            )
            "audio_live" -> PendingIntent.getActivity(
                ctx,
                code,
                Intent(ctx, AudioTextActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(AudioTextActivity.EXTRA_MODE, AudioTextActivity.MODE_LIVE)
                    putExtra(MainActivity.EXTRA_FROM_STRIP, true)
                },
                flags()
            )
            "quick_note" -> PendingIntent.getActivity(
                ctx,
                code,
                Intent(ctx, QuickNoteActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                    putExtra(MainActivity.EXTRA_FROM_STRIP, true)
                },
                flags()
            )
            else -> open(ctx, code)
        }
    }

    private fun build(ctx: Context): Notification {
        val per = perRow(ctx)
        val layoutId = when (per) {
            6 -> R.layout.notif_tools_icons6
            7 -> R.layout.notif_tools_icons7
            else -> R.layout.notif_tools_icons
        }
        val views = RemoteViews(ctx.packageName, layoutId)
        val tools = visible(ctx)
        val onlyIcons = iconsOnly(ctx)
        val slots = per * 2
        for (i in 0 until slots) {
            val slot = slotIds[i]
            if (i < tools.size) {
                val tool = tools[i]
                views.setViewVisibility(slot, View.VISIBLE)
                views.setImageViewResource(iconIds[i], tool.icon)
                views.setContentDescription(iconIds[i], tool.label)
                views.setViewVisibility(labelIds[i], if (onlyIcons) View.GONE else View.VISIBLE)
                views.setTextViewText(labelIds[i], tool.short)
                views.setOnClickPendingIntent(slot, pendingFor(ctx, tool.id, 9131 + i * 10))
            } else {
                views.setViewVisibility(slot, View.GONE)
            }
        }
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open(ctx, 9134))
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .build()
    }

    /** بدء/إيقاف التسجيل من الإشعار نفسه (من غير ما التطبيق يتفتح). */
    fun toggleRecording(ctx: Context) {
        if (RecorderHub.recording) {
            val file = RecorderHub.stop(ctx)
            if (file == null) {
                ToastCompat.show(ctx, "التسجيل كان قصير جدًا وماتحفظش", true)
            } else {
                val name = "تسجيل " + java.text.SimpleDateFormat(
                    "yyyy-MM-dd HH:mm",
                    java.util.Locale.US
                ).format(java.util.Date())
                try {
                    Recordings.rename(ctx, file, name)
                } catch (e: Exception) {
                }
                ToastCompat.show(ctx, "اتحفظ في المسجل: " + name, true)
            }
        } else {
            val granted = ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ToastCompat.show(ctx, "دفتري محتاج إذن المايك — بيفتح المسجل عشان تسامح", true)
                val i = Intent(ctx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
                }
                try {
                    ctx.startActivity(i)
                } catch (e: Exception) {
                }
                return
            }
            val file = RecorderHub.start(ctx)
            if (file == null) {
                ToastCompat.show(ctx, "مقدرتش أبدأ التسجيل", true)
            } else {
                ToastCompat.show(ctx, "بدأ التسجيل — من الإشعار توقّفه", false)
            }
        }
    }
}

/** زر «تسجيل» في إشعار الأدوات. */
class ToolsNotifyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            // 5.29: أي لمس في شريط الأدوات يرجّع الفقاعة لو كانت اختفت
            BubbleService.onStripTouched(context)
            if (intent.action == ToolsNotify.ACTION_TOGGLE_RECORD) {
                ToolsNotify.toggleRecording(context)
                ToolsNotify.applyIfOn(context)
            }
        } catch (e: Exception) {
        }
    }
}
