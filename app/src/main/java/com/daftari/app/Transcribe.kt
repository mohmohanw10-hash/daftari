package com.daftari.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * تفريغ التسجيل لنص — بمحرك Vosk المحلي.
 * موديل العربية بيتحمّل مرة واحدة (٣١٨ م.ب تقريبًا) وبعد كده التحويل أوفلاين بالكامل.
 * الموديل مش جوه التطبيق — التحميل بشاشة تقدّم مشتركة (ميجا / المجموع).
 */
object Transcribe {

    /**
     * ٥٫٢٣: أفضل موديل عربي متاح على alphacephei من ناحية WER:
     * - vosk-model-ar-mgb2-0.4: WER 16.40 على MGB-2 dev (318 م.ب) — الأفضل المنشور، لسه هو الافتراضي.
     * - vosk-model-ar-0.22-linto-1.1.0: أحدث بس 1.3 جيجا وWER 28.50 (أوحش) فمش الافتراضي.
     * - vosk-model-small-ar-0.3: حوالي 100 م.ب بس WER مش منشور.
     * ولو فيه أي موديل تاني نازل على الجهاز بنفس الهيكل بنستخدمه (عشان لو الافتراضي ناقص).
     */
    private const val MODEL_DIR_NAME = "vosk-model-ar-mgb2-0.4"
    private val MODEL_CANDIDATES = listOf(
        "vosk-model-ar-mgb2-0.4",
        "vosk-model-ar-0.22-linto-1.1.0",
        "vosk-model-small-ar-0.3"
    )

    /** ٥٫٢٣: سطر/جملة من التفريغ بتوقيت بدايتها ونهايتها بالمللي ثانية. */
    data class Seg(val startMs: Long, val endMs: Long, val text: String)

    data class Result(
        val ok: Boolean,
        val text: String,
        val message: String = "",
        val segments: List<Seg> = emptyList()
    )

    fun baseDir(ctx: Context): File = File(ctx.filesDir, "vosk").apply { mkdirs() }

    private fun isUsableDir(d: File): Boolean =
        File(d, "am").isDirectory || File(d, "conf").isDirectory

    fun modelPath(ctx: Context): File {
        val models = File(baseDir(ctx), "models")
        for (name in MODEL_CANDIDATES) {
            val d = File(models, name)
            if (isUsableDir(d)) return d
        }
        val other = runCatching {
            models.listFiles()?.firstOrNull { it.isDirectory && isUsableDir(it) }
        }.getOrNull()
        if (other != null) return other
        return File(models, MODEL_DIR_NAME)
    }

    fun isVoskReady(ctx: Context): Boolean = isUsableDir(modelPath(ctx))

    /** ٥٫٥٨: المحرك الأوفلاين المختار في الإعدادات (tinyasr / vosk). */
    fun tinyChosen(ctx: Context): Boolean {
        val sp = ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        return (sp.getString("offline_engine", "tinyasr") ?: "tinyasr") != "vosk"
    }

    /** ٥٫٥٨: فيه محرك تفريغ جاهز — TinyASR لو مختار ومحمّل، أو Vosk. */
    fun isReady(ctx: Context): Boolean =
        (tinyChosen(ctx) && TinyAsr.isReady(ctx, "ar")) || isVoskReady(ctx)

    private fun zipUrl(): String = "https://alphacephei.com/vosk/models/$MODEL_DIR_NAME.zip"

    /** تحميل الموديل وفك ضغطه. onProgress بين ٠..١٠٠ (النسبة، البايتات المتفّلة). */
    suspend fun downloadModel(
        ctx: Context,
        onProgress: (Int, Long) -> Unit = { _, _ -> }
    ): Boolean = withContext(Dispatchers.IO) {
        if (isReady(ctx)) {
            onProgress(100, 0L)
            return@withContext true
        }
        // ٥٫٥٨: لو المحرك المختار TinyASR ومكتبته موجودة: ننزّل موديله (~٣٥ ميجا) بدل موديل Vosk الكبير
        if (tinyChosen(ctx) && TinyAsrNative.available) {
            ModelDownloads.begin("موديل تفريغ التسجيل (TinyASR) — حوالي ٣٥ ميجا") {
                ModelDownloads.runInBackground { downloadModel(ctx) }
            }
            val ok = TinyAsr.download(ctx, "ar")
            if (ok) {
                onProgress(100, 0L)
                return@withContext true
            }
            return@withContext false
        }
        // شاشة التقدّم المشتركة (ميجا / المجموع) مع زرار «جرّب تاني»
        ModelDownloads.begin("موديل تفريغ التسجيل (Vosk) — حوالي ٣١٨ ميجا") {
            ModelDownloads.runInBackground { downloadModel(ctx) }
        }
        val zip = File(baseDir(ctx), "model.zip")
        val part = File(baseDir(ctx), "model.zip.part")
        part.delete()
        var total = 0L
        val downloaded = try {
            val conn = URL(zipUrl()).openConnection() as HttpURLConnection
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
                        if (total > 0) onProgress(((done * 90) / total).toInt(), done)
                    }
                }
            }
            // فحص الحجم: الملف لازم يكون كامل زي ما السيرفر قال، مش تحميل مقطوع
            val size = part.length()
            size > 5_000_000L && (total <= 0L || size == total)
        } catch (e: Exception) {
            false
        }
        if (!downloaded) {
            part.delete()
            ModelDownloads.fail("مفيش نت أو التحميل فشل. وصّل بالنت وجرّب تاني.")
            return@withContext false
        }
        if (zip.exists()) zip.delete()
        if (!part.renameTo(zip)) {
            part.delete()
            ModelDownloads.fail("مش قادر أحفظ الموديل على الجهاز — في مساحة كفاية؟")
            return@withContext false
        }
        ModelDownloads.progress(total)
        onProgress(92, total)
        val unzipped = unzip(zip, File(baseDir(ctx), "models"))
        zip.delete()
        if (!unzipped || !isReady(ctx)) {
            ModelDownloads.fail("الملف اتحمّل بس فك الضغط فشل — جرّب تاني.")
            return@withContext false
        }
        onProgress(100, total)
        ModelDownloads.progress(total)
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

    /** تفريغ ملف تسجيل (m4a) لنص. onProgress بين ٠..١٠٠. */
    suspend fun transcribe(
        ctx: Context,
        audio: File,
        onProgress: (Int) -> Unit = {},
        forceVosk: Boolean = false
    ): Result = withContext(Dispatchers.IO) {
        if (!audio.exists()) return@withContext Result(false, "", "ملف التسجيل مش موجود")
        if (!isReady(ctx)) {
            return@withContext Result(
                false,
                "",
                "موديل التفريغ مش محمّل — حمّله من زرار «تفريغ تلقائي» الأول"
            )
        }
        // ٥٫٥٨: TinyASR أولاً لو مختار وجاهز (تمريرة كاملة أدق + ترقيم وحروف كبيرة + توقيت كلمات)
        if (!forceVosk && tinyChosen(ctx) && TinyAsrNative.available && TinyAsr.isReady(ctx, "ar")) {
            onProgress(3)
            val tr = TinyAsr.transcribeAudio(ctx, audio, "ar") { p -> onProgress(p) }
            if (tr.ok) return@withContext tr
            if (!isVoskReady(ctx)) return@withContext tr
            onProgress(5)
        }
        if (!isVoskReady(ctx)) {
            return@withContext Result(
                false,
                "",
                "موديل التفريغ مش محمّل — حمّله من زرار «تفريغ تلقائي» الأول"
            )
        }
        onProgress(5)
        val pcm = decodeToPcm16k(audio) ?: return@withContext Result(
            false,
            "",
            "مش قادر أقرأ الصوت من الملف ده"
        )
        if (pcm.isEmpty()) return@withContext Result(false, "", "التسجيل فاضي")
        onProgress(30)

        var model: Model? = null
        var recognizer: Recognizer? = null
        try {
            val loaded = Model(modelPath(ctx).absolutePath)
            model = loaded
            val rec = Recognizer(loaded, 16000f)
            recognizer = rec
            // ٥٫٢٣: نجيب توقيت كل كلمة من Vosk (بالـreflection عشان ما نعتمدش على إصدار)
            runCatching {
                val m = rec.javaClass.getMethod("setWords", java.lang.Boolean.TYPE)
                m.invoke(rec, true)
            }
            val chunk = 8000
            var pos = 0
            val text = StringBuilder()
            val wordsAll = ArrayList<TranscribeWord>()
            while (pos < pcm.size) {
                val n = minOf(chunk, pcm.size - pos)
                val buf = ByteArray(n)
                System.arraycopy(pcm, pos, buf, 0, n)
                val ended = rec.acceptWaveForm(buf, n)
                if (ended) {
                    val json = rec.result
                    if (!json.isNullOrBlank()) appendTextAndWords(json, text, wordsAll)
                }
                pos += n
                val pct = 30 + ((pos * 55) / pcm.size.coerceAtLeast(1))
                onProgress(pct.coerceIn(30, 85))
            }
            val finalJson = rec.finalResult
            appendTextAndWords(finalJson, text, wordsAll)
            onProgress(100)
            val clean = tidy(text.toString())
            if (clean.isBlank()) {
                return@withContext Result(false, "", "مفيش كلام واضح في التسجيل ده")
            }
            val timing = if (wordsAll.isNotEmpty()) buildSegments(wordsAll)
            else fallbackSegments(clean, pcm.size / 2L * 1000L / 16000L)
            Result(true, clean, "", timing)
        } catch (e: Exception) {
            Result(false, "", "التفريغ فشل: " + (e.message ?: "خطأ غير معروف"))
        } finally {
            try {
                recognizer?.close()
            } catch (e: Exception) {
            }
            try {
                model?.close()
            } catch (e: Exception) {
            }
        }
    }

    private fun textOf(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JSONObject(json).optString("text", "")
        } catch (e: Exception) {
            ""
        }
    }

    /** ٥٫٢٣: كلمة بتوقيتها من Vosk. */
    private data class TranscribeWord(val word: String, val startMs: Long, val endMs: Long)

    /** بيضيف نص النتيجة (نص + كلمات بتوقيت) من JSON بتاع Vosk. */
    private fun appendTextAndWords(
        json: String?,
        sb: StringBuilder,
        words: MutableList<TranscribeWord>
    ) {
        if (json.isNullOrBlank()) return
        try {
            val o = JSONObject(json)
            val t = o.optString("text", "").trim()
            if (t.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(t)
            }
            val arr = o.optJSONArray("result")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val w = arr.optJSONObject(i) ?: continue
                    val word = w.optString("word", "").trim()
                    if (word.isEmpty()) continue
                    val st = (w.optDouble("start", 0.0) * 1000.0).toLong().coerceAtLeast(0L)
                    val en = (w.optDouble("end", 0.0) * 1000.0).toLong().coerceAtLeast(st)
                    words.add(TranscribeWord(word, st, en))
                }
            }
        } catch (e: Exception) {
        }
    }

    /** تجميع الكلمات في جمل/أسطر: وقفة أطول من ٠٫٧ ثانية، أو نهاية جملة، أو ١٢ كلمة. */
    private fun buildSegments(words: List<TranscribeWord>): List<Seg> {
        val out = ArrayList<Seg>()
        var cur = ArrayList<TranscribeWord>()
        fun flush() {
            if (cur.isEmpty()) return
            val txt = cur.joinToString(" ") { it.word }.trim()
            if (txt.isNotEmpty()) {
                out.add(Seg(cur.first().startMs, cur.last().endMs.coerceAtLeast(cur.first().startMs), txt))
            }
            cur = ArrayList()
        }
        for (w in words) {
            if (cur.isNotEmpty()) {
                val gap = w.startMs - cur.last().endMs
                val lastTxt = cur.last().word
                val sentenceEnd = lastTxt.endsWith(".") || lastTxt.endsWith("!") ||
                    lastTxt.endsWith("?") || lastTxt.endsWith("؟") || lastTxt.endsWith("…")
                if (gap > 700 || sentenceEnd || cur.size >= 12) flush()
            }
            cur.add(w)
        }
        flush()
        return out
    }

    /** لو مفيش توقيت كلمات: نقسم النص بالتساوي على طول التسجيل (زي النسخ القديمة). */
    internal fun fallbackSegments(clean: String, durationMs: Long): List<Seg> {
        val lines = TranscriptNotes.linesOf(clean)
        if (lines.isEmpty()) return listOf(Seg(0L, durationMs.coerceAtLeast(0L), clean))
        val dur = durationMs.coerceAtLeast(lines.size.toLong() * 1000L)
        val step = dur / lines.size
        return lines.mapIndexed { i, line -> Seg(i * step, (i + 1) * step, line) }
    }

    fun segsToJson(segs: List<Seg>): String {
        if (segs.isEmpty()) return ""
        val arr = JSONArray()
        for (s in segs) {
            val o = JSONObject()
            o.put("s", s.startMs)
            o.put("e", s.endMs)
            o.put("t", s.text)
            arr.put(o)
        }
        return arr.toString()
    }

    fun segsFromJson(raw: String?): List<Seg> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<Seg>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("t", "")
                if (t.isBlank()) continue
                val s = o.optLong("s", 0L)
                out.add(Seg(s, o.optLong("e", s), t))
            }
        } catch (e: Exception) {
        }
        return out
    }

    /** فك ترميز الصوت وتحويله لـ PCM ١٦ كيلو هرتز مونو ١٦ بت. */
    internal fun decodeToPcm16k(file: File): ByteArray? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
        } catch (e: Exception) {
            extractor.release()
            return null
        }
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = if (f.containsKey(MediaFormat.KEY_MIME)) f.getString(MediaFormat.KEY_MIME) else null
            if (mime != null && mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release()
            return null
        }
        val srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
            44100
        }
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
        } else {
            1
        }
        val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
        extractor.selectTrack(trackIndex)

        val codec = try {
            MediaCodec.createDecoderByType(mime)
        } catch (e: Exception) {
            extractor.release()
            return null
        }
        try {
            codec.configure(format, null, null, 0)
            codec.start()
        } catch (e: Exception) {
            try {
                codec.release()
            } catch (ignored: Exception) {
            }
            extractor.release()
            return null
        }

        val out = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        val resampler = Resampler(srcRate)
        val maxBytes = 60L * 60L * 16000L * 2L // ساعة كحد أقصى
        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        var size = -1
                        if (buffer != null) {
                            size = extractor.readSampleData(buffer, 0)
                        }
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10000)
                if (outIndex >= 0) {
                    if (info.size > 0) {
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            buffer.get(chunk)
                            val samples = bytesToShorts(chunk, channels)
                            val down = resampler.feed(samples)
                            out.write(down)
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        outputDone = true
                    }
                    if (out.size().toLong() > maxBytes) outputDone = true
                } else if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    // لو خلص الدخل ومفيش خرج جديد، نخرج بدل ما نلف للأبد
                    outputDone = true
                }
            }
        } catch (e: Exception) {
            // بنكمّل بالنص اللي اتقرأ لحد هنا
        } finally {
            try {
                codec.stop()
            } catch (e: Exception) {
            }
            try {
                codec.release()
            } catch (e: Exception) {
            }
            extractor.release()
        }
        return out.toByteArray()
    }

    private fun bytesToShorts(bytes: ByteArray, channels: Int): ShortArray {
        val frames = bytes.size / (2 * channels)
        val out = ShortArray(frames)
        for (i in 0 until frames) {
            val base = i * 2 * channels
            val lo = bytes[base].toInt() and 0xFF
            val hi = bytes[base + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    /** تخفيض معدل العينات لـ ١٦ كيلو بالتقريب الخطي. */
    private class Resampler(private val srcRate: Int) {

        private var acc = 0.0
        private val step: Double = srcRate / 16000.0

        fun feed(samples: ShortArray): ByteArray {
            if (samples.size < 2) return ByteArray(0)
            if (srcRate == 16000) return shortsToBytes(samples)
            val out = ByteArrayOutputStream()
            var pos = acc
            val buf = ByteArrayOutputStream()
            val pair = ByteArray(2)
            while (true) {
                val idx = pos.toInt()
                if (idx + 1 >= samples.size) break
                val frac = (pos - idx).toFloat()
                val value = samples[idx] * (1f - frac) + samples[idx + 1] * frac
                val v = value.toInt().coerceIn(-32768, 32767)
                pair[0] = (v and 0xFF).toByte()
                pair[1] = ((v shr 8) and 0xFF).toByte()
                buf.write(pair, 0, 2)
                pos += step
            }
            acc = pos - samples.size
            if (acc < 0.0) acc = 0.0
            out.write(buf.toByteArray())
            return out.toByteArray()
        }

        private fun shortsToBytes(samples: ShortArray): ByteArray {
            val bytes = ByteArray(samples.size * 2)
            for (i in samples.indices) {
                val v = samples[i].toInt()
                bytes[i * 2] = (v and 0xFF).toByte()
                bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
            }
            return bytes
        }
    }

    /** تنضيف النص الناتج. */
    fun tidy(raw: String): String {
        val parts = raw.replace("\r", " ").replace("\n", " ").split(' ')
        val out = ArrayList<String>()
        for (p in parts) {
            val t = p.trim()
            if (t.isNotEmpty()) out.add(t)
        }
        return out.joinToString(" ")
    }
}
