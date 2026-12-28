package com.daftari.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * أدوات الصوت: قص الصمت تلقائيًا (بفك ترميز حقيقي لقياس مستوى الصوت)،
 * ودمج تسجيلين أو إضافة مقطع لتسجيل موجود (MediaExtractor + MediaMuxer).
 */
object AudioTools {

    private data class Track(val index: Int, val format: MediaFormat, val mime: String)

    private data class Level(val atMs: Long, val db: Float)

    private fun audioTrack(ex: MediaExtractor): Track? {
        for (i in 0 until ex.trackCount) {
            val f = try {
                ex.getTrackFormat(i)
            } catch (e: Exception) {
                continue
            }
            val mime = if (f.containsKey(MediaFormat.KEY_MIME)) f.getString(MediaFormat.KEY_MIME) ?: "" else ""
            if (mime.startsWith("audio/")) return Track(i, f, mime)
        }
        return null
    }

    private fun intOf(f: MediaFormat, key: String, fallback: Int): Int =
        if (f.containsKey(key)) {
            try {
                f.getInteger(key)
            } catch (e: Exception) {
                fallback
            }
        } else {
            fallback
        }

    /** لازم نفس الترميز ونفس الإعدادات عشان الدمج يبقى سليم من غير إعادة ترميز. */
    private fun sameFormat(a: MediaFormat, b: MediaFormat): Boolean {
        if (intOf(a, MediaFormat.KEY_SAMPLE_RATE, 0) != intOf(b, MediaFormat.KEY_SAMPLE_RATE, 0)) return false
        if (intOf(a, MediaFormat.KEY_CHANNEL_COUNT, 0) != intOf(b, MediaFormat.KEY_CHANNEL_COUNT, 0)) return false
        val ca = try {
            a.getByteBuffer("csd-0")
        } catch (e: Exception) {
            null
        }
        val cb = try {
            b.getByteBuffer("csd-0")
        } catch (e: Exception) {
            null
        }
        if (ca != null && cb != null) {
            val ba = ByteArray(ca.remaining())
            ca.get(ba)
            val bb = ByteArray(cb.remaining())
            cb.get(bb)
            if (!ba.contentEquals(bb)) return false
        }
        return true
    }

    /** ٥٫٣٧: دمج تسجيلين — لو نفس الصيغة بدمج سريع من غير إعادة ترميز، وإلا فك ترميز وإعادة ترميز AAC. */
    fun merge(first: File, second: File, out: File): Boolean {
        val fast = runCatching { mergeFast(first, second, out) }.getOrDefault(false)
        if (fast) return true
        runCatching { if (out.exists()) out.delete() }
        return AudioMerge537.mergeSmart(first, second, out)
    }

    /** دمج تسجيلين ورا بعض في ملف واحد من غير إعادة ترميز (نفس الترميز والإعدادات). */
    private fun mergeFast(first: File, second: File, out: File): Boolean {
        var exA: MediaExtractor? = null
        var exB: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var started = false
        return try {
            val a = MediaExtractor()
            exA = a
            a.setDataSource(first.absolutePath)
            val ta = audioTrack(a) ?: return false
            val b = MediaExtractor()
            exB = b
            b.setDataSource(second.absolutePath)
            val tb = audioTrack(b) ?: return false
            if (!sameFormat(ta.format, tb.format)) return false

            val mux = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val track = mux.addTrack(ta.format)
            mux.start()
            started = true

            val maxSize = intOf(ta.format, MediaFormat.KEY_MAX_INPUT_SIZE, 512 * 1024).coerceAtLeast(65536)
            val buffer = ByteBuffer.allocateDirect(maxSize)
            val info = MediaCodec.BufferInfo()

            a.selectTrack(ta.index)
            var lastUs = 0L
            while (true) {
                val size = a.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = a.sampleTime
                info.flags = a.sampleFlags
                mux.writeSampleData(track, buffer, info)
                lastUs = a.sampleTime
                if (!a.advance()) break
            }

            val rate = intOf(ta.format, MediaFormat.KEY_SAMPLE_RATE, 44100).coerceAtLeast(1)
            val frameUs = 1024L * 1_000_000L / rate
            val offsetUs = lastUs + frameUs

            b.selectTrack(tb.index)
            while (true) {
                val size = b.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = b.sampleTime + offsetUs
                info.flags = b.sampleFlags
                mux.writeSampleData(track, buffer, info)
                if (!b.advance()) break
            }

            mux.stop()
            started = false
            out.exists() && out.length() > 1024
        } catch (e: Exception) {
            out.delete()
            false
        } finally {
            if (started) {
                try {
                    muxer?.stop()
                } catch (e: Exception) {
                }
            }
            try {
                muxer?.release()
            } catch (e: Exception) {
            }
            try {
                exA?.release()
            } catch (e: Exception) {
            }
            try {
                exB?.release()
            } catch (e: Exception) {
            }
        }
    }

    /** مستويات الصوت كل ما المكوّد يطلّع بلوك PCM (تقريبًا كل ٢٠ مللي). */
    private fun levels(src: File): List<Level>? {
        var ex: MediaExtractor? = null
        var codec: MediaCodec? = null
        return try {
            val e = MediaExtractor()
            ex = e
            e.setDataSource(src.absolutePath)
            val track = audioTrack(e) ?: return null
            e.selectTrack(track.index)
            val c = MediaCodec.createDecoderByType(track.mime)
            codec = c
            c.configure(track.format, null, null, 0)
            c.start()

            val out = ArrayList<Level>()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var guard = 0
            while (!outputDone && guard < 400000) {
                guard++
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(10000)
                    if (inIdx >= 0) {
                        val inBuf = c.getInputBuffer(inIdx)
                        if (inBuf == null) {
                            inputDone = true
                        } else {
                            val size = e.readSampleData(inBuf, 0)
                            if (size < 0) {
                                c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                c.queueInputBuffer(inIdx, 0, size, e.sampleTime, 0)
                                e.advance()
                            }
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 10000)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = c.getOutputBuffer(outIdx)
                        if (outBuf != null) {
                            try {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val shorts = outBuf.order(ByteOrder.nativeOrder()).asShortBuffer()
                                var sum = 0.0
                                val n = shorts.remaining()
                                while (shorts.hasRemaining()) {
                                    val s = shorts.get().toDouble()
                                    sum += s * s
                                }
                                if (n > 0) {
                                    val rms = sqrt(sum / n)
                                    val db = if (rms <= 1.0) -90f else (20.0 * log10(rms / 32768.0)).toFloat()
                                    out.add(Level(info.presentationTimeUs / 1000L, db))
                                }
                            } catch (e2: Exception) {
                                // بلوك غريب — نتخطاه
                            }
                        }
                    }
                    c.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            out
        } catch (e: Exception) {
            null
        } finally {
            try {
                codec?.stop()
            } catch (e: Exception) {
            }
            try {
                codec?.release()
            } catch (e: Exception) {
            }
            try {
                ex?.release()
            } catch (e: Exception) {
            }
        }
    }

    /**
     * قص الصمت من أول وآخر التسجيل (زي الأول). بيرجّع false لو مفيش صمت يستاهل القص.
     */
    fun trimSilence(src: File, dst: File, thresholdDb: Float = -38f, padMs: Long = 150L): Boolean {
        return trimSilences(src, dst, thresholdDb, padMs, 700L)
    }

    /**
     * ٥٫٣١: تقليم الصمت الطويل من التسجيل كله — الأول والآخر والوسط.
     * بيسيب نسخة جديدة (الأصل ما يتلمسش) وبيرجّع false لو مفيش صمت يستاهل القص.
     */
    fun trimSilences(
        src: File,
        dst: File,
        thresholdDb: Float = -38f,
        padMs: Long = 150L,
        minSilenceMs: Long = 700L
    ): Boolean {
        val list = levels(src) ?: return false
        if (list.size < 4) return false
        val total = list.last().atMs
        if (total <= 0L) return false
        val segs = ArrayList<LongArray>()
        var segStart = -1L
        var lastLoud = -1L
        for (lv in list) {
            if (lv.db > thresholdDb) {
                if (segStart < 0L) {
                    segStart = lv.atMs
                } else if (lv.atMs - lastLoud > minSilenceMs) {
                    val a = (segStart - padMs).coerceAtLeast(0L)
                    val b = (lastLoud + padMs).coerceAtMost(total)
                    if (b > a) segs.add(longArrayOf(a, b))
                    segStart = lv.atMs
                }
                lastLoud = lv.atMs
            }
        }
        if (segStart >= 0L && lastLoud >= 0L) {
            val a = (segStart - padMs).coerceAtLeast(0L)
            val b = (lastLoud + padMs).coerceAtMost(total)
            if (b > a) segs.add(longArrayOf(a, b))
        }
        if (segs.isEmpty()) return false
        val merged = ArrayList<LongArray>()
        for (sg in segs) {
            if (merged.isNotEmpty() && sg[0] <= merged[merged.size - 1][1] + 200L) {
                if (sg[1] > merged[merged.size - 1][1]) merged[merged.size - 1][1] = sg[1]
            } else {
                merged.add(longArrayOf(sg[0], sg[1]))
            }
        }
        var kept = 0L
        for (sg in merged) kept += (sg[1] - sg[0])
        val saved = total - kept
        if (merged.size == 1 && merged[0][0] <= 120L && merged[0][1] >= total - 120L) return false
        if (saved < 300L) return false
        if (kept < 400L) return false
        val ok = writeSegments(src, dst, merged)
        if (!ok) dst.delete()
        return ok
    }

    /** ٥٫٣١: كتابة مقاطع محددة من تسجيل في ملف واحد من غير إعادة ترميز. */
    private fun writeSegments(src: File, dst: File, segs: List<LongArray>): Boolean {
        var ex: MediaExtractor? = null
        var mux: MediaMuxer? = null
        var started = false
        return try {
            val e = MediaExtractor()
            ex = e
            e.setDataSource(src.absolutePath)
            val track = audioTrack(e) ?: return false
            val fmt = track.format
            e.selectTrack(track.index)
            val m = MediaMuxer(dst.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            mux = m
            val outTrack = m.addTrack(fmt)
            m.start()
            started = true
            val maxSize = intOf(fmt, MediaFormat.KEY_MAX_INPUT_SIZE, 512 * 1024).coerceAtLeast(65536)
            val buffer = ByteBuffer.allocateDirect(maxSize)
            val info = MediaCodec.BufferInfo()
            var offsetUs = 0L
            var written = 0
            for (sg in segs) {
                val sUs = sg[0] * 1000L
                val eUs = sg[1] * 1000L
                e.seekTo(sUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                while (true) {
                    val size = e.readSampleData(buffer, 0)
                    if (size < 0) break
                    val t = e.sampleTime
                    if (t > eUs) break
                    if (t >= sUs) {
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = offsetUs + (t - sUs)
                        info.flags = e.sampleFlags
                        m.writeSampleData(outTrack, buffer, info)
                        written++
                    }
                    if (!e.advance()) break
                }
                offsetUs += (eUs - sUs)
            }
            if (written == 0) {
                false
            } else {
                m.stop()
                started = false
                dst.exists() && dst.length() > 1024
            }
        } catch (e: Exception) {
            dst.delete()
            false
        } finally {
            try {
                if (started) mux?.stop()
            } catch (e: Exception) {
            }
            try {
                mux?.release()
            } catch (e: Exception) {
            }
            try {
                ex?.release()
            } catch (e: Exception) {
            }
        }
    }
}
