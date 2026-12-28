package com.daftari.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ٥٫٢٤: الملفات الصوتية الجاية من برّه التطبيق (مشاركة/استيراد).
 * بتتحفظ في مجلد «audio» جوه ملفات التطبيق، وبتتحط في الملاحظة كمقطع صوتي
 * له زرار «تفريغ» يشغّل Vosk ويرجّع النص.
 */
object AudioImport {

    private val exts = listOf(
        "m4a", "mp3", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "3gp", "3gpp", "wma", "mka"
    )

    fun isAudio(name: String, mime: String): Boolean {
        val m = mime.lowercase()
        if (m.startsWith("audio/")) return true
        val lower = name.lowercase()
        return exts.any { lower.endsWith(".$it") }
    }

    fun dir(ctx: Context): File = File(ctx.filesDir, "audio").apply { mkdirs() }

    fun extensionFor(name: String, mime: String): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        if (fromName.isNotBlank() && fromName.length <= 5 && exts.contains(fromName)) return fromName
        return when (mime.lowercase()) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/amr" -> "amr"
            "audio/3gpp" -> "3gp"
            "audio/x-ms-wma" -> "wma"
            else -> "m4a"
        }
    }

    /** ينسخ ملف صوتي من Uri لمجلد التطبيق ويرجّع الملف، أو null لو فشل. */
    fun copy(ctx: Context, uri: Uri, name: String, mime: String): File? {
        return try {
            val safeBase = name.substringBeforeLast('.').trim()
                .ifBlank { "ملف صوتي" }
                .replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_")
                .take(60)
            val ext = extensionFor(name, mime)
            val target = File(dir(ctx), safeBase + "-" + System.currentTimeMillis() + "." + ext)
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: return null
            if (target.length() <= 0L) {
                target.delete()
                null
            } else {
                target
            }
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * ٥٫٢٤: تفريغ مقطع صوتي جوه ملاحظة في الخلفية (مش بيوقف الواجهة).
 * الناتج بيتحفظ في المقطع نفسه (Block.transcript) وبيظهر تحت الصوت في المحرر.
 */
object AudioBlockTranscribe {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** blockId -> نسبة التقدّم ٠..١٠٠ (و-1 = بيجهّز). */
    val running = mutableStateMapOf<String, Int>()

    fun isRunning(blockId: String): Boolean = running.containsKey(blockId)

    fun start(
        context: Context,
        docId: String,
        blockId: String,
        audioPath: String,
        onText: ((String) -> Unit)? = null
    ) {
        val ctx = context.applicationContext
        if (audioPath.isBlank() || docId.isBlank() || blockId.isBlank()) return
        if (running.containsKey(blockId)) return
        running[blockId] = -1
        scope.launch {
            try {
                if (!Transcribe.isReady(ctx)) {
                    withContext(Dispatchers.Main) {
                        runCatching {
                            ToastCompat.show(
                                ctx,
                                "موديل التفريغ مش محمّل — نزّله من المسجل (زر التفريغ) مرة واحدة",
                                true
                            )
                        }
                    }
                    return@launch
                }
                val res = Transcribe.transcribe(ctx, File(audioPath)) { p ->
                    running[blockId] = p
                }
                if (res.ok && res.text.isNotBlank()) {
                    runCatching {
                        val doc = Documents.load(ctx, docId)
                        if (doc != null && doc.blocks.any { it.id == blockId }) {
                            val updated = doc.copy(
                                blocks = doc.blocks.map {
                                    if (it.id == blockId) it.copy(transcript = res.text) else it
                                },
                                updatedAt = System.currentTimeMillis()
                            )
                            Documents.save(ctx, updated)
                        }
                    }
                    withContext(Dispatchers.Main) {
                        runCatching { onText?.invoke(res.text) }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        runCatching {
                            ToastCompat.show(ctx, res.message.ifBlank { "التفريغ فشل" }, true)
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    runCatching { ToastCompat.show(ctx, "التفريغ فشل", true) }
                }
            } finally {
                running.remove(blockId)
            }
        }
    }
}
