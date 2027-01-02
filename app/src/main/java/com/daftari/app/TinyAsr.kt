package com.daftari.app

import android.content.Context
import android.os.Looper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * ٥٫٥٨: محرك تفريغ الصوت TinyASR (مفتوح المصدر، Apache 2.0) — نسخة أوفلاين تانية جنب Vosk.
 * الموديلات (~٣٠–٣٨ ميجا للغة) مش جوه التطبيق: بتتنزّل مرة واحدة من HuggingFace
 * (TelegramMessenger/TinyASR) وتتحفظ في files/tinyasr، وبعد كده الشغل أوفلاين بالكامل.
 * المزايا: تحويل مباشر أثناء الكلام، تمريرة تانية أوضح بعد التسجيل، ترقيم وحروف كبيرة،
 * وتوقيت لكل كلمة (بيتسجّل مع التفريغ زي Vosk بالظبط).
 */
object TinyAsr {

    data class Entry(val languages: List<String>, val url: String, val version: Int) {
        val file: String get() = fileNameOf(url)
    }

    data class Picked(val code: String, val entry: Entry)

    data class Word(val text: String, val startMs: Long, val endMs: Long, val join: Boolean)

    private const val MODELS_JSON =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models.json"
    private const val HF =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"

    /** ليد للتشغيل لو مفيش نت وقت أول فتح (نفس نسخ ملف الموديلات الرسمي). */
    private val FALLBACK: List<Entry> = listOf(
        Entry(listOf("tinylid"), HF + "tinylid.bin.gz", 10),
        Entry(listOf("tinypar"), HF + "tinypar.tpar.gz", 10),
        Entry(listOf("silero-vad"), HF + "silero_vad.onnx.gz", 10),
        Entry(listOf("en-US", "en-CA", "en-GB", "en-AU"), HF + "en.tzf.gz", 11),
        Entry(listOf("en", "ru", "uk"), HF + "en-ru-uk.tzf.gz", 10),
        Entry(listOf("fr", "de"), HF + "fr-de.tzf.gz", 10),
        Entry(
            listOf(
                "ar", "ar-EG", "ar-Levantine", "ar-Gulf", "ar-IQ", "ar-MA", "ar-DZ",
                "ar-TN", "ar-LY", "ar-SD", "ar-YE", "ar-MR"
            ),
            HF + "ar.tzf.gz", 10
        )
    )

    val LANGS: List<String> = listOf("ar", "en", "fr")

    fun langLabel(code: String): String = when (code) {
        "ar" -> "العربية"
        "en" -> "English"
        "fr" -> "Français"
        else -> code
    }

    fun fileNameOf(url: String): String {
        val b = url.substringAfterLast('/')
        return if (b.endsWith(".gz")) b.dropLast(3) else b
    }

    fun root(ctx: Context): File =
        File(ctx.applicationContext.filesDir, "tinyasr").apply { mkdirs() }

    fun vadFile(ctx: Context): File = File(root(ctx), "silero_vad.onnx")
    fun paraFile(ctx: Context): File = File(root(ctx), "tinypar.tpar")
    fun lidFile(ctx: Context): File = File(root(ctx), "tinylid.bin")

    private fun jsonFile(ctx: Context) = File(root(ctx), "models.json")

    private fun baseKey(code: String): String {
        val c = code.replace('_', '-').lowercase()
        return if (c == "tinylid" || c == "tinypar" || c == "silero-vad") c
        else c.substringBefore('-')
    }

    private val libVer: Int by lazy {
        if (TinyAsrNative.available) {
            runCatching { TinyAsrNative.version() }.getOrDefault(10).coerceAtLeast(10)
        } else 0
    }

    fun libVersion(): Int = libVer

    private fun parseEntries(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val langs = ArrayList<String>()
            val la = o.optJSONArray("languages")
            if (la != null) {
                for (j in 0 until la.length()) {
                    val s = la.optString(j)
                    if (s.isNotBlank()) langs.add(s)
                }
            }
            val url = o.optString("model", "")
            val ver = o.optInt("version", 0)
            if (url.isNotBlank() && langs.isNotEmpty()) out.add(Entry(langs, url, ver))
        }
        return out
    }

    @Volatile private var cachedEntries: List<Entry>? = null
    @Volatile private var cachedAt = 0L
    @Volatile private var cachedFor: File? = null

    private fun entries(ctx: Context): List<Entry> {
        val app = ctx.applicationContext
        val cacheFile = jsonFile(app)
        val now = System.currentTimeMillis()
        val mem = cachedEntries
        if (mem != null && cachedFor == cacheFile && now - cachedAt < 6L * 3600_000L) return mem
        val fresh = cacheFile.exists() && now - cacheFile.lastModified() < 24L * 3600_000L
        val mainThread = runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)
        if (!fresh && !mainThread) {
            runCatching {
                val conn = URL(MODELS_JSON).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 20000
                conn.setRequestProperty("User-Agent", "Daftari/5.58")
                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                if (txt.trim().startsWith("[") && txt.length > 50) cacheFile.writeText(txt)
            }
        }
        val disk = if (cacheFile.exists()) {
            runCatching { parseEntries(cacheFile.readText()) }.getOrDefault(emptyList())
        } else emptyList()
        val list = if (disk.isNotEmpty()) disk else FALLBACK
        cachedEntries = list
        cachedAt = now
        cachedFor = cacheFile
        return list
    }

    private fun pick(list: List<Entry>, lang: String): Picked? {
        val ver = libVer
        if (ver <= 0) return null
        val wanted = lang.lowercase()
        val helper = wanted == "tinylid" || wanted == "tinypar" || wanted == "silero-vad"
        if (helper) {
            var best: Entry? = null
            for (e in list) {
                if (e.version > ver) continue
                if (e.languages.any { it.lowercase() == wanted }) {
                    val cur = best
                    if (cur == null || e.version > cur.version) best = e
                }
            }
            val b = best ?: return null
            return Picked(wanted, b)
        }
        var bestEntry: Entry? = null
        var bestVer = -1
        var bestCount = -1
        for (e in list) {
            if (e.version > ver) continue
            val codes = e.languages.filter { baseKey(it) == wanted }
            if (codes.isEmpty()) continue
            if (e.version > bestVer || (e.version == bestVer && codes.size > bestCount)) {
                bestVer = e.version
                bestCount = codes.size
                bestEntry = e
            }
        }
        val e = bestEntry ?: return null
        val code = e.languages.firstOrNull { baseKey(it) == wanted } ?: wanted
        return Picked(code, e)
    }

    fun entryFor(ctx: Context, lang: String): Picked? = pick(entries(ctx), lang)

    fun codeFor(ctx: Context, lang: String): String = entryFor(ctx, lang)?.code ?: lang

    private fun tzfFile(ctx: Context, lang: String): File? =
        entryFor(ctx, lang)?.entry?.let { File(root(ctx), it.file) }

    /** الموديل جاهز: ملف اللغة + ملف VAD موجودين وبحجم معقول. */
    fun isReady(ctx: Context, lang: String): Boolean {
        if (!TinyAsrNative.available) return false
        val f = tzfFile(ctx.applicationContext, lang) ?: return false
        val v = vadFile(ctx.applicationContext)
        return f.exists() && f.length() > 100_000L && v.exists() && v.length() > 100_000L
    }

    fun isAnyReady(ctx: Context): Boolean = LANGS.any { isReady(ctx, it) }

    fun delete(ctx: Context, lang: String) {
        val app = ctx.applicationContext
        val p = entryFor(app, lang) ?: return
        runCatching { File(root(app), p.entry.file).delete() }
    }

    fun startDownload(ctx: Context, lang: String) {
        val app = ctx.applicationContext
        if (isReady(app, lang)) {
            ToastCompat.show(app, "موديل TinyASR ${langLabel(lang)} محمّل ✓")
            return
        }
        if (!TinyAsrNative.available) {
            ToastCompat.show(app, "مكتبة TinyASR مش موجودة في النسخة دي", true)
            return
        }
        ModelDownloads.begin("موديل TinyASR — ${langLabel(lang)} (~٣٥ ميجا)") {
            ModelDownloads.runInBackground { download(app, lang) }
        }
        ModelDownloads.runInBackground { download(app, lang) }
    }

    /** تنزيل موديل لغة + VAD (إلزامي) + tinylid + tinypar (اختياري). */
    suspend fun download(ctx: Context, lang: String): Boolean = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        if (!TinyAsrNative.available) {
            ModelDownloads.fail("مكتبة TinyASR مش موجودة في النسخة دي")
            return@withContext false
        }
        val list = entries(app)
        val p = pick(list, lang)
        if (p == null) {
            ModelDownloads.fail("مش قادر أجيب قائمة الموديلات — وصّل بالنت وجرّب تاني.")
            return@withContext false
        }
        val jobs = ArrayList<Pair<Entry, Boolean>>()
        jobs.add(p.entry to true)
        pick(list, "silero-vad")?.let { jobs.add(it.entry to true) }
        pick(list, "tinylid")?.let { jobs.add(it.entry to false) }
        pick(list, "tinypar")?.let { jobs.add(it.entry to false) }
        var doneBase = 0L
        var totalKnown = 0L
        val seen = HashSet<String>()
        for ((entry, required) in jobs) {
            val out = File(root(app), fileNameOf(entry.url))
            if (!seen.add(out.name)) continue
            if (out.exists() && out.length() > 100_000L) continue
            var fileTotal = 0L
            val ok = downloadGz(entry.url, out) { got, len ->
                if (len > 0) fileTotal = len
                if (fileTotal > 0) totalKnown = maxOf(totalKnown, doneBase + fileTotal)
                if (totalKnown > 0) ModelDownloads.setTotal(totalKnown)
                ModelDownloads.progress(doneBase + got)
            }
            if (ok) {
                doneBase += out.length()
                if (totalKnown < doneBase) totalKnown = doneBase
                ModelDownloads.setTotal(totalKnown)
                ModelDownloads.progress(doneBase)
            } else if (required) {
                ModelDownloads.fail("التحميل فشل — وصّل بالنت وجرّب تاني.")
                return@withContext false
            }
        }
        if (!isReady(app, lang)) {
            ModelDownloads.fail("الموديل نزل بس مش مكتمل — جرّب تاني.")
            return@withContext false
        }
        ModelDownloads.finish()
        true
    }

    private class CountingStream(
        private val inner: InputStream,
        private val onBytes: (Long) -> Unit
    ) : InputStream() {
        override fun read(): Int {
            val b = inner.read()
            if (b >= 0) onBytes(1L)
            return b
        }

        override fun read(b: ByteArray): Int = read(b, 0, b.size)
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = inner.read(b, off, len)
            if (n > 0) onBytes(n.toLong())
            return n
        }

        override fun close() = inner.close()
    }

    private fun downloadGz(url: String, out: File, onProgress: (Long, Long) -> Unit): Boolean {
        val part = File(out.parentFile, out.name + ".part")
        runCatching { part.delete() }
        var ok = false
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 180000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Daftari/5.58")
            val len = conn.contentLengthLong.coerceAtLeast(0L)
            var got = 0L
            conn.inputStream.use { raw ->
                val counting = CountingStream(raw) { n ->
                    got += n
                    onProgress(got, len)
                }
                BufferedInputStream(GZIPInputStream(counting, 128 * 1024)).use { gz ->
                    FileOutputStream(part).use { fos ->
                        val buf = ByteArray(128 * 1024)
                        while (true) {
                            val n = gz.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                        }
                    }
                }
            }
            if (part.length() > 100_000L) {
                runCatching { out.delete() }
                if (part.renameTo(out)) ok = true
            }
        } catch (e: Throwable) {
            ok = false
        }
        if (!ok) runCatching { part.delete() }
        return ok
    }

    // ------------------------------------------------ تحميل الموديل واستدعاؤه

    private val lock = Any()
    private val loaded = HashMap<String, Long>()

    private fun modelPtr(ctx: Context, lang: String): Long? = synchronized(lock) {
        if (!TinyAsrNative.available) return null
        val app = ctx.applicationContext
        val picked = entryFor(app, lang) ?: return null
        val asr = File(root(app), picked.entry.file)
        val vad = vadFile(app)
        if (!asr.exists() || !vad.exists()) return null
        val key = picked.code + "|" + asr.absolutePath
        val existing = loaded[key]
        if (existing != null && existing != 0L) return existing
        // نخلي موديل واحد محمّل في الرام (حوالي ١٢٠ ميجا) — القديم بيتفك بأمان
        for (k in loaded.keys.toList()) {
            val v = loaded.remove(k)
            if (v != null && v != 0L) runCatching { TinyAsrNative.free(v) }
        }
        val m = TinyAsrNative.load(asr.absolutePath, vad.absolutePath)
        if (m == 0L) return null
        val para = paraFile(app)
        if (para.exists() && para.length() > 10_000L) {
            runCatching { TinyAsrNative.setParaFile(m, para.absolutePath) }
        }
        loaded[key] = m
        m
    }

    // ------------------------------------------------ كلمات وشظايا JSON

    private fun wordsText(arr: JSONArray?, sb: StringBuilder) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("text", "")
            if (t.isEmpty()) continue
            val join = o.optBoolean("join", false)
            if (join) {
                sb.append(t)
            } else {
                if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ") && !t.startsWith("\n")) {
                    sb.append(' ')
                }
                sb.append(t)
            }
        }
    }

    private fun appendWords(words: JSONArray?, list: MutableList<Word>, sb: StringBuilder) {
        if (words == null) return
        for (i in 0 until words.length()) {
            val o = words.optJSONObject(i) ?: continue
            val t = o.optString("text", "")
            if (t.isEmpty()) continue
            val st = (o.optDouble("start", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
            val en = (o.optDouble("end", st / 1000.0) * 1000.0).toLong().coerceAtLeast(st)
            val join = o.optBoolean("join", false)
            list.add(Word(t, st, en, join))
            if (join) {
                sb.append(t)
            } else {
                if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ") && !t.startsWith("\n")) {
                    sb.append(' ')
                }
                sb.append(t)
            }
        }
    }

    private fun joinWords(words: List<Word>): String {
        val sb = StringBuilder()
        for (w in words) {
            if (w.join) {
                sb.append(w.text)
            } else {
                if (sb.isNotEmpty() && !sb.endsWith("\n") && !sb.endsWith(" ") && !w.text.startsWith("\n")) {
                    sb.append(' ')
                }
                sb.append(w.text)
            }
        }
        return sb.toString()
    }

    /** جلسة تحويل مباشر (live) — بتترجم أثناء الكلام: كلمات نهائية + جزء مفتوح. */
    class Live(private val ptr: Long) {

        private val committed = StringBuilder()
        var partialText: String = ""
            private set

        val finalText: String get() = committed.toString()
        val fullText: String
            get() {
                val p = partialText
                return if (p.isEmpty()) finalText
                else if (finalText.isEmpty()) p
                else finalText + (if (finalText.endsWith("\n")) "" else " ") + p
            }

        fun push(pcm: FloatArray): Boolean = handle(TinyAsrNative.sessionPush(ptr, pcm))

        fun finish(): Boolean = handle(TinyAsrNative.sessionFinish(ptr))

        fun free() {
            runCatching { TinyAsrNative.sessionFree(ptr) }
        }

        private fun handle(js: String?): Boolean {
            if (js.isNullOrBlank()) return false
            val before = committed.toString() + "|" + partialText
            runCatching {
                val arr = JSONArray(js)
                for (i in 0 until arr.length()) {
                    val ev = arr.optJSONObject(i) ?: continue
                    when (ev.optString("type")) {
                        "commit" -> {
                            val tmp = ArrayList<Word>()
                            appendWords(ev.optJSONArray("words"), tmp, committed)
                        }
                        "replace" -> {
                            committed.setLength(0)
                            val tmp = ArrayList<Word>()
                            appendWords(ev.optJSONArray("words"), tmp, committed)
                        }
                        "partial" -> {
                            val sb = StringBuilder()
                            wordsText(ev.optJSONArray("open"), sb)
                            wordsText(ev.optJSONArray("tail"), sb)
                            partialText = sb.toString().trim()
                        }
                        "eou" -> Unit
                    }
                }
            }
            val after = committed.toString() + "|" + partialText
            return after != before
        }
    }

    fun sessionNew(ctx: Context, lang: String): Live? {
        if (!TinyAsrNative.available) return null
        val app = ctx.applicationContext
        val m = modelPtr(app, lang) ?: return null
        val code = codeFor(app, lang)
        val s = TinyAsrNative.sessionNew(m, code)
        if (s == 0L) return null
        return Live(s)
    }

    // ------------------------------------------------ تفريغ ملف/تسجيل (تمريرة كاملة)

    private fun toFloat(pcm: ByteArray, startSample: Int, count: Int): FloatArray {
        val arr = FloatArray(count)
        for (i in 0 until count) {
            val idx = (startSample + i) * 2
            if (idx + 1 >= pcm.size) break
            val lo = pcm[idx].toInt() and 0xFF
            val hi = pcm[idx + 1].toInt()
            arr[i] = (((hi shl 8) or lo).toShort()).toFloat() / 32768f
        }
        return arr
    }

    private fun drainFile(f: Long, words: MutableList<Word>, text: StringBuilder) {
        while (true) {
            val js = TinyAsrNative.fileNext(f) ?: break
            runCatching {
                val arr = JSONArray(js)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val t = o.optString("text", "")
                    if (t.isEmpty()) continue
                    val st = (o.optDouble("start", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                    val en = (o.optDouble("end", st / 1000.0) * 1000.0).toLong().coerceAtLeast(st)
                    val join = o.optBoolean("join", false)
                    words.add(Word(t, st, en, join))
                    if (join) {
                        text.append(t)
                    } else {
                        if (text.isNotEmpty() && !text.endsWith("\n") && !text.endsWith(" ") && !t.startsWith("\n")) {
                            text.append(' ')
                        }
                        text.append(t)
                    }
                }
            }
        }
    }

    /** تفريغ PCM ١٦ كيلوهرتز ١٦ بت مونو (تمريرة كاملة — أدق من المباشر، بترقيم وحروف كبيرة وتوقيت كلمات). */
    fun transcribePcm(
        ctx: Context,
        pcm: ByteArray,
        lang: String,
        onProgress: (Int) -> Unit = {}
    ): Transcribe.Result {
        if (!TinyAsrNative.available) {
            return Transcribe.Result(false, "", "مكتبة TinyASR مش موجودة في النسخة دي")
        }
        val app = ctx.applicationContext
        if (!isReady(app, lang)) {
            return Transcribe.Result(false, "", "موديل TinyASR ${langLabel(lang)} مش محمّل — نزّله الأول")
        }
        val m = modelPtr(app, lang) ?: return Transcribe.Result(
            false, "", "مش قادر أحمّل موديل TinyASR: " + runCatching { TinyAsrNative.lastError() }.getOrDefault("")
        )
        val code = codeFor(app, lang)
        val f = TinyAsrNative.fileNew(m, code, 0)
        if (f == 0L) {
            return Transcribe.Result(
                false, "", "مش قادر أبدأ التفريغ: " + runCatching { TinyAsrNative.lastError() }.getOrDefault("")
            )
        }
        val words = ArrayList<Word>()
        val text = StringBuilder()
        val totalSamples = pcm.size / 2
        var pos = 0
        try {
            val chunk = 16000
            while (pos < totalSamples) {
                val n = minOf(chunk, totalSamples - pos)
                val arr = toFloat(pcm, pos, n)
                TinyAsrNative.filePush(f, arr)
                drainFile(f, words, text)
                pos += n
                val pct = if (totalSamples > 0) (pos * 85 / totalSamples).coerceIn(0, 85) else 85
                onProgress(pct)
            }
            TinyAsrNative.fileFinish(f)
            drainFile(f, words, text)
            onProgress(100)
        } catch (e: Throwable) {
            return Transcribe.Result(false, "", "التفريغ فشل: " + (e.message ?: "خطأ غير معروف"))
        } finally {
            runCatching { TinyAsrNative.fileFree(f) }
        }
        val clean = Transcribe.tidy(text.toString())
        if (clean.isBlank()) {
            return Transcribe.Result(false, "", "مفيش كلام واضح في التسجيل ده")
        }
        val durMs = totalSamples * 1000L / 16000L
        return Transcribe.Result(true, clean, "", buildSegs(words, clean, durMs))
    }

    /** تفريغ ملف صوتي (m4a/mp3/wav…) بالكامل عبر TinyASR. */
    fun transcribeAudio(
        ctx: Context,
        audio: File,
        lang: String = "ar",
        onProgress: (Int) -> Unit = {}
    ): Transcribe.Result {
        if (!audio.exists()) return Transcribe.Result(false, "", "ملف التسجيل مش موجود")
        val pcm = Transcribe.decodeToPcm16k(audio)
            ?: return Transcribe.Result(false, "", "مش قادر أقرأ الصوت من الملف ده")
        if (pcm.isEmpty()) return Transcribe.Result(false, "", "التسجيل فاضي")
        onProgress(3)
        return transcribePcm(ctx, pcm, lang) { p ->
            onProgress((3 + p * 96 / 100).coerceIn(0, 100))
        }
    }

    private fun buildSegs(words: List<Word>, clean: String, durMs: Long): List<Transcribe.Seg> {
        val out = ArrayList<Transcribe.Seg>()
        var cur = ArrayList<Word>()
        fun flush() {
            if (cur.isEmpty()) return
            val txt = joinWords(cur).trim()
            if (txt.isNotEmpty()) {
                out.add(Transcribe.Seg(cur.first().startMs, cur.last().endMs.coerceAtLeast(cur.first().startMs), txt))
            }
            cur = ArrayList()
        }
        for (w in words) {
            if (cur.isNotEmpty()) {
                val gap = w.startMs - cur.last().endMs
                val lastTxt = cur.last().text
                val sentenceEnd = lastTxt.endsWith(".") || lastTxt.endsWith("!") ||
                    lastTxt.endsWith("?") || lastTxt.endsWith("؟") || lastTxt.endsWith("…") ||
                    lastTxt.endsWith(":")
                if (gap > 700 || sentenceEnd || cur.size >= 12) flush()
            }
            cur.add(w)
        }
        flush()
        if (out.isEmpty()) return Transcribe.fallbackSegments(clean, durMs)
        return out
    }

    // ------------------------------------------------ تمييز اللغة (tinylid)

    fun detectLang(ctx: Context, pcm: ByteArray, candidates: List<String> = LANGS): String? {
        if (!TinyAsrNative.available) return null
        val app = ctx.applicationContext
        val lidF = lidFile(app)
        if (!lidF.exists() || lidF.length() < 10_000L) return null
        val lid = TinyAsrNative.lidLoad(lidF.absolutePath)
        if (lid == 0L) return null
        try {
            val vad = vadFile(app)
            if (vad.exists()) runCatching { TinyAsrNative.lidSetVad(lid, vad.absolutePath) }
            val samples = minOf(pcm.size / 2, 16000 * 30)
            if (samples < 8000) return null
            val arr = toFloat(pcm, 0, samples)
            val cands = ArrayList<String>()
            for (c in candidates) {
                val picked = entryFor(app, c)
                val code = picked?.code ?: c
                if (!cands.contains(code)) cands.add(code)
            }
            val res = TinyAsrNative.lidDetect(lid, arr, cands.joinToString(",")) ?: return null
            val code = res.substringBefore('\t')
            val p = res.substringAfter('\t', "0").toFloatOrNull() ?: 0f
            if (p < 0.4f) return null
            val base = code.replace('_', '-').substringBefore('-').lowercase()
            return candidates.firstOrNull { it == base } ?: base.takeIf { it in LANGS }
        } catch (e: Throwable) {
            return null
        } finally {
            runCatching { TinyAsrNative.lidFree(lid) }
        }
    }
}
