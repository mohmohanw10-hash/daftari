package com.daftari.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument as AndroidPdf
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** كلمة من طبقة نص الـPDF: الإحداثيات كنسبة من عرض وطول الصفحة (٠..١) من فوق لتحت. */
data class PdfWord(
    val text: String,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float
)

/** تظليل محفوظ: صفحة + لون + النص + مستطيلات (كل واحد x,y,w,h كنسبة). */
class PdfMark(
    var id: String,
    var page: Int,
    var color: Int,
    var text: String,
    var rects: List<FloatArray>
)

/** جلسة رسم مستند: الباراميتر بيتفتح مرة، والصفحات بتترسم عند الطلب. */
class PdfSession(val file: File) {

    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    var pageCount: Int = 0
        private set

    init {
        try {
            val d = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd = d
            val r = PdfRenderer(d)
            renderer = r
            pageCount = r.pageCount
        } catch (e: Exception) {
            pageCount = 0
        }
    }

    fun isValid(): Boolean = renderer != null && pageCount > 0

    /** أبعاد الصفحة بنقط الـPDF (١/٧٢ بوصة). */
    fun pageSize(index: Int): Pair<Int, Int> {
        val r = renderer ?: return 0 to 0
        if (pageCount <= 0) return 0 to 0
        return try {
            val page = r.openPage(index.coerceIn(0, pageCount - 1))
            val size = page.width to page.height
            page.close()
            size
        } catch (e: Exception) {
            0 to 0
        }
    }

    fun render(index: Int, targetWidth: Int): Bitmap? {
        val r = renderer ?: return null
        if (pageCount <= 0) return null
        var page: PdfRenderer.Page? = null
        return try {
            page = r.openPage(index.coerceIn(0, pageCount - 1))
            val w = targetWidth.coerceAtLeast(240)
            val scale = w.toFloat() / page.width.toFloat()
            val h = (page.height * scale).toInt().coerceAtLeast(240)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (e: Exception) {
            null
        } finally {
            try {
                page?.close()
            } catch (e: Exception) {
            }
        }
    }

    fun close() {
        try {
            renderer?.close()
        } catch (e: Exception) {
        }
        try {
            pfd?.close()
        } catch (e: Exception) {
        }
        renderer = null
        pfd = null
    }
}

/** ٥٫٢٨: عنصر في فهرس المستند (العنوان + رقم الصفحة من ٠). */
data class PdfOutlineEntry(val title: String, val page: Int)

/** محوّل بين الشاشة وقارئ الـPDF. */
object PdfBridge {
    /** مسار ملف جاي من برّه التطبيق (مشاركة/فتح بـ) وبيتفتح أول ما الشاشة تشتغل. */
    var pendingUri: String? = null

    /** 5.29: «قارئ PDF» من شريط الأدوات — افتح آخر PDF اتفتح (أو اختيار ملف لو مفيش). */
    var wantLast: Boolean = false

    fun take(): String? {
        val v = pendingUri
        pendingUri = null
        return v
    }

    fun takeWantLast(): Boolean {
        val v = wantLast
        wantLast = false
        return v
    }
}

/** محرّك الـPDF: تحويل الملفات وطبقة النص. أدوات المستند في PdfFiles (MediaExtras.kt). */
object PdfEngine {

    fun init(ctx: Context) {
        try {
            PDFBoxResourceLoader.init(ctx.applicationContext)
        } catch (t: Throwable) {
        }
    }

    fun dir(ctx: Context): File = File(ctx.filesDir, "pdfs").apply { mkdirs() }

    /** ينسخ ملف من برّه التطبيق لمجلدنا ونشتغل عليه. */
    fun import(ctx: Context, uri: Uri, displayName: String? = null): File? {
        return try {
            val base = (displayName ?: "مستند").removeSuffix(".pdf").removeSuffix(".PDF")
            val safeBase = base.take(40).ifBlank { "مستند" }
            val target = File(dir(ctx), safeBase + "-" + System.currentTimeMillis() + ".pdf")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            }
            if (target.exists() && target.length() > 0L) target else null
        } catch (e: Exception) {
            null
        }
    }

    fun pageCount(file: File): Int {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            renderer.pageCount
        } catch (e: Exception) {
            0
        } finally {
            try {
                renderer?.close()
            } catch (e: Exception) {
            }
            try {
                pfd?.close()
            } catch (e: Exception) {
            }
        }
    }

    /** ٥٫٢٨: فهرس المستند (bookmarks) — عنوان ورقم صفحة لكل عنصر. */
    fun outline(file: File): List<PdfOutlineEntry> {
        val out = ArrayList<PdfOutlineEntry>()
        var doc: PDDocument? = null
        try {
            doc = PDDocument.load(file)
            val d = doc
            val root = d.documentCatalog?.documentOutline ?: return out
            fun walk(node: PDOutlineNode?, depth: Int) {
                if (node == null || depth > 8 || out.size > 500) return
                var child: PDOutlineItem? = try { node.firstChild } catch (t: Throwable) { null }
                while (child != null && out.size <= 500) {
                    val item: PDOutlineItem = child
                    val title = try { item.title?.trim().orEmpty() } catch (t: Throwable) { "" }
                    val pageIdx = try {
                        val page = item.findDestinationPage(d)
                        if (page != null) d.pages.indexOf(page) else -1
                    } catch (t: Throwable) { -1 }
                    if (title.isNotEmpty() && pageIdx >= 0) out.add(PdfOutlineEntry(title, pageIdx))
                    walk(item, depth + 1)
                    child = try { item.nextSibling } catch (t: Throwable) { null }
                }
            }
            walk(root, 0)
        } catch (t: Throwable) {
        } finally {
            try {
                doc?.close()
            } catch (e: Exception) {
            }
        }
        return out
    }

    // ------------------------------------------------ طبقة النص (PDFBox)

    private class PosCollector : PDFTextStripper() {
        val byPage = LinkedHashMap<Int, MutableList<TextPosition>>()

        override fun writeString(text: String, textPositions: MutableList<TextPosition>?) {
            val list = textPositions ?: return
            if (list.isEmpty()) return
            val pageNo = currentPageNo
            val bucket = byPage[pageNo] ?: ArrayList<TextPosition>()
            bucket.addAll(list)
            byPage[pageNo] = bucket
        }
    }

    /** طبقة نص كل صفحة: كلمات بمستطيلاتها. صفحة فاضية أو مش متاحة = قايمة فاضية. */
    fun textLayer(file: File): List<List<PdfWord>> {
        val out = ArrayList<List<PdfWord>>()
        var doc: PDDocument? = null
        try {
            doc = PDDocument.load(file)
            val collector = PosCollector()
            collector.sortByPosition = true
            collector.getText(doc)
            val total = doc.numberOfPages
            for (i in 0 until total) {
                val page = doc.getPage(i)
                val box = page.mediaBox
                val rotated = page.rotation % 360 != 0
                val positions = collector.byPage[i + 1] ?: emptyList()
                out.add(
                    if (rotated || positions.isEmpty()) emptyList()
                    else buildWords(positions, box.width, box.height)
                )
            }
        } catch (t: Throwable) {
            // المستند ممكن يكون مشفّر أو مش مدعوم أو مورد PDFBox ناقص — بنكمل من غير طبقة نص
        } finally {
            try {
                doc?.close()
            } catch (e: Exception) {
            }
        }
        return out
    }

    /** بيجمّع حروف السطر الواحد في كلمات: الفراغ أو الفجوة بينهم يقسّموا. */
    private fun buildWords(
        list: List<TextPosition>,
        pageW: Float,
        pageH: Float
    ): List<PdfWord> {
        if (pageW <= 0f || pageH <= 0f) return emptyList()
        val words = ArrayList<PdfWord>()
        val sb = StringBuilder()
        var minX = 0f
        var maxX = 0f
        var topY = 0f
        var bottomY = 0f
        var lastRight = 0f
        var open = false

        fun flush() {
            if (open && sb.isNotEmpty()) {
                val x0 = (minX / pageW).coerceIn(0f, 1f)
                val x1 = (maxX / pageW).coerceIn(0f, 1f)
                val y0 = (topY / pageH).coerceIn(0f, 1f)
                val y1 = (bottomY / pageH).coerceIn(0f, 1f)
                words.add(
                    PdfWord(
                        text = sb.toString(),
                        x = x0,
                        y = y0,
                        w = (x1 - x0).coerceAtLeast(0.002f),
                        h = (y1 - y0).coerceAtLeast(0.005f)
                    )
                )
            }
            sb.setLength(0)
            open = false
        }

        for (tp in list) {
            val ch = tp.unicode ?: ""
            if (ch.isBlank()) {
                flush()
                continue
            }
            val x = tp.xDirAdj
            val h = if (tp.heightDir > 0f) tp.heightDir else 10f
            val top = (tp.yDirAdj - h).coerceAtLeast(0f)
            val right = x + if (tp.widthDirAdj > 0f) tp.widthDirAdj else h * 0.4f
            if (open && x - lastRight > h * 0.45f) flush()
            if (!open) {
                sb.setLength(0)
                minX = x
                maxX = right
                topY = top
                bottomY = top + h
                open = true
            } else {
                if (x < minX) minX = x
                if (right > maxX) maxX = right
                if (top < topY) topY = top
                if (top + h > bottomY) bottomY = top + h
            }
            sb.append(ch)
            lastRight = right
        }
        flush()
        return words
    }
}

/** تظليل محفوظ لكل مستند (بالمفتاح: اسم الملف + حجمه). */
object PdfMarks {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_pdf_marks", Context.MODE_PRIVATE)

    fun docKey(file: File): String = file.name + "|" + file.length()

    fun load(ctx: Context, key: String): MutableList<PdfMark> {
        val list = ArrayList<PdfMark>()
        try {
            val raw = sp(ctx).getString(key, "") ?: return list
            if (raw.isBlank()) return list
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val rects = ArrayList<FloatArray>()
                val rectArray = o.optJSONArray("rects")
                if (rectArray != null) {
                    for (r in 0 until rectArray.length()) {
                        val pair = rectArray.optJSONArray(r) ?: continue
                        if (pair.length() >= 4) {
                            rects.add(
                                floatArrayOf(
                                    pair.optDouble(0).toFloat(),
                                    pair.optDouble(1).toFloat(),
                                    pair.optDouble(2).toFloat(),
                                    pair.optDouble(3).toFloat()
                                )
                            )
                        }
                    }
                }
                list.add(
                    PdfMark(
                        id = o.optString("id", "m" + i),
                        page = o.optInt("page", 0),
                        color = o.optInt("color", 0),
                        text = o.optString("text", ""),
                        rects = rects
                    )
                )
            }
        } catch (e: Exception) {
        }
        return list
    }

    fun save(ctx: Context, key: String, marks: List<PdfMark>) {
        try {
            val array = JSONArray()
            for (m in marks) {
                val o = JSONObject()
                o.put("id", m.id)
                o.put("page", m.page)
                o.put("color", m.color)
                o.put("text", m.text)
                val rects = JSONArray()
                for (r in m.rects) {
                    val one = JSONArray()
                    one.put(r[0].toDouble())
                    one.put(r[1].toDouble())
                    one.put(r[2].toDouble())
                    one.put(r[3].toDouble())
                    rects.put(one)
                }
                o.put("rects", rects)
                array.put(o)
            }
            sp(ctx).edit().putString(key, array.toString()).apply()
        } catch (e: Exception) {
        }
    }
}
