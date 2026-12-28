package com.daftari.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** محرّك التسجيل: MediaRecorder مع إيقاف مؤقت واستكمال. */
class RecorderEngine(private val ctx: Context) {

    private var recorder: MediaRecorder? = null
    private var startedAt = 0L
    private var pausedTotal = 0L
    private var pausedAt = 0L

    var file: File? = null
        private set

    var isRecording = false
        private set

    var isPaused = false
        private set

    @Suppress("DEPRECATION")
    fun start(noiseSuppress: Boolean = false): File? {
        release()
        val dir = Recordings.dir(ctx)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val target = File(dir, "rec-$stamp.m4a")
        return try {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            // ٥٫٣٣: «تقليل الضوضاء» — معالجة الصوت بتاعة النظام (Voice Communication) بدل المايك الخام
            r.setAudioSource(
                if (noiseSuppress) MediaRecorder.AudioSource.VOICE_COMMUNICATION
                else MediaRecorder.AudioSource.MIC
            )
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96000)
            r.setAudioSamplingRate(44100)
            r.setAudioChannels(1)
            r.setOutputFile(target.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = target
            startedAt = System.currentTimeMillis()
            pausedTotal = 0L
            pausedAt = 0L
            isRecording = true
            isPaused = false
            target
        } catch (e: Exception) {
            release()
            target.delete()
            null
        }
    }

    fun pause() {
        val r = recorder ?: return
        if (!isRecording || isPaused) return
        try {
            r.pause()
            isPaused = true
            pausedAt = System.currentTimeMillis()
        } catch (e: Exception) {
            // مفيش دعم للإيقاف المؤقت على الجهاز
        }
    }

    fun resume() {
        val r = recorder ?: return
        if (!isRecording || !isPaused) return
        try {
            r.resume()
            isPaused = false
            if (pausedAt > 0) pausedTotal += System.currentTimeMillis() - pausedAt
            pausedAt = 0L
        } catch (e: Exception) {
        }
    }

    /** الوقت المنقضي في التسجيل (بدون فترات الإيقاف). */
    fun elapsedMs(): Long {
        if (!isRecording) return 0L
        val now = System.currentTimeMillis()
        var paused = pausedTotal
        if (isPaused && pausedAt > 0) paused += now - pausedAt
        return (now - startedAt - paused).coerceAtLeast(0L)
    }

    fun stop(): File? {
        val r = recorder ?: return null
        val out = file
        isRecording = false
        isPaused = false
        recorder = null
        return try {
            r.stop()
            r.release()
            if (out != null && out.exists() && out.length() > 1024) out else {
                out?.delete()
                null
            }
        } catch (e: Exception) {
            try {
                r.release()
            } catch (e2: Exception) {
            }
            out?.delete()
            null
        }
    }

    fun cancel() {
        val r = recorder
        recorder = null
        isRecording = false
        isPaused = false
        try {
            r?.stop()
        } catch (e: Exception) {
        }
        try {
            r?.release()
        } catch (e: Exception) {
        }
        file?.delete()
        file = null
    }

    private fun release() {
        try {
            recorder?.reset()
        } catch (e: Exception) {
        }
        try {
            recorder?.release()
        } catch (e: Exception) {
        }
        recorder = null
        isRecording = false
        isPaused = false
    }
}

/** ٥٫٣١: إشارة (marker) على تسجيل — لحظة معينة ترجع لها بعدين. */
data class RecMark(val atMs: Long, val label: String = "")

/** بيانات تسجيل واحد. */
data class RecItem(
    val file: File,
    val name: String,
    val notes: String,
    val created: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val trashedAt: Long = 0L,
    /** نص التسجيل (مكتوب يدويًا أو من خدمة تحويل لنص). */
    val transcript: String = "",
    /** ٥٫١٧: فولدر التسجيل (فاضي = بدون فولدر). */
    val folder: String = "",
    /** ٥٫٢٢: وقت الأرشفة (٠ = مش مؤرشف). */
    val archivedAt: Long = 0L,
    /** ٥٫٢٢: «احتفظ» — مخفي عن شاشة حاجات قديمة لحد الوقت ده. */
    val keptUntil: Long = 0L,
    /** ٥٫٢٢: آخر مرة اتشغل فيها التسجيل. */
    val lastPlayed: Long = 0L,
    /** ٥٫٣١: إشارات على التسجيل (مرتبة بالوقت). */
    val marks: List<RecMark> = emptyList()
)

/** فهرس التسجيلات: الأسماء والملاحظات والسلة في SharedPreferences والملفات على القرص. */
object Recordings {

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_recordings", Context.MODE_PRIVATE)

    private fun meta(ctx: Context): JSONObject {
        val raw = prefs(ctx).getString("meta", "{}") ?: "{}"
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun writeMeta(ctx: Context, o: JSONObject) {
        prefs(ctx).edit().putString("meta", o.toString()).apply()
    }

    fun dir(ctx: Context): File = File(ctx.filesDir, "recordings").apply { mkdirs() }

    fun nameOf(ctx: Context, fileName: String): String {
        val o = meta(ctx).optJSONObject(fileName) ?: return ""
        return o.optString("name", "")
    }

    fun notesOf(ctx: Context, fileName: String): String {
        val o = meta(ctx).optJSONObject(fileName) ?: return ""
        return o.optString("notes", "")
    }

    fun rename(ctx: Context, file: File, newName: String) {
        val o = meta(ctx)
        val rec = o.optJSONObject(file.name) ?: JSONObject()
        rec.put("name", newName)
        rec.put("notes", rec.optString("notes", ""))
        rec.put("trashed", rec.optLong("trashed", 0L))
        rec.put("text", rec.optString("text", ""))
        rec.put("folder", rec.optString("folder", ""))
        rec.put("archived", rec.optLong("archived", 0L))
        rec.put("kept", rec.optLong("kept", 0L))
        rec.put("played", rec.optLong("played", 0L))
        o.put(file.name, rec)
        writeMeta(ctx, o)
    }

    fun setNotes(ctx: Context, file: File, notes: String) {
        val o = meta(ctx)
        val rec = o.optJSONObject(file.name) ?: JSONObject()
        rec.put("name", rec.optString("name", ""))
        rec.put("notes", notes)
        rec.put("trashed", rec.optLong("trashed", 0L))
        rec.put("text", rec.optString("text", ""))
        rec.put("folder", rec.optString("folder", ""))
        rec.put("archived", rec.optLong("archived", 0L))
        rec.put("kept", rec.optLong("kept", 0L))
        rec.put("played", rec.optLong("played", 0L))
        o.put(file.name, rec)
        writeMeta(ctx, o)
    }

    /** نص التسجيل — بيتحفظ معاه في نفس الفهرس. ٥٫٢٣: ومعاه توقيت الجمل (segsJson) لو موجود. */
    fun setTranscript(ctx: Context, file: File, text: String, segsJson: String = "") {
        val o = meta(ctx)
        val rec = o.optJSONObject(file.name) ?: JSONObject()
        rec.put("name", rec.optString("name", ""))
        rec.put("notes", rec.optString("notes", ""))
        rec.put("trashed", rec.optLong("trashed", 0L))
        rec.put("text", text)
        if (segsJson.isNotBlank()) rec.put("segs", segsJson) else rec.remove("segs")
        rec.put("folder", rec.optString("folder", ""))
        rec.put("archived", rec.optLong("archived", 0L))
        rec.put("kept", rec.optLong("kept", 0L))
        rec.put("played", rec.optLong("played", 0L))
        o.put(file.name, rec)
        writeMeta(ctx, o)
        // النص بيتحفظ كمان في ملاحظة «تفريغ: …» بسطور قابلة للدوس (٥٫٦)
        runCatching { TranscriptNotes.sync(ctx, file, text) }
    }

    fun transcriptOf(ctx: Context, fileName: String): String {
        val o = meta(ctx).optJSONObject(fileName) ?: return ""
        return o.optString("text", "")
    }

    /** ٥٫٢٣: توقيت جمل التفريغ (JSON) لو محفوظ مع التسجيل. */
    fun transcriptSegsOf(ctx: Context, fileName: String): String {
        val o = meta(ctx).optJSONObject(fileName) ?: return ""
        return o.optString("segs", "")
    }

    fun forget(ctx: Context, fileName: String) {
        val o = meta(ctx)
        o.remove(fileName)
        writeMeta(ctx, o)
    }

    /** ٥٫٣١: إشارات التسجيل — لحظات محفوظة بتوقيتها. */
    fun marksOf(ctx: Context, fileName: String): List<RecMark> {
        val o = meta(ctx).optJSONObject(fileName) ?: return emptyList()
        val arr = o.optJSONArray("marks") ?: return emptyList()
        val out = ArrayList<RecMark>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            out.add(RecMark(m.optLong("at", 0L), m.optString("label", "")))
        }
        return out.sortedBy { it.atMs }
    }

    fun addMark(ctx: Context, file: File, atMs: Long, label: String) {
        val list = marksOf(ctx, file.name).toMutableList()
        list.add(RecMark(atMs.coerceAtLeast(0L), label))
        saveMarks(ctx, file.name, list)
    }

    fun removeMark(ctx: Context, file: File, index: Int) {
        val list = marksOf(ctx, file.name).toMutableList()
        if (index in list.indices) list.removeAt(index)
        saveMarks(ctx, file.name, list)
    }

    private fun saveMarks(ctx: Context, fileName: String, list: List<RecMark>) {
        val o = meta(ctx)
        val rec = o.optJSONObject(fileName) ?: JSONObject()
        val arr = JSONArray()
        for (m in list.sortedBy { it.atMs }) {
            val j = JSONObject()
            j.put("at", m.atMs)
            j.put("label", m.label)
            arr.put(j)
        }
        rec.put("marks", arr)
        o.put(fileName, rec)
        writeMeta(ctx, o)
    }

    fun durationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val v = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            v?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
            }
        }
    }

    /** ٥٫٣٣: امتدادات صوتية مقبولة في قايمة التسجيلات (من ضمنها المستورد). */
    val audioExts = setOf("m4a", "mp3", "aac", "wav", "ogg", "opus", "amr", "flac", "3gp")

    private fun all(ctx: Context): List<RecItem> {
        val files = dir(ctx).listFiles()?.filter { it.isFile && it.extension.lowercase() in audioExts } ?: return emptyList()
        val metaObj = meta(ctx)
        val out = ArrayList<RecItem>()
        var durDirty = false
        for (f in files) {
            val o = metaObj.optJSONObject(f.name)
            val custom = o?.optString("name", "") ?: ""
            val notes = o?.optString("notes", "") ?: ""
            val trashed = o?.optLong("trashed", 0L) ?: 0L
            val transcript = o?.optString("text", "") ?: ""
            val folder = o?.optString("folder", "") ?: ""
            val archived = o?.optLong("archived", 0L) ?: 0L
            val kept = o?.optLong("kept", 0L) ?: 0L
            val played = o?.optLong("played", 0L) ?: 0L
            val marksArr = o?.optJSONArray("marks")
            val marks = ArrayList<RecMark>()
            if (marksArr != null) {
                for (k in 0 until marksArr.length()) {
                    val mj = marksArr.optJSONObject(k) ?: continue
                    marks.add(RecMark(mj.optLong("at", 0L), mj.optString("label", "")))
                }
            }
            val name = if (custom.isBlank()) f.nameWithoutExtension else custom
            val modKey = f.lastModified() * 31L + f.length()
            val cachedDur = o?.optLong("dur", 0L) ?: 0L
            val cachedMod = o?.optLong("mod", 0L) ?: 0L
            val dur = if (cachedDur > 0L && cachedMod == modKey) cachedDur else durationMs(f)
            if (dur > 0L && (cachedMod != modKey || cachedDur != dur)) {
                val rec = o ?: JSONObject()
                rec.put("dur", dur)
                rec.put("mod", modKey)
                if (o == null) metaObj.put(f.name, rec)
                durDirty = true
            }
            out.add(
                RecItem(
                    file = f,
                    name = name,
                    notes = notes,
                    created = f.lastModified(),
                    durationMs = dur,
                    sizeBytes = f.length(),
                    trashedAt = trashed,
                    transcript = transcript,
                    folder = folder,
                    archivedAt = archived,
                    keptUntil = kept,
                    lastPlayed = played,
                    marks = marks.sortedBy { it.atMs }
                )
            )
        }
        if (durDirty) {
            runCatching { writeMeta(ctx, metaObj) }
        }
        return out
    }

    fun allItems(ctx: Context): List<RecItem> = all(ctx)

    fun listArchived(ctx: Context): List<RecItem> =
        all(ctx).filter { it.trashedAt == 0L && it.archivedAt != 0L }.sortedByDescending { it.archivedAt }

    fun setArchiveKept(
        ctx: Context,
        fileName: String,
        archivedAt: Long? = null,
        keptUntil: Long? = null
    ) {
        val o = meta(ctx)
        val rec = o.optJSONObject(fileName) ?: JSONObject()
        rec.put("name", rec.optString("name", ""))
        rec.put("notes", rec.optString("notes", ""))
        rec.put("trashed", rec.optLong("trashed", 0L))
        rec.put("text", rec.optString("text", ""))
        rec.put("folder", rec.optString("folder", ""))
        rec.put("archived", archivedAt ?: rec.optLong("archived", 0L))
        rec.put("kept", keptUntil ?: rec.optLong("kept", 0L))
        rec.put("played", rec.optLong("played", 0L))
        o.put(fileName, rec)
        writeMeta(ctx, o)
    }

    /** التسجيلات النشطة بس. */
    fun list(ctx: Context): List<RecItem> = all(ctx).filter { it.trashedAt == 0L && it.archivedAt == 0L }
        .sortedByDescending { it.created }

    /** اللي في سلة المهملات. */
    fun listTrash(ctx: Context): List<RecItem> = all(ctx).filter { it.trashedAt != 0L }
        .sortedByDescending { it.trashedAt }

    fun sorted(items: List<RecItem>, mode: String): List<RecItem> = when (mode) {
        SortMode.OLDEST -> items.sortedBy { it.created }
        SortMode.NAME -> items.sortedBy { ArText.norm(it.name) }
        SortMode.SIZE -> items.sortedByDescending { it.sizeBytes }
        SortMode.DURATION -> items.sortedByDescending { it.durationMs }
        else -> items.sortedByDescending { it.created }
    }

    fun search(items: List<RecItem>, query: String): List<RecItem> {
        val q = query.trim()
        if (q.isEmpty()) return items
        return items.filter {
            ArText.matches(it.name, q) || ArText.matches(it.notes, q) ||
                ArText.matches(it.transcript, q)
        }
    }

    /** نقل التسجيل للسلة (الملف بيفضل على الجهاز لحد الحذف النهائي). */
    fun trash(ctx: Context, item: RecItem) {
        val o = meta(ctx)
        val rec = o.optJSONObject(item.file.name) ?: JSONObject()
        rec.put("name", rec.optString("name", ""))
        rec.put("notes", rec.optString("notes", ""))
        rec.put("trashed", System.currentTimeMillis())
        rec.put("text", rec.optString("text", ""))
        rec.put("folder", rec.optString("folder", ""))
        rec.put("archived", rec.optLong("archived", 0L))
        rec.put("kept", rec.optLong("kept", 0L))
        rec.put("played", rec.optLong("played", 0L))
        o.put(item.file.name, rec)
        writeMeta(ctx, o)
    }

    fun restore(ctx: Context, item: RecItem) {
        val o = meta(ctx)
        val rec = o.optJSONObject(item.file.name) ?: JSONObject()
        rec.put("name", rec.optString("name", ""))
        rec.put("notes", rec.optString("notes", ""))
        rec.put("trashed", 0L)
        rec.put("text", rec.optString("text", ""))
        rec.put("folder", rec.optString("folder", ""))
        rec.put("archived", rec.optLong("archived", 0L))
        rec.put("kept", rec.optLong("kept", 0L))
        rec.put("played", rec.optLong("played", 0L))
        o.put(item.file.name, rec)
        writeMeta(ctx, o)
    }

    fun deleteForever(ctx: Context, item: RecItem) {
        item.file.delete()
        forget(ctx, item.file.name)
    }

    fun emptyTrash(ctx: Context) {
        for (item in listTrash(ctx)) deleteForever(ctx, item)
    }

    fun purgeExpired(ctx: Context, days: Int) {
        if (days <= 0) return
        val limit = System.currentTimeMillis() - days.toLong() * 24L * 3600L * 1000L
        val o = meta(ctx)
        var changed = false
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val rec = o.optJSONObject(k) ?: continue
            val tr = rec.optLong("trashed", 0L)
            if (tr in 1 until limit) {
                runCatching { File(dir(ctx), k).delete() }
                o.remove(k)
                changed = true
            }
        }
        if (changed) runCatching { writeMeta(ctx, o) }
    }

    fun delete(ctx: Context, item: RecItem) = trash(ctx, item)
}

/** مشغّل صوتي بسيط بسرعات ١× / ١.٥× / ٢×. */
class AudioPlayer {

    private var mp: MediaPlayer? = null
    private var userPaused = false
    var path: String? = null
        private set

    fun play(file: File, speed: Float = 1f, startMs: Long = 0L): Boolean {
        stop()
        userPaused = false
        return try {
            val p = MediaPlayer()
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            p.setDataSource(file.absolutePath)
            p.prepare()
            p.start()
            try {
                p.playbackParams = p.playbackParams.setSpeed(speed.coerceIn(0.5f, 2.5f))
            } catch (e: Exception) {
                // سرعة التشغيل مش مدعومة على الجهاز — نكمل بسرعة عادية
            }
            if (startMs > 0L) {
                try {
                    p.seekTo(startMs.toInt())
                } catch (e: Exception) {
                    // لو الجهاز رفض القفز، بنكمل من الأول
                }
            }
            mp = p
            path = file.absolutePath
            true
        } catch (e: Exception) {
            stop()
            false
        }
    }

    fun setSpeed(speed: Float) {
        val p = mp ?: return
        try {
            p.playbackParams = p.playbackParams.setSpeed(speed.coerceIn(0.5f, 2.5f))
        } catch (e: Exception) {
        }
    }

    fun isPlaying(): Boolean = try {
        mp?.isPlaying == true
    } catch (e: Exception) {
        false
    }

    fun positionMs(): Int = try {
        mp?.currentPosition ?: 0
    } catch (e: Exception) {
        0
    }

    fun durationMs(): Int = try {
        mp?.duration ?: 0
    } catch (e: Exception) {
        0
    }

    fun stop() {
        try {
            mp?.stop()
        } catch (e: Exception) {
        }
        try {
            mp?.release()
        } catch (e: Exception) {
        }
        mp = null
        path = null
        userPaused = false
    }

    /** ٥٫٣٥: إيقاف مؤقت — التشغيل يكمّل من نفس المكان. */
    fun pause() {
        try {
            mp?.pause()
        } catch (e: Exception) {
        }
        userPaused = true
    }

    /** ٥٫٣٥: استئناف بعد الإيقاف المؤقت. */
    fun resume() {
        try {
            mp?.start()
        } catch (e: Exception) {
        }
        userPaused = false
    }

    /** ٥٫٣٥: هل التشغيل واقف مؤقتًا؟ */
    fun isPaused(): Boolean = userPaused && mp != null

    /** ٥٫٣٥: القفز لمكان محدد في التسجيل. */
    fun seekTo(ms: Long) {
        try {
            mp?.seekTo(ms.coerceAtLeast(0L).toInt())
        } catch (e: Exception) {
        }
    }
}

/** قص مقطع صوتي: نسخ العينات في النطاق المطلوب لملف m4a جديد. */
object Trimmer {

    /**
     * منسوخ من MediaExtractor لـ MediaMuxer — مش إعادة ترميز، فالقص بيبدأ من أول
     * إطار كامل (sync frame) بعد البداية المطلوبة.
     */
    fun trim(src: File, dst: File, startMs: Long, endMs: Long): Boolean {
        val startUs = startMs.coerceAtLeast(0L) * 1000
        val endUs = endMs.coerceAtLeast(startMs + 100L) * 1000
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var started = false
        return try {
            val ex = MediaExtractor()
            extractor = ex
            ex.setDataSource(src.absolutePath)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = if (f.containsKey(MediaFormat.KEY_MIME)) f.getString(MediaFormat.KEY_MIME) else null
                if (mime != null && mime.startsWith("audio/")) {
                    track = i
                    fmt = f
                    break
                }
            }
            val chosenFormat = fmt
            if (track < 0 || chosenFormat == null) {
                false
            } else {
                ex.selectTrack(track)
                ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

                val mux = MediaMuxer(dst.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                muxer = mux
                val outTrack = mux.addTrack(chosenFormat)
                mux.start()
                started = true

                val maxSize = if (chosenFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    chosenFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(65536)
                } else {
                    512 * 1024
                }
                val buffer = ByteBuffer.allocateDirect(maxSize)
                val info = MediaCodec.BufferInfo()
                var written = 0

                while (true) {
                    val size = ex.readSampleData(buffer, 0)
                    if (size < 0) break
                    val timeUs = ex.sampleTime
                    if (timeUs > endUs) break
                    if (timeUs >= startUs) {
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = timeUs - startUs
                        info.flags = ex.sampleFlags
                        mux.writeSampleData(outTrack, buffer, info)
                        written++
                    }
                    if (!ex.advance()) break
                }

                if (written == 0) {
                    false
                } else {
                    mux.stop()
                    started = false
                    true
                }
            }
        } catch (e: Exception) {
            false
        } finally {
            try {
                if (started) muxer?.stop()
            } catch (e: Exception) {
            }
            try {
                muxer?.release()
            } catch (e: Exception) {
            }
            try {
                extractor?.release()
            } catch (e: Exception) {
            }
            if (!dst.exists() || dst.length() < 1024) dst.delete()
        }
    }
}
