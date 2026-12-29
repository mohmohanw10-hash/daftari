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

    /** ٥٫٤٦: صوت الأزرار — افتراضيًا مقفول. */
    fun sound(ctx: Context): Boolean = sp(ctx).getBoolean("kb_sound", false)

    fun setSound(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_sound", v).apply()
    }

    /** ٥٫٤٦: اهتزاز الأزرار — افتراضيًا مقفول. */
    fun haptic(ctx: Context): Boolean = sp(ctx).getBoolean("kb_haptic", false)

    fun setHaptic(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("kb_haptic", v).apply()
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
            "السلام", "عليكم", "ورحمة", "وبركاته", "إنشاء", "الله", "سبحانه", "تعالى"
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
            "home", "price", "total", "hello", "morning", "night", "goodbye"
        ),
        "fr" to listOf(
            "le", "la", "les", "de", "des", "du", "un", "une", "et", "à", "il", "elle",
            "est", "sont", "je", "tu", "nous", "vous", "ils", "elles", "que", "qui",
            "ne", "pas", "dans", "pour", "sur", "avec", "ce", "cette", "ces", "mon",
            "ma", "mes", "ton", "ta", "tes", "son", "sa", "ses", "au", "aux", "en",
            "par", "plus", "moins", "bien", "très", "oui", "non", "merci", "bonjour",
            "salut", "bonsoir", "pardon", "d'accord", "demain", "aujourd'hui", "hier",
            "temps", "argent", "maison", "travail", "prix", "total", "message",
            "téléphone", "beaucoup", "comment", "ça", "va", "bonne", "nuit", "journée"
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
     * ٥٫٤٦: الاقتراحات — لو الكلمة الحالية غلط، أول خانة بتبقى الكلمة المصححة (مظللة)
     * والباقي كلمات تالية؛ لو صح/مفيش تصحيح: إكمال الكلمة + ٣ كلمات تالية بالتكرار.
     */
    fun suggest(ctx: Context, lang: String, rawTokens: List<String>, current: String): List<Sug> {
        val out = ArrayList<Sug>()
        val seen = HashSet<String>()
        val tokens = rawTokens.map { cleanWord(it) }.filter { it.isNotEmpty() }
        synchronized(lock) {
            val d = data(ctx, lang)
            val fix = if (KbPrefs.autoCorrect(ctx) && current.isNotEmpty()) correctWord(lang, d, current) else null
            if (fix != null) {
                out.add(Sug(fix, true, true))
                seen.add(norm(lang, fix))
                seen.add(norm(lang, current))
            } else if (current.isNotEmpty()) {
                val nc = norm(lang, current)
                val cands = d.uni.entries.asSequence()
                    .filter { it.key.length > current.length && norm(lang, it.key).startsWith(nc) }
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
                val next = HashMap<String, Int>()
                val nc = if (current.isEmpty()) "" else norm(lang, current)
                if (tokens.size >= 2) {
                    val key = tokens[tokens.size - 2] + " " + tokens[tokens.size - 1]
                    d.tri[key]?.forEach { (w, c) ->
                        if (w != current && norm(lang, w) != nc) next[w] = (next[w] ?: 0) + c * 4
                    }
                }
                if (tokens.isNotEmpty()) {
                    val last = tokens.last()
                    d.bi[last]?.forEach { (w, c) ->
                        if (w != current && norm(lang, w) != nc) next[w] = (next[w] ?: 0) + c
                    }
                }
                val ranked = next.entries.sortedByDescending { it.value }.map { it.key }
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
    private var enterLabel = "⏎"
    private var emojiCat = 0
    private var keepPage: String? = null
    private var displayingUpper = false

    private var toolbarRow: LinearLayout? = null
    private var keysArea: LinearLayout? = null
    private var voiceButton: TextView? = null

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

    // ------------------------------------------------ الألوان
    private val night: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    private val bgColor get() = if (night) 0xFF17181C.toInt() else 0xFFE9EBEF.toInt()
    private val keyColor get() = if (night) 0xFF2B2D33.toInt() else 0xFFFFFFFF.toInt()
    private val specialColor get() = if (night) 0xFF3A3D45.toInt() else 0xFFD6DAE0.toInt()
    private val textColor get() = if (night) 0xFFEDEDED.toInt() else 0xFF1B1B1F.toInt()

    private fun px(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun doFeedback(v: View) {
        if (KbPrefs.haptic(this)) {
            runCatching { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
        }
        if (KbPrefs.sound(this)) {
            runCatching {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.playSoundEffect(AudioManager.FX_KEY_CLICK)
            }
        }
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
        stopVoiceInternal()
        runCatching { KbLearn.flush(this) }
        runCatching { cm?.removePrimaryClipChangedListener(clipListener) }
        cm = null
        runCatching { bg.shutdownNow() }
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
        val requested = keepPage
        keepPage = null
        page = requested ?: "letters"
        shift = false
        val scale = KbPrefs.sizeScale(this)
        val suggestOn = KbPrefs.suggestOn(this)
        val clipOn = KbPrefs.clipStrip(this)
        // ٥٫٤٦: الطول زاد ~١ سم عن الافتراضي القديم (262/236 → 325/299)
        val baseDp = if (suggestOn) 325f else 299f
        val col = FixedColumn(this, px(baseDp * scale))
        col.setBackgroundColor(bgColor)
        col.setPadding(px(1.5f), px(2.5f), px(1.5f), px(2.5f))

        clipViews.clear()
        clipTexts.clear()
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
        col.addView(toolbarRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(30f * scale)))

        keysArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        col.addView(keysArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildToolbar()
        renderKeys()
        refreshClipChips()
        scheduleRefreshSuggestions(60L)
        return col
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        page = "letters"
        shift = false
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
                cornerRadius = px(5f).toFloat()
                setColor(specialColor)
            }
            tv.background = RippleDrawable(ColorStateList.valueOf(0x332F6FED), bg, null)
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
        for (i in 0 until 3) {
            val tv = TextView(this)
            tv.gravity = Gravity.CENTER
            tv.setTextColor(textColor)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSp)
            tv.isSingleLine = true
            tv.maxLines = 1
            tv.ellipsize = android.text.TextUtils.TruncateAt.END
            tv.includeFontPadding = false
            tv.setPadding(px(3f), 0, px(3f), 0)
            val bg = GradientDrawable().apply {
                cornerRadius = px(6f).toFloat()
                setColor(keyColor)
            }
            val normal = RippleDrawable(ColorStateList.valueOf(0x332F6FED), bg, null)
            val hi = GradientDrawable().apply {
                cornerRadius = px(6f).toFloat()
                setColor(if (night) 0xFF2A4A8A.toInt() else 0xFFCFE0FF.toInt())
            }
            tv.background = normal
            sugDefaultBg.add(normal)
            sugHiBg.add(hi)
            tv.setOnTouchListener { v, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) doFeedback(v)
                false
            }
            tv.setOnClickListener {
                val idx = i
                if (idx < sugList.size) applySuggestion(sugList[idx])
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            val m = px(1.2f)
            lp.setMargins(m, m, m, m)
            row.addView(tv, lp)
            sugViews.add(tv)
        }
    }

    private fun showSuggestions(list: List<KbLearn.Sug>) {
        sugList = list
        for (i in sugViews.indices) {
            val tv = sugViews[i]
            val s = list.getOrNull(i)
            tv.text = s?.word ?: ""
            tv.isClickable = s != null
            val isCorr = i == 0 && s?.correction == true
            tv.background = if (isCorr) sugHiBg.getOrNull(i) else sugDefaultBg.getOrNull(i)
            tv.setTypeface(null, if (isCorr) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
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
            showSuggestions(emptyList())
            return
        }
        val ic = currentInputConnection
        if (ic == null) {
            showSuggestions(emptyList())
            return
        }
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        val t = et?.text?.toString()
        if (et == null || t == null) {
            showSuggestions(emptyList())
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
        val lng = lang
        val key = lng + "|" + tokens.takeLast(3).joinToString(" ") + "|" + current
        val cached = synchronized(sugCache) { sugCache[key] }
        if (cached != null) {
            showSuggestions(cached)
            return
        }
        val gen = ++sugGen
        val toks = tokens.takeLast(3)
        bg.execute {
            val res = runCatching { KbLearn.suggest(this, lng, toks, current) }.getOrDefault(emptyList())
            handler.post {
                if (gen == sugGen && page == "letters" && lang == lng) {
                    synchronized(sugCache) { sugCache[key] = res }
                    showSuggestions(res)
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
        add("نسخ", 0.95f, false, "نسخ") { copySelection() }
        add("لصق", 0.95f, false, "لصق") { pasteFromClipboard() }
        add("📋", 0.8f, true, "حافظة النصوص") { openClipboardScreen() }
        voiceButton = add(if (voiceActive) "⏹" else "🎤", 0.8f, true, "كتابة بالصوت") { toggleVoice() }
        add("⌨", 0.8f, true, "اختيار الكيبورد") { openPicker() }
        add("🗑", 0.8f, true, "مسح الكل") { clearAll() }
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
        val repeatAction: (() -> Unit)? = null,
        val longOutput: String? = null,
        val longAction: (() -> Unit)? = null,
        val role: String = ""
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

    private fun attachSpace(tv: TextView) {
        var downX = 0f
        var lastX = 0f
        var lastTapAt = 0L
        var cursorMode = false
        val enterCursor = object : Runnable {
            override fun run() {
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
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(enterCursor)
                    if (!cursorMode) {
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
            val tv = makeKeyView(spec.label, spec.special, baseSp)
            when {
                spec.role == "back" -> attachRepeat(tv, { backspace() }, { backspace() }, swipeLeft = { deleteLastWord() })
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
                else -> tv.setOnClickListener { spec.action?.invoke() ?: commitKey(spec.output) }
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
        val oldLayout = KbPrefs.oldLayout(this)

        when (page) {
            "menu" -> renderMenu(area, scale)
            "settings" -> renderSettings(area, scale)
            "symbols" -> renderSymbols(area, scale, letterSp, specialSp)
            "emoji" -> renderEmoji(area, scale)
            "punct" -> renderPunct(area, scale, letterSp, specialSp)
            else -> {
                val nums = numberKeys()
                val dLong = if (lang == "ar") DIGIT_LONG_AR else DIGIT_LONG_EN
                buildRow(area, nums.map { KeySpec(it, weight = 1f, longOutput = dLong[it]) }, 0.82f, letterSp)
                val rows = if (oldLayout) letterRows3() else letterRows4()
                val upper = shift || autoUpper()
                displayingUpper = upper
                for ((idx, r) in rows.withIndex()) {
                    if (idx == rows.size - 1) {
                        val specs = ArrayList<KeySpec>()
                        specs.add(KeySpec("⇧", weight = 1.2f, special = true, action = { toggleShift() }))
                        for (c in r) specs.add(KeySpec(displayChar(c, upper), weight = 1f))
                        specs.add(KeySpec("⌫", weight = 1.5f, special = true, role = "back"))
                        buildRow(area, specs, 1f, letterSp)
                    } else {
                        buildRow(area, r.map { c -> KeySpec(displayChar(c, upper), weight = 1f) }, 1f, letterSp)
                    }
                }
                buildRow(area, lettersBottomRow(), if (oldLayout) 1.25f else 0.84f, specialSp)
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
        if (lang == "en") return listOf(
            "qwertyu".map { it.toString() },
            "iopasdf".map { it.toString() },
            "ghjklzx".map { it.toString() },
            "cvbnm".map { it.toString() }
        )
        if (lang == "fr") return listOf(
            "azertyu".map { it.toString() },
            "iopqsdf".map { it.toString() },
            "ghjklmw".map { it.toString() },
            "xcvbn'".map { it.toString() }
        )
        return if (shift) listOf(
            listOf("َ", "ُ", "ِ", "ً", "ٌ", "ٍ", "ّ", "ْ", "ـ"),
            listOf("ح", "ج", "د", "ذ", "ش", "س", "ي", "ب", "ل"),
            listOf("ا", "ت", "ن", "م", "ك", "ط", "ئ", "ء"),
            listOf("ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
        ) else listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ"),
            listOf("ح", "ج", "د", "ذ", "ش", "س", "ي", "ب", "ل"),
            listOf("ا", "ت", "ن", "م", "ك", "ط", "ئ", "ء"),
            listOf("ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ")
        )
    }

    private fun lettersBottomRow(): List<KeySpec> {
        val q = if (lang == "ar") "؟١٢٣" else "123"
        return listOf(
            KeySpec(q, weight = 1.15f, special = true, action = { page = "symbols"; renderKeys() }),
            KeySpec("🌐", weight = 0.85f, special = true, action = { cycleLang() }),
            KeySpec("😊", weight = 0.85f, special = true, action = { page = "emoji"; renderKeys() }),
            KeySpec(" ", output = " ", weight = 2.55f, role = "space"),
            KeySpec(".", weight = 0.85f, role = "period"),
            KeySpec("◀", weight = 0.72f, special = true, action = { moveCursor(-1) }, repeatAction = { moveCursor(-1) }),
            KeySpec("▶", weight = 0.72f, special = true, action = { moveCursor(1) }, repeatAction = { moveCursor(1) }),
            KeySpec(enterLabel, weight = 1.15f, special = true, action = { doEnter() })
        )
    }

    private fun renderSymbols(area: LinearLayout, scale: Float, letterSp: Float, specialSp: Float) {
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
            listOf("؟", "!", "،", "؛", ":", "-"),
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
        toggleRow("شريط الاقتراحات", KbPrefs.suggestOn(this)) {
            KbPrefs.setSuggestOn(this, it)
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
        toggleRow("صوت الأزرار", KbPrefs.sound(this)) { KbPrefs.setSound(this, it) }
        toggleRow("اهتزاز الأزرار", KbPrefs.haptic(this)) { KbPrefs.setHaptic(this, it) }
        toggleRow("تصحيح الإملاء", KbPrefs.autoCorrect(this)) { KbPrefs.setAutoCorrect(this, it) }
        toggleRow("حرف كبير أول الجملة", KbPrefs.autoCap(this)) { KbPrefs.setAutoCap(this, it) }
        toggleRow("مسافة تلقائية بعد النقطة", KbPrefs.autoSpace(this)) { KbPrefs.setAutoSpace(this, it) }
        for (inf in KbModel.ALL) {
            val ready = KbModel.isReady(this, inf.code)
            row("موديل صوت ${inf.title}: " + if (ready) "محمّل ✓ (اضغط للحذف)" else "تنزيل (${inf.mb} ميجا)") {
                if (ready) {
                    KbModel.delete(this, inf.code)
                    ToastCompat.show(this, "اتمسح موديل ${inf.title}")
                } else {
                    KbModel.startDownload(this, inf.code)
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
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        if (!isWordChar(text)) learnFromField()
        if (shift && lang != "ar") {
            shift = false
            renderKeys()
        } else if (text.length == 1 && text[0].isLetter() && lang != "ar" &&
            KbPrefs.autoCap(this) && autoUpper() != displayingUpper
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
        shift = !shift
        renderKeys()
    }

    private fun backspace() {
        val ic = currentInputConnection ?: return
        val et = runCatching { ic.getExtractedText(ExtractedTextRequest(), 0) }.getOrNull()
        if (et != null && et.selectionEnd > et.selectionStart) ic.commitText("", 1)
        else ic.deleteSurroundingText(1, 0)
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
        val sp = getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        if (!sp.getBoolean("kb_voice_seen", false)) {
            sp.edit().putBoolean("kb_voice_seen", true).apply()
            ToastCompat.show(this, "أول تشغيل للكتابة بالصوت بيجهّز خدمة الصوت — بعد كده تبدأ على طول")
        }
        // ٥٫٤٦: نت موجود → التعرف الأونلاين (جوجل) دايماً؛ الأوفلاين (Vosk/بدون نت) بس لما النت مقطوع
        if (isOnline()) {
            startSystemSpeech(lang, preferOffline = false)
        } else if (KbModel.isReady(this, lang)) {
            startVosk(lang)
        } else {
            startSystemSpeech(lang, preferOffline = true)
        }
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
            if (clean.isNotEmpty()) {
                learnFromField()
                scheduleRefreshSuggestions(80)
            }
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
            var audioRec: AudioRecord? = null
            try {
                val loadedModel = Model(modelDir.absolutePath)
                model = loadedModel
                val recognizer = Recognizer(loadedModel, 16000f)
                rec = recognizer
                val minBuf = AudioRecord.getMinBufferSize(
                    16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val bufSize = if (minBuf > 0) maxOf(minBuf * 2, 4096) else 4096
                val record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                audioRec = record
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    handler.post { ToastCompat.show(app, "مش قادر أفتح المايك", true) }
                } else {
                    voiceRecord = record
                    record.startRecording()
                    val buf = ByteArray(2048)
                    while (!voiceStop) {
                        val n = record.read(buf, 0, buf.size)
                        if (n > 0) {
                            val ended = recognizer.acceptWaveForm(buf, n)
                            val raw = if (ended) recognizer.result else recognizer.partialResult
                            val text = parseVoskField(raw, if (ended) "text" else "partial")
                            if (ended) {
                                if (text.isNotEmpty()) commitVoiceFinal(text)
                                else if (voiceLastPartial.isNotEmpty()) updateVoicePartial("")
                            } else if (text.isNotEmpty()) {
                                updateVoicePartial(text)
                            }
                        }
                    }
                    val fin = recognizer.finalResult
                    commitVoiceFinal(parseVoskField(fin, "text"))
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

    private fun startSystemSpeech(code: String, preferOffline: Boolean) {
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
                    if (!preferOffline && (error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_SERVER) && KbModel.isReady(this@DaftariKeyboardService, lang)
                    ) {
                        startVosk(lang)
                        return@post
                    }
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
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            // ٥٫٤٦: تقصير مهل الانتظار عشان الكلام يظهر أسرع (Partial results)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 400L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 700L)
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
