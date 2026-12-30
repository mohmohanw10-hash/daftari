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
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * استيراد ملف Word (.docx) أو PDF لمذكرة قابلة للتعديل.
 * ٥٫٥٠: قارئ Word اتوسّع — الـ docx بيتفتح كملاحظة غنية: العناوين، العريض/المائل/الخط تحت،
 * القوائم المرقّمة والنقطية، الجداول كصفوف نص، والصور اللي جوه الملف (word/media) بتتضمّن.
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
        withContext(Dispatchers.IO) { fromUriIo(ctx, uri, name, mime) }

    /** نسخة متزامنة (للـ share/open اللي بتيجي من غير كوروتين). */
    fun fromUriBlocking(ctx: Context, uri: Uri, name: String, mime: String): Result =
        fromUriIo(ctx, uri, name, mime)

    private fun fromUriIo(ctx: Context, uri: Uri, name: String, mime: String): Result {
        val lower = name.lowercase()
        val isPdf = lower.endsWith(".pdf") || mime.contains("pdf")
        val isDocx = lower.endsWith(".docx") || mime.contains("wordprocessingml")
        val isAudio = AudioImport.isAudio(name, mime)
        return try {
            when {
                isAudio && !isDocx && !isPdf -> {
                    val f = AudioImport.copy(ctx, uri, name, mime)
                        ?: return Result(false, null, "مش قادر أفتح الملف الصوتي")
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
                    val tmp = File(ctx.cacheDir, "import-" + System.currentTimeMillis() + ".docx")
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { out -> input.copyTo(out) }
                        }
                        if (!tmp.exists() || tmp.length() == 0L) {
                            return Result(false, null, "مش قادر أفتح الملف")
                        }
                        val blocks = readDocx(ctx, tmp)
                        if (blocks.isEmpty()) {
                            return Result(false, null, "الملف مفيهوش نص أقرأه")
                        }
                        Result(true, Doc(title = titleOf(name), blocks = blocks))
                    } finally {
                        tmp.delete()
                    }
                }
                isPdf -> {
                    val tmp = File(ctx.cacheDir, "import-" + System.currentTimeMillis() + ".pdf")
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { out -> input.copyTo(out) }
                        }
                        if (!tmp.exists() || tmp.length() == 0L) {
                            return Result(false, null, "مش قادر أفتح الملف")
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

    // ------------------------------------------------------------- Word (docx)

    private fun readDocx(ctx: Context, file: File): List<Block> {
        var zf: ZipFile? = null
        try {
            zf = ZipFile(file)
            val docEntry = zf.getEntry("word/document.xml") ?: return emptyList()
            val rels = HashMap<String, String>()
            zf.getEntry("word/_rels/document.xml.rels")?.let { e ->
                zf.getInputStream(e)?.use { s -> parseRels(s, rels) }
            }
            val bullets = HashMap<String, Boolean>()
            zf.getEntry("word/numbering.xml")?.let { e ->
                zf.getInputStream(e)?.use { s -> parseNumbering(s, bullets) }
            }
            val reader = DocxReader(ctx, zf, rels, bullets)
            return zf.getInputStream(docEntry)?.use { s -> reader.parse(s) } ?: emptyList()
        } catch (e: Exception) {
            return emptyList()
        } finally {
            runCatching { zf?.close() }
        }
    }

    private fun tag(el: Element): String {
        val n = el.nodeName ?: return ""
        return if (n.contains(':')) n.substringAfter(':') else n
    }

    private fun parseXml(stream: InputStream): Document? {
        return try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { factory.isExpandEntityReferences = false }
            factory.newDocumentBuilder().parse(stream)
        } catch (e: Exception) {
            null
        }
    }

    private fun parseRels(stream: InputStream, out: MutableMap<String, String>) {
        val dom = parseXml(stream) ?: return
        val list = dom.documentElement.getElementsByTagName("Relationship")
        for (i in 0 until list.length) {
            val el = list.item(i) as? Element ?: continue
            val id = el.getAttribute("Id")
            val target = el.getAttribute("Target")
            if (id.isNotEmpty() && target.isNotEmpty()) out[id] = target
        }
    }

    private fun parseNumbering(stream: InputStream, out: MutableMap<String, Boolean>) {
        val dom = parseXml(stream) ?: return
        val root = dom.documentElement
        val fmtByAbstract = HashMap<String, String>()
        val abstracts = root.getElementsByTagName("w:abstractNum")
        for (i in 0 until abstracts.length) {
            val a = abstracts.item(i) as? Element ?: continue
            val id = a.getAttribute("w:abstractNumId")
            if (id.isEmpty()) continue
            var fmt = ""
            var n = a.firstChild
            while (n != null) {
                val c = n as? Element
                if (c != null && tag(c) == "lvl") {
                    val f = c.getElementsByTagName("w:numFmt")
                    if (f.length > 0) {
                        fmt = (f.item(0) as? Element)?.getAttribute("w:val") ?: ""
                        break
                    }
                }
                n = n.nextSibling
            }
            fmtByAbstract[id] = fmt.lowercase(Locale.US)
        }
        val nums = root.getElementsByTagName("w:num")
        for (i in 0 until nums.length) {
            val n = nums.item(i) as? Element ?: continue
            val numId = n.getAttribute("w:numId")
            if (numId.isEmpty()) continue
            val aidEl = n.getElementsByTagName("w:abstractNumId").item(0) as? Element
            val fmt = fmtByAbstract[aidEl?.getAttribute("w:val") ?: ""] ?: ""
            out[numId] = (fmt == "bullet")
        }
    }

    private class DocxReader(
        private val ctx: Context,
        private val zf: ZipFile,
        private val rels: Map<String, String>,
        private val bullets: Map<String, Boolean>
    ) {
        private var imgSeq = 0
        private val mediaCache = HashMap<String, File?>()

        fun parse(stream: InputStream): List<Block> {
            val dom = ImportDoc.parseXml(stream) ?: return emptyList()
            val bodyList = dom.documentElement.getElementsByTagName("w:body")
            val body = (if (bodyList.length > 0) bodyList.item(0) as? Element else null)
                ?: return emptyList()
            val out = ArrayList<Block>()
            readContainer(body, out)
            return out
        }

        /** يمشي على عناصر الحاوية بالترتيب: فقرة، جدول، جدول محتوى (sdt). */
        private fun readContainer(parent: Element, out: MutableList<Block>) {
            if (out.size > 4000) return
            var n = parent.firstChild
            while (n != null) {
                val c = n as? Element
                if (c != null) {
                    when (ImportDoc.tag(c)) {
                        "p" -> readParagraph(c, out)
                        "tbl" -> readTable(c, out)
                        "sdt" -> {
                            val content = c.getElementsByTagName("w:sdtContent").item(0) as? Element
                            if (content != null) readContainer(content, out)
                        }
                        "sdtContent", "ins", "customXml", "smartTag" -> readContainer(c, out)
                    }
                }
                n = n.nextSibling
            }
        }

        private fun readParagraph(p: Element, out: MutableList<Block>) {
            val pPr = firstChild(p, "pPr")
            val styleId = pPr?.let { pr ->
                val st = pr.getElementsByTagName("w:pStyle")
                if (st.length > 0) (st.item(0) as? Element)?.getAttribute("w:val") ?: "" else ""
            } ?: ""
            var heading = styleId.startsWith("Heading", ignoreCase = true) ||
                styleId.startsWith("Title", ignoreCase = true) ||
                styleId.contains("عنوان")
            if (!heading && pPr != null) {
                val ol = pPr.getElementsByTagName("w:outlineLvl")
                if (ol.length > 0) {
                    val v = ((ol.item(0) as? Element)?.getAttribute("w:val") ?: "").toIntOrNull()
                    if (v != null && v in 0..8) heading = true
                }
            }
            var listType = BlockType.PARAGRAPH
            if (!heading && pPr != null) {
                val np = pPr.getElementsByTagName("w:numPr")
                if (np.length > 0) {
                    val numIdEl = pPr.getElementsByTagName("w:numId").item(0) as? Element
                    val numId = numIdEl?.getAttribute("w:val") ?: ""
                    if (numId.isNotEmpty() && numId != "0") {
                        val isBullet = bullets[numId] ?: true
                        listType = if (isBullet) BlockType.BULLET else BlockType.NUMBERED
                    }
                }
            }
            val paraType = when {
                heading -> BlockType.HEADING
                else -> listType
            }
            val spans = ArrayList<Span>()
            val images = ArrayList<Block>()
            inlineInto(p, spans, images)

            val text = SpanOps.text(spans).trim()
            if (text.isNotEmpty()) {
                out.add(Block(type = paraType, spans = trimSpans(spans)))
            }
            for (im in images) out.add(im)
        }

        private fun trimSpans(spans: List<Span>): List<Span> {
            val list = ArrayList<Span>()
            for (s in spans) {
                if (s.text.isEmpty()) continue
                list.add(s)
            }
            while (list.isNotEmpty() && list[0].text.isBlank()) list.removeAt(0)
            if (list.isNotEmpty()) {
                val f = list[0]
                val t = f.text.trimStart()
                if (t != f.text) list[0] = f.copy(text = t)
            }
            if (list.isNotEmpty()) {
                val l = list[list.size - 1]
                val t = l.text.trimEnd()
                if (t != l.text) list[list.size - 1] = l.copy(text = t)
            }
            val res = ArrayList<Span>()
            for (s in list) if (s.text.isNotEmpty()) res.add(s)
            if (res.isEmpty()) res.add(Span(""))
            return res
        }

        /** يمشي جوه الفقرة ويجمع النص المنسق + الصور بالترتيب. */
        private fun inlineInto(parent: Element, spans: MutableList<Span>, images: MutableList<Block>) {
            var n = parent.firstChild
            while (n != null) {
                val c = n as? Element
                if (c != null) {
                    when (ImportDoc.tag(c)) {
                        "r" -> readRun(c, spans, images)
                        "hyperlink", "ins", "smartTag", "customXml", "fldSimple", "sdtContent", "sdt" ->
                            inlineInto(c, spans, images)
                    }
                }
                n = n.nextSibling
            }
        }

        private fun readRun(r: Element, spans: MutableList<Span>, images: MutableList<Block>) {
            val rPr = firstChild(r, "rPr")
            val bold = runFlag(rPr, "w:b")
            val italic = runFlag(rPr, "w:i")
            val underline = runUnderline(rPr)
            val sb = StringBuilder()
            fun flush() {
                if (sb.isNotEmpty()) {
                    spans.add(Span(sb.toString(), bold = bold, italic = italic, underline = underline))
                    sb.setLength(0)
                }
            }
            var n = r.firstChild
            while (n != null) {
                val c = n as? Element
                if (c != null) {
                    when (ImportDoc.tag(c)) {
                        "t" -> sb.append(c.textContent ?: "")
                        "tab" -> sb.append("\t")
                        "br", "cr" -> sb.append(" ")
                        "drawing" -> {
                            flush()
                            val im = imageFromDrawing(c)
                            if (im != null) images.add(im)
                        }
                    }
                }
                n = n.nextSibling
            }
            flush()
        }

        private fun imageFromDrawing(drawing: Element): Block? {
            val blips = drawing.getElementsByTagName("a:blip")
            if (blips.length == 0) return null
            for (i in 0 until blips.length) {
                val b = blips.item(i) as? Element ?: continue
                var rid = b.getAttribute("r:embed")
                if (rid.isEmpty()) rid = b.getAttribute("embed")
                if (rid.isEmpty()) continue
                val target = rels[rid] ?: continue
                val f = extractImage(target) ?: continue
                return Block(type = BlockType.IMAGE, imagePath = f.absolutePath, imageName = f.name)
            }
            return null
        }

        private fun extractImage(target: String): File? {
            if (mediaCache.containsKey(target)) return mediaCache[target]
            val t0 = target.replace('\\', '/').trim()
            if (t0.isEmpty() || t0.startsWith("http")) {
                mediaCache[target] = null
                return null
            }
            val t = t0.trimStart('/')
            val candidates = ArrayList<String>()
            candidates.add(t)
            if (!t.startsWith("word/")) candidates.add("word/" + t)
            val entry = candidates.firstNotNullOfOrNull { name -> runCatching { zf.getEntry(name) }.getOrNull() }
            if (entry == null) {
                mediaCache[target] = null
                return null
            }
            val ext = entry.name.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext != "png" && ext != "jpg" && ext != "jpeg" && ext != "gif" && ext != "webp" && ext != "bmp") {
                mediaCache[target] = null
                return null
            }
            val outExt = if (ext == "jpeg") "jpg" else ext
            imgSeq++
            val out = File(Images.dir(ctx), "img-" + System.currentTimeMillis() + "-" + imgSeq + "." + outExt)
            val ok = try {
                zf.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                out.exists() && out.length() > 0
            } catch (e: Exception) {
                false
            }
            if (!ok) {
                runCatching { out.delete() }
                mediaCache[target] = null
                return null
            }
            mediaCache[target] = out
            return out
        }

        /** الجداول: كل صف سطر نص فيه الخلايا مفصولة بـ | (عشان يفضل قابل للتعديل جوه الملاحظة). */
        private fun readTable(tbl: Element, out: MutableList<Block>) {
            var rowsLeft = 300
            var n = tbl.firstChild
            while (n != null && rowsLeft > 0) {
                val c = n as? Element
                if (c != null && ImportDoc.tag(c) == "tr") {
                    val cells = ArrayList<String>()
                    var cn = c.firstChild
                    while (cn != null && cells.size < 16) {
                        val cell = cn as? Element
                        if (cell != null && ImportDoc.tag(cell) == "tc") {
                            cells.add(cellText(cell))
                        }
                        cn = if (cell != null) cell.nextSibling else cn.nextSibling
                    }
                    val line = cells.map { it.trim() }.joinToString(" | ").trim()
                    if (line.replace("|", "").isNotBlank()) {
                        out.add(Block(type = BlockType.PARAGRAPH, spans = listOf(Span(cleanSpaces(line)))))
                        rowsLeft--
                    }
                }
                n = if (c != null) c.nextSibling else n.nextSibling
            }
        }

        private fun cellText(tc: Element): String {
            val parts = ArrayList<String>()
            val ps = tc.getElementsByTagName("w:p")
            val lim = minOf(ps.length, 20)
            for (i in 0 until lim) {
                val p = ps.item(i) as? Element ?: continue
                val spans = ArrayList<Span>()
                val imgs = ArrayList<Block>()
                inlineInto(p, spans, imgs)
                val t = SpanOps.text(spans).trim()
                if (t.isNotEmpty()) parts.add(t)
            }
            return parts.joinToString(" ")
        }

        private fun cleanSpaces(s: String): String {
            val sb = StringBuilder()
            var prevSpace = false
            for (ch in s) {
                val sp = ch == '\n' || ch == '\r' || ch == '\t' || ch == ' '
                if (sp) {
                    if (!prevSpace) sb.append(' ')
                } else {
                    sb.append(ch)
                }
                prevSpace = sp
            }
            return sb.toString().trim()
        }

        private fun firstChild(el: Element, tagName: String): Element? {
            var n = el.firstChild
            while (n != null) {
                val c = n as? Element
                if (c != null && ImportDoc.tag(c) == tagName) return c
                n = n.nextSibling
            }
            return null
        }

        private fun runFlag(rPr: Element?, t: String): Boolean {
            if (rPr == null) return false
            val list = rPr.getElementsByTagName(t)
            for (i in 0 until list.length) {
                val x = list.item(i) as? Element ?: continue
                val v = x.getAttribute("w:val").lowercase(Locale.US)
                return v != "0" && v != "false" && v != "off" && v != "none"
            }
            return false
        }

        private fun runUnderline(rPr: Element?): Boolean {
            if (rPr == null) return false
            val list = rPr.getElementsByTagName("w:u")
            for (i in 0 until list.length) {
                val x = list.item(i) as? Element ?: continue
                val v = x.getAttribute("w:val").lowercase(Locale.US)
                return v != "none" && v != "0" && v != "false" && v != "off"
            }
            return false
        }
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
