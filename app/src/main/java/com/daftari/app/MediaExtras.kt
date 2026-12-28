package com.daftari.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.FileOutputStream

/** مرفقات PDF جوه الملاحظة: نسخ الملف لمخزن التطبيق، وأدوات المستند (٥٫٨). */
object PdfFiles {

    fun dir(ctx: Context): File = File(ctx.filesDir, "pdfs").apply { mkdirs() }

    fun import(ctx: Context, uri: Uri): File? {
        val out = File(dir(ctx), "pdf-" + System.currentTimeMillis() + ".pdf")
        return try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            if (out.exists() && out.length() > 0) out else {
                out.delete()
                null
            }
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    /** اسم الملف زي ما هو عند المستخدم (من مزوّد المحتوى). */
    fun displayName(ctx: Context, uri: Uri): String {
        var name = ""
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: ""
            }
        } catch (e: Exception) {
        }
        if (name.isBlank()) {
            name = uri.lastPathSegment?.substringAfterLast('/') ?: ""
        }
        if (name.isBlank()) name = "ملف PDF"
        return name
    }

    // ------------------------------------------------ أدوات المستند (٥٫٨)

    private fun outFile(ctx: Context, tag: String): File =
        File(dir(ctx), tag + "-" + System.currentTimeMillis() + ".pdf")

    fun copyOf(ctx: Context, src: File, tag: String = "نسخة"): File? {
        return try {
            val target = outFile(ctx, tag)
            src.copyTo(target, overwrite = true)
            target
        } catch (e: Exception) {
            null
        }
    }

    fun deletePage(ctx: Context, src: File, index: Int): File? {
        PdfEngine.init(ctx)
        var doc: PDDocument? = null
        return try {
            doc = PDDocument.load(src)
            if (doc.numberOfPages <= 1) {
                null
            } else {
                doc.removePage(index.coerceIn(0, doc.numberOfPages - 1))
                val target = outFile(ctx, "بدون-صفحة")
                doc.save(target)
                target
            }
        } catch (e: Exception) {
            null
        } finally {
            try {
                doc?.close()
            } catch (e: Exception) {
            }
        }
    }

    fun movePage(ctx: Context, src: File, from: Int, to: Int): File? {
        PdfEngine.init(ctx)
        var doc: PDDocument? = null
        var outDoc: PDDocument? = null
        return try {
            doc = PDDocument.load(src)
            val count = doc.numberOfPages
            val a = from.coerceIn(0, count - 1)
            val b = to.coerceIn(0, count - 1)
            if (a == b) {
                null
            } else {
                val order = ArrayList<Int>()
                for (i in 0 until count) order.add(i)
                val moving = order.removeAt(a)
                order.add(b, moving)
                outDoc = PDDocument()
                for (index in order) outDoc.importPage(doc.getPage(index))
                val target = outFile(ctx, "ترتيب")
                outDoc.save(target)
                target
            }
        } catch (e: Exception) {
            null
        } finally {
            try {
                outDoc?.close()
            } catch (e: Exception) {
            }
            try {
                doc?.close()
            } catch (e: Exception) {
            }
        }
    }

    fun extractPage(ctx: Context, src: File, index: Int): File? {
        PdfEngine.init(ctx)
        var source: PDDocument? = null
        var outDoc: PDDocument? = null
        return try {
            source = PDDocument.load(src)
            outDoc = PDDocument()
            outDoc.importPage(source.getPage(index.coerceIn(0, source.numberOfPages - 1)))
            val target = outFile(ctx, "صفحة")
            outDoc.save(target)
            target
        } catch (e: Exception) {
            null
        } finally {
            try {
                outDoc?.close()
            } catch (e: Exception) {
            }
            try {
                source?.close()
            } catch (e: Exception) {
            }
        }
    }

    fun merge(ctx: Context, first: File, second: File): File? {
        PdfEngine.init(ctx)
        var one: PDDocument? = null
        var two: PDDocument? = null
        var outDoc: PDDocument? = null
        return try {
            one = PDDocument.load(first)
            two = PDDocument.load(second)
            outDoc = PDDocument()
            for (i in 0 until one.numberOfPages) outDoc.importPage(one.getPage(i))
            for (i in 0 until two.numberOfPages) outDoc.importPage(two.getPage(i))
            val target = outFile(ctx, "مدموج")
            outDoc.save(target)
            target
        } catch (e: Exception) {
            null
        } finally {
            try {
                outDoc?.close()
            } catch (e: Exception) {
            }
            try {
                one?.close()
            } catch (e: Exception) {
            }
            try {
                two?.close()
            } catch (e: Exception) {
            }
        }
    }

    /**
     * ضغط: كل صفحة بتترسم صورة بمقاس أصغر وبعدين بتتحفظ في PDF جديد.
     * النص مش هيفضل قابل للتحديد في النسخة المضغوطة.
     */
    fun compress(ctx: Context, src: File, width: Int = 1100): File? {
        val session = PdfSession(src)
        if (!session.isValid()) {
            session.close()
            return null
        }
        val doc = PdfDocument()
        return try {
            for (i in 0 until session.pageCount) {
                val bitmap = session.render(i, width) ?: continue
                val info = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, i + 1).create()
                val page = doc.startPage(info)
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawBitmap(
                    bitmap, 0f, 0f,
                    Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                )
                doc.finishPage(page)
                bitmap.recycle()
            }
            val target = outFile(ctx, "مضغوط")
            FileOutputStream(target).use { stream -> doc.writeTo(stream) }
            target
        } catch (e: Exception) {
            null
        } finally {
            try {
                doc.close()
            } catch (e: Exception) {
            }
            session.close()
        }
    }
}

/** صور الكاميرا: بنعمل الملف إحنا وبنبعت مساره للتطبيق المصوّر. */
object CameraShots {

    fun newFile(ctx: Context): File =
        File(Images.dir(ctx), "cam-" + System.currentTimeMillis() + ".jpg")

    fun uri(ctx: Context, file: File): Uri =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
}

/**
 * بناء PDF من صور: مقاسين —
 * "image" (على قد الصورة): صفحة لكل صورة بنفس نسبتها، الصورة بتغطي الصفحة كلها من غير
 * أي هوامش؛ و"a4": صفحة A4 لكل صورة والصورة بتكبر لأقصى حد جوه الصفحة من غير هوامش.
 */
object PdfFromImages {

    private const val PAGE_W = 595
    private const val PAGE_H = 842

    fun build(ctx: Context, images: List<File>, pageSize: String = "image"): File? {
        if (images.isEmpty()) return null
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val out = File(dir, "صور-" + System.currentTimeMillis() + ".pdf")
        val doc = PdfDocument()
        var pages = 0
        return try {
            for (file in images) {
                val bmp: Bitmap = Images.load(file.absolutePath, 2400) ?: continue
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
                if (pageSize == "image") {
                    val longest = maxOf(bmp.width, bmp.height).coerceAtLeast(1).toFloat()
                    val scale = PAGE_H / longest
                    val pw = (bmp.width * scale).toInt().coerceAtLeast(48)
                    val ph = (bmp.height * scale).toInt().coerceAtLeast(48)
                    val info = PdfDocument.PageInfo.Builder(pw, ph, pages + 1).create()
                    val page = doc.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(bmp, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), paint)
                    doc.finishPage(page)
                } else {
                    val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pages + 1).create()
                    val page = doc.startPage(info)
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    val scale = minOf(
                        PAGE_W / bmp.width.toFloat(),
                        PAGE_H / bmp.height.toFloat()
                    )
                    val w = bmp.width * scale
                    val h = bmp.height * scale
                    val left = (PAGE_W - w) / 2f
                    val top = (PAGE_H - h) / 2f
                    canvas.drawBitmap(bmp, null, RectF(left, top, left + w, top + h), paint)
                    doc.finishPage(page)
                }
                pages++
                bmp.recycle()
            }
            if (pages == 0) {
                doc.close()
                return null
            }
            FileOutputStream(out).use { doc.writeTo(it) }
            out
        } catch (e: Exception) {
            out.delete()
            null
        } finally {
            try {
                doc.close()
            } catch (e: Exception) {
            }
        }
    }
}
