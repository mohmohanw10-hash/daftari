package com.daftari.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream

/** مشاركة الملاحظة كصورة أنيقة (PNG). */
object NoteImageShare {

    private fun paint(size: Float, color: Int, bold: Boolean = false): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout {
        val safe = if (text.isEmpty()) " " else text
        return StaticLayout.Builder
            .obtain(safe, 0, safe.length, paint, width.coerceAtLeast(80))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(0f, 1.2f)
            .setIncludePad(false)
            .build()
    }

    /** أول ٤٠ سطر من الملاحظة للمعاينة على الصورة. */
    fun preview(doc: Doc): String {
        val lines = ArrayList<String>()
        for (b in doc.blocks) {
            if (lines.size >= 40) break
            when (b.type) {
                BlockType.AUDIO -> lines.add("🎙 " + b.audioName.ifBlank { "تسجيل صوتي" })
                BlockType.IMAGE -> lines.add("🖼 " + b.imageName.ifBlank { "صورة" })
                BlockType.PDF -> lines.add("📄 " + b.pdfName.ifBlank { "ملف PDF" })
                BlockType.INK -> lines.add("✍ رسمة بالقلم")
                BlockType.ANCHOR -> lines.add("⏱ علامة صوت")
                BlockType.TABLE -> {
                    val first = b.rows.firstOrNull()?.joinToString(" | ") { it.trim() }.orEmpty().trim()
                    if (first.isNotEmpty()) lines.add("▦ " + first)
                }
                BlockType.CHECK -> lines.add((if (b.checked) "☑ " else "☐ ") + b.text)
                BlockType.HEADING -> if (b.text.isNotBlank()) lines.add(b.text)
                else -> if (b.text.isNotBlank()) lines.add(b.text)
            }
        }
        return lines.joinToString("\n").take(3000)
    }

    fun render(ctx: Context, doc: Doc): File? {
        val width = 1080
        val pad = 60f
        val inner = (width - pad * 2).toInt()
        val gap = 26f
        val head = 190f

        return try {
            val titleL = layout(doc.displayTitle.take(140), paint(58f, 0xFF10231B.toInt(), true), inner)
            val metaL = layout(Tools.stamp(doc.updatedAt) + "  •  دفتري", paint(30f, 0xFF5A7568.toInt()), inner)
            val bodyL = layout(preview(doc), paint(36f, 0xFF1B2A22.toInt()), inner)

            val raw = head + titleL.height + gap + metaL.height + gap + bodyL.height + pad + 70f
            val height = raw.toInt().coerceIn(700, 6000)

            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(0xFFFBFDFA.toInt())

            val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF17754F.toInt() }
            canvas.drawRect(0f, 0f, width.toFloat(), 16f, accent)

            canvas.save()
            canvas.translate(pad, head)
            titleL.draw(canvas)
            canvas.restore()

            canvas.save()
            canvas.translate(pad, head + titleL.height + gap)
            metaL.draw(canvas)
            canvas.restore()

            canvas.save()
            canvas.translate(pad, head + titleL.height + gap + metaL.height + gap)
            bodyL.draw(canvas)
            canvas.restore()

            val footer = paint(26f, 0xFF7B9186.toInt())
            footer.textAlign = Paint.Align.RIGHT
            canvas.drawText("من دفتري — " + Tools.date(doc.updatedAt), width - pad, height - 36f, footer)

            val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
            val out = File(dir, "note-" + System.currentTimeMillis() + ".png")
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            out
        } catch (e: Exception) {
            null
        }
    }

    fun share(ctx: Context, doc: Doc): Boolean {
        val f = render(ctx, doc) ?: return false
        Exporter.shareFile(ctx, f, "image/png", "مشاركة الملاحظة كصورة")
        return true
    }
}
