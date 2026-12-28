package com.daftari.app

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/**
 * ٥٫٣٧: دمج التسجيلات حتى لو الصيغ مختلفة (تردد/قنوات/معدل باود/كونتينر):
 * بيفك ترميز الاتنين لـ PCM، يوحّدهم على 44.1kHz mono، ويعيد ترميزهم AAC ويحطهم في m4a واحد.
 */
object AudioMerge537 {

    private const val RATE = 44100
    private const val CHANNELS = 1
    private const val BITRATE = 96000

    fun mergeSmart(first: File, second: File, out: File): Boolean {
        val enc = AacEncoder(out) ?: return false
        var ok = false
        try {
            if (!feedFile(enc, first)) return false
            if (!feedFile(enc, second)) return false
            ok = enc.finish()
        } catch (e: Throwable) {
            ok = false
        } finally {
            enc.release()
            if (!ok) runCatching { out.delete() }
        }
        return ok && out.exists() && out.length() > 1024
    }

    private class AacEncoder(val out: File) {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var trackIndex = -1
        var started = false
        var inputDone = false
        var totalSamples = 0L
        val pending = ArrayList<Short>()
        val info = MediaCodec.BufferInfo()

        init {
            val fmt = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, CHANNELS)
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32768)
            val c = MediaCodec.createEncoderByType("audio/mp4a-latm")
            c.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codec = c
            val m = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
        }

        fun push(pcm: ShortArray, count: Int) {
            for (i in 0 until count) pending.add(pcm[i])
            feed(false)
            drain()
        }

        private fun feed(eos: Boolean) {
            val c = codec ?: return
            if (inputDone) return
            val chunk = 2048
            while (pending.size >= chunk || (eos && pending.isNotEmpty())) {
                val n = minOf(chunk, pending.size)
                val inIdx = c.dequeueInputBuffer(10000)
                if (inIdx < 0) return
                val buf = c.getInputBuffer(inIdx) ?: return
                buf.clear()
                val bb = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                for (i in 0 until n) bb.put(pending[i])
                pending.subList(0, n).clear()
                val pts = totalSamples * 1_000_000L / RATE
                totalSamples += n
                if (eos && pending.isEmpty()) {
                    c.queueInputBuffer(inIdx, 0, n * 2, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    c.queueInputBuffer(inIdx, 0, n * 2, pts, 0)
                }
            }
            if (eos && pending.isEmpty() && !inputDone) {
                val inIdx = c.dequeueInputBuffer(10000)
                if (inIdx >= 0) {
                    c.queueInputBuffer(inIdx, 0, 0, totalSamples * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                }
            }
        }

        private fun drain(): Boolean {
            val c = codec ?: return false
            var done = false
            var guard = 0
            while (guard < 200000) {
                guard++
                val outIdx = c.dequeueOutputBuffer(info, 0)
                if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val m = muxer ?: return false
                    if (!started) {
                        trackIndex = m.addTrack(c.outputFormat)
                        m.start()
                        started = true
                    }
                    continue
                }
                if (outIdx < 0) continue
                val buf = c.getOutputBuffer(outIdx)
                if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (!started) {
                        val m = muxer ?: return false
                        trackIndex = m.addTrack(c.outputFormat)
                        m.start()
                        started = true
                    }
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    muxer?.writeSampleData(trackIndex, buf, info)
                }
                c.releaseOutputBuffer(outIdx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    done = true
                    break
                }
            }
            return done
        }

        fun finish(): Boolean {
            feed(true)
            var guard = 0
            while (guard < 200000) {
                guard++
                if (drain()) break
                // try feeding remaining pending up to EOS
                feed(true)
                try {
                    Thread.sleep(5)
                } catch (e: Exception) {
                }
            }
            return try {
                if (started) {
                    muxer?.stop()
                    started = false
                }
                out.exists() && out.length() > 1024
            } catch (e: Exception) {
                false
            }
        }

        fun release() {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            codec = null
            muxer = null
        }
    }

    private fun feedFile(enc: AacEncoder, file: File): Boolean {
        var ex: MediaExtractor? = null
        var dec: MediaCodec? = null
        return try {
            val e = MediaExtractor()
            ex = e
            e.setDataSource(file.absolutePath)
            var trackIdx = -1
            var trackFmt: MediaFormat? = null
            var mime = ""
            for (i in 0 until e.trackCount) {
                val f = runCatching { e.getTrackFormat(i) }.getOrNull() ?: continue
                val m = if (f.containsKey(MediaFormat.KEY_MIME)) f.getString(MediaFormat.KEY_MIME) ?: "" else ""
                if (m.startsWith("audio/")) {
                    trackIdx = i
                    trackFmt = f
                    mime = m
                    break
                }
            }
            if (trackIdx < 0 || trackFmt == null) return false
            e.selectTrack(trackIdx)
            val c = MediaCodec.createDecoderByType(mime)
            dec = c
            c.configure(trackFmt, null, null, 0)
            c.start()

            var sampleRate = if (trackFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) trackFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else RATE
            var channels = if (trackFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) trackFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else CHANNELS
            var isFloat = false
            val resampler = LinearMonoResampler(sampleRate, RATE) { s -> enc.pending.add(s) }
            var inputDone = false
            var outputDone = false
            val info = MediaCodec.BufferInfo()
            var guard = 0
            while (!outputDone && guard < 4_000_000) {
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
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    sampleRate = runCatching { of.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(sampleRate)
                    channels = runCatching { of.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(channels)
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        isFloat = runCatching { of.getInteger(MediaFormat.KEY_PCM_ENCODING) }.getOrDefault(AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    resampler.update(sampleRate, channels, isFloat)
                } else if (outIdx >= 0) {
                    if (info.size > 0) {
                        val outBuf = c.getOutputBuffer(outIdx)
                        if (outBuf != null) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            resampler.feed(outBuf, isFloat)
                            // ادفع اللي اتجمّع للمكوّد
                            if (enc.pending.size >= 8192) {
                                enc.push(ShortArray(0), 0)
                            }
                        }
                    }
                    c.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
                if (enc.pending.size > 400000) {
                    enc.push(ShortArray(0), 0)
                }
            }
            resampler.flush()
            enc.push(ShortArray(0), 0)
            true
        } catch (e: Throwable) {
            false
        } finally {
            runCatching { dec?.stop() }
            runCatching { dec?.release() }
            runCatching { ex?.release() }
        }
    }

    /** يحوّل أي PCM (قنوات/تردد/float أو short) لـ mono 16-bit بتردد 44100 بخطي بسيط. */
    private class LinearMonoResampler(
        inRate0: Int,
        val outRate: Int,
        val sink: (Short) -> Unit
    ) {
        var inRate: Int = inRate0
        var channels: Int = CHANNELS
        var isFloat: Boolean = false
        private var nextPos = 0.0
        private var base = 0L
        private var prev = 0f
        private var hasPrev = false
        private var mono = FloatArray(0)
        private var leftover = ByteArray(0)

        fun update(rate: Int, ch: Int, float: Boolean) {
            if (rate != inRate || ch != channels || float != isFloat) {
                inRate = rate
                channels = ch
                isFloat = float
            }
        }

        fun feed(buf: ByteBuffer, floatInput: Boolean) {
            val bytes = ByteArray(buf.remaining())
            buf.get(bytes)
            // ادمج أي بايتات ناقصة من البلوك اللي فات
            val all = if (leftover.isEmpty()) bytes else leftover + bytes
            val frameBytes = (if (floatInput) 4 else 2) * channels.coerceAtLeast(1)
            val usable = (all.size / frameBytes) * frameBytes
            leftover = if (usable < all.size) all.copyOfRange(usable, all.size) else ByteArray(0)
            if (usable == 0) return
            val frames = usable / frameBytes
            val out = FloatArray(frames)
            val bb = ByteBuffer.wrap(all, 0, usable).order(ByteOrder.nativeOrder())
            if (floatInput) {
                val fb = bb.asFloatBuffer()
                for (i in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += fb.get()
                    out[i] = sum / channels * 32767f
                }
            } else {
                val sb = bb.asShortBuffer()
                for (i in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += sb.get().toFloat()
                    out[i] = sum / channels
                }
            }
            process(out)
        }

        private fun process(frames: FloatArray) {
            if (frames.isEmpty()) return
            val combined = if (hasPrev) {
                val arr = FloatArray(frames.size + 1)
                arr[0] = prev
                System.arraycopy(frames, 0, arr, 1, frames.size)
                arr
            } else frames
            val start = if (hasPrev) base - 1 else base
            if (inRate <= 0 || inRate == outRate) {
                for (i in 0 until frames.size) sink(clamp(frames[i]))
                prev = frames[frames.size - 1]
                hasPrev = true
                base += frames.size
                return
            }
            val lastIdx = start + combined.size - 1
            while (nextPos <= lastIdx.toDouble()) {
                val i0 = floor(nextPos).toLong()
                val frac = (nextPos - i0).toFloat()
                val a = combined[(i0 - start).toInt().coerceIn(0, combined.size - 1)]
                val b = combined[(i0 + 1 - start).toInt().coerceIn(0, combined.size - 1)]
                sink(clamp(a + (b - a) * frac))
                nextPos += inRate.toDouble() / outRate.toDouble()
            }
            prev = frames[frames.size - 1]
            hasPrev = true
            base += frames.size
        }

        private fun clamp(v: Float): Short = v.coerceIn(-32768f, 32767f).toInt().toShort()

        fun flush() {
            leftover = ByteArray(0)
        }
    }
}
