package com.daftari.app

import android.content.Context
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * قراءة نص من صورة أو صفحة ماسحة — بمحرك Tesseract المحلي.
 * ٥٫٢٣: فيه مستويين دقة:
 *  - fast = tessdata_fast (عادي، صغير)
 *  - best = tessdata_best (أعلى دقة، أكبر)
 * وكل مستوى له مجلد مستقل عشان الاتنين يعيشوا مع بعض:
 *  - fast: filesDir/tesseract/tessdata/<lang>.traineddata (نفس مكان النسخ القديمة)
 *  - best: filesDir/tesseract_best/tessdata/<lang>.traineddata
 * ملفات اللغة بتتحمّل مرة واحدة أول استخدام وبعد كده الشغل أوفلاين بالكامل.
 */
object Ocr {

    /** اللغات الافتراضية (عربي + إنجليزي). */
    const val LANGS = "ara+eng"

    data class Result(val ok: Boolean, val text: String, val message: String = "")

    /** "fast" أو "best". */
    fun normQuality(q: String?): String = if (q == "fast") "fast" else "best"

    /** "both" / "ara" / "eng" → صيغة Tesseract. */
    fun langsOf(mode: String?): String = when (mode) {
        "ara" -> "ara"
        "eng" -> "eng"
        else -> "ara+eng"
    }

    fun modelDir(ctx: Context): File = modelDir(ctx, "best")

    fun modelDir(ctx: Context, quality: String): File {
        val q = normQuality(quality)
        val base = if (q == "best") "tesseract_best" else "tesseract"
        return File(ctx.filesDir, base).apply { mkdirs() }
    }

    fun tessdataDir(ctx: Context): File = tessdataDir(ctx, "best")

    fun tessdataDir(ctx: Context, quality: String): File =
        File(modelDir(ctx, quality), "tessdata").apply { mkdirs() }

    fun modelFile(ctx: Context, lang: String): File = modelFile(ctx, lang, "best")

    fun modelFile(ctx: Context, lang: String, quality: String): File =
        File(tessdataDir(ctx, quality), "$lang.traineddata")

    /**
     * أصغر حجم مقبول لملف لغة سليم.
     * fast: ara ~١٫٥ م.ب و eng ~١٫٥ م.ب. best: ara أكبر بكتير (~٤٠+ م.ب) و eng ~١٠+ م.ب.
     */
    private fun minSize(lang: String, quality: String): Long {
        val best = normQuality(quality) == "best"
        return if (best) {
            if (lang == "ara") 5_000_000L else 2_000_000L
        } else {
            if (lang == "ara") 300_000L else 200_000L
        }
    }

    fun missingLangs(ctx: Context): List<String> = missingLangs(ctx, LANGS, "best")

    fun missingLangs(ctx: Context, langs: String, quality: String): List<String> =
        langs.split('+').map { it.trim() }.filter { it.isNotEmpty() }
            .filter { modelFile(ctx, it, quality).length() < minSize(it, quality) }

    fun isReady(ctx: Context): Boolean = isReady(ctx, LANGS, "best")

    fun isReady(ctx: Context, langs: String, quality: String): Boolean =
        missingLangs(ctx, langs, quality).isEmpty()

    private fun urlOf(lang: String, quality: String): String {
        val repo = if (normQuality(quality) == "best") "tessdata_best" else "tessdata_fast"
        return "https://raw.githubusercontent.com/tesseract-ocr/$repo/main/$lang.traineddata"
    }

    /** تحميل ملفات اللغة الناقصة (الوضع القديم: عربي+إنجليزي عادي). بيرجّع true لو بقيت جاهزة. */
    suspend fun downloadIfNeeded(ctx: Context, onProgress: (Int) -> Unit = {}): Boolean =
        downloadIfNeeded(ctx, LANGS, "best", onProgress)

    /** ٥٫٢٥: يتأكد إن موديل عربي + إنجليزي كامل بالدقة المطلوبة (الافتراضي أعلى دقة). */
    suspend fun ensureAll(ctx: Context, quality: String, onProgress: (Int) -> Unit = {}): Boolean =
        downloadIfNeeded(ctx, LANGS, normQuality(quality), onProgress)

    /** تحميل ملفات اللغة الناقصة للغة والدقة المختارين. */
    suspend fun downloadIfNeeded(
        ctx: Context,
        langs: String,
        quality: String,
        onProgress: (Int) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        val q = normQuality(quality)
        val needed = missingLangs(ctx, langs, q)
        if (needed.isEmpty()) {
            onProgress(100)
            return@withContext true
        }
        val title = if (q == "best") {
            "موديل قراءة الصور بأعلى دقة (OCR — tessdata_best) — بيتحمّل مرة واحدة"
        } else {
            "موديل قراءة الصور (OCR) — بيتحمّل مرة واحدة"
        }
        // شاشة التقدّم المشتركة: بتنوّر من أي مكان في التطبيق
        ModelDownloads.begin(title) {
            ModelDownloads.runInBackground { downloadIfNeeded(ctx, langs, q) }
        }
        for ((i, lang) in needed.withIndex()) {
            val target = modelFile(ctx, lang, q)
            val part = File(target.absolutePath + ".part")
            part.delete()
            var expected = 0L
            val saved = try {
                val conn = URL(urlOf(lang, q)).openConnection() as HttpURLConnection
                conn.connectTimeout = 20000
                conn.readTimeout = 180000
                conn.instanceFollowRedirects = true
                expected = conn.contentLengthLong.coerceAtLeast(0L)
                ModelDownloads.setTotal(expected)
                val buf = ByteArray(64 * 1024)
                conn.inputStream.use { input ->
                    part.outputStream().use { out ->
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            done += n
                            ModelDownloads.progress(done)
                        }
                    }
                }
                // فحص الحجم: الملف لازم يكون كامل، مش صفحة خطأ ولا تحميل مقطوع
                val size = part.length()
                size >= minSize(lang, q) && (expected <= 0L || size == expected)
            } catch (e: Exception) {
                false
            }
            if (!saved) {
                part.delete()
                ModelDownloads.fail("مفيش نت أو التحميل فشل. وصّل بالنت وجرّب تاني.")
                return@withContext false
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.delete()
                ModelDownloads.fail("مش قادر أحفظ الموديل على الجهاز — في مساحة كفاية؟")
                return@withContext false
            }
            onProgress(((i + 1) * 100) / needed.size)
        }
        ModelDownloads.finish()
        true
    }

    /** قراءة نص الصورة (الوضع القديم: عربي+إنجليزي عادي). */
    suspend fun recognize(
        ctx: Context,
        imagePath: String,
        onProgress: (Int) -> Unit = {}
    ): Result = recognize(ctx, imagePath, LANGS, "best", onProgress)

    /** قراءة نص الصورة باللغة والدقة المختارين. */
    suspend fun recognize(
        ctx: Context,
        imagePath: String,
        langs: String,
        quality: String,
        onProgress: (Int) -> Unit = {}
    ): Result = withContext(Dispatchers.IO) {
        val q = normQuality(quality)
        val useLangs = langs.split('+').map { it.trim() }.filter { it.isNotEmpty() }
            .joinToString("+").ifBlank { LANGS }

        val file = File(imagePath)
        if (!file.exists()) return@withContext Result(false, "", "الصورة مش موجودة على الجهاز")

        onProgress(4)
        // ٥٫٢٥: نتأكد إن العربي والإنجليزي الاتنين موجودين بنفس الدقة المختارة (الافتراضي أعلى دقة)
        if (missingLangs(ctx, LANGS, q).isNotEmpty()) {
            val ok = downloadIfNeeded(ctx, LANGS, q) { p -> onProgress((p * 40) / 100) }
            if (!ok) {
                return@withContext Result(
                    false,
                    "",
                    "مش قادر أحمّل ملف اللغة — جرّب وأنت متصل بالنت مرة واحدة"
                )
            }
        }

        val bmp = Images.load(imagePath, 2600)
            ?: return@withContext Result(false, "", "مش قادر أفتح الصورة")
        onProgress(55)

        var tess: TessBaseAPI? = null
        try {
            val api = TessBaseAPI()
            tess = api
            if (!api.init(modelDir(ctx, q).absolutePath, useLangs)) {
                return@withContext Result(false, "", "محرك القراءة مشتغلش — ملف اللغة ناقص")
            }
            onProgress(70)
            api.setImage(bmp)
            val raw = api.getUTF8Text().orEmpty()
            onProgress(100)
            val text = tidy(raw)
            if (text.isBlank()) {
                return@withContext Result(false, "", "الصورة مفيهاش نص واضح — جرّب صورة أنضف")
            }
            Result(true, text)
        } catch (e: Exception) {
            Result(false, "", "القراءة فشلت: " + (e.message ?: "خطأ غير معروف"))
        } finally {
            try {
                tess?.recycle()
            } catch (e: Exception) {
            }
            try {
                bmp.recycle()
            } catch (e: Exception) {
            }
        }
    }

    /** تنضيف بسيط: مسافات زيادة، أسطر فاضية، وعلامات مكرّرة من ضعف التعرف. */
    fun tidy(raw: String): String {
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<String>()
        for (line in lines) {
            val clean = line.replace('\t', ' ')
                .replace(Regex("[ ]{2,}"), " ")
                .trim()
            if (clean.isEmpty()) {
                if (out.isNotEmpty() && out.last().isNotEmpty()) out.add("")
            } else {
                out.add(clean)
            }
        }
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.size - 1)
        return out.joinToString("\n")
    }
}
