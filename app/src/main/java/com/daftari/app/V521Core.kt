package com.daftari.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import java.util.Calendar

/** ٥٫٢١: إعدادات «شارك إلى دفتري» — الفولدر الافتراضي وفتح الملاحظة بعد المشاركة. */
object SharePrefs {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_share", Context.MODE_PRIVATE)

    /** الفولدر المحفوظ صراحة (فاضي = استخدم الفولدر الافتراضي للتسجيل). */
    fun savedFolder(ctx: Context): String = sp(ctx).getString("share_folder", "") ?: ""

    /** الفولدر اللي الملاحظة المشتركة تروح له: المختار، وإلا الفولدر الافتراضي للتسجيل. */
    fun folder(ctx: Context): String {
        val chosen = sp(ctx).getString("share_folder", "") ?: ""
        if (chosen.isNotBlank()) return chosen
        return runCatching { RecFolders.defaultFolder(ctx) }.getOrDefault("")
    }

    fun setFolder(ctx: Context, folder: String) {
        sp(ctx).edit().putString("share_folder", folder.trim()).apply()
    }

    /** فتح الملاحظة الجديدة بعد المشاركة (افتراضيًا نعم). */
    fun openAfterShare(ctx: Context): Boolean = sp(ctx).getBoolean("open_after", true)

    fun setOpenAfterShare(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("open_after", v).apply()
    }
}

/** ٥٫٢١: الاعتماد على المنبهات والتذكيرات والأذان — إعادة الجدولة وفحص الصلاحيات. */
object ReminderCheck {

    fun rescheduleAll(ctx: Context) {
        val app = ctx.applicationContext
        runCatching { Alarms.rescheduleAll(app) }
        runCatching { Adhkar.scheduleAll(app, Settings(app)) }
        runCatching { PlaceAlerts.sync(app) }
        runCatching { NoteDateAlarms.schedule(app) }
        runCatching { ToolsNotify.applyIfOn(app) }
        runCatching { OldStuffReminder.sync(app) }
    }

    fun notificationsOn(ctx: Context): Boolean =
        runCatching { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }.getOrDefault(false)

    fun exactAlarmsOk(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            am?.canScheduleExactAlarms() == true
        } catch (e: Exception) {
            true
        }
    }

    fun batteryOk(ctx: Context): Boolean {
        return try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            pm.isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (e: Exception) {
            true
        }
    }

    fun exactAlarmSettings(ctx: Context) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                ctx.startActivity(
                    Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        .setData(Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } else {
                ToastCompat.show(ctx, "المنبهات الدقيقة مفعّلة على النسخة دي")
            }
        } catch (e: Exception) {
            try {
                ctx.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e2: Exception) {
                ToastCompat.show(ctx, "افتح إعدادات النظام: المنبهات والتذكيرات", true)
            }
        }
    }

    fun batterySettings(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            try {
                ctx.startActivity(
                    Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e2: Exception) {
                ToastCompat.show(ctx, "افتح إعدادات النظام: البطارية", true)
            }
        }
    }

    fun notificationSettings(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            ToastCompat.show(ctx, "افتح إعدادات النظام: الإشعارات", true)
        }
    }

    /** «جرّب منبه بعد دقيقة»: منبه تجريبي بعد ٦٠ ثانية من غير ما يتسجل في قايمة المنبهات. */
    fun scheduleTestAlarm(ctx: Context, seconds: Int = 60): Long {
        val at = System.currentTimeMillis() + seconds * 1000L
        val id = "test-alarm"
        val pi = Alarms.pendingIntent(
            ctx,
            Alarms.requestCode(id),
            "com.daftari.app.ALARM.$id"
        ) { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, id)
            i.putExtra(AlarmReceiver.EXTRA_LABEL, "تجربة المنبه")
            i.putExtra(AlarmReceiver.EXTRA_DAILY, false)
            i.putExtra(AlarmReceiver.EXTRA_PRAYER, false)
        }
        Alarms.setAlarm(ctx, at, pi)
        return at
    }

    fun hasNotificationPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return notificationsOn(ctx)
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED && notificationsOn(ctx)
    }
}

/** ٥٫٢١: اختصار واحد قابل للاختيار في «اختصارات الأيقونة». */
data class IconShortcutDef(
    val id: String,
    val label: String,
    val emoji: String,
    val iconRes: Int,
    val shortcutId: String,
    val intent: (Context) -> Intent
)

/** ٥٫٢١: اختصارات الضغط المطوّل على أيقونة دفتري — اختيار وترتيب ونشر ديناميكي. */
object IconShortcuts {

    const val MAX = 6
    private const val PREFS = "daftari_icon_shortcuts"

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun toolsIntent(ctx: Context, sub: String): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, sub)
        }

    private fun tabIntent(ctx: Context, tab: String): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, tab)
        }

    fun defs(): List<IconShortcutDef> = listOf(
        IconShortcutDef("new_note", "ملاحظة جديدة", "📝", R.drawable.ic_daf_note, "daftari_new_note") { ctx ->
            V56Shortcuts.newNoteIntent(ctx)
        },
        IconShortcutDef("quick_record", "تسجيل سريع", "🎙", R.drawable.ic_daf_mic, "daftari_quick_record") { ctx ->
            V56Shortcuts.quickRecordIntent(ctx)
        },
        // ٥٫٤٩: اختصارات جديدة للضغط المطوّل — المهام، التذكيرات، مفكرة اليوم، البحث الموحد
        IconShortcutDef("tasks", "المهام", "🎯", R.drawable.ic_daf_tasks, "daftari_tasks") { ctx ->
            Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TASKS, true)
            }
        },
        IconShortcutDef("reminders", "التذكيرات", "⏰", R.drawable.ic_daf_tasks, "daftari_reminders") { ctx ->
            Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_REMINDERS, true)
            }
        },
        IconShortcutDef("searchall", "البحث الموحد", "🔍", R.drawable.ic_daf_search, "daftari_searchall") { ctx ->
            toolsIntent(ctx, "searchall")
        },
        IconShortcutDef("pricelist", "قائمة أسعار", "🏷", R.drawable.ic_daf_note, "v521_pricelist") { ctx ->
            toolsIntent(ctx, "pricelist")
        },
        IconShortcutDef("quickcontacts", "جهات اتصال سريعة", "📞", R.drawable.ic_daf_tasks, "v521_quickcontacts") { ctx ->
            toolsIntent(ctx, "quickcontacts")
        },
        IconShortcutDef("tasbih", "المسبحة", "📿", R.drawable.ic_daf_tasbih, "v521_tasbih") { ctx ->
            tabIntent(ctx, MainActivity.TAB_TASBIH)
        },
        IconShortcutDef("prayer", "الصلاة", "🕌", R.drawable.ic_daf_tasks, "v521_prayer") { ctx ->
            tabIntent(ctx, MainActivity.TAB_PRAYER)
        },
        IconShortcutDef("calc", "الحاسبة", "🧮", R.drawable.ic_daf_calc, "v521_calc") { ctx ->
            toolsIntent(ctx, "calc")
        },
        IconShortcutDef("scanner", "الماسح", "📷", R.drawable.ic_daf_scan, "v521_scanner") { ctx ->
            tabIntent(ctx, MainActivity.TAB_SCANNER)
        },
        IconShortcutDef("recorder", "المسجل", "⏺", R.drawable.ic_daf_mic, "v521_recorder") { ctx ->
            tabIntent(ctx, MainActivity.TAB_RECORDER)
        },
        IconShortcutDef("adhkar", "الأذكار", "🕋", R.drawable.ic_daf_tasbih, "v521_adhkar") { ctx ->
            toolsIntent(ctx, "adhkar")
        },
        IconShortcutDef("alarms", "المنبهات", "⏰", R.drawable.ic_daf_tasks, "v521_alarms") { ctx ->
            toolsIntent(ctx, "alarms")
        },
        IconShortcutDef("journal", "مفكرة اليوم", "📔", R.drawable.ic_daf_journal, "daftari_journal") { ctx ->
            Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_JOURNAL, true)
            }
        },
        IconShortcutDef("pdfreader", "قارئ PDF", "📕", R.drawable.ic_daf_pdf, "v529_pdfreader") { ctx ->
            toolsIntent(ctx, "pdfreader").apply {
                putExtra(MainActivity.EXTRA_PDF_LAST, true)
            }
        },
        IconShortcutDef("quick_note", "ملاحظة سريعة", "📝", R.drawable.ic_daf_quicknote, "v529_quicknote") { ctx ->
            Intent(ctx, QuickNoteActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            }
        }
    )

    val defaultIds: List<String> = listOf(
        "new_note", "quick_record", "searchall", "tasks", "journal", "reminders"
    )

    /** الاختيار المحفوظ بترتيبه (فاضي = الافتراضي). */
    fun chosen(ctx: Context): List<String> {
        val raw = sp(ctx).getString("ids", "") ?: ""
        val valid = defs().map { it.id }.toSet()
        val list = raw.split(",").map { it.trim() }.filter { it in valid }.distinct().take(MAX)
        return list
    }

    fun setChosen(ctx: Context, ids: List<String>) {
        sp(ctx).edit().putString("ids", ids.distinct().take(MAX).joinToString(",")).apply()
        publish(ctx)
    }

    fun reset(ctx: Context) {
        sp(ctx).edit().remove("ids").apply()
        publish(ctx)
    }

    /** ينشر الاختصارات الحالية عند المشغّل (قائمة الضغط المطوّل). */
    fun publish(ctx: Context) {
        try {
            val byId = defs().associateBy { it.id }
            val cap = runCatching {
                androidx.core.content.pm.ShortcutManagerCompat.getMaxShortcutCountPerActivity(ctx)
            }.getOrDefault(4).coerceAtLeast(1)
            val ids = chosen(ctx).ifEmpty { defaultIds }.take(cap)
            val list = ArrayList<ShortcutInfoCompat>()
            var rank = 0
            for (id in ids) {
                val d = byId[id] ?: continue
                val sc = ShortcutInfoCompat.Builder(ctx, d.shortcutId)
                    .setShortLabel(d.label)
                    .setLongLabel(d.label)
                    .setIcon(IconCompat.createWithResource(ctx, d.iconRes))
                    .setIntent(d.intent(ctx))
                    .setRank(rank++)
                    .build()
                list.add(sc)
            }
            if (list.isEmpty()) return
            ShortcutManagerCompat.setDynamicShortcuts(ctx, list)
        } catch (e: Throwable) {
            // بعض المشغّلات بترفض الاختصارات الديناميكية — الافتراضيين في shortcuts.xml شغالين
        }
    }
}

/** ٥٫٢١: فهم التاريخ والوقت في نص الملاحظة لعرض شريحة «ذكّرني؟». */
object SmartDates {

    private fun toLatin(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when {
                ch in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                ch in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun norm(s: String): String = toLatin(s)
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي')
        .replace('ً', ' ').replace('ٌ', ' ').replace('ٍ', ' ')
        .replace('َ', ' ').replace('ُ', ' ').replace('ِ', ' ')
        .replace('ّ', ' ').replace('ْ', ' ')
        .lowercase()

    private val weekdayMap = mapOf(
        "الاحد" to Calendar.SUNDAY,
        "السبت" to Calendar.SATURDAY,
        "الاثنين" to Calendar.MONDAY,
        "الثلاثاء" to Calendar.TUESDAY,
        "الاربعاء" to Calendar.WEDNESDAY,
        "الخميس" to Calendar.THURSDAY,
        "الجمعه" to Calendar.FRIDAY
    )

    /**
     * يرجّع وقت التذكير (ملي ثانية) لو النص فيه تاريخ أو وقت مفهوم وفي المستقبل،
     * وإلا null. بيفهم: اليوم، غدًا/بكرة، بعد بكرة، اسم اليوم («الأحد الجاي»)،
     * تاريخ رقمي (20-12 أو ٢٠/١٢)، ووقت «الساعة ٥»، «٧ مساءً»، «15:30».
     */
    fun parse(text: String, nowMs: Long = System.currentTimeMillis()): Long? {
        if (text.isBlank()) return null
        val n = norm(text)
        val now = Calendar.getInstance().apply { timeInMillis = nowMs }

        // ---- الوقت
        var hour: Int? = null
        var minute = 0
        val hm = Regex("(\\d{1,2})\\s*:\\s*(\\d{2})").find(n)
        if (hm != null) {
            val h = hm.groupValues[1].toIntOrNull()
            val m = hm.groupValues[2].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                hour = h
                minute = m
            }
        }
        if (hour == null) {
            val period = "(صباح|صباحا|مساء|مساءا|عصر|عصرا|ظهر|ظهرا|ليل|ليلا|فجر|فجرا|الليل|العصر|ص|م)"
            val r1 = Regex("الساعه\\s*(\\d{1,2})(?:\\s*و\\s*(\\d{1,2}))?\\s*(" + period + ")?").find(n)
            val r2 = Regex("(\\d{1,2})(?:\\s*و\\s*(\\d{1,2}))?\\s*(" + period + ")").find(n)
            val m = r1 ?: r2
            if (m != null) {
                var h = m.groupValues[1].toIntOrNull()
                val mm = m.groupValues[2].toIntOrNull()
                val p = m.groupValues.getOrNull(3).orEmpty()
                if (h != null && h in 0..23) {
                    val pm = p.startsWith("م") && p != "م" || p.contains("مساء") || p.contains("عصر") ||
                        p.contains("ليل") || p == "م"
                    if (pm && h < 12) h += 12
                    if (!pm && p.isNotBlank() && p.startsWith("ص") && h == 12) h = 0
                    if (mm != null && mm in 0..59) minute = mm
                    hour = h
                }
            }
        }

        // ---- اليوم
        var dayCal: Calendar? = null
        var explicitDay = false
        if (n.contains("بعد بكر") || n.contains("بعد غد")) {
            dayCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 2) }
            explicitDay = true
        } else if (n.contains("غدا") || n.contains("بكرا") || n.contains("بكره")) {
            dayCal = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
            explicitDay = true
        }
        if (dayCal == null) {
            for ((word, dow) in weekdayMap) {
                if (n.contains(word)) {
                    val c = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
                    var guard = 0
                    while (c.get(Calendar.DAY_OF_WEEK) != dow && guard < 8) {
                        c.add(Calendar.DAY_OF_YEAR, 1)
                        guard++
                    }
                    dayCal = c
                    explicitDay = true
                    break
                }
            }
        }
        if (dayCal == null) {
            val dm = Regex("(\\d{1,2})\\s*[-/.]\\s*(\\d{1,2})(?:\\s*[-/.]\\s*(\\d{2,4}))?").find(n)
            if (dm != null) {
                val d = dm.groupValues[1].toIntOrNull()
                val mo = dm.groupValues[2].toIntOrNull()
                var y = dm.groupValues[3].toIntOrNull()
                if (d != null && mo != null && d in 1..31 && mo in 1..12) {
                    if (y != null && y < 100) y += 2000
                    val c = Calendar.getInstance().apply {
                        timeInMillis = nowMs
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (y != null) c.set(Calendar.YEAR, y)
                    c.set(Calendar.MONTH, mo - 1)
                    val maxDay = c.getActualMaximum(Calendar.DAY_OF_MONTH)
                    c.set(Calendar.DAY_OF_MONTH, d.coerceIn(1, maxDay))
                    // لو التاريخ خلص (من غير سنة) نروح للسنة الجاية
                    if (y == null) {
                        val today0 = Calendar.getInstance().apply {
                            timeInMillis = nowMs
                            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                        }
                        if (c.timeInMillis < today0.timeInMillis) c.add(Calendar.YEAR, 1)
                    }
                    dayCal = c
                    explicitDay = true
                }
            }
        }
        if (dayCal == null && n.contains("اليوم")) {
            dayCal = (now.clone() as Calendar)
            explicitDay = true
        }

        // مفيش تاريخ ولا وقت أصلاً
        if (!explicitDay && hour == null) return null

        val cal = (dayCal ?: now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour ?: 9)
            set(Calendar.MINUTE, if (hour == null) 0 else minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (!explicitDay && hour != null && cal.timeInMillis <= nowMs + 60_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val at = cal.timeInMillis
        if (at <= nowMs + 60_000L) return null
        return at
    }

    fun chipLabel(at: Long): String {
        val cal = Calendar.getInstance()
        cal.timeInMillis = at
        return NoteDates.display(NoteDates.keyOf(cal)) + " " + Tools.clock(at)
    }
}
