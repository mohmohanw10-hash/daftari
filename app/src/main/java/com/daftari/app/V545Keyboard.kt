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
import android.media.AudioManager
import android.media.AudioRecord
import android.media.ToneGenerator
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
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
 * ولموديل Vosk المحلي لو الموديل الأوفلاين محمّل)، وشريط اقتراحات (الكلمة
 * التالية + إكمال الكلمة الحالية) بيتعلّم من كتاباته ويشتغل محلي بالكامل.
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

    /** حجم الكيبورد: small / med / large أو مقياس حر 0.75–1.30 من السحب على شريط الأدوات (٥٫٤٩). */
    fun height(ctx: Context): String {
        val raw = sp(ctx).all["kb_size"]
        if (raw is Float) return when {
            raw < 0.93f -> "small"
            raw > 1.07f -> "large"
            else -> "med"
        }
        val str = raw as? String
        return if (str == "small" || str == "large") str else "med"
    }

    fun setHeight(ctx: Context, v: String) {
        val m = if (v == "small" || v == "med" || v == "large") v else "med"
        sp(ctx).edit().putString("kb_size", m).apply()
    }

    /** ٥٫٤٩: حجم حر (سحب لفوق يكبّر / لتحت يصغّر) محفوظ في نفس kb_size. */
    fun sizeScale(ctx: Context): Float {
        val raw = sp(ctx).all["kb_size"]
        if (raw is Float) return raw.coerceIn(0.75f, 1.3f)
        return when (height(ctx)) {
            "small" -> 0.85f
            "large" -> 1.15f
            else -> 1.0f
        }
    }

    fun setSizeScale(ctx: Context, v: Float) {
        sp(ctx).edit().putFloat("kb_size", v.coerceIn(0.75f, 1.3f)).apply()
    }

    fun resetSize(ctx: Context) {
        sp(ctx).edit().putString("kb_size", "med").apply()
    }

    /** شريط الاقتراحات (الكلمة التالية + إكمال الكلمة) — افتراضيًا ظاهر. */
    fun suggestOn(ctx: Context): Boolean = sp(ctx).getBoolean("kb_suggest", true)

    fun setSuggestOn(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_suggest", v).apply()
    }

    /** ٥٫٤٦: الوضع السابق — ٣ صفوف حروف زي ٥٫٤٥ (افتراضي: مقفول يعني ٤ صفوف). */
    fun oldLayout(ctx: Context): Boolean = sp(ctx).getBoolean("kb_old_layout", false)

    fun setOldLayout(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_old_layout", v).apply()
    }

    /** ٥٫٤٦: شريط آخر المنسوخات جوه الكيبورد — افتراضيًا مفعّل. */
    fun clipStrip(ctx: Context): Boolean = sp(ctx).getBoolean("kb_clip_strip", true)

    fun setClipStrip(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_clip_strip", v).apply()
    }

    /** ٥٫٤٨: صوت الأزرار — افتراضيًا مفعّل. */
    fun sound(ctx: Context): Boolean = sp(ctx).getBoolean("kb_sound", true)

    fun setSound(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_sound", v).apply()
    }

    /** ٥٫٥٢: نوع صوت الأزرار — click (نقرة حادة) / tick (طقطقة) / mech (مفتاح ميكانيكي) / soft (خفيف). */
    fun soundStyle(ctx: Context): String {
        val v = sp(ctx).getString("kb_sound_style", "click") ?: "click"
        return when (v) {
            "tick", "mech", "soft" -> v
            else -> "click"
        }
    }

    fun setSoundStyle(ctx: Context, v: String) {
        val n = when (v) {
            "tick", "mech", "soft" -> v
            else -> "click"
        }
        sp(ctx).edit().putString("kb_sound_style", n).apply()
    }

    /** ٥٫٥٢: شكل الكيبورد — capsule (الجديد: أزرار كبسول داكنة) / classic (الستايل القديم). الافتراضي الجديد. */
    fun keyTheme(ctx: Context): String {
        val v = sp(ctx).getString("kb_theme", "capsule") ?: "capsule"
        return if (v == "classic") "classic" else "capsule"
    }

    fun setKeyTheme(ctx: Context, v: String) {
        sp(ctx).edit().putString("kb_theme", if (v == "classic") "classic" else "capsule").apply()
    }

    /** ٥٫٥٢: فقاعة الحرف فوق الزر وقت الضغط — افتراضيًا مفعّلة. */
    fun keyPreview(ctx: Context): Boolean = sp(ctx).getBoolean("kb_key_preview", true)

    fun setKeyPreview(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_key_preview", v).apply()
    }

    /** ٥٫٥٣: خانة الكتابة الوسطى تكبر فوق التلات أزرار وقت الكتابة — افتراضيًا مفعّل. */
    fun echoExpand(ctx: Context): Boolean = sp(ctx).getBoolean("kb_echo_expand", true)

    fun setEchoExpand(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_echo_expand", v).apply()
    }

    /** ٥٫٥٣: مسافات أوسع بين الأزرار في شكل الكبسول (الزر يرسم أصغر ومساحة اللمس زي ما هي) — افتراضيًا مفعّل. */
    fun wideGaps(ctx: Context): Boolean = sp(ctx).getBoolean("kb_wide_gaps", true)

    fun setWideGaps(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_wide_gaps", v).apply()
    }

    /**
     * ٥٫٥٠: سلوك زر المسح ⌫:
     * auto (الافتراضي) = حرف حرف في الكتابة العادية، وكلمة كلمة وقت الكتابة بالصوت بس
     * word = كلمة كلمة دايماً / char = حرف حرف دايماً
     */
    fun backMode(ctx: Context): String {
        val v = sp(ctx).getString("kb_back_mode", "auto") ?: "auto"
        return when (v) {
            "word" -> "word"
            "char" -> "char"
            else -> "auto"
        }
    }

    fun setBackMode(ctx: Context, v: String) {
        val n = when (v) {
            "word" -> "word"
            "char" -> "char"
            else -> "auto"
        }
        sp(ctx).edit().putString("kb_back_mode", n).apply()
    }

    /** ٥٫٤٦: اهتزاز الأزرار — افتراضيًا مقفول. */
    fun haptic(ctx: Context): Boolean = sp(ctx).getBoolean("kb_haptic", false)

    fun setHaptic(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_haptic", v).apply()
    }

    /** ٥٫٤٦٫١: الوضع المستمر للكتابة بالصوت — المايك يفضل شغال لحد ما تدوس 🎤 تاني (افتراضيًا مفعّل). */
    fun continuous(ctx: Context): Boolean = sp(ctx).getBoolean("kb_voice_cont", true)

    fun setContinuous(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_voice_cont", v).apply()
    }

    /** ٥٫٤٦٫١: مهلة السكوت قبل تثبيت الجملة — ٥ / ١٠ / ١٥ ثانية (افتراضيًا ١٠). */
    fun silenceSec(ctx: Context): Int {
        val v = sp(ctx).getInt("kb_voice_silence", 10)
        return if (v == 5 || v == 10 || v == 15) v else 10
    }

    fun setSilenceSec(ctx: Context, v: Int) {
        val m = if (v == 5 || v == 10 || v == 15) v else 10
        sp(ctx).edit().putInt("kb_voice_silence", m).apply()
    }

    /** ٥٫٤٦: تصحيح الإملاء — افتراضيًا مفعّل. */
    fun autoCorrect(ctx: Context): Boolean = sp(ctx).getBoolean("kb_autocorrect", true)

    fun setAutoCorrect(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_autocorrect", v).apply()
    }

    /** ٥٫٤٦: حرف كبير أول الجملة (إنجليزي/فرنسي) — افتراضيًا مفعّل. */
    fun autoCap(ctx: Context): Boolean = sp(ctx).getBoolean("kb_autocap", true)

    fun setAutoCap(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_autocap", v).apply()
    }

    /** ٥٫٤٦: مسافة تلقائية بعد النقطة — افتراضيًا مفعّل. */
    fun autoSpace(ctx: Context): Boolean = sp(ctx).getBoolean("kb_autospace", true)

    fun setAutoSpace(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_autospace", v).apply()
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
 * ٥٫٤٦٫١: طلب إذن المايك للكتابة بالصوت من جوه الكيبورد.
 * خدمة الكيبورد (Service) ما بتقدرش تطلب أذونات وقت التشغيل، فبنفتح شاشة شفافة صغيرة
 * هي اللي تطلب الإذن، ولما المستخدم يوافق نرجّع النتيجة للكيبورد ونكمّل الاستماع على طول.
 */
object KbVoicePerm {
    @Volatile var onResult: ((Boolean) -> Unit)? = null

    fun ask(ctx: Context) {
        val app = ctx.applicationContext
        runCatching {
            val i = Intent(app, KbVoicePermActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            }
            app.startActivity(i)
        }.onFailure {
            val cb = onResult
            onResult = null
            cb?.invoke(false)
        }
    }
}

/** ٥٫٤٦٫١: شاشة شفافة لطلب إذن RECORD_AUDIO وترجّع النتيجة للكيبورد. */
class KbVoicePermActivity : Activity() {

    private var asked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            finishWith(true)
            return
        }
        if (!asked) {
            asked = true
            val ok = runCatching {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5461)
            }.isSuccess
            if (!ok) finishWith(false)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 5461) return
        val granted = grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        finishWith(granted)
    }

    private fun finishWith(granted: Boolean) {
        val cb = KbVoicePerm.onResult
        KbVoicePerm.onResult = null
        runCatching { cb?.invoke(granted) }
        runCatching { finish() }
    }
}

/**
 * ٥٫٤٥: موديلات Vosk الصغيرة للكتابة بالصوت أوفلاين (اختيارية — تنزيل مرة واحدة من الإعدادات).
 * العربي «vosk-model-small-ar-0.3» (~٩٩٫٥ ميجا)، والإنجليزي والفرنسي ~٤٠ ميجا لكل واحد.
 * التنزيل بيستخدم شاشة التقدّم المشتركة (ModelDownloads) وبيتفك في files/vosk/models.
 */
object KbModel {

    data class Info(
        val id: String,
        val code: String,
        val title: String,
        val dirName: String,
        val mb: Double,
        val big: Boolean = false
    )

    /** ٥٫٤٨: الموديلات الصغيرة زي ما هي + موديلات أختيارية أكبر للعربي والإنجليزي (أولوية للأكبر لو محمّل). */
    val ALL: List<Info> = listOf(
        Info("ar", "ar", "العربية — الصغير", "vosk-model-small-ar-0.3", 99.5),
        Info("ar_big", "ar", "العربية — الكبير", "vosk-model-ar-mgb2-0.4", 318.0, true),
        Info("en", "en", "English — الصغير", "vosk-model-small-en-us-0.15", 40.0),
        Info("en_big", "en", "English — الكبير", "vosk-model-en-us-0.22-lgraph", 128.0, true),
        Info("fr", "fr", "Français — الصغير", "vosk-model-small-fr-0.22", 41.0)
    )

    fun byId(id: String): Info = ALL.firstOrNull { it.id == id } ?: ALL[0]

    fun info(code: String): Info =
        ALL.firstOrNull { it.id == code } ?: ALL.firstOrNull { it.code == code } ?: ALL[0]

    fun modelsRoot(ctx: Context): File = File(ctx.applicationContext.filesDir, "vosk/models").apply { mkdirs() }

    private fun usable(d: File): Boolean = File(d, "am").isDirectory || File(d, "conf").isDirectory

    private fun dirOf(ctx: Context, inf: Info): File = File(modelsRoot(ctx), inf.dirName)

    /** مجلد موديل معيّن بالـ id (للتنزيل والحذف). */
    fun specificDir(ctx: Context, id: String): File = dirOf(ctx, byId(id))

    fun isReady(ctx: Context, id: String): Boolean = usable(specificDir(ctx, id))

    /**
     * ٥٫٤٨: مجلد الموديل الأوفلاين للغة: الأولوية للموديل الكبير لو محمّل،
     * وبعده الصغير، وللعربي أي موديل عربي تاني محمّل (زي موديل التفريغ).
     */
    fun dir(ctx: Context, lang: String): File {
        val root = modelsRoot(ctx)
        val big = ALL.firstOrNull { it.code == lang && it.big }
        if (big != null && usable(File(root, big.dirName))) return File(root, big.dirName)
        val small = ALL.firstOrNull { it.code == lang && !it.big }
        if (small != null && usable(File(root, small.dirName))) return File(root, small.dirName)
        if (lang == "ar") {
            val alt = runCatching {
                root.listFiles()?.filter { it.isDirectory && usable(it) }
                    ?.firstOrNull { it.name.contains("ar") }
            }.getOrNull()
            if (alt != null) return alt
        }
        return File(root, (small ?: big ?: ALL[0]).dirName)
    }

    /** هل فيه أي موديل أوفلاين جاهز للغة دي؟ */
    fun readyLang(ctx: Context, lang: String): Boolean = usable(dir(ctx, lang))

    /** نوع الموديل الشغال للغة: big / small / alt / "" (مفيش). */
    fun activeKind(ctx: Context, lang: String): String {
        val d = dir(ctx, lang)
        if (!usable(d)) return ""
        if (ALL.any { it.code == lang && it.big && it.dirName == d.name }) return "big"
        if (ALL.any { it.code == lang && !it.big && it.dirName == d.name }) return "small"
        return "alt"
    }

    fun zipUrl(id: String): String =
        "https://alphacephei.com/vosk/models/" + byId(id).dirName + ".zip"

    fun delete(ctx: Context, id: String) {
        runCatching { specificDir(ctx, id).deleteRecursively() }
    }

    /** يبدأ التحميل بالشاشة المشتركة (الميجا / المجموع) مع زرار «جرّب تاني» لو فشل. */
    fun startDownload(ctx: Context, id: String) {
        val app = ctx.applicationContext
        val inf = byId(id)
        if (isReady(app, id)) {
            ToastCompat.show(app, "موديل ${inf.title} محمّل ✓")
            return
        }
        ModelDownloads.begin("موديل ${inf.title} للكتابة بالصوت — حوالي ${inf.mb} ميجا") {
            ModelDownloads.runInBackground { download(app, id) }
        }
        ModelDownloads.runInBackground { download(app, id) }
    }

    suspend fun download(ctx: Context, id: String): Boolean = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val inf = byId(id)
        if (isReady(app, id)) {
            ModelDownloads.finish()
            return@withContext true
        }
        val voskDir = File(app.filesDir, "vosk").apply { mkdirs() }
        val zip = File(voskDir, "kb-$id.zip")
        val part = File(voskDir, "kb-$id.zip.part")
        runCatching { part.delete() }
        var total = 0L
        val downloaded = try {
            val conn = URL(zipUrl(id)).openConnection() as HttpURLConnection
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
        if (!unzipped || !isReady(app, id)) {
            runCatching { dirOf(app, inf).deleteRecursively() }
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

/**
 * ٥٫٤٥: تعلّم الاقتراحات محليًا — سجل n-gram (كلمة / ثنائي / ثلاثي) في ملف لكل لغة
 * جوه files/kb_lm/ (ar.tsv / en.tsv / fr.tsv). كل كلمة بتتكتب بتحرّك عدّادها،
 * والاقتراحات بتظهر ٣ كلمات تالية مرتبة بالتكرار + إكمال الكلمة الحالية من نفس القاموس.
 * كل حاجة على الجهاز ومن غير إنترنت، وبيتسجّل على ملف بعد كل شوية كتابة.
 */
object KbLearn {

    data class Sug(val word: String, val complete: Boolean, val correction: Boolean = false)

    private class LangData {
        val uni = HashMap<String, Int>()
        val bi = HashMap<String, HashMap<String, Int>>()
        val tri = HashMap<String, HashMap<String, Int>>()
    }

    private val lock = Any()
    private val cache = HashMap<String, LangData>()
    private val recent = HashMap<String, ArrayList<String>>()
    private val dirty = HashSet<String>()
    private var updates = 0

    private val LATIN = Regex("[A-Za-zÀ-ÿ]")
    private val AR_DIACRITICS = "\u064B\u064C\u064D\u064E\u064F\u0650\u0651\u0652"

    private fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, "kb_lm").apply { mkdirs() }

    private fun file(ctx: Context, lang: String): File = File(dir(ctx), "$lang.tsv")

    private fun load(ctx: Context, lang: String): LangData {
        val d = LangData()
        val f = file(ctx, lang)
        if (!f.exists()) return d
        runCatching {
            f.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val p = line.split('\t')
                when {
                    p.size >= 3 && p[0] == "u" -> {
                        val c = p[2].toIntOrNull() ?: return@forEachLine
                        if (p[1].isNotEmpty() && c > 0) d.uni[p[1]] = c
                    }
                    p.size >= 4 && p[0] == "b" -> {
                        val c = p[3].toIntOrNull() ?: return@forEachLine
                        if (p[1].isNotEmpty() && p[2].isNotEmpty() && c > 0) {
                            d.bi.getOrPut(p[1]) { HashMap() }[p[2]] = c
                        }
                    }
                    p.size >= 5 && p[0] == "t" -> {
                        val c = p[4].toIntOrNull() ?: return@forEachLine
                        if (p[1].isNotEmpty() && p[2].isNotEmpty() && p[3].isNotEmpty() && c > 0) {
                            d.tri.getOrPut(p[1] + " " + p[2]) { HashMap() }[p[3]] = c
                        }
                    }
                }
            }
        }
        return d
    }

    private fun data(ctx: Context, lang: String): LangData =
        cache.getOrPut(lang) { load(ctx, lang) }

    /** تنضيف الكلمة قبل التخزين: بدون مسافات، بدون أرقام لوحدها، والحروف اللاتينية صغيرة. */
    fun cleanWord(raw: String): String {
        val w = raw.trim().take(30)
        if (w.isEmpty()) return ""
        if (w.all { it.isDigit() }) return ""
        return if (LATIN.containsMatchIn(w)) w.lowercase() else w
    }

    /** تطبيع للمقارنة فقط (مش للتخزين): عربي بدون تشكيل وألف/هاء/ياء موحّدة، ولاتيني صغير. */
    fun norm(lang: String, w: String): String {
        var s = if (lang == "ar") w else w.lowercase()
        if (lang == "ar") {
            s = s.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
                .replace('ة', 'ه').replace('ى', 'ي')
            val sb = StringBuilder()
            for (ch in s) {
                if (ch == 'ـ' || AR_DIACRITICS.indexOf(ch) >= 0) continue
                sb.append(ch)
            }
            s = sb.toString()
        }
        return s
    }

    fun learnWord(ctx: Context, lang: String, rawWord: String) {
        val w = cleanWord(rawWord)
        if (w.isEmpty()) return
        synchronized(lock) {
            val d = data(ctx, lang)
            d.uni[w] = (d.uni[w] ?: 0) + 1
            val rec = recent.getOrPut(lang) { ArrayList() }
            val last = rec.lastOrNull()
            if (last != null) {
                val m = d.bi.getOrPut(last) { HashMap() }
                m[w] = (m[w] ?: 0) + 1
            }
            if (rec.size >= 2) {
                val k = rec[rec.size - 2] + " " + rec[rec.size - 1]
                val m = d.tri.getOrPut(k) { HashMap() }
                m[w] = (m[w] ?: 0) + 1
            }
            rec.add(w)
            while (rec.size > 4) rec.removeAt(0)
            dirty.add(lang)
            updates++
            prune(d)
        }
    }

    private fun prune(d: LangData) {
        if (d.uni.size > 20000) {
            val keep = d.uni.entries.sortedByDescending { it.value }.take(12000)
            d.uni.clear()
            keep.forEach { d.uni[it.key] = it.value }
        }
        val biTotal = d.bi.values.sumOf { it.size }
        if (biTotal > 40000) {
            val all = ArrayList<Triple<String, String, Int>>()
            for ((a, m) in d.bi) for ((b, c) in m) all.add(Triple(a, b, c))
            val keep = all.sortedByDescending { it.third }.take(all.size * 3 / 4)
            d.bi.clear()
            for ((a, b, c) in keep) d.bi.getOrPut(a) { HashMap() }[b] = c
        }
        val triTotal = d.tri.values.sumOf { it.size }
        if (triTotal > 40000) {
            val all = ArrayList<Triple<String, String, Int>>()
            for ((a, m) in d.tri) for ((b, c) in m) all.add(Triple(a, b, c))
            val keep = all.sortedByDescending { it.third }.take(all.size * 3 / 4)
            d.tri.clear()
            for ((a, b, c) in keep) d.tri.getOrPut(a) { HashMap() }[b] = c
        }
    }

    /** حفظ الملفات في الخلفية — بيتنادى بعد كل شوية كلمات، وكمان لما الكيبورد يتقفل. */
    fun maybeFlush(ctx: Context) {
        val should = synchronized(lock) { updates >= 10 }
        if (!should) return
        synchronized(lock) { updates = 0 }
        flush(ctx)
    }

    fun flush(ctx: Context) {
        val snapshot = HashMap<String, String>()
        synchronized(lock) {
            if (dirty.isEmpty()) return
            for (lang in dirty) {
                val d = cache[lang] ?: continue
                val sb = StringBuilder()
                for ((w, c) in d.uni) sb.append("u\t").append(w).append('\t').append(c).append('\n')
                for ((a, m) in d.bi) for ((b, c) in m) {
                    sb.append("b\t").append(a).append('\t').append(b).append('\t').append(c).append('\n')
                }
                for ((k, m) in d.tri) {
                    val p = k.split(' ')
                    if (p.size != 2) continue
                    for ((w, c) in m) {
                        sb.append("t\t").append(p[0]).append('\t').append(p[1]).append('\t')
                            .append(w).append('\t').append(c).append('\n')
                    }
                }
                snapshot[lang] = sb.toString()
            }
            dirty.clear()
        }
        val app = ctx.applicationContext
        Thread {
            for ((lang, text) in snapshot) {
                runCatching {
                    val f = file(app, lang)
                    val tmp = File(f.parentFile, f.name + ".tmp")
                    tmp.writeText(text)
                    if (f.exists()) f.delete()
                    tmp.renameTo(f)
                }
            }
        }.start()
    }

    fun clearAll(ctx: Context) {
        synchronized(lock) {
            cache.clear()
            recent.clear()
            dirty.clear()
            updates = 0
        }
        runCatching {
            dir(ctx).listFiles()?.forEach { it.delete() }
        }
    }

    // ٥٫٤٦: كلمات شائعة مزروعة جوه الكيبورد — تصحيح الإملاء من غير أي تنزيل ولا نت
    private val COMMON: Map<String, List<String>> = mapOf(
        "ar" to listOf(
            "في", "من", "على", "إلى", "عن", "أن", "إن", "كان", "كانت", "يكون", "تكون",
            "هذا", "هذه", "ذلك", "التي", "الذي", "الذين", "ما", "لا", "يا", "هو", "هي",
            "أنا", "أنت", "نحن", "هم", "كل", "بعض", "عند", "مع", "بعد", "قبل", "بين",
            "حتى", "لو", "إذا", "قد", "لقد", "لم", "لن", "سوف", "كنت", "أريد", "عايز",
            "عايزة", "مش", "إيه", "ايه", "ازاي", "إزاي", "فين", "مين", "ليه", "كده",
            "كدا", "جدا", "جدًا", "دلوقتي", "اليوم", "بكرة", "أمس", "الأسبوع", "الشهر",
            "السنة", "صباح", "مساء", "خير", "شكرا", "شكراً", "سلام", "عليكم", "مرحبا",
            "أهلا", "تمام", "حسنا", "ماشي", "طيب", "الله", "ربنا", "الحمد", "سبحان",
            "إن", "شاء", "محمد", "أحمد", "علي", "حسن", "حسين", "مصر", "القاهرة",
            "الكاميرون", "واتساب", "رقم", "تليفون", "موبايل", "رسالة", "رسائل", "بيت",
            "شغل", "فلوس", "جنيه", "فرنك", "سعر", "حساب", "حسابي", "أقساط", "قسط",
            "دفعة", "عميل", "مشتري", "بيع", "شراء", "برنامج", "تطبيق", "كيبورد",
            "حافظة", "نصوص", "ملاحظة", "ملاحظات", "ملف", "ملفات", "صورة", "صور",
            "صوت", "تسجيل", "اجتماع", "مكالمة", "تذكير", "مهمة", "موعد", "وقت",
            "ساعة", "يوم", "أسبوع", "دقيقة", "ثانية", "نعم", "ممكن", "لازم", "أحب",
            "أحبك", "حبيبي", "بخير", "كويس", "زين", "حلو", "جميل", "كبير", "صغير",
            "جديد", "قديم", "سريع", "بطيء", "قريب", "بعيد", "فوق", "تحت", "أمام",
            "خلف", "يمين", "شمال", "هنا", "هناك", "سمحت", "آسف", "عفوا", "عفواً",
            "السلام", "ورحمة", "وبركاته", "إنشاء", "سبحانه", "تعالى",
            "الآن", "بعدين", "قوي", "أوي", "خالص", "كمان", "تاني", "أول", "آخر",
            "الكلام", "كلام", "الكلمة", "كلمة", "جملة", "شوية", "شكل", "نفس", "زي",
            "مثل", "بدون", "بدل", "عشان", "علشان", "لأن", "لكن", "بس", "ولا", "أو",
            "ثم", "كذلك", "أيضا", "أيضًا", "فقط", "كل", "جميع", "نوع", "حاجة", "شيء",
            "حاجات", "أشياء", "الناس", "ناس", "راجل", "ست", "ولد", "بنت", "أطفال",
            "أهل", "عيلة", "صاحب", "صاحبي", "صديق", "جار", "مدير", "العمل", "البيت",
            "الطريق", "الشارع", "المدينة", "البلد", "السوق", "المحل", "الدكان", "المكتب",
            "الشركة", "المدرسة", "الجامعة", "المستشفى", "الدكتور", "الدوا", "الأكل",
            "المايه", "المية", "الشاي", "القهوة", "الخبز", "اللحمة", "الفاكهة", "الخضار",
            "الصلاة", "الفجر", "الظهر", "العصر", "المغرب", "العشاء", "الجمعة", "رمضان",
            "العيد", "السفر", "الطيارة", "الفندق", "الحقيبة", "التذكرة", "الجواز",
            "البنك", "الكارت", "الحساب", "المصاري", "الدينار", "الدولار", "اليورو",
            "تمام", "أكيد", "بالتأكيد", "طبعا", "طبعاً", "ماشي", "حاضر", "موافق",
            "أسف", "معليش", "معلش", "سامحني", "فرحان", "زعلان", "تعبان", "مريض",
            "بخير", "كويس", "وحش", "صعب", "سهل", "مهم", "عاجل", "ضروري", "متأخر",
            "بدري", "الصبح", "بالليل", "النهار", "النهاردة", "امبارح", "الأسبوع",
            "الشهر", "السنة", "الساعة", "دقيقة", "ثواني", "ساعة", "يومين", "تلاتة",
            "أربعة", "خمسة", "ستة", "سبعة", "تمانية", "تسعة", "عشرة", "مية", "ألف",
            "واحد", "اتنين", "تلات", "أربع", "خمس", "ست", "سبع", "تمان", "تسع", "عشر",
            "ابعت", "ابعث", "جهز", "جهّز", "خلاص", "خلص", "خلصت", "ابدأ", "بداية",
            "نهاية", "ارجع", "رجع", "تعال", "روح", "استنى", "استني", "انتظر", "شوف",
            "شفت", "سمعت", "اعمل", "عملت", "قول", "قلت", "اكتب", "كتبت", "اقرأ", "قرأت",
            "افتح", "فتحت", "اقفل", "قفلت", "سجل", "سجلت", "صور", "صورت", "كلم",
            "كلمت", "اتصل", "اتصلت", "رد", "رديت", "ابعتلي", "قولي", "عرفني", "خبرني"
        ),
        "en" to listOf(
            "the", "be", "to", "of", "and", "a", "in", "that", "have", "i", "it",
            "for", "not", "on", "with", "he", "as", "you", "do", "at", "this", "but",
            "his", "by", "from", "they", "we", "say", "her", "she", "or", "an",
            "will", "my", "one", "all", "would", "there", "their", "what", "so",
            "up", "out", "if", "about", "who", "get", "which", "go", "me", "when",
            "make", "can", "like", "time", "no", "just", "him", "know", "take",
            "people", "into", "year", "your", "good", "some", "could", "them", "see",
            "other", "than", "then", "now", "look", "only", "come", "its", "over",
            "think", "also", "back", "after", "use", "two", "how", "our", "work",
            "first", "well", "way", "even", "new", "want", "because", "any", "these",
            "give", "day", "most", "us", "ok", "okay", "thanks", "thank", "please",
            "yes", "hi", "hello", "sorry", "welcome", "sure", "great", "fine", "love",
            "today", "tomorrow", "yesterday", "money", "phone", "number", "message",
            "home", "price", "total", "morning", "night", "goodbye",
            "are", "is", "was", "were", "been", "being", "am", "has", "had", "did",
            "does", "doing", "done", "said", "says", "goes", "going", "went", "gone",
            "come", "coming", "came", "see", "saw", "seen", "looking", "need", "needs",
            "needed", "want", "wants", "wanted", "like", "liked", "know", "knew", "known",
            "think", "thought", "tell", "told", "ask", "asked", "answer", "call", "called",
            "send", "sent", "read", "write", "wrote", "written", "open", "close", "closed",
            "start", "stop", "wait", "check", "checked", "try", "tried", "help", "helped",
            "find", "found", "buy", "bought", "pay", "paid", "sell", "sold", "order",
            "price", "cost", "cash", "card", "bank", "account", "receipt", "invoice",
            "customer", "client", "shop", "store", "market", "office", "company", "meeting",
            "call", "email", "text", "photo", "picture", "video", "voice", "audio", "record",
            "file", "document", "note", "notes", "app", "phone", "computer", "laptop",
            "email", "address", "name", "date", "week", "month", "hour", "minute",
            "morning", "afternoon", "evening", "night", "today", "tonight", "tomorrow",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
            "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "hundred", "thousand", "million", "first", "second", "third", "last", "next",
            "next", "other", "another", "same", "different", "big", "small", "long", "short",
            "early", "late", "fast", "slow", "easy", "hard", "important", "urgent",
            "right", "left", "here", "there", "where", "why", "who", "what", "when", "which",
            "how", "much", "many", "more", "less", "enough", "ready", "done", "finished",
            "started", "working", "busy", "free", "available", "maybe", "perhaps", "sure",
            "really", "very", "too", "also", "still", "already", "again", "later", "soon",
            "please", "welcome", "congratulations", "happy", "sad", "tired", "sick", "fine",
            "family", "friend", "friends", "wife", "husband", "son", "daughter", "children",
            "brother", "sister", "mother", "father", "boss", "manager", "driver", "doctor",
            "food", "water", "tea", "coffee", "bread", "lunch", "dinner", "breakfast",
            "hour", "days", "weeks", "months", "years", "morning", "night", "time", "money",
            "thanks", "sorry", "okay", "alright", "perfect", "great", "nice", "beautiful",
            "let", "lets", "let's", "going", "gonna", "wanna", "gotta", "got", "put",
            "keep", "leave", "bring", "take", "taken", "taking", "say", "said", "talk",
            "talked", "speak", "meet", "met", "visit", "invite", "confirm", "cancel",
            "change", "changed", "update", "updated", "fix", "fixed", "build", "built",
            "test", "tested", "try", "again", "done", "finish", "complete", "completed"
        ),
        "fr" to listOf(
            "le", "la", "les", "de", "des", "du", "un", "une", "et", "à", "il", "elle",
            "est", "sont", "je", "tu", "nous", "vous", "ils", "elles", "que", "qui",
            "ne", "pas", "dans", "pour", "sur", "avec", "ce", "cette", "ces", "mon",
            "ma", "mes", "ton", "ta", "tes", "son", "sa", "ses", "au", "aux", "en",
            "par", "plus", "moins", "bien", "très", "oui", "non", "merci", "bonjour",
            "salut", "bonsoir", "pardon", "d'accord", "demain", "aujourd'hui", "hier",
            "temps", "argent", "maison", "travail", "prix", "total", "message",
            "téléphone", "beaucoup", "comment", "ça", "va", "bonne", "nuit", "journée",
            "suis", "es", "sommes", "êtes", "ai", "avons", "avez", "ont", "avoir",
            "être", "faire", "fait", "vais", "aller", "veux", "vouloir", "peux", "pouvoir",
            "dois", "devoir", "sais", "savoir", "pense", "penser", "parle", "parler",
            "vois", "voir", "regarde", "regarder", "prends", "prendre", "donne", "donner",
            "envoie", "envoyer", "reçois", "recevoir", "lis", "lire", "écris", "écrire",
            "ouvre", "ouvrir", "ferme", "fermer", "commence", "commencer", "arrête", "arrêter",
            "attends", "attendre", "cherche", "chercher", "trouve", "trouver", "achète",
            "acheter", "vends", "vendre", "paie", "payer", "coûte", "commande", "commander",
            "client", "clients", "magasin", "boutique", "marché", "bureau", "entreprise",
            "réunion", "appel", "appeler", "email", "photo", "image", "vidéo", "audio",
            "fichier", "document", "note", "application", "ordinateur", "téléphone",
            "adresse", "nom", "date", "semaine", "mois", "heure", "minute", "matin",
            "après-midi", "soir", "nuit", "aujourd'hui", "demain", "hier", "lundi", "mardi",
            "mercredi", "jeudi", "vendredi", "samedi", "dimanche", "un", "deux", "trois",
            "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "cent", "mille",
            "premier", "dernier", "prochain", "autre", "même", "différent", "grand", "petit",
            "long", "court", "tôt", "tard", "rapide", "lent", "facile", "difficile",
            "important", "urgent", "prêt", "fini", "terminé", "commencé", "travail",
            "occupé", "libre", "disponible", "peut-être", "vraiment", "très", "trop",
            "aussi", "encore", "déjà", "plus tard", "bientôt", "s'il vous plaît", "bienvenue",
            "félicitations", "content", "heureux", "triste", "fatigué", "malade", "bien",
            "famille", "ami", "amis", "femme", "mari", "fils", "fille", "enfants", "frère",
            "sœur", "mère", "père", "patron", "directeur", "chauffeur", "médecin", "nourriture",
            "eau", "thé", "café", "pain", "déjeuner", "dîner", "petit-déjeuner", "semaines",
            "mois", "années", "merci", "désolé", "pardon", "parfait", "super", "joli", "beau",
            "belle", "on", "y", "va", "allons", "allez", "vont", "comment", "pourquoi",
            "quand", "où", "qui", "quoi", "combien", "quel", "quelle", "chaque", "tout",
            "tous", "toute", "toutes", "rien", "personne", "quelque", "chose", "beaucoup",
            "peu", "assez", "beaucoup", "vite", "maintenant", "aujourd'hui", "demain"
        )
    )

    /** ٥٫٤٦٫١: كلمات تالية شائعة مزروعة لكل لغة — تكمّل تعلم المستخدم وتساعد في بداية الاقتراح. */
    private val SEED_NEXT: Map<String, Map<String, List<String>>> = mapOf(
        "ar" to mapOf(
            "في" to listOf("البيت", "الشغل", "المحل", "السوق", "الطريق", "القاهرة", "الكاميرون", "الصباح", "المساء", "اليوم", "وقت", "نفس"),
            "على" to listOf("طول", "الطريق", "الحساب", "الأقل", "البيت", "الشغل", "فكرة", "وشك", "شان", "الحد"),
            "من" to listOf("فضلك", "غير", "هنا", "هناك", "البيت", "الشغل", "اليوم", "بكرة", "الصبح", "الليل", "شان", "ده"),
            "إلى" to listOf("البيت", "الشغل", "المحل", "المدرسة", "هناك", "هنا", "القاهرة"),
            "الله" to listOf("الرحمن", "الرحيم", "أكبر", "يعطيك", "يبسط", "يوفقك", "يرحمك", "سبحانه", "تعالى"),
            "إن" to listOf("شاء", "الله", "كان", "كنت", "هو", "دي"),
            "ما" to listOf("شاء", "في", "هو", "عندي", "أعرف", "بقاش", "فيهوش", "كان"),
            "لا" to listOf("إله", "تقلق", "تنسى", "مشكلة", "بأس", "حول", "قوة"),
            "أنا" to listOf("عايز", "محتاج", "رايح", "جاي", "موافق", "مش", "هكون", "بعمل", "حبيبي"),
            "هو" to listOf("اللي", "ده", "كده", "في", "مش", "أحسن", "قال"),
            "هي" to listOf("دي", "اللي", "كده", "في", "مش", "كانت"),
            "كل" to listOf("حاجة", "يوم", "واحد", "شوية", "سنة", "شهر", "أسبوع", "الناس", "حاجة", "شكل"),
            "عندي" to listOf("شغل", "حاجة", "كلام", "سؤال", "مشكلة", "موعد", "اجتماع", "فكرة"),
            "عايز" to listOf("أقول", "أعرف", "أروح", "أطلب", "أسأل", "أشوف", "أبعت", "أشتري", "أكلم", "حاجة"),
            "ممكن" to listOf("أطلع", "أروح", "أكلم", "أبعت", "أشوف", "نتكلم", "أساعدك", "نتقابل"),
            "شكرا" to listOf("جدا", "جزيلا", "على", "يا", "ربي", "لك"),
            "بعد" to listOf("كده", "إذن", "الظهر", "العصر", "المغرب", "العشاء", "الصلاة", "شوية", "ما"),
            "قبل" to listOf("كده", "الظهر", "الظهر", "المغرب", "العشاء", "ما", "شوية", "الموعد"),
            "السلام" to listOf("عليكم", "عليك", "ورحمة"),
            "عليكم" to listOf("السلام", "ورحمة"),
            "صباح" to listOf("الخير", "النور", "الفل"),
            "مساء" to listOf("الخير", "النور"),
            "النهاردة" to listOf("الصبح", "بعد", "الليل", "الظهر", "عندي", "رايح", "هروح"),
            "بكرة" to listOf("الصبح", "الظهر", "إن", "شاء", "الله", "هروح", "عندي", "النهاردة"),
            "الجزء" to listOf("التاني", "الأول", "الجديد"),
            "كلمة" to listOf("تمام", "تانية", "بس", "واحدة", "جديدة"),
            "حاجة" to listOf("تانية", "أقولها", "مهمة", "بسيطة", "كمان"),
            "إنشاء" to listOf("الله", "شاء"),
            "ربنا" to listOf("يكرمك", "يعينك", "يوفقك", "يحفظك", "يسلمك"),
            "تسلم" to listOf("لي", "اديك", "ياغالي", "يا", "عيني"),
            "المهم" to listOf("التطبيق", "الناس", "الشغل", "النتيجة", "إن")
        ),
        "en" to mapOf(
            "i" to listOf("am", "have", "will", "want", "need", "think", "know", "love", "like", "can", "was", "wasn't"),
            "you" to listOf("are", "want", "need", "have", "can", "will", "should", "know", "sent", "said", "did"),
            "thank" to listOf("you", "god"),
            "thanks" to listOf("a", "for", "again", "so"),
            "how" to listOf("are", "much", "many", "do", "is", "was", "to"),
            "are" to listOf("you", "we", "they", "there", "the", "not"),
            "the" to listOf("same", "best", "end", "next", "first", "last", "other", "app", "file", "price"),
            "good" to listOf("morning", "night", "luck", "idea", "job", "day", "evening", "to"),
            "let" to listOf("me", "us", "him", "her", "go", "know", "check", "see", "try"),
            "let's" to listOf("go", "see", "check", "talk", "do", "meet", "try"),
            "see" to listOf("you", "it", "that", "if", "the", "about"),
            "see you" to listOf("tomorrow", "soon", "later", "there"),
            "talk" to listOf("to", "later", "soon", "about"),
            "call" to listOf("me", "you", "back", "later", "tomorrow", "now"),
            "send" to listOf("me", "it", "the", "a", "to", "back", "now"),
            "no" to listOf("problem", "worries", "matter", "idea", "one", "thanks", "need"),
            "i am" to listOf("fine", "good", "sorry", "here", "ready", "busy", "going", "coming"),
            "i will" to listOf("check", "send", "call", "be", "do", "try", "tell", "let"),
            "i need" to listOf("to", "your", "the", "a", "more", "help"),
            "i want" to listOf("to", "the", "a", "more", "your"),
            "i have" to listOf("a", "to", "no", "some", "the", "one"),
            "what" to listOf("is", "are", "did", "do", "time", "about", "the", "else", "happened"),
            "when" to listOf("are", "will", "is", "do", "you", "we", "can", "should"),
            "where" to listOf("are", "is", "did", "do", "you", "we", "can", "to"),
            "please" to listOf("check", "send", "call", "let", "tell", "confirm", "find", "try"),
            "okay" to listOf("thanks", "ok", "let", "i", "good", "fine", "great", "sure"),
            "ok" to listOf("thanks", "okay", "let", "i", "good", "fine", "will", "done"),
            "very" to listOf("good", "nice", "important", "much", "soon", "happy", "sorry", "urgent"),
            "this" to listOf("is", "one", "time", "morning", "evening", "week", "app", "file", "message"),
            "that" to listOf("is", "was", "would", "sounds", "looks", "one", "morning"),
            "today" to listOf("is", "i", "we", "at", "morning", "evening", "night"),
            "tomorrow" to listOf("morning", "at", "is", "we", "i", "night", "evening"),
            "money" to listOf("has", "is", "was", "to", "for", "from"),
            "thank you" to listOf("so", "very", "for", "again", "my", "much"),
            "you are" to listOf("welcome", "right", "amazing", "the", "so", "very"),
            "my" to listOf("friend", "name", "phone", "number", "notes", "work", "money", "account"),
            "your" to listOf("name", "phone", "number", "email", "message", "order", "file", "account"),
            "does" to listOf("not", "it", "this", "that", "he", "she"),
            "did" to listOf("you", "not", "it", "i", "he", "she", "we"),
            "can" to listOf("you", "we", "i", "be", "get", "you please", "help", "do"),
            "will" to listOf("be", "do", "send", "call", "check", "try", "let", "come"),
            "have" to listOf("a", "to", "a good", "no", "some", "been", "my", "your"),
            "not" to listOf("sure", "yet", "now", "a", "the", "working", "today", "available"),
            "is" to listOf("the", "a", "it", "this", "that", "there", "not", "my", "your"),
            "was" to listOf("the", "a", "it", "not", "there", "my", "very"),
            "for" to listOf("you", "me", "the", "now", "today", "a", "this", "that"),
            "with" to listOf("you", "me", "the", "a", "him", "her", "my", "this"),
            "about" to listOf("the", "it", "that", "this", "you", "the order", "the price", "tomorrow"),
            "good morning" to listOf("how", "everyone", "everybody", "sir", "my")
        ),
        "fr" to mapOf(
            "je" to listOf("suis", "vais", "veux", "pense", "sais", "peux", "dois", "ai", "serai"),
            "tu" to listOf("es", "vas", "veux", "peux", "as", "sais", "viens", "penses"),
            "il" to listOf("faut", "est", "y", "a", "va", "faut que"),
            "elle" to listOf("est", "va", "a", "veut", "peut"),
            "comment" to listOf("ça", "va", "tu", "allez", "vous", "faire"),
            "bon" to listOf("jour", "soir", "courage", "week-end"),
            "bonne" to listOf("nuit", "journée", "chance", "année"),
            "merci" to listOf("beaucoup", "encore", "pour", "de"),
            "s'il vous plaît" to listOf("vérifier", "envoyer", "appeler", "confirmer", "voir"),
            "je suis" to listOf("bien", "désolé", "ici", "prêt", "en", "d'accord", "content"),
            "je vais" to listOf("voir", "envoyer", "appeler", "faire", "vérifier", "te", "vous"),
            "je veux" to listOf("voir", "acheter", "commander", "savoir", "parler", "réserver"),
            "je peux" to listOf("vous", "te", "aider", "faire", "voir", "appeler"),
            "c'est" to listOf("bon", "bien", "fait", "ça", "très", "pour", "un", "d'accord"),
            "ce" to listOf("matin", "soir", "jour", "n'est", "message", "fichier", "produit"),
            "cette" to listOf("semaine", "année", "fois", "page", "photo", "application"),
            "aujourd'hui" to listOf("je", "on", "nous", "c'est", "il", "elle"),
            "demain" to listOf("matin", "soir", "je", "on", "à", "c'est"),
            "très" to listOf("bien", "bon", "important", "beau", "urgent", "rapide"),
            "pas" to listOf("de", "encore", "maintenant", "besoin", "mal", "possible"),
            "vous" to listOf("pouvez", "voulez", "avez", "êtes", "allez", "savez"),
            "nous" to listOf("pouvons", "allons", "avons", "sommes", "voulons", "devons"),
            "avec" to listOf("vous", "moi", "lui", "elle", "le", "la", "mon", "votre"),
            "pour" to listOf("vous", "moi", "le", "la", "les", "cette", "aujourd'hui", "demain"),
            "dans" to listOf("le", "la", "les", "un", "une", "ma", "votre", "mon"),
            "sur" to listOf("le", "la", "les", "un", "une", "mon", "votre"),
            "les" to listOf("prix", "clients", "commandes", "photos", "documents", "notes", "produits"),
            "un" to listOf("peu", "bon", "nouveau", "petit", "grand", "message", "fichier", "prix"),
            "une" to listOf("photo", "commande", "application", "remise", "fois", "question"),
            "mon" to listOf("ami", "nom", "numéro", "compte", "travail", "téléphone", "bureau"),
            "votre" to listOf("nom", "numéro", "commande", "message", "compte", "fichier", "prix"),
            "bonjour" to listOf("comment", "monsieur", "madame", "tout", "à"),
            "bonsoir" to listOf("comment", "monsieur", "madame", "tout"),
            "à" to listOf("demain", "bientôt", "vous", "moi", "la", "le", "un", "une"),
            "tout" to listOf("est", "va", "le", "de", "suite", "d'abord"),
            "bien" to listOf("sûr", "reçu", "merci", "joué", "entendu"),
            "prix" to listOf("est", "total", "de", "du", "pour"),
            "photo" to listOf("est", "de", "du", "envoyée", "prise"),
            "message" to listOf("est", "reçu", "envoyé", "pour", "de"),
            "numéro" to listOf("de", "est", "du", "pour"),
            "au" to listOf("magasin", "bureau", "marché", "revoyure", "travail")
        )
    )

    private val commonNormCache = HashMap<String, Set<String>>()

    private fun commonNorm(lang: String): Set<String> = synchronized(lock) {
        commonNormCache.getOrPut(lang) {
            COMMON[lang].orEmpty().map { norm(lang, it) }.toSet()
        }
    }

    private fun editDistance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        val n = a.length
        val m = b.length
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > max) return max + 1
            val t = prev
            prev = cur
            cur = t
        }
        return prev[m]
    }

    /** ٥٫٤٦: أقرب كلمة صحيحة للكلمة اللي بتتكتب (من الشائعة + اللي المستخدم اتعلمه). */
    private fun correctWord(lang: String, d: LangData, currentRaw: String): String? {
        val cur = cleanWord(currentRaw)
        if (cur.length < 3) return null
        val nc = norm(lang, cur)
        val maxD = if (nc.length <= 4) 1 else 2
        val common = commonNorm(lang)
        if (common.contains(nc) || d.uni.containsKey(cur)) return null
        var best: String? = null
        var bestScore = Int.MAX_VALUE
        for (w in COMMON[lang].orEmpty()) {
            val k = norm(lang, w)
            if (k == nc || kotlin.math.abs(k.length - nc.length) > maxD) continue
            val dist = editDistance(nc, k, maxD)
            if (dist in 1..maxD) {
                val score = dist * 1000 - 50
                if (score < bestScore) {
                    bestScore = score
                    best = w
                }
            }
        }
        for ((w, c) in d.uni) {
            if (w == cur || kotlin.math.abs(w.length - cur.length) > maxD) continue
            val k = norm(lang, w)
            if (k == nc) return null
            val dist = editDistance(nc, k, maxD)
            if (dist in 1..maxD) {
                val score = dist * 1000 - minOf(c, 40)
                if (score < bestScore) {
                    bestScore = score
                    best = w
                }
            }
        }
        return best
    }

    /**
     * ٥٫٤٨: تصحيح خفيف لنص التعرف الأوفلاين — بس لما التصحيح مؤكد:
     * الكلمة مش موجودة في الشائع ولا في كلامه المتعلّم، وفيه كلمة واحدة بس قريبة منها بمسافة حرف واحد.
     * لو فيه أكتر من احتمال أو الكلمة نفسها معروفة، تسيبها زي ما هي.
     */
    fun fixOfflineText(ctx: Context, lang: String, raw: String): String {
        if (raw.isBlank()) return raw
        if (COMMON[lang].isNullOrEmpty()) return raw
        val parts = raw.split(" ").toMutableList()
        synchronized(lock) {
            val d = data(ctx, lang)
            val common = commonNorm(lang)
            val commonWords = COMMON[lang].orEmpty()
            for (i in parts.indices) {
                val original = parts[i]
                if (original.isEmpty()) continue
                // افصل علامات الترقيم في الأطراف
                var lead = ""
                var tail = ""
                var core = original
                while (core.isNotEmpty() && !core[0].isLetterOrDigit()) {
                    lead += core[0]; core = core.substring(1)
                }
                while (core.isNotEmpty() && !core[core.length - 1].isLetterOrDigit()) {
                    tail = core[core.length - 1] + tail; core = core.substring(0, core.length - 1)
                }
                if (core.length < 4) continue
                val nc = norm(lang, core)
                if (common.contains(nc) || d.uni.containsKey(core) || d.uni.containsKey(core.lowercase())) continue
                var best: String? = null
                var tie = false
                if (lang == "ar") {
                    // ٥٫٤٩: العربي بيتصلح بس في الاختلافات الإملائية الآمنة (ة/ه، ى/ي، الهمزات) —
                    // ممنوع نبدّل كلمة صحيحة بكلمة تانية قريبة منها.
                    for (w in commonWords) {
                        if (w == core || w.length != core.length) continue
                        if (norm(lang, w) == nc) {
                            if (best == null) best = w else if (w != best) tie = true
                        }
                    }
                } else {
                    // إنجليزي/فرنسي: نفس الطول، فرق حرف واحد بس، ومش أول حرف
                    for (w in commonWords) {
                        val k = norm(lang, w)
                        if (k == nc || k.length != nc.length || k.length < 4) continue
                        var diff = 0
                        var firstDiff = -1
                        for (ci in nc.indices) {
                            if (nc[ci] != k[ci]) {
                                diff++
                                if (firstDiff < 0) firstDiff = ci
                            }
                        }
                        if (diff == 1 && firstDiff > 0) {
                            if (best == null) best = w else tie = true
                        }
                    }
                }
                if (best == null || tie) continue
                val chosen: String = best
                parts[i] = lead + chosen + tail
            }
        }
        return parts.joinToString(" ")
    }

    /**
     * ٥٫٤٦: الاقتراحات — لو الكلمة الحالية غلط، أول خانة بتبقى الكلمة المصححة (مظللة)
     * والباقي كلمات تالية؛ لو صح/مفيش تصحيح: إكمال الكلمة + ٣ كلمات تالية بالتكرار.
     */
    private fun tw(c: Int): Double = kotlin.math.sqrt(c.toDouble().coerceAtLeast(0.0))

    /**
     * ٥٫٤٦٫١: اقتراح الكلمة التالية مع تنعيم الاحتمالات وترجيح خفيف بالتكرار:
     * score = 0.62·P(الكلمة | آخر كلمتين) + 0.30·P(الكلمة | آخر كلمة) + 0.10·(تردد الكلمة) + مزروع شائع،
     * وكل العدّادات مُنعّمة بالجذر التربيعي عشان كلمة اتكتبت مرة ما تغلبش الأنماط المتكررة.
     */
    fun suggest(ctx: Context, lang: String, rawTokens: List<String>, current: String): List<Sug> {
        val out = ArrayList<Sug>()
        val seen = HashSet<String>()
        val tokens = rawTokens.map { cleanWord(it) }.filter { it.isNotEmpty() }
        synchronized(lock) {
            val d = data(ctx, lang)
            val curNorm = if (current.isEmpty()) "" else norm(lang, current)
            if (current.isNotEmpty() && KbPrefs.autoCorrect(ctx)) {
                val fix = correctWord(lang, d, current)
                if (fix != null) {
                    out.add(Sug(fix, true, true))
                    seen.add(norm(lang, fix))
                    seen.add(curNorm)
                }
            }
            if (out.isEmpty() && current.isNotEmpty()) {
                val cands = d.uni.entries.asSequence()
                    .filter { it.key.length > current.length && norm(lang, it.key).startsWith(curNorm) }
                    .sortedByDescending { it.value }
                    .map { it.key }
                    .take(10)
                    .toList()
                for (c in cands) {
                    if (out.size >= 3) break
                    if (seen.add(norm(lang, c))) out.add(Sug(c, true))
                }
            }
            if (out.size < 3) {
                val last = tokens.lastOrNull()
                val prev2 = if (tokens.size >= 2) tokens[tokens.size - 2] else null
                val triKey = if (prev2 != null && last != null) prev2 + " " + last else null
                val biMap = if (last != null) d.bi[last] else null
                val triMap = if (triKey != null) d.tri[triKey] else null
                val biTotal = biMap?.values?.sumOf { tw(it) } ?: 0.0
                val triTotal = triMap?.values?.sumOf { tw(it) } ?: 0.0
                val uniTotal = d.uni.values.sumOf { tw(it) }.coerceAtLeast(1.0)

                val scores = HashMap<String, Double>()
                fun addScore(word: String, sc: Double) {
                    val w = cleanWord(word)
                    if (w.isEmpty() || w == current) return
                    val wn = norm(lang, w)
                    if (curNorm.isNotEmpty() && wn == curNorm) return
                    scores[w] = (scores[w] ?: 0.0) + sc
                }

                // (١) السياق: آخر كلمتين (ثلاثي) — أقوى إشارة
                if (triMap != null && triTotal > 0.0) {
                    val hasTri = triMap.isNotEmpty()
                    val wTri = if (hasTri) 0.62 else 0.0
                    triMap.forEach { (w, c) -> addScore(w, wTri * tw(c) / (triTotal + 0.5)) }
                    // لو الثلاثي موجود نكمل بالثنائي بوزن أقل
                    if (biMap != null && biTotal > 0.0) {
                        biMap.forEach { (w, c) -> addScore(w, 0.30 * tw(c) / (biTotal + 0.5)) }
                    }
                } else if (biMap != null && biTotal > 0.0) {
                    // (٢) آخر كلمة (ثنائي)
                    biMap.forEach { (w, c) -> addScore(w, 0.70 * tw(c) / (biTotal + 0.5)) }
                }

                // (٣) تردد الكلمة كاحتياطي خفيف — يرجّح الشائع بدون ما يغلب السياق
                if (last != null) {
                    val uniTop = d.uni.entries.sortedByDescending { it.value }.take(150)
                    for ((w, c) in uniTop) addScore(w, 0.12 * tw(c) / uniTotal)
                }

                // (٤) كلمات تالية شائعة مزروعة لكل لغة
                if (last != null) {
                    val seedList = SEED_NEXT[lang]?.get(triKey ?: last) ?: SEED_NEXT[lang]?.get(last) ?: emptyList()
                    seedList.forEachIndexed { idx, w ->
                        if (idx < 12) addScore(w, 0.42 - idx * 0.03)
                    }
                    val seedNorm = seedList.map { norm(lang, cleanWord(it)) }.toHashSet()
                    // لو فيه كلمة مزروعة اتقالت من المستخدم قبل كده، نرفع وزنها شوية
                    for ((w, c) in d.uni) {
                        if (norm(lang, w) in seedNorm && c > 0) addScore(w, 0.10 * tw(c))
                    }
                }

                // (٥) بداية الجملة: أكثر الكلمات الشائعة من قاموسه + قائمة اللغة
                if (last == null) {
                    if (out.isEmpty() && current.isNotEmpty()) {
                        // إكمال كلمة أولى
                        val cands = d.uni.entries.sortedByDescending { it.value }.map { it.key }.take(15)
                        for (w in cands) {
                            if (out.size >= 3) break
                            if (seen.add(norm(lang, w))) out.add(Sug(w, false))
                        }
                    }
                }

                val ranked = scores.entries.sortedByDescending { it.value }.map { it.key }
                for (w in ranked) {
                    if (out.size >= 3) break
                    if (seen.add(norm(lang, w))) out.add(Sug(w, false))
                }
            }
        }
        return out
    }
}

/** ٥٫٤٦: خدمة كيبورد دفتري — ٤ صفوف حروف، ارتفاع +١ سم، شريط منسوخات، إيموجي، أسهم، تصحيح إملاء، صوت أسرع. */
class DaftariKeyboardService : InputMethodService() {

    // ------------------------------------------------ الحالة
    private var lang = "ar"
    private var page = "letters" // letters | symbols | emoji | punct | menu | settings
    private var shift = false
    private var capsLock = false
    private var enterLabel = "⏎"
    private var emojiCat = 0
    private var keepPage: String? = null
    private var displayingUpper = false

    private var toolbarRow: LinearLayout? = null
    private var keysArea: LinearLayout? = null
    private var voiceButton: TextView? = null
    // ٥٫٥٣: التلات أزرار اللي الخانة الوسطى بتغطيهم وقت الكتابة + خانة المكتوب الكبيرة
    private var pasteBtn: View? = null
    private var clipBtn: View? = null
    private var histBtn: View? = null
    private var echoExpandView: TextView? = null
    private var echoExpanded = false

    // شريط الاقتراحات
    private var sugRow: LinearLayout? = null
    private val sugViews = ArrayList<TextView>()
    private val sugDefaultBg = ArrayList<android.graphics.drawable.Drawable?>()
    private val sugHiBg = ArrayList<android.graphics.drawable.Drawable?>()
    private var sugList: List<KbLearn.Sug> = emptyList()
    private var lastLearnedWord = ""
    private var lastLearnedPos = -1

    // شريط آخر المنسوخات
    private var clipRow: LinearLayout? = null
    private val clipViews = ArrayList<TextView>()
    private val clipTexts = ArrayList<String>()

    private val handler = Handler(Looper.getMainLooper())
    private val bg = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var repeatRunnable: Runnable? = null
    private val previewHide = Runnable { hideKeyPreview() }
    // ٥٫٤٩: طبقة فوق الكيبورد للفقاعة وقايمة البدائل وشريط ↶↷ (بدل نوافذ Popup اللي كانت بتطلع تحت)
    private var rootView: KbRoot? = null
    private var overlayLayer: FrameLayout? = null
    private var keyboardCol: FixedColumn? = null
    private var baseDpNow: Float = 314f
    private var previewView: TextView? = null
    private var variantsView: LinearLayout? = null
    private var variantsOptions: List<String> = emptyList()
    private var variantsSel: Int = 0
    private var voiceUndoBar: LinearLayout? = null
    private var voiceUndoBtn: TextView? = null
    private var voiceRedoBtn: TextView? = null
    private val voiceUndoStack = ArrayList<String>()
    private val voiceRedoStack = ArrayList<String>()
    private var toneGen: ToneGenerator? = null
    private var toneGenKey = ""
    private var pendingBackWord: Runnable? = null

    private val sugCache = object : LinkedHashMap<String, List<KbLearn.Sug>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, List<KbLearn.Sug>>?
        ): Boolean = size > 96
    }
    private var sugGen = 0
    private val refreshRunnable = Runnable { doRefreshSuggestions() }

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
    // ٥٫٤٧: النص المؤقت الحالي (composing) + رقم جلسة الاستماع عشان النتايج القديمة تتجاهل
    private var voiceComposing = ""
    private var voiceSession = 0
    private var voicePartialPending: String? = null
    private var voicePartialSession = 0
    private val voicePartialRunnable = Runnable { flushVoicePartial() }

    // ------------------------------------------------ الألوان
    private val night: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    /** ٥٫٥٢: الثيم الجديد (كبسول داكن) — أزرار capsule رمادية بحواف حواف دائرية وإطار فاتح وحروف بيضا. */
    private val capsule: Boolean
        get() = KbPrefs.keyTheme(this) == "capsule"
    private val bgColor get() = if (capsule) 0xFF14161A.toInt() else if (night) 0xFF17181C.toInt() else 0xFFE9EBEF.toInt()
    private val keyColor get() = if (capsule) 0xFF3A3F46.toInt() else if (night) 0xFF2B2D33.toInt() else 0xFFFFFFFF.toInt()
    private val specialColor get() = if (capsule) 0xFF2F3339.toInt() else if (night) 0xFF3A3D45.toInt() else 0xFFD6DAE0.toInt()
    private val textColor get() = if (capsule) 0xFFFFFFFF.toInt() else if (night) 0xFFEDEDED.toInt() else 0xFF1B1B1F.toInt()
    private val keyStrokeColor get() = if (capsule) 0xFF7A818B.toInt() else 0x00000000
    private val badgeColor get() = if (capsule) 0xFFB9BFC9.toInt() else if (night) 0xFFA8A8A8.toInt() else 0xFF888888.toInt()
    private val toolbarBg get() = if (capsule) 0xFF101216.toInt() else bgColor

    private fun px(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun doFeedback(v: View) {
        if (KbPrefs.keyPreview(this) && inKeysArea(v)) showKeyPreview(v)
        if (KbPrefs.haptic(this)) {
            runCatching { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
        }
        if (KbPrefs.sound(this)) playKeySound()
    }

    /**
     * ٥٫٤٩: صوت الأزرار مضمون — ToneGenerator بيشتغل حتى لو «أصوات اللمس» في النظام مقفولة
     * (اللي كانت بتخلي playSoundEffect صامت). ولو ToneGenerator فشل نرجع لصوت النظام.
     */
    private fun playKeySound() {
        val style = KbPrefs.soundStyle(this)
        val vol = if (style == "soft") 70 else 100
        val ok = runCatching {
            val key = style + "|" + vol
            var tg = toneGen
            if (tg == null || toneGenKey != key) {
                runCatching { toneGen?.release() }
                tg = ToneGenerator(AudioManager.STREAM_MUSIC, vol)
                toneGen = tg
                toneGenKey = key
            }
            val tone: Int
            val dur: Int
            when (style) {
                "tick" -> { tone = ToneGenerator.TONE_PROP_BEEP2; dur = 22 }
                "mech" -> { tone = ToneGenerator.TONE_PROP_ACK; dur = 26 }
                "soft" -> { tone = ToneGenerator.TONE_PROP_BEEP2; dur = 12 }
                else -> { tone = ToneGenerator.TONE_PROP_BEEP; dur = 34 }
            }
            tg!!.startTone(tone, dur)
        }.getOrDefault(false)
        if (!ok) {
            runCatching {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
            }
        }
    }

    private fun inKeysArea(v: View): Boolean {
        var p: Any? = v.parent
        while (p != null) {
            if (p === keysArea) return true
            p = (p as? View)?.parent
        }
        return false
    }

    private fun hideKeyPreview() {
        previewView?.let { v -> runCatching { overlayLayer?.removeView(v) } }
        previewView = null
    }

    /** مكان العنصر جوه الكيبورد (إحداثيات طبقة الكيبورد نفسها مش الشاشة). */
    private fun rootPoint(v: View): IntArray {
        val out = IntArray(2)
        val r = rootView ?: return out
        val a = IntArray(2)
        val b = IntArray(2)
        runCatching { v.getLocationInWindow(a) }
        runCatching { r.getLocationInWindow(b) }
        out[0] = a[0] - b[0]
        out[1] = a[1] - b[1]
        return out
    }

    /** ٥٫٤٩: فقاعة الحرف فوق المفتاح نفسه (جوه طبقة الكيبورد — فوق مش تحت). */
    private fun showKeyPreview(v: View) {
        val tvKey = v as? TextView ?: return
        val raw = tvKey.text?.toString() ?: return
        val label = if (raw.contains('\n')) raw.substringAfterLast('\n') else raw
        showKeyPreviewLabel(v, label)
    }

    /** ٥٫٥١: فقاعة المعاينة بنص محدد (مثلاً الرقم وقت الضغط المطوّل على حرف عليه رقم). */
    private fun showKeyPreviewLabel(v: View, label: String) {
        if (label.isEmpty() || label.length > 2 || label == " ") return
        val ov = overlayLayer ?: return
        hideKeyPreview()
        val size = KbPrefs.sizeScale(this)
        val bubble = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (night) 0xFF17181C.toInt() else 0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f * size)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            includeFontPadding = false
            isClickable = false
            isFocusable = false
            background = GradientDrawable().apply {
                cornerRadius = px(8f).toFloat()
                setColor(if (night) 0xFFD6DAE0.toInt() else 0xFF2B2D33.toInt())
            }
        }
        val w = px(38f * size)
        val h = px(48f * size)
        val pt = rootPoint(v)
        val rw = rootView?.width ?: resources.displayMetrics.widthPixels
        val x = (pt[0] + (v.width - w) / 2).coerceIn(px(2f), maxOf(px(2f), rw - w - px(2f)))
        val y = (pt[1] - h - px(4f)).coerceAtLeast(px(1f))
        val lp = FrameLayout.LayoutParams(w, h)
        lp.leftMargin = x
        lp.topMargin = y
        ov.addView(bubble, lp)
        previewView = bubble
        handler.removeCallbacks(previewHide)
        handler.postDelayed(previewHide, 450L)
    }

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
        hideKeyPreview()
        hideVariants()
        runCatching { toneGen?.release() }
        toneGen = null
        toneGenKey = ""
        stopVoiceInternal()
        runCatching { KbLearn.flush(this) }
        runCatching { cm?.removePrimaryClipChangedListener(clipListener) }
        cm = null
        runCatching { bg.shutdownNow() }
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    // ------------------------------------------------ ٥٫٤٩: تكبير/تصغير الكيبورد بالسحب على شريط الأدوات
    private var liveScaleNow = 1f

    private inner class KbRoot(ctx: Context) : FrameLayout(ctx) {
        private var downX = 0f
        private var downY = 0f
        private var downTime = 0L
        private var startInToolbar = false
        private var tapEligible = false
        private var swiping = false
        private var baseScale = 1f
        private var lastTapAt = 0L

        private fun toolbarTopBottom(): IntArray? {
            val tr = toolbarRow ?: return null
            if (tr.height <= 0) return null
            val pt = rootPoint(tr)
            return intArrayOf(pt[1], pt[1] + tr.height)
        }

        private fun onToolbarButton(x: Float, y: Float): Boolean {
            val tr = toolbarRow ?: return false
            val a = IntArray(2)
            val b = IntArray(2)
            runCatching { tr.getLocationInWindow(a) }
            runCatching { rootView?.getLocationInWindow(b) }
            val rx = x + b[0] - a[0]
            val ry = y + b[1] - a[1]
            for (i in 0 until tr.childCount) {
                val c = tr.getChildAt(i)
                if (c.isClickable && rx >= c.left && rx <= c.right && ry >= c.top && ry <= c.bottom) return true
            }
            return false
        }

        override fun onTouchEvent(event: MotionEvent): Boolean = true

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            val tb = toolbarTopBottom()
            val inToolbar = tb != null && ev.y >= tb[0] - px(3f) && ev.y <= tb[1] + px(3f)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    downTime = ev.eventTime
                    startInToolbar = inToolbar
                    tapEligible = inToolbar && !onToolbarButton(ev.x, ev.y)
                    swiping = false
                    baseScale = KbPrefs.sizeScale(this@DaftariKeyboardService)
                    liveScaleNow = baseScale
                }
                MotionEvent.ACTION_MOVE -> {
                    if (startInToolbar) {
                        val dy = ev.rawY - downY
                        val dx = ev.rawX - downX
                        if (!swiping && kotlin.math.abs(dy) > px(16f) &&
                            kotlin.math.abs(dy) > kotlin.math.abs(dx)
                        ) {
                            swiping = true
                            tapEligible = false
                            val cancel = MotionEvent.obtain(ev)
                            cancel.action = MotionEvent.ACTION_CANCEL
                            runCatching { super.dispatchTouchEvent(cancel) }
                            cancel.recycle()
                        }
                        if (swiping) {
                            val dp = dy / resources.displayMetrics.density
                            val ns = (baseScale - dp * 0.0028f).coerceIn(0.75f, 1.3f)
                            applyLiveScale(ns)
                            return true
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (swiping) {
                        swiping = false
                        KbPrefs.setSizeScale(this@DaftariKeyboardService, liveScaleNow)
                        ToastCompat.show(
                            this@DaftariKeyboardService,
                            "حجم الكيبورد: " + (liveScaleNow * 100).toInt() + "%"
                        )
                        handler.post { rebuildKeeping(page) }
                        return true
                    }
                    if (tapEligible && startInToolbar) {
                        val quick = ev.eventTime - downTime < 300L &&
                            kotlin.math.abs(ev.rawX - downX) < px(10f) &&
                            kotlin.math.abs(ev.rawY - downY) < px(10f)
                        if (quick) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapAt in 0L..350L) {
                                lastTapAt = 0L
                                resetKbSize()
                            } else {
                                lastTapAt = now
                            }
                        }
                    }
                    tapEligible = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    swiping = false
                    tapEligible = false
                }
            }
            return super.dispatchTouchEvent(ev)
        }
    }

    private fun applyLiveScale(scale: Float) {
        val s = scale.coerceIn(0.75f, 1.3f)
        liveScaleNow = s
        val col = keyboardCol ?: return
        val lp = col.layoutParams ?: return
        lp.height = px(baseDpNow * s)
        col.layoutParams = lp
        col.requestLayout()
    }

    private fun resetKbSize() {
        KbPrefs.resetSize(this)
        ToastCompat.show(this, "حجم الكيبورد: متوسط")
        rebuildKeeping(page)
    }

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
        val requested = keepPage
        keepPage = null
        page = requested ?: "letters"
        shift = false
        capsLock = false
        val scale = KbPrefs.sizeScale(this)
        val suggestOn = KbPrefs.suggestOn(this)
        val clipOn = KbPrefs.clipStrip(this)
        // ٥٫٤٦: الطول زاد ~١ سم عن الافتراضي القديم (262/236 → 325/299)
        // ٥٫٤٦٫١: الشريط السفلي بقى نصف سمكه والشريط العلوي كبر شوية → الكيبورد صغر سنة
        val oldLayoutOn = KbPrefs.oldLayout(this)
        val baseDp = if (suggestOn) {
            if (oldLayoutOn) 302f else 314f
        } else {
            if (oldLayoutOn) 276f else 288f
        }
        baseDpNow = baseDp
        val col = FixedColumn(this, px(baseDp * scale))
        keyboardCol = col
        col.setBackgroundColor(bgColor)
        col.setPadding(px(1.5f), px(2.5f), px(1.5f), px(2.5f))

        clipViews.clear()
        clipTexts.clear()
        echoExpandView = null
        echoExpanded = false
        pasteBtn = null
        clipBtn = null
        histBtn = null
        if (clipOn) {
            val cr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            clipRow = cr
            col.addView(cr, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(21f * scale)))
            buildClipBar(scale)
        } else {
            clipRow = null
        }

        sugViews.clear()
        sugDefaultBg.clear()
        sugHiBg.clear()
        sugList = emptyList()
        if (suggestOn) {
            val sr = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            sugRow = sr
            col.addView(sr, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(23f * scale)))
            buildSuggestBar(scale)
        } else {
            sugRow = null
        }

        toolbarRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        if (capsule) toolbarRow?.setBackgroundColor(toolbarBg)
        col.addView(toolbarRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(34f * scale)))

        keysArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        col.addView(keysArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildToolbar()
        renderKeys()
        refreshClipChips()
        scheduleRefreshSuggestions(60L)
        // ٥٫٤٩: الكيبورد جوه حاوية FrameLayout وفيها طبقة فوق لكل العناصر العائمة (فقاعة الحرف/البدائل/↶↷)
        val root = KbRoot(this)
        root.setBackgroundColor(bgColor)
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val ov = FrameLayout(this).apply {
            isClickable = false
            isFocusable = false
            clipChildren = false
        }
        root.addView(ov, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootView = root
        overlayLayer = ov
        buildVoiceUndoBar(ov)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        page = "letters"
        shift = false
        capsLock = false
        lastLearnedWord = ""
        lastLearnedPos = -1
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
        refreshClipChips()
        scheduleRefreshSuggestions(60L)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopVoiceInternal()
        runCatching { KbLearn.flush(this) }
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        stopVoiceInternal()
        runCatching { KbLearn.flush(this) }
        super.onFinishInput()
    }

    private fun rebuildKeeping(pageName: String) {
        keepPage = pageName
        runCatching { setInputView(onCreateInputView()) }
    }

    // ------------------------------------------------ شريط آخر المنسوخات
    private fun buildClipBar(scale: Float) {
        val row = clipRow ?: return
        row.removeAllViews()
        clipViews.clear()
        for (i in 0 until 3) {
            val tv = TextView(this)
            tv.gravity = Gravity.CENTER_VERTICAL
            tv.setTextColor(textColor)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
            tv.isSingleLine = true
            tv.maxLines = 1
            tv.ellipsize = android.text.TextUtils.TruncateAt.END
            tv.includeFontPadding = false
            tv.setPadding(px(6f), 0, px(6f), 0)
            val bg = GradientDrawable().apply {
                cornerRadius = px(if (capsule) 12f else 5f).toFloat()
                setColor(specialColor)
                if (capsule) setStroke(px(1.1f).coerceAtLeast(1), keyStrokeColor)
            }
            tv.background = RippleDrawable(ColorStateList.valueOf(if (capsule) 0x55FFFFFF else 0x332F6FED), bg, null)
            tv.setOnTouchListener { v, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) doFeedback(v)
                false
            }
            tv.setOnClickListener {
                val idx = i
                if (idx < clipTexts.size) commitClip(clipTexts[idx])
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            val m = px(1f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
            clipViews.add(tv)
        }
        setClipChips(emptyList())
    }

    private fun previewClip(s: String): String {
        val flat = s.replace('\n', ' ').replace('\r', ' ').trim()
        return if (flat.length > 22) flat.take(21) + "…" else flat
    }

    private fun setClipChips(list: List<String>) {
        clipTexts.clear()
        clipTexts.addAll(list)
        for (i in clipViews.indices) {
            val tv = clipViews[i]
            val s = list.getOrNull(i)
            tv.text = if (s != null) "📋 " + previewClip(s) else ""
            tv.isClickable = s != null
        }
    }

    private fun refreshClipChips() {
        if (clipRow == null) return
        bg.execute {
            val recent = runCatching {
                ClipStore.load(this).sortedByDescending { it.time }.take(3).map { it.text }
            }.getOrDefault(emptyList())
            handler.post { if (clipRow != null) setClipChips(recent) }
        }
    }

    private fun commitClip(text: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        learnFromField()
        scheduleRefreshSuggestions(100)
    }

    // ------------------------------------------------ شريط الاقتراحات
    private fun buildSuggestBar(scale: Float) {
        val row = sugRow ?: return
        row.removeAllViews()
        sugViews.clear()
        sugDefaultBg.clear()
        sugHiBg.clear()
        val baseSp = 13f * scale
        val radius = if (capsule) 13f else 6f
        for (i in 0 until 3) {
            val tv = TextView(this)
            tv.gravity = Gravity.CENTER
            tv.setTextColor(if (i == 1) 0xFFFFFFFF.toInt() else textColor)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (i == 1) baseSp + 1.5f else baseSp)
            tv.isSingleLine = true
            tv.maxLines = 1
            tv.ellipsize = android.text.TextUtils.TruncateAt.START
            tv.includeFontPadding = false
            tv.setPadding(px(if (i == 1) 6f else 3f), 0, px(if (i == 1) 6f else 3f), 0)
            // ٥٫٥٣: الخانة الوسطى (i==1) خلفية سودا عادية من غير إطار ومش زرار — والكتابة بيضا واضحة
            val bg = GradientDrawable().apply {
                cornerRadius = px(radius).toFloat()
                if (i == 1) {
                    setColor(0xFF000000.toInt())
                } else {
                    setColor(keyColor)
                    if (capsule) setStroke(px(1.1f).coerceAtLeast(1), keyStrokeColor)
                }
            }
            val hi = GradientDrawable().apply {
                cornerRadius = px(radius).toFloat()
                setColor(if (night || capsule) 0xFF2A4A8A.toInt() else 0xFFCFE0FF.toInt())
            }
            if (i == 1) {
                tv.background = bg
                tv.typeface = android.graphics.Typeface.DEFAULT_BOLD
                tv.isClickable = false
                tv.isFocusable = false
                sugDefaultBg.add(bg)
                sugHiBg.add(bg)
            } else {
                val normal = RippleDrawable(ColorStateList.valueOf(if (capsule) 0x55FFFFFF else 0x332F6FED), bg, null)
                tv.background = normal
                sugDefaultBg.add(normal)
                sugHiBg.add(hi)
                tv.setOnTouchListener { v, ev ->
                    if (ev.action == MotionEvent.ACTION_DOWN) doFeedback(v)
                    false
                }
                tv.setOnClickListener {
                    val sugIdx = if (i == 2) 1 else 0
                    if (sugIdx < sugList.size) applySuggestion(sugList[sugIdx])
                }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            val m = px(1.2f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
            sugViews.add(tv)
        }
    }

    private fun showSuggestions(list: List<KbLearn.Sug>, echo: String = "", expand: Boolean = false) {
        sugList = list
        for (i in sugViews.indices) {
            val tv = sugViews[i]
            if (i == 1) {
                // ٥٫٥٢: الخانة الوسطى = المكتوب بالظبط كلمة بكلمة (تأكيد حي، مش اقتراح)
                tv.text = echo
                tv.setTextColor(0xFFFFFFFF.toInt())
                tv.isClickable = false
                tv.isFocusable = false
                tv.background = sugDefaultBg.getOrNull(1)
                tv.setTypeface(null, android.graphics.Typeface.BOLD)
                continue
            }
            val s = if (i == 0) list.getOrNull(0) else list.getOrNull(1)
            tv.text = s?.word ?: ""
            tv.isClickable = s != null
            val isCorr = i == 0 && s?.correction == true
            tv.background = if (isCorr) sugHiBg.getOrNull(i) else sugDefaultBg.getOrNull(i)
            tv.setTypeface(null, if (isCorr) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        updateEchoExpanded(expand, echo)
    }

    /**
     * ٥٫٥٣: وقت الكتابة خانة المكتوب الوسطى تكبر (خط أكبر) وتاخد مكان التلات أزرار اللي تحتها
     * (لصق / 📋 الحافظة / 🕘 آخر المنسوخات) — والمايك (على يمينهم) يفضل ظاهر دايمًا.
     */
    private fun updateEchoExpanded(expandWanted: Boolean, text: String) {
        val ov = overlayLayer
        val midV: View = sugViews.getOrNull(1) ?: run {
            if (echoExpandView != null) {
                echoExpandView?.let { v -> runCatching { ov?.removeView(v) } }
                echoExpandView = null
                echoExpanded = false
                setEchoCoverHidden(false)
            }
            return
        }
        val srV = sugRow
        val trV = toolbarRow
        val on = expandWanted && text.isNotEmpty() && KbPrefs.echoExpand(this) &&
            ov != null && srV != null && trV != null
        if (!on) {
            if (echoExpandView != null || echoExpanded) {
                echoExpandView?.let { v -> runCatching { ov?.removeView(v) } }
                echoExpandView = null
                echoExpanded = false
                setEchoCoverHidden(false)
            }
            return
        }
        if (midV.width <= 0 || trV!!.height <= 0 || srV!!.width <= 0) return
        val pMid = rootPoint(midV)
        val pPaste = pasteBtn?.let { rootPoint(it) }
        val pHist = histBtn?.let { rootPoint(it) }
        val pSug = rootPoint(srV!!)
        val pTool = rootPoint(trV!!)
        var left = pMid[0]
        var right = pMid[0] + midV.width
        if (pPaste != null && pasteBtn != null) left = minOf(left, pPaste[0])
        if (pHist != null && histBtn != null) right = maxOf(right, pHist[0] + (histBtn?.width ?: 0))
        // ٥٫٥٣: المايك لازم يفضل ظاهر — الصندوق يقف قبل ما يلمسه
        val mic = voiceButton
        if (mic != null && mic.width > 0) {
            val pMic = rootPoint(mic)
            right = minOf(right, pMic[0] - px(1f))
        }
        val top = pSug[1]
        val bottom = pTool[1] + trV!!.height
        val w = (right - left).coerceAtLeast(px(40f))
        val h = (bottom - top).coerceAtLeast(px(30f))
        var tv = echoExpandView
        if (tv == null) {
            val scale = KbPrefs.sizeScale(this)
            tv = TextView(this).apply {
                gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * scale)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                includeFontPadding = false
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.START
                setPadding(px(6f), 0, px(6f), 0)
                isClickable = false
                isFocusable = false
                background = GradientDrawable().apply {
                    cornerRadius = px(10f).toFloat()
                    setColor(0xFF000000.toInt())
                }
            }
            val lp0 = FrameLayout.LayoutParams(w, h)
            lp0.gravity = Gravity.TOP or Gravity.START
            lp0.leftMargin = left
            lp0.topMargin = top
            ov!!.addView(tv, lp0)
            echoExpandView = tv
        }
        tv.text = text
        val lp = tv.layoutParams as FrameLayout.LayoutParams
        lp.width = w
        lp.height = h
        lp.leftMargin = left
        lp.topMargin = top
        lp.gravity = Gravity.TOP or Gravity.START
        tv.layoutParams = lp
        tv.visibility = View.VISIBLE
        tv.bringToFront()
        echoExpanded = true
        setEchoCoverHidden(true)
    }

    private fun setEchoCoverHidden(hidden: Boolean) {
        for (b in listOf(pasteBtn, clipBtn, histBtn)) {
            val v = b ?: continue
            v.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
            v.isEnabled = !hidden
        }
    }

    private val wordRegex = Regex("[\\p{L}\\p{M}\\u0640'’]+")

    private fun applySuggestion(s: KbLearn.Sug) {
        val ic = currentInputConnection ?: return
        if (s.complete || s.correction) {
            val before = textBeforeCursor(ic)
            val matches = wordRegex.findAll(before.takeLast(80)).toList()
            val last = matches.lastOrNull()
            val cur = if (last != null && last.range.last == before.length - 1) last.value else ""
            if (cur.isNotEmpty()) ic.deleteSurroundingText(cur.length, 0)
        }
        ic.commitText(s.word + " ", 1)
        learnFromField()
        scheduleRefreshSuggestions(60)
    }

    private fun textBeforeCursor(ic: android.view.inputmethod.InputConnection): String {
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return ""
        val t = et.text?.toString() ?: return ""
        val sel = et.selectionStart.coerceIn(0, t.length)
        return t.substring(0, sel)
    }

    private fun learnFromField() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return
        val t = et.text?.toString() ?: return
        val sel = et.selectionStart.coerceIn(0, t.length)
        val before = t.substring(0, sel)
        val matches = wordRegex.findAll(before.takeLast(400)).toList()
        val last = matches.lastOrNull()?.value ?: return
        if (last == lastLearnedWord && sel == lastLearnedPos) return
        lastLearnedWord = last
        lastLearnedPos = sel
        val lng = lang
        bg.execute {
            runCatching {
                KbLearn.learnWord(this, lng, last)
                KbLearn.maybeFlush(this)
            }
        }
    }

    private fun scheduleRefreshSuggestions(delay: Long = 90L) {
        handler.removeCallbacks(refreshRunnable)
        handler.postDelayed(refreshRunnable, delay)
    }

    private fun doRefreshSuggestions() {
        if (sugRow == null) return
        if (!KbPrefs.suggestOn(this) || page != "letters") {
            showSuggestions(emptyList(), "")
            return
        }
        val ic = currentInputConnection
        if (ic == null) {
            showSuggestions(emptyList(), "")
            return
        }
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        val t = et?.text?.toString()
        if (et == null || t == null) {
            showSuggestions(emptyList(), "")
            return
        }
        val sel = et.selectionStart.coerceIn(0, t.length)
        val tail = t.substring(maxOf(0, sel - 400), sel)
        val matches = wordRegex.findAll(tail).toList()
        var current = ""
        var tokens: List<String> = emptyList()
        if (matches.isNotEmpty()) {
            val all = matches.map { it.value }
            val last = matches.last()
            if (last.range.last == tail.length - 1) {
                current = last.value
                tokens = all.dropLast(1)
            } else {
                tokens = all
            }
        }
        // ٥٫٥٣: لو مفيش كلمة جارية، اعرض آخر كلمة اتكتبت (المكتوب بالظبط حتى بعد المسافة)
        val echo = if (current.isNotEmpty()) current else (tokens.lastOrNull() ?: "")
        val expandNow = echo.isNotEmpty()
        val lng = lang
        val key = lng + "|" + tokens.takeLast(3).joinToString(" ") + "|" + current
        val cached = synchronized(sugCache) { sugCache[key] }
        if (cached != null) {
            showSuggestions(cached, echo, expandNow)
            return
        }
        val gen = ++sugGen
        val toks = tokens.takeLast(3)
        val echoNow = echo
        val expandFlag = expandNow
        bg.execute {
            val res = runCatching { KbLearn.suggest(this, lng, toks, current) }.getOrDefault(emptyList())
            handler.post {
                if (gen == sugGen && page == "letters" && lang == lng) {
                    synchronized(sugCache) { sugCache[key] = res }
                    showSuggestions(res, echoNow, expandFlag)
                }
            }
        }
    }

    // ------------------------------------------------ شريط الأدوات
    private fun buildToolbar() {
        val row = toolbarRow ?: return
        row.removeAllViews()
        val scale = KbPrefs.sizeScale(this)
        val baseSp = 12f * scale

        fun add(label: String, weight: Float, special: Boolean, desc: String, action: () -> Unit): TextView {
            val tv = makeKeyView(label, special, baseSp)
            tv.contentDescription = desc
            tv.setOnClickListener { action() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
            val m = px(1.1f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
            return tv
        }

        add("☰", 0.85f, true, "القايمة") {
            page = if (page == "menu") "letters" else "menu"
            renderKeys()
        }
        add("☑", 0.8f, true, "تحديد الكل") { selectAll() }
        // ٥٫٥٣: نسخ ولصق بقوا رمزين أصغر (٣/٤ الحجم) من غير كلام — المساحة راحت لعرض المكتوب
        add("❐", 0.72f, true, "نسخ") { copySelection() }
        pasteBtn = add("📥", 0.72f, true, "لصق") { pasteFromClipboard() }
        clipBtn = add("📋", 0.8f, true, "حافظة النصوص") { openClipboardScreen() }
        // ٥٫٤٧ + ٥٫٥٣: زر شريط آخر ٣ منسوخات راح مكان 🎤 القديم، و🎤 راح مكان 🕘 (ظاهر دايمًا وبعيد عن خانة المكتوب)
        val stripBtn = add("🕘", 0.8f, true, "إظهار أو إخفاء شريط آخر المنسوخات") {
            val on = !KbPrefs.clipStrip(this)
            KbPrefs.setClipStrip(this, on)
            ToastCompat.show(this, if (on) "شريط آخر المنسوخات ظهر" else "اتخفى شريط آخر المنسوخات")
            rebuildKeeping(page)
        }
        stripBtn.alpha = if (KbPrefs.clipStrip(this)) 1f else 0.45f
        histBtn = stripBtn
        voiceButton = add(if (voiceActive) "⏹" else "🎤", 0.8f, true, "كتابة بالصوت") { toggleVoice() }
        add("🗑", 0.8f, true, "مسح الكل") { clearAll() }
        // ٥٫٤٩: مقبض صغير في آخر شريط الأدوات — سحب لفوق/تحت يكبّر ويصغّر الكيبورد، ودوسة مزدوجة للوسط
        val grip = makeKeyView("↕", true, baseSp * 0.9f)
        grip.contentDescription = "تكبير وتصغير الكيبورد — اسحب لفوق أو لتحت، ودوسة مزدوجة للوسط"
        grip.isClickable = false
        val glp = LinearLayout.LayoutParams(px(18f), ViewGroup.LayoutParams.MATCH_PARENT)
        val gm = px(1.1f)
        glp.setMargins(gm, gm, gm, gm)
        row.addView(grip, glp)
    }

    private fun updateVoiceButton() {
        voiceButton?.text = if (voiceActive) "⏹" else "🎤"
        handler.removeCallbacks(micPulse)
        voiceButton?.alpha = 1f
        if (voiceActive && speech != null) handler.postDelayed(micPulse, 300L)
        updateVoiceUndoButtons()
    }

    // ------------------------------------------------ ٥٫٤٩: ↶ ↷ وقت المايك بس
    private fun buildVoiceUndoBar(ov: FrameLayout) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            visibility = if (voiceActive) View.VISIBLE else View.GONE
        }
        fun btn(t: String, desc: String, action: () -> Unit): TextView {
            val tv = TextView(this).apply {
                text = t
                gravity = Gravity.CENTER
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                includeFontPadding = false
                isClickable = true
                contentDescription = desc
                background = RippleDrawable(
                    ColorStateList.valueOf(0x332F6FED),
                    GradientDrawable().apply {
                        cornerRadius = px(7f).toFloat()
                        setColor(specialColor)
                        setStroke(px(1f), 0x5535534A)
                    },
                    null
                )
                setOnClickListener { action() }
            }
            val lp = LinearLayout.LayoutParams(px(34f), px(28f))
            val m = px(2f)
            lp.setMargins(m, m, m, m)
            bar.addView(tv, lp)
            return tv
        }
        voiceUndoBtn = btn("↶", "تراجع عن آخر جزء اتكتب بالصوت") { undoVoice() }
        voiceRedoBtn = btn("↷", "إعادة اللي اتراجع عنه") { redoVoice() }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.gravity = Gravity.TOP or Gravity.END
        lp.topMargin = px(2f)
        lp.rightMargin = px(2f)
        ov.addView(bar, lp)
        voiceUndoBar = bar
        updateVoiceUndoButtons()
    }

    private fun updateVoiceUndoButtons() {
        val bar = voiceUndoBar ?: return
        bar.visibility = if (voiceActive) View.VISIBLE else View.GONE
        voiceUndoBtn?.alpha = if (voiceUndoStack.isNotEmpty()) 1f else 0.35f
        voiceRedoBtn?.alpha = if (voiceRedoStack.isNotEmpty()) 1f else 0.35f
    }

    private fun undoVoice() {
        if (voiceUndoStack.isEmpty()) return
        val ic = currentInputConnection ?: return
        if (voiceComposing.isNotEmpty()) {
            runCatching { ic.finishComposingText() }
            voiceComposing = ""
            voiceLastPartial = ""
        }
        val last = voiceUndoStack.removeAt(voiceUndoStack.size - 1)
        val before = textBeforeCursor(ic)
        if (last.isNotEmpty() && before.endsWith(last)) {
            runCatching { ic.deleteSurroundingText(last.length, 0) }
        } else {
            deleteLastWord()
        }
        voiceRedoStack.add(last)
        updateVoiceUndoButtons()
    }

    private fun redoVoice() {
        if (voiceRedoStack.isEmpty()) return
        val ic = currentInputConnection ?: return
        val t = voiceRedoStack.removeAt(voiceRedoStack.size - 1)
        runCatching { ic.commitText(t, 1) }
        voiceUndoStack.add(t)
        updateVoiceUndoButtons()
    }

    // ------------------------------------------------ المفاتيح
    private data class KeySpec(
        val label: String,
        val output: String = label,
        val weight: Float = 1f,
        val special: Boolean = false,
        val action: (() -> Unit)? = null,
        val repeatAction: (() -> Unit)? = null,
        val longOutput: String? = null,
        val longAction: (() -> Unit)? = null,
        val role: String = "",
        val badge: String? = null,
        val longNum: String? = null,
        val variants: List<String>? = null
    )

    /**
     * ٥٫٤٩: الرقم بيتكتب جوه نص المفتاح نفسه بسطر صغير فوق الحرف — نص حقيقي من TextView
     * (مضمون يظهر، مش رسم فوق الـView). الرقم رمادي صغير (~٦٢٪ من حجم الحرف) والحرف تحته.
     */
    private inner class BadgeTextView(ctx: Context) : TextView(ctx) {
        var badge: String? = null

        fun applyBadge(label: String, badgeText: String?) {
            badge = badgeText
            if (badgeText.isNullOrEmpty()) {
                text = label
                isSingleLine = true
                maxLines = 1
                setLineSpacing(0f, 1f)
            } else {
                val ss = android.text.SpannableStringBuilder()
                ss.append(badgeText)
                ss.setSpan(
                    android.text.style.RelativeSizeSpan(0.62f),
                    0, badgeText.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                ss.setSpan(
                    android.text.style.ForegroundColorSpan(badgeColor),
                    0, badgeText.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                ss.append("\n")
                ss.append(label)
                text = ss
                isSingleLine = false
                maxLines = 2
                setLineSpacing(-px(2f).toFloat(), 1f)
            }
            gravity = Gravity.CENTER
            setPadding(px(1f), 0, px(1f), 0)
        }
    }

    private fun makeKeyView(label: String, special: Boolean, baseSp: Float, shrink: Boolean = false): TextView {
        val factor = when {
            label.length > 12 -> 0.55f
            label.length > 6 -> 0.72f
            label.length > 3 -> 0.86f
            else -> 1f
        }
        val isCapsule = capsule
        val tv = BadgeTextView(this)
        tv.text = label
        tv.gravity = Gravity.CENTER
        tv.setTextColor(textColor)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp * factor)
        tv.typeface = if (isCapsule) android.graphics.Typeface.DEFAULT_BOLD
        else android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        tv.isSingleLine = true
        tv.maxLines = 1
        tv.includeFontPadding = false
        tv.setPadding(px(1f), 0, px(1f), 0)
        val bg = GradientDrawable().apply {
            // ٥٫٥٢: الجديد = كبسول بحواف دائرية وإطار رمادي فاتح رفيع، والقديم = حواف ٦dp
            cornerRadius = px(if (isCapsule) 16f else 6f).toFloat()
            setColor(if (special) specialColor else keyColor)
            if (isCapsule) setStroke(px(1.1f).coerceAtLeast(1), keyStrokeColor)
        }
        val ripple = RippleDrawable(
            ColorStateList.valueOf(if (isCapsule) 0x55FFFFFF else 0x332F6FED), bg, null
        )
        // ٥٫٥٣: في ثيم الكبسول الشكل يرسم أصغر شوية (مسافات أوسع) — اللمس على الخلية كاملة زي ما هي
        tv.background = if (isCapsule && shrink && KbPrefs.wideGaps(this@DaftariKeyboardService)) {
            val h = px(2.2f)
            val v = px(2.7f)
            android.graphics.drawable.InsetDrawable(ripple, h, v, h, v)
        } else ripple
        tv.isClickable = true
        tv.isFocusable = false
        tv.setOnTouchListener { v, ev ->
            if (ev.action == MotionEvent.ACTION_DOWN) doFeedback(v)
            false
        }
        return tv
    }

    private fun attachRepeat(
        tv: TextView,
        onTap: (() -> Unit)?,
        onRepeat: () -> Unit,
        swipeLeft: (() -> Unit)? = null
    ) {
        var downX = 0f
        var repeating = false
        var swiped = false
        val r = object : Runnable {
            override fun run() {
                repeating = true
                onRepeat()
                handler.postDelayed(this, 45L)
            }
        }
        tv.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    doFeedback(v)
                    downX = ev.rawX
                    repeating = false
                    swiped = false
                    handler.postDelayed(r, 300L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (swipeLeft != null && !swiped && !repeating && ev.rawX - downX < -px(28f)) {
                        swiped = true
                        handler.removeCallbacks(r)
                        swipeLeft.invoke()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(r)
                    if (!repeating && !swiped) onTap?.invoke()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(r)
                    true
                }
                else -> false
            }
        }
    }

    private fun cancelPendingBack() {
        pendingBackWord?.let { handler.removeCallbacks(it) }
        pendingBackWord = null
    }

    private fun attachBack(tv: TextView) {
        var repeating = false
        var consumed = false
        // ٥٫٥٠: الوضع الافتراضي auto — المسح كلمة كلمة وقت الكتابة بالصوت بس، وغير كده حرف حرف
        val wordMode = {
            when (KbPrefs.backMode(this)) {
                "word" -> true
                "char" -> false
                else -> voiceActive
            }
        }
        val repeatRun = object : Runnable {
            override fun run() {
                repeating = true
                backspace()
                handler.postDelayed(this, 45L)
            }
        }
        tv.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    doFeedback(v)
                    repeating = false
                    consumed = false
                    val pending = pendingBackWord
                    if (wordMode() && pending != null) {
                        handler.removeCallbacks(pending)
                        pendingBackWord = null
                        consumed = true
                        backspace()
                    }
                    handler.postDelayed(repeatRun, 300L)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(repeatRun)
                    if (!repeating) {
                        if (consumed) {
                            consumed = false
                        } else if (wordMode()) {
                            val r = Runnable {
                                pendingBackWord = null
                                deleteLastWord()
                            }
                            pendingBackWord = r
                            handler.postDelayed(r, 260L)
                        } else {
                            backspace()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(repeatRun)
                    cancelPendingBack()
                    true
                }
                else -> false
            }
        }
    }

    private fun attachSpace(tv: TextView) {
        var downX = 0f
        var lastX = 0f
        var lastTapAt = 0L
        var cursorMode = false
        var swiped = false
        val enterCursor = object : Runnable {
            override fun run() {
                if (swiped) return
                cursorMode = true
                lastX = downX
                runCatching { tv.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
            }
        }
        tv.setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    doFeedback(v)
                    downX = ev.rawX
                    lastX = ev.rawX
                    cursorMode = false
                    swiped = false
                    handler.postDelayed(enterCursor, 320L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (cursorMode) {
                        val step = px(7f).coerceAtLeast(1)
                        val dx = ev.rawX - lastX
                        val steps = (dx / step).toInt()
                        if (steps != 0) {
                            moveCursor(steps)
                            lastX += steps * step
                        }
                    } else if (!swiped && kotlin.math.abs(ev.rawX - downX) > px(34f)) {
                        // ٥٫٤٨: سحب يمين أو شمال على المسافة = تبديل اللغة (ar → en → fr → ar)
                        swiped = true
                        handler.removeCallbacks(enterCursor)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(enterCursor)
                    if (swiped) {
                        swiped = false
                        cycleLang()
                    } else if (!cursorMode) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapAt in 0L..300L) {
                            lastTapAt = 0L
                            doubleTapSpace()
                        } else {
                            lastTapAt = now
                            commitKey(" ")
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(enterCursor)
                    swiped = false
                    true
                }
                else -> false
            }
        }
    }

    private fun buildRow(area: LinearLayout, specs: List<KeySpec>, rowWeight: Float, baseSp: Float) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        for (spec in specs) {
            val tv = makeKeyView(spec.label, spec.special, baseSp, shrink = true)
            if (tv is BadgeTextView) {
                if (spec.badge != null || spec.label.isNotEmpty()) tv.applyBadge(spec.label, spec.badge)
            }
            when {
                spec.role == "back" -> attachBack(tv)
                spec.role == "space" -> attachSpace(tv)
                spec.role == "period" -> {
                    tv.setOnClickListener { commitPeriod() }
                    tv.setOnLongClickListener { page = "punct"; renderKeys(); true }
                }
                spec.repeatAction != null -> attachRepeat(tv, spec.action, { spec.repeatAction.invoke() })
                spec.longOutput != null -> {
                    tv.setOnClickListener { commitKey(spec.output) }
                    tv.setOnLongClickListener { commitKey(spec.longOutput); true }
                }
                spec.longAction != null -> {
                    tv.setOnClickListener { spec.action?.invoke() ?: commitKey(spec.output) }
                    tv.setOnLongClickListener { spec.longAction.invoke(); true }
                }
                spec.variants != null || spec.longNum != null -> {
                    val options = ArrayList<String>()
                    spec.variants?.let { options.addAll(it) }
                    spec.longNum?.let { n -> if (!options.contains(n)) options.add(n) }
                    if (options.isEmpty()) {
                        tv.setOnClickListener { spec.action?.invoke() ?: commitKey(spec.output) }
                    } else {
                        attachVariantKey(tv, options) { spec.action?.invoke() ?: commitKey(spec.output) }
                    }
                }
                else -> tv.setOnClickListener { spec.action?.invoke() ?: commitKey(spec.output) }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, spec.weight)
            val m = px(1.4f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
        }
        area.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, rowWeight))
    }

    /** ٥٫٤٩: قايمة البدائل فوق المفتاح نفسه + السحب عليها بالإصبع يختار والمعاينة تتعلّم — زي سامسونج. */
    private fun optionBg(selected: Boolean): GradientDrawable = GradientDrawable().apply {
        // ٥٫٥٣: قايمة البدائل بخلفية رمادية غامقة وحروف بيضا وتظليل أزرق واضح للاختيار
        cornerRadius = px(8f).toFloat()
        setColor(if (selected) 0xFF3F72D6.toInt() else 0xFF3A3F46.toInt())
        setStroke(
            px(if (selected) 1.8f else 1f).coerceAtLeast(1),
            if (selected) 0xFF9CC0FF.toInt() else 0xFF6E7681.toInt()
        )
    }

    private fun hideVariants() {
        variantsView?.let { v -> runCatching { overlayLayer?.removeView(v) } }
        variantsView = null
        variantsOptions = emptyList()
    }

    private fun updateVariantsHighlight() {
        val row = variantsView ?: return
        for (i in 0 until row.childCount) {
            row.getChildAt(i).background = optionBg(i == variantsSel)
        }
    }

    private fun variantsSelectAt(rawX: Float) {
        val row = variantsView ?: return
        for (i in 0 until row.childCount) {
            val c = row.getChildAt(i)
            val loc = IntArray(2)
            runCatching { c.getLocationOnScreen(loc) }
            if (rawX >= loc[0] && rawX < loc[0] + c.width) {
                if (variantsSel != i) {
                    variantsSel = i
                    updateVariantsHighlight()
                }
                return
            }
        }
    }

    private fun showVariantsOverlay(anchor: View, options: List<String>) {
        val ov = overlayLayer ?: return
        hideVariants()
        variantsOptions = options
        variantsSel = 0
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable().apply {
                cornerRadius = px(11f).toFloat()
                setColor(0xFF23262B.toInt())
                setStroke(px(1.2f).coerceAtLeast(1), 0xFF6E7681.toInt())
            }
            setPadding(px(4f), px(4f), px(4f), px(4f))
        }
        val scale = KbPrefs.sizeScale(this)
        val optW = px(46f)
        val optH = px(52f)
        for ((i, opt) in options.withIndex()) {
            val tv = TextView(this).apply {
                text = opt
                gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f * scale)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                includeFontPadding = false
                isClickable = false
                background = optionBg(i == 0)
            }
            val lp = LinearLayout.LayoutParams(optW, optH)
            val m = px(1.5f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
        }
        row.measure(
            View.MeasureSpec.makeMeasureSpec(Math.min(resources.displayMetrics.widthPixels, px(420f)), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(px(120f), View.MeasureSpec.AT_MOST)
        )
        val pw = row.measuredWidth
        val ph = row.measuredHeight
        val pt = rootPoint(anchor)
        val rw = rootView?.width ?: resources.displayMetrics.widthPixels
        val x = (pt[0] + (anchor.width - pw) / 2).coerceIn(px(2f), maxOf(px(2f), rw - pw - px(2f)))
        val y = (pt[1] - ph - px(4f)).coerceAtLeast(px(1f))
        val lp = FrameLayout.LayoutParams(pw, ph)
        lp.leftMargin = x
        lp.topMargin = y
        ov.addView(row, lp)
        variantsView = row
    }

    /** ٥٫٤٩: الضغط المطوّل بيفتح البدائل فوق المفتاح؛ تسيب صباعك على واحدة تكتبها؛ سحب = اختيار. */
    private fun attachVariantKey(tv: TextView, options: List<String>, onTap: () -> Unit) {
        var popupShown = false
        var consumed = false
        val hold = Runnable {
            if (options.size == 1) {
                consumed = true
                showKeyPreviewLabel(tv, options[0])
                commitKey(options[0])
            } else {
                popupShown = true
                showVariantsOverlay(tv, options)
            }
        }
        tv.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    doFeedback(v)
                    popupShown = false
                    consumed = false
                    handler.removeCallbacks(hold)
                    handler.postDelayed(hold, 280L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (popupShown) variantsSelectAt(ev.rawX)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(hold)
                    if (popupShown) {
                        val sel = options.getOrNull(variantsSel) ?: options[0]
                        hideVariants()
                        commitKey(sel)
                    } else if (!consumed) {
                        onTap()
                    }
                    popupShown = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(hold)
                    hideVariants()
                    popupShown = false
                    true
                }
                else -> false
            }
        }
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
        val oldLayout = KbPrefs.oldLayout(this)

        when (page) {
            "menu" -> renderMenu(area, scale)
            "settings" -> renderSettings(area, scale)
            "symbols" -> renderSymbols(area, scale, letterSp, specialSp)
            "emoji" -> renderEmoji(area, scale)
            "punct" -> renderPunct(area, scale, letterSp, specialSp)
            else -> {
                // ٥٫٤٧: شيلنا صف الأرقام الثابت — الأرقام الصغيرة بقت في ركن الصف العلوي للحروف
                // والضغط المطوّل على الحرف يكتب الرقم اللي جواه (١–٠ عربي / 1–0 إنجليزي وفرنسي)
                val nums = numberKeys()
                val rows = if (oldLayout) letterRows3() else letterRows4()
                val upper = shift || capsLock || autoUpper()
                displayingUpper = upper
                val isShiftRow = lang == "ar" && shift
                for ((idx, r) in rows.withIndex()) {
                    val topRowWithNums = idx == 0 && !isShiftRow
                    if (idx == rows.size - 1) {
                        val specs = ArrayList<KeySpec>()
                        specs.add(
                            KeySpec(
                                if (capsLock) "⇪" else "⇧",
                                weight = 1.2f,
                                special = true,
                                action = { toggleShift() },
                                longAction = { toggleCapsLock() }
                            )
                        )
                        for ((ci, c) in r.withIndex()) {
                            val num = if (topRowWithNums && ci < nums.size) nums[ci] else null
                            val variants = if (lang == "ar" && !shift) AR_VARIANTS[c] else null
                            specs.add(
                                KeySpec(
                                    displayChar(c, upper),
                                    weight = 1f,
                                    badge = num,
                                    longNum = num,
                                    variants = variants
                                )
                            )
                        }
                        specs.add(KeySpec("⌫", weight = 1.5f, special = true, role = "back"))
                        buildRow(area, specs, 1f, letterSp)
                    } else {
                        buildRow(
                            area,
                            r.mapIndexed { ci, c ->
                                val num = if (topRowWithNums && ci < nums.size) nums[ci] else null
                                val variants = if (lang == "ar" && !shift) AR_VARIANTS[c] else null
                                KeySpec(
                                    displayChar(c, upper),
                                    weight = 1f,
                                    badge = num,
                                    longNum = num,
                                    variants = variants
                                )
                            },
                            1f,
                            letterSp
                        )
                    }
                }
                // ٥٫٤٦٫١: الشريط السفلي (المسافة واللي جنبها) نصف سمكه في الوضعين
                buildRow(area, lettersBottomRow(), if (oldLayout) 0.62f else 0.45f, specialSp)
            }
        }
    }

    private fun displayChar(c: String, upper: Boolean = shift): String {
        if (lang == "ar") return c
        return if (upper) c.uppercase() else c.lowercase()
    }

    private fun letterRows3(): List<List<String>> {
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
                else listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د", "ذ"),
                listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
                listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
            )
        }
        return listOf(r1, r2, r3)
    }

    // ٥٫٤٦: توزيعة الحروف على ٤ صفوف — كل الـ٢٨ حرف + ة ى ء ئ ؤ لا (ذ اتضافت)
    private fun letterRows4(): List<List<String>> {
        // ٥٫٤٧: الصف العلوي بقى ١٠ حروف في كل اللغات عشان كل رقم (١–٠ / 1–0) يبقى على حرف
        if (lang == "en") return listOf(
            "qwertyuiop".map { it.toString() },
            "asdfgh".map { it.toString() },
            "jklzxc".map { it.toString() },
            "vbnm'".map { it.toString() }
        )
        if (lang == "fr") return listOf(
            "azertyuiop".map { it.toString() },
            "qsdfgh".map { it.toString() },
            "jklmwx".map { it.toString() },
            "cvbn'".map { it.toString() }
        )
        return if (shift) listOf(
            listOf("َ", "ُ", "ِ", "ً", "ٌ", "ٍ", "ّ", "ْ", "ـ"),
            listOf("ح", "ج", "د", "ذ", "ش", "س", "ي", "ب", "ل"),
            listOf("ا", "ت", "ن", "م", "ك", "ط", "ئ", "ء"),
            listOf("ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
        ) else listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح"),
            listOf("ج", "د", "ذ", "ش", "س", "ي", "ب", "ل"),
            listOf("ا", "ت", "ن", "م", "ك", "ط", "ئ", "ء"),
            listOf("ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
        )
    }

    private fun lettersBottomRow(): List<KeySpec> {
        val q = if (lang == "ar") "؟١٢٣" else "123"
        return listOf(
            KeySpec(q, weight = 1.15f, special = true, action = { page = "symbols"; renderKeys() }),
            KeySpec("🌐", weight = 0.85f, special = true, action = { cycleLang() }),
            KeySpec(
                "😊", weight = 0.85f, special = true,
                action = { commitKey(if (lang == "ar") "،" else ",") },
                longAction = { page = "emoji"; renderKeys() }
            ),
            KeySpec(" ", output = " ", weight = 2.55f, role = "space"),
            KeySpec(".", weight = 0.85f, role = "period"),
            KeySpec("◀", weight = 0.72f, special = true, action = { moveCursor(-1) }, repeatAction = { moveCursor(-1) }),
            KeySpec("▶", weight = 0.72f, special = true, action = { moveCursor(1) }, repeatAction = { moveCursor(1) }),
            KeySpec(enterLabel, weight = 1.15f, special = true, action = { doEnter() })
        )
    }

    private fun renderSymbols(area: LinearLayout, scale: Float, letterSp: Float, specialSp: Float) {
        // ٥٫٤٩: صف العمليات الأساسية فوق (أكبر شوية ومجمّع في مكان واضح)
        buildRow(area, MATH_ROW.map { KeySpec(it, weight = 1f, special = true) }, 1.05f, 18.5f * scale)
        buildRow(area, numberKeys().map { KeySpec(it, weight = 1f) }, 0.82f, letterSp)
        for (r in SYMBOL_ROWS) {
            buildRow(area, r.map { KeySpec(it, weight = 1f) }, 1f, letterSp)
        }
        buildRow(
            area,
            listOf(
                KeySpec("◀", weight = 1f, special = true, action = { moveCursor(-1) }, repeatAction = { moveCursor(-1) }),
                KeySpec("▲", weight = 1f, special = true, action = { moveCursorVertical(-1) }, repeatAction = { moveCursorVertical(-1) }),
                KeySpec("▼", weight = 1f, special = true, action = { moveCursorVertical(1) }, repeatAction = { moveCursorVertical(1) }),
                KeySpec("▶", weight = 1f, special = true, action = { moveCursor(1) }, repeatAction = { moveCursor(1) })
            ),
            0.95f,
            specialSp
        )
        val back = if (lang == "ar") "؟١٢٣" else "ABC"
        buildRow(
            area,
            listOf(
                KeySpec(back, weight = 1.2f, special = true, action = { page = "letters"; renderKeys() }),
                KeySpec("🌐", weight = 0.85f, special = true, action = { cycleLang() }),
                KeySpec(" ", output = " ", weight = 2.8f, role = "space"),
                KeySpec("⌫", weight = 1.2f, special = true, role = "back"),
                KeySpec(enterLabel, weight = 1.2f, special = true, action = { doEnter() })
            ),
            1.1f,
            specialSp
        )
    }

    private fun renderEmoji(area: LinearLayout, scale: Float) {
        val catSp = 14f * scale
        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        for ((i, c) in EMOJI_CATS.withIndex()) {
            val tv = makeKeyView(c.first, i == emojiCat, catSp)
            tv.setOnClickListener { emojiCat = i; renderKeys() }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            val m = px(1.2f)
            lp.setMargins(m, m, m, m)
            catRow.addView(tv, lp)
        }
        area.addView(catRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f))
        val list = EMOJI_CATS.getOrNull(emojiCat)?.second ?: emptyList()
        var idx = 0
        while (idx < list.size) {
            val chunk = ArrayList<String>()
            var j = idx
            while (j < minOf(idx + 8, list.size)) {
                chunk.add(list[j])
                j++
            }
            while (chunk.size < 8) chunk.add("")
            buildRow(
                area,
                chunk.map { e ->
                    if (e.isEmpty()) KeySpec("", weight = 1f, action = {})
                    else KeySpec(e, weight = 1f, action = { commitEmoji(e) })
                },
                1f,
                20f * scale
            )
            idx += 8
        }
        buildRow(
            area,
            listOf(
                KeySpec("ABC", weight = 1.3f, special = true, action = { page = "letters"; renderKeys() }),
                KeySpec(" ", output = " ", weight = 3f, role = "space"),
                KeySpec("⌫", weight = 1.3f, special = true, role = "back"),
                KeySpec(enterLabel, weight = 1.3f, special = true, action = { doEnter() })
            ),
            1.05f,
            12.5f * scale
        )
    }

    private fun commitEmoji(e: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(e, 1)
        scheduleRefreshSuggestions(120)
    }

    private fun renderPunct(area: LinearLayout, scale: Float, letterSp: Float, specialSp: Float) {
        val rows = listOf(
            listOf("؟", "?", "!", "،", "؛", ":", "-"),
            listOf("\"", "'", "…", "(", ")", "/"),
            listOf("٫", "٬", "°", "=", "+", "*")
        )
        val sp = 18f * scale
        for (r in rows) {
            buildRow(area, r.map { s -> KeySpec(s, weight = 1f, action = { commitPunctThenBack(s) }) }, 1f, sp)
        }
        buildRow(
            area,
            listOf(KeySpec("↩ رجوع للحروف", weight = 1f, special = true, action = { page = "letters"; renderKeys() })),
            1f,
            specialSp
        )
    }

    private fun commitPunctThenBack(s: String) {
        val ic = currentInputConnection ?: return
        ic.commitText(s, 1)
        page = "letters"
        learnFromField()
        renderKeys()
        scheduleRefreshSuggestions(80)
    }

    private fun renderMenu(area: LinearLayout, scale: Float) {
        val sp = 13.5f * scale
        buildRow(
            area,
            listOf(
                KeySpec("⚙ إعدادات كيبورد دفتري", weight = 1f, special = true, action = { page = "settings"; renderKeys() }),
                KeySpec("📋 حافظة النصوص", weight = 1f, special = true, action = { openClipboardScreen() })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("⌨ الرموز", weight = 1f, special = true, action = { page = "symbols"; renderKeys() }),
                KeySpec("🌐 اختيار الكيبورد", weight = 1f, special = true, action = { openPicker() })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("🎤 كتابة بالصوت", weight = 1f, special = true, action = { toggleVoice() }),
                KeySpec("🗑 مسح الكل", weight = 1f, special = true, action = { clearAll() })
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
                KeySpec("▲ أعلى", weight = 1f, special = true, action = { moveCursorVertical(-1) }),
                KeySpec("▼ أسفل", weight = 1f, special = true, action = { moveCursorVertical(1) })
            ),
            1f, sp
        )
        buildRow(
            area,
            listOf(
                KeySpec("↩ رجوع للحروف", weight = 1f, special = true, action = { page = "letters"; renderKeys() }),
                KeySpec("⚙ إعدادات دفتري", weight = 1f, special = true, action = { openDaftariSettings() })
            ),
            0.9f, sp
        )
    }

    private fun renderSettings(area: LinearLayout, scale: Float) {
        val scroll = android.widget.ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        scroll.addView(col)
        fun row(label: String, action: () -> Unit) {
            val tv = makeKeyView(label, false, 13f * scale)
            tv.contentDescription = label
            tv.setOnClickListener { action() }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(38f * scale))
            val m = px(1.5f)
            lp.setMargins(m, m, m, m)
            col.addView(tv, lp)
        }
        fun toggleRow(label: String, on: Boolean, setter: (Boolean) -> Unit) {
            row(label + ": " + if (on) "مفعّل ✓" else "مقفول") {
                setter(!on)
                renderKeys()
            }
        }
        row(
            "🎤 إذن المايك: " +
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) "مسموح ✓" else "اضغط للسماح"
        ) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                ToastCompat.show(this, "المايك مسموح ✓")
            } else {
                KbVoicePerm.onResult = { g ->
                    handler.post {
                        ToastCompat.show(
                            this@DaftariKeyboardService,
                            if (g) "المايك مسموح ✓ — دوس 🎤 واتكلم" else "المايك لسه مش مسموح",
                            !g
                        )
                        renderKeys()
                    }
                }
                KbVoicePerm.ask(this)
            }
        }
        row("↩ رجوع للحروف") { page = "letters"; renderKeys() }
        row(
            "حجم الكيبورد: " + when (KbPrefs.height(this)) {
                "small" -> "صغير"
                "large" -> "كبير"
                else -> "متوسط"
            }
        ) {
            val next = when (KbPrefs.height(this)) {
                "small" -> "med"
                "med" -> "large"
                else -> "small"
            }
            KbPrefs.setHeight(this, next)
            rebuildKeeping("settings")
        }
        row(
            "شكل الكيبورد: " + if (KbPrefs.keyTheme(this) == "classic") "الكلاسيكي"
            else "الجديد (كبسول داكن)"
        ) {
            KbPrefs.setKeyTheme(this, if (KbPrefs.keyTheme(this) == "classic") "capsule" else "classic")
            rebuildKeeping("settings")
        }
        toggleRow("شريط الاقتراحات", KbPrefs.suggestOn(this)) {
            KbPrefs.setSuggestOn(this, it)
            rebuildKeeping("settings")
        }
        toggleRow("فقاعة الحرف فوق الزر", KbPrefs.keyPreview(this)) {
            KbPrefs.setKeyPreview(this, it)
        }
        toggleRow("خانة المكتوب تكبر وقت الكتابة", KbPrefs.echoExpand(this)) {
            KbPrefs.setEchoExpand(this, it)
            rebuildKeeping("settings")
        }
        toggleRow("مسافات أوسع بين الأزرار", KbPrefs.wideGaps(this)) {
            KbPrefs.setWideGaps(this, it)
            rebuildKeeping("settings")
        }
        toggleRow("الوضع السابق (٣ صفوف حروف)", KbPrefs.oldLayout(this)) {
            KbPrefs.setOldLayout(this, it)
            rebuildKeeping("settings")
        }
        toggleRow("شريط آخر المنسوخات", KbPrefs.clipStrip(this)) {
            KbPrefs.setClipStrip(this, it)
            rebuildKeeping("settings")
        }
        toggleRow("الوضع المستمر (المايك يفضل شغال)", KbPrefs.continuous(this)) {
            KbPrefs.setContinuous(this, it)
            rebuildKeeping("settings")
        }
        row("مهلة السكوت: " + KbPrefs.silenceSec(this) + " ثواني") {
            val next = when (KbPrefs.silenceSec(this)) {
                5 -> 10
                10 -> 15
                else -> 5
            }
            KbPrefs.setSilenceSec(this, next)
            rebuildKeeping("settings")
        }
        toggleRow("صوت الأزرار", KbPrefs.sound(this)) { KbPrefs.setSound(this, it) }
        val soundName = when (KbPrefs.soundStyle(this)) {
            "tick" -> "طقطقة"
            "mech" -> "مفتاح ميكانيكي"
            "soft" -> "خفيف"
            else -> "نقرة حادة"
        }
        row("نوع صوت الأزرار: " + soundName) {
            val next = when (KbPrefs.soundStyle(this)) {
                "click" -> "tick"
                "tick" -> "mech"
                "mech" -> "soft"
                else -> "click"
            }
            KbPrefs.setSoundStyle(this, next)
            playKeySound()
            renderKeys()
        }
        row(
            "سلوك زر المسح ⌫: " + when (KbPrefs.backMode(this)) {
                "word" -> "كلمة كلمة دايماً"
                "char" -> "حرف حرف دايماً"
                else -> "تلقائي (حرف عادي، وكلمة وقت الصوت)"
            }
        ) {
            KbPrefs.setBackMode(
                this,
                when (KbPrefs.backMode(this)) {
                    "auto" -> "word"
                    "word" -> "char"
                    else -> "auto"
                }
            )
            renderKeys()
        }
        toggleRow("اهتزاز الأزرار", KbPrefs.haptic(this)) { KbPrefs.setHaptic(this, it) }
        toggleRow("تصحيح الإملاء", KbPrefs.autoCorrect(this)) { KbPrefs.setAutoCorrect(this, it) }
        toggleRow("حرف كبير أول الجملة", KbPrefs.autoCap(this)) { KbPrefs.setAutoCap(this, it) }
        toggleRow("مسافة تلقائية بعد النقطة", KbPrefs.autoSpace(this)) { KbPrefs.setAutoSpace(this, it) }
        val engName = if (Settings(this).offlineEngine == "tinyasr") "TinyASR (الجديد)" else "فوسك Vosk"
        row("محرك الأوفلاين: $engName") {
            val s = Settings(this)
            s.setOfflineEngine(if (s.offlineEngine == "tinyasr") "vosk" else "tinyasr")
            renderKeys()
        }
        for (lg in TinyAsr.LANGS) {
            val ttl = TinyAsr.langLabel(lg)
            val rdy = TinyAsr.isReady(this, lg)
            row("موديل TinyASR $ttl: " + if (rdy) "محمّل ✓ (اضغط للحذف)" else "تنزيل (~٣٥ ميجا)") {
                if (rdy) {
                    TinyAsr.delete(this, lg)
                    ToastCompat.show(this, "اتمسح موديل TinyASR $ttl")
                } else {
                    TinyAsr.startDownload(this, lg)
                    ToastCompat.show(this, "بيحمّل موديل TinyASR $ttl — كمّل عادي")
                }
                renderKeys()
            }
        }
        for (inf in KbModel.ALL) {
            val ready = KbModel.isReady(this, inf.id)
            row("موديل صوت ${inf.title}: " + if (ready) "محمّل ✓ (اضغط للحذف)" else "تنزيل (${inf.mb} ميجا)") {
                if (ready) {
                    KbModel.delete(this, inf.id)
                    ToastCompat.show(this, "اتمسح موديل ${inf.title}")
                } else {
                    KbModel.startDownload(this, inf.id)
                    ToastCompat.show(this, "بيحمّل موديل ${inf.title} — كمّل عادي")
                }
                renderKeys()
            }
        }
        row("🧹 مسح تعلّم الاقتراحات") {
            KbLearn.clearAll(this)
            sugCache.clear()
            ToastCompat.show(this, "اتمسح تعلّم الاقتراحات ✓")
        }
        row("⚙ إعدادات دفتري الكاملة") { openDaftariSettings() }
        area.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    // ------------------------------------------------ الكتابة
    private fun isWordChar(text: String): Boolean =
        text.isNotEmpty() && langWordChar.matches(text)

    private val langWordChar = Regex("[\\p{L}\\p{M}\\u0640'’]")

    private fun commitKey(text: String) {
        cancelPendingBack()
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        if (!isWordChar(text)) learnFromField()
        if (shift && !capsLock && lang != "ar") {
            shift = false
            renderKeys()
        } else if (text.length == 1 && text[0].isLetter() && lang != "ar" &&
            !capsLock && KbPrefs.autoCap(this) && autoUpper() != displayingUpper
        ) {
            renderKeys()
        }
        scheduleRefreshSuggestions(if (isWordChar(text)) 110 else 60)
    }

    private fun autoUpper(): Boolean {
        if (lang == "ar") return false
        if (!KbPrefs.autoCap(this)) return false
        return atSentenceStart()
    }

    private fun atSentenceStart(): Boolean {
        val ic = currentInputConnection ?: return true
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return true
        val t = et.text?.toString() ?: return true
        val sel = et.selectionStart.coerceIn(0, t.length)
        if (sel == 0) return true
        val before = t.substring(0, sel)
        if (before.isEmpty() || before.endsWith("\n")) return true
        val trimmed = before.trimEnd()
        if (trimmed.isEmpty()) return true
        return trimmed.endsWith(".") || trimmed.endsWith("!") || trimmed.endsWith("?")
    }

    private fun toggleShift() {
        if (capsLock) {
            capsLock = false
            shift = false
        } else {
            shift = !shift
        }
        renderKeys()
    }

    /** ٥٫٤٨: الضغط المطوّل على ⇧ = Caps Lock (حروف كبيرة مستمرة لحد ما تدوس ⇧ تاني). */
    private fun toggleCapsLock() {
        capsLock = !capsLock
        shift = capsLock
        renderKeys()
    }

    private fun backspace() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        if (et != null && et.selectionEnd > et.selectionStart) ic.commitText("", 1)
        else ic.deleteSurroundingText(1, 0)
        if (voiceActive) {
            voiceComposing = ""
            voiceLastPartial = ""
        }
        scheduleRefreshSuggestions(100)
    }

    private fun deleteLastWord() {
        val ic = currentInputConnection ?: return
        val before = textBeforeCursor(ic)
        if (before.isEmpty()) return
        var end = before.length
        while (end > 0 && before[end - 1].isWhitespace()) end--
        if (end == 0) {
            ic.deleteSurroundingText(before.length, 0)
            scheduleRefreshSuggestions(100)
            return
        }
        var start = end
        while (start > 0 && !before[start - 1].isWhitespace()) start--
        val n = before.length - start
        if (n > 0) ic.deleteSurroundingText(n, 0)
        if (voiceActive) {
            voiceComposing = ""
            voiceLastPartial = ""
        }
        scheduleRefreshSuggestions(100)
    }

    private fun doubleTapSpace() {
        val ic = currentInputConnection ?: return
        val before = textBeforeCursor(ic)
        if (before.endsWith(" ")) ic.deleteSurroundingText(1, 0)
        ic.commitText(". ", 1)
        learnFromField()
        if (lang != "ar" && KbPrefs.autoCap(this) && autoUpper() != displayingUpper) renderKeys()
        scheduleRefreshSuggestions(100)
    }

    private fun commitPeriod() {
        val ic = currentInputConnection ?: return
        ic.commitText(".", 1)
        if (KbPrefs.autoSpace(this)) ic.commitText(" ", 1)
        learnFromField()
        if (lang != "ar" && KbPrefs.autoCap(this)) {
            val up = autoUpper()
            if (up != displayingUpper) renderKeys()
        }
        scheduleRefreshSuggestions(100)
    }

    private fun doEnter() {
        val ic = currentInputConnection ?: return
        val action = (currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        learnFromField()
        scheduleRefreshSuggestions(100)
    }

    private fun cycleLang() {
        lang = when (lang) {
            "ar" -> "en"
            "en" -> "fr"
            else -> "ar"
        }
        KbPrefs.setLang(this, lang)
        shift = false
        capsLock = false
        renderKeys()
        scheduleRefreshSuggestions(60)
        ToastCompat.show(
            this,
            when (lang) {
                "ar" -> "العربية"
                "en" -> "English"
                else -> "Français"
            }
        )
    }

    private fun moveCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return
        val t = et.text ?: return
        val pos = et.selectionStart.coerceIn(0, t.length)
        val np = (pos + delta).coerceIn(0, t.length)
        runCatching { ic.setSelection(np, np) }
        scheduleRefreshSuggestions(140)
    }

    private fun moveCursorVertical(dir: Int) {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull() ?: return
        val t = et.text ?: return
        val pos = et.selectionStart.coerceIn(0, t.length)
        var lineStart = pos
        while (lineStart > 0 && t[lineStart - 1] != '\n') lineStart--
        val col = pos - lineStart
        val np = if (dir < 0) {
            if (lineStart == 0) 0 else {
                val prevEnd = lineStart - 1
                var prevStart = prevEnd
                while (prevStart > 0 && t[prevStart - 1] != '\n') prevStart--
                val prevLen = prevEnd - prevStart
                prevStart + col.coerceAtMost(prevLen)
            }
        } else {
            var lineEnd = pos
            while (lineEnd < t.length && t[lineEnd] != '\n') lineEnd++
            if (lineEnd >= t.length) t.length else {
                val nextStart = lineEnd + 1
                if (nextStart >= t.length) t.length else {
                    var nextEnd = nextStart
                    while (nextEnd < t.length && t[nextEnd] != '\n') nextEnd++
                    nextStart + col.coerceAtMost(nextEnd - nextStart)
                }
            }
        }
        runCatching { ic.setSelection(np, np) }
        scheduleRefreshSuggestions(140)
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
        learnFromField()
        scheduleRefreshSuggestions(100)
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
        scheduleRefreshSuggestions(100)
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
        if (text == selfCopy && now - selfAt in 0L..5000L) return
        if (sp.getString("kb_last_clip", "") == text) return
        sp.edit().putString("kb_last_clip", text).apply()
        val app = applicationContext
        Thread {
            runCatching { ClipStore.addChecked(app, text) }
            handler.post { refreshClipChips() }
        }.start()
    }

    // ------------------------------------------------ الكتابة بالصوت
    private var speechLangTag = ""
    private var speechPreferOffline = false
    private var speechCode = "ar"
    private var speechFailures = 0
    private val speechRestart = Runnable {
        if (!voiceActive || voiceThread != null || speech == null) return@Runnable
        val online = isOnline()
        if (online && speechPreferOffline) {
            // النت رجع — نرجع للأونلاين على طول
            stopVoiceInternal()
            beginVoice()
        } else if (!online && !speechPreferOffline) {
            // النت قطع — دلوقتي بس نسمح بالأوفلاين
            stopVoiceInternal()
            routeOffline(lang)
        } else {
            startListeningOn()
        }
    }
    private val micPulse = object : Runnable {
        private var dim = false
        override fun run() {
            if (!voiceActive) {
                voiceButton?.alpha = 1f
                return
            }
            dim = !dim
            voiceButton?.alpha = if (dim) 0.3f else 1f
            handler.postDelayed(this, 420L)
        }
    }

    private fun isOnline(): Boolean {
        return try {
            val cmn = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val n = cmn.activeNetwork ?: return false
            val caps = cmn.getNetworkCapabilities(n) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            true
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun tagOf(code: String): String = when (code) {
        "ar" -> "ar-EG"
        "fr" -> "fr-FR"
        else -> "en-US"
    }

    private fun toggleVoice() {
        if (voiceActive) {
            stopVoice()
            return
        }
        voiceUndoStack.clear()
        voiceRedoStack.clear()
        if (!hasMicPermission()) {
            // ٥٫٤٦٫١: نطلب إذن المايك ونبدأ الاستماع لوحده أول ما يوافق
            askMicThenStart()
            return
        }
        beginVoice()
    }

    private fun askMicThenStart() {
        KbVoicePerm.onResult = { granted ->
            handler.post {
                if (granted) {
                    ToastCompat.show(this@DaftariKeyboardService, "المايك مسموح ✓")
                    if (!voiceActive) beginVoice()
                } else {
                    ToastCompat.show(
                        this@DaftariKeyboardService,
                        "لازم تسمح بالمايك للكتابة بالصوت",
                        true
                    )
                }
            }
        }
        KbVoicePerm.ask(this)
    }

    private fun beginVoice() {
        val sp = getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        if (!sp.getBoolean("kb_voice_seen", false)) {
            sp.edit().putBoolean("kb_voice_seen", true).apply()
            ToastCompat.show(this, "أول تشغيل للكتابة بالصوت بيجهّز خدمة الصوت — بعد كده تبدأ على طول")
        }
        // ٥٫٤٨: قاعدة صارمة — فيه نت؟ أونلاين (جوجل) دايماً وممنوع التحويل لأوفلاين. النت مقطوع؟ أوفلاين بس.
        if (isOnline()) {
            showVoiceEngine("أونلاين (جوجل)")
            startSystemSpeech(lang, preferOffline = false)
        } else {
            routeOffline(lang)
        }
    }

    /** ٥٫٤٨ + ٥٫٥٨: لما النت يكون مقطوع فعلاً — المحرك الأوفلاين المختار (TinyASR أو Vosk)، وبعدين التاني لو المختار مش محمّل، وبعدين أوفلاين الجهاز. */
    private fun routeOffline(code: String) {
        val engine = Settings(this).offlineEngine
        val tinyReady = TinyAsrNative.available && TinyAsr.isReady(this, code)
        val voskReady = KbModel.readyLang(this, code)
        fun voskName(): String = when (KbModel.activeKind(this, code)) {
            "big" -> "الموديل الكبير"
            "small" -> "الموديل الصغير"
            else -> "موديل أوفلاين"
        }
        if (engine == "tinyasr" && tinyReady) {
            showVoiceEngine("أوفلاين (TinyASR)")
            startTinyAsr(code)
        } else if (engine != "tinyasr" && voskReady) {
            showVoiceEngine("أوفلاين (Vosk — ${voskName()})")
            startVosk(code)
        } else if (tinyReady) {
            showVoiceEngine("أوفلاين (TinyASR)")
            startTinyAsr(code)
        } else if (voskReady) {
            showVoiceEngine("أوفلاين (Vosk — ${voskName()})")
            startVosk(code)
        } else {
            showVoiceEngine("أوفلاين (الجهاز)")
            startSystemSpeech(code, preferOffline = true)
        }
    }

    /** ٥٫٤٨: رسالة صغيرة ~١٫٥ ثانية تقول شغال أونلاين ولا أوفلاين. */
    private fun showVoiceEngine(text: String) {
        runCatching { ToastCompat.show(this, text) }
    }

    private fun stopVoice() {
        stopVoiceInternal()
    }

    private fun stopVoiceInternal() {
        handler.removeCallbacks(speechRestart)
        voiceSession++
        runCatching { finishVoiceComposing() }
        val sr = speech
        speech = null
        speechLangTag = ""
        speechFailures = 0
        sr?.let { s ->
            runCatching { s.cancel() }
            runCatching { s.stopListening() }
            runCatching { s.destroy() }
        }
        if (voiceThread != null) {
            voiceStop = true
            runCatching { voiceRecord?.stop() }
        }
        if (voiceActive) {
            voiceActive = false
            updateVoiceButton()
        } else {
            handler.removeCallbacks(micPulse)
            voiceButton?.alpha = 1f
        }
        updateVoiceUndoButtons()
    }

    private fun parseVoskField(raw: String?, field: String): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching {
            val jo = JSONObject(raw)
            val direct = jo.optString(field, "").trim()
            if (direct.isNotEmpty() || field != "text") return@runCatching direct
            // ٥٫٤٨: n-best — لو فيه بدائل نختار الأعلى ثقة
            val alts = jo.optJSONArray("alternatives")
            if (alts != null && alts.length() > 0) {
                var best = ""
                var bestConf = -1.0
                for (i in 0 until alts.length()) {
                    val a = alts.optJSONObject(i) ?: continue
                    val t = a.optString("text", "").trim()
                    val c = a.optDouble("confidence", 0.0)
                    if (t.isNotEmpty() && c > bestConf) {
                        bestConf = c
                        best = t
                    }
                }
                best
            } else {
                direct
            }
        }.getOrDefault("")
    }

    /**
     * ٥٫٤٧: النص المؤقت بيتحط كـ composing في الخانة (مش حذف/كتابة من الأول) —
     * فمفيش مسح للكلام القديم ولا هزة ولا قفز للمؤشر، ولما الجملة تخلص الـ commitText
     * بيستبدل الـ composing الجملة الحالية بس وبيسيب اللي قبلها زي ما هو.
     */
    private fun updateVoicePartial(text: String, session: Int = voiceSession) {
        if (!voiceActive) return
        val clean = normalizeVoiceSpacing(text)
        voicePartialPending = clean
        voicePartialSession = session
        handler.removeCallbacks(voicePartialRunnable)
        handler.postDelayed(voicePartialRunnable, 16L)
    }

    private fun flushVoicePartial() {
        if (!voiceActive) return
        val clean = voicePartialPending ?: return
        if (voicePartialSession != voiceSession) return
        voicePartialPending = null
        val ic = currentInputConnection ?: return
        runCatching {
            if (clean.isEmpty()) {
                if (voiceComposing.isNotEmpty()) {
                    ic.setComposingText("", 1)
                    voiceComposing = ""
                    voiceLastPartial = ""
                }
            } else {
                ic.setComposingText(clean, 1)
                voiceComposing = clean
                voiceLastPartial = clean
            }
        }
    }

    private fun normalizeVoiceSpacing(raw: String): String {
        var t = raw.replace(Regex("[ \t\u00A0]+"), " ")
        t = t.replace(Regex(" ?\n ?"), "\n")
        t = t.trimStart()
        return t
    }

    private fun tidyVoiceFinal(raw: String): String {
        var t = raw.replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty()) return ""
        // مسافات زيادة قبل علامات الترقيم
        t = t.replace(Regex("\\s+([,.!?،؛:;])"), "$1")
        return t
    }

    private fun charBeforeCursor(ic: android.view.inputmethod.InputConnection): Char? {
        return runCatching {
            val et = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return null
            val t = et.text?.toString() ?: return null
            val sel = et.selectionEnd.coerceIn(0, t.length)
            if (sel <= 0) null else t[sel - 1]
        }.getOrNull()
    }

    private fun commitVoiceFinal(text: String, session: Int = voiceSession) {
        cancelPendingBack()
        val clean = tidyVoiceFinal(text)
        handler.post {
            if (session != voiceSession) return@post
            val ic = currentInputConnection
            if (ic != null) {
                if (clean.isNotEmpty()) {
                    var out = clean
                    // مسافة فاصلة بين الجمل لو اللي قبلها مش مسافة
                    if (voiceComposing.isEmpty()) {
                        val before = charBeforeCursor(ic)
                        if (before != null && !before.isWhitespace()) out = " " + out
                        if (lang != "ar" && KbPrefs.autoCap(this) &&
                            (before == null || before == '\n' || before == '.' || before == '!' || before == '?')
                        ) {
                            out = out.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
                        }
                    }
                    // commitText يستبدل الـ composing الحالي (الجملة الحالية) ويسيب اللي قبلها
                    val committed = out + " "
                    val ok = runCatching { ic.commitText(committed, 1) }.isSuccess
                    if (ok) {
                        voiceUndoStack.add(committed)
                        voiceRedoStack.clear()
                        updateVoiceUndoButtons()
                    }
                } else if (voiceComposing.isNotEmpty()) {
                    runCatching { ic.finishComposingText() }
                }
            }
            voiceComposing = ""
            voiceLastPartial = ""
            voicePartialPending = null
            if (clean.isNotEmpty()) {
                learnFromField()
                scheduleRefreshSuggestions(80)
            }
        }
    }

    private fun finishVoiceComposing() {
        handler.removeCallbacks(voicePartialRunnable)
        voicePartialPending = null
        val composing = voiceComposing
        if (composing.isNotEmpty()) {
            val ic = currentInputConnection
            runCatching { ic?.finishComposingText() }
        }
        voiceComposing = ""
        voiceLastPartial = ""
    }

    private fun startVosk(code: String) {
        stopVoiceInternal()
        voiceStop = false
        voiceLastPartial = ""
        voiceComposing = ""
        voiceSession++
        val mySession = voiceSession
        voiceActive = true
        updateVoiceButton()
        val app = applicationContext
        val modelDir = KbModel.dir(app, code)
        val t = Thread {
            var model: Model? = null
            var rec: Recognizer? = null
            var audioRec: AudioRecord? = null
            try {
                val loadedModel = Model(modelDir.absolutePath)
                model = loadedModel
                val recognizer = Recognizer(loadedModel, 16000f)
                rec = recognizer
                // ٥٫٤٨: n-best لو الـ API يدعمه (بيتجاهل بهدوء لو مش موجود)
                runCatching {
                    recognizer.javaClass.getMethod("setMaxAlternatives", Integer.TYPE)
                        .invoke(recognizer, 3)
                }
                val minBuf = AudioRecord.getMinBufferSize(
                    16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val bufSize = if (minBuf > 0) maxOf(minBuf * 2, 4096) else 4096
                var record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    runCatching { record.release() }
                    record = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        16000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                }
                audioRec = record
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    handler.post { ToastCompat.show(app, "مش قادر أفتح المايك", true) }
                } else {
                    voiceRecord = record
                    record.startRecording()
                    // ٥٫٤٨: مقاطع قصيرة (~100 مللي) مع endpointing بتاع Vosk — الجملة تتثبت أول ما تسكت
                    val buf = ByteArray(3200)
                    while (!voiceStop) {
                        val n = record.read(buf, 0, buf.size)
                        if (n < 0) break
                        if (n > 0) {
                            val ended = recognizer.acceptWaveForm(buf, n)
                            val raw = if (ended) recognizer.result else recognizer.partialResult
                            val text = parseVoskField(raw, if (ended) "text" else "partial")
                            if (ended) {
                                if (text.isNotEmpty()) {
                                    val fixed = runCatching {
                                        KbLearn.fixOfflineText(app, code, text)
                                    }.getOrDefault(text)
                                    commitVoiceFinal(fixed, mySession)
                                } else if (voiceComposing.isNotEmpty()) {
                                    updateVoicePartial("", mySession)
                                }
                            } else if (text.isNotEmpty()) {
                                updateVoicePartial(text, mySession)
                            }
                        }
                    }
                    val fin = recognizer.finalResult
                    val finText = parseVoskField(fin, "text")
                    val finFixed = if (finText.isNotEmpty()) {
                        runCatching { KbLearn.fixOfflineText(app, code, finText) }.getOrDefault(finText)
                    } else finText
                    commitVoiceFinal(finFixed, mySession)
                }
            } catch (e: Throwable) {
                handler.post { ToastCompat.show(app, "الكتابة بالصوت وقفت — جرّب تاني", true) }
            } finally {
                runCatching {
                    audioRec?.stop()
                    audioRec?.release()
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

    /** ٥٫٥٨: كتابة بالصوت أوفلاين بمحرك TinyASR — تحويل مباشر أثناء الكلام مع ترقيم وحروف كبيرة تلقائيًا. */
    private fun startTinyAsr(code: String) {
        stopVoiceInternal()
        voiceStop = false
        voiceLastPartial = ""
        voiceComposing = ""
        voiceSession++
        val mySession = voiceSession
        voiceActive = true
        updateVoiceButton()
        val app = applicationContext
        val langCode = when (code) {
            "ar", "en", "fr" -> code
            else -> "ar"
        }
        val t = Thread {
            var live: TinyAsr.Live? = null
            var audioRec: AudioRecord? = null
            try {
                val sess = TinyAsr.sessionNew(app, langCode)
                live = sess
                if (sess == null) {
                    handler.post { ToastCompat.show(app, "مش قادر أبدأ TinyASR — نزّل الموديل من إعدادات الكيبورد", true) }
                } else {
                    val minBuf = AudioRecord.getMinBufferSize(
                        16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                    )
                    val bufSize = if (minBuf > 0) maxOf(minBuf * 2, 4096) else 4096
                    var record = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        16000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                    if (record.state != AudioRecord.STATE_INITIALIZED) {
                        runCatching { record.release() }
                        record = AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            16000,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufSize
                        )
                    }
                    audioRec = record
                    if (record.state != AudioRecord.STATE_INITIALIZED) {
                        handler.post { ToastCompat.show(app, "مش قادر أفتح المايك", true) }
                    } else {
                        voiceRecord = record
                        record.startRecording()
                        val buf = ByteArray(3200)
                        var committedLen = 0
                        fun commitNew() {
                            val full = sess.finalText.trim()
                            if (full.length > committedLen) {
                                val delta = full.substring(committedLen).trim()
                                committedLen = full.length
                                if (delta.isNotEmpty()) {
                                    val fixed = runCatching { KbLearn.fixOfflineText(app, langCode, delta) }
                                        .getOrDefault(delta)
                                    commitVoiceFinal(fixed, mySession)
                                }
                            }
                        }
                        while (!voiceStop) {
                            val n = record.read(buf, 0, buf.size)
                            if (n < 0) break
                            if (n <= 0) continue
                            val samples = n / 2
                            if (samples <= 0) continue
                            val arr = FloatArray(samples)
                            var i = 0
                            while (i < samples) {
                                val lo = buf[i * 2].toInt() and 0xFF
                                val hi = buf[i * 2 + 1].toInt()
                                arr[i] = (((hi shl 8) or lo).toShort()).toFloat() / 32768f
                                i++
                            }
                            if (sess.push(arr)) {
                                commitNew()
                                val part = sess.partialText
                                if (part.isNotEmpty()) updateVoicePartial(part, mySession)
                                else if (voiceComposing.isNotEmpty()) updateVoicePartial("", mySession)
                            }
                        }
                        if (sess.finish()) commitNew()
                        val part = sess.partialText
                        if (part.isNotEmpty()) {
                            val fixed = runCatching { KbLearn.fixOfflineText(app, langCode, part) }
                                .getOrDefault(part)
                            commitVoiceFinal(fixed, mySession)
                        }
                    }
                }
            } catch (e: Throwable) {
                handler.post { ToastCompat.show(app, "الكتابة بالصوت وقفت — جرّب تاني", true) }
            } finally {
                runCatching {
                    audioRec?.stop()
                    audioRec?.release()
                }
                runCatching { live?.free() }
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

    /**
     * ٥٫٤٦٫١: إعادة كتابة الكتابة بالصوت —
     * • مستمع واحد على خدمة الكيبورد (مش بيتقفل مع كل نتيجة) — الاستماع مستمر لحد ما تدوس ⏹.
     * • onResults/NO_MATCH/SPEECH_TIMEOUT: النص يتكتب والاستماع يكمل تاني بدل ما يقف.
     * • ERROR_CLIENT/RECOGNIZER_BUSY/AUDIO: نعيد إنشاء المستمع ونحاول تاني، وبعد ٣ فشلات رسالة واضحة.
     * • ERROR_INSUFFICIENT_PERMISSIONS: نطلب الإذن ونكمّل لوحده لما يتسمح.
     * • زر 🎤 بينبض وهو سامع (مؤشر الاستماع).
     */
    private fun startSystemSpeech(code: String, preferOffline: Boolean) {
        // ٥٫٤٨: فيه نت؟ يبقى أونلاين (جوجل) بس — ممنوع ننزل على موديل أوفلاين طول ما النت موجود
        val online = isOnline()
        if (!preferOffline && !online) {
            stopVoiceInternal()
            routeOffline(code)
            return
        }
        if (preferOffline && online) {
            stopVoiceInternal()
            showVoiceEngine("أونلاين (جوجل)")
            startSystemSpeech(code, preferOffline = false)
            return
        }
        val tag = tagOf(code)
        if (voiceActive && speech != null && speechLangTag == tag &&
            speechPreferOffline == preferOffline && voiceThread == null
        ) {
            startListeningOn()
            return
        }
        stopVoiceInternal()
        speechCode = code
        speechPreferOffline = preferOffline
        speechLangTag = tag
        val available = runCatching { SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)
        if (!available) {
            if (!preferOffline) {
                ToastCompat.show(
                    this,
                    "التعرف الأونلاين (جوجل) مش متاح على الجهاز — جرّب تاني",
                    true
                )
                return
            }
            if (KbModel.readyLang(this, code)) {
                startVosk(code)
                return
            }
            ToastCompat.show(this, "الكتابة بالصوت مش متاحة على الجهاز — تقدر تنزّل موديل أوفلاين من الإعدادات", true)
            return
        }
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(this) }.getOrNull()
        if (sr == null) {
            if (!preferOffline) {
                ToastCompat.show(this, "التعرف الأونلاين (جوجل) مش متاح — جرّب تاني", true)
                return
            }
            if (KbModel.readyLang(this, code)) {
                startVosk(code)
                return
            }
            ToastCompat.show(this, "الكتابة بالصوت مش متاحة على الجهاز", true)
            return
        }
        speech = sr
        speechFailures = 0
        voiceLastPartial = ""
        voiceComposing = ""
        voiceSession++
        voiceActive = true
        sr.setRecognitionListener(speechListener(sr))
        updateVoiceButton()
        startListeningOn()
    }

    private fun startListeningOn() {
        val sr = speech ?: return
        if (!voiceActive) return
        voiceSession++
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLangTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLangTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, speechPreferOffline)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            // ٥٫٤٧: تنقيح النتائج لما الخدمة تدعمه (ترقيم ومسافات أحسن) — بيتجاهل لو مش مدعوم
            runCatching { putExtra("android.speech.extra.ENABLE_FORMATTING", "android.speech.formatting.ENHANCED") }
            // ٥٫٤٦٫١: الوضع المستمر — مهلة السكوت من الإعدادات (٥/١٠/١٥ ثانية) قبل تثبيت الجملة
            val cont = KbPrefs.continuous(this@DaftariKeyboardService)
            val silenceMs = if (cont) KbPrefs.silenceSec(this@DaftariKeyboardService) * 1000L else 1500L
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, (silenceMs * 6 / 10))
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
        }
        val ok = runCatching { sr.startListening(intent) }.isSuccess
        if (!ok) {
            speechFailures++
            if (speechFailures <= 2) {
                handler.postDelayed({ if (voiceActive) recreateSpeechAndListen() }, 250L)
            } else {
                stopVoiceInternal()
                ToastCompat.show(this, "الكتابة بالصوت مش متاحة على الجهاز — جرّب تاني", true)
            }
        }
    }

    private fun scheduleSpeechRestart(delay: Long) {
        if (!voiceActive) return
        handler.removeCallbacks(speechRestart)
        handler.postDelayed(speechRestart, delay)
    }

    private fun recreateSpeechAndListen() {
        if (!voiceActive) return
        if (!speechPreferOffline && !isOnline()) {
            stopVoiceInternal()
            routeOffline(lang)
            return
        }
        if (speechPreferOffline && isOnline()) {
            stopVoiceInternal()
            showVoiceEngine("أونلاين (جوجل)")
            startSystemSpeech(lang, preferOffline = false)
            return
        }
        val old = speech
        speech = null
        old?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        val sr = runCatching { SpeechRecognizer.createSpeechRecognizer(this) }.getOrNull()
        if (sr == null) {
            stopVoiceInternal()
            ToastCompat.show(this, "الكتابة بالصوت مش متاحة على الجهاز — جرّب تاني", true)
            return
        }
        speech = sr
        sr.setRecognitionListener(speechListener(sr))
        startListeningOn()
    }

    private fun speechListener(sr: SpeechRecognizer): RecognitionListener =
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                speechFailures = 0
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                handler.post {
                    if (speech !== sr || !voiceActive) return@post
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            // ٥٫٤٦٫١: في الوضع المستمر نرجع نسمع فورًا؛ وإلا نقفل بهدوء
                            if (KbPrefs.continuous(this@DaftariKeyboardService)) {
                                scheduleSpeechRestart(120L)
                            } else {
                                stopVoiceInternal()
                            }
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            stopVoiceInternal()
                            askMicThenStart()
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER -> {
                            if (!speechPreferOffline) {
                                // ٥٫٤٨: ممنوع التحويل لأوفلاين طول ما النت موجود — نعيد المحاولة أونلاين
                                if (!isOnline()) {
                                    stopVoiceInternal()
                                    routeOffline(speechCode)
                                } else {
                                    speechFailures++
                                    if (speechFailures == 3) {
                                        ToastCompat.show(
                                            this@DaftariKeyboardService,
                                            "مشكلة نت في التعرف الأونلاين — بجرّب تاني",
                                            false
                                        )
                                    }
                                    if (speechFailures >= 2) {
                                        recreateSpeechAndListen()
                                    } else {
                                        scheduleSpeechRestart(500L)
                                    }
                                }
                            } else {
                                // أوفلاين الجهاز: لو النت رجع نرجع أونلاين، وإلا نعيد المحاولة
                                if (isOnline()) {
                                    stopVoiceInternal()
                                    showVoiceEngine("أونلاين (جوجل)")
                                    startSystemSpeech(speechCode, preferOffline = false)
                                } else {
                                    speechFailures++
                                    if (speechFailures <= 4) {
                                        scheduleSpeechRestart(500L)
                                    } else {
                                        stopVoiceInternal()
                                        ToastCompat.show(
                                            this@DaftariKeyboardService,
                                            "الكتابة بالصوت الأوفلاين وقفت — جرّب تاني",
                                            true
                                        )
                                    }
                                }
                            }
                        }
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                            stopVoiceInternal()
                            ToastCompat.show(
                                this@DaftariKeyboardService,
                                "اللغة دي مش مدعومة في الكتابة بالصوت — جرّب لغة تانية",
                                true
                            )
                        }
                        SpeechRecognizer.ERROR_AUDIO,
                        SpeechRecognizer.ERROR_CLIENT,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                            speechFailures++
                            if (speechFailures <= 4) {
                                recreateSpeechAndListen()
                            } else {
                                stopVoiceInternal()
                                ToastCompat.show(
                                    this@DaftariKeyboardService,
                                    "الكتابة بالصوت مش متاحة على الجهاز — جرّب تاني",
                                    true
                                )
                            }
                        }
                        else -> {
                            speechFailures++
                            if (speechFailures <= 1) {
                                scheduleSpeechRestart(300L)
                            } else {
                                stopVoiceInternal()
                                ToastCompat.show(
                                    this@DaftariKeyboardService,
                                    "الكتابة بالصوت مش متاحة على الجهاز — جرّب تاني",
                                    true
                                )
                            }
                        }
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = list?.firstOrNull().orEmpty()
                commitVoiceFinal(best, voiceSession)
                handler.post {
                    if (speech !== sr || !voiceActive) return@post
                    speechFailures = 0
                    if (KbPrefs.continuous(this@DaftariKeyboardService)) {
                        // ٥٫٤٦٫١: الوضع المستمر — نرجع نسمع تاني فورًا لحد ما تدوس ⏹
                        scheduleSpeechRestart(120L)
                    } else {
                        stopVoiceInternal()
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (speech !== sr || !voiceActive) return
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = list?.firstOrNull().orEmpty()
                if (best.isNotEmpty()) updateVoicePartial(best, voiceSession)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

    companion object {
        /** ٥٫٤٩: العمليات الأساسية في صف واحد فوق وأكبر شوية: + − × ÷ = √ ( ) ^ */
        private val MATH_ROW: List<String> = listOf("+", "−", "×", "÷", "=", "√", "(", ")", "^")

        private val SYMBOL_ROWS: List<List<String>> = listOf(
            listOf("~", "`", "|", "•", "π", "¶", "؟"),
            listOf("£", "€", "$", "¥", "°", "{", "}", "\\"),
            listOf("%", "©", "№", "[", "]", "<", ">", "?", "∞", "*"),
            listOf("،", ",", "_", ":", ";", "\"", "'", "!")
        )

        /** ٥٫٤٧: أشكال الحروف البديلة على الضغط المطوّل. */
        private val AR_VARIANTS: Map<String, List<String>> = mapOf(
            "ا" to listOf("أ", "إ", "آ", "ٱ"),
            "أ" to listOf("ا", "إ", "آ", "ٱ"),
            "إ" to listOf("ا", "أ", "آ", "ٱ"),
            "آ" to listOf("ا", "أ", "إ", "ٱ"),
            "و" to listOf("ؤ"),
            "ؤ" to listOf("و"),
            "ي" to listOf("ى", "ئ"),
            "ى" to listOf("ي", "ئ"),
            "ئ" to listOf("ي", "ى"),
            "ه" to listOf("ة"),
            "ة" to listOf("ه")
        )

        private val DIGIT_LONG_AR: Map<String, String> = mapOf(
            "١" to "!", "٢" to "@", "٣" to "#", "٤" to "$", "٥" to "%",
            "٦" to "^", "٧" to "&", "٨" to "*", "٩" to "(", "٠" to ")"
        )
        private val DIGIT_LONG_EN: Map<String, String> = mapOf(
            "1" to "!", "2" to "@", "3" to "#", "4" to "$", "5" to "%",
            "6" to "^", "7" to "&", "8" to "*", "9" to "(", "0" to ")"
        )

        private val EMOJI_CATS: List<Pair<String, List<String>>> = listOf(
            "😀" to listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
                "😊", "😇", "🙂", "🙃", "😉", "😌", "😍", "🥰",
                "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜",
                "🤪", "🤨", "🧐", "🤓", "😎", "🥳", "😏", "😒",
                "😞", "😔", "😟", "😕", "🙁", "☹️", "😣", "😖"
            ),
            "❤️" to listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                "🤎", "💔", "❣️", "💕", "💞", "💓", "💗", "💖",
                "💘", "💝", "💟", "♥️", "💋", "💌", "💐", "🌹",
                "🌷", "🌸", "🌺", "🌻", "🌼", "🌙", "⭐", "✨"
            ),
            "✋" to listOf(
                "👍", "👎", "👌", "🤌", "🤏", "✌️", "🤞", "🤟",
                "🤘", "🤙", "👈", "👉", "👆", "👇", "☝️", "✋",
                "🤚", "🖐️", "🖖", "👋", "🤝", "🙏", "💪", "🦾",
                "👏", "🙌", "👐", "🤲", "💅", "👊", "✊", "🤛"
            ),
            "🚩" to listOf(
                "🇪🇬", "🇸🇦", "🇦🇪", "🇫🇷", "🇬🇧", "🇺🇸", "🇨🇲", "🇲🇦",
                "🇩🇿", "🇹🇳", "🇱🇾", "🇸🇩", "🇶🇦", "🇰🇼", "🇯🇴", "🇱🇧",
                "🇮🇶", "🇸🇾", "🇾🇪", "🇴🇲", "🇧🇭", "🇵🇸", "🇹🇷", "🇩🇪",
                "🇮🇹", "🇪🇸", "🇨🇦", "🇧🇷", "🇮🇳", "🇨🇳", "🇯🇵", "🇰🇷"
            ),
            "⚽" to listOf(
                "⚽", "🏀", "🎾", "🏈", "⚾", "🥊", "🎮", "🎧",
                "🎵", "🎶", "📱", "💻", "⌚", "📷", "🎁", "🎉",
                "🎊", "🔥", "⭐", "✨", "☀️", "🌙", "☁️", "🌧️",
                "❄️", "🌈", "🍎", "🍌", "🍓", "🍕", "☕", "🍵"
            )
        )
    }
}
