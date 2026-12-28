package com.daftari.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File

/**
 * محرّك التسجيل المشترك بين شاشة المسجل والخدمة، عشان التسجيل يكمّل
 * والتطبيق في الخلفية أو مقفول.
 */
object RecorderHub {

    private var engineRef: RecorderEngine? = null
    private var appContext: Context? = null

    var recording by mutableStateOf(false)
        private set

    var lastFile by mutableStateOf<File?>(null)
        private set

    /** ٥٫١٧: فولدر مخصص للتسجيل الجاي بس (فاضي = بدون فولدر، null = الافتراضي). */
    var pendingFolder: String? = null

    /** الفولدر اللي التسجيل الحالي بيتسجّل فيه. */
    private var activeFolder: String? = null

    /** ٥٫٣٣: كونتكست التطبيق للأماكن اللي مش معاها كونتكست. */
    fun ctx(): Context? = appContext

    fun engine(ctx: Context): RecorderEngine {
        appContext = ctx.applicationContext
        val existing = engineRef
        if (existing != null) return existing
        val created = RecorderEngine(ctx.applicationContext)
        engineRef = created
        return created
    }

    fun start(ctx: Context, folderOverride: String? = null): File? {
        val c = ctx.applicationContext
        val chosen = folderOverride ?: pendingFolder ?: RecFolders.defaultFolder(c)
        pendingFolder = null
        activeFolder = chosen
        val noise = runCatching { RecV533.noiseOn(c) }.getOrDefault(false)
        val file = engine(ctx).start(noise)
        if (file == null) {
            activeFolder = null
            return null
        }
        lastFile = file
        recording = true
        // ٥٫٣٣: إيقاف مؤقت وقت المكالمات
        runCatching { RecCallGuard.start(c) }
        RecordingService.start(ctx)
        return file
    }

    /** يوقف التسجيل ويرجّع الملف (لو طلع سليم). */
    fun stop(ctx: Context? = null, stopService: Boolean = true): File? {
        val e = engineRef
        val file = e?.stop()
        recording = false
        lastFile = file
        val c = ctx?.applicationContext ?: appContext
        val folder = activeFolder
        activeFolder = null
        runCatching { RecCallGuard.stop() }
        if (file != null && c != null) {
            runCatching { RecFolders.finish(c, file, folder) }
            runCatching { AutoTranscribe.enqueue(c, file) }
            // ٥٫٣٣: نسخة تلقائية لمجلد الحفظ اللي اختاره المستخدم (لو فيه)
            runCatching {
                val exported = RecStorage.exportCopy(c, file)
                if (exported != null) ToastCompat.show(c, "اتحفظت نسخة في: $exported")
            }
        }
        if (stopService && c != null) RecordingService.stop(c)
        return file
    }

    fun cancel(ctx: Context? = null) {
        engineRef?.cancel()
        runCatching { RecCallGuard.stop() }
        recording = false
        lastFile = null
        activeFolder = null
        val c = ctx?.applicationContext ?: appContext
        if (c != null) RecordingService.stop(c)
    }

    fun pause() {
        engineRef?.pause()
    }

    fun resume() {
        engineRef?.resume()
    }

    fun isPaused(): Boolean = engineRef?.isPaused == true

    fun elapsedMs(): Long = engineRef?.elapsedMs() ?: 0L
}

/** خدمة التسجيل في المقدمة — إشعار ثابت وفيه زرار إيقاف. */
class RecordingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            RecorderHub.stop(this, stopService = false)
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            startForeground(NOTIF_ID, build(this))
            START_STICKY
        } catch (e: Exception) {
            stopSelf()
            START_NOT_STICKY
        }
    }

    companion object {
        const val ACTION_START = "com.daftari.app.RECORDING_START"
        const val ACTION_STOP = "com.daftari.app.RECORDING_STOP"
        const val CHANNEL = "recording_v32"
        const val NOTIF_ID = 4402

        fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val ch = NotificationChannel(
                CHANNEL,
                "التسجيل في الخلفية",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار ثابت طول ما التسجيل شغال، وفيه زرار إيقاف"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }

        fun build(ctx: Context): Notification {
            ensureChannel(ctx)
            val open = Notify.openApp(ctx, MainActivity.TAB_RECORDER, null, 9300)
            val stop = PendingIntent.getService(
                ctx,
                9301,
                Intent(ctx, RecordingService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // طريق شاشة القفل (٥٫٦): تفتح التسجيل السريع فوق القفل
            val quick = V56Shortcuts.quickRecordPending(ctx, 9302)
            return NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("دفتري بيسجّل")
                .setContentText("التسجيل شغال في الخلفية — اضغط إيقاف لما تخلص")
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(open)
                .addAction(android.R.drawable.ic_btn_speak_now, "تسجيل سريع", quick)
                .addAction(android.R.drawable.ic_media_pause, "إيقاف التسجيل", stop)
                .build()
        }

        fun start(ctx: Context) {
            val app = ctx.applicationContext
            try {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, RecordingService::class.java).setAction(ACTION_START)
                )
            } catch (e: Exception) {
                ToastCompat.show(app, "مش قادر أشغّل التسجيل في الخلفية")
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.applicationContext.stopService(Intent(ctx.applicationContext, RecordingService::class.java))
            } catch (e: Exception) {
            }
        }
    }
}
