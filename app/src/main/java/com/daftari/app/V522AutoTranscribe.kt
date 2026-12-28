package com.daftari.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.Data
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * ٥٫٢٢: التفريغ التلقائي للتسجيلات الجديدة في الخلفية.
 * شغل واحد ورا التاني (طابور WorkManager)، أولوية منخفضة، بس لو التسجيل مش قصير (٣ ثواني على الأقل)
 * ومعهوش تفريغ لسه، وبس لو موديل Vosk نازل على الجهاز. مفيش تفريغ يدوي بيتغير — الزر القديم زي ما هو.
 */
object AutoTranscribe {

    const val WORK = "v522_auto_transcribe"

    fun shouldDo(ctx: Context, file: File): Boolean {
        val settings = Settings(ctx)
        if (!settings.autoTranscribe) return false
        if (!file.exists()) return false
        if (!Transcribe.isReady(ctx)) return false
        if (Recordings.transcriptOf(ctx, file.name).isNotBlank()) return false
        val duration = runCatching { Recordings.durationMs(file) }.getOrDefault(0L)
        if (duration in 1L until 3000L) return false
        return true
    }

    fun enqueue(ctx: Context, file: File) {
        runCatching {
            if (!shouldDo(ctx, file)) return
            val data = Data.Builder().putString("file", file.name).build()
            val req = OneTimeWorkRequestBuilder<AutoTranscribeWorker>()
                .setInputData(data)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            WorkManager.getInstance(ctx.applicationContext)
                .enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }

    fun notifyQuiet(ctx: Context, recName: String) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(
                    "auto_transcribe_v522",
                    "تفريغ تلقائي هادي",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "إشعار صغير من غير صوت لما تسجيل يتفرّغ لوحده"
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
                nm.createNotificationChannel(ch)
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val open = Notify.openApp(ctx, MainActivity.TAB_RECORDER, null, 9450)
            val n = NotificationCompat.Builder(ctx, "auto_transcribe_v522")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("اتفرّغ التسجيل")
                .setContentText(recName)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .build()
            nm.notify(9451, n)
        } catch (e: Exception) {
        }
    }
}

class AutoTranscribeWorker(app: Context, params: WorkerParameters) : Worker(app, params) {

    override fun doWork(): Result {
        val ctx = applicationContext
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            val name = inputData.getString("file") ?: return Result.success()
            val file = File(Recordings.dir(ctx), name)
            if (!AutoTranscribe.shouldDo(ctx, file)) return Result.success()
            val result = runBlocking { Transcribe.transcribe(ctx, file) }
            if (result.ok && result.text.isNotBlank()) {
                Recordings.setTranscript(ctx, file, result.text, Transcribe.segsToJson(result.segments))
                AutoTranscribe.notifyQuiet(ctx, Recordings.nameOf(ctx, name).ifBlank { name })
            }
        } catch (e: Exception) {
            // التفريغ التلقائي مش حرج — لو فشل بنسيبه للمستخدم يجربه بالزر اليدوي
        }
        return Result.success()
    }
}
