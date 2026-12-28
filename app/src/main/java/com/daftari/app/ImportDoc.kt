package com.daftari.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * استيراد ملف Word (.docx) أو PDF لمذكرة قابلة للتعديل.
 * الـ PDF اللي من غير طبقة نص بيتحوّل صور صفحات.
 */
object ImportDoc {

    data class Result(val ok: Boolean, val doc: Doc? = null, val message: String = "")

    fun displayName(ctx: Context, uri: Uri): String {
        var name = ""
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: ""
            }
        } catch (e: Exception) {
        }
        if (name.isBlank()) name = uri.lastPathSegment?.substringAfterLast('/') ?: ""
        if (name.isBlank()) name = "ملف مستورد"
        return name
    }

    fun isSupported(name: String, mime: String): Boolean {
        val lower = name.lowercase()
        return lower.endsWith(".docx") || lower.endsWith(".pdf") ||
            mime.contains("wordprocessingml") || mime.contains("pdf") ||
            AudioImport.isAudio(name, mime)
    }

    suspend fun fromUri(ctx: Context, uri: Uri, name: String, mime: String): Result =
        withContext(Dispatchers.IO) {
            val lower = name.lowercase()
            val isPdf = lower.endsWith(".pdf") || mime.contains("pdf")
            val isDocx = lower.endsWith(".docx") || mime.contains("wordprocessingml")
            val isAudio = AudioImport.isAudio(name, mime)
            try {
                when {
                    isAudio && !isDocx && !isPdf -> {
                        val f = AudioImport.copy(ctx, uri, name, mime)
                            ?: return@withContext Result(false, null, "مش قادر أفتح الملف الصوتي")
                        val title = titleOf(name)
                        val blocks = listOf(
                            Block(
                                type = BlockType.AUDIO,
                                audioName = title,
                                audioPath = f.absolutePath
                            )
                        )
                        Result(true, Doc(title = title, blocks = blocks))
                    }
                    isDocx -> {
                        val input = ctx.contentResolver.openInputStream(uri)
                            ?: return@withContext Result(false, null, "مش قادر أفتح الملف")
                        val blocks = input.use { stream -> readDocx(stream) }
                        if (blocks.isEmpty()) {
                            return@withContext Result(
                                false,
                                null,
                                "الملف مفيهوش نص أقرأه"
                            )
                        }
                        Result(true, Doc(title = titleOf(name), blocks = blocks))
                    }
                    isPdf -> {
                        val tmp = File(ctx.cacheDir, "import-" + System.currentTimeMillis() + ".pdf")
                        try {
                            ctx.contentResolver.openInputStream(uri)?.use { input ->
                                tmp.outputStream().use { out -> input.copyTo(out) }
                            }
                            if (!tmp.exists() || tmp.length() == 0L) {
                                return@withContext Result(false, null, "مش قادر أفتح الملف")
                            }
                            readPdf(ctx, tmp, titleOf(name))
                        } finally {
                            tmp.delete()
                        }
                    }
                    else -> Result(
                        false,
                        null,
                        "النوع ده مش مدعوم — Word (.docx) أو PDF بس"
                    )
                }
            } catch (e: Exception) {
                Result(false, null, "الاستيراد فشل: " + (e.message ?: "خطأ غير معروف"))
            }
        }

    private fun titleOf(name: String): String =
        name.substringBeforeLast('.').trim().ifBlank { "ملف مستورد" }

    // ------------------------------------------------------------- Word

    private fun readDocx(input: java.io.InputStream): List<Block> {
        val zis = ZipInputStream(input)
        var entry = zis.nextEntry
        while (entry != null) {
            if (entry.name == "word/document.xml") {
                return parseDocumentXml(zis)
            }
            entry = zis.nextEntry
        }
        return emptyList()
    }

    private fun parseDocumentXml(stream: java.io.InputStream): List<Block> {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        val dom = try {
            factory.newDocumentBuilder().parse(stream)
        } catch (e: Exception) {
            return emptyList()
        }
        val paragraphs = dom.getElementsByTagName("w:p")
        val blocks = ArrayList<Block>()
        for (i in 0 until paragraphs.length) {
            val p = paragraphs.item(i) as? Element ?: continue
            val hasNumbering = p.getElementsByTagName("w:numPr").length > 0
            val heading = isHeading(p)
            val runs = p.getElementsByTagName("w:r")
            val spans = ArrayList<Span>()
            for (j in 0 until runs.length) {
                val r = runs.item(j) as? Element ?: continue
                val texts = r.getElementsByTagName("w:t")
                if (texts.length == 0) continue
                val sb = StringBuilder()
                for (k in 0 until texts.length) {
                    sb.append(texts.item(k).textContent ?: "")
                }
                if (sb.isEmpty()) continue
                val bold = r.getElementsByTagName("w:b").length > 0 || heading
                val italic = r.getElementsByTagName("w:i").length > 0
                val underline = r.getElementsByTagName("w:u").length > 0
                spans.add(
                    Span(sb.toString(), bold = bold, italic = italic, underline = underline)
                )
            }
            val text = SpanOps.text(spans).trim()
            if (text.isEmpty()) continue
            val type = when {
                heading -> BlockType.HEADING
                hasNumbering -> BlockType.BULLET
                else -> BlockType.PARAGRAPH
            }
            blocks.add(Block(type = type, spans = if (spans.isEmpty()) listOf(Span(text)) else spans))
        }
        return blocks
    }

    private fun isHeading(p: Element): Boolean {
        val styles = p.getElementsByTagName("w:pStyle")
        for (i in 0 until styles.length) {
            val el = styles.item(i) as? Element ?: continue
            val value = el.getAttribute("w:val")
            if (value.startsWith("Heading", ignoreCase = true) ||
                value.startsWith("Title", ignoreCase = true) ||
                value.contains("عنوان")
            ) {
                return true
            }
        }
        return false
    }

    // -------------------------------------------------------------- PDF

    private fun readPdf(ctx: Context, file: File, title: String): Result {
        try {
            PDFBoxResourceLoader.init(ctx.applicationContext)
        } catch (e: Exception) {
        }
        var doc: PDDocument? = null
        try {
            val loaded = PDDocument.load(file)
            doc = loaded
            val stripper = PDFTextStripper()
            stripper.sortByPosition = true
            val text = try {
                stripper.getText(loaded)
            } catch (e: Exception) {
                ""
            }
            if (!text.isNullOrBlank()) {
                val blocks = ArrayList<Block>()
                val paragraphs = text.replace("\r\n", "\n").split(Regex("\n[ ]*\n"))
                for (para in paragraphs) {
                    val clean = para.trim()
                    if (clean.isEmpty()) continue
                    blocks.add(Block(spans = listOf(Span(clean))))
                }
                if (blocks.isNotEmpty()) return Result(true, Doc(title = title, blocks = blocks))
            }
            // مفيش طبقة نص — نحوّل الصفحات صور
            val images = renderPages(ctx, loaded)
            if (images.isEmpty()) {
                return Result(false, null, "الملف مفيهوش نص ولا صفحات أقرأها")
            }
            val blocks = images.map { f ->
                Block(type = BlockType.IMAGE, imagePath = f.absolutePath, imageName = f.name)
            }
            return Result(
                true,
                Doc(title = title, blocks = blocks)
            )
        } catch (e: Exception) {
            return Result(false, null, "قراءة PDF فشلت: " + (e.message ?: "خطأ غير معروف"))
        } finally {
            try {
                doc?.close()
            } catch (e: Exception) {
            }
        }
    }

    private fun renderPages(ctx: Context, doc: PDDocument): List<File> {
        val out = ArrayList<File>()
        val total = doc.numberOfPages
        val limit = minOf(total, 10)
        val renderer = PDFRenderer(doc)
        for (i in 0 until limit) {
            try {
                val bmp: Bitmap = renderer.renderImageWithDPI(i, 150f)
                val target = File(Images.dir(ctx), "pdfpage-" + System.currentTimeMillis() + "-" + i + ".jpg")
                FileOutputStream(target).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
                bmp.recycle()
                out.add(target)
            } catch (e: Exception) {
                // نكمّل باقي الصفحات
            }
        }
        return out
    }
}
