@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.daftari.app

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** ٥٫٥٣: إضافة نقطة للرسم مع تعبئة الفراغات بين النقط (حساسية أعلى وخطوط متصلة). */
private fun pushDrawSample(list: MutableList<Offset>, p: Offset, minStep: Float = 0.0035f) {
    if (list.isEmpty()) {
        list.add(p)
        return
    }
    val last = list.last()
    val dx = p.x - last.x
    val dy = p.y - last.y
    val d = kotlin.math.sqrt(dx * dx + dy * dy)
    if (d < minStep) return
    val n = kotlin.math.ceil(d / minStep).toInt().coerceIn(1, 48)
    for (i in 1..n) {
        val t = i.toFloat() / n
        list.add(Offset(last.x + dx * t, last.y + dy * t))
    }
}

/** ٥٫٥٤: مستطيل عرض الصورة على الشاشة (بيكسلات) — الصورة بتغطي المساحة كلها (cover) فمفيش فراغ. */
private data class ImgViewRect(val left: Float, val top: Float, val w: Float, val h: Float)

private fun imgViewRect(areaW: Float, areaH: Float, bmpW: Int, bmpH: Int, zoom: Float, pan: Offset): ImgViewRect {
    val cover = maxOf(areaW / bmpW.toFloat(), areaH / bmpH.toFloat())
    val dw = bmpW * cover * zoom
    val dh = bmpH * cover * zoom
    return ImgViewRect(areaW / 2f - dw / 2f + pan.x, areaH / 2f - dh / 2f + pan.y, dw, dh)
}

/** من إحداثيات الشاشة (بيكسل) لإحداثيات الصورة (٠..١). */
private fun imgToBmp(p: Offset, r: ImgViewRect): Offset = Offset(
    ((p.x - r.left) / r.w).coerceIn(0f, 1f),
    ((p.y - r.top) / r.h).coerceIn(0f, 1f)
)

/** من إحداثيات الصورة (٠..١) لإحداثيات الشاشة (بيكسل). */
private fun imgToScreen(q: Offset, r: ImgViewRect): Offset = Offset(r.left + q.x * r.w, r.top + q.y * r.h)

/** أقل نسبة تكبير/تصغير تخلّي الصورة كلها ظاهرة (ملاءمة كاملة) مقابل ١ = تغطية المساحة كلها. */
private fun fitRatioOf(areaW: Float, areaH: Float, bmpW: Int, bmpH: Int): Float {
    if (areaW <= 0f || areaH <= 0f) return 1f
    val f = areaW / bmpW.toFloat()
    val g = areaH / bmpH.toFloat()
    return (minOf(f, g) / maxOf(f, g)).coerceIn(0.2f, 1f)
}

/** ٥٫٥٤: حدود التحريك — الصورة تغطي المساحة وما تسيبش فراغ على الجنب. */
private fun clampImgPan(z: Float, p: Offset, areaW: Float, areaH: Float, bmpW: Int, bmpH: Int): Offset {
    val cover = maxOf(areaW / bmpW.toFloat(), areaH / bmpH.toFloat())
    val dw = bmpW * cover * z
    val dh = bmpH * cover * z
    val mx = ((dw - areaW) / 2f).coerceAtLeast(0f)
    val my = ((dh - areaH) / 2f).coerceAtLeast(0f)
    return Offset(p.x.coerceIn(-mx, mx), p.y.coerceIn(-my, my))
}

@Composable
private fun EditChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            label,
            fontSize = 11.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun EditIconBtn(label: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(30.dp).clickable { onClick() }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 14.sp)
        }
    }
}

/** ٥٫٥٨: سلايدر الزوم — اسحب بإصبعك فوق/تحت على الجنب اليمين فتكبّر وتصغّر. */
@Composable
private fun V558ZoomSlider(
    zoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val frac = if (maxZoom > minZoom) ((zoom - minZoom) / (maxZoom - minZoom)).coerceIn(0f, 1f) else 0f
    Box(
        modifier
            .width(34.dp)
            .height(150.dp)
            .pointerInput(minZoom, maxZoom) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun setFromY(y: Float) {
                        val f = (1f - (y / size.height.toFloat())).coerceIn(0f, 1f)
                        onChange(minZoom + (maxZoom - minZoom) * f)
                    }
                    setFromY(down.position.y)
                    down.consume()
                    val pid = down.id
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == pid } ?: ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) {
                            ch.consume()
                            break
                        }
                        setFromY(ch.position.y)
                        ch.consume()
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val trackTop = 10f
            val trackBot = size.height - 10f
            drawRoundRect(
                color = Color(0x77000000),
                topLeft = Offset(cx - 4f, trackTop),
                size = Size(8f, trackBot - trackTop),
                cornerRadius = CornerRadius(4f, 4f)
            )
            drawRoundRect(
                color = Color(0xAA8CFFD0),
                topLeft = Offset(cx - 4f, trackBot - (trackBot - trackTop) * frac),
                size = Size(8f, (trackBot - trackTop) * frac),
                cornerRadius = CornerRadius(4f, 4f)
            )
            val ky = trackBot - (trackBot - trackTop) * frac
            drawCircle(color = Color(0xFF8CFFD0), radius = 11f, center = Offset(cx, ky))
            drawCircle(color = Color(0xFF14161A), radius = 4.5f, center = Offset(cx, ky))
        }
    }
}

/** ٥٫٣٥ + ٥٫٥٣ + ٥٫٥٤ + ٥٫٥٨: تعديل صورة في الملاحظة — تكبير (وضغطة مطولة/سلايدر زوم)، قص، زر تدوير واحد (٤ زوايا)،
 *  ورسم بأقلام مختلفة (حبر / رصاص / فرشاة) وألوان، ووضع «سطور» مرن (شريط كتابة تحت أو تثبيت مباشر بتأخير ١–٤ ثواني). */
@Composable
fun V535ImageEditScreen(
    block: Block,
    onClose: () -> Unit,
    onSaved: (path: String, strokes: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasSaved = block.annotatedPath.isNotBlank() && File(block.annotatedPath).exists()
    // ٥٫٥٣: لو فيه نسخة محفوظة معدّلة نفتحها هي (الرسم مطبوع جواها) عشان الاتجاه والكتابة يفضلوا ثابتين
    val startPath = if (hasSaved) block.annotatedPath else block.imagePath

    var bmp by remember(startPath) { mutableStateOf(Images.load(startPath, 2400)) }
    var strokes by remember(block.id, startPath) {
        mutableStateOf(if (hasSaved) emptyList() else Ink.parse(block.annotation))
    }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var currentStrip by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var color by remember { mutableStateOf(Ink.colors.first()) }
    var thick by remember { mutableStateOf(2) }
    var mode by remember { mutableStateOf("draw") }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var cropA by remember { mutableStateOf<Offset?>(null) }
    var cropB by remember { mutableStateOf<Offset?>(null) }
    var busy by remember { mutableStateOf(false) }
    var edited by remember { mutableStateOf(false) }
    var openMenu by remember { mutableStateOf("") }
    var areaPx by remember { mutableStateOf(IntSize.Zero) }
    // ٥٫٥٦ + ٥٫٥٨: إعدادات محرر الصورة — تحسين خفيف جدًا + وضع تلقائي + طريقة «سطور» + التأخير + شكل القلم
    val settings = remember { Settings(context) }
    val beautify = settings.photoInkBeautify
    val autoFit = settings.photoAutoFit
    val lineMode = settings.photoLineMode
    val lineDelaySec = settings.photoLineDelay
    var penStyle by remember { mutableStateOf(settings.photoPenStyle) }
    var userZoomed by remember { mutableStateOf(false) }
    // ٥٫٥٦: «كتابة باليد في سطور» — أعلى السطر الحالي ونقطة الإدراج من اليمين (٠..١)
    var lineTop by remember { mutableStateOf(V556HandLines.TOP) }
    var lineCursorX by remember { mutableStateOf(V556HandLines.RIGHT) }
    var lineMarks by remember { mutableStateOf<List<Triple<Int, Float, Float>>>(emptyList()) }
    // ٥٫٥٨: الكتابة المستنية للتثبيت (قبل ما تتصغّر وتترصّ في السطر) — بتتثبت بعد التأخير أو بـ «↵»
    var pending by remember { mutableStateOf<List<InkStroke>>(emptyList()) }
    var pendingSeq by remember { mutableStateOf(0) }

    fun resetLines() {
        lineTop = V556HandLines.TOP
        lineCursorX = V556HandLines.RIGHT
        lineMarks = emptyList()
        pending = emptyList()
        pendingSeq++
        currentStrip = emptyList()
    }

    fun applyFitIfAuto(bm: Bitmap?) {
        if (!autoFit || bm == null) return
        if (areaPx.width > 0 && areaPx.height > 0) {
            zoom = fitRatioOf(areaPx.width.toFloat(), areaPx.height.toFloat(), bm.width, bm.height)
            pan = Offset.Zero
        }
    }

    /** ٥٫٥٨: تثبيت الكتابة المستنية في السطر المتدفق (placePx لشريط الكتابة، place للتثبيت المباشر). */
    fun commitPending() {
        val list = pending
        if (list.isEmpty()) return
        val bm = bmp ?: return
        val w = bm.width
        val h = bm.height
        var top = lineTop
        var cx = lineCursorX
        val added = ArrayList<InkStroke>()
        val marks = ArrayList<Triple<Int, Float, Float>>()
        for (st in list) {
            val th = (st.width / 4f).roundToInt().coerceIn(1, 3)
            val placed = if (lineMode == "strip") {
                val k0 = if (areaPx.width > 0) w.toFloat() / areaPx.width.toFloat() else 1f
                V558HandLines.placePx(
                    st.points.map { Offset(it.x * k0, it.y * k0) },
                    w, h, st.color, th, top, cx, st.kind
                )
            } else {
                V558HandLines.place(st.points, w, h, st.color, th, top, cx, st.kind)
            }
            val ns = placed.stroke
            if (ns != null) {
                marks.add(Triple(strokes.size + added.size, top, cx))
                added.add(ns)
                top = placed.lineTop
                cx = placed.cursorX
            }
        }
        if (added.isNotEmpty()) {
            strokes = strokes + added
            lineMarks = lineMarks + marks
            lineTop = top
            lineCursorX = cx
            edited = true
        }
        pending = emptyList()
        pendingSeq++
    }

    // ٥٫٥٨: مؤقّت التثبيت — أول ما تسكت مدة التأخير (١–٤ ثواني) الكتابة المستنية تثبت لوحدها
    LaunchedEffect(pendingSeq) {
        if (pending.isNotEmpty()) {
            delay(lineDelaySec.coerceIn(1, 4) * 1000L)
            commitPending()
        }
    }

    val b = bmp
    if (b == null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Text("الصورة مش موجودة على الجهاز", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onClose) { Text("رجوع") }
        }
        return
    }

    fun rotate90() {
        if (busy) return
        val src = bmp ?: return
        try {
            val m = Matrix()
            m.postRotate(90f)
            val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            bmp = out
            strokes = strokes.map { V535Ink.rotateStroke(it, 1) }
            resetLines()
            zoom = 1f
            pan = Offset.Zero
            userZoomed = false
            applyFitIfAuto(out)
            cropA = null
            cropB = null
            mode = "draw"
            edited = true
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أدوّر الصورة")
        }
    }

    fun applyCrop() {
        val src = bmp ?: return
        val a = cropA
        val c = cropB
        if (a == null || c == null) {
            ToastCompat.show(context, "اسحب على الصورة عشان تحدد منطقة القص الأول")
            return
        }
        val x0 = minOf(a.x, c.x).coerceIn(0f, 1f)
        val x1 = maxOf(a.x, c.x).coerceIn(0f, 1f)
        val y0 = minOf(a.y, c.y).coerceIn(0f, 1f)
        val y1 = maxOf(a.y, c.y).coerceIn(0f, 1f)
        if (x1 - x0 < 0.05f || y1 - y0 < 0.05f) {
            ToastCompat.show(context, "منطقة القص صغيرة جداً")
            return
        }
        val px = (x0 * src.width).toInt().coerceIn(0, src.width - 1)
        val py = (y0 * src.height).toInt().coerceIn(0, src.height - 1)
        val pw = ((x1 - x0) * src.width).toInt().coerceIn(1, src.width - px)
        val ph = ((y1 - y0) * src.height).toInt().coerceIn(1, src.height - py)
        val out = Bitmap.createBitmap(src, px, py, pw, ph)
        bmp = out
        strokes = strokes.mapNotNull { V535Ink.cropStroke(it, x0, y0, x1, y1) }
        cropA = null
        cropB = null
        resetLines()
        zoom = 1f
        pan = Offset.Zero
        userZoomed = false
        applyFitIfAuto(out)
        mode = "draw"
        edited = true
        ToastCompat.show(context, "اتقصّت الصورة")
    }

    fun saveNow() {
        if (busy) return
        val src = bmp ?: return
        if (pending.isNotEmpty()) commitPending()
        val strokesNow = strokes
        if (strokesNow.isEmpty() && !edited && !hasSaved) {
            ToastCompat.show(context, "مفيش تعديل — اعمل خط أو قص أو دوّر")
            return
        }
        busy = true
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                try {
                    val done = V555Ink.bake(src, strokesNow, beautify)
                    val f = File(
                        ImageAnnotate.shotsDir(context),
                        "note-img-" + System.currentTimeMillis() + ".png"
                    )
                    FileOutputStream(f).use {
                        done.compress(Bitmap.CompressFormat.PNG, 95, it)
                    }
                    done.recycle()
                    f
                } catch (e: Exception) {
                    null
                }
            }
            busy = false
            if (out == null) {
                ToastCompat.show(context, "مش قادر أحفظ النسخة المعدّلة")
            } else {
                // ٥٫٥٣: الرسم مطبوع جوه الصورة المحفوظة فمفيش إعادة تدوير عند الفتح تاني
                onSaved(out.absolutePath, "")
                ToastCompat.show(context, "اتحفظت نسخة جديدة والأصل زي ما هو")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ٥٫٥٤: شريط علوي رفيع جدًا — ٣ أزرار أيقونات بس من غير كلام: رجوع (سهم) + تدوير + حفظ
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditIconBtn("←") { onClose() }
            Spacer(Modifier.weight(1f))
            EditIconBtn("↻") { rotate90() }
            Spacer(Modifier.width(4.dp))
            EditIconBtn(if (busy) "…" else "💾") { saveNow() }
        }

        // ٥٫٥٤: مساحة الصورة بتاخد كل الفراغ المتاح — الصورة تغطّي المساحة كلها فمفيش فراغ أسود فوق أو تحت
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { sz ->
                    areaPx = sz
                    // ٥٫٥٦: الوضع التلقائي — أول ما المساحة تتعرف الصورة تظهر كلها بملاءمة كاملة
                    val bm0 = bmp
                    if (autoFit && !userZoomed && bm0 != null && sz.width > 0 && sz.height > 0) {
                        zoom = fitRatioOf(sz.width.toFloat(), sz.height.toFloat(), bm0.width, bm0.height)
                        pan = Offset.Zero
                    }
                }
                .clipToBounds()
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .then(
                        when (mode) {
                            "move" -> Modifier.pointerInput(bmp) {
                                detectTransformGestures { _, panChange, zoomChange, _ ->
                                    val bm = bmp ?: return@detectTransformGestures
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val fr = fitRatioOf(w, h, bm.width, bm.height)
                                    val nz = (zoom * zoomChange).coerceIn(fr, 6f)
                                    zoom = nz
                                    pan = clampImgPan(nz, Offset(pan.x + panChange.x, pan.y + panChange.y), w, h, bm.width, bm.height)
                                    userZoomed = true
                                }
                            }
                            "draw", "lines" -> Modifier.pointerInput(color, thick, bmp, mode, lineMode, penStyle) {
                                // ٥٫٥٣: رسم مباشر من أول لمسة + عينات تاريخية + تعبئة الفراغات = خط متصل وحساسية أعلى
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val bm = bmp ?: return@awaitEachGesture
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val vr = imgViewRect(w, h, bm.width, bm.height, zoom, pan)
                                    val stripMode = mode == "lines" && lineMode == "strip"
                                    val stripTop = h * 0.76f
                                    if (stripMode && down.position.y < stripTop) {
                                        // كلام: الكتابة في وضع «سطور» بالشريط تحت بس
                                        return@awaitEachGesture
                                    }
                                    fun norm(p: Offset) = imgToBmp(p, vr)
                                    fun clampStrip(p: Offset) = Offset(p.x.coerceIn(0f, w), p.y.coerceIn(stripTop, h))
                                    val pts = ArrayList<Offset>()
                                    // ٥٫٥٨: تنعيم اللمس خفيف جدًا (٠٫٧٢ متابعة) — سنان الحروف تفضل زي ما هي
                                    var filtered: Offset? = null
                                    fun addPoint(raw: Offset) {
                                        val fp = filtered ?: raw
                                        val np = if (filtered == null) raw else Offset(
                                            fp.x + (raw.x - fp.x) * 0.72f,
                                            fp.y + (raw.y - fp.y) * 0.72f
                                        )
                                        filtered = np
                                        if (stripMode) pushDrawSample(pts, np, 1.2f) else pushDrawSample(pts, np, 0.0022f)
                                    }
                                    addPoint(if (stripMode) clampStrip(down.position) else norm(down.position))
                                    if (stripMode) currentStrip = pts.toList() else current = pts.toList()
                                    val pid = down.id
                                    down.consume()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == pid }
                                            ?: ev.changes.firstOrNull() ?: break
                                        if (!ch.pressed) {
                                            ch.consume()
                                            break
                                        }
                                        ch.historical.forEach { hst ->
                                            addPoint(if (stripMode) clampStrip(hst.position) else norm(hst.position))
                                        }
                                        addPoint(if (stripMode) clampStrip(ch.position) else norm(ch.position))
                                        if (stripMode) currentStrip = pts.toList() else current = pts.toList()
                                        ch.consume()
                                    }
                                    if (pts.isNotEmpty()) {
                                        val col = color
                                        val t = thick
                                        val st = InkStroke(pts.toList(), col, width = 4f * t, kind = penStyle)
                                        if (mode == "lines") {
                                            // ٥٫٥٨: تستنى شوية (التأخير ١–٤ ثواني) قبل ما تتثبت في السطر — تقدر ترفع إيدك
                                            // وتحطها تاني تكمّل الكلمة/النقط، أو تدوس «↵» تثبتها حالًا
                                            pending = pending + st
                                            pendingSeq++
                                        } else {
                                            strokes = strokes + st
                                            edited = true
                                        }
                                    }
                                    current = emptyList()
                                    currentStrip = emptyList()
                                }
                            }
                            "crop" -> Modifier.pointerInput(bmp) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val bm = bmp ?: return@awaitEachGesture
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val vr = imgViewRect(w, h, bm.width, bm.height, zoom, pan)
                                    fun norm(p: Offset) = imgToBmp(p, vr)
                                    cropA = norm(down.position)
                                    cropB = cropA
                                    val pid = down.id
                                    down.consume()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.id == pid }
                                            ?: ev.changes.firstOrNull() ?: break
                                        if (!ch.pressed) {
                                            ch.consume()
                                            break
                                        }
                                        cropB = norm(ch.position)
                                        ch.consume()
                                    }
                                }
                            }
                            else -> Modifier
                        }
                    )
            ) {
                val cur = bmp ?: return@Canvas
                val vr = imgViewRect(size.width, size.height, cur.width, cur.height, zoom, pan)
                drawImage(
                    image = cur.asImageBitmap(),
                    dstOffset = IntOffset(vr.left.roundToInt(), vr.top.roundToInt()),
                    dstSize = IntSize(
                        vr.w.roundToInt().coerceAtLeast(1),
                        vr.h.roundToInt().coerceAtLeast(1)
                    )
                )
                val penBmp = (cur.width / 170f).coerceAtLeast(3f)
                val penScreen = (penBmp * (vr.w / cur.width.toFloat())).coerceAtLeast(1f)
                if (mode != "crop") {
                    val liveStroke = InkStroke(current, color, width = 4f * thick, kind = penStyle)
                    val allDrawn = if (current.isNotEmpty()) strokes + listOf(liveStroke) else strokes
                    drawTaperedInk(
                        allDrawn,
                        penScreen,
                        { imgToScreen(it, vr) },
                        beautify
                    )
                    if (mode == "lines") {
                        if (lineMode == "strip") {
                            // ٥٫٥٨: شريط الكتابة — شريط نصف شفاف تحت الصورة، بتكتب فيه حر والكلام بيتجمع ويترصّ في السطر
                            val top = size.height * 0.76f
                            drawRect(
                                color = Color(0x4D101820),
                                topLeft = Offset(0f, top),
                                size = Size(size.width, size.height - top)
                            )
                            drawLine(
                                color = Color(0x88FFFFFF),
                                start = Offset(0f, top),
                                end = Offset(size.width, top),
                                strokeWidth = 2f
                            )
                            val stripList = if (currentStrip.isNotEmpty()) {
                                pending + listOf(InkStroke(currentStrip, color, width = 4f * thick, kind = penStyle))
                            } else pending
                            if (stripList.isNotEmpty()) {
                                drawTaperedInk(stripList, penScreen, { it }, beautify, alphaMult = 0.95f)
                            }
                        } else {
                            // التثبيت المباشر: الكتابة لسه مكانها اللي كتبته لحد ما تثبت
                            if (pending.isNotEmpty()) {
                                drawTaperedInk(pending, penScreen, { imgToScreen(it, vr) }, beautify, alphaMult = 0.92f)
                            }
                        }
                        // معاينة مصغّرة لنفس الكتابة وهي واقفة في مكانها النهائي في السطر (نصف شفافة)
                        if (pending.isNotEmpty()) {
                            val preview = ArrayList<InkStroke>()
                            var top0 = lineTop
                            var cx0 = lineCursorX
                            for (st in pending) {
                                val th = (st.width / 4f).roundToInt().coerceIn(1, 3)
                                val placed = if (lineMode == "strip") {
                                    val k0 = if (areaPx.width > 0) cur.width.toFloat() / areaPx.width.toFloat() else 1f
                                    V558HandLines.placePx(
                                        st.points.map { Offset(it.x * k0, it.y * k0) },
                                        cur.width, cur.height, st.color, th, top0, cx0, st.kind
                                    )
                                } else {
                                    V558HandLines.place(st.points, cur.width, cur.height, st.color, th, top0, cx0, st.kind)
                                }
                                val ns = placed.stroke
                                if (ns != null) {
                                    preview.add(ns)
                                    top0 = placed.lineTop
                                    cx0 = placed.cursorX
                                }
                            }
                            if (preview.isNotEmpty()) {
                                drawTaperedInk(preview, penScreen, { imgToScreen(it, vr) }, beautify, alphaMult = 0.55f)
                            }
                        }
                        if (current.isEmpty() && currentStrip.isEmpty()) {
                            // ٥٫٥٦: مؤشر مكان الكتابة في السطر (خط قصير + خط سفلي خفيف)
                            val cTop = imgToScreen(Offset(lineCursorX, lineTop), vr)
                            val cBot = imgToScreen(Offset(lineCursorX, lineTop + V556HandLines.LINE_H), vr)
                            val cLeft = imgToScreen(Offset(V556HandLines.LEFT, lineTop + V556HandLines.LINE_H), vr)
                            drawLine(Color(0x998CFFD0), cTop, cBot, strokeWidth = 2f)
                            drawLine(Color(0x448CFFD0), cBot, cLeft, strokeWidth = 1.5f)
                        }
                    }
                } else {
                    val a = cropA
                    val c = cropB
                    if (a != null && c != null) {
                        val p1 = imgToScreen(a, vr)
                        val p2 = imgToScreen(c, vr)
                        val left = minOf(p1.x, p2.x)
                        val right = maxOf(p1.x, p2.x)
                        val top = minOf(p1.y, p2.y)
                        val bottom = maxOf(p1.y, p2.y)
                        drawRect(
                            color = Color.Black.copy(alpha = 0.4f),
                            topLeft = Offset(0f, 0f),
                            size = Size(size.width, top)
                        )
                        drawRect(
                            color = Color.Black.copy(alpha = 0.4f),
                            topLeft = Offset(0f, bottom),
                            size = Size(size.width, size.height - bottom)
                        )
                        drawRect(
                            color = Color.Black.copy(alpha = 0.4f),
                            topLeft = Offset(0f, top),
                            size = Size(left, bottom - top)
                        )
                        drawRect(
                            color = Color.Black.copy(alpha = 0.4f),
                            topLeft = Offset(right, top),
                            size = Size(size.width - right, bottom - top)
                        )
                        drawRect(
                            color = Color(0xFF8CFFD0),
                            topLeft = Offset(left, top),
                            size = Size(right - left, bottom - top),
                            style = Stroke(width = 3f)
                        )
                    }
                }
            }

            // ٥٫٥٨: سلايدر الزوم على الجنب اليمين — اسحب لفوق/لتحت
            if (mode != "crop") {
                val bmz = bmp
                val minZoom = if (bmz != null && areaPx.width > 0 && areaPx.height > 0) {
                    fitRatioOf(areaPx.width.toFloat(), areaPx.height.toFloat(), bmz.width, bmz.height)
                } else 1f
                V558ZoomSlider(
                    zoom = zoom,
                    minZoom = minZoom,
                    maxZoom = 6f,
                    onChange = { z ->
                        val bm = bmp
                        if (bm != null) {
                            val w = areaPx.width.toFloat().coerceAtLeast(1f)
                            val h = areaPx.height.toFloat().coerceAtLeast(1f)
                            val fr = fitRatioOf(w, h, bm.width, bm.height)
                            val nz = z.coerceIn(fr, 6f)
                            zoom = nz
                            pan = clampImgPan(nz, pan, w, h, bm.width, bm.height)
                            userZoomed = true
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp)
                )
            }
        }

        // ٥٫٥٤ + ٥٫٥٨: كل الأدوات تحت في صف واحد: رسم/تحريك (زرار واحد بيبدّل) + سطور + قص لوحده + السمك + اللون
        // + شكل القلم (حبر/رصاص/فرشاة) + الحجم (٪ بس) + ↶ 🗑 ↺
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditChip(
                label = if (mode == "move") "✋ تحريك" else "✏️ رسم"
            ) {
                if (mode == "move") {
                    mode = "draw"
                    cropA = null
                    cropB = null
                } else {
                    mode = "move"
                    cropA = null
                    cropB = null
                    ToastCompat.show(context, "اسحب بإصبعك للتحريك — والتكبير بإصبعين أو من السلايدر يمين")
                }
                current = emptyList()
                currentStrip = emptyList()
            }

            // ٥٫٥٦ + ٥٫٥٨: وضع «كتابة باليد في سطور» — الكتابة تستنى التأخير وبعدين تتصغّر وتترصّ في السطر
            EditChip(
                label = if (mode == "lines") "✓ سطور" else "✍ سطور"
            ) {
                if (mode == "lines") {
                    if (pending.isNotEmpty()) commitPending()
                    mode = "draw"
                } else {
                    mode = "lines"
                    cropA = null
                    cropB = null
                    val how = if (lineMode == "strip") "شريط الكتابة تحت الصورة" else "التثبيت المباشر"
                    ToastCompat.show(
                        context,
                        "وضع سطور ($how): اكتب والكلمة تتثبت لوحدها بعد ${lineDelaySec.coerceIn(1, 4)} ثانية سكوت، أو اضغط «↵»"
                    )
                }
                current = emptyList()
                currentStrip = emptyList()
            }
            if (mode == "lines") {
                EditChip(label = "↵ تثبيت/سطر جديد") {
                    if (pending.isNotEmpty()) commitPending()
                    val nl = V556HandLines.newLine(lineTop)
                    lineTop = nl.first
                    lineCursorX = nl.second
                    current = emptyList()
                    currentStrip = emptyList()
                }
            }

            EditChip(
                label = if (mode == "crop" && cropA != null && cropB != null) "✓ قص" else "✂️ قص"
            ) {
                if (mode == "crop") {
                    applyCrop()
                } else {
                    mode = "crop"
                    cropA = null
                    cropB = null
                    current = emptyList()
                    currentStrip = emptyList()
                    ToastCompat.show(context, "اسحب بإصبعك على الصورة تحدد منطقة القص وبعدين اضغط «قص» تاني")
                }
            }

            Box {
                EditChip(
                    label = when (thick) {
                        1 -> "رفيع"
                        3 -> "سميك"
                        else -> "وسط"
                    }
                ) { openMenu = if (openMenu == "thick") "" else "thick" }
                DropdownMenu(expanded = openMenu == "thick", onDismissRequest = { openMenu = "" }) {
                    for ((tv, lbl) in listOf(1 to "رفيع", 2 to "وسط", 3 to "سميك")) {
                        DropdownMenuItem(
                            text = { Text((if (thick == tv) "✓ " else "") + lbl) },
                            onClick = { thick = tv; openMenu = "" }
                        )
                    }
                }
            }

            Box {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable { openMenu = if (openMenu == "color") "" else "color" }
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .background(Color(color), CircleShape)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("لون", fontSize = 11.sp, maxLines = 1)
                    }
                }
                DropdownMenu(expanded = openMenu == "color", onDismissRequest = { openMenu = "" }) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (c in Ink.colors) {
                            Surface(
                                shape = CircleShape,
                                color = Color(c),
                                modifier = Modifier
                                    .size(30.dp)
                                    .clickable {
                                        color = c
                                        if (mode == "crop" || mode == "move") mode = "draw"
                                        openMenu = ""
                                    }
                            ) {
                                Spacer(
                                    Modifier.border(
                                        width = if (color == c) 3.dp else 1.dp,
                                        color = if (color == c) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = CircleShape
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // ٥٫٥٨: نوع القلم — حبر / رصاص / فرشاة
            Box {
                EditChip(
                    label = when (penStyle) {
                        "pencil" -> "✏️ رصاص"
                        "brush" -> "🖌 فرشاة"
                        else -> "🖊 حبر"
                    }
                ) { openMenu = if (openMenu == "penstyle") "" else "penstyle" }
                DropdownMenu(expanded = openMenu == "penstyle", onDismissRequest = { openMenu = "" }) {
                    for ((pk, lbl) in listOf(
                        "pen" to "🖊 قلم حبر",
                        "pencil" to "✏️ قلم رصاص",
                        "brush" to "🖌 فرشاة"
                    )) {
                        DropdownMenuItem(
                            text = { Text((if (penStyle == pk) "✓ " else "") + lbl) },
                            onClick = {
                                penStyle = pk
                                settings.setPhotoPenStyle(pk)
                                if (mode == "crop") mode = "draw"
                                openMenu = ""
                            }
                        )
                    }
                }
            }

            Box {
                EditChip(label = (zoom * 100).toInt().toString() + "%") {
                    openMenu = if (openMenu == "zoom") "" else "zoom"
                }
                DropdownMenu(expanded = openMenu == "zoom", onDismissRequest = { openMenu = "" }) {
                    DropdownMenuItem(
                        text = { Text("➖ تصغير") },
                        onClick = {
                            val bm = bmp
                            val fr = if (bm != null) fitRatioOf(
                                areaPx.width.toFloat(),
                                areaPx.height.toFloat(),
                                bm.width,
                                bm.height
                            ) else 1f
                            zoom = (zoom - 0.25f).coerceIn(fr, 6f)
                            pan = Offset.Zero
                            userZoomed = true
                            openMenu = ""
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("➕ تكبير") },
                        onClick = {
                            zoom = (zoom + 0.25f).coerceAtMost(6f)
                            pan = Offset.Zero
                            userZoomed = true
                            openMenu = ""
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("الحجم الأصلي (١٠٠٪)") },
                        onClick = { zoom = 1f; pan = Offset.Zero; userZoomed = true; openMenu = "" }
                    )
                    DropdownMenuItem(
                        text = { Text("ملاءمة كاملة (كل الصورة)") },
                        onClick = {
                            val bm = bmp
                            if (bm != null) {
                                zoom = fitRatioOf(
                                    areaPx.width.toFloat(),
                                    areaPx.height.toFloat(),
                                    bm.width,
                                    bm.height
                                )
                                pan = Offset.Zero
                            }
                            userZoomed = true
                            openMenu = ""
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text((if (autoFit) "✓ " else "") + "وضع تلقائي: الصورة كلها ظاهرة")
                        },
                        onClick = {
                            val next = !autoFit
                            settings.click()
                            settings.setPhotoAutoFit(next)
                            userZoomed = false
                            val bm = bmp
                            if (bm != null && areaPx.width > 0 && areaPx.height > 0) {
                                zoom = if (next) fitRatioOf(
                                    areaPx.width.toFloat(),
                                    areaPx.height.toFloat(),
                                    bm.width,
                                    bm.height
                                ) else 1f
                                pan = Offset.Zero
                            }
                            openMenu = ""
                        }
                    )
                }
            }

            EditIconBtn("↶") {
                if (pending.isNotEmpty()) {
                    pending = pending.dropLast(1)
                    pendingSeq++
                } else if (strokes.isNotEmpty()) {
                    val lastIdx = strokes.size - 1
                    strokes = strokes.dropLast(1)
                    val m = lineMarks.lastOrNull()
                    if (m != null && m.first == lastIdx) {
                        lineTop = m.second
                        lineCursorX = m.third
                        lineMarks = lineMarks.dropLast(1)
                    }
                }
            }
            EditIconBtn("🗑") {
                strokes = emptyList()
                current = emptyList()
                resetLines()
            }
            EditIconBtn("↺") {
                val orig = Images.load(block.imagePath, 2400)
                if (orig != null) {
                    bmp = orig
                    strokes = emptyList()
                    current = emptyList()
                    zoom = 1f
                    pan = Offset.Zero
                    userZoomed = false
                    applyFitIfAuto(orig)
                    cropA = null
                    cropB = null
                    resetLines()
                    mode = "draw"
                    edited = true
                    ToastCompat.show(context, "رجعت للصورة الأصلية")
                }
            }
        }
    }
}
