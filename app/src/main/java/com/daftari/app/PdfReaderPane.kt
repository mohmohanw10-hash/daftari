@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)
package com.daftari.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** ألوان التظليل: أصفر، أخضر، أزرق، وردي. */
private val pdfMarkColors = listOf(
    0xFFFFF176.toInt(),
    0xFFA5D6A7.toInt(),
    0xFF90CAF9.toInt(),
    0xFFF48FB1.toInt()
)

/** اسم اللون بالعربي — بيتعرض في قايمة التظليل وفي الدليل. */
private val pdfMarkColorNames = listOf("أصفر", "أخضر", "أزرق", "وردي")

private fun markColor(index: Int): Color {
    val v = pdfMarkColors.getOrElse(index) { pdfMarkColors[0] }
    return Color(v)
}

/** بيرجّع ترتيب الكلمة اللي تحت النقطة (أو أقرب كلمة لو مفيش تطابق). */
private fun wordAt(words: List<PdfWord>, fx: Float, fy: Float): Int {
    if (words.isEmpty()) return -1
    for (i in words.indices) {
        val w = words[i]
        if (fx >= w.x - 0.006f && fx <= w.x + w.w + 0.006f &&
            fy >= w.y - 0.006f && fy <= w.y + w.h + 0.010f
        ) return i
    }
    var best = -1
    var bestD = 0.004f
    for (i in words.indices) {
        val w = words[i]
        val dx = max(0f, max(w.x - fx, fx - (w.x + w.w)))
        val dy = max(0f, max(w.y - fy, fy - (w.y + w.h)))
        val d = dx * dx + dy * dy
        if (d < bestD) {
            bestD = d
            best = i
        }
    }
    return best
}

/** نص التحديد: كل كلمة لوحدها، وسطر جديد لما السطر يتغير. */
private fun selectionText(words: List<PdfWord>, a: Int, b: Int): String {
    val from = min(a, b)
    val to = max(a, b)
    if (from < 0 || to < 0 || from >= words.size) return ""
    val sb = StringBuilder()
    var lastY = -1f
    for (i in from..min(to, words.size - 1)) {
        val w = words[i]
        if (sb.isNotEmpty()) {
            if (abs(w.y - lastY) > w.h * 0.6f) sb.append('\n') else sb.append(' ')
        }
        sb.append(w.text)
        lastY = w.y
    }
    return sb.toString()
}

private fun selectionRects(words: List<PdfWord>, a: Int, b: Int): List<FloatArray> {
    val from = min(a, b)
    val to = max(a, b)
    if (from < 0 || to < 0) return emptyList()
    val out = ArrayList<FloatArray>()
    for (i in from..min(to, words.size - 1)) {
        val w = words[i]
        out.add(floatArrayOf(w.x, w.y, w.w, w.h))
    }
    return out
}

private fun queryDisplayName(ctx: Context, uri: Uri): String? {
    return try {
        val cursor = ctx.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && it.moveToFirst()) it.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }
}

/** ٥٫٢٨: محرك رسم واحد للمستند مع قفل — بدل فتح PdfRenderer لكل صفحة. */
private class PdfV528Engine(val file: File) {
    private val session = PdfSession(file)
    private val lock = Any()
    private val contentRects = HashMap<Int, FloatArray>()

    fun isValid(): Boolean = session.isValid()

    fun ratio(index: Int): Float {
        val size = synchronized(lock) { session.pageSize(index) }
        return if (size.first > 0 && size.second > 0) size.first.toFloat() / size.second.toFloat() else 0.707f
    }

    fun render(index: Int, targetWidth: Int): Bitmap? = synchronized(lock) {
        session.render(index, targetWidth)
    }

    /** 5.29: مستطيل المحتوى بعد قص الهوامش كنِسب من الصفحة: [يسار، فوق، عرض، طول]. */
    fun contentRect(index: Int): FloatArray = synchronized(lock) {
        contentRects[index] ?: run {
            val small = try {
                session.render(index, 480)
            } catch (t: Throwable) {
                null
            }
            val r = if (small != null) detectContentRect(small) else floatArrayOf(0f, 0f, 1f, 1f)
            contentRects[index] = r
            r
        }
    }

    /** 5.29: رسم الصفحة مقصوصة على المحتوى (ملء الشاشة — قص الهوامش). */
    fun renderCropped(index: Int, targetWidth: Int): Bitmap? = synchronized(lock) {
        val src = session.render(index, targetWidth) ?: return null
        val rect = contentRects[index] ?: detectContentRect(src).also { contentRects[index] = it }
        if (rect[0] <= 0.004f && rect[1] <= 0.004f && rect[2] >= 0.996f && rect[3] >= 0.996f) return src
        return try {
            val l = (rect[0] * src.width).toInt().coerceIn(0, src.width - 1)
            val t = (rect[1] * src.height).toInt().coerceIn(0, src.height - 1)
            val r = ((rect[0] + rect[2]) * src.width).toInt().coerceIn(l + 1, src.width)
            val b = ((rect[1] + rect[3]) * src.height).toInt().coerceIn(t + 1, src.height)
            Bitmap.createBitmap(src, l, t, r - l, b - t)
        } catch (t: Throwable) {
            src
        }
    }

    fun close() {
        synchronized(lock) {
            try {
                session.close()
            } catch (t: Throwable) {
            }
        }
    }
}

/**
 * 5.30: كشف حدود المحتوى في صورة صفحة PDF — بنقدّر لون الخلفية من حواف الصفحة
 * (أبيض أو أي لون موحّد)، ونتجاهل الفراغ القريب من الخلفية والضجيج، وبعدين
 * نطلّع أصغر مستطيل بيغطي المحتوى + هامش أمان ٢٪.
 */
private fun detectContentRect(bmp: Bitmap): FloatArray {
    val full = floatArrayOf(0f, 0f, 1f, 1f)
    val w = bmp.width
    val h = bmp.height
    if (w < 24 || h < 24) return full
    var rs = 0L
    var gs = 0L
    var bs = 0L
    var en = 0L
    fun edge(x: Int, y: Int) {
        val p = bmp.getPixel(x, y)
        rs += (p shr 16) and 0xFF
        gs += (p shr 8) and 0xFF
        bs += p and 0xFF
        en++
    }
    for (x in 0 until w) {
        edge(x, 0)
        edge(x, h - 1)
    }
    for (y in 1 until h - 1) {
        edge(0, y)
        edge(w - 1, y)
    }
    val edgeN = en.coerceAtLeast(1)
    val bgR = (rs / edgeN).toInt()
    val bgG = (gs / edgeN).toInt()
    val bgB = (bs / edgeN).toInt()
    val bgLum = (bgR * 299 + bgG * 587 + bgB * 114) / 1000
    val nearWhite = bgR > 230 && bgG > 230 && bgB > 230
    val step = max(1, max(w, h) / 320)
    val cols = (w + step - 1) / step
    val rows = (h + step - 1) / step
    val rowCounts = IntArray(rows)
    val colCounts = IntArray(cols)
    val diffMin = if (nearWhite) 36 else 54
    for (ry in 0 until rows) {
        val y = min(h - 1, ry * step + step / 2)
        for (cx in 0 until cols) {
            val x = min(w - 1, cx * step + step / 2)
            val p = bmp.getPixel(x, y)
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val lum = (r * 299 + g * 587 + b * 114) / 1000
            val d = abs(lum - bgLum) + (abs(r - bgR) + abs(g - bgG) + abs(b - bgB)) / 2
            if (d > diffMin) {
                rowCounts[ry]++
                colCounts[cx]++
            }
        }
    }
    val rowMin = max(2, (cols * 0.008f).toInt())
    val colMin = max(2, (rows * 0.008f).toInt())
    var top = -1
    var bottom = -1
    var left = -1
    var right = -1
    for (i in 0 until rows) {
        if (rowCounts[i] >= rowMin) {
            if (top < 0) top = i
            bottom = i
        }
    }
    for (i in 0 until cols) {
        if (colCounts[i] >= colMin) {
            if (left < 0) left = i
            right = i
        }
    }
    if (top < 0 || left < 0 || right < left || bottom < top) return full
    val lpx = (left * step - step / 2).coerceAtLeast(0)
    val tpx = (top * step - step / 2).coerceAtLeast(0)
    val rpx = ((right + 1) * step + step / 2).coerceAtMost(w)
    val bpx = ((bottom + 1) * step + step / 2).coerceAtMost(h)
    val padX = max(2, ((rpx - lpx) * 0.02f).toInt())
    val padY = max(2, ((bpx - tpx) * 0.02f).toInt())
    val l2 = (lpx - padX).coerceAtLeast(0)
    val t2 = (tpx - padY).coerceAtLeast(0)
    val r2 = (rpx + padX).coerceAtMost(w)
    val b2 = (bpx + padY).coerceAtMost(h)
    val cw = (r2 - l2).toFloat() / w
    val ch = (b2 - t2).toFloat() / h
    if (cw < 0.02f || ch < 0.02f) return full
    if (cw > 0.995f && ch > 0.995f) return full
    return floatArrayOf(l2.toFloat() / w, t2.toFloat() / h, cw, ch)
}

/** ٥٫٢٨: كاش صور الصفحات (آخر ١٤ صورة) عشان التنقل والـprefetch يبقى سريع. */
private class PdfBitmapCache(private val maxEntries: Int = 14) {
    private val map = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun get(key: String): Bitmap? = map[key]

    @Synchronized
    fun put(key: String, bmp: Bitmap) {
        map[key] = bmp
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/** ٥٫٢٨: آخر صفحة لكل ملف وإشارات المستخدم. */
private object PdfV528Store {
    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_pdf_v528", Context.MODE_PRIVATE)

    fun lastPage(ctx: Context, key: String): Int = sp(ctx).getInt("last_" + key, -1)

    fun setLastPage(ctx: Context, key: String, page: Int) {
        sp(ctx).edit().putInt("last_" + key, page).apply()
    }

    /** 5.29: آخر ملف PDF اتفتح — عشان «قارئ PDF» من شريط الأدوات يفتحه على طول. */
    fun lastFile(ctx: Context): String? = sp(ctx).getString("last_file", null)

    fun setLastFile(ctx: Context, path: String) {
        sp(ctx).edit().putString("last_file", path).apply()
    }

    fun bookmarks(ctx: Context, key: String): List<Int> {
        val raw = sp(ctx).getString("bm_" + key, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.distinct().sorted()
    }

    fun setBookmarks(ctx: Context, key: String, list: List<Int>) {
        sp(ctx).edit().putString("bm_" + key, list.distinct().sorted().joinToString(",")).apply()
    }
}

private data class PdfSearchHit(val page: Int, val start: Int, val end: Int, val snippet: String)

private fun searchPdf(pageTexts: List<List<PdfWord>>, queryRaw: String): List<PdfSearchHit> {
    val q = queryRaw.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    val out = ArrayList<PdfSearchHit>()
    for ((pi, words) in pageTexts.withIndex()) {
        if (words.isEmpty()) continue
        val sb = StringBuilder()
        val starts = IntArray(words.size)
        val ends = IntArray(words.size)
        for (wi in words.indices) {
            val w = words[wi]
            if (sb.isNotEmpty()) sb.append(' ')
            starts[wi] = sb.length
            sb.append(w.text)
            ends[wi] = sb.length
        }
        val text = sb.toString().lowercase()
        var from = 0
        while (out.size < 120) {
            val at = text.indexOf(q, from)
            if (at < 0) break
            val to = at + q.length
            var sIdx = -1
            var eIdx = -1
            for (wi in words.indices) {
                if (sIdx < 0 && ends[wi] > at && starts[wi] <= at) sIdx = wi
                if (starts[wi] < to && ends[wi] >= to) {
                    eIdx = wi
                    break
                }
            }
            if (sIdx < 0) {
                for (wi in words.indices) {
                    if (ends[wi] > at) {
                        sIdx = wi
                        break
                    }
                }
            }
            if (eIdx < 0) eIdx = sIdx
            if (sIdx >= 0) {
                val snStart = max(0, at - 25)
                val snEnd = min(text.length, to + 35)
                val snippet = (if (snStart > 0) "…" else "") + text.substring(snStart, snEnd) +
                    (if (snEnd < text.length) "…" else "")
                out.add(PdfSearchHit(pi, sIdx, eIdx, snippet))
            }
            from = to.coerceAtLeast(at + 1)
        }
        if (out.size >= 120) break
    }
    return out
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Activity.setSystemBarsHidden(hidden: Boolean) {
    try {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    } catch (t: Throwable) {
    }
}

private fun pageBgForTheme(theme: String): Color = when (theme) {
    "night" -> Color(0xFF070707)
    "sepia" -> Color(0xFF16130E)
    else -> Color(0xFF101010)
}

/**
 * ٥٫٢٨: قارئ PDF بواجهة جديدة — صفحة كبيرة في وسط الشاشة (٨٠–٨٥٪)، شريط علوي رفيع،
 * قايمة ☰ فيها كل الأدوات، وملء شاشة كامل بزر. أوضاع عرض: صفحة-صفحة، أفقي، عمودي متصل،
 * أفقي متصل — مع pinch ودبل تابل، prefetch وكاش، فهرس، إشارات، «كمّل من حيث وقفت»،
 * ثيمات (نهاري/ليلي/سيبيا)، بحث، وتحديد النص بنفس الترجمة والقراءة بصوت والتظليل.
 */
@Composable
fun PdfReaderPane(
    initialUri: String? = null,
    startInTools: Boolean = false,
    onOpenSearch: (String) -> Unit = {},
    onClose: () -> Unit = {}
) {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val activity = remember(context) { context.findActivity() }

    var file by remember { mutableStateOf<File?>(null) }
    var engine by remember { mutableStateOf<PdfV528Engine?>(null) }
    val cache = remember { PdfBitmapCache(14) }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageRatios by remember { mutableStateOf<List<Float>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pageTexts by remember { mutableStateOf<List<List<PdfWord>>>(emptyList()) }
    var textLayerNote by remember { mutableStateOf("") }
    var marks by remember { mutableStateOf<List<PdfMark>>(emptyList()) }
    var outlineItems by remember { mutableStateOf<List<PdfOutlineEntry>>(emptyList()) }
    var bookmarks by remember { mutableStateOf<List<Int>>(emptyList()) }
    var viewMode by remember { mutableStateOf(settings.pdfViewMode) }
    var fit by remember { mutableStateOf(settings.pdfFit) }
    var theme by remember { mutableStateOf(settings.pdfTheme) }
    var fullscreen by remember { mutableStateOf(settings.pdfFullDefault) }
    var keepOn by remember { mutableStateOf(settings.pdfKeepOn) }
    var zoom by remember { mutableStateOf(1f) }
    var renderZoom by remember { mutableStateOf(1f) }
    var selectMode by remember { mutableStateOf(false) }
    var selPage by remember { mutableIntStateOf(-1) }
    var selStart by remember { mutableIntStateOf(-1) }
    var selEnd by remember { mutableIntStateOf(-1) }
    var trOpen by remember { mutableStateOf(false) }
    var trFor by remember { mutableStateOf("") }
    var trFrom by remember { mutableStateOf(Tr27.AR) }
    var readAloudText by remember { mutableStateOf<String?>(null) }
    var toolsMode by remember { mutableStateOf(startInTools) }
    var sheet by remember { mutableStateOf("") }
    var goToOpen by remember { mutableStateOf(false) }
    var goToText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var showMarks by remember { mutableStateOf(false) }

    val vState = rememberLazyListState()
    val hState = rememberLazyListState()
    val cropRects = remember { mutableStateMapOf<Int, FloatArray>() }

    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    DisposableEffect(fullscreen) {
        activity?.setSystemBarsHidden(fullscreen)
        onDispose {
            if (fullscreen) activity?.setSystemBarsHidden(false)
        }
    }

    LaunchedEffect(zoom) {
        delay(180)
        renderZoom = zoom
    }

    fun clearSelection() {
        selPage = -1
        selStart = -1
        selEnd = -1
        trOpen = false
    }

    fun loadDocument(f: File) {
        scope.launch {
            busy = true
            message = ""
            try {
                PdfEngine.init(context)
            } catch (t: Throwable) {
            }
            val count = withContext(Dispatchers.IO) { PdfEngine.pageCount(f) }
            if (count <= 0) {
                busy = false
                message = "الملف مش PDF سليم — جرّب ملف تاني"
                return@launch
            }
            try {
                engine?.close()
            } catch (t: Throwable) {
            }
            cache.clear()
            cropRects.clear()
            val eng = withContext(Dispatchers.IO) { PdfV528Engine(f) }
            if (!eng.isValid()) {
                busy = false
                message = "مقدرتش أفتح الملف ده"
                return@launch
            }
            val ratios = withContext(Dispatchers.IO) {
                val list = ArrayList<Float>(count)
                for (i in 0 until count) list.add(eng.ratio(i))
                list
            }
            val key = PdfMarks.docKey(f)
            val loadedMarks = withContext(Dispatchers.IO) {
                PdfMarks.load(context, key)
            }
            val layer = try {
                withContext(Dispatchers.IO) { PdfEngine.textLayer(f) }
            } catch (t: Throwable) {
                emptyList<List<PdfWord>>()
            }
            val outline = try {
                withContext(Dispatchers.IO) { PdfEngine.outline(f) }
            } catch (t: Throwable) {
                emptyList<PdfOutlineEntry>()
            }
            val saved = PdfV528Store.lastPage(context, key)
            val startPage = if (settings.pdfResume && saved in 0 until count) saved else 0
            engine = eng
            pageRatios = ratios
            file = f
            try {
                PdfV528Store.setLastFile(context, f.absolutePath)
            } catch (t: Throwable) {
            }
            pageCount = count
            marks = loadedMarks
            pageTexts = layer
            textLayerNote = if (layer.any { it.isNotEmpty() }) "" else {
                "الملف ده مش فيه طبقة نص (غالباً صورة ممسوحة) — التحديد والتظليل والبحث للنص مش هيشتغلوا عليه."
            }
            outlineItems = outline
            bookmarks = PdfV528Store.bookmarks(context, key)
            clearSelection()
            if (fit == "crop") {
                val firstRect = withContext(Dispatchers.IO) {
                    try {
                        eng.contentRect(startPage)
                    } catch (t: Throwable) {
                        null
                    }
                }
                if (firstRect != null) cropRects[startPage] = firstRect
            }
            pageIndex = startPage
            zoom = 1f
            renderZoom = 1f
            busy = false
        }
    }

    LaunchedEffect(file, viewMode) {
        if (file == null) return@LaunchedEffect
        val st = if (viewMode == "vcont") vState else hState
        runCatching { st.scrollToItem(pageIndex) }
        snapshotFlow { st.firstVisibleItemIndex }.collect { idx ->
            if (idx in 0 until pageCount && idx != pageIndex) {
                pageIndex = idx
                clearSelection()
            }
        }
    }

    LaunchedEffect(pageIndex, file) {
        val f = file ?: return@LaunchedEffect
        PdfV528Store.setLastPage(context, PdfMarks.docKey(f), pageIndex)
    }

    // 5.29: في وضع «قص الهوامش» بنجهّز حدود المحتوى للصفحة الحالية واللي جنبها.
    LaunchedEffect(fit, pageIndex, engine, pageCount) {
        if (fit != "crop") return@LaunchedEffect
        val eng = engine ?: return@LaunchedEffect
        for (p in listOf(pageIndex, pageIndex + 1, pageIndex - 1)) {
            if (p in 0 until pageCount && cropRects[p] == null) {
                val r: FloatArray? = withContext(Dispatchers.IO) {
                    try {
                        eng.contentRect(p)
                    } catch (t: Throwable) {
                        null
                    }
                }
                if (r != null) cropRects[p] = r
            }
        }
    }

    val startUri = remember { initialUri ?: PdfBridge.take() }

    LaunchedEffect(startUri) {
        val pending = startUri
        if (pending != null) {
            busy = true
            val f = withContext(Dispatchers.IO) {
                try {
                    val uri = Uri.parse(pending)
                    PdfEngine.import(context, uri, queryDisplayName(context, uri))
                } catch (e: Exception) {
                    null
                }
            }
            busy = false
            if (f != null) loadDocument(f) else message = "مقدرتش أفتح الملف ده"
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        settings.click()
        scope.launch {
            busy = true
            val f = withContext(Dispatchers.IO) {
                PdfEngine.import(context, uri, queryDisplayName(context, uri))
            }
            busy = false
            if (f != null) loadDocument(f) else message = "مقدرتش أقرا الملف"
        }
    }

    var pickerOnStart by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (startUri == null && PdfBridge.takeWantLast()) {
            val saved = PdfV528Store.lastFile(context)
            val last = if (saved != null) File(saved) else null
            if (last != null && last.exists() && last.isFile && last.length() > 0) {
                loadDocument(last)
            } else {
                pickerOnStart = true
            }
        }
    }
    LaunchedEffect(pickerOnStart) {
        if (pickerOnStart) {
            pickerOnStart = false
            settings.click()
            picker.launch("application/pdf")
        }
    }

    val mergePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val first = file ?: return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val merged = withContext(Dispatchers.IO) {
                val second = PdfEngine.import(context, uri, queryDisplayName(context, uri))
                if (second == null) null else PdfFiles.merge(context, first, second)
            }
            busy = false
            if (merged != null) {
                message = "اتدمج الملفين — النسخة الجديدة جوه ملفات التطبيق"
                loadDocument(merged)
            } else {
                message = "الدمج مقدرش يكمل"
            }
        }
    }

    fun shareFile(f: File) {
        try {
            Exporter.shareFile(context, f, "application/pdf", "مشاركة PDF")
        } catch (e: Exception) {
            message = "مش قادر أشارك الملف"
        }
    }

    fun openExternal(f: File) {
        try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "افتح في تطبيق تاني"))
        } catch (e: Exception) {
            message = "مش قادر أفتح الملف برّه"
        }
    }

    fun goTo(p: Int) {
        if (pageCount <= 0) return
        val target = p.coerceIn(0, pageCount - 1)
        pageIndex = target
        clearSelection()
        scope.launch {
            val st = if (viewMode == "vcont") vState else hState
            runCatching { st.scrollToItem(target) }
        }
    }

    val currentWords = pageTexts.getOrElse(selPage) { emptyList() }
    val selectedText = if (selPage >= 0 && selStart >= 0 && selEnd >= 0) {
        selectionText(currentWords, selStart, selEnd)
    } else ""

    fun copySelection() {
        if (selectedText.isBlank()) return
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("نص PDF", selectedText))
            ToastCompat.show(context, "اتنسخ النص")
        } catch (e: Exception) {
            message = "مش قادر أنسخ"
        }
    }

    fun shareSelection() {
        if (selectedText.isBlank()) return
        try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, selectedText)
            }
            context.startActivity(Intent.createChooser(intent, "مشاركة النص"))
        } catch (e: Exception) {
            message = "مش قادر أشارك النص"
        }
    }

    fun translateSelection() {
        if (selectedText.isBlank()) return
        val processed = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, selectedText)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        }
        try {
            context.startActivity(Intent.createChooser(processed, "ترجمة"))
        } catch (e: Exception) {
            try {
                val url = "https://translate.google.com/?text=" + Uri.encode(selectedText)
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e2: Exception) {
                message = "مفيش تطبيق ترجمة على الجهاز"
            }
        }
    }

    fun startTranslate(text: String) {
        if (text.isBlank()) return
        trFor = text
        trFrom = Tr27.resolveFrom(text, settings)
        trOpen = true
    }

    fun addMark(colorIndex: Int) {
        if (selPage < 0 || selStart < 0 || selEnd < 0) return
        val a = min(selStart, selEnd)
        val b = max(selStart, selEnd)
        val words = pageTexts.getOrElse(selPage) { emptyList() }
        val mark = PdfMark(
            id = "m" + System.currentTimeMillis(),
            page = selPage,
            color = colorIndex,
            text = selectionText(words, a, b),
            rects = selectionRects(words, a, b)
        )
        marks = marks + mark
        file?.let { PdfMarks.save(context, PdfMarks.docKey(it), marks) }
        clearSelection()
        ToastCompat.show(context, "التظليل اتسجل — تلاقيه في ☰ ← التظليل")
    }

    fun toggleBookmark() {
        val f = file ?: return
        val key = PdfMarks.docKey(f)
        val p = pageIndex
        val next = if (bookmarks.contains(p)) bookmarks.filter { it != p } else bookmarks + p
        bookmarks = next.sorted()
        PdfV528Store.setBookmarks(context, key, bookmarks)
        ToastCompat.show(context, if (next.contains(p)) "اتضافت إشارة لصفحة ${p + 1}" else "اتشالت الإشارة")
    }

    // ------------------------------------------------------------ القشرة العلوية
    if (file == null) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BarIcon("◀", onClose)
            Text("قارئ PDF", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                settings.click()
                picker.launch("application/pdf")
            }) { Text("＋ ملف") }
        }
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("قارئ PDF", style = MaterialTheme.typography.titleMedium)
                Text(
                    "افتح أي ملف PDF واقراه جوه دفتري: صفحة كبيرة في وسط الشاشة، شريط علوي رفيع، " +
                        "وقايمة ☰ فيها كل الأدوات — أوضاع عرض مختلفة، ملء شاشة، تكبير بإصبعين، " +
                        "فهرس وإشارات وبحث، وتحديد النص وترجمته وقراءته بصوت.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = {
                    settings.click()
                    picker.launch("application/pdf")
                }) { Text("＋ اختار ملف PDF") }
                if (message.isNotBlank()) {
                    Text(message, style = MaterialTheme.typography.labelMedium)
                }
                if (busy) {
                    Text("بيحمّل…", style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "جرّب كمان: دوس على ملف PDF في واتساب أو مدير الملفات واختار «فتح بـ دفتري»، " +
                        "أو «مشاركة» واختار دفتري — الملف هيفتح هنا هو كمان.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    } else {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (!fullscreen) {
                // ------------------------------------------------ الشريط العلوي الرفيع
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BarIcon("◀", onClose)
                    Column(Modifier.weight(1f)) {
                        Text(
                            file?.name ?: "قارئ PDF",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "صفحة ${pageIndex + 1} من $pageCount",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.clickable {
                                settings.click()
                                goToText = (pageIndex + 1).toString()
                                goToOpen = true
                            }
                        )
                    }
                    if (zoom > 1.02f) {
                        Text(
                            "×" + String.format("%.1f", zoom),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    if (textLayerNote.isNotBlank()) {
                        Text(
                            "ⓘ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { ToastCompat.show(context, textLayerNote, true) }
                                .padding(horizontal = 5.dp, vertical = 4.dp)
                        )
                    }
                    BarIcon("⛶") {
                        settings.click()
                        fullscreen = true
                    }
                    BarIcon("☰") {
                        settings.click()
                        sheet = "menu"
                    }
                }
            }

            if (message.isNotBlank() && !fullscreen) {
                Text(
                    message,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 1.dp)
                )
            }

            if (selectedText.isNotBlank() && !fullscreen) {
                // -------------------------------------------- شريط أفعال التحديد
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(5.dp)) {
                        Text(
                            "«" + selectedText.take(80) + (if (selectedText.length > 80) "…" else "") + "»",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { copySelection() }) { Text("نسخ") }
                            TextButton(onClick = { shareSelection() }) { Text("مشاركة") }
                            if (settings.translateEnabled) {
                                TextButton(onClick = {
                                    settings.click()
                                    startTranslate(selectedText)
                                }) { Text("🌐 ترجم") }
                            } else {
                                TextButton(onClick = { translateSelection() }) { Text("ترجمة") }
                            }
                            TextButton(onClick = {
                                settings.click()
                                readAloudText = selectedText
                            }) { Text("🔊 اقرأ") }
                            TextButton(onClick = {
                                val t = selectedText.trim()
                                if (t.isNotBlank()) onOpenSearch(t)
                            }) { Text("بحث في الملاحظات") }
                            for (i in pdfMarkColors.indices) {
                                Box(
                                    Modifier
                                        .size(26.dp)
                                        .padding(3.dp)
                                        .background(markColor(i), RoundedCornerShape(6.dp))
                                        .clickable {
                                            settings.click()
                                            addMark(i)
                                        }
                                )
                            }
                            TextButton(onClick = {
                                clearSelection()
                            }) { Text("إلغاء") }
                        }
                        if (trOpen && trFor == selectedText && selectedText.isNotBlank()) {
                            Tr27Panel(
                                sourceText = trFor,
                                initialFrom = trFrom,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            if (toolsMode) {
                Box(Modifier.fillMaxSize().weight(1f)) {
                    PdfToolsView(
                        context = context,
                        file = file,
                        pageIndex = pageIndex,
                        pageCount = pageCount,
                        onMerge = { mergePicker.launch("application/pdf") },
                        onOpenFile = { f -> loadDocument(f) },
                        onShare = { f -> shareFile(f) },
                        onMessage = { m -> message = m },
                        onBusy = { b -> busy = b }
                    )
                    if (fullscreen) {
                        FloatingExitZoom(zoom, onExit = { fullscreen = false }, modifier = Modifier.align(Alignment.TopEnd))
                    }
                }
            } else {
                // ------------------------------------------------ منطقة الصفحة
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    val vpW = maxWidth
                    val vpH = maxHeight
                    val eng = engine
                    if (eng == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (busy) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                            else Text("مفيش صفحة معروضة", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        val bg = pageBgForTheme(theme)
                        LaunchedEffect(pageIndex, renderZoom, fit, vpW.value, vpH.value) {
                            val cropMode = fit == "crop"
                            val targetFor: (Int) -> Int = { p ->
                                val r = pageRatios.getOrElse(p) { 0.707f }
                                val base = when (fit) {
                                    "page" -> min(vpW.value, vpH.value * r)
                                    "crop" -> max(vpW.value, vpH.value * r)
                                    else -> vpW.value
                                }
                                with(density) { (base * renderZoom).dp.toPx() }.toInt().coerceIn(320, 3200)
                            }
                            withContext(Dispatchers.IO) {
                                for (p in listOf(pageIndex + 1, pageIndex - 1, pageIndex + 2)) {
                                    if (p in 0 until pageCount) {
                                        val w = targetFor(p)
                                        val key = "$p@$w" + (if (cropMode) "@crop" else "")
                                        if (cache.get(key) == null) {
                                            val b = if (cropMode) eng.renderCropped(p, w) else eng.render(p, w)
                                            if (b != null) cache.put(key, b)
                                        }
                                        if (cropMode && cropRects[p] == null) {
                                            cropRects[p] = eng.contentRect(p)
                                        }
                                    }
                                }
                            }
                        }
                        if (viewMode == "vcont") {
                            LazyColumn(
                                state = vState,
                                modifier = Modifier.fillMaxSize().background(bg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                items(pageCount) { p ->
                                    PdfPageSlot(
                                        page = p,
                                        ratio = pageRatios.getOrElse(p) { 0.707f },
                                        mode = "vcont",
                                        vpW = vpW,
                                        vpH = vpH,
                                        fit = fit,
                                        crop = cropRects[p],
                                        zoom = zoom,
                                        renderZoom = renderZoom,
                                        engine = eng,
                                        cache = cache,
                                        theme = theme,
                                        marks = marks,
                                        words = pageTexts.getOrElse(p) { emptyList() },
                                        selectMode = selectMode && p == pageIndex,
                                        isCurrent = p == pageIndex,
                                        selStart = if (p == selPage) selStart else -1,
                                        selEnd = if (p == selPage) selEnd else -1,
                                        onSelection = { a, b ->
                                            selPage = p
                                            selStart = a
                                            selEnd = b
                                            trOpen = false
                                        },
                                        onDoubleTap = { zoom = if (zoom > 1.05f) 1f else 2f },
                                        onPinch = { z -> zoom = (zoom * z).coerceIn(1f, 5f) }
                                    )
                                }
                            }
                        } else if (viewMode == "hcont") {
                            LazyRow(
                                state = hState,
                                modifier = Modifier.fillMaxSize().background(bg),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(pageCount) { p ->
                                    Box(Modifier.padding(horizontal = 0.dp)) {
                                        PdfPageSlot(
                                            page = p,
                                            ratio = pageRatios.getOrElse(p) { 0.707f },
                                            mode = "hcont",
                                            vpW = vpW,
                                            vpH = vpH,
                                            fit = fit,
                                            crop = cropRects[p],
                                            zoom = zoom,
                                            renderZoom = renderZoom,
                                            engine = eng,
                                            cache = cache,
                                            theme = theme,
                                            marks = marks,
                                            words = pageTexts.getOrElse(p) { emptyList() },
                                            selectMode = selectMode && p == pageIndex,
                                            isCurrent = p == pageIndex,
                                            selStart = if (p == selPage) selStart else -1,
                                            selEnd = if (p == selPage) selEnd else -1,
                                            onSelection = { a, b ->
                                                selPage = p
                                                selStart = a
                                                selEnd = b
                                                trOpen = false
                                            },
                                            onDoubleTap = { zoom = if (zoom > 1.05f) 1f else 2f },
                                            onPinch = { z -> zoom = (zoom * z).coerceIn(1f, 5f) }
                                        )
                                    }
                                }
                            }
                        } else {
                            val pad = 0.dp
                            val innerW = vpW
                            LazyRow(
                                state = hState,
                                modifier = Modifier.fillMaxSize().background(bg),
                                verticalAlignment = Alignment.Top
                            ) {
                                items(pageCount) { p ->
                                    Box(Modifier.padding(horizontal = pad)) {
                                        PdfPageSlot(
                                            page = p,
                                            ratio = pageRatios.getOrElse(p) { 0.707f },
                                            mode = "paged",
                                            vpW = innerW,
                                            vpH = vpH,
                                            fit = fit,
                                            crop = cropRects[p],
                                            zoom = zoom,
                                            renderZoom = renderZoom,
                                            engine = eng,
                                            cache = cache,
                                            theme = theme,
                                            marks = marks,
                                            words = pageTexts.getOrElse(p) { emptyList() },
                                            selectMode = selectMode && p == pageIndex,
                                            isCurrent = p == pageIndex,
                                            selStart = if (p == selPage) selStart else -1,
                                            selEnd = if (p == selPage) selEnd else -1,
                                            onSelection = { a, b ->
                                                selPage = p
                                                selStart = a
                                                selEnd = b
                                                trOpen = false
                                            },
                                            onDoubleTap = { zoom = if (zoom > 1.05f) 1f else 2f },
                                            onPinch = { z -> zoom = (zoom * z).coerceIn(1f, 5f) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (fullscreen) {
                        FloatingExitZoom(
                            zoom = zoom,
                            onExit = { fullscreen = false },
                            modifier = Modifier.align(Alignment.TopEnd)
                        )
                    }
                }
            }
        }
    }
    }

    // ------------------------------------------------------------ قايمة ☰
    if (sheet == "menu") {
        SheetOverlay(
            title = "أدوات قارئ PDF",
            onClose = { sheet = "" }
        ) {
            Text("وضع العرض", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val modes = listOf(
                    "single" to "صفحة-صفحة",
                    "hpage" to "أفقي",
                    "vcont" to "عمودي متصل",
                    "hcont" to "أفقي متصل"
                )
                for ((id, label) in modes) {
                    FilterChip(
                        selected = viewMode == id,
                        onClick = {
                            settings.click()
                            viewMode = id
                            settings.setPdfViewMode(id)
                            sheet = ""
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("الملاءمة", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = fit == "width",
                    onClick = {
                        settings.click()
                        fit = "width"
                        settings.setPdfFit("width")
                    },
                    label = { Text("ملاءمة العرض") }
                )
                FilterChip(
                    selected = fit == "page",
                    onClick = {
                        settings.click()
                        fit = "page"
                        settings.setPdfFit("page")
                    },
                    label = { Text("ملاءمة الصفحة") }
                )
                FilterChip(
                    selected = fit == "crop",
                    onClick = {
                        settings.click()
                        fit = "crop"
                        settings.setPdfFit("crop")
                    },
                    label = { Text("ملء الشاشة تلقائيًا") }
                )
            }
            Text("ثيم القراءة", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val themes = listOf("day" to "نهاري", "night" to "ليلي", "sepia" to "سيبيا")
                for ((id, label) in themes) {
                    FilterChip(
                        selected = theme == id,
                        onClick = {
                            settings.click()
                            theme = id
                            settings.setPdfTheme(id)
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("التكبير: ×" + String.format("%.1f", zoom), style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    settings.click()
                    zoom = (zoom - 0.25f).coerceAtLeast(1f)
                }) { Text("− تصغير") }
                TextButton(onClick = {
                    settings.click()
                    zoom = (zoom + 0.25f).coerceAtMost(5f)
                }) { Text("＋ تكبير") }
                TextButton(onClick = {
                    settings.click()
                    zoom = 1f
                }) { Text("١٠٠٪") }
                TextButton(onClick = {
                    settings.click()
                    fullscreen = !fullscreen
                    sheet = ""
                }) { Text(if (fullscreen) "⛶ خروج من ملء الشاشة" else "⛶ ملء الشاشة") }
            }
            TextButton(onClick = {
                settings.click()
                keepOn = !keepOn
                settings.setPdfKeepOn(keepOn)
            }) { Text(if (keepOn) "🔒 الشاشة شغّالة وقت القراءة ✓" else "🔓 الشاشة تفصل لوحدها") }

            TextButton(onClick = {
                settings.click()
                goToText = (pageIndex + 1).toString()
                goToOpen = true
                sheet = ""
            }) { Text("↔ اذهب لصفحة") }
            TextButton(onClick = {
                settings.click()
                sheet = "thumbs"
            }) { Text("▦ المصغرات") }
            TextButton(onClick = {
                settings.click()
                sheet = "outline"
            }) { Text("☰ الفهرس (${outlineItems.size})") }
            TextButton(onClick = {
                settings.click()
                sheet = "bookmarks"
            }) { Text("🔖 الإشارات (${bookmarks.size})") }
            val lastKey = file?.let { PdfV528Store.lastPage(context, PdfMarks.docKey(it)) } ?: -1
            if (lastKey in 0 until pageCount) {
                TextButton(onClick = {
                    settings.click()
                    goTo(lastKey)
                    sheet = ""
                }) { Text("⏵ كمّل من حيث وقفت (صفحة ${lastKey + 1})") }
            }
            TextButton(onClick = {
                settings.click()
                sheet = "search"
            }) { Text("🔍 بحث في النص") }
            TextButton(onClick = {
                settings.click()
                selectMode = !selectMode
                if (!selectMode) clearSelection()
                sheet = ""
            }) { Text(if (selectMode) "🖍 تحديد النص: شغّال ✓" else "🖍 تحديد النص") }
            TextButton(onClick = {
                settings.click()
                toggleBookmark()
            }) { Text(if (bookmarks.contains(pageIndex)) "🔖 شيل إشارة الصفحة دي" else "🔖 أضف إشارة للصفحة دي") }
            TextButton(onClick = {
                settings.click()
                val t = pageTexts.getOrNull(pageIndex)?.joinToString(" ") { it.text } ?: ""
                if (t.isBlank()) {
                    message = "الصفحة دي مش فيها طبقة نص تتقري"
                } else {
                    readAloudText = t
                }
                sheet = ""
            }) { Text("🔊 اقرأ الصفحة") }
            TextButton(onClick = {
                settings.click()
                showMarks = true
                sheet = ""
            }) { Text("📑 التظليل المحفوظ (${marks.size})") }
            TextButton(onClick = {
                settings.click()
                file?.let { openExternal(it) }
                sheet = ""
            }) { Text("↗ افتح في تطبيق تاني") }
            TextButton(onClick = {
                settings.click()
                file?.let { shareFile(it) }
                sheet = ""
            }) { Text("📤 مشاركة الملف") }
            TextButton(onClick = {
                settings.click()
                toolsMode = !toolsMode
                sheet = ""
            }) { Text(if (toolsMode) "📖 رجّع للقراءة" else "🛠 أدوات المستند (دمج/حذف/ضغط/استخراج)") }
            TextButton(onClick = {
                settings.click()
                sheet = ""
                picker.launch("application/pdf")
            }) { Text("＋ افتح ملف تاني") }
        }
    }

    if (sheet == "thumbs") {
        ListSheetOverlay(
            title = "المصغرات ($pageCount صفحة)",
            onClose = { sheet = "" }
        ) {
            items(pageCount) { p ->
                val eng = engine
                val thumb by produceState<Bitmap?>(initialValue = null, key1 = p, key2 = eng) {
                    val e = eng
                    if (e != null) {
                        value = withContext(Dispatchers.IO) { e.render(p, 150) }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            settings.click()
                            goTo(p)
                            sheet = ""
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tb = thumb
                    Box(
                        Modifier
                            .width(46.dp)
                            .height(60.dp)
                            .background(
                                if (p == pageIndex) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                                else MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(4.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (tb != null) {
                            Image(
                                bitmap = tb.asImageBitmap(),
                                contentDescription = "صفحة ${p + 1}",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Text(
                        "صفحة ${p + 1}" + (if (p == pageIndex) " • الحالية" else ""),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(start = 10.dp)
                    )
                }
            }
        }
    }

    if (sheet == "outline") {
        ListSheetOverlay(
            title = "الفهرس",
            onClose = { sheet = "" }
        ) {
            if (outlineItems.isEmpty()) {
                item {
                    Text(
                        "مفيش فهرس للملف ده — ملفات PDF اللي فيها فهرس (bookmarks) هيظهر هنا.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
            items(outlineItems) { entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            settings.click()
                            goTo(entry.page)
                            sheet = ""
                        }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(entry.title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text("ص ${entry.page + 1}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    if (sheet == "bookmarks") {
        ListSheetOverlay(
            title = "الإشارات (${bookmarks.size})",
            onClose = { sheet = "" }
        ) {
            item {
                TextButton(onClick = {
                    settings.click()
                    toggleBookmark()
                }) { Text(if (bookmarks.contains(pageIndex)) "🔖 شيل إشارة صفحة ${pageIndex + 1}" else "🔖 أضف إشارة لصفحة ${pageIndex + 1}") }
            }
            if (bookmarks.isEmpty()) {
                item {
                    Text(
                        "لسه مفيش إشارات. دوس «أضف إشارة» وارجع لأي صفحة بضغطة.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
            items(bookmarks) { bp ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "صفحة ${bp + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                settings.click()
                                goTo(bp)
                                sheet = ""
                            }
                            .padding(vertical = 6.dp)
                    )
                    TextButton(onClick = {
                        settings.click()
                        val f = file
                        val next = bookmarks.filter { it != bp }
                        bookmarks = next
                        if (f != null) PdfV528Store.setBookmarks(context, PdfMarks.docKey(f), next)
                    }) { Text("حذف") }
                }
            }
        }
    }

    if (sheet == "search") {
        ListSheetOverlay(
            title = "بحث في النص",
            onClose = { sheet = "" }
        ) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    textStyle = dirTextStyle(searchQuery),
                    onValueChange = { searchQuery = it },
                    label = { Text("اكتب كلمة للبحث") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().keepInViewOnFocus()
                )
            }
            if (pageTexts.none { it.isNotEmpty() }) {
                item {
                    Text(
                        "الملف ده مش فيه طبقة نص — البحث مش متاح عليه.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            } else if (searchQuery.trim().length >= 2) {
                val hits = searchPdf(pageTexts, searchQuery)
                if (hits.isEmpty()) {
                    item {
                        Text("مفيش نتايج لـ «$searchQuery»", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }
                items(hits) { hit ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                settings.click()
                                selectMode = true
                                goTo(hit.page)
                                selPage = hit.page
                                selStart = hit.start
                                selEnd = hit.end
                                sheet = ""
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    ) {
                        Text("صفحة ${hit.page + 1}", style = MaterialTheme.typography.labelSmall)
                        Text(hit.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (showMarks) {
        Dialog(onDismissRequest = { showMarks = false }) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("التظليل المحفوظ (${marks.size})", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    if (marks.isEmpty()) {
                        Text(
                            "لسه مفيش تظليل. دوس «🖍 تحديد النص» من ☰، اسحب على الكلام، وبعدين اختار لون.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Column(Modifier.height(280.dp).verticalScroll(rememberScrollState())) {
                            for (m in marks) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .size(14.dp)
                                            .background(markColor(m.color), RoundedCornerShape(4.dp))
                                    )
                                    Text(
                                        " " + pdfMarkColorNames.getOrElse(m.color) { "" } + " • ص" +
                                            (m.page + 1) + ": " + m.text.take(28),
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        settings.click()
                                        goTo(m.page)
                                        showMarks = false
                                    }) { Text("اذهب") }
                                    TextButton(onClick = {
                                        settings.click()
                                        marks = marks.filter { it.id != m.id }
                                        file?.let { PdfMarks.save(context, PdfMarks.docKey(it), marks) }
                                    }) { Text("حذف") }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            file?.let { PdfMarks.save(context, PdfMarks.docKey(it), marks) }
                            showMarks = false
                        }) { Text("تمام") }
                        if (marks.isNotEmpty()) {
                            TextButton(onClick = {
                                settings.click()
                                marks = emptyList()
                                file?.let { PdfMarks.save(context, PdfMarks.docKey(it), marks) }
                            }) { Text("امسح كل التظليل") }
                        }
                    }
                }
            }
        }
    }

    if (readAloudText != null) {
        ReadAloudDialog(
            text = readAloudText ?: "",
            title = "اقرأ PDF",
            onClose = { readAloudText = null }
        )
    }

    if (goToOpen) {
        AlertDialog(
            onDismissRequest = { goToOpen = false },
            title = { Text("اذهب لصفحة") },
            text = {
                Column {
                    OutlinedTextField(
                        value = goToText,
                        textStyle = dirTextStyle(goToText),
                        onValueChange = { goToText = it },
                        label = { Text("رقم الصفحة (١ إلى $pageCount)") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = goToText.trim().toIntOrNull()
                    if (n != null) goTo(n - 1)
                    goToOpen = false
                }) { Text("روح") }
            },
            dismissButton = {
                TextButton(onClick = { goToOpen = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun BarIcon(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 17.sp)
    }
}

@Composable
private fun FloatingExitZoom(zoom: Float, onExit: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(8.dp)
            .background(Color(0xB3000000), RoundedCornerShape(20.dp))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (zoom > 1.02f) {
            Text(
                "×" + String.format("%.1f", zoom),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        Box(
            Modifier
                .size(34.dp)
                .clickable(onClick = onExit),
            contentAlignment = Alignment.Center
        ) {
            Text("✕", color = Color.White, fontSize = 16.sp)
        }
    }
}

@Composable
private fun SheetOverlay(
    title: String,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClick = onClose)) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .clickable { },
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("✕") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun ListSheetOverlay(
    title: String,
    onClose: () -> Unit,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(onClick = onClose)) {
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .clickable { },
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("✕") }
                }
                LazyColumn(Modifier.weight(1f), content = content)
            }
        }
    }
}

/**
 * ٥٫٢٩: خانة صفحة واحدة في قارئ PDF — ملاءمة العرض = ١٠٠٪ من عرض الشاشة من غير هوامش،
 * ملاءمة الصفحة = الصفحة كاملة جوه الشاشة، وملء الشاشة (قص الهوامش) = المحتوى مقصوص
 * على حدوده وبيغطي عرض وطول الشاشة، مع تكبير وسحب.
 */
@Composable
private fun PdfPageSlot(
    page: Int,
    ratio: Float,
    mode: String,
    vpW: Dp,
    vpH: Dp,
    fit: String,
    crop: FloatArray?,
    zoom: Float,
    renderZoom: Float,
    engine: PdfV528Engine,
    cache: PdfBitmapCache,
    theme: String,
    marks: List<PdfMark>,
    words: List<PdfWord>,
    selectMode: Boolean,
    isCurrent: Boolean,
    selStart: Int,
    selEnd: Int,
    onSelection: (Int, Int) -> Unit,
    onDoubleTap: () -> Unit,
    onPinch: (Float) -> Unit
) {
    val density = LocalDensity.current
    val cropping = fit == "crop" && crop != null && crop[2] > 0.02f && crop[3] > 0.02f
    val effRatio = if (cropping) ratio * crop!![2] / crop[3] else ratio
    val pageW: Float
    val pageH: Float
    if (cropping) {
        if (mode == "vcont") {
            // عمودي متصل: كل صفحة بعرض الشاشة بالكامل
            pageW = vpW.value * zoom
            pageH = pageW / effRatio
        } else if (mode == "hcont") {
            // أفقي متصل: الصفحة بملء طول الشاشة
            pageH = vpH.value * zoom
            pageW = pageH * effRatio
        } else {
            // ملء الشاشة التلقائي: المحتوى المقصوص يغطي عرض وطول الشاشة معاً
            // (من غير أي فراغ فوق أو تحت) وبيتوسّط لو زاد عن الشاشة
            pageW = max(vpW.value, vpH.value * effRatio) * zoom
            pageH = pageW / effRatio
        }
    } else {
        val baseW = when (fit) {
            "page" -> min(vpW.value, vpH.value * ratio)
            else -> vpW.value
        }
        pageW = baseW * zoom
        pageH = pageW / ratio
    }
    val widthDp = pageW.dp
    val heightDp = pageH.dp

    if (mode == "vcont") {
        val hs = rememberScrollState()
        Box(
            Modifier
                .fillMaxWidth()
                .height(heightDp)
                .horizontalScroll(hs),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .width(max(pageW, vpW.value).dp)
                    .height(heightDp),
                contentAlignment = Alignment.Center
            ) {
                PdfPageCanvas(
                    page = page,
                    ratio = ratio,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    engine = engine,
                    cache = cache,
                    fit = fit,
                    crop = crop,
                    renderZoom = renderZoom,
                    theme = theme,
                    marks = marks,
                    words = words,
                    selectMode = selectMode,
                    isCurrent = isCurrent,
                    selStart = selStart,
                    selEnd = selEnd,
                    onSelection = onSelection,
                    onDoubleTap = onDoubleTap,
                    onPinch = onPinch
                )
            }
        }
    } else if (mode == "hcont") {
        val vs = rememberScrollState()
        Box(
            Modifier
                .width(widthDp)
                .height(vpH)
                .verticalScroll(vs)
        ) {
            Box(
                Modifier
                    .width(widthDp)
                    .height(max(pageH, vpH.value).dp),
                contentAlignment = Alignment.Center
            ) {
                PdfPageCanvas(
                    page = page,
                    ratio = ratio,
                    widthDp = widthDp,
                    heightDp = heightDp,
                    engine = engine,
                    cache = cache,
                    fit = fit,
                    crop = crop,
                    renderZoom = renderZoom,
                    theme = theme,
                    marks = marks,
                    words = words,
                    selectMode = selectMode,
                    isCurrent = isCurrent,
                    selStart = selStart,
                    selEnd = selEnd,
                    onSelection = onSelection,
                    onDoubleTap = onDoubleTap,
                    onPinch = onPinch
                )
            }
        }
    } else {
        val hs = rememberScrollState()
        val vs = rememberScrollState()
        LaunchedEffect(page, fit, zoom, vpW.value, vpH.value) {
            if (pageW > vpW.value) {
                runCatching { hs.scrollTo(((pageW - vpW.value) / 2f * density.density).toInt()) }
            }
            if (pageH > vpH.value) {
                runCatching { vs.scrollTo(((pageH - vpH.value) / 2f * density.density).toInt()) }
            }
        }
        Box(
            Modifier
                .width(vpW)
                .height(vpH),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(vs)
                    .horizontalScroll(hs)
            ) {
                Box(
                    Modifier
                        .width(max(pageW, vpW.value).dp)
                        .height(max(pageH, vpH.value).dp),
                    contentAlignment = Alignment.Center
                ) {
                    PdfPageCanvas(
                        page = page,
                        ratio = ratio,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        engine = engine,
                        cache = cache,
                        fit = fit,
                        crop = crop,
                        renderZoom = renderZoom,
                        theme = theme,
                        marks = marks,
                        words = words,
                        selectMode = selectMode,
                        isCurrent = isCurrent,
                        selStart = selStart,
                        selEnd = selEnd,
                        onSelection = onSelection,
                        onDoubleTap = onDoubleTap,
                        onPinch = onPinch
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPageCanvas(
    page: Int,
    ratio: Float,
    widthDp: Dp,
    heightDp: Dp,
    engine: PdfV528Engine,
    cache: PdfBitmapCache,
    fit: String,
    crop: FloatArray?,
    renderZoom: Float,
    theme: String,
    marks: List<PdfMark>,
    words: List<PdfWord>,
    selectMode: Boolean,
    isCurrent: Boolean,
    selStart: Int,
    selEnd: Int,
    onSelection: (Int, Int) -> Unit,
    onDoubleTap: () -> Unit,
    onPinch: (Float) -> Unit
) {
    val density = LocalDensity.current
    val targetPx = with(density) { (widthDp * renderZoom).toPx() }.toInt().coerceIn(320, 3200)
    val cropping = fit == "crop" && crop != null && crop[2] > 0.02f && crop[3] > 0.02f
    val cacheKey = "$page@$targetPx" + (if (cropping) "@crop" else "")
    val bitmap by produceState<Bitmap?>(initialValue = cache.get(cacheKey), key1 = cacheKey, key2 = engine) {
        val cached = cache.get(cacheKey)
        if (cached != null) {
            value = cached
            return@produceState
        }
        val b = withContext(Dispatchers.IO) {
            if (cropping) engine.renderCropped(page, targetPx) else engine.render(page, targetPx)
        }
        if (b != null) cache.put(cacheKey, b)
        value = b
    }
    val cl = if (cropping) crop!![0] else 0f
    val ct = if (cropping) crop!![1] else 0f
    val cw = if (cropping) crop!![2] else 1f
    val ch = if (cropping) crop!![3] else 1f
    val curStart by rememberUpdatedState(selStart)
    val curEnd by rememberUpdatedState(selEnd)
    val pageBg = when (theme) {
        "night" -> Color(0xFF151515)
        "sepia" -> Color(0xFFF3E7CF)
        else -> Color.White
    }
    Box(
        Modifier
            .width(widthDp)
            .height(heightDp)
            .background(pageBg)
            .clipToBounds()
            .pointerInput(page, selectMode) {
                detectTapGestures(
                    onDoubleTap = { if (!selectMode) onDoubleTap() }
                )
            }
            .pointerInput(page, selectMode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 && !selectMode) {
                            val z = event.calculateZoom()
                            if (z != 1f) onPinch(z)
                            event.changes.forEach { it.consume() }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                }
            }
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "صفحة ${page + 1}",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "صفحة ${page + 1}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF777777)
                )
            }
        }
        if (theme == "night") {
            Box(Modifier.fillMaxSize().background(Color(0xA6000000)))
        } else if (theme == "sepia") {
            Box(Modifier.fillMaxSize().background(Color(0x33D6A25A)))
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            for (m in marks) {
                if (m.page != page) continue
                val c = markColor(m.color)
                for (r in m.rects) {
                    drawRect(
                        color = c.copy(alpha = 0.45f),
                        topLeft = Offset(((r[0] - cl) / cw) * w, ((r[1] - ct) / ch) * h),
                        size = Size((r[2] / cw) * w, (r[3] / ch) * h)
                    )
                }
            }
            if (isCurrent && selStart >= 0 && selEnd >= 0) {
                val a = min(selStart, selEnd)
                val b = max(selStart, selEnd)
                for (i in a..b) {
                    val word = words.getOrNull(i) ?: continue
                    drawRect(
                        color = Color(0x66FFC107),
                        topLeft = Offset(((word.x - cl) / cw) * w, ((word.y - ct) / ch) * h),
                        size = Size((word.w / cw) * w, (word.h / ch) * h)
                    )
                }
                val first = words.getOrNull(a)
                val last = words.getOrNull(b)
                if (first != null) {
                    drawCircle(
                        color = Color(0xFF1976D2),
                        radius = 10f,
                        center = Offset(
                            ((first.x - cl) / cw) * w,
                            (((first.y - ct) / ch) + (first.h / ch) / 2f) * h
                        )
                    )
                }
                if (last != null) {
                    drawCircle(
                        color = Color(0xFF1976D2),
                        radius = 10f,
                        center = Offset(
                            ((last.x + last.w - cl) / cw) * w,
                            (((last.y - ct) / ch) + (last.h / ch) / 2f) * h
                        )
                    )
                }
            }
        }
        if (selectMode) {
            var handle by remember { mutableStateOf(0) }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(page, words, cropping) {
                        detectTapGestures { off ->
                            val fx = cl + (off.x / size.width.toFloat()) * cw
                            val fy = ct + (off.y / size.height.toFloat()) * ch
                            val idx = wordAt(words, fx, fy)
                            if (idx >= 0) onSelection(idx, idx) else onSelection(-1, -1)
                        }
                    }
                    .pointerInput(page, words, cropping) {
                        detectDragGestures(
                            onDragStart = { off ->
                                val fx = cl + (off.x / size.width.toFloat()) * cw
                                val fy = ct + (off.y / size.height.toFloat()) * ch
                                val first = words.getOrNull(curStart)
                                val last = words.getOrNull(curEnd)
                                if (first != null &&
                                    abs(fx - first.x) < 0.03f * cw &&
                                    abs(fy - (first.y + first.h / 2f)) < 0.05f * ch
                                ) {
                                    handle = 1
                                } else if (last != null &&
                                    abs(fx - (last.x + last.w)) < 0.03f * cw &&
                                    abs(fy - (last.y + last.h / 2f)) < 0.05f * ch
                                ) {
                                    handle = 2
                                } else {
                                    handle = 0
                                    val idx = wordAt(words, fx, fy)
                                    if (idx >= 0) onSelection(idx, idx)
                                }
                            },
                            onDrag = { change, _ ->
                                val fx = cl + (change.position.x / size.width.toFloat()) * cw
                                val fy = ct + (change.position.y / size.height.toFloat()) * ch
                                val idx = wordAt(words, fx, fy)
                                if (idx >= 0) {
                                    val s = curStart
                                    val e = curEnd
                                    when (handle) {
                                        1 -> if (e >= 0) onSelection(min(idx, e), max(idx, e)) else onSelection(idx, idx)
                                        2 -> if (s >= 0) onSelection(min(s, idx), max(s, idx)) else onSelection(idx, idx)
                                        else -> {
                                            if (s < 0 || e < 0) onSelection(idx, idx)
                                            else if (idx < s) onSelection(idx, e)
                                            else onSelection(s, idx)
                                        }
                                    }
                                }
                                change.consume()
                            }
                        )
                    }
            )
        }
    }
}

/** أدوات المستند في نفس الشاشة. */
@Composable
private fun PdfToolsView(
    context: Context,
    file: File?,
    pageIndex: Int,
    pageCount: Int,
    onMerge: () -> Unit,
    onOpenFile: (File) -> Unit,
    onShare: (File) -> Unit,
    onMessage: (String) -> Unit,
    onBusy: (Boolean) -> Unit
) {

    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text("أدوات PDF", style = MaterialTheme.typography.titleSmall)
        Text(
            "كل أداة بتطلع ملف جديد جوه ملفات التطبيق (مفيش تعديل على الأصل)، " +
                "وتقدر تشارك الملف أو تكمّل عليه هنا.",
            style = MaterialTheme.typography.labelSmall
        )
        Text(
            "الملف: " + (file?.name ?: "") +
                " • " + Tools.size(file?.length() ?: 0L) +
                " • $pageCount صفحة",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp)
        )

        TextButton(onClick = {
            settings.click()
            onMerge()
        }) { Text("🔗 دمج مع PDF تاني (يضيفه في آخر الملف)") }

        TextButton(onClick = {
            val f = file ?: return@TextButton
            if (pageCount <= 1) {
                report = "مش ممكن تمسح الصفحة الوحيدة في الملف"
                return@TextButton
            }
            settings.click()
            onBusy(true)
            scope.launch {
                val out = withContext(Dispatchers.IO) {
                    PdfFiles.deletePage(context, f, pageIndex)
                }
                onBusy(false)
                if (out != null) {
                    report = "اتمسحت صفحة ${pageIndex + 1} — الملف الجديد: " + out.name
                    onOpenFile(out)
                } else {
                    report = "مقدرتش أمسح الصفحة"
                }
            }
        }) { Text("🗑 امسح الصفحة الحالية (${pageIndex + 1})") }

        TextButton(onClick = {
            val f = file ?: return@TextButton
            settings.click()
            onBusy(true)
            scope.launch {
                val out = withContext(Dispatchers.IO) {
                    PdfFiles.movePage(context, f, pageIndex, pageIndex - 1)
                }
                onBusy(false)
                if (out != null) {
                    report = "اتنقلت الصفحة لفوق"
                    onOpenFile(out)
                } else {
                    report = "مش ممكن تتحرك أكتر من كده"
                }
            }
        }) { Text("⬆ حرّك الصفحة لقدّام") }

        TextButton(onClick = {
            val f = file ?: return@TextButton
            settings.click()
            onBusy(true)
            scope.launch {
                val out = withContext(Dispatchers.IO) {
                    PdfFiles.movePage(context, f, pageIndex, pageIndex + 1)
                }
                onBusy(false)
                if (out != null) {
                    report = "اتنقلت الصفحة لورا"
                    onOpenFile(out)
                } else {
                    report = "مش ممكن تتحرك أكتر من كده"
                }
            }
        }) { Text("⬇ حرّك الصفحة لورا") }

        TextButton(onClick = {
            val f = file ?: return@TextButton
            settings.click()
            onBusy(true)
            scope.launch {
                val out = withContext(Dispatchers.IO) {
                    PdfFiles.extractPage(context, f, pageIndex)
                }
                onBusy(false)
                if (out != null) {
                    report = "اتاستخرجت صفحة ${pageIndex + 1}: " + out.name
                    onShare(out)
                } else {
                    report = "مقدرتش أستخرج الصفحة"
                }
            }
        }) { Text("📄 استخرج الصفحة دي كملف PDF") }

        TextButton(onClick = {
            val f = file ?: return@TextButton
            settings.click()
            onBusy(true)
            scope.launch {
                val before = f.length()
                val out = withContext(Dispatchers.IO) { PdfFiles.compress(context, f) }
                onBusy(false)
                if (out != null) {
                    val after = out.length()
                    report = if (after in 1 until before) {
                        "اتضغط: من " + Tools.size(before) + " لـ " + Tools.size(after) +
                            " — الملف: " + out.name
                    } else {
                        "الملف الأصلي أصغر أصلًا — النسخة الجديدة " + Tools.size(after)
                    }
                    onShare(out)
                } else {
                    report = "الضغط مقدرش يكمل"
                }
            }
        }) { Text("🗜 اضغط الملف (صوّر الصفحات بجودة أقل)") }

        TextButton(onClick = {
            val f = file ?: return@TextButton
            settings.click()
            val copy = PdfFiles.copyOf(context, f)
            if (copy != null) {
                report = "طلعت نسخة: " + copy.name
                onShare(copy)
            } else {
                report = "مقدرتش أطلع نسخة"
            }
        }) { Text("📤 صدّر نسخة من الملف") }

        if (report.isNotBlank()) {
            Text(
                report,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "ملاحظة: الضغط بيحوّل الصفحات لصور، فالنسخة المضغوطة مالهاش طبقة نص — " +
                "الأصل بيفضل زي ما هو وأي تعديل بيطلع ملف جديد.",
            style = MaterialTheme.typography.labelSmall
        )
    }
}
