@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.daftari.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/** خط قلم واحد: نقاط بنسبة من مساحة الرسم (٠..١) ولون وسمك ونوع القلم (pen / marker / highlighter). */
data class InkStroke(
    val points: List<Offset>,
    val color: Int,
    val width: Float = 4f,
    val kind: String = "pen"
)

/**
 * تخزين الرسم نصيًا جوه JSON الملاحظة:
 * كل خط «لون:س,ص;س,ص» والخطوط مفصولة بـ |.
 */
object Ink {

    const val DEFAULT_COLOR = 0xFF1B2A22.toInt()

    val colors: List<Int> = listOf(
        0xFF1B2A22.toInt(),
        0xFFC0392B.toInt(),
        0xFF1F6FB2.toInt(),
        0xFF17754F.toInt(),
        0xFFE0A800.toInt(),
        0xFF8E44AD.toInt()
    )

    // ٥٫٣٦: نوع الورقة (فاضية أو مسطرة) محفوظ في أول الرسم
    const val PAPER_BLANK = "blank"
    const val PAPER_LINED = "lined"

    fun paperOf(raw: String): String {
        if (!raw.startsWith("P=")) return PAPER_BLANK
        val cut = raw.indexOf('¶')
        return if (cut > 2) raw.substring(2, cut) else PAPER_BLANK
    }

    private fun body(raw: String): String {
        if (!raw.startsWith("P=")) return raw
        val cut = raw.indexOf('¶')
        return if (cut >= 0) raw.substring(cut + 1) else raw
    }

    fun parse(raw: String): List<InkStroke> {
        val text = body(raw)
        if (text.isBlank()) return emptyList()
        val out = ArrayList<InkStroke>()
        for (chunk in text.split('|')) {
            if (chunk.isBlank()) continue
            val cut = chunk.indexOf(':')
            if (cut <= 0) continue
            val head = chunk.substring(0, cut).split('~')
            val color = head.getOrNull(0)?.toLongOrNull(16)?.toInt() ?: DEFAULT_COLOR
            val width = head.getOrNull(1)?.toFloatOrNull() ?: 4f
            val kind = head.getOrNull(2) ?: "pen"
            val points = ArrayList<Offset>()
            for (pair in chunk.substring(cut + 1).split(';')) {
                if (pair.isBlank()) continue
                val xy = pair.split(',')
                if (xy.size < 2) continue
                val x = xy[0].toFloatOrNull() ?: continue
                val y = xy[1].toFloatOrNull() ?: continue
                points.add(Offset(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)))
            }
            if (points.isNotEmpty()) out.add(InkStroke(points, color, width, kind))
        }
        return out
    }

    fun encode(strokes: List<InkStroke>, paper: String = PAPER_BLANK): String {
        val parts = ArrayList<String>(strokes.size)
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val pts = StringBuilder()
            for ((i, p) in s.points.withIndex()) {
                if (i > 0) pts.append(';')
                pts.append(String.format(Locale.US, "%.4f,%.4f", p.x, p.y))
            }
            parts.add(Integer.toHexString(s.color) + "~" + s.width + "~" + s.kind + ":" + pts)
        }
        val paperMark = if (paper == PAPER_LINED) "P=lined¶" else ""
        return paperMark + parts.joinToString("|")
    }

    /** يحوّل الرسم لصورة PNG (للتصدير والمشاركة). */
    fun png(
        ctx: Context,
        raw: String,
        width: Int = 1000,
        height: Int = 700,
        background: Int = 0xFFFFFFFF.toInt()
    ): File? {
        val strokes = parse(raw)
        if (strokes.isEmpty()) return null
        return try {
            val w = width.coerceIn(80, 4000)
            val h = height.coerceIn(60, 4000)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            canvas.drawColor(background)
            val penWidth = (w / 120f).coerceAtLeast(3f)
            for (s in strokes) {
                val mult = when (s.kind) { "marker" -> 1.9f; "highlighter" -> 2.8f; else -> 1f }
                val alpha = when (s.kind) { "highlighter" -> 90; "marker" -> 235; else -> 255 }
                val sw = penWidth * (s.width / 4f) * mult
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = s.color
                    this.alpha = alpha
                    style = AndroidPaint.Style.STROKE
                    strokeWidth = sw
                    strokeCap = AndroidPaint.Cap.ROUND
                    strokeJoin = AndroidPaint.Join.ROUND
                }
                if (s.points.size == 1) {
                    canvas.drawCircle(s.points[0].x * w, s.points[0].y * h, sw / 2f, paint)
                    continue
                }
                val path = AndroidPath()
                path.moveTo(s.points[0].x * w, s.points[0].y * h)
                for (i in 1 until s.points.size) {
                    path.lineTo(s.points[i].x * w, s.points[i].y * h)
                }
                canvas.drawPath(path, paint)
            }
            val dir = File(ImageAnnotate.shotsDir(ctx), "ink").apply { mkdirs() }
            val out = File(dir, "ink-" + System.currentTimeMillis() + ".png")
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            out
        } catch (e: Exception) {
            null
        }
    }
}

/** ٥٫٣٦: خطوط الورقة المسطرة. */
fun DrawScope.drawLinedPaper(lineColor: Color = Color(0xFFB9C7D6), step: Float = 52f) {
    var y = step
    while (y < size.height) {
        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
        y += step
    }
}

/** بيرسم الخطوط جوه أي Canvas بـ Compose (لكل خط سمكه ونوعه) — بمنحنيات ناعمة. */
fun DrawScope.drawInk(strokes: List<InkStroke>, widthPx: Float) {
    for (s in strokes) {
        if (s.points.isEmpty()) continue
        val mult = when (s.kind) { "marker" -> 1.9f; "highlighter" -> 2.8f; else -> 1f }
        val alpha = when (s.kind) { "highlighter" -> 0.38f; "marker" -> 0.92f; else -> 1f }
        val color = Color(s.color).copy(alpha = alpha)
        val sw = widthPx * (s.width / 4f) * mult
        if (s.points.size == 1) {
            drawCircle(
                color = color,
                radius = sw / 2f,
                center = Offset(s.points[0].x * size.width, s.points[0].y * size.height)
            )
            continue
        }
        val pts = s.points.map { Offset(it.x * size.width, it.y * size.height) }
        if (pts.size == 2) {
            drawLine(color, pts[0], pts[1], strokeWidth = sw, cap = StrokeCap.Round)
            continue
        }
        val path = Path()
        path.moveTo(pts[0].x, pts[0].y)
        var i = 1
        while (i < pts.size - 1) {
            val mid = Offset((pts[i].x + pts[i + 1].x) / 2f, (pts[i].y + pts[i + 1].y) / 2f)
            path.quadraticBezierTo(pts[i].x, pts[i].y, mid.x, mid.y)
            i++
        }
        path.lineTo(pts[pts.size - 1].x, pts[pts.size - 1].y)
        drawPath(path, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** مقطع «رسم بالقلم» جوه الملاحظة. */
@Composable
fun InkBlockView(block: Block, onEdit: () -> Unit, onRemove: () -> Unit) {
    val strokes = remember(block.inkData) { Ink.parse(block.inkData) }
    val lined = remember(block.inkData) { Ink.paperOf(block.inkData) == Ink.PAPER_LINED }
    ElevatedCard(
        modifier = Modifier.padding(vertical = 4.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(8.dp)) {
            if (strokes.isEmpty()) {
                Text("رسمة فاضية — اضغط تعديل وارسم", style = MaterialTheme.typography.bodySmall)
            } else {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                ) {
                    if (lined) drawLinedPaper()
                    drawInk(strokes, 4f)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "✍ سكتش",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onEdit) { Text("تعديل") }
                TextButton(onClick = onRemove) { Text("حذف") }
            }
        }
    }
}

/** شاشة السكتش (٥٫٤٠): صفحة واسعة تقريبًا ملء الشاشة + زر ✕ صغير فوق + قلم/ماركر/هايلايت + سمك وألوان + تراجع ومسح + تكبير حتى ٥٠٠٪ على النقطة اللي تحت صباعك + تحريك بالإصبع. */
@Composable
fun InkEditorDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {

    var strokes by remember { mutableStateOf(Ink.parse(initial)) }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var color by remember { mutableStateOf(Ink.DEFAULT_COLOR) }
    var paper by remember { mutableStateOf(Ink.paperOf(initial)) }
    var kind by remember { mutableStateOf("pen") }
    var width by remember { mutableStateOf(4f) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var moveMode by remember { mutableStateOf(false) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampPan(z: Float, p: Offset): Offset {
        if (z <= 1.001f || viewSize.width <= 0 || viewSize.height <= 0) return Offset.Zero
        val w = viewSize.width.toFloat()
        val h = viewSize.height.toFloat()
        return Offset(
            p.x.coerceIn(-(z - 1f) * w, 0f),
            p.y.coerceIn(-(z - 1f) * h, 0f)
        )
    }

    fun zoomTo(rawZ: Float) {
        val nz = rawZ.coerceIn(1f, 5f)
        if (viewSize.width > 0 && viewSize.height > 0) {
            val center = Offset(viewSize.width / 2f, viewSize.height / 2f)
            pan = clampPan(nz, center - (center - pan) * (nz / zoom))
        } else if (nz <= 1.001f) {
            pan = Offset.Zero
        }
        zoom = nz
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // ٥٫٤٩: صفحة السكتش تاخد الشاشة كلها (من فوق لتحت) مش تلتينها — نثبّت نافذة الحوار على ملء الشاشة
        val dialogView = LocalView.current
        LaunchedEffect(Unit) {
            runCatching {
                val w = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
                w?.setLayout(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(0.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(32.dp).clickable { onDismiss() }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("✕", fontSize = 15.sp) }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("سكتش", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(30.dp).clickable { zoomTo(zoom - 0.5f) }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("−", fontSize = 16.sp) }
                    }
                    Text(
                        (zoom * 100).toInt().toString() + "%",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(30.dp).clickable { zoomTo(zoom + 0.5f) }
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("+", fontSize = 16.sp) }
                    }
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (moveMode) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable {
                            moveMode = !moveMode
                            if (moveMode) current = emptyList()
                        }
                    ) { Text("✋ تحريك", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                }

                val canvasMod = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.White, RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .onSizeChanged { viewSize = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val pointerId = down.id
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            var z = zoom
                            var p = pan
                            fun clampHere(): Offset {
                                if (z <= 1.001f) return Offset.Zero
                                return Offset(
                                    p.x.coerceIn(-(z - 1f) * w, 0f),
                                    p.y.coerceIn(-(z - 1f) * h, 0f)
                                )
                            }
                            fun toNorm(pos: Offset): Offset = Offset(
                                (((pos.x - p.x) / z) / w).coerceIn(0f, 1f),
                                (((pos.y - p.y) / z) / h).coerceIn(0f, 1f)
                            )
                            var drawing = !moveMode
                            var moved = false
                            val pts = ArrayList<Offset>()
                            if (drawing) {
                                pts.add(toNorm(down.position))
                                current = pts.toList()
                            }
                            while (true) {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    // تكبير/تحريك بإصبعين — التكبير على النقطة اللي بين الصباعين
                                    if (current.isNotEmpty()) current = emptyList()
                                    drawing = false
                                    moved = true
                                    val c0 = pressed[0]
                                    val c1 = pressed[1]
                                    if (c0.previousPressed && c1.previousPressed) {
                                        val prevDist = (c0.previousPosition - c1.previousPosition).getDistance()
                                        val newDist = (c0.position - c1.position).getDistance()
                                        val centroidPrev = (c0.previousPosition + c1.previousPosition) / 2f
                                        val centroidNow = (c0.position + c1.position) / 2f
                                        if (prevDist > 1f) {
                                            val nz = (z * (newDist / prevDist)).coerceIn(1f, 5f)
                                            p = centroidNow - (centroidPrev - p) * (nz / z)
                                            z = nz
                                        } else {
                                            p = p + (centroidNow - centroidPrev)
                                        }
                                        p = clampHere()
                                        zoom = z
                                        pan = p
                                    }
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }
                                val ch = ev.changes.firstOrNull { it.id == pointerId } ?: ev.changes.firstOrNull()
                                if (ch == null || !ch.pressed) break
                                if (drawing) {
                                    if (!moved && (ch.position - down.position).getDistance() > 8f) moved = true
                                    if (moved) {
                                        ch.historical.forEach { hst -> pts.add(toNorm(hst.position)) }
                                        pts.add(toNorm(ch.position))
                                        current = pts.toList()
                                    }
                                    ch.consume()
                                } else {
                                    // تحريك الصفحة بإصبع واحد في وضع ✋ (لما تكون مكبّرة)
                                    if (z > 1.001f) {
                                        val d = ch.position - ch.previousPosition
                                        p = Offset(p.x + d.x, p.y + d.y)
                                        p = clampHere()
                                        pan = p
                                    }
                                    ch.consume()
                                }
                            }
                            if (drawing) {
                                val k = kind
                                val wd = width
                                val col = color
                                if (pts.isNotEmpty()) {
                                    if (!moved) strokes = strokes + InkStroke(listOf(pts[0]), col, wd, k)
                                    else strokes = strokes + InkStroke(pts.toList(), col, wd, k)
                                }
                                current = emptyList()
                            }
                        }
                    }

                Canvas(canvasMod) {
                    withTransform({
                        translate(pan.x, pan.y)
                        scale(zoom, zoom, pivot = Offset.Zero)
                    }) {
                        if (paper == Ink.PAPER_LINED) drawLinedPaper()
                        val live = if (current.isNotEmpty()) listOf(InkStroke(current, color, width, kind)) else emptyList()
                        drawInk(strokes + live, 4f)
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("الورقة:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (paper == Ink.PAPER_BLANK) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { paper = Ink.PAPER_BLANK }
                    ) { Text("فاضية", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (paper == Ink.PAPER_LINED) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { paper = Ink.PAPER_LINED }
                    ) { Text("مسطرة", fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("القلم:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val kinds = listOf("pen" to "قلم", "marker" to "ماركر", "highlighter" to "هايلايت")
                    for ((k, label) in kinds) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (kind == k) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { kind = k }
                        ) { Text(label, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("السمك:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val widths = listOf(2f to "رفيع", 4f to "وسط", 7f to "سميك", 11f to "عريض")
                    for ((wv, label) in widths) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (width == wv) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { width = wv }
                        ) { Text(label, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (c in Ink.colors) {
                        Surface(
                            shape = CircleShape,
                            color = Color(c),
                            modifier = Modifier
                                .size(28.dp)
                                .clickable { color = c }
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
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        if (strokes.isNotEmpty()) strokes = strokes.dropLast(1)
                    }) { Text("↶ تراجع") }
                    TextButton(onClick = {
                        strokes = emptyList()
                        current = emptyList()
                    }) { Text("امسح الكل") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("إلغاء") }
                    TextButton(onClick = { onSave(Ink.encode(strokes, paper)) }) { Text("حفظ") }
                }
            }
        }
    }
}
