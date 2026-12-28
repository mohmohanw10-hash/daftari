package com.daftari.app

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * النسخة الاحتياطية الأسبوعية الأوتوماتيكية (٥٫٩): شغل دوري بياخد نفس ملف ZIP
 * اللي بتعمله «نسخة كاملة» ويحفظه في Daftari/backups جوه ذاكرة التطبيق الخارجية،
 * وبيخلّي آخر ٤ نسخ بس. مفيش أي رفع على درايف — كله على الجهاز.
 */
object AutoBackup {

    private const val WORK = "daftari-weekly-backup"
    private const val PREFS = "daftari_auto_backup"
    private const val KEEP = 4

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(ctx: Context): Boolean = sp(ctx).getBoolean("enabled", false)

    fun setEnabled(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("enabled", v).apply()
        schedule(ctx, v)
    }

    fun lastAt(ctx: Context): Long = sp(ctx).getLong("last", 0L)

    private fun setLastAt(ctx: Context, v: Long) {
        sp(ctx).edit().putLong("last", v).apply()
    }

    /** مجلد النسخ: Daftari/backups جوه مساحة التطبيق الخارجية. */
    fun dir(ctx: Context): File =
        File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "Daftari/backups").apply { mkdirs() }

    fun latest(ctx: Context): File? = dir(ctx).listFiles()
        ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
        ?.maxByOrNull { it.lastModified() }

    fun count(ctx: Context): Int = dir(ctx).listFiles()
        ?.count { it.isFile && it.name.endsWith(".zip", ignoreCase = true) } ?: 0

    private fun trim(ctx: Context) {
        val files = dir(ctx).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        files.drop(KEEP).forEach { runCatching { it.delete() } }
    }

    /**
     * بتعمل نسخة دلوقتي: بتاخد الـZIP من نفس مسار «نسخة كاملة» (نفس الشكل بالظبط)،
     * بتنقله لمجلد النسخ، وبتشيل الأقدم بعد آخر ٤.
     */
    fun writeNow(ctx: Context): File? {
        val temp = Backup.exportToCache(ctx) ?: return null
        return try {
            val dest = File(dir(ctx), "daftari-auto-" + temp.name.removePrefix("daftari-backup-"))
            temp.copyTo(dest, overwrite = true)
            runCatching { temp.delete() }
            setLastAt(ctx, System.currentTimeMillis())
            trim(ctx)
            dest
        } catch (e: Exception) {
            runCatching { temp.delete() }
            null
        }
    }

    fun schedule(ctx: Context, on: Boolean) {
        try {
            val wm = WorkManager.getInstance(ctx)
            if (!on) {
                wm.cancelUniqueWork(WORK)
                return
            }
            val req = PeriodicWorkRequestBuilder<WeeklyBackupWorker>(7, TimeUnit.DAYS)
                .setInitialDelay(initialDelayMs(ctx), TimeUnit.MILLISECONDS)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.HOURS)
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        } catch (e: Exception) {
            // WorkManager مش متاح على الجهاز — الإعداد بيفضل محفوظ
        }
    }

    /** ٥٫١٧: يوم النسخة الأسبوعية من الإعدادات (٠ الأحد .. ٦ السبت). */
    fun day(ctx: Context): Int =
        ctx.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
            .getInt("weekly_backup_day", 1)
            .coerceIn(0, 6)

    private fun initialDelayMs(ctx: Context): Long {
        val cal = java.util.Calendar.getInstance()
        val targetDow = day(ctx) + 1
        cal.set(java.util.Calendar.HOUR_OF_DAY, 9)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        var guard = 0
        while ((cal.get(java.util.Calendar.DAY_OF_WEEK) != targetDow ||
                cal.timeInMillis <= System.currentTimeMillis()) && guard < 14
        ) {
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
            guard++
        }
        return (cal.timeInMillis - System.currentTimeMillis()).coerceAtLeast(60_000L)
    }

    /** يشارك أحدث نسخة من خلال أي تطبيق (واتساب، درايف، إيميل...). */
    fun shareLatest(ctx: Context): Boolean {
        val file = latest(ctx) ?: return false
        return try {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "نسخة دفتري")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(send, "شارك النسخة").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** الشغل الدوري بتاع النسخة الأسبوعية. */
class WeeklyBackupWorker(app: Context, params: WorkerParameters) : Worker(app, params) {

    override fun doWork(): Result {
        val ctx = applicationContext
        if (!AutoBackup.enabled(ctx)) return Result.success()
        val out = AutoBackup.writeNow(ctx)
        return if (out != null) Result.success() else Result.retry()
    }
}
