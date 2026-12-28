package com.daftari.app

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «أبلغ عن مشكلة» (٥٫١٣): بيجمع آخر عطل من crash-log.txt + موديل الجهاز + إصدار أندرويد
 * + إصدار دفتري، ويفتح واتساب بالتقرير جاهز — المستخدم هو اللي يدوس إرسال.
 */
object ReportProblem {

    fun versionName(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    @Suppress("DEPRECATION")
    fun versionCode(ctx: Context): Long = runCatching {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }.getOrDefault(0L)

    /** آخر عطل مكتوب في سجل الأعطال، أو null لو مفيش. */
    fun lastCrash(ctx: Context): String? = runCatching {
        val f = File(ctx.filesDir, "crash-log.txt")
        if (!f.exists()) return@runCatching null
        val blocks = f.readText().split("===== انهيار =====")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        blocks.lastOrNull()
    }.getOrNull()

    /** نص التقرير كامل، جاهز للإرسال. */
    fun buildReport(ctx: Context, screen: String): String {
        val now = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        }.getOrDefault("")
        val crash = lastCrash(ctx)
        val sb = StringBuilder()
        sb.append("تقرير مشكلة — دفتري\n")
        sb.append("الوقت: ").append(now).append('\n')
        sb.append("الشاشة اللي كنت فيها: ").append(screen).append('\n')
        sb.append("الإصدار: ").append(versionName(ctx)).append(" (").append(versionCode(ctx)).append(")\n")
        sb.append("الجهاز: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        sb.append(" · أندرويد ").append(Build.VERSION.RELEASE)
        sb.append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("\nاكتب تحت إيه اللي حصل بالظبط.\n")
        sb.append("--------------------------------------------------\n")
        if (crash != null) {
            sb.append("آخر عطل مسجّل:\n").append(crash).append('\n')
        } else {
            sb.append("مفيش أعطال مسجّلة على الجهاز.\n")
        }
        return sb.toString()
    }

    /** يفتح واتساب (أو أي تطبيق يقبل نص) بالتقرير جاهز للإرسال. */
    fun send(ctx: Context, screen: String) {
        val app = ctx.applicationContext
        val text = buildReport(app, screen)
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val wa = Intent(send).setPackage("com.whatsapp")
            val waBiz = Intent(send).setPackage("com.whatsapp.w4b")
            val target = when {
                wa.resolveActivity(app.packageManager) != null -> wa
                waBiz.resolveActivity(app.packageManager) != null -> waBiz
                else -> Intent.createChooser(send, "إبلاغ عن مشكلة").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            app.startActivity(target)
        }.onFailure {
            ToastCompat.show(app, "مفيش تطبيق يقدر يبعت التقرير")
        }
    }
}
