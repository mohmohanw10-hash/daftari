package com.daftari.app

import android.content.Context
import java.io.File

/**
 * التفريغ بيتحول ملاحظة: النص بيتقسم جمل، وكل جملة علامة موضع جوه التسجيل.
 * الملاحظة بتنعمل مرة واحدة لكل تسجيل وبتتحدث بعدها، فمفيش نسخ مكررة.
 *
 * ملاحظة على التوقيت: محرك التفريغ بيرجع النص كله من غير توقيت لكل كلمة،
 * فالتوقيت هنا تقريبي: الجمل بتتقسم بالتساوي على طول التسجيل.
 */
object TranscriptNotes {

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_transcript_notes", Context.MODE_PRIVATE)

    fun noteIdOf(ctx: Context, fileName: String): String =
        prefs(ctx).getString("note_" + fileName, "") ?: ""

    /** يقسم النص لجمل قصيرة صالحة للدوس. */
    fun linesOf(text: String): List<String> {
        val clean = text.replace("\r", " ").trim()
        if (clean.isEmpty()) return emptyList()
        val parts = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in clean) {
            if (ch == '.' || ch == '؟' || ch == '!' || ch == '،' || ch == '\n' || ch == '…') {
                val piece = sb.toString().trim()
                if (piece.isNotEmpty()) parts.add(piece)
                sb.setLength(0)
            } else {
                sb.append(ch)
            }
        }
        val last = sb.toString().trim()
        if (last.isNotEmpty()) parts.add(last)
        // جملة واحدة طويلة: نقسمها كل ١٢ كلمة عشان تبقى قابلة للدوس
        val out = ArrayList<String>()
        for (p in parts) {
            val words = p.split(' ').filter { it.isNotBlank() }
            if (words.size <= 14) {
                out.add(p)
            } else {
                var i = 0
                while (i < words.size) {
                    val end = (i + 12).coerceAtMost(words.size)
                    out.add(words.subList(i, end).joinToString(" "))
                    i = end
                }
            }
        }
        return out
    }

    /**
     * ينشئ أو يحدث ملاحظة التسجيل: مقطع صوتي في الأول، وبعده سطر لكل جملة
     * بتوقيت تقريبي. بيرجع معرف الملاحظة.
     */
    fun sync(ctx: Context, file: File, text: String): String {
        if (text.isBlank() || !file.exists()) return ""
        val name = Recordings.nameOf(ctx, file.name).ifBlank { file.nameWithoutExtension }
        val lines = linesOf(text)
        if (lines.isEmpty()) return ""
        val duration = Recordings.durationMs(file)
        val blocks = ArrayList<Block>()
        blocks.add(
            Block(
                type = BlockType.AUDIO,
                audioName = name,
                audioPath = file.absolutePath
            )
        )
        // ٥٫٢٣: لو فيه توقيت جمل حقيقي من Vosk نستخدمه (كل سطر بيشتغل من وقته)
        val realSegs = if (Settings(ctx).transcriptTimings) {
            runCatching { Transcribe.segsFromJson(Recordings.transcriptSegsOf(ctx, file.name)) }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }
        if (realSegs.isNotEmpty()) {
            for (seg in realSegs) {
                blocks.add(
                    Block(
                        type = BlockType.ANCHOR,
                        spans = listOf(Span(seg.text)),
                        audioName = name,
                        audioPath = file.absolutePath,
                        anchorOffsetMs = seg.startMs
                    )
                )
            }
        } else {
            val step = if (duration > 0L && lines.isNotEmpty()) duration / lines.size else 0L
            lines.forEachIndexed { index, line ->
                blocks.add(
                    Block(
                        type = BlockType.ANCHOR,
                        spans = listOf(Span(line)),
                        audioName = name,
                        audioPath = file.absolutePath,
                        anchorOffsetMs = step * index
                    )
                )
            }
        }

        val existingId = noteIdOf(ctx, file.name)
        var existing: Doc? = if (existingId.isNotBlank()) {
            try {
                Documents.load(ctx, existingId)
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
        // ٥٫١٧: لو التفريغ مربوط بملاحظة فيها التسجيل ده من غير خريطة محفوظة
        if (existing == null) {
            existing = try {
                Documents.all(ctx).firstOrNull { d ->
                    d.blocks.any { b ->
                        (b.type == BlockType.AUDIO || b.type == BlockType.ANCHOR) &&
                            sameRecording(b, file, name)
                    }
                }
            } catch (e: Exception) {
                null
            }
        }

        val ex = existing
        val doc = if (ex != null) {
            // ٥٫١٧: ندمج بدل ما نستبدل — نشيل بس مقاطع التسجيل ده ونضيف الجديد
            // وباقي مقاطع الملاحظة (وتسجيلاتها التانية) تفضل زي ما هي
            val hasOldAudio = ex.blocks.any { b ->
                b.type == BlockType.AUDIO && sameRecording(b, file, name)
            }
            val kept = ex.blocks.filter { b ->
                !(b.type == BlockType.ANCHOR && sameRecording(b, file, name))
            }
            val added = if (hasOldAudio) blocks.filter { it.type != BlockType.AUDIO } else blocks
            ex.copy(
                blocks = kept + added,
                updatedAt = System.currentTimeMillis(),
                trashed = 0L
            )
        } else {
            Doc(
                title = "تفريغ: " + name,
                blocks = blocks,
                kind = "transcript"
            )
        }
        val saved = try {
            Documents.save(ctx, doc)
        } catch (e: Exception) {
            return ""
        }
        prefs(ctx).edit().putString("note_" + file.name, saved.id).apply()
        return saved.id
    }

    private fun sameRecording(b: Block, file: File, name: String): Boolean {
        val path = file.absolutePath
        if (b.audioPath.isNotBlank() && b.audioPath == path) return true
        return b.audioName.isNotBlank() && b.audioName == name && b.audioPath == path
    }

    /** لو التسجيل اتشال، الملاحظة بتفضل — بننسى الربط بس. */
    fun forget(ctx: Context, fileName: String) {
        prefs(ctx).edit().remove("note_" + fileName).apply()
    }

    val helpTitle: String get() = "التفريغ بيتحول ملاحظة بعلامات صوتية"
    val helpKeywords: String get() = "تفريغ تسجيل نص علامات صوتية ملاحظة Vosk"
    val helpBody: String
        get() = "لما تفريغ تسجيل يخلص، النص بيتحفظ في ملاحظة اسمها «تفريغ: اسم التسجيل» " +
            "(لو موجودة بتتحدث، مش بتتكرر). الملاحظة فيها التسجيل فوق، وبعده سطر لكل جملة " +
            "وعليه علامة موضع: دوس على السطر يشتغل التسجيل من اللحظة دي. " +
            "محرك التفريغ ما بيرجعش توقيت كل كلمة، فالتوقيت هنا تقريبي — الجمل مقسومة " +
            "بالتساوي على طول التسجيل. تفضل قادر تلاقي الملاحظة من البحث الشامل."
}
