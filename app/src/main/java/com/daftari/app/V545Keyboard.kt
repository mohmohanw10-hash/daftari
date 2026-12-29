package com.daftari.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * ٥٫٤٥: «كيبورد دفتري» — كيبورد خفيف جوه التطبيق (InputMethodService).
 * بيشتغل بس وهو ظاهر على الشاشة، وهدفه الأساسي إنه يقرا الحافظة في أي تطبيق
 * (أندرويد بيسمح بقراءة الحافظة باستمرار للكيبورد الافتراضي بس) ويسجّل أي نص
 * بتنسخه تلقائي في «حافظة النصوص». وفيه: عربي (زي كيبورد سامسونج) + إنجليزي +
 * فرنسي بزر 🌐، صف أرقام ثابت، لوحة رموز كاملة، شريط أدوات (☰ / تحديد الكل /
 * نسخ / لصق / 📋 / 🎤 / ✖ مسح الكل)، وكتابة بالصوت (خدمة الصوت في الموبايل،
 * ولموديل Vosk المحلي لو الموديل الأوفلاين محمّل).
 */
object KbPrefs {

    private fun sp(ctx: Context) = ctx.applicationContext
        .getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    /** لغة الكيبورد: ar / en / fr (افتراضي: العربية). */
    fun lang(ctx: Context): String {
        val v = sp(ctx).getString("kb_lang", "ar") ?: "ar"
        return if (v == "ar" || v == "en" || v == "fr") v else "ar"
    }

    fun setLang(ctx: Context, v: String) {
        val m = if (v == "ar" || v == "en" || v == "fr") v else "ar"
        sp(ctx).edit().putString("kb_lang", m).apply()
    }

    /** حجم الكيبورد: small / med / large (افتراضي: متوسط = ~تلتين كيبورد سامسونج). */
    fun height(ctx: Context): String {
        val v = sp(ctx).getString("kb_size", "med") ?: "med"
        return if (v == "small" || v == "med" || v == "large") v else "med"
    }

    fun setHeight(ctx: Context, v: String) {
        val m = if (v == "small" || v == "med" || v == "large") v else "med"
        sp(ctx).edit().putString("kb_size", m).apply()
    }

    fun sizeScale(ctx: Context): Float = when (height(ctx)) {
        "small" -> 0.85f
        "large" -> 1.15f
        else -> 1.0f
    }

    /** هل الكيبورد مفعّل في إعدادات النظام؟ */
    fun enabled(ctx: Context): Boolean {
        val en = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS)
        }.getOrNull() ?: return false
        return en.split(":").any { it.contains(ctx.packageName) && it.contains("DaftariKeyboardService") }
    }

    /** هل كيبورد دفتري هو الكيبورد الحالي (الافتراضي)؟ */
    fun isCurrent(ctx: Context): Boolean {
        val cur = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull() ?: return false
        return cur.contains(ctx.packageName) && cur.contains("DaftariKeyboardService")
    }

    fun openImeSettings(ctx: Context) {
        runCatching {
            val i = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.applicationContext.startActivity(i)
        }
    }

    private fun findActivity(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    fun showPicker(ctx: Context) {
        val act = findActivity(ctx)
        if (act != null) {
            val ok = runCatching {
                val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }.isSuccess
            if (ok) return
        }
        openImeSettings(ctx)
    }
}

/**
 * ٥٫٤٥: موديلات Vosk الصغيرة للكتابة بالصوت أوفلاين (اختيارية — تنزيل مرة واحدة من الإعدادات).
 * العربي «vosk-model-small-ar-0.3» (~٩٩٫٥ ميجا)، والإنجليزي والفرنسي ~٤٠ ميجا لكل واحد.
 * التنزيل بيستخدم شاشة التقدّم المشتركة (ModelDownloads) وبيتفك في files/vosk/models.
 */
object KbModel {

    data class Info(val code: String, val title: String, val dirName: String, val mb: Double)

    val ALL: List<Info> = listOf(
        Info("ar", "العربية", "vosk-model-small-ar-0.3", 99.5),
        Info("en", "English", "vosk-model-small-en-us-0.15", 40.0),
        Info("fr", "Français", "vosk-model-small-fr-0.22", 41.0)
    )

    fun info(code: String): Info = ALL.firstOrNull { it.code == code } ?: ALL[0]

    fun modelsRoot(ctx: Context): File = File(ctx.applicationContext.filesDir, "vosk/models").apply { mkdirs() }

    private fun usable(d: File): Boolean = File(d, "am").isDirectory || File(d, "conf").isDirectory

    /**
     * مجلد الموديل للكود المطلوب. للعربي: لو الموديل الصغير مش موجود بس فيه أي موديل
     * عربي تاني محمّل (زي موديل تفريغ التسجيل الكبير) بنستخدمه عشان الصوت العربي الأوفلاين يشتغل برضه.
     */
    fun dir(ctx: Context, code: String): File {
        val root = modelsRoot(ctx)
        val expected = File(root, info(code).dirName)
        if (usable(expected)) return expected
        if (code == "ar") {
            val alt = runCatching {
                root.listFiles()?.firstOrNull { it.isDirectory && usable(it) }
            }.getOrNull()
            if (alt != null) return alt
        }
        return expected
    }

    fun isReady(ctx: Context, code: String): Boolean = usable(dir(ctx, code))

    fun zipUrl(code: String): String =
        "https://alphacephei.com/vosk/models/" + info(code).dirName + ".zip"

    fun delete(ctx: Context, code: String) {
        runCatching { dir(ctx, code).deleteRecursively() }
    }

    /** يبدأ التحميل بالشاشة المشتركة (الميجا / المجموع) مع زرار «جرّب تاني» لو فشل. */
    fun startDownload(ctx: Context, code: String) {
        val app = ctx.applicationContext
        val inf = info(code)
        if (isReady(app, code)) {
            ToastCompat.show(app, "موديل ${inf.title} محمّل ✓")
            return
        }
        ModelDownloads.begin("موديل ${inf.title} للكتابة بالصوت — حوالي ${inf.mb} ميجا") {
            ModelDownloads.runInBackground { download(app, code) }
        }
        ModelDownloads.runInBackground { download(app, code) }
    }

    suspend fun download(ctx: Context, code: String): Boolean = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val inf = info(code)
        if (isReady(app, code)) {
            ModelDownloads.finish()
            return@withContext true
        }
        val voskDir = File(app.filesDir, "vosk").apply { mkdirs() }
        val zip = File(voskDir, "kb-${code}.zip")
        val part = File(voskDir, "kb-${code}.zip.part")
        runCatching { part.delete() }
        var total = 0L
        val downloaded = try {
            val conn = URL(zipUrl(code)).openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 180000
            conn.instanceFollowRedirects = true
            total = conn.contentLengthLong.coerceAtLeast(0L)
            ModelDownloads.setTotal(total)
            var done = 0L
            val buf = ByteArray(128 * 1024)
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        ModelDownloads.progress(done)
                    }
                }
            }
            val size = part.length()
            size > 5_000_000L && (total <= 0L || size == total)
        } catch (e: Exception) {
            false
        }
        if (!downloaded) {
            runCatching { part.delete() }
            ModelDownloads.fail("مفيش نت أو التحميل فشل. وصّل بالنت وجرّب تاني.")
            return@withContext false
        }
        if (zip.exists()) zip.delete()
        if (!part.renameTo(zip)) {
            runCatching { part.delete() }
            ModelDownloads.fail("مش قادر أحفظ الموديل على الجهاز — في مساحة كفاية؟")
            return@withContext false
        }
        ModelDownloads.progress(total)
        val unzipped = unzip(zip, modelsRoot(app))
        runCatching { zip.delete() }
        if (!unzipped || !isReady(app, code)) {
            runCatching { dir(app, code).deleteRecursively() }
            ModelDownloads.fail("الملف اتحمّل بس فك الضغط فشل — جرّب تاني.")
            return@withContext false
        }
        ModelDownloads.finish()
        true
    }

    private fun unzip(zip: File, targetRoot: File): Boolean {
        try {
            targetRoot.mkdirs()
            ZipInputStream(FileInputStream(zip)).use { zis ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name
                    if (name.contains("__MACOSX")) {
                        zis.closeEntry()
                        continue
                    }
                    val out = File(targetRoot, name)
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { fos ->
                            while (true) {
                                val n = zis.read(buf)
                                if (n <= 0) break
                                fos.write(buf, 0, n)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
            return true
        } catch (e: Exception) {
            return false
        }
    }
}

/** ٥٫٤٥: خدمة كيبورد دفتري. */
class DaftariKeyboardService : InputMethodService() {

    // ------------------------------------------------ الحالة
    private var lang = "ar"
    private var page = "letters" // letters | symbols | menu
    private var shift = false
    private var enterLabel = "⏎"

    private var toolbarRow: LinearLayout? = null
    private var keysArea: LinearLayout? = null
    private var voiceButton: TextView? = null

    private val handler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    // ------------------------------------------------ الحافظة
    private var cm: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureClipboard() }

    // ------------------------------------------------ الصوت
    private var voiceActive = false
    @Volatile private var voiceStop = false
    @Volatile private var voiceRecord: AudioRecord? = null
    private var voiceThread: Thread? = null
    private var speech: SpeechRecognizer? = null
    private var voiceLastPartial = ""

    // ------------------------------------------------ الألوان
    private val night: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    private val bgColor get() = if (night) 0xFF17181C.toInt() else 0xFFE9EBEF.toInt()
    private val keyColor get() = if (night) 0xFF2B2D33.toInt() else 0xFFFFFFFF.toInt()
    private val specialColor get() = if (night) 0xFF3A3D45.toInt() else 0xFFD6DAE0.toInt()
    private val textColor get() = if (night) 0xFFEDEDED.toInt() else 0xFF1B1B1F.toInt()

    private fun px(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    // ------------------------------------------------ الحياة
    override fun onCreate() {
        super.onCreate()
        lang = KbPrefs.lang(this)
        runCatching {
            cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.addPrimaryClipChangedListener(clipListener)
        }
    }

    override fun onDestroy() {
        stopVoiceInternal()
        runCatching { cm?.removePrimaryClipChangedListener(clipListener) }
        cm = null
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    private inner class FixedColumn(ctx: Context, private val h: Int) : LinearLayout(ctx) {
        init {
            orientation = VERTICAL
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            )
            setMeasuredDimension(w, h)
        }
    }

    override fun onCreateInputView(): View {
        lang = KbPrefs.lang(this)
        page = "letters"
        shift = false
        val scale = KbPrefs.sizeScale(this)
        val col = FixedColumn(this, px(236f * scale))
        col.setBackgroundColor(bgColor)
        col.setPadding(px(1.5f), px(2.5f), px(1.5f), px(2.5f))

        toolbarRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        col.addView(toolbarRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(31f * scale)))

        keysArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        col.addView(keysArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildToolbar()
        renderKeys()
        return col
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        page = "letters"
        shift = false
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        enterLabel = when (action) {
            EditorInfo.IME_ACTION_SEARCH -> "بحث"
            EditorInfo.IME_ACTION_SEND -> "إرسال"
            EditorInfo.IME_ACTION_GO -> "تم"
            EditorInfo.IME_ACTION_DONE -> "تم"
            EditorInfo.IME_ACTION_NEXT -> "التالي"
            else -> "⏎"
        }
        lang = KbPrefs.lang(this)
        buildToolbar()
        renderKeys()
        captureClipboard()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopVoiceInternal()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        stopVoiceInternal()
        super.onFinishInput()
    }

    // ------------------------------------------------ شريط الأدوات
    private fun buildToolbar() {
        val row = toolbarRow ?: return
        row.removeAllViews()
        val scale = KbPrefs.sizeScale(this)
        val h = px(28f * scale)
        val baseSp = 12f * scale

        fun add(label: String, weight: Float, special: Boolean, action: () -> Unit): TextView {
            val tv = makeKeyView(label, special, baseSp)
            tv.setOnClickListener { action() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
            val m = px(1.2f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
            return tv
        }

        add("☰", 0.9f, true) {
            page = if (page == "menu") "letters" else "menu"
            renderKeys()
        }
        add("تحديد الكل", 1.9f, false) { selectAll() }
        add("نسخ", 1.05f, false) { copySelection() }
        add("لصق", 1.05f, false) { pasteFromClipboard() }
        add("📋", 0.9f, true) { openClipboardScreen() }
        voiceButton = add(if (voiceActive) "⏹" else "🎤", 0.9f, true) { toggleVoice() }
        add("✖ مسح الكل", 1.9f, true) { clearAll() }
    }

    private fun updateVoiceButton() {
        voiceButton?.text = if (voiceActive) "⏹" else "🎤"
    }

    // ------------------------------------------------ المفاتيح
    private data class KeySpec(
        val label: String,
        val output: String = label,
        val weight: Float = 1f,
        val special: Boolean = false,
        val action: (() -> Unit)? = null,
        val repeatAction: (() -> Unit)? = null
    )

    private fun makeKeyView(label: String, special: Boolean, baseSp: Float): TextView {
        val factor = when {
            label.length > 12 -> 0.55f
            label.length > 6 -> 0.72f
            label.length > 3 -> 0.86f
            else -> 1f
        }
        val tv = TextView(this)
        tv.text = label
        tv.gravity = Gravity.CENTER
        tv.setTextColor(textColor)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp * factor)
        tv.isSingleLine = true
        tv.maxLines = 1
        tv.includeFontPadding = false
        tv.setPadding(px(1f), 0, px(1f), 0)
        val bg = GradientDrawable().apply {
            cornerRadius = px(6f).toFloat()
            setColor(if (special) specialColor else keyColor)
        }
        tv.background = RippleDrawable(ColorStateList.valueOf(0x332F6FED), bg, null)
        tv.isClickable = true
        tv.isFocusable = false
        return tv
    }

    private fun attachRepeat(tv: TextView, onTap: (() -> Unit)?, onRepeat: () -> Unit) {
        tv.setOnClickListener { onTap?.invoke() }
        tv.setOnLongClickListener {
            val r = object : Runnable {
                override fun run() {
                    onRepeat()
                    handler.postDelayed(this, 55L)
                }
            }
            handler.postDelayed(r, 320L)
            repeatRunnable = r
            true
        }
        tv.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_CANCEL) {
                repeatRunnable?.let { handler.removeCallbacks(it) }
                repeatRunnable = null
            }
            false
        }
    }

    private fun buildRow(area: LinearLayout, specs: List<KeySpec>, rowWeight: Float, baseSp: Float) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        for (spec in specs) {
            val tv = makeKeyView(spec.label, spec.special, baseSp)
            if (spec.repeatAction != null) {
                attachRepeat(tv, spec.action) { spec.repeatAction.invoke() }
            } else {
                tv.setOnClickListener { spec.action?.invoke() ?: commitKey(spec.output) }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, spec.weight)
            val m = px(1.4f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
        }
        area.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, rowWeight))
    }

    private fun numberKeys(): List<String> =
        if (lang == "ar") listOf("١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "٠")
        else listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private fun renderKeys() {
        val area = keysArea ?: return
        area.removeAllViews()
        val scale = KbPrefs.sizeScale(this)
        val letterSp = (16f + (if (lang == "ar") 1.5f else 0f)) * scale
        val specialSp = 12.5f * scale

        when (page) {
            "menu" -> renderMenu(area, scale)
            "symbols" -> {
                buildRow(area, numberKeys().map { KeySpec(it, weight = 1f) }, 0.82f, letterSp)
                for (r in SYMBOL_ROWS) {
                    buildRow(area, r.map { KeySpec(it, weight = 1f) }, 1f, letterSp)
                }
                buildRow(area, symbolsBottomRow(), 1.12f, specialSp)
            }
            else -> {
                buildRow(area, numberKeys().map { KeySpec(it, weight = 1f) }, 0.82f, letterSp)
                val rows = letterRows()
                for ((idx, r) in rows.withIndex()) {
                    if (idx == 2) {
                        val specs = ArrayList<KeySpec>()
                        specs.add(KeySpec(if (shift) "⇧" else "⇧", weight = 1.35f, special = true, action = { toggleShift() }))
                        for (c in r) {
                            val out = displayChar(c)
                            specs.add(KeySpec(out, weight = 1f))
                        }
                        specs.add(
                            KeySpec(
                                "⌫",
                                weight = 1.55f,
                                special = true,
                                action = { backspace() },
                                repeatAction = { backspace() }
                            )
                        )
                        buildRow(area, specs, 1f, letterSp)
                    } else {
                        buildRow(area, r.map { c -> val out = displayChar(c); KeySpec(out, weight = 1f) }, 1f, letterSp)
                    }
                }
                buildRow(area, lettersBottomRow(), 1.12f, specialSp)
            }
        }
    }

    private fun displayChar(c: String): String {
        if (lang == "ar") return c
        return if (shift) c.uppercase() else c.lowercase()
    }

    private fun letterRows(): List<List<String>> {
        val (r1, r2, r3) = when (lang) {
            "en" -> Triple(
                "qwertyuiop".map { it.toString() },
                "asdfghjkl".map { it.toString() },
                "zxcvbnm".map { it.toString() }
            )
            "fr" -> Triple(
                "azertyuiop".map { it.toString() },
                "qsdfghjklm".map { it.toString() },
                "wxcvbn'".map { it.toString() }
            )
            else -> Triple(
                if (shift) listOf("َ", "ُ", "ِ", "ً", "ٌ", "ٍ", "ّ", "ْ", "ـ")
                else listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
                listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
                listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
            )
        }
        return listOf(r1, r2, r3)
    }

    private fun lettersBottomRow(): List<KeySpec> {
        val q = if (lang == "ar") "؟١٢٣" else "123"
        val comma = if (lang == "ar") "،" else ","
        return listOf(
            KeySpec(q, weight = 1.3f, special = true, action = { page = "symbols"; renderKeys() }),
            KeySpec("🌐", weight = 1f, special = true, action = { cycleLang() }),
            KeySpec(comma, weight = 1f),
            KeySpec("مسافة", output = " ", weight = 3.3f),
            KeySpec(".", weight = 1f),
            KeySpec(enterLabel, weight = 1.35f, special = true, action = { doEnter() })
        )
    }

    private fun symbolsBottomRow(): List<KeySpec> {
        val back = if (lang == "ar") "؟١٢٣" else "ABC"
        return listOf(
            KeySpec(back, weight = 1.3f, special = true, action = { page = "letters"; renderKeys() }),
            KeySpec("🌐", weight = 1f, special = true, action = { cycleLang() }),
            KeySpec("مسافة", output = " ", weight = 3.3f),
            KeySpec(
                "⌫",
                weight = 1.35f,
                special = true,
                action = { backspace() },
                repeatAction = { backspace() }
            ),
            KeySpec(enterLabel, weight = 1.35f, special = true, action = { doEnter() })
        )
    }

    private fun renderMenu(area: LinearLayout, scale: Float) {
        val sp = 14f * scale
        buildRow(
            area,
            listOf(
                KeySpec("⚙ إعدادات كيبورد دفتري", weight = 1f, special = true, action = { openDaftariSettings() }),
                KeySpec("📋 حافظة النصوص", weight = 1f, special = true, action = { openClipboardScreen() })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("⌨ الرموز", weight = 1f, special = true, action = { page = "symbols"; renderKeys() }),
                KeySpec("🌐 اختيار كيبورد", weight = 1f, special = true, action = { openPicker() })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("🎤 كتابة بالصوت", weight = 1f, special = true, action = { toggleVoice() }),
                KeySpec("✖ مسح الكل", weight = 1f, special = true, action = { clearAll() })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("تحديد الكل", weight = 1f, special = true, action = { selectAll() }),
                KeySpec("لصق", weight = 1f, special = true, action = { pasteFromClipboard() })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("↩ رجوع للحروف", weight = 1f, special = true, action = { page = "letters"; renderKeys() })
            ),
            0.9f, sp
        )
    }

    // ------------------------------------------------ الكتابة
    private fun commitKey(text: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        if (shift && lang != "ar") {
            shift = false
            renderKeys()
        }
    }

    private fun toggleShift() {
        shift = !shift
        renderKeys()
    }

    private fun backspace() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        if (et != null && et.selectionEnd > et.selectionStart) ic.commitText("", 1)
        else ic.deleteSurroundingText(1, 0)
    }

    private fun doEnter() {
        val ic = currentInputConnection ?: return
        val action = (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun cycleLang() {
        lang = when (lang) {
            "ar" -> "en"
            "en" -> "fr"
            else -> "ar"
        }
        KbPrefs.setLang(this, lang)
        shift = false
        renderKeys()
        ToastCompat.show(
            this,
            when (lang) {
                "ar" -> "العربية"
                "en" -> "English"
                else -> "Français"
            }
        )
    }

    // ------------------------------------------------ أدوات شريط الأدوات
    private fun selectAll() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        val t = et?.text
        if (et != null && t != null) {
            runCatching { ic.setSelection(0, t.length) }
        } else {
            runCatching { ic.performContextMenuAction(android.R.id.selectAll) }
        }
    }

    private fun copySelection() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        val t = et?.text
        if (et != null && t != null && et.selectionEnd > et.selectionStart) {
            val sel = runCatching { t.subSequence(et.selectionStart, et.selectionEnd).toString() }.getOrNull()
            if (!sel.isNullOrEmpty()) {
                runCatching {
                    val mgr = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    mgr.setPrimaryClip(ClipData.newPlainText("كيبورد دفتري", sel))
                    ToastCompat.show(this, "اتنسخ ✓")
                }
                return
            }
        }
        val ok = runCatching { ic.performContextMenuAction(android.R.id.copy) }.getOrDefault(false)
        ToastCompat.show(this, if (ok) "اتنسخ ✓" else "حدد نص الأول")
    }

    private fun pasteFromClipboard() {
        val ic = currentInputConnection ?: return
        val text = ClipStore.readClipboard(this)
        if (text.isNullOrEmpty()) {
            ToastCompat.show(this, "الحافظة فاضية")
            return
        }
        ic.commitText(text, 1)
    }

    private fun clearAll() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        val t = et?.text
        if (et != null && t != null) {
            if (et.selectionEnd > et.selectionStart) {
                ic.commitText("", 1)
            } else {
                runCatching { ic.setSelection(0, t.length) }
                ic.commitText("", 1)
            }
        } else {
            runCatching { ic.performContextMenuAction(android.R.id.selectAll) }
            ic.commitText("", 1)
        }
    }

    private fun openClipboardScreen() {
        runCatching {
            val i = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
            }
            startActivity(i)
        }
    }

    private fun openDaftariSettings() {
        runCatching {
            val i = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_OPEN_SETTINGS, true)
            }
            startActivity(i)
        }
    }

    private fun openPicker() {
        runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
    }

    // ------------------------------------------------ مزامنة الحافظة
    private fun captureClipboard() {
        val mgr = cm ?: return
        val text = runCatching {
            val clip = mgr.primaryClip ?: return
            if (clip.itemCount <= 0) return
            clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
        }.getOrNull()
        if (text.isNullOrBlank()) return
        val sp = getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        val selfCopy = sp.getString("clip_self_copy", "") ?: ""
        val selfAt = sp.getLong("clip_self_copy_at", 0L)
        val now = System.currentTimeMillis()
        // نسخة من جوه دفتري نفسها (بعلامة clip_self_copy) ما تتسجّلش تاني
        if (text == selfCopy && now - selfAt in 0L..5000L) return
        if (sp.getString("kb_last_clip", "") == text) return
        sp.edit().putString("kb_last_clip", text).apply()
        val app = applicationContext
        Thread {
            runCatching { ClipStore.addChecked(app, text) }
        }.start()
    }

    // ------------------------------------------------ الكتابة بالصوت
    private fun toggleVoice() {
        if (voiceActive) {
            stopVoice()
            return
        }
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ToastCompat.show(this, "اسمح بالمايك من إعدادات دفتري ← كيبورد دفتري", true)
            return
        }
        if (KbModel.isReady(this, lang)) startVosk(lang) else startSystemSpeech(lang)
    }

    private fun stopVoice() {
        stopVoiceInternal()
        updateVoiceButton()
    }

    private fun stopVoiceInternal() {
        speech?.let { sr ->
            runCatching { sr.stopListening() }
            runCatching { sr.destroy() }
        }
        speech = null
        if (voiceThread != null) {
            voiceStop = true
            runCatching { voiceRecord?.stop() }
        }
        if (voiceActive) {
            voiceActive = false
            updateVoiceButton()
        }
    }

    private fun parseVoskField(raw: String?, field: String): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching { JSONObject(raw).optString(field, "").trim() }.getOrDefault("")
    }

    private fun updateVoicePartial(text: String) {
        handler.post {
            if (!voiceActive) return@post
            val ic = currentInputConnection ?: return@post
            val clean = text.trim()
            if (clean.isEmpty() && voiceLastPartial.isEmpty()) return@post
            if (voiceLastPartial.isNotEmpty()) {
                runCatching { ic.deleteSurroundingText(voiceLastPartial.length, 0) }
            }
            if (clean.isNotEmpty()) ic.commitText(clean, 1)
            voiceLastPartial = clean
        }
    }

    private fun commitVoiceFinal(text: String) {
        handler.post {
            val ic = currentInputConnection
            val clean = text.trim()
            if (ic != null) {
                if (voiceLastPartial.isNotEmpty()) {
                    runCatching { ic.deleteSurroundingText(voiceLastPartial.length, 0) }
                }
                if (clean.isNotEmpty()) ic.commitText("$clean ", 1)
            }
            voiceLastPartial = ""
        }
    }

    private fun startVosk(code: String) {
        stopVoiceInternal()
        voiceStop = false
        voiceLastPartial = ""
        voiceActive = true
        updateVoiceButton()
        val app = applicationContext
        val modelDir = KbModel.dir(app, code)
        val t = Thread {
            var model: Model? = null
            var rec: Recognizer? = null
            var ar: AudioRecord? = null
            try {
                model = Model(modelDir.absolutePath)
                rec = Recognizer(model, 16000f)
                val minBuf = AudioRecord.getMinBufferSize(
                    16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val bufSize = if (minBuf > 0) maxOf(minBuf * 2, 8192) else 8192
                ar = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (ar.state != AudioRecord.STATE_INITIALIZED) {
                    handler.post { ToastCompat.show(app, "مش قادر أفتح المايك", true) }
                } else {
                    voiceRecord = ar
                    ar.startRecording()
                    val buf = ByteArray(4096)
                    while (!voiceStop) {
                        val n = ar.read(buf, 0, buf.size)
                        if (n > 0) {
                            val ended = rec.acceptWaveForm(buf, n)
                            val raw = if (ended) rec.result else rec.partialResult
                            val text = parseVoskField(raw, if (ended) "text" else "partial")
                            if (ended) {
                                if (text.isNotEmpty()) commitVoiceFinal(text)
                                else if (voiceLastPartial.isNotEmpty()) updateVoicePartial("")
                            } else if (text.isNotEmpty()) {
                                updateVoicePartial(text)
                            }
                        }
                    }
                    val fin = rec.finalResult
                    commitVoiceFinal(parseVoskField(fin, "text"))
                }
            } catch (e: Throwable) {
                handler.post { ToastCompat.show(app, "الكتابة بالصوت وقفت — جرّب تاني", true) }
            } finally {
                runCatching {
                    ar?.stop()
                    ar?.release()
                }
                runCatching { rec?.close() }
                runCatching { model?.close() }
                voiceRecord = null
                val me = Thread.currentThread()
                handler.post {
                    if (voiceThread === me) {
                        voiceThread = null
                        if (speech == null) {
                            voiceActive = false
                            updateVoiceButton()
                        }
                    }
                }
            }
        }
        voiceThread = t
        t.isDaemon = true
        t.start()
    }

    private fun startSystemSpeech(code: String) {
        stopVoiceInternal()
        val available = runCatching { SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)
        if (!available) {
            ToastCompat.show(this, "خدمة الصوت مش متاحة — نزّل موديل الكتابة بالصوت من الإعدادات", true)
            return
        }
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(this) }.getOrNull()
        if (sr == null) {
            ToastCompat.show(this, "خدمة الصوت مش متاحة على الجهاز", true)
            return
        }
        speech = sr
        voiceLastPartial = ""
        voiceActive = true
        updateVoiceButton()
        val tag = when (code) {
            "ar" -> "ar-EG"
            "fr" -> "fr-FR"
            else -> "en-US"
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                handler.post {
                    if (speech === sr) {
                        speech = null
                        voiceActive = false
                        updateVoiceButton()
                    }
                    runCatching { sr.destroy() }
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ما سمعتش كلام واضح"
                        SpeechRecognizer.ERROR_AUDIO -> "مشكلة في المايك"
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER -> "مفيش نت للكتابة بالصوت — نزّل موديل أوفلاين من الإعدادات"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "اسمح بالمايك من إعدادات دفتري"
                        else -> "الكتابة بالصوت وقفت — جرّب تاني"
                    }
                    ToastCompat.show(this@DaftariKeyboardService, msg, true)
                }
            }

            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = list?.firstOrNull().orEmpty()
                commitVoiceFinal(best)
                handler.post {
                    if (speech === sr) {
                        speech = null
                        voiceActive = false
                        updateVoiceButton()
                    }
                    runCatching { sr.destroy() }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = list?.firstOrNull().orEmpty()
                if (best.isNotEmpty()) updateVoicePartial(best)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // أوفلاين الأول لو متاح على الجهاز، وبيرجع أونلاين لو مفيش أوفلاين
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        val started = runCatching { sr.startListening(intent) }.isSuccess
        if (!started) {
            stopVoiceInternal()
            ToastCompat.show(this, "الكتابة بالصوت مش شغالة على الجهاز ده", true)
        }
    }

    companion object {
        private val SYMBOL_ROWS: List<List<String>> = listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "Δ"),
            listOf("£", "€", "$", "¥", "^", "°", "=", "{", "}", "\\"),
            listOf("%", "©", "№", "[", "]", "<", ">", "§", "∞", "*"),
            listOf("(", ")", "_", "-", "+", ":", ";", "\"", "'", "!")
        )
    }
}
