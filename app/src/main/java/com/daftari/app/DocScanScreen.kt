package com.daftari.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** 5.30: فلاتر ماسح المستندات — تلقائي / مستند / أبيض وأسود / ملون / إضاءة. */
enum class ScanFilter(val label: String) {
    AUTO("تلقائي"),
    DOC("مستند"),
    BW("أبيض وأسود"),
    COLOR("ملون"),
    LIGHT("إضاءة")
}

/**
 * 5.30: محرك ماسح المستندات — كشف حدود الورقة بأكبر شكل رباعي، قص منظور،
 * وتحسين تلقائي (توازن أبيض + تباين + تنقية + تحويل لمستند أبيض وأسود).
 * كله Kotlin خالص على الصور المصغّرة وبسرعة في الخلفية.
 */
object DocScan {

    fun fullCorners(): List<Offset> = listOf(
        Offset(0f, 0f),
        Offset(1f, 0f),
        Offset(1f, 1f),
        Offset(0f, 1f)
    )

    /**
     * كشف حدود الورقة تلقائيًا:
     * 1) بنملأ الخلفية من الحواف (لون الحواف) عشان نفصل الورقة عن الترابيزة/الخلفية.
     * 2) أكبر جزء متصل مش خلفية هو الورقة.
     * 3) أركان الشكل الرباعي = أبعد نقطة في كل اتجاه (TL/TR/BR/BL).
     * 4) لو مفيش نتيجة واضحة: نجرب القناع الفاتح (Otsu)، ولو برضه مفيش نرجّع null
     *    (المستخدم يستخدم الصورة كاملة).
     */
    fun detectCorners(src: File): List<Offset>? {
        return try {
            val bmp = Images.load(src.absolutePath, 260) ?: return null
            val w = bmp.width
            val h = bmp.height
            if (w < 24 || h < 24) {
                bmp.recycle()
                return null
            }
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            bmp.recycle()

            // (أ) قناع الخلفية = مش شبه لون الحواف
            var rs = 0L
            var gs = 0L
            var bs = 0L
            var en = 0L
            for (x in 0 until w) {
                for (yy in intArrayOf(0, h - 1)) {
                    val p = px[yy * w + x]
                    rs += (p shr 16) and 0xFF
                    gs += (p shr 8) and 0xFF
                    bs += p and 0xFF
                    en++
                }
            }
            for (y in 0 until h) {
                for (xx in intArrayOf(0, w - 1)) {
                    val p = px[y * w + xx]
                    rs += (p shr 16) and 0xFF
                    gs += (p shr 8) and 0xFF
                    bs += p and 0xFF
                    en++
                }
            }
            val edgeN = en.coerceAtLeast(1)
            val br = (rs / edgeN).toInt()
            val bg = (gs / edgeN).toInt()
            val bb = (bs / edgeN).toInt()
            val bgMask = BooleanArray(w * h)
            val q = IntArray(w * h)
            var qh = 0
            var qt = 0
            fun nearBg(i: Int): Boolean {
                val p = px[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                return abs(r - br) + abs(g - bg) + abs(b - bb) <= 96
            }
            fun push(i: Int) {
                if (!bgMask[i] && nearBg(i)) {
                    bgMask[i] = true
                    q[qt++] = i
                }
            }
            for (x in 0 until w) {
                push(x)
                push((h - 1) * w + x)
            }
            for (y in 0 until h) {
                push(y * w)
                push(y * w + w - 1)
            }
            while (qh < qt) {
                val i = q[qh++]
                val x = i % w
                val y = i / w
                if (x > 0) push(i - 1)
                if (x < w - 1) push(i + 1)
                if (y > 0) push(i - w)
                if (y < h - 1) push(i + w)
            }

            val fromBg = quadOfLargest(BooleanArray(w * h) { !bgMask[it] }, w, h)
            if (fromBg != null) return fromBg

            // (ب) بديل: القناع الفاتح (ورقة بيضاء على خلفية غامقة)
            val lum = IntArray(w * h)
            val hist = IntArray(256)
            for (i in px.indices) {
                val p = px[i]
                val l = (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
                lum[i] = l
                hist[l]++
            }
            val total = lum.size
            var sumAll = 0.0
            for (v in 0..255) sumAll += v.toDouble() * hist[v]
            var wB = 0
            var sumB = 0.0
            var best = -1.0
            var thr = 128
            for (t in 0..255) {
                wB += hist[t]
                if (wB == 0) continue
                val wF = total - wB
                if (wF == 0) break
                sumB += t.toDouble() * hist[t]
                val mB = sumB / wB
                val mF = (sumAll - sumB) / wF
                val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
                if (between > best) {
                    best = between
                    thr = t
                }
            }
            val bright = BooleanArray(w * h)
            for (i in lum.indices) bright[i] = lum[i] > thr
            quadOfLargest(bright, w, h)
        } catch (t: Throwable) {
            null
        }
    }

    /** أكبر جزء متصل في القناع + أركانه الأربعة كنِسب من الصورة. بيرجّع null لو مساحته غير معقولة. */
    private fun quadOfLargest(mask: BooleanArray, w: Int, h: Int): List<Offset>? {
        val seen = BooleanArray(w * h)
        val q = IntArray(w * h)
        var bestArea = 0
        var bTl = -1
        var bTr = -1
        var bBr = -1
        var bBl = -1
        for (start in 0 until w * h) {
            if (!mask[start] || seen[start]) continue
            var qh = 0
            var qt = 0
            q[qt++] = start
            seen[start] = true
            var area = 0
            var minS = Int.MAX_VALUE
            var maxS = Int.MIN_VALUE
            var minD = Int.MAX_VALUE
            var maxD = Int.MIN_VALUE
            var tl = start
            var tr = start
            var br = start
            var bl = start
            while (qh < qt) {
                val i = q[qh++]
                val x = i % w
                val y = i / w
                area++
                val s = x + y
                val d = x - y
                if (s < minS) {
                    minS = s
                    tl = i
                }
                if (s > maxS) {
                    maxS = s
                    br = i
                }
                if (d > maxD) {
                    maxD = d
                    tr = i
                }
                if (d < minD) {
                    minD = d
                    bl = i
                }
                if (x > 0 && mask[i - 1] && !seen[i - 1]) {
                    seen[i - 1] = true
                    q[qt++] = i - 1
                }
                if (x < w - 1 && mask[i + 1] && !seen[i + 1]) {
                    seen[i + 1] = true
                    q[qt++] = i + 1
                }
                if (y > 0 && mask[i - w] && !seen[i - w]) {
                    seen[i - w] = true
                    q[qt++] = i - w
                }
                if (y < h - 1 && mask[i + w] && !seen[i + w]) {
                    seen[i + w] = true
                    q[qt++] = i + w
                }
            }
            if (area > bestArea) {
                bestArea = area
                bTl = tl
                bTr = tr
                bBr = br
                bBl = bl
            }
        }
        val frac = bestArea.toFloat() / (w * h).toFloat()
        if (frac < 0.10f || frac > 0.985f) return null
        if (bTl < 0 || bTr < 0 || bBr < 0 || bBl < 0) return null
        fun pt(i: Int): Offset = Offset((i % w).toFloat() / w, (i / w).toFloat() / h)
        val quad = listOf(pt(bTl), pt(bTr), pt(bBr), pt(bBl))
        var area2 = 0.0
        for (i in quad.indices) {
            val a = quad[i]
            val b = quad[(i + 1) % quad.size]
            area2 += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        area2 = abs(area2) / 2.0
        if (area2 < 0.08 || area2 > 0.99) return null
        return quad
    }

    /**
     * قص المنظور + التحسين: بيحافظ على نسبة الورقة الحقيقية (مش بيجبر A4)،
     * وبيكبّر لأقصى دقة معقولة (أقصى ضلع 1600) عشان السرعة.
     */
    fun crop(
        ctx: Context,
        src: File,
        corners: List<Offset>,
        maxWidth: Int = 1600,
        filter: ScanFilter = ScanFilter.AUTO
    ): File? {
        val bmp: Bitmap = Images.load(src.absolutePath, 2600) ?: return null
        if (corners.size < 4) {
            bmp.recycle()
            return null
        }
        var out: Bitmap? = null
        return try {
            val w = bmp.width.toFloat()
            val h = bmp.height.toFloat()
            val xs = FloatArray(4) { corners[it].x * w }
            val ys = FloatArray(4) { corners[it].y * h }
            fun dist(i: Int, j: Int): Float =
                hypot((xs[i] - xs[j]).toDouble(), (ys[i] - ys[j]).toDouble()).toFloat()
            val estW = max(dist(0, 1), dist(3, 2)).coerceAtLeast(32f)
            val estH = max(dist(0, 3), dist(1, 2)).coerceAtLeast(32f)
            val scale = (maxWidth / max(estW, estH)).coerceAtMost(1f)
            val outW = (estW * scale).toInt().coerceIn(80, 2200)
            val outH = (estH * scale).toInt().coerceIn(80, 2800)
            val srcPts = floatArrayOf(
                xs[0], ys[0],
                xs[1], ys[1],
                xs[2], ys[2],
                xs[3], ys[3]
            )
            val dstPts = floatArrayOf(
                0f, 0f,
                outW.toFloat(), 0f,
                outW.toFloat(), outH.toFloat(),
                0f, outH.toFloat()
            )
            val made = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            out = made
            val canvas = AndroidCanvas(made)
            canvas.drawColor(AndroidColor.WHITE)
            val matrix = Matrix()
            if (!matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) {
                made.recycle()
                bmp.recycle()
                return null
            }
            canvas.drawBitmap(
                bmp,
                matrix,
                AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
            )
            val styled = enhance(made, filter)
            val target = File(
                Images.dir(ctx),
                "scan-" + System.currentTimeMillis() + "-" + (100..999).random() + ".jpg"
            )
            val scanQuality = ExtraPrefs.int(ctx, "scan_quality", 92).coerceIn(60, 95)
            FileOutputStream(target).use { styled.compress(Bitmap.CompressFormat.JPEG, scanQuality, it) }
            if (styled !== made) styled.recycle()
            made.recycle()
            bmp.recycle()
            target
        } catch (t: Throwable) {
            runCatching { out?.recycle() }
            runCatching { bmp.recycle() }
            null
        }
    }

    /** 5.30: تدوير الصورة الأصلية ٩٠° يمين وبترجع ملف جديد بنفس الجودة. */
    fun rotateSrc(ctx: Context, src: File): File? {
        val bmp = Images.load(src.absolutePath, 2600) ?: return null
        return try {
            val m = Matrix().apply { postRotate(90f) }
            val rot = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            val target = File(
                Images.dir(ctx),
                "rot-" + System.currentTimeMillis() + "-" + (100..999).random() + ".jpg"
            )
            FileOutputStream(target).use { rot.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (rot !== bmp) rot.recycle()
            bmp.recycle()
            target
        } catch (t: Throwable) {
            runCatching { bmp.recycle() }
            null
        }
    }

    /** 5.30: تحسين الصورة — توازن أبيض (تمديد القنوات) + تباين + تنقية + تحويل مستند. */
    fun enhance(src: Bitmap, filter: ScanFilter): Bitmap {
        return try {
            val w = src.width
            val h = src.height
            if (w < 2 || h < 2) return src
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)
            val histR = IntArray(256)
            val histG = IntArray(256)
            val histB = IntArray(256)
            for (p in px) {
                histR[(p shr 16) and 0xFF]++
                histG[(p shr 8) and 0xFF]++
                histB[p and 0xFF]++
            }
            val total = w * h
            fun loOf(hh: IntArray): Int {
                val t = (total * 0.015f).toInt().coerceAtLeast(1)
                var a = 0
                for (i in 0..255) {
                    a += hh[i]
                    if (a >= t) return i
                }
                return 0
            }
            fun hiOf(hh: IntArray): Int {
                val t = (total * 0.985f).toInt().coerceAtLeast(1)
                var a = 0
                for (i in 0..255) {
                    a += hh[i]
                    if (a >= t) return i
                }
                return 255
            }
            val rLo = loOf(histR)
            val rHi = hiOf(histR)
            val gLo = loOf(histG)
            val gHi = hiOf(histG)
            val bLo = loOf(histB)
            val bHi = hiOf(histB)
            fun stretch(v: Int, l: Int, hi: Int): Int =
                if (hi > l + 8) ((v - l) * 255 / (hi - l)).coerceIn(0, 255) else v
            val lum = IntArray(total)
            var satSum = 0L
            for (i in px.indices) {
                val p = px[i]
                val r = stretch((p shr 16) and 0xFF, rLo, rHi)
                val g = stretch((p shr 8) and 0xFF, gLo, gHi)
                val b = stretch(p and 0xFF, bLo, bHi)
                px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                lum[i] = (r * 299 + g * 587 + b * 114) / 1000
                satSum += max(r, max(g, b)) - min(r, min(g, b))
            }
            when (filter) {
                ScanFilter.BW -> binarizeOtsu(px, lum, w, h)
                ScanFilter.DOC -> binarizeAdaptive(px, lum, w, h)
                ScanFilter.AUTO -> {
                    val avgSat = satSum / total.coerceAtLeast(1)
                    // ورقة/مستند (ألوان باهتة) ← أبيض وأسود نضيف؛ صورة ملونة ← تفضل ملونة ومحسّنة
                    if (avgSat < 38) binarizeAdaptive(px, lum, w, h)
                }
                ScanFilter.COLOR -> {
                    // التمديد فوق عمل توازن الأبيض والتباين والألوان محفوظة
                }
                ScanFilter.LIGHT -> {
                    val lut = IntArray(256) { v ->
                        (255.0 * Math.pow(v / 255.0, 0.72) + 10.0).toInt().coerceIn(0, 255)
                    }
                    for (i in px.indices) {
                        val p = px[i]
                        val r = lut[(p shr 16) and 0xFF]
                        val g = lut[(p shr 8) and 0xFF]
                        val b = lut[p and 0xFF]
                        px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(px, 0, w, 0, 0, w, h)
            out
        } catch (t: Throwable) {
            src
        }
    }

    private fun binarizeOtsu(px: IntArray, lum: IntArray, w: Int, h: Int) {
        val hist = IntArray(256)
        for (l in lum) hist[l]++
        val total = lum.size
        var sumAll = 0.0
        for (v in 0..255) sumAll += v.toDouble() * hist[v]
        var wB = 0
        var sumB = 0.0
        var best = -1.0
        var thr = 128
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                thr = t
            }
        }
        for (i in px.indices) {
            val v = if (lum[i] > thr) 255 else 0
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }

    /** عتبة محلية (Sauvola مبسّطة) بصورة تكاملية — بتطلّع مستند أبيض نضيف بحروف سودا. */
    private fun binarizeAdaptive(px: IntArray, lum: IntArray, w: Int, h: Int) {
        val iw = w + 1
        val integral = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += lum[y * w + x]
                integral[(y + 1) * iw + (x + 1)] = integral[y * iw + (x + 1)] + rowSum
            }
        }
        val half = max(8, min(w, h) / 22)
        for (y in 0 until h) {
            val y0 = max(0, y - half)
            val y1 = min(h - 1, y + half)
            for (x in 0 until w) {
                val x0 = max(0, x - half)
                val x1 = min(w - 1, x + half)
                val area = (x1 - x0 + 1).toLong() * (y1 - y0 + 1).toLong()
                val sum = integral[(y1 + 1) * iw + (x1 + 1)] -
                    integral[y0 * iw + (x1 + 1)] -
                    integral[(y1 + 1) * iw + x0] +
                    integral[y0 * iw + x0]
                val mean = sum.toDouble() / area.toDouble()
                val l = lum[y * w + x]
                val v = if (l.toDouble() < mean * 0.87) 0 else 255
                px[y * w + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
    }
}

/** صفحة ممسوحة: الأصل + الأركان + الفلتر + الناتج المحسّن. */
private data class ScanPageItem(
    val id: Long,
    val original: File,
    val corners: List<Offset>,
    val filter: ScanFilter,
    val result: File,
    val autoDetected: Boolean
)

/** 5.30: حفظ ملف الـPDF والصور على الهاتف — Downloads/Daftari و Pictures/Daftari. */
object ScanExport {

    fun save(ctx: Context, pdf: File, images: List<File>): String? {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val pdfName = "daftari-scan-$stamp.pdf"
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, pdfName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Daftari")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    pdf.inputStream().use { it.copyTo(out) }
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Daftari"
                ).apply { mkdirs() }
                val out = File(dir, pdfName)
                pdf.inputStream().use { inp -> out.outputStream().use { inp.copyTo(it) } }
            }
            var count = 0
            images.forEachIndexed { i, img ->
                try {
                    val name = "daftari-scan-$stamp-${i + 1}.jpg"
                    if (Build.VERSION.SDK_INT >= 29) {
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Daftari")
                        }
                        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        if (uri != null) {
                            ctx.contentResolver.openOutputStream(uri)?.use { out ->
                                img.inputStream().use { it.copyTo(out) }
                            }
                            count++
                        }
                    } else {
                        val dir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                            "Daftari"
                        ).apply { mkdirs() }
                        img.inputStream().use { inp ->
                            File(dir, name).outputStream().use { inp.copyTo(it) }
                        }
                        count++
                    }
                } catch (e: Exception) {
                }
            }
            "Downloads/Daftari/$pdfName" + (if (count > 0) " + $count صورة في Pictures/Daftari" else "")
        } catch (t: Throwable) {
            null
        }
    }
}

private fun filterOfIndex(idx: Int): ScanFilter =
    ScanFilter.values().getOrElse(idx) { ScanFilter.AUTO }

/** شاشة ماسح المستندات: تصوير/استيراد ← كشف حدود وقص وتحسين تلقائي ← تعديل ← PDF. */
@Composable
fun DocScanScreen(
    onClose: () -> Unit,
    onInsert: (List<File>) -> Unit = {},
    onText: (String) -> Unit = {},
    showBack: Boolean = true,
    insertLabel: String = "أدرجها في ملاحظة",
    headerTitle: String = "ماسح المستندات"
) {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var pages by remember { mutableStateOf<List<ScanPageItem>>(emptyList()) }
    var selected by remember { mutableIntStateOf(-1) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }
    var ocrBusy by remember { mutableStateOf(false) }
    var pdfBusy by remember { mutableStateOf(false) }
    var pdf by remember { mutableStateOf<File?>(null) }
    var autoOn by remember { mutableStateOf(settings.scanAuto) }
    var pdfSize by remember { mutableStateOf(settings.scanPdfSize) }
    var editSource by remember { mutableStateOf<File?>(null) }
    var editCorners by remember { mutableStateOf<List<Offset>>(DocScan.fullCorners()) }
    var editPageId by remember { mutableStateOf(-1L) }
    var pendingSave by remember { mutableStateOf<File?>(null) }

    fun selectedPage(): ScanPageItem? = pages.getOrNull(selected)

    fun replacePage(updated: ScanPageItem) {
        pages = pages.map { if (it.id == updated.id) updated else it }
    }

    fun addSource(file: File) {
        if (busy) return
        busy = true
        stage = "بيجهّز الورقة تلقائيًا…"
        val defaultFilter = filterOfIndex(settings.scanFilterDefault)
        val autoNow = autoOn
        scope.launch {
            val item = withContext(Dispatchers.IO) {
                val corners = if (autoNow) {
                    DocScan.detectCorners(file) ?: DocScan.fullCorners()
                } else {
                    DocScan.fullCorners()
                }
                val filter = defaultFilter
                val result = DocScan.crop(context, file, corners, 1600, filter) ?: file
                ScanPageItem(
                    id = System.currentTimeMillis() * 1000L + (100..999).random(),
                    original = file,
                    corners = corners,
                    filter = filter,
                    result = result,
                    autoDetected = autoNow && corners != DocScan.fullCorners()
                )
            }
            pages = pages + item
            selected = pages.size - 1
            busy = false
            stage = ""
            ToastCompat.show(
                context,
                if (item.autoDetected) "اتكشفت الورقة واتقصّت واتحسّنت — عدّل الأركان لو حبيت"
                else "اتضافت الصفحة — اختار فلتر أو «إعادة قص»"
            )
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val shot = cameraFile
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            addSource(shot)
        } else {
            ToastCompat.show(context, "مفيش صورة اتاخدت")
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val f = withContext(Dispatchers.IO) { Images.import(context, uri) }
                if (f == null) {
                    ToastCompat.show(context, "مش قادر أقرأ الصورة")
                } else {
                    addSource(f)
                }
            }
        }
    }

    val multiGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val defaultFilter = filterOfIndex(settings.scanFilterDefault)
            val autoNow = autoOn
            scope.launch {
                busy = true
                stage = "بيجهّز الصور تلقائيًا…"
                val added = withContext(Dispatchers.IO) {
                    val out = ArrayList<ScanPageItem>()
                    for (u in uris) {
                        val f = Images.import(context, u) ?: continue
                        val corners = if (autoNow) {
                            DocScan.detectCorners(f) ?: DocScan.fullCorners()
                        } else {
                            DocScan.fullCorners()
                        }
                        val filter = defaultFilter
                        val res = DocScan.crop(context, f, corners, 1600, filter) ?: f
                        out.add(
                            ScanPageItem(
                                id = System.currentTimeMillis() * 1000L + (100..999).random(),
                                original = f,
                                corners = corners,
                                filter = filter,
                                result = res,
                                autoDetected = autoNow && corners != DocScan.fullCorners()
                            )
                        )
                    }
                    out
                }
                if (added.isNotEmpty()) {
                    pages = pages + added
                    selected = pages.size - 1
                }
                busy = false
                stage = ""
                ToastCompat.show(context, "اتضافت ${added.size} صفحة")
            }
        }
    }

    fun startCamera() {
        try {
            val file = CameraShots.newFile(context)
            cameraFile = file
            cameraLauncher.launch(CameraShots.uri(context, file))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أفتح الكاميرا")
        }
    }

    fun startGallery() {
        try {
            galleryLauncher.launch(arrayOf("image/*"))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أفتح الصور")
        }
    }

    fun applyFilter(p: ScanPageItem, f: ScanFilter) {
        if (busy) return
        if (p.filter == f) return
        busy = true
        stage = "بيظبط الفلتر…"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                DocScan.crop(context, p.original, p.corners, 1600, f)
            }
            if (res != null) {
                replacePage(p.copy(filter = f, result = res))
            }
            busy = false
            stage = ""
        }
    }

    fun rotatePage(p: ScanPageItem) {
        if (busy) return
        busy = true
        stage = "بيدوّر الصفحة…"
        scope.launch {
            val updated = withContext(Dispatchers.IO) {
                val rot = DocScan.rotateSrc(context, p.original) ?: return@withContext null
                val corners = if (autoOn) {
                    DocScan.detectCorners(rot) ?: DocScan.fullCorners()
                } else {
                    DocScan.fullCorners()
                }
                val res = DocScan.crop(context, rot, corners, 1600, p.filter) ?: return@withContext null
                p.copy(
                    original = rot,
                    corners = corners,
                    result = res,
                    autoDetected = autoOn && corners != DocScan.fullCorners()
                )
            }
            if (updated != null) replacePage(updated)
            busy = false
            stage = ""
        }
    }

    fun deletePage(p: ScanPageItem) {
        val idx = pages.indexOfFirst { it.id == p.id }
        if (idx < 0) return
        val left = pages.filterNot { it.id == p.id }
        pages = left
        selected = when {
            left.isEmpty() -> -1
            idx >= left.size -> left.size - 1
            else -> idx
        }
        ToastCompat.show(context, "اتمسحت الصفحة")
    }

    fun movePage(p: ScanPageItem, forward: Boolean) {
        val idx = pages.indexOfFirst { it.id == p.id }
        if (idx < 0) return
        val to = if (forward) idx - 1 else idx + 1
        if (to !in pages.indices) return
        val list = pages.toMutableList()
        val item = list.removeAt(idx)
        list.add(to, item)
        pages = list
        selected = to
    }

    fun openRecrop(p: ScanPageItem) {
        settings.click()
        editPageId = p.id
        editSource = p.original
        editCorners = p.corners
    }

    fun confirmRecrop() {
        val p = pages.firstOrNull { it.id == editPageId } ?: run {
            editSource = null
            return
        }
        val src = editSource ?: p.original
        val corners = editCorners
        editSource = null
        busy = true
        stage = "بيقصّ الصفحة…"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                DocScan.crop(context, src, corners, 1600, p.filter)
            }
            if (res != null) {
                replacePage(p.copy(corners = corners, result = res, autoDetected = false))
                ToastCompat.show(context, "اتقصّت من جديد")
            } else {
                ToastCompat.show(context, "القصّ فشل — جرّب الأركان تاني")
            }
            busy = false
            stage = ""
        }
    }

    LaunchedEffect(pages, pdfSize) {
        pdf = null
    }

    fun withPdf(action: (File) -> Unit) {
        if (pdfBusy || pages.isEmpty()) return
        val existing = pdf
        if (existing != null && existing.exists()) {
            action(existing)
            return
        }
        pdfBusy = true
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                PdfFromImages.build(context, pages.map { it.result }, pdfSize)
            }
            pdfBusy = false
            if (out == null) {
                ToastCompat.show(context, "تعذّر بناء الـ PDF", true)
            } else {
                pdf = out
                action(out)
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingSave
        pendingSave = null
        if (granted && pending != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    V535.savePdfToDefault(context, pending)
                }
                ToastCompat.show(
                    context,
                    if (res != null) "اتحفظ: $res" else "مقدرتش أحفظ على الهاتف",
                    res == null
                )
            }
        } else if (!granted) {
            ToastCompat.show(context, "لازم إذن التخزين للحفظ على الهاتف", true)
        }
    }

    fun savePdf() {
        withPdf { file ->
            val needsPerm = Build.VERSION.SDK_INT < 29 &&
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            if (needsPerm) {
                pendingSave = file
                permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        V535.savePdfToDefault(context, file)
                    }
                    ToastCompat.show(
                        context,
                        if (res != null) "اتحفظ: $res" else "مقدرتش أحفظ على الهاتف",
                        res == null
                    )
                }
            }
        }
    }

    // ------------------------------------------------ محرّر إعادة القص
    val editing = editSource
    if (editing != null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    settings.click()
                    editSource = null
                }) { Text("إلغاء") }
                Text(
                    "إعادة القص",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    settings.click()
                    confirmRecrop()
                }) { Text("تمام ✓") }
            }
            Text(
                "اسحب الأركان الأربعة على حدود الورقة — النقط الخضرا هي حدود القص.",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
            val bmp = remember(editing.absolutePath) {
                Images.load(editing.absolutePath, 1000)
            }
            if (bmp != null) {
                val ratio = (bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f))
                    .coerceAtLeast(0.2f)
                var dragIndex by remember { mutableIntStateOf(-1) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(10.dp)
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .pointerInput(editing.absolutePath) {
                            detectDragGestures(
                                onDragStart = { p ->
                                    var best = -1
                                    var bestD = Float.MAX_VALUE
                                    for (i in editCorners.indices) {
                                        val x = editCorners[i].x * size.width
                                        val y = editCorners[i].y * size.height
                                        val d = (x - p.x) * (x - p.x) + (y - p.y) * (y - p.y)
                                        if (d < bestD) {
                                            bestD = d
                                            best = i
                                        }
                                    }
                                    dragIndex = if (bestD < 160f * 160f) best else -1
                                },
                                onDragEnd = { dragIndex = -1 },
                                onDragCancel = { dragIndex = -1 },
                                onDrag = { change, delta ->
                                    change.consume()
                                    val i = dragIndex
                                    if (i >= 0 && i < editCorners.size) {
                                        val p = editCorners[i]
                                        val nx = (p.x + delta.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val ny = (p.y + delta.y / size.height.toFloat()).coerceIn(0f, 1f)
                                        editCorners = editCorners.toMutableList().also { it[i] = Offset(nx, ny) }
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawImage(
                            bmp.asImageBitmap(),
                            dstSize = IntSize(
                                size.width.toInt().coerceAtLeast(1),
                                size.height.toInt().coerceAtLeast(1)
                            )
                        )
                        val pts = editCorners.map { Offset(it.x * size.width, it.y * size.height) }
                        for (i in pts.indices) {
                            drawLine(
                                Color(0xFF4FD39A),
                                pts[i],
                                pts[(i + 1) % pts.size],
                                strokeWidth = 4f
                            )
                        }
                        for (p in pts) {
                            drawCircle(Color(0xFF4FD39A), radius = 15f, center = p)
                            drawCircle(Color.White, radius = 7f, center = p)
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = {
                    settings.click()
                    scope.launch {
                        val found = withContext(Dispatchers.IO) { DocScan.detectCorners(editing) }
                        editCorners = found ?: DocScan.fullCorners()
                    }
                }) { Text("↺ رجّع الكشف التلقائي") }
                OutlinedButton(onClick = {
                    settings.click()
                    editCorners = DocScan.fullCorners()
                }) { Text("الصورة كاملة") }
            }
        }
    } else {
    // ------------------------------------------------ الشاشة الرئيسية
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBack) {
                TextButton(onClick = onClose) { Text("‹ رجوع") }
            }
            Text(
                headerTitle,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            if (pages.isNotEmpty()) {
                Text(
                    "${pages.size} صفحة",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "قص وتحسين تلقائي",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = autoOn, onCheckedChange = { on ->
                settings.click()
                autoOn = on
                settings.setScanAuto(on)
            })
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
        ) {
            if (pages.isEmpty()) {
                Text(
                    "صوّر الورقة أو اختار صورة من المعرض:\n" +
                        "1) التطبيق بيلاقي حدود الورقة لوحده (أكبر مستطيل/رباعي) ويقصّها.\n" +
                        "2) بيظبّط الصورة تلقائيًا: توازن أبيض وتباين وتنقية، والورق بيدي أبيض نضيف بحروف سودا.\n" +
                        "3) تقدر تغيّر الفلتر، تعيد القص بسحب الأركان، تدوّر، ترتّب، أو تضيف صفحات.\n" +
                        "4) بعدين اطلع PDF بمقاس «على قد الصورة» أو A4، وشاركه أو احفظه على الهاتف.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        settings.click()
                        startCamera()
                    }) { Text("📷 صوّر") }
                    OutlinedButton(onClick = {
                        settings.click()
                        startGallery()
                    }) { Text("🖼 من المعرض") }
                }
            } else {
                val page = selectedPage()
                if (page != null) {
                    val bmp = remember(page.result.absolutePath) {
                        Images.load(page.result.absolutePath, 1100)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF151515)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "صفحة ${selected + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                "الصورة مش موجودة",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (page.autoDetected) "اتقصّت تلقائيًا — لو محتاج تعدّل اضغط «إعادة قص»"
                        else "صفحة ${selected + 1} من ${pages.size}",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (f in ScanFilter.values().toList()) {
                            FilterChip(
                                selected = page.filter == f,
                                onClick = {
                                    settings.click()
                                    applyFilter(page, f)
                                },
                                label = { Text(f.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(onClick = { openRecrop(page) }) { Text("✂️ إعادة قص") }
                        OutlinedButton(onClick = {
                            settings.click()
                            rotatePage(page)
                        }) { Text("🔄 تدوير") }
                        OutlinedButton(onClick = {
                            settings.click()
                            movePage(page, true)
                        }) { Text("◀ تقديم") }
                        OutlinedButton(onClick = {
                            settings.click()
                            movePage(page, false)
                        }) { Text("تأخير ▶") }
                        OutlinedButton(onClick = {
                            settings.click()
                            deletePage(page)
                        }) { Text("🗑 حذف") }
                    }
                }
            }

            if (pages.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(pages) { i, p ->
                        val thumb = remember(p.result.absolutePath) {
                            Images.load(p.result.absolutePath, 180)
                        }
                        val isSel = i == selected
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable(enabled = !busy) {
                                settings.click()
                                selected = i
                            }
                        ) {
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF151515))
                                    .border(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(8.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = "صفحة ${i + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Text(
                                "${i + 1}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = {
                        settings.click()
                        startCamera()
                    }) { Text("📷 إضافة صفحة") }
                    OutlinedButton(onClick = {
                        settings.click()
                        try {
                            multiGalleryLauncher.launch("image/*")
                        } catch (e: Exception) {
                            ToastCompat.show(context, "مش قادر أفتح المعرض")
                        }
                    }) { Text("🖼 من المعرض") }
                }
                Spacer(Modifier.height(10.dp))
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("مقاس صفحة الـPDF:", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = pdfSize == "image",
                                onClick = {
                                    settings.click()
                                    pdfSize = "image"
                                    settings.setScanPdfSize("image")
                                },
                                label = { Text("على قد الصورة") }
                            )
                            FilterChip(
                                selected = pdfSize == "a4",
                                onClick = {
                                    settings.click()
                                    pdfSize = "a4"
                                    settings.setScanPdfSize("a4")
                                },
                                label = { Text("A4") }
                            )
                        }
                        Text(
                            if (pdfSize == "image") "الصورة بتغطي الصفحة كلها من غير هوامش."
                            else "صفحة A4 والصورة بتكبر لأقصى حد جوه الصفحة.",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Button(
                            enabled = !pdfBusy,
                            onClick = {
                                settings.click()
                                withPdf { file ->
                                    ToastCompat.show(
                                        context,
                                        "الـPDF جاهز: ${pages.size} صفحة — ${file.name}"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (pdfBusy) "بيجهّز الـPDF…"
                                else if (pdf != null) "الـPDF جاهز ✓ (${pages.size} صفحة)"
                                else "📄 إنشاء PDF"
                            )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(onClick = {
                                settings.click()
                                withPdf { file ->
                                    Exporter.shareFile(context, file, Exporter.PDF_MIME, "مشاركة PDF")
                                }
                            }) { Text("مشاركة") }
                            OutlinedButton(onClick = {
                                settings.click()
                                withPdf { file ->
                                    Exporter.shareWhatsAppFile(context, file, Exporter.PDF_MIME)
                                }
                            }) { Text("مشاركة إلى واتساب") }
                            OutlinedButton(onClick = {
                                settings.click()
                                savePdf()
                            }) { Text("💾 إنشاء وحفظ") }
                            OutlinedButton(onClick = {
                                settings.click()
                                withPdf { file ->
                                    Exporter.openFile(context, file, Exporter.PDF_MIME)
                                }
                            }) { Text("فتح") }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(onClick = {
                                settings.click()
                                onInsert(pages.map { it.result })
                                onClose()
                            }) { Text(insertLabel) }
                            OutlinedButton(onClick = {
                                if (!ocrBusy) {
                                    settings.click()
                                    ocrBusy = true
                                    scope.launch {
                                        val sb = StringBuilder()
                                        for (p in pages) {
                                            val r = withContext(Dispatchers.IO) {
                                                Ocr.recognize(
                                                    context,
                                                    p.result.absolutePath,
                                                    Ocr.langsOf(settings.ocrLang),
                                                    settings.ocrQuality
                                                )
                                            }
                                            if (r.ok) sb.append(r.text).append("\n\n")
                                        }
                                        ocrBusy = false
                                        if (sb.isBlank()) {
                                            ToastCompat.show(context, "مفيش نص واضح في الصفحات", true)
                                        } else {
                                            onText(sb.toString().trim())
                                            onClose()
                                        }
                                    }
                                }
                            }) { Text(if (ocrBusy) "بيقرا…" else "🔤 نص الصفحات") }
                            OutlinedButton(onClick = {
                                settings.click()
                                pages = emptyList()
                                selected = -1
                            }) { Text("مسح الصفحات") }
                        }
                    }
                }
            }

            if (busy) {
                Spacer(Modifier.height(8.dp))
                Text(stage, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "كل حاجة بتشتغل على جهازك من غير إنترنت. الصفحات بتتحفظ في files/images والـPDF في cache/exports.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(30.dp))
        }
    }
    }
}

/** الماسح كأداة مستقلة (من تبويب الأدوات أو من الفقاعة) — بيحفظ الصفحات في ملاحظة جديدة. */
@Composable
fun ScannerTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    DocScanScreen(
        onClose = {},
        showBack = false,
        insertLabel = "حفظ في ملاحظة جديدة",
        headerTitle = "ماسح المستندات",
        onInsert = { files ->
            if (files.isNotEmpty()) {
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        Documents.save(
                            context,
                            Doc(
                                title = "مسح " + Tools.stamp(System.currentTimeMillis()),
                                blocks = files.map {
                                    Block(
                                        type = BlockType.IMAGE,
                                        imagePath = it.absolutePath,
                                        imageName = it.name
                                    )
                                }
                            )
                        )
                    }
                    for (b in saved.blocks) {
                        if (b.type == BlockType.IMAGE) {
                            runCatching { AutoOcr.start(context, saved.id, b.id, b.imagePath) }
                        }
                    }
                    ToastCompat.show(context, "اتحفظت ملاحظة فيها ${files.size} صفحة")
                }
            }
        },
        onText = { text ->
            if (text.isNotBlank()) {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val lines = text.split('\n')
                        Documents.save(
                            context,
                            Doc(
                                title = "مسح " + Tools.stamp(System.currentTimeMillis()),
                                blocks = lines.map { Block(spans = listOf(Span(it))) }
                            )
                        )
                    }
                    ToastCompat.show(context, "اتحفظ النص في ملاحظة")
                }
            }
        }
    )
}
