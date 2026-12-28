package com.daftari.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * تصدير المستندات: docx حقيقي (OOXML مكتوب بإيدينا)، PDF، ومشاركة.
 */
object Exporter {

    const val DOCX_MIME =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val PDF_MIME = "application/pdf"

    // ---------------------------------------------------------------- docx

    private const val CONTENT_TYPES = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
        "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>" +
        "<Default Extension=\"jpg\" ContentType=\"image/jpeg\"/>" +
        "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
        "</Types>"

    private const val ROOT_RELS = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
        "</Relationships>"

    /** صورة جاهزة للتركيب جوه الـ docx. */
    private data class MediaItem(val blockId: String, val entry: String, val file: File)

    /** كل صور المستند اللي ينفع تتحط جوه ملف Word (بترتيب ظهورها). */
    private fun mediaFor(doc: Doc): List<MediaItem> {
        val out = ArrayList<MediaItem>()
        for (b in doc.blocks) {
            if (b.type != BlockType.IMAGE) continue
            val path = if (b.annotatedPath.isNotBlank()) b.annotatedPath else b.imagePath
            if (path.isBlank()) continue
            val f = File(path)
            if (!f.exists() || f.length() == 0L) continue
            val ext = f.name.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext != "png" && ext != "jpg" && ext != "jpeg") continue
            out.add(MediaItem(b.id, "image" + (out.size + 1) + "." + ext, f))
        }
        return out
    }

    private fun relsXml(media: List<MediaItem>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        media.forEachIndexed { i, m ->
            sb.append("<Relationship Id=\"rIdImg").append(i + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/")
                .append(m.entry).append("\"/>")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    /** عنصر الرسم اللي بيحط الصورة فعلاً جوه الـ Word. */
    private fun drawingXml(rid: String, id: Int, file: File, name: String): String {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }
        var w = opts.outWidth
        var h = opts.outHeight
        if (w <= 0 || h <= 0) {
            w = 800
            h = 600
        }
        var cx = w.toDouble() * 9525.0
        var cy = h.toDouble() * 9525.0
        val maxW = 5486400.0
        val maxH = 7315200.0
        if (cx > maxW) {
            val s = maxW / cx
            cx *= s
            cy *= s
        }
        if (cy > maxH) {
            val s = maxH / cy
            cy *= s
            cx *= s
        }
        val cxs = cx.toLong().toString()
        val cys = cy.toLong().toString()
        val label = esc(if (name.isBlank()) "صورة" else name)
        return "<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">" +
            "<wp:extent cx=\"" + cxs + "\" cy=\"" + cys + "\"/>" +
            "<wp:docPr id=\"" + id + "\" name=\"" + label + "\"/>" +
            "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">" +
            "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<pic:nvPicPr><pic:cNvPr id=\"" + id + "\" name=\"" + label + "\"/><pic:cNvPicPr/></pic:nvPicPr>" +
            "<pic:blipFill><a:blip r:embed=\"" + rid + "\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
            "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"" + cxs + "\" cy=\"" + cys + "\"/></a:xfrm>" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>" +
            "</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>"
    }

    private fun esc(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (c in raw) {
            when {
                c == '&' -> sb.append("&amp;")
                c == '<' -> sb.append("&lt;")
                c == '>' -> sb.append("&gt;")
                c == '"' -> sb.append("&quot;")
                c == '\'' -> sb.append("&apos;")
                c.code < 0x20 && c != '\t' -> sb.append(' ')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun arabicNumber(n: Int): String {
        val digits = arrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
        val s = n.toString()
        val sb = StringBuilder()
        for (c in s) {
            if (c in '0'..'9') sb.append(digits[c - '0']) else sb.append(c)
        }
        return sb.toString()
    }

    /** لون التظليل كـ hex للـ docx، من غير قناة الشفافية. */
    private fun highlightHex(argb: Int): String =
        String.format(Locale.US, "%06X", argb and 0xFFFFFF)

    private fun runXml(span: Span, forceBold: Boolean, fallbackSize: Float, strike: Boolean = false): String {
        val rtl = Tools.hasArabic(span.text)
        val size = if (span.sizeSp > 0f) span.sizeSp else fallbackSize
        val halfPoints = Math.round(size * 2f)
        val props = StringBuilder()
        if (span.bold || forceBold) props.append("<w:b/><w:bCs/>")
        if (span.italic) props.append("<w:i/><w:iCs/>")
        if (strike) props.append("<w:strike/>")
        if (span.underline) props.append("<w:u w:val=\"single\"/>")
        props.append("<w:sz w:val=\"").append(halfPoints).append("\"/>")
        props.append("<w:szCs w:val=\"").append(halfPoints).append("\"/>")
        if (span.highlight != 0) {
            props.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"")
                .append(highlightHex(span.highlight)).append("\"/>")
        }
        if (span.color != 0) {
            val hex = String.format(Locale.US, "%06X", span.color and 0xFFFFFF)
            props.append("<w:color w:val=\"").append(hex).append("\"/>")
        }
        if (rtl) props.append("<w:rtl/>")
        return "<w:r><w:rPr>" + props + "</w:rPr>" +
            "<w:t xml:space=\"preserve\">" + esc(span.text) + "</w:t></w:r>"
    }

    private fun paragraphXml(block: Block, index: Int, headingSize: Float, imgXml: String = ""): String {
        val fullText = block.text
        val rtl = Tools.hasArabic(fullText)
        val jc = when (block.align) {
            BlockAlign.CENTER -> "center"
            BlockAlign.END -> "left"
            BlockAlign.START -> if (rtl) "right" else "left"
        }
        val pPr = StringBuilder()
        pPr.append("<w:pPr>")
        if (rtl) pPr.append("<w:bidi/>")
        pPr.append("<w:jc w:val=\"").append(jc).append("\"/>")
        pPr.append("<w:spacing w:before=\"").append(if (block.type == BlockType.HEADING) 240 else 0)
            .append("\" w:after=\"120\"/>")
        if (block.type == BlockType.BULLET || block.type == BlockType.NUMBERED) {
            pPr.append("<w:ind w:start=\"420\" w:hanging=\"420\"/>")
        }
        pPr.append("</w:pPr>")

        val body = StringBuilder()
        when (block.type) {
            BlockType.BULLET -> body.append(
                "<w:r><w:rPr><w:sz w:val=\"32\"/></w:rPr><w:t xml:space=\"preserve\">•  </w:t></w:r>"
            )
            BlockType.NUMBERED -> body.append(
                "<w:r><w:rPr><w:sz w:val=\"32\"/></w:rPr><w:t xml:space=\"preserve\">" +
                    esc(arabicNumber(index + 1) + ".  ") + "</w:t></w:r>"
            )
            else -> Unit
        }

        when (block.type) {
            BlockType.AUDIO -> {
                val label = if (block.audioName.isBlank()) "تسجيل صوتي" else block.audioName
                body.append(
                    "<w:r><w:rPr><w:i/></w:rPr><w:t xml:space=\"preserve\">" +
                        esc("🎙 " + label) + "</w:t></w:r>"
                )
            }
            BlockType.INK -> {
                val label = if (block.imagePath.isNotBlank()) File(block.imagePath).name else "رسمة"
                body.append(
                    "<w:r><w:rPr><w:i/></w:rPr><w:t xml:space=\"preserve\">" +
                        esc("✍ رسم بالقلم: " + label) + "</w:t></w:r>"
                )
            }
            BlockType.ANCHOR -> {
                body.append(
                    "<w:r><w:rPr><w:i/></w:rPr><w:t xml:space=\"preserve\">" +
                        esc("⏱ علامة صوت عند " + Tools.duration(block.anchorOffsetMs)) +
                        "</w:t></w:r>"
                )
            }
            BlockType.IMAGE -> {
                if (imgXml.isNotEmpty()) {
                    body.append(imgXml)
                } else {
                    val label = if (block.imageName.isBlank()) "صورة" else block.imageName
                    body.append(
                        "<w:r><w:rPr><w:i/></w:rPr><w:t xml:space=\"preserve\">" +
                            esc("🖼 صورة: " + label) + "</w:t></w:r>"
                    )
                }
            }
            BlockType.PDF -> {
                val label = if (block.pdfName.isBlank()) "ملف PDF" else block.pdfName
                body.append(
                    "<w:r><w:rPr><w:i/></w:rPr><w:t xml:space=\"preserve\">" +
                        esc("📄 " + label) + "</w:t></w:r>"
                )
            }
            BlockType.CHECK -> {
                val mark = if (block.checked) "☑" else "☐"
                body.append(
                    "<w:r><w:rPr><w:sz w:val=\"32\"/><w:szCs w:val=\"32\"/></w:rPr>" +
                        "<w:t xml:space=\"preserve\">" + esc(mark + "  ") + "</w:t></w:r>"
                )
                for (s in block.spans) {
                    if (s.text.isEmpty()) continue
                    body.append(runXml(s, false, 18f, strike = block.checked))
                }
                if (block.spans.all { it.text.isEmpty() }) {
                    body.append("<w:r><w:t xml:space=\"preserve\"></w:t></w:r>")
                }
            }
            else -> {
                val forceBold = block.type == BlockType.HEADING
                val fallback = if (block.type == BlockType.HEADING) headingSize else 18f
                for (s in block.spans) {
                    if (s.text.isEmpty()) continue
                    body.append(runXml(s, forceBold, fallback))
                }
                if (body.length == 0) {
                    body.append("<w:r><w:t xml:space=\"preserve\"></w:t></w:r>")
                }
            }
        }

        return "<w:p>" + pPr + body + "</w:p>"
    }

    /** جدول حقيقي في الـ docx: w:tbl جوه body. */
    private fun tableXml(block: Block): String {
        val rows = block.rows
        if (rows.isEmpty()) return ""
        val cols = rows.maxOf { it.size }.coerceAtLeast(1)
        val totalWidth = 9638
        val colWidth = totalWidth / cols

        val sb = StringBuilder()
        sb.append("<w:tbl><w:tblPr>")
        sb.append("<w:tblW w:w=\"").append(totalWidth).append("\" w:type=\"dxa\"/>")
        sb.append("<w:bidiVisual/>")
        sb.append("<w:tblBorders>")
        for (edge in listOf("top", "left", "bottom", "right", "insideH", "insideV")) {
            sb.append("<w:").append(edge)
                .append(" w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"8A9A93\"/>")
        }
        sb.append("</w:tblBorders>")
        sb.append("</w:tblPr>")
        sb.append("<w:tblGrid>")
        repeat(cols) {
            sb.append("<w:gridCol w:w=\"").append(colWidth).append("\"/>")
        }
        sb.append("</w:tblGrid>")

        for (row in rows) {
            sb.append("<w:tr>")
            for (c in 0 until cols) {
                val cell = row.getOrNull(c)?.replace('\n', ' ') ?: ""
                sb.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(colWidth)
                    .append("\" w:type=\"dxa\"/><w:tcMar>")
                    .append("<w:top w:w=\"60\" w:type=\"dxa\"/>")
                    .append("<w:start w:w=\"80\" w:type=\"dxa\"/>")
                    .append("<w:bottom w:w=\"60\" w:type=\"dxa\"/>")
                    .append("<w:end w:w=\"80\" w:type=\"dxa\"/>")
                    .append("</w:tcMar></w:tcPr>")
                sb.append("<w:p><w:pPr><w:bidi/><w:jc w:val=\"right\"/></w:pPr>")
                if (cell.isNotEmpty()) {
                    sb.append("<w:r><w:rPr><w:rtl/><w:sz w:val=\"30\"/><w:szCs w:val=\"30\"/></w:rPr>")
                        .append("<w:t xml:space=\"preserve\">").append(esc(cell)).append("</w:t></w:r>")
                }
                sb.append("</w:p></w:tc>")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")
        // Word لازم فقرة بعد الجدول
        sb.append("<w:p><w:pPr><w:spacing w:after=\"120\"/></w:pPr></w:p>")
        return sb.toString()
    }

    private fun documentXml(doc: Doc, media: List<MediaItem>): String {
        val body = StringBuilder()
        if (doc.title.isNotBlank()) {
            body.append(
                "<w:p><w:pPr><w:bidi/><w:jc w:val=\"center\"/><w:spacing w:after=\"240\"/></w:pPr>" +
                    "<w:r><w:rPr><w:b/><w:bCs/><w:sz w:val=\"56\"/><w:szCs w:val=\"56\"/><w:rtl/></w:rPr>" +
                    "<w:t xml:space=\"preserve\">" + esc(doc.title) + "</w:t></w:r></w:p>"
            )
        }
        var bulletIndex = 0
        for (b in doc.blocks) {
            if (b.type == BlockType.NUMBERED) bulletIndex++ else bulletIndex = 0
            if (b.type == BlockType.TABLE) {
                body.append(tableXml(b))
                continue
            }
            if (b.type == BlockType.AUDIO || b.type == BlockType.IMAGE || b.type == BlockType.PDF) {
                var imgXml = ""
                if (b.type == BlockType.IMAGE) {
                    val pos = media.indexOfFirst { it.blockId == b.id }
                    if (pos >= 0) {
                        val item = media[pos]
                        imgXml = drawingXml("rIdImg" + (pos + 1), pos + 1, item.file, b.imageName)
                    }
                }
                body.append(paragraphXml(b, bulletIndex, 22f, imgXml))
                continue
            }
            if (b.text.isBlank() && b.type != BlockType.PARAGRAPH && b.type != BlockType.CHECK &&
                b.type != BlockType.INK && b.type != BlockType.ANCHOR
            ) continue
            body.append(paragraphXml(b, bulletIndex, 22f))
        }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"" +
            " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"" +
            " xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\">" +
            "<w:body>" + body +
            "<w:sectPr>" +
            "<w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
            "<w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>" +
            "</w:sectPr>" +
            "</w:body></w:document>"
    }

    fun safeName(doc: Doc): String {
        val base = doc.displayTitle.trim().ifBlank { "مستند" }
        val cleaned = base.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").take(40).trim()
        return if (cleaned.isBlank()) "مستند" else cleaned
    }

    /** يكتب ملف docx حقيقي في الكاش ويرجّعه. صور المستند بتتحط جواه صور حقيقية. */
    fun docx(ctx: Context, doc: Doc): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val out = File(dir, safeName(doc) + ".docx")
        val media = mediaFor(doc)
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(CONTENT_TYPES.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(ROOT_RELS.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            if (media.isNotEmpty()) {
                zip.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
                zip.write(relsXml(media).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                for (m in media) {
                    zip.putNextEntry(ZipEntry("word/media/" + m.entry))
                    runCatching { m.file.inputStream().use { input -> input.copyTo(zip) } }
                    zip.closeEntry()
                }
            }
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml(doc, media).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out
    }

    // ----------------------------------------------------------------- pdf

    fun pdf(ctx: Context, doc: Doc): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val out = File(dir, safeName(doc) + ".pdf")

        val pageW = 595
        val pageH = 842
        val margin = 46f
        val maxWidth = pageW - margin * 2

        val pdfDoc = PdfDocument()
        var pageNumber = 1
        var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create())
        var canvas = page.canvas
        var y = margin + 10f

        fun newPage() {
            pdfDoc.finishPage(page)
            pageNumber++
            page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create())
            canvas = page.canvas
            y = margin + 10f
        }

        val titlePaint = Paint().apply {
            isAntiAlias = true
            textSize = 24f
            color = android.graphics.Color.BLACK
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val headingPaint = Paint().apply {
            isAntiAlias = true
            textSize = 19f
            color = android.graphics.Color.BLACK
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val bodyPaint = Paint().apply {
            isAntiAlias = true
            textSize = 14f
            color = android.graphics.Color.BLACK
        }

        fun drawWrapped(text: String, paint: Paint, indent: Float, rtl: Boolean) {
            val width = maxWidth - indent
            var rest = text
            paint.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
            val x = if (rtl) pageW - margin - indent else margin + indent
            while (rest.isNotEmpty()) {
                val lineHeight = paint.textSize + 6f
                if (y + lineHeight > pageH - margin) newPage()
                val fit = paint.breakText(rest, true, width, null)
                if (fit <= 0) break
                var chunk = rest.substring(0, fit)
                if (fit < rest.length) {
                    val cut = chunk.lastIndexOf(' ')
                    if (cut > 0) chunk = chunk.substring(0, cut)
                }
                canvas.drawText(chunk, x, y + paint.textSize, paint)
                y += lineHeight
                rest = rest.substring(chunk.length).trimStart()
            }
        }

        if (doc.title.isNotBlank()) {
            drawWrapped(doc.title, titlePaint, 0f, true)
            y += 12f
        }

        var numberIndex = 0
        for (b in doc.blocks) {
            if (b.type == BlockType.NUMBERED) numberIndex++ else numberIndex = 0
            when (b.type) {
                BlockType.HEADING -> {
                    y += 6f
                    drawWrapped(b.text, headingPaint, 0f, Tools.hasArabic(b.text))
                    y += 4f
                }
                BlockType.BULLET -> {
                    drawWrapped("•  " + b.text, bodyPaint, 14f, Tools.hasArabic(b.text))
                }
                BlockType.NUMBERED -> {
                    drawWrapped(arabicNumber(numberIndex) + ".  " + b.text, bodyPaint, 14f, true)
                }
                BlockType.AUDIO -> {
                    val label = if (b.audioName.isBlank()) "تسجيل صوتي" else b.audioName
                    drawWrapped("🎙 " + label, bodyPaint, 14f, true)
                }
                BlockType.IMAGE -> {
                    val path = if (b.annotatedPath.isNotBlank()) b.annotatedPath else b.imagePath
                    val bmp = Images.load(path, 1600)
                    if (bmp == null) {
                        val label = if (b.imageName.isBlank()) "صورة" else b.imageName
                        drawWrapped("[صورة: " + label + "]", bodyPaint, 0f, true)
                    } else {
                        val maxH = pageH - margin * 2 - 30f
                        val scale = minOf(
                            maxWidth / bmp.width.toFloat(),
                            maxH / bmp.height.toFloat()
                        )
                        val w = bmp.width * scale
                        val h = bmp.height * scale
                        if (y + h > pageH - margin) newPage()
                        val left = margin + (maxWidth - w) / 2f
                        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
                        canvas.drawBitmap(
                            bmp,
                            null,
                            android.graphics.RectF(left, y, left + w, y + h),
                            imgPaint
                        )
                        y += h + 10f
                        bmp.recycle()
                    }
                }
                BlockType.INK -> {
                    drawWrapped("[رسمة بالقلم]" + (if (b.imagePath.isNotBlank()) " — " + File(b.imagePath).name else ""), bodyPaint, 0f, true)
                }
                BlockType.ANCHOR -> {
                    drawWrapped(
                        "[علامة صوت عند " + Tools.duration(b.anchorOffsetMs) + "]",
                        bodyPaint,
                        0f,
                        true
                    )
                }
                BlockType.PDF -> {
                    val label = if (b.pdfName.isBlank()) "ملف PDF" else b.pdfName
                    drawWrapped("[PDF: " + label + "]", bodyPaint, 0f, true)
                }
                BlockType.CHECK -> {
                    val mark = if (b.checked) "☑" else "☐"
                    drawWrapped(mark + "  " + b.text, bodyPaint, 14f, true)
                }
                BlockType.TABLE -> {
                    for (row in b.rows) {
                        val line = row.joinToString("  |  ") { it.replace('\n', ' ') }
                        drawWrapped(line, bodyPaint, 0f, true)
                    }
                    y += 6f
                }
                BlockType.PARAGRAPH -> {
                    if (b.text.isNotEmpty()) {
                        drawWrapped(b.text, bodyPaint, 0f, Tools.hasArabic(b.text))
                    } else {
                        y += bodyPaint.textSize + 6f
                    }
                }
            }
        }

        if (pageNumber == 1 && y <= margin + 12f) {
            drawWrapped("(مستند فاضي)", bodyPaint, 0f, true)
        }

        pdfDoc.finishPage(page)
        try {
            FileOutputStream(out).use { pdfDoc.writeTo(it) }
        } finally {
            pdfDoc.close()
        }
        return out
    }

    // ----------------------------------------------------------- مشاركة

    private fun uriOf(ctx: Context, f: File) =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    fun openInWord(ctx: Context, file: File) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uriOf(ctx, file), DOCX_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            ctx.startActivity(Intent.createChooser(intent, "افتح المستند بـ"))
        } catch (e: Exception) {
            Toast.makeText(ctx, "مفيش تطبيق بيفتح ملفات Word", Toast.LENGTH_LONG).show()
        }
    }

    fun openFile(ctx: Context, file: File, mime: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uriOf(ctx, file), mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            ctx.startActivity(Intent.createChooser(intent, "افتح بـ"))
        } catch (e: Exception) {
            Toast.makeText(ctx, "مفيش تطبيق بيفتح النوع ده", Toast.LENGTH_LONG).show()
        }
    }

    fun shareFile(ctx: Context, file: File, mime: String, label: String = "مشاركة الملف") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uriOf(ctx, file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            ctx.startActivity(Intent.createChooser(intent, label))
        } catch (e: Exception) {
            Toast.makeText(ctx, "مش قادر أشارك الملف", Toast.LENGTH_LONG).show()
        }
    }

    fun shareText(ctx: Context, text: String, label: String = "مشاركة النص") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            ctx.startActivity(Intent.createChooser(intent, label))
        } catch (e: Exception) {
            Toast.makeText(ctx, "مش قادر أشارك النص", Toast.LENGTH_LONG).show()
        }
    }

    fun shareWhatsApp(ctx: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            setPackage("com.whatsapp")
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            try {
                val alt = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    setPackage("com.whatsapp.w4b")
                }
                ctx.startActivity(alt)
            } catch (e2: Exception) {
                Toast.makeText(ctx, "واتساب مش متسطّب — هنشارك بشكل عام", Toast.LENGTH_SHORT).show()
                shareText(ctx, text, "مشاركة على واتساب")
            }
        }
    }

    fun shareWhatsAppFile(ctx: Context, file: File, mime: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uriOf(ctx, file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setPackage("com.whatsapp")
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            shareFile(ctx, file, mime, "مشاركة على واتساب")
        }
    }

    fun copy(ctx: Context, text: String) {
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("دفتري", text))
            Toast.makeText(ctx, "اتنسخ", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "مش قادر أنسخ", Toast.LENGTH_SHORT).show()
        }
    }
}
