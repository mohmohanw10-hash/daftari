package com.daftari.app

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** ٥٫٣٥: تعديل صورة في الملاحظة — تكبير، قص، تدوير، ورسم بأقلام مختلفة السمك والألوان. */
@Composable
fun V535ImageEditScreen(
    block: Block,
    onClose: () -> Unit,
    onSaved: (path: String, strokes: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val basePath = block.imagePath

    var bmp by remember(basePath) { mutableStateOf(Images.load(basePath, 2400)) }
    var strokes by remember(block.id) { mutableStateOf(Ink.parse(block.annotation)) }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var color by remember { mutableStateOf(Ink.colors.first()) }
    var thick by remember { mutableStateOf(2) }
    var mode by remember { mutableStateOf("draw") }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var cropA by remember { mutableStateOf<Offset?>(null) }
    var cropB by remember { mutableStateOf<Offset?>(null) }
    var busy by remember { mutableStateOf(false) }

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

    val ratio = b.width.toFloat() / b.height.toFloat().coerceAtLeast(1f)

    fun rotate(cw: Boolean) {
        if (busy) return
        val src = bmp ?: return
        val m = Matrix()
        m.postRotate(if (cw) 90f else -90f)
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        bmp = out
        val turns = if (cw) 1 else 3
        strokes = strokes.map { V535Ink.rotateStroke(it, turns) }
        zoom = 1f
        pan = Offset.Zero
        cropA = null
        cropB = null
        mode = "draw"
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
        zoom = 1f
        pan = Offset.Zero
        mode = "draw"
        ToastCompat.show(context, "اتقصّت الصورة")
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                "تعديل الصورة",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            TextButton(onClick = {
                if (busy) return@TextButton
                val src = bmp ?: return@TextButton
                if (strokes.isEmpty() && block.annotatedPath.isBlank()) {
                    ToastCompat.show(context, "مفيش تعديل — اعمل خط أو قص أو دوّر")
                    return@TextButton
                }
                busy = true
                val enc = Ink.encode(strokes)
                scope.launch {
                    val out = withContext(Dispatchers.IO) {
                        try {
                            val done = V535Ink.bakeBitmap(src, strokes)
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
                        onSaved(out.absolutePath, enc)
                        ToastCompat.show(context, "اتحفظت نسخة جديدة والأصل زي ما هو")
                    }
                }
            }) { Text(if (busy) "بيحفظ…" else "💾 حفظ") }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(selected = mode == "draw", onClick = { mode = "draw" }, label = { Text("✏️ رسم") })
            FilterChip(selected = mode == "move", onClick = { mode = "move" }, label = { Text("✋ تحريك") })
            FilterChip(selected = mode == "crop", onClick = {
                mode = "crop"
                cropA = null
                cropB = null
                ToastCompat.show(context, "اسحب بإصبعك على الصورة تحدد منطقة القص")
            }, label = { Text("✂️ قص") })
            TextButton(onClick = { rotate(false) }) { Text("↺ تدوير") }
            TextButton(onClick = { rotate(true) }) { Text("↻ تدوير") }
            if (mode == "crop") {
                TextButton(onClick = { applyCrop() }) { Text("✓ طبّق القص") }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp)
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .align(Alignment.Center)
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = pan.x,
                        translationY = pan.y
                    )
                    .background(Color.Black, RoundedCornerShape(8.dp))
                    .then(
                        if (mode == "move") {
                            Modifier.pointerInput(Unit) {
                                detectTransformGestures { _, panChange, zoomChange, _ ->
                                    zoom = (zoom * zoomChange).coerceIn(1f, 6f)
                                    pan = Offset(pan.x + panChange.x, pan.y + panChange.y)
                                }
                            }
                        } else Modifier
                    )
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (mode == "draw") {
                                Modifier.pointerInput(color, thick) {
                                    fun norm(p: Offset) = Offset(
                                        (p.x / size.width.toFloat()).coerceIn(0f, 1f),
                                        (p.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    )
                                    detectDragGestures(
                                        onDragStart = { p -> current = listOf(norm(p)) },
                                        onDragEnd = {
                                            if (current.isNotEmpty()) {
                                                val base = InkStroke(current, color)
                                                val extra = ArrayList<InkStroke>()
                                                extra.add(base)
                                                for (k in 1 until thick) {
                                                    val d = 0.0035f * k
                                                    val shifted = current.map { p ->
                                                        Offset((p.x + d).coerceIn(0f, 1f), (p.y + d).coerceIn(0f, 1f))
                                                    }
                                                    extra.add(InkStroke(shifted, color))
                                                }
                                                strokes = strokes + extra
                                                current = emptyList()
                                            }
                                        },
                                        onDragCancel = { current = emptyList() },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            current = current + norm(change.position)
                                        }
                                    )
                                }
                            } else if (mode == "crop") {
                                Modifier.pointerInput(Unit) {
                                    fun norm(p: Offset) = Offset(
                                        (p.x / size.width.toFloat()).coerceIn(0f, 1f),
                                        (p.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    )
                                    detectDragGestures(
                                        onDragStart = { p ->
                                            cropA = norm(p)
                                            cropB = cropA
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            cropB = norm(change.position)
                                        }
                                    )
                                }
                            } else Modifier
                        )
                ) {
                    drawImage(
                        bmp!!.asImageBitmap(),
                        dstSize = androidx.compose.ui.unit.IntSize(
                            size.width.toInt().coerceAtLeast(1),
                            size.height.toInt().coerceAtLeast(1)
                        )
                    )
                    if (mode != "crop") {
                        drawInk(strokes + listOf(InkStroke(current, color)), 5f * thick)
                    } else {
                        val a = cropA
                        val c = cropB
                        if (a != null && c != null) {
                            val left = minOf(a.x, c.x) * size.width
                            val right = maxOf(a.x, c.x) * size.width
                            val top = minOf(a.y, c.y) * size.height
                            val bottom = maxOf(a.y, c.y) * size.height
                            drawRect(
                                color = Color.Black.copy(alpha = 0.4f),
                                topLeft = Offset(0f, 0f),
                                size = androidx.compose.ui.geometry.Size(size.width, top)
                            )
                            drawRect(
                                color = Color.Black.copy(alpha = 0.4f),
                                topLeft = Offset(0f, bottom),
                                size = androidx.compose.ui.geometry.Size(size.width, size.height - bottom)
                            )
                            drawRect(
                                color = Color.Black.copy(alpha = 0.4f),
                                topLeft = Offset(0f, top),
                                size = androidx.compose.ui.geometry.Size(left, bottom - top)
                            )
                            drawRect(
                                color = Color.Black.copy(alpha = 0.4f),
                                topLeft = Offset(right, top),
                                size = androidx.compose.ui.geometry.Size(size.width - right, bottom - top)
                            )
                            drawRect(
                                color = Color(0xFF8CFFD0),
                                topLeft = Offset(left, top),
                                size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f)
                            )
                        }
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f); if (zoom == 1f) pan = Offset.Zero }) { Text("➖") }
            Text(String.format("%.1f", zoom) + "×", style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(6f) }) { Text("➕") }
            TextButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("الحجم الأصلي") }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("القلم:", style = MaterialTheme.typography.labelSmall)
            FilterChip(selected = thick == 1, onClick = { thick = 1 }, label = { Text("رفيع") })
            FilterChip(selected = thick == 2, onClick = { thick = 2 }, label = { Text("وسط") })
            FilterChip(selected = thick == 3, onClick = { thick = 3 }, label = { Text("سميك") })
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (c in Ink.colors) {
                Surface(
                    shape = CircleShape,
                    color = Color(c),
                    modifier = Modifier
                        .size(30.dp)
                        .clickable {
                            color = c
                            if (mode != "draw") mode = "draw"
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

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(onClick = {
                if (strokes.isNotEmpty()) strokes = strokes.dropLast(if (thick > 1) thick else 1)
            }) { Text("↶ تراجع") }
            TextButton(onClick = {
                strokes = emptyList()
                current = emptyList()
            }) { Text("امسح الرسم") }
            TextButton(onClick = {
                val orig = Images.load(basePath, 2400)
                if (orig != null) {
                    bmp = orig
                    strokes = emptyList()
                    current = emptyList()
                    zoom = 1f
                    pan = Offset.Zero
                    ToastCompat.show(context, "رجعت للصورة الأصلية")
                }
            }) { Text("رجّع الأصل") }
        }
    }
}
