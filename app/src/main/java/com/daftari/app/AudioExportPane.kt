package com.daftari.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * تحويل التسجيلات: WAV (PCM) من تسجيل m4a بالتفكيك عبر MediaCodec.
 * MP3 مش موجود لأن الترميز محتاج مكتبة بترخيص مختلف — بنقولها بصراحة.
 */
object AudioExport {

    fun toWav(ctx: android.content.Context, src: File, dst: File): Boolean {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var out: OutputStream? = null
        val temp = File(dst.absolutePath + ".pcm")
        return try {
            val ex = MediaExtractor()
            extractor = ex
            ex.setDataSource(src.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = if (f.containsKey(MediaFormat.KEY_MIME)) f.getString(MediaFormat.KEY_MIME) ?: "" else ""
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            val fmt = format
            if (trackIndex < 0 || fmt == null) return false
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return false
            ex.selectTrack(trackIndex)

            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(fmt, null, null, 0)
            dec.start()

            var sampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var channels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            val stream = temp.outputStream().buffered()
            out = stream
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var guard = 0
            while (!outputDone && guard < 2_000_000) {
                guard++
                if (!inputDone) {
                    val inIndex = dec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer: ByteBuffer? = dec.getInputBuffer(inIndex)
                        if (buffer == null) {
                            dec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val size = ex.readSampleData(buffer, 0)
                            if (size < 0) {
                                dec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = ex.sampleTime
                                dec.queueInputBuffer(inIndex, 0, size, pts, 0)
                                ex.advance()
                            }
                        }
                    }
                }
                val outIndex = dec.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    val buffer = dec.getOutputBuffer(outIndex)
                    if (buffer != null && info.size > 0) {
                        val data = ByteArray(info.size)
                        buffer.position(info.offset)
                        buffer.get(data, 0, info.size)
                        stream.write(data)
                    }
                    dec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = dec.outputFormat
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
            stream.flush()
            stream.close()
            out = null

            if (!temp.exists() || temp.length() < 1024) {
                temp.delete()
                return false
            }
            dst.outputStream().buffered().use { target ->
                writeHeader(target, temp.length(), sampleRate.coerceAtLeast(8000), channels.coerceIn(1, 2))
                temp.inputStream().use { input -> input.copyTo(target) }
            }
            temp.delete()
            true
        } catch (e: Exception) {
            temp.delete()
            dst.delete()
            false
        } finally {
            try {
                out?.close()
            } catch (e: Exception) {
            }
            try {
                codec?.stop()
            } catch (e: Exception) {
            }
            try {
                codec?.release()
            } catch (e: Exception) {
            }
            try {
                extractor?.release()
            } catch (e: Exception) {
            }
        }
    }

    private fun writeHeader(out: OutputStream, dataLen: Long, sampleRate: Int, channels: Int) {
        val byteRate = sampleRate * channels * 2
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray())
        h.putInt((36 + dataLen).toInt())
        h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray())
        h.putInt(16)
        h.putShort(1)
        h.putShort(channels.toShort())
        h.putInt(sampleRate)
        h.putInt(byteRate)
        h.putShort((channels * 2).toShort())
        h.putShort(16)
        h.put("data".toByteArray())
        h.putInt(dataLen.toInt())
        out.write(h.array())
    }
}

@Composable
fun AudioExportPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf(Recordings.list(context)) }
    var busyId by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    ExtraScroll {
        ExtraTitle("تحويل التسجيلات", "حوّل أي تسجيل لـ WAV بجودة كاملة (PCM) — والملف الأصلي بيفضل زي ما هو")

        if (items.isEmpty()) {
            ExtraNote("مفيش تسجيلات لسه. سجّل من تاب المسجل وارجع هنا.")
        }

        for (rec in items) {
            ExtraSection(rec.name.ifBlank { rec.file.name }) {
                Text(
                    Tools.duration(rec.durationMs) + " • " + Tools.size(rec.sizeBytes),
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        if (busyId.isNotBlank()) return@TextButton
                        settings.click()
                        busyId = rec.file.name
                        message = ""
                        scope.launch {
                            val target = File(
                                Recordings.dir(context),
                                rec.file.nameWithoutExtension + ".wav"
                            )
                            val ok = withContext(Dispatchers.IO) {
                                AudioExport.toWav(context, rec.file, target)
                            }
                            busyId = ""
                            message = if (ok && target.exists()) {
                                "اتحوّل: " + target.name + " (" + Tools.size(target.length()) + ")"
                            } else {
                                "مقدرتش أحوّل الملف ده"
                            }
                            items = Recordings.list(context)
                        }
                    }) {
                        Text(if (busyId == rec.file.name) "بيحوّل…" else "حوّل لـ WAV")
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(rec.file.name, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (message.isNotBlank()) {
            Text(message, style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth())
        }

        ExtraNote(
            "MP3 محتاج مكتبة ترميز بترخيص مختلف، فمش مضاف. WAV بيفتح في أي برنامج، وm4a الأصلي بيفضل شغال زي ما هو."
        )
    }
}
