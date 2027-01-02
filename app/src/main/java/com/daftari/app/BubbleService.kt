package com.daftari.app

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.ServiceCompat
import java.io.File
import kotlin.math.abs

/**
 * فقاعة عائمة صغيرة وشبه شفافة فوق كل التطبيقات.
 * الحجم والشفافية من الإعدادات، وبتخفّ أكتر وهي مش مستخدمة.
 */
class BubbleService : Service() {

    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var menu: LinearLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var menuParams: WindowManager.LayoutParams? = null
    private var menuVisible = false
    /** ٥٫٢٤: وضع تثبيت الأدوات في منيو الفقاعة. */
    private var pinEdit = false

    private var sizeDp = 32
    private var baseAlpha = 0.68f
    private var autoFade = true

    /** فقاعة المايك: تسجيل صوتي بضغطة من أي تطبيق (أصغر من الأساسية وشبه شفافة). */
    private var micView: FrameLayout? = null
    private var micFace: TextView? = null
    private var micPauseBtn: TextView? = null
    private var micStopBtn: TextView? = null
    private var micParams: WindowManager.LayoutParams? = null
    private var micOn = true
    /** ٥٫١٧: سلوك دوسة/ضغطة فقاعة المايك، وشريط «أضف لفولدر» بعد التسجيل. */
    private var pressMode = "short_record"
    private var chipOn = true
    private var recChipView: LinearLayout? = null
    private var recChipParams: WindowManager.LayoutParams? = null

    /** المشغّل السريع: كل الوجهات في شاشة واحدة (ضغطة مطوّلة على الفقاعة). */
    private var launcher: LinearLayout? = null
    private var launcherParams: WindowManager.LayoutParams? = null

    /** بتحدّث عدّاد دقايق التسجيل ونبض الفقاعة. */
    private val micHandler = Handler(Looper.getMainLooper())
    private val micTick = object : Runnable {
        override fun run() {
            paintMic()
            micHandler.postDelayed(this, 500L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        readSettings()
        Notify.ensureChannels(this)
        startForegroundCompat()
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        try {
            buildMenu()
            buildBubble()
            if (micOn) buildMicBubble()
            running = true
        } catch (e: Exception) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        // 5.29: الخدمة دايمة — نسجّلها في المقدمة مع كل بدء (START_STICKY + START_FOREGROUND).
        startForegroundCompat()
        if (bubble == null) readSettings()
        try {
            if (bubble == null) {
                buildMenu()
                buildBubble()
            }
            if (micOn && micView == null) buildMicBubble()
            running = true
        } catch (e: Exception) {
        }
        return START_STICKY
    }

    /** 5.29: لو النظام شال التطبيق من قايمة الأخيرة نرجّع الفقاعة بسرعة. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        try {
            val sp = getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
            if (sp.getBoolean("bubble", false) &&
                sp.getBoolean("bubble_alive", true) &&
                android.provider.Settings.canDrawOverlays(this)
            ) {
                scheduleRestart()
            }
        } catch (t: Throwable) {
        }
    }

    private fun scheduleRestart() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                this,
                7100,
                Intent(this, BubbleRestartReceiver::class.java).setAction(ACTION_RESTART_BUBBLE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val at = System.currentTimeMillis() + 1500L
            try {
                if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                    am.set(AlarmManager.RTC_WAKEUP, at, pi)
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                }
            } catch (t: Throwable) {
                am.set(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (t: Throwable) {
        }
    }

    private fun readSettings() {
        val sp = applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        sizeDp = sp.getInt("bubble_size", 32).coerceIn(24, 64)
        baseAlpha = sp.getInt("bubble_alpha", 68).coerceIn(20, 100) / 100f
        autoFade = sp.getBoolean("bubble_fade", true)
        micOn = sp.getBoolean("mic_bubble", true)
        pressMode = sp.getString("mic_press_mode", "short_record") ?: "short_record"
        chipOn = sp.getBoolean("rec_chip", true)
    }

    override fun onDestroy() {
        micHandler.removeCallbacks(micTick)
        hideRecChip()
        micView?.let { runCatching { wm.removeView(it) } }
        micView = null
        micParams = null
        hideLauncher()
        hideMenu()
        bubble?.let { runCatching { wm.removeView(it) } }
        menu?.let { runCatching { wm.removeView(it) } }
        bubble = null
        menu = null
        bubbleParams = null
        menuParams = null
        running = false
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun screenSize(): Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val dm = resources.displayMetrics
            Point(dm.widthPixels, dm.heightPixels)
        }
    }

    private fun overlayParams(width: Int, height: Int, x: Int, y: Int): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
    }

    private fun buildBubble() {
        val size = dp(sizeDp)
        val tv = TextView(this).apply {
            text = "✎"
            setTextColor(Color.WHITE)
            textSize = (sizeDp * 0.5f).coerceIn(12f, 30f)
            gravity = Gravity.CENTER
            alpha = baseAlpha
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(0xFF4FD39A.toInt(), 0xFF177A53.toInt())
                gradientType = GradientDrawable.LINEAR_GRADIENT
                orientation = GradientDrawable.Orientation.TL_BR
                setStroke(dp(1), 0xB39BF0C8.toInt())
            }
        }

        val screen = screenSize()
        // ٥٫١٩: الفقاعة بتفضل في مكانها بالظبط زي ما سابها المستخدم (من غير ما تلتصق بالحافة)
        val savedX = ExtraPrefs.int(this, "bubble_x", Int.MIN_VALUE)
        val savedY = ExtraPrefs.int(this, "bubble_y", Int.MIN_VALUE)
        val homeX = if (savedX == Int.MIN_VALUE) dp(6)
        else savedX.coerceIn(0, (screen.x - size).coerceAtLeast(0))
        val homeY = if (savedY == Int.MIN_VALUE) (screen.y / 3).coerceAtLeast(dp(60))
        else savedY.coerceIn(0, (screen.y - size - dp(24)).coerceAtLeast(0))
        val params = overlayParams(size, size, homeX, homeY)
        bubbleParams = params

        val idleRunnable = Runnable {
            if (!menuVisible) {
                val target = if (autoFade) baseAlpha * 0.55f else baseAlpha
                tv.animate().alpha(target).setDuration(400).start()
            }
        }

        var startX = 0
        var startY = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        var longPressed = false

        // ضغطة مطوّلة: تفتح المشغّل السريع بكل الوجهات
        val longPress = Runnable {
            if (!moved) {
                longPressed = true
                hideMenu()
                showLauncher()
            }
        }

        tv.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    longPressed = false
                    tv.removeCallbacks(idleRunnable)
                    tv.animate().alpha(baseAlpha).setDuration(100).start()
                    tv.postDelayed(longPress, 520)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) + abs(dy) > dp(6)) {
                        moved = true
                        tv.removeCallbacks(longPress)
                    }
                    if (moved) {
                        val sz = screenSize()
                        params.x = (startX + dx).coerceIn(0, (sz.x - size).coerceAtLeast(0))
                        params.y = (startY + dy).coerceIn(0, (sz.y - size - dp(24)).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(tv, params) }
                        if (menuVisible) positionMenu()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    tv.removeCallbacks(longPress)
                    if (!longPressed) {
                        if (moved) {
                            // ٥٫١٩: المكان بيتحفظ زي ما هو — مفيش شد للحافة
                            ExtraPrefs.putInt(this, "bubble_x", params.x)
                            ExtraPrefs.putInt(this, "bubble_y", params.y)
                        } else {
                            toggleMenu()
                        }
                    }
                    longPressed = false
                    tv.postDelayed(idleRunnable, 2600)
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    tv.removeCallbacks(longPress)
                    longPressed = false
                    tv.postDelayed(idleRunnable, 2600)
                    false
                }
                else -> false
            }
        }

        bubble = tv
        runCatching { wm.addView(tv, params) }
        tv.postDelayed(idleRunnable, 2600)
    }

    // ------------------------------------------------------- فقاعة المايك

    /** مقاس فقاعة المايك: أصغر من الأساسية بشوية وشبه شفافة. */
    private fun micIdleSize(): Int = ((sizeDp * 0.7f).toInt()).coerceIn(24, 42).let { dp(it) }

    /** مقاس زر وقت التسجيل: ٤٨dp عشان اللمسة تبقى مريحة. */
    private fun micBtnSize(): Int = dp(48)

    /** المسافة بين الزرين: ١٠dp عشان ما يدوسش على التاني بالغلط. */
    private fun micGap(): Int = dp(10)

    /** عرض الفقاعة وقت التسجيل: زر + مسافة + زر. */
    private fun micRecordWidth(): Int = micBtnSize() * 2 + micGap()

    /** فقاعة مايك صغيرة جنب الفقاعة الأساسية: دوسة تبدأ التسجيل، ووقت التسجيل بتتقسم زرين. */
    private fun buildMicBubble() {
        if (micView != null) return
        val size = micIdleSize()
        val root = FrameLayout(this)
        val face = TextView(this).apply {
            text = "\uD83C\uDF99"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
        }
        root.addView(
            face,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )
        micFace = face
        root.alpha = 0.6f
        paintMicBg(root, false, size, size)

        val screen = screenSize()
        val savedX = ExtraPrefs.int(this, "mic_x", Int.MIN_VALUE)
        val savedY = ExtraPrefs.int(this, "mic_y", Int.MIN_VALUE)
        val startX = if (savedX == Int.MIN_VALUE) (screen.x - size - dp(4)).coerceAtLeast(0) else savedX
        val startY = if (savedY == Int.MIN_VALUE) (screen.y / 3 + dp(64)) else savedY
        val params = overlayParams(size, size, startX, startY)
        micParams = params

        var startXPos = 0
        var startYPos = 0
        var downRawX = 0f
        var downRawY = 0f
        var moved = false
        var longPressed = false
        val longPress = Runnable {
            if (!moved) {
                longPressed = true
                micLongPress()
            }
        }

        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startXPos = params.x
                    startYPos = params.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    longPressed = false
                    root.animate().alpha(1f).setDuration(100).start()
                    root.postDelayed(longPress, 500)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) + abs(dy) > dp(6)) {
                        moved = true
                        root.removeCallbacks(longPress)
                    }
                    if (moved) {
                        val sz = screenSize()
                        params.x = (startXPos + dx).coerceIn(0, (sz.x - params.width).coerceAtLeast(0))
                        params.y = (startYPos + dy).coerceIn(0, (sz.y - params.height - dp(24)).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(root, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    root.removeCallbacks(longPress)
                    if (longPressed) {
                        // الضغطة المطوّلة عملت شغلها
                    } else if (moved) {
                        // مكانها بيتحفظ زي ما المستخدم سابها (على الهوم سكرين كمان)
                        ExtraPrefs.putInt(this, "mic_x", params.x)
                        ExtraPrefs.putInt(this, "mic_y", params.y)
                    } else if (RecorderHub.recording) {
                        toggleMicRecording()
                    } else if (pressMode == "short_record") {
                        toggleMicRecording()
                    } else {
                        openFolderPicker()
                    }
                    longPressed = false
                    if (!RecorderHub.recording) root.animate().alpha(0.6f).setDuration(200).start()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    root.removeCallbacks(longPress)
                    longPressed = false
                    if (!RecorderHub.recording) root.animate().alpha(0.6f).setDuration(200).start()
                    false
                }
                else -> false
            }
        }

        micView = root
        runCatching { wm.addView(root, params) }
    }

    /** خلفية الفقاعة: داكنة شبه شفافة وهي مستنية، وأحمر متدرّج وقت التسجيل. */
    private fun paintMicBg(view: View, recording: Boolean, width: Int, height: Int) {
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22).toFloat()
            if (recording) {
                colors = intArrayOf(0xFFE23B4E.toInt(), 0xFF9C1420.toInt())
                gradientType = GradientDrawable.LINEAR_GRADIENT
                orientation = GradientDrawable.Orientation.TL_BR
            } else {
                setColor(0x99143028.toInt())
            }
            setStroke(dp(1), if (recording) 0xFFFFB4BC.toInt() else 0x88B9F0D8.toInt())
        }
        val p = micParams ?: return
        if (p.width != width || p.height != height) {
            p.width = width
            p.height = height
            micView?.let { v -> runCatching { wm.updateViewLayout(v, p) } }
        }
    }

    /** زر صغير مدوّر جوه الفقاعة وقت التسجيل (رمز بس من غير أي كلام). */
    private fun micButton(glyph: String, bg: Int, onClick: () -> Unit): TextView {
        val btn = TextView(this).apply {
            text = glyph
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bg)
                setStroke(dp(1), 0x66FFFFFF)
            }
            setOnClickListener { onClick() }
        }
        return btn
    }

    /** تقسيمة وقت التسجيل: زر إيقاف مؤقت/استكمال + زر إنهاء وحفظ، بمسافة ١٠dp. */
    private fun ensureMicButtons(root: FrameLayout) {
        if (micPauseBtn != null && micStopBtn != null) return
        micFace?.visibility = View.GONE
        val side = micBtnSize()
        val pause = micButton("\u23F8", 0xCC2B1116.toInt()) {
            try {
                if (RecorderHub.isPaused()) RecorderHub.resume() else RecorderHub.pause()
            } catch (e: Exception) {
            }
            paintMic()
        }
        val stop = micButton("\u23F9", 0xCC7A0C15.toInt()) {
            stopMicRecording(openRecorder = false)
            paintMic()
        }
        val lpPause = FrameLayout.LayoutParams(side, side, Gravity.START or Gravity.CENTER_VERTICAL)
        val lpStop = FrameLayout.LayoutParams(side, side, Gravity.END or Gravity.CENTER_VERTICAL)
        root.addView(pause, lpPause)
        root.addView(stop, lpStop)
        micPauseBtn = pause
        micStopBtn = stop
    }

    /** رجوع الفقاعة لزر واحد لما التسجيل يقف. */
    private fun clearMicButtons(root: FrameLayout) {
        micPauseBtn?.let { v -> runCatching { root.removeView(v) } }
        micStopBtn?.let { v -> runCatching { root.removeView(v) } }
        micPauseBtn = null
        micStopBtn = null
        micFace?.visibility = View.VISIBLE
    }

    /** شكل الفقاعة حسب حالة التسجيل: زر واحد وهي مستنية، وزرين وهي بتسجّل. */
    private fun paintMic() {
        val root = micView ?: return
        if (RecorderHub.recording) {
            ensureMicButtons(root)
            paintMicBg(root, true, micRecordWidth(), micBtnSize())
            micPauseBtn?.text = if (RecorderHub.isPaused()) "\u25B6" else "\u23F8"
            val target = if (root.alpha > 0.8f) 0.6f else 1f
            root.animate().alpha(target).setDuration(420).start()
        } else {
            clearMicButtons(root)
            paintMicBg(root, false, micIdleSize(), micIdleSize())
            micFace?.text = "\uD83C\uDF99"
            micFace?.textSize = 16f
            root.animate().alpha(0.6f).setDuration(150).start()
        }
    }

    private fun toggleMicRecording() {
        if (RecorderHub.recording) stopMicRecording(openRecorder = false) else startMicRecording()
    }

    private fun startMicRecording() {
        val granted = ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ToastCompat.show(this, "دفتري محتاج إذن المايك — بيفتح المسجل عشان تسمح", true)
            openTab(MainActivity.TAB_RECORDER)
            return
        }
        hideRecChip()
        val file = RecorderHub.start(this)
        if (file == null) {
            ToastCompat.show(this, "مقدرتش أبدأ التسجيل", true)
            return
        }
        ToastCompat.show(this, "بدأ التسجيل — دوس تاني عشان توقّف")
        paintMic()
        micHandler.removeCallbacks(micTick)
        micHandler.post(micTick)
    }

    /** يوقّف التسجيل ويحفظه في المسجل باسم فيه التاريخ والوقت. */
    private fun stopMicRecording(openRecorder: Boolean) {
        micHandler.removeCallbacks(micTick)
        val file = RecorderHub.stop(this)
        paintMic()
        if (file == null) {
            ToastCompat.show(this, "التسجيل كان قصير جدًا ومتحفظش", true)
        } else {
            val name = micRecordingName()
            try {
                Recordings.rename(this, file, name)
            } catch (e: Exception) {
            }
            ToastCompat.show(this, "اتحفظ في المسجل: " + name, true)
            if (chipOn) showRecChip(file)
        }
        if (openRecorder) openTab(MainActivity.TAB_RECORDER)
    }

    private fun micRecordingName(): String {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        return "تسجيل " + fmt.format(java.util.Date())
    }

    /** ضغطة مطوّلة: لو بيسجل يوقّف ويحفظ ويفتح المسجل، ولو مش بيسجل يفتح المسجل. */
    private fun micLongPress() {
        if (RecorderHub.recording) {
            stopMicRecording(openRecorder = true)
        } else if (pressMode == "long_record") {
            startMicRecording()
        } else {
            openFolderPicker()
        }
    }

    /** ٥٫١٧: اختيار فولدر للتسجيل الجاي بس. */
    private fun openFolderPicker() {
        try {
            startActivity(
                Intent(this, RecFolderPickActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                }
            )
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أفتح اختيار الفولدر", true)
        }
    }

    /** ٥٫١٧: شريط صغير بعد التسجيل فيه آخر ٣ فولدرات + «بدون فولدر». */
    private fun hideRecChip() {
        recChipView?.let { v -> runCatching { wm.removeView(v) } }
        recChipView = null
        recChipParams = null
    }

    private fun showRecChip(file: File) {
        if (!chipOn) return
        hideRecChip()
        try {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(4), dp(8), dp(4))
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(0xEE16201C.toInt())
                    setStroke(dp(1), 0x66B9F0D8.toInt())
                }
            }
            fun label(text: String): TextView = TextView(this).apply {
                this.text = text
                setTextColor(Color.WHITE)
                textSize = 12f
                setPadding(dp(6), dp(4), dp(6), dp(4))
            }
            fun chip(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
                this.text = text
                setTextColor(0xFFB9F0D8.toInt())
                textSize = 12f
                setPadding(dp(10), dp(8), dp(10), dp(8))
                isClickable = true
                setOnClickListener { onClick() }
            }
            row.addView(chip("📁 أضف لفولدر") {
                hideRecChip()
                try {
                    startActivity(
                        Intent(this, RecFolderMoveActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                            putExtra(RecFolderMoveActivity.EXTRA_FILE, file.absolutePath)
                        }
                    )
                } catch (e: Exception) {
                    ToastCompat.show(this, "مش قادر أفتح الفولدرات", true)
                }
            })
            for (f in RecFolders.recent(this).take(3)) {
                row.addView(chip(f) {
                    RecFolders.setFolder(this, file, f)
                    ToastCompat.show(this, "اتنقل لفولدر: $f")
                    hideRecChip()
                })
            }
            row.addView(chip("بدون فولدر") {
                RecFolders.setFolder(this, file, "")
                ToastCompat.show(this, "بقى من غير فولدر")
                hideRecChip()
            })
            row.addView(chip("✕") { hideRecChip() })
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(72)
            }
            recChipView = row
            recChipParams = params
            wm.addView(row, params)
        } catch (e: Exception) {
        }
    }

    /** إظهار/إخفاء فقاعة المايك من منيو الفقاعة (نفس مفتاح الإعدادات: mic_bubble). */
    private fun toggleMicBubble() {
        micOn = !micOn
        applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
            .edit().putBoolean("mic_bubble", micOn).apply()
        if (micOn) {
            buildMicBubble()
        } else {
            micHandler.removeCallbacks(micTick)
            micView?.let { runCatching { wm.removeView(it) } }
            micView = null
            micParams = null
        }
        ToastCompat.show(this, if (micOn) "فقاعة المايك اتشغلت" else "فقاعة المايك اتخفت", false)
        // نعيد بناء المنيو عشان العنوان يتغيّر
        menu?.let { runCatching { wm.removeView(it) } }
        menu = null
        menuParams = null
        runCatching { buildMenu() }
    }

    // ------------------------------------------------- الوجهات والاستخدام

    /** عدّاد استخدام لكل وجهة، محفوظ على الجهاز بس. */
    private fun usePrefs() =
        applicationContext.getSharedPreferences("daftari_bubble", Context.MODE_PRIVATE)

    private fun bumpDest(action: String) {
        val sp = usePrefs()
        sp.edit().putInt("use_" + action, sp.getInt("use_" + action, 0) + 1).apply()
    }

    /** الوجهات الأكثر استخدامًا (٤–٦ في أول منيو الفقاعة). */
    private fun topDests(n: Int): List<BubbleDest> {
        val sp = usePrefs()
        return BubbleTools.visible(this)
            .filter { sp.getInt("use_" + it.action, 0) > 0 }
            .sortedByDescending { sp.getInt("use_" + it.action, 0) }
            .take(n)
    }

    /** دوسة على وجهة: تتسجل في العدّاد وتتنفّذ. */
    private fun performFromBubble(action: String) {
        if (action != "mic" && action != "hide") bumpDest(action)
        perform(action)
    }

    private fun perform(action: String) {
        when (action) {
            "quick_note" -> openQuickNote()
            "new_note" -> openTab(MainActivity.TAB_EDITOR, newNote = true)
            "record" -> openTab(MainActivity.TAB_RECORDER, autoRecord = true)
            "recordings" -> openTab(MainActivity.TAB_RECORDER)
            "notes" -> openTab(MainActivity.TAB_EDITOR)
            "scanner" -> openTab(MainActivity.TAB_SCANNER)
            "calc" -> openTab(MainActivity.TAB_TOOLS, sub = "calc")
            "pricelist" -> openTab(MainActivity.TAB_TOOLS, sub = "pricelist")
            "quickcontacts" -> openTab(MainActivity.TAB_TOOLS, sub = "quickcontacts")
            "calcnote_new" -> {
                V535Nav.calcNewSheet = true
                openTab(MainActivity.TAB_TOOLS, sub = "calcnote")
            }
            "imagespdf" -> openTab(MainActivity.TAB_TOOLS, sub = "imagespdf")
            "calcnote" -> openTab(MainActivity.TAB_TOOLS, sub = "calcnote")
            "alarms" -> openTab(MainActivity.TAB_TOOLS, sub = "alarms")
            "prayer" -> openTab(MainActivity.TAB_PRAYER)
            "tasbih" -> openTab(MainActivity.TAB_TASBIH)
            "tools" -> openTab(MainActivity.TAB_TOOLS)
            "backup" -> openTab(MainActivity.TAB_TOOLS, sub = "backup")
            "export" -> openTab(MainActivity.TAB_TOOLS, sub = "exportmulti")
            "bubble_settings" -> openTab(MainActivity.TAB_TOOLS, sub = "bubble")
            "help52" -> openTab(MainActivity.TAB_TOOLS, sub = "help52")
            "searchall" -> openTab(MainActivity.TAB_TOOLS, sub = "searchall")
            "calendar56" -> openTab(MainActivity.TAB_TOOLS, sub = "calendar56")
            "pdfreader" -> openTab(MainActivity.TAB_TOOLS, sub = "pdfreader")
            "tasks" -> openTab(MainActivity.TAB_EDITOR, tasks = true)
            "ocr" -> openToolActivity(ImageOcrActivity::class.java)
            "audiotranscript" -> openAudioText(AudioTextActivity.MODE_FILE)
            "audiolive" -> openAudioText(AudioTextActivity.MODE_LIVE)
            "links" -> openTab(MainActivity.TAB_TOOLS, sub = "links")
            "reader" -> openTab(MainActivity.TAB_TOOLS, sub = "reader")
            "save_clip_link" -> openToolActivity(QuickSaveLinkActivity::class.java)
            "accounts" -> openTab(MainActivity.TAB_TOOLS, sub = "accounts")
            "myfiles" -> openTab(MainActivity.TAB_TOOLS, sub = "myfiles")
            "clip" -> openToolActivity(QuickClipActivity::class.java)
            "clipboard" -> openTab(MainActivity.TAB_TOOLS, sub = "clipboard")
            "mic" -> toggleMicBubble()
            "hide" -> {
                applicationContext
                    .getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
                    .edit().putBoolean("bubble", false).apply()
                stopSelf()
            }
        }
    }

    /** ملاحظة سريعة: نافذة صغيرة فوق التطبيق اللي المستخدم فيه. */
    private fun openQuickNote() {
        try {
            startActivity(
                Intent(this, QuickNoteActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                }
            )
        } catch (e: Exception) {
            // مفيش صلاحية بدء الأنشطة من الخلفية
            openTab(MainActivity.TAB_EDITOR, newNote = true)
        }
    }

    // --------------------------------------------------- منيو ومشغّل الفقاعة

    /** المثبّتة فوق في منيو الفقاعة: المثبّتة بترتيبها، أو الأكثر استخدامًا لو مفيش تثبيت. */
    private fun pinnedDests(): List<BubbleDest> {
        val visible = BubbleTools.visible(this)
        val saved = BubbleTools.pinned(this)
        if (saved.isNotEmpty()) {
            val mapped = saved.mapNotNull { a -> visible.firstOrNull { it.action == a } }
            if (mapped.isNotEmpty()) return mapped.take(15)
        }
        val sp = usePrefs()
        val used = visible
            .filter { sp.getInt("use_" + it.action, 0) > 0 }
            .sortedByDescending { sp.getInt("use_" + it.action, 0) }
            .take(15)
        return if (used.isNotEmpty()) used else visible.take(15)
    }

    private fun rebuildMenu() {
        val wasVisible = menuVisible
        menu?.let { runCatching { wm.removeView(it) } }
        menu = null
        menuParams = null
        menuVisible = false
        runCatching { buildMenu() }
        if (wasVisible) {
            menuVisible = true
            menu?.visibility = View.VISIBLE
            positionMenu()
        }
    }

    private fun buildMenu() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0xF20F1A16.toInt())
                setStroke(dp(1), 0xFF2E4038.toInt())
            }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            visibility = View.GONE
        }

        // ٥٫٢٤: رأس المنيو فيه زرار وضع التثبيت
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(2), dp(4), dp(2))
        }
        header.addView(TextView(this).apply {
            text = if (pinEdit) "📌 ثبّت أدواتك (١٥ كتير)" else "دفتري"
            setTextColor(0xFFE9F2EE.toInt())
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = if (pinEdit) "✓ خلاص" else "📌 تثبيت"
            setTextColor(0xFFB9F0D8.toInt())
            textSize = 13f
            setPadding(dp(8), dp(7), dp(8), dp(7))
            isClickable = true
            setOnClickListener {
                pinEdit = !pinEdit
                rebuildMenu()
            }
        })
        box.addView(header)

        if (pinEdit) {
            // وضع التثبيت: كل الأدوات الظاهرة، دوسة تثبّت/تشيل (حتى ٧)، والمثبّتة فيها ▲▼ للترتيب
            val hint = TextView(this).apply {
                text = "دوس على الأداة تتثبّت أو تتشال من فوق — حتى ١٥ أداة."
                setTextColor(0xFF8FA79C.toInt())
                textSize = 11f
                setPadding(dp(12), dp(2), dp(12), dp(4))
            }
            box.addView(hint)
            val editBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val pinnedNow = BubbleTools.pinned(this)
            val editList = BubbleTools.visible(this).sortedWith(
                compareByDescending<BubbleDest> { pinnedNow.indexOf(it.action) >= 0 }
                    .thenBy { d ->
                        val i = pinnedNow.indexOf(d.action)
                        if (i < 0) Int.MAX_VALUE else i
                    }
            )
            for (d in editList) {
                val isPinned = pinnedNow.contains(d.action)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(4), dp(6), dp(4))
                }
                row.addView(TextView(this).apply {
                    text = (if (isPinned) "📌 " else "📍 ") + d.emoji + "  " + d.label
                    setTextColor(if (isPinned) 0xFFB9F0D8.toInt() else 0xFFE9F2EE.toInt())
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    isClickable = true
                    setOnClickListener {
                        val ok = BubbleTools.setPinned(this@BubbleService, d.action, !isPinned)
                        if (!ok) {
                            ToastCompat.show(this@BubbleService, "أقصى عدد ١٥ أداة مثبّتة", true)
                        }
                        rebuildMenu()
                    }
                })
                if (isPinned) {
                    row.addView(TextView(this).apply {
                        text = "▲"
                        setTextColor(0xFFB9F0D8.toInt())
                        textSize = 12f
                        setPadding(dp(7), dp(5), dp(7), dp(5))
                        isClickable = true
                        setOnClickListener {
                            BubbleTools.movePin(this@BubbleService, d.action, true)
                            rebuildMenu()
                        }
                    })
                    row.addView(TextView(this).apply {
                        text = "▼"
                        setTextColor(0xFFB9F0D8.toInt())
                        textSize = 12f
                        setPadding(dp(7), dp(5), dp(7), dp(5))
                        isClickable = true
                        setOnClickListener {
                            BubbleTools.movePin(this@BubbleService, d.action, false)
                            rebuildMenu()
                        }
                    })
                }
                editBox.addView(row)
            }
            val editScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
            editScroll.addView(editBox)
            box.addView(
                editScroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    if (editList.size > 8) dp(360) else LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        } else {
            // ٥٫٤٢: «كل الأدوات» و«ابحث في الأدوات» — زرارين صغيرين جنب بعض فوق
            fun smallBtn(label: String, color: Int, onClick: () -> Unit): TextView =
                TextView(this).apply {
                    text = label
                    setTextColor(color)
                    textSize = 11f
                    gravity = Gravity.CENTER
                    setPadding(dp(2), dp(3), dp(2), dp(3))
                    includeFontPadding = false
                    background = GradientDrawable().apply {
                        cornerRadius = dp(11).toFloat()
                        setColor(0xFF1B2A24.toInt())
                        setStroke(dp(1), 0xFF33534A.toInt())
                    }
                    isClickable = true
                    setOnClickListener { onClick() }
                }
            fun addPairRow(left: android.view.View, right: android.view.View) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(3), dp(1), dp(3), dp(1))
                }
                for (v in listOf(left, right)) {
                    v.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(1), 0, dp(1), 0)
                    }
                    row.addView(v)
                }
                box.addView(row)
            }

            val search = android.widget.EditText(this).apply {
                hint = "🔍 ابحث في الأدوات…"
                setHintTextColor(0xFF8FA79C.toInt())
                setTextColor(0xFFE9F2EE.toInt())
                textSize = 12.5f
                setSingleLine(true)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                visibility = View.GONE
                setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
            }

            val toolsBtn = smallBtn("▦  كل الأدوات", 0xFFB9F0D8.toInt()) {
                hideMenu()
                showLauncher()
            }
            val searchBtn = smallBtn("🔍  ابحث في الأدوات", 0xFFE9F2EE.toInt()) {
                if (search.visibility == View.VISIBLE) {
                    search.visibility = View.GONE
                    search.setText("")
                } else {
                    search.visibility = View.VISIBLE
                    search.requestFocus()
                    runCatching {
                        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                        imm?.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                    }
                }
            }
            addPairRow(toolsBtn, searchBtn)
            box.addView(search)

            // ٥٫٤٣: نفس عرض الفقاعة (٢٦٠dp) والزيادة في الطول بس — والمساحة الكلية بتتقسم على الأزرار،
            // ولو الأدوات زادت بعدين الأزرار تصغر تدريجياً عشان تستوعب الكل
            // ٥٫٤٧: المثبتة بتظهر فوق بس — مش بتتكرر في شبكة «كل الأدوات»
            val hasPinsNow = BubbleTools.hasPins(this@BubbleService)
            val pinnedNowSet = if (hasPinsNow) pinnedDests().map { it.action }.toSet() else emptySet()
            val allToolsNow = BubbleTools.visible(this@BubbleService)
            val gridToolsCount = maxOf(1, allToolsNow.count { !pinnedNowSet.contains(it.action) })
            val toolRows = ((gridToolsCount + 4) / 5).coerceAtLeast(1)
            val gridAreaH = dp(520)
            val cellH = (gridAreaH / toolRows).coerceIn(dp(30), dp(72))
            val gridH = minOf(gridAreaH, toolRows * cellH)
            val pinCellH = (cellH * 0.8f).toInt().coerceIn(dp(28), dp(54))
            val toolTextSp = when {
                cellH >= dp(56) -> 11f
                cellH >= dp(42) -> 10f
                cellH >= dp(34) -> 9f
                else -> 8f
            }
            val pinTextSp = when {
                cellH >= dp(56) -> 18f
                cellH >= dp(42) -> 15f
                cellH >= dp(34) -> 13f
                else -> 11f
            }

            // أول سطر: المثبّتة (أو الأكثر استخدامًا لو لسه مفيش تثبيت)
            val favs = pinnedDests()
            if (favs.isNotEmpty()) {
                box.addView(TextView(this).apply {
                    text = if (BubbleTools.hasPins(this@BubbleService)) "المثبتة" else "الأكثر استخدامًا"
                    setTextColor(0xFF8FA79C.toInt())
                    textSize = 11f
                    setPadding(dp(12), dp(3), dp(12), dp(1))
                })
                // ٥٫٤١/٥٫٤٢: المثبّتة كلها في صفوف (٥ في السطر) بنفس حجم وشكل أزرار الشبكة، بمسافات ضيقة
                val pinBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                var pi = 0
                while (pi < favs.size) {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(dp(3), 0, dp(3), 0)
                    }
                    for (c in 0 until 5) {
                        val idx = pi + c
                        if (idx < favs.size) {
                            val d = favs[idx]
                            row.addView(TextView(this).apply {
                                text = d.emoji
                                setTextColor(0xFFE9F2EE.toInt())
                                textSize = pinTextSp
                                gravity = Gravity.CENTER
                                includeFontPadding = false
                                background = GradientDrawable().apply {
                                    cornerRadius = dp(8).toFloat()
                                    setColor(0xFF1B2A24.toInt())
                                    setStroke(dp(1), 0xFF33534A.toInt())
                                }
                                layoutParams = LinearLayout.LayoutParams(0, pinCellH, 1f)
                                isClickable = true
                                setOnClickListener {
                                    hideMenu()
                                    performFromBubble(d.action)
                                }
                            })
                        } else {
                            row.addView(android.view.View(this@BubbleService).apply {
                                layoutParams = LinearLayout.LayoutParams(0, pinCellH, 1f)
                            })
                        }
                    }
                    pinBox.addView(row)
                    pi += 5
                }
                box.addView(pinBox)
            }

            // ٥٫٣٥/٥٫٤٢: شبكة أدوات (٥ في السطر) — أزرار متساوية، مسافات ضيقة، أكبر عدد ظاهر
            val gridBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun rebuildGrid(q: String) {
                gridBox.removeAllViews()
                val all = BubbleTools.visible(this@BubbleService)
                val qq = q.trim()
                val list = if (qq.isEmpty()) all.filter { !pinnedNowSet.contains(it.action) } else all.filter {
                    it.label.contains(qq) || it.action.contains(qq, ignoreCase = true)
                }
                if (list.isEmpty()) {
                    gridBox.addView(TextView(this@BubbleService).apply {
                        text = "مفيش أداة بالاسم ده"
                        setTextColor(0xFF8FA79C.toInt())
                        textSize = 12f
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                    })
                    return
                }
                var i = 0
                while (i < list.size) {
                    val row = LinearLayout(this@BubbleService).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(dp(3), 0, dp(3), 0)
                    }
                    var c = 0
                    while (c < 5) {
                        val idx = i + c
                        if (idx < list.size) {
                            val d = list[idx]
                            row.addView(TextView(this@BubbleService).apply {
                                text = d.emoji + "\n" + d.label
                                setTextColor(0xFFE9F2EE.toInt())
                                textSize = toolTextSp
                                gravity = Gravity.CENTER
                                includeFontPadding = false
                                setLineSpacing(0f, 0.95f)
                                background = GradientDrawable().apply {
                                    cornerRadius = dp(8).toFloat()
                                    setColor(0xFF1B2A24.toInt())
                                    setStroke(dp(1), 0xFF33534A.toInt())
                                }
                                layoutParams = LinearLayout.LayoutParams(0, cellH, 1f)
                                isClickable = true
                                setOnClickListener {
                                    hideMenu()
                                    performFromBubble(d.action)
                                }
                            })
                        } else {
                            row.addView(android.view.View(this@BubbleService).apply {
                                layoutParams = LinearLayout.LayoutParams(0, cellH, 1f)
                            })
                        }
                        c++
                    }
                    gridBox.addView(row)
                    i += 5
                }
            }
            rebuildGrid("")
            search.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { rebuildGrid(s?.toString() ?: "") }
            })
            val quickScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
            quickScroll.addView(gridBox)
            // ٥٫٤٣: مساحة عرض الأدوات بقت أطول شوية والأزرار بتتقسم على المساحة الكلية
            box.addView(
                quickScroll,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, gridH)
            )

            // ٥٫٤٢: «إخفاء فقاعة المايك» و«إخفاء الفقاعة» — زرارين صغيرين جنب بعض تحت خالص
            val micLabel = "🔴  " + if (micOn) "إخفاء فقاعة المايك" else "تشغيل فقاعة المايك"
            val micBtn = smallBtn(micLabel, 0xFFE9F2EE.toInt()) {
                hideMenu()
                performFromBubble("mic")
            }
            val hideBtn = smallBtn("✖  إخفاء الفقاعة", 0xFFFF9E9E.toInt()) {
                hideMenu()
                perform("hide")
            }
            addPairRow(micBtn, hideBtn)
        }

        val params = overlayParams(dp(260), WindowManager.LayoutParams.WRAP_CONTENT, dp(8), dp(200))
        menuParams = params
        menu = box
        runCatching { wm.addView(box, params) }
    }

    /** المشغّل السريع: كل الوجهات في شيت واحدة بتتسحب. */
    private fun showLauncher() {
        if (launcher != null) return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xB3000000.toInt())
            setPadding(dp(14), dp(48), dp(14), dp(48))
            isClickable = true
            setOnClickListener { hideLauncher() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(0xF70F1A16.toInt())
                setStroke(dp(1), 0xFF2E4038.toInt())
            }
            setPadding(dp(10), dp(8), dp(10), dp(10))
            isClickable = true
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(2), dp(6), dp(2))
        }
        head.addView(TextView(this).apply {
            text = "كل الأدوات"
            setTextColor(0xFFE9F2EE.toInt())
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        head.addView(TextView(this).apply {
            text = "✕"
            setTextColor(0xFFFF9E9E.toInt())
            textSize = 16f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            setOnClickListener { hideLauncher() }
        })
        card.addView(head)

        val scroller = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (d in BubbleTools.visible(this)) {
            list.addView(TextView(this).apply {
                text = d.emoji + "  " + d.label
                setTextColor(0xFFE9F2EE.toInt())
                textSize = 15f
                setPadding(dp(14), dp(11), dp(14), dp(11))
                isClickable = true
                setOnClickListener {
                    hideLauncher()
                    performFromBubble(d.action)
                }
            })
        }
        scroller.addView(list)
        card.addView(
            scroller,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_VERTICAL }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        launcher = root
        launcherParams = params
        runCatching { wm.addView(root, params) }
    }

    private fun hideLauncher() {
        launcher?.let { runCatching { wm.removeView(it) } }
        launcher = null
        launcherParams = null
    }

    private fun positionMenu() {
        val m = menu ?: return
        val mp = menuParams ?: return
        val bp = bubbleParams ?: return
        val screen = screenSize()
        val width = menuWidthPx(screen.x)
        measure(m, width)
        val height = m.measuredHeight
        val onRight = bp.x + bp.width / 2 > screen.x / 2
        val x = if (onRight) {
            (bp.x - width - dp(8)).coerceAtLeast(dp(4))
        } else {
            (bp.x + bp.width + dp(8)).coerceAtMost((screen.x - width - dp(4)).coerceAtLeast(0))
        }
        val y = (bp.y + bp.height / 2 - height / 2).coerceIn(dp(4), (screen.y - height - dp(8)).coerceAtLeast(0))
        mp.x = x
        mp.y = y
        mp.width = width
        mp.height = if (height > 0) height else WindowManager.LayoutParams.WRAP_CONTENT
        runCatching { wm.updateViewLayout(m, mp) }
    }

    /** ٥٫٤١: عرض منيو الفقاعة — يتوسّع أفقيًا ليكفي ٥ أزرار في الصف بنفس حجم الأزرار (مش تصغير). */
    private fun menuWidthPx(screenWidth: Int): Int =
        minOf(dp(260), (screenWidth - dp(8)).coerceAtLeast(dp(200)))

    private fun measure(view: View, widthPx: Int) {
        runCatching {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
        }
    }

    private fun toggleMenu() {
        val m = menu ?: return
        menuVisible = !menuVisible
        m.visibility = if (menuVisible) View.VISIBLE else View.GONE
        if (menuVisible) positionMenu()
    }

    private fun hideMenu() {
        menuVisible = false
        menu?.visibility = View.GONE
    }

    /** ٥٫٥٨: أداة «ملف صوتي → نص» — وضع ملف أو تسجيل مباشر. */
    private fun openAudioText(mode: String) {
        try {
            startActivity(
                Intent(this, AudioTextActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(AudioTextActivity.EXTRA_MODE, mode)
                }
            )
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أفتح الأداة دي", true)
        }
    }

    private fun openToolActivity(cls: Class<*>) {
        try {
            startActivity(
                Intent(this, cls).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أفتح الأداة دي", true)
        }
    }

    private fun openTab(
        tab: String,
        sub: String? = null,
        newNote: Boolean = false,
        autoRecord: Boolean = false,
        tasks: Boolean = false
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, tab)
            if (sub != null) putExtra(MainActivity.EXTRA_SUBTAB, sub)
            if (newNote) putExtra(MainActivity.EXTRA_NEW_NOTE, true)
            if (autoRecord) putExtra(MainActivity.EXTRA_AUTO_RECORD, true)
            if (tasks) putExtra(MainActivity.EXTRA_TASKS, true)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            // مفيش صلاحية بدء الأنشطة من الخلفية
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
            // لو النظام رفض الخدمة، منقفلش التطبيق
            stopSelf()
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            7001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val close = PendingIntent.getBroadcast(
            this,
            7002,
            Intent(this, BubbleStopReceiver::class.java).setAction(ACTION_STOP_BUBBLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, Notify.CHANNEL_BUBBLE)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("دفتري شغال في الخلفية")
            .setContentText("الفقاعة العائمة ظاهرة فوق التطبيقات")
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إغلاق", close)
            .build()
    }

    companion object {
        const val NOTIF_ID = 4310
        const val ACTION_STOP_BUBBLE = "com.daftari.app.STOP_BUBBLE"
        const val ACTION_RESTART_BUBBLE = "com.daftari.app.RESTART_BUBBLE"

        /** 5.29: هل الخدمة شغّالة دلوقتي؟ */
        @Volatile
        var running: Boolean = false

        private fun sp(ctx: Context) =
            ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

        /** الفقاعة مفعّلة وإذن الظهور فوق التطبيقات ممنوح. */
        fun isWanted(ctx: Context): Boolean =
            sp(ctx).getBoolean("bubble", false) && canDraw(ctx)

        /** 5.29: يشغّل الفقاعة لو مطلوبة ومش شغّالة (من غير ما يزعّج لو شغّالة). */
        fun ensure(ctx: Context) {
            try {
                if (isWanted(ctx) && !running) start(ctx)
            } catch (t: Throwable) {
            }
        }

        /** 5.29: لمس شريط الأدوات (الإشعار) يرجّع الفقاعة لو المفتاح مفتوح. */
        fun onStripTouched(ctx: Context) {
            try {
                val p = sp(ctx)
                if (p.getBoolean("bubble", false) && p.getBoolean("bubble_on_strip", true)) ensure(ctx)
            } catch (t: Throwable) {
            }
        }

        /** 5.29: فتح التطبيق يتأكد إن الفقاعة ظاهرة لو المفتاح مفتوح. */
        fun onAppOpened(ctx: Context) {
            try {
                val p = sp(ctx)
                if (p.getBoolean("bubble", false) && p.getBoolean("bubble_on_app_open", true)) ensure(ctx)
                ClipBubbleService.ensure(ctx)
            } catch (t: Throwable) {
            }
        }

        fun start(ctx: Context) {
            val intent = Intent(ctx, BubbleService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            } catch (e: Exception) {
                // ممنوع تشغيل خدمة من الخلفية دلوقتي — هيترجع في أول لمسة شريط أو فتح للتطبيق
            }
        }

        fun restart(ctx: Context) {
            stop(ctx)
            start(ctx)
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, BubbleService::class.java))
            } catch (e: Exception) {
            }
        }

        fun canDraw(ctx: Context): Boolean = android.provider.Settings.canDrawOverlays(ctx)
    }
}

/** وجهة في فقاعة النظام: منيو الفقاعة والمشغّل السريع بيستخدموا نفس القائمة. */
data class BubbleDest(val emoji: String, val label: String, val action: String)

/** كل وجهات الفقاعة — المشغّل السريع بيعرضها كلها في شيت واحدة. */
internal val allDests: List<BubbleDest> = listOf(
    BubbleDest("📝", "ملاحظة سريعة", "quick_note"),
    BubbleDest("✎", "ملاحظة جديدة", "new_note"),
    BubbleDest("📋", "قايمة الملاحظات", "notes"),
    BubbleDest("🎙", "تسجيل صوتي", "record"),
    BubbleDest("📼", "قائمة التسجيلات", "recordings"),
    BubbleDest("📸", "الماسح", "scanner"),
    BubbleDest("🕌", "مواقيت الصلاة", "prayer"),
    BubbleDest("📿", "المسبحة", "tasbih"),
    BubbleDest("🧮", "الحاسبة", "calc"),
    BubbleDest("🏷", "قائمة أسعار", "pricelist"),
    BubbleDest("📞", "جهات اتصال سريعة", "quickcontacts"),
    BubbleDest("⏰", "المنبهات", "alarms"),
    BubbleDest("▦", "كل الأدوات", "tools"),
    BubbleDest("🗂", "نسخة كاملة", "backup"),
    BubbleDest("📤", "تصدير كذا ملاحظة", "export"),
    BubbleDest("🫧", "إعدادات الفقاعة", "bubble_settings"),
    BubbleDest("📘", "دليل ٥٫٢", "help52"),
    BubbleDest("🔍", "بحث في كل حاجة", "searchall"),
    BubbleDest("🗓", "تقويم الشهر", "calendar56"),
    BubbleDest("📕", "قارئ PDF", "pdfreader"),
    BubbleDest("☑", "المهام", "tasks"),
    BubbleDest("🔤", "OCR من الصور", "ocr"),
    BubbleDest("🎧", "استخراج نص ملف صوتي", "audiotranscript"),
    BubbleDest("🎤", "تحويل مباشر (كلام → نص)", "audiolive"),
    BubbleDest("🔗", "روابطي", "links"),
    BubbleDest("📖", "وضع القراءة", "reader"),
    BubbleDest("📋", "احفظ من الحافظة", "save_clip_link"),
    BubbleDest("🧾", "الحسابات", "accounts"),
    BubbleDest("📁", "ملفاتي", "myfiles"),
    BubbleDest("✂️", "قصاصة سريعة", "clip"),
    BubbleDest("🧾", "حاسبة الملاحظات", "calcnote"),
    BubbleDest("🧾", "حاسبة: ورقة جديدة", "calcnote_new"),
    BubbleDest("📄", "PDF من صور", "imagespdf"),
    BubbleDest("📋", "حافظة النصوص", "clipboard")
)

/** ضغطة «إغلاق» في إشعار الفقاعة. */
class BubbleStopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
            .edit().putBoolean("bubble", false).apply()
        BubbleService.stop(context)
    }
}

/** 5.29: إعادة تشغيل الفقاعة بعد ما النظام يشيل التطبيق من قايمة الأخيرة. */
class BubbleRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val sp = context.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
            if (sp.getBoolean("bubble", false) && sp.getBoolean("bubble_alive", true)) {
                BubbleService.start(context)
            }
        } catch (t: Throwable) {
        }
    }
}
