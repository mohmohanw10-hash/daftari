package com.daftari.app

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlin.math.abs

/**
 * ٥٫٤٣–٥٫٤٤: فقاعة عائمة صغيرة ونصف شفافة خاصة بحافظة النصوص فوق كل التطبيقات (٥٫٤٤: نص حجمها ~٢٠dp).
 * اختيارية — تتفتح وتتقفل من إعدادات حافظة النصوص (أو من شاشة حافظة النصوص).
 * تتسحب وتفضل مكانها، وضغطة واحدة تفتح النصوص المنسوخة على طول.
 * مستقلة عن فقاعة دفتري الأساسية (مكان مختلف افتراضيًا) وما بتتعارضش معاها.
 */
class ClipBubbleService : Service() {

    private lateinit var wm: WindowManager
    private var view: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        Notify.ensureChannels(this)
        startForegroundCompat()
        if (!canDraw(this)) {
            stopSelf()
            return
        }
        try {
            build()
            running = true
        } catch (e: Exception) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!canDraw(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        try {
            if (view == null) build()
            running = true
        } catch (e: Exception) {
        }
        return START_STICKY
    }

    override fun onDestroy() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        params = null
        running = false
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun screenSize(): android.graphics.Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            android.graphics.Point(b.width(), b.height())
        } else {
            val dm = resources.displayMetrics
            android.graphics.Point(dm.widthPixels, dm.heightPixels)
        }
    }

    private fun build() {
        val size = dp(20)
        val tv = TextView(this).apply {
            text = "📋"
            setTextColor(Color.WHITE)
            textSize = 10f
            gravity = Gravity.CENTER
            includeFontPadding = false
            alpha = 0.58f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(0xD91F7A5C.toInt(), 0xD90E4A38.toInt())
                gradientType = GradientDrawable.LINEAR_GRADIENT
                orientation = GradientDrawable.Orientation.TL_BR
                setStroke(dp(1), 0x99A7E8CC.toInt())
            }
        }

        val screen = screenSize()
        val sp = getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        val savedX = ExtraPrefs.int(this, "clip_bubble_x", Int.MIN_VALUE)
        val savedY = ExtraPrefs.int(this, "clip_bubble_y", Int.MIN_VALUE)
        // مكان افتراضي تحت فقاعة دفتري الأساسية على الشمال — من غير تعارض
        val startX = if (savedX == Int.MIN_VALUE) dp(6)
        else savedX.coerceIn(0, (screen.x - size).coerceAtLeast(0))
        val startY = if (savedY == Int.MIN_VALUE) (screen.y / 3 + dp(74))
        else savedY.coerceIn(0, (screen.y - size - dp(24)).coerceAtLeast(0))

        val p = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }
        params = p

        var startXPos = 0
        var startYPos = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        var downAt = 0L

        tv.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startXPos = p.x
                    startYPos = p.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    downAt = System.currentTimeMillis()
                    tv.animate().alpha(0.9f).setDuration(100).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) + abs(dy) > dp(6)) moved = true
                    if (moved) {
                        val sz = screenSize()
                        p.x = (startXPos + dx).coerceIn(0, (sz.x - size).coerceAtLeast(0))
                        p.y = (startYPos + dy).coerceIn(0, (sz.y - size - dp(24)).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(tv, p) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        ExtraPrefs.putInt(this, "clip_bubble_x", p.x)
                        ExtraPrefs.putInt(this, "clip_bubble_y", p.y)
                    } else {
                        // ٥٫٤٧: تبديل — لو «حافظة النصوص» مفتوحة قدامنا نقفلها ونرجّع للي كان عليه، وإلا نفتحها
                        if (onScreen && MainActivity.visibleNow) {
                            val act = closeAction
                            if (act != null) {
                                android.os.Handler(android.os.Looper.getMainLooper()).post { act.invoke() }
                            } else {
                                openClipboard()
                            }
                        } else {
                            openClipboard()
                        }
                    }
                    tv.animate().alpha(0.58f).setDuration(200).start()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    tv.animate().alpha(0.58f).setDuration(200).start()
                    false
                }
                else -> false
            }
        }

        view = tv
        runCatching { wm.addView(tv, p) }
    }

    /** ضغطة على الفقاعة: نفتح «حافظة النصوص» على النصوص المحفوظة على طول. */
    private fun openClipboard() {
        runCatching {
            val i = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
                putExtra(MainActivity.EXTRA_FROM_CLIP_BUBBLE, true)
            }
            startActivity(i)
        }
    }

    private fun startForegroundCompat() {
        val n = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                ServiceCompat.startForeground(this, NOTIF_ID, n, 0)
            }
        } catch (e: Exception) {
            stopSelf()
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            9191,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val close = PendingIntent.getBroadcast(
            this,
            9192,
            Intent(this, ClipBubbleStopReceiver::class.java).setAction(ACTION_STOP_CLIP_BUBBLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, Notify.CHANNEL_BUBBLE)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("حافظة النصوص — الفقاعة العائمة")
            .setContentText("دوس الفقاعة تفتح النصوص المنسوخة")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إخفاء", close)
            .build()
    }

    companion object {
        const val NOTIF_ID = 9190
        const val ACTION_STOP_CLIP_BUBBLE = "com.daftari.app.STOP_CLIP_BUBBLE"

        @Volatile
        var running: Boolean = false

        /** ٥٫٤٧: هل شاشة «حافظة النصوص» هي اللي في المقدمة دلوقتي؟ وإزاي نقفلها ونرجّع. */
        @Volatile
        var onScreen: Boolean = false

        @Volatile
        var closeAction: (() -> Unit)? = null

        fun canDraw(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

        fun isWanted(ctx: Context): Boolean = ClipPrefs.clipBubble(ctx) && canDraw(ctx)

        fun ensure(ctx: Context) {
            try {
                if (isWanted(ctx) && !running) start(ctx)
            } catch (t: Throwable) {
            }
        }

        fun start(ctx: Context) {
            try {
                val intent = Intent(ctx, ClipBubbleService::class.java)
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent)
                else ctx.startService(intent)
            } catch (e: Exception) {
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, ClipBubbleService::class.java))
            } catch (e: Exception) {
            }
        }

        fun openOverlaySettings(ctx: Context) {
            runCatching {
                ctx.applicationContext.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + ctx.packageName)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}

/** ٥٫٤٧: هل «حافظة النصوص» اتفتحت من فقاعة الحافظة نفسها (عشان الإغلاق يرجّع لنفس التطبيق اللي قبله)؟ */
object ClipBubbleNav {
    @Volatile
    var fromBubble: Boolean = false
}

/** زر «إخفاء» في إشعار فقاعة حافظة النصوص. */
class ClipBubbleStopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        ClipPrefs.setClipBubble(context, false)
        ClipBubbleService.stop(context)
    }
}
