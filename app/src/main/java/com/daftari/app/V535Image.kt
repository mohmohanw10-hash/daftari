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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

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

private fun buildThickStrokes(pts: List<Offset>, col: Int, t: Int): List<InkStroke> {
    val out = ArrayList<InkStroke>()
    out.add(InkStroke(pts, col))
    for (k in 1 until t) {
        val d = 0.0035f * k
        val shifted = pts.map { p ->
            Offset((p.x + d).coerceIn(0f, 1f), (p.y + d).coerceIn(0f, 1f))
        }
        out.add(InkStroke(shifted, col))
    }
    return out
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
        modifier = Modifier.size(32.dp).clickable { onClick() }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 14.sp)
        }
    }
}

/** ٥٫٣٥ + ٥٫٥٣: تعديل صورة في الملاحظة — تكبير، قص، زر تدوير واحد (٤ زوايا)، ورسم بأقلام مختلفة السمك والألوان.
 *  كل الأدوات في صف واحد تحت، و«رجوع/تدوير/حفظ» فوق عشان أكبر مساحة للصورة. */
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
            zoom = 1f
            pan = Offset.Zero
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
        zoom = 1f
        pan = Offset.Zero
        mode = "draw"
        edited = true
        ToastCompat.show(context, "اتقصّت الصورة")
    }

    Column(Modifier.fillMaxSize()) {
        // ٥٫٥٣: شريط علوي واحد: رجوع + زر تدوير واحد (٤ زوايا) + حفظ
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                "تعديل الصورة",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(36.dp).clickable { rotate90() }
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("↻", fontSize = 18.sp)
                }
            }
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = {
                if (busy) return@TextButton
                val src = bmp ?: return@TextButton
                if (strokes.isEmpty() && !edited && !hasSaved) {
                    ToastCompat.show(context, "مفيش تعديل — اعمل خط أو قص أو دوّر")
                    return@TextButton
                }
                busy = true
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
                        // ٥٫٥٣: الرسم مطبوع جوه الصورة المحفوظة فمفيش إعادة تدوير عند الفتح تاني
                        onSaved(out.absolutePath, "")
                        ToastCompat.show(context, "اتحفظت نسخة جديدة والأصل زي ما هو")
                    }
                }
            }) { Text(if (busy) "بيحفظ…" else "💾 حفظ") }
        }

        // مساحة الصورة — محسوبة عشان تفضل جوه الشاشة مهما كان اتجاهها (رأسي أو أفقي) ومتغطيش الأدوات
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxW = maxWidth.value
            val maxH = maxHeight.value
            val r = b.width.toFloat() / b.height.toFloat().coerceAtLeast(0.0001f)
            var wv = maxW
            var hv = wv / r
            if (hv > maxH) {
                hv = maxH
                wv = hv * r
            }
            Box(
                Modifier
                    .size(wv.dp, hv.dp)
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = pan.x,
                        translationY = pan.y
                    )
                    .background(Color.Black, RoundedCornerShape(6.dp))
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
                            when (mode) {
                                "draw" -> Modifier.pointerInput(color, thick) {
                                    // ٥٫٥٣: رسم مباشر من أول لمسة + عينات تاريخية + تعبئة الفراغات = خط متصل وحساسية أعلى
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        fun norm(p: Offset) = Offset(
                                            (p.x / w).coerceIn(0f, 1f),
                                            (p.y / h).coerceIn(0f, 1f)
                                        )
                                        val pts = ArrayList<Offset>()
                                        pushDrawSample(pts, norm(down.position))
                                        current = pts.toList()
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
                                                pushDrawSample(pts, norm(hst.position))
                                            }
                                            pushDrawSample(pts, norm(ch.position))
                                            current = pts.toList()
                                            ch.consume()
                                        }
                                        if (pts.isNotEmpty()) {
                                            val col = color
                                            val t = thick
                                            strokes = strokes + buildThickStrokes(pts.toList(), col, t)
                                            edited = true
                                        }
                                        current = emptyList()
                                    }
                                }
                                "crop" -> Modifier.pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        fun norm(p: Offset) = Offset(
                                            (p.x / w).coerceIn(0f, 1f),
                                            (p.y / h).coerceIn(0f, 1f)
                                        )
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

        // ٥٫٥٣: كل الأدوات تحت في صف واحد مدمج: الوضع / السمك / اللون / الحجم + تراجع/مسح/الأصل
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                EditChip(
                    label = when (mode) {
                        "move" -> "✋ تحريك"
                        "crop" -> "✂️ قص"
                        else -> "✏️ رسم"
                    }
                ) { openMenu = if (openMenu == "mode") "" else "mode" }
                DropdownMenu(expanded = openMenu == "mode", onDismissRequest = { openMenu = "" }) {
                    DropdownMenuItem(
                        text = { Text((if (mode == "draw") "✓ " else "") + "✏️ رسم") },
                        onClick = { mode = "draw"; current = emptyList(); openMenu = "" }
                    )
                    DropdownMenuItem(
                        text = { Text((if (mode == "move") "✓ " else "") + "✋ تحريك") },
                        onClick = { mode = "move"; openMenu = "" }
                    )
                    DropdownMenuItem(
                        text = { Text((if (mode == "crop") "✓ " else "") + "✂️ قص") },
                        onClick = {
                            mode = "crop"
                            cropA = null
                            cropB = null
                            openMenu = ""
                            ToastCompat.show(context, "اسحب بإصبعك على الصورة تحدد منطقة القص")
                        }
                    )
                    if (mode == "crop") {
                        DropdownMenuItem(
                            text = { Text("✓ طبّق القص") },
                            onClick = { openMenu = ""; applyCrop() }
                        )
                    }
                }
            }

            Box {
                EditChip(
                    label = "سمك " + when (thick) {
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
                                        if (mode != "draw") mode = "draw"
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

            Box {
                EditChip(label = "حجم " + (zoom * 100).toInt() + "%") {
                    openMenu = if (openMenu == "zoom") "" else "zoom"
                }
                DropdownMenu(expanded = openMenu == "zoom", onDismissRequest = { openMenu = "" }) {
                    DropdownMenuItem(
                        text = { Text("➖ تصغير") },
                        onClick = {
                            zoom = (zoom - 0.5f).coerceAtLeast(1f)
                            if (zoom == 1f) pan = Offset.Zero
                            openMenu = ""
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("➕ تكبير") },
                        onClick = { zoom = (zoom + 0.5f).coerceAtMost(6f); openMenu = "" }
                    )
                    DropdownMenuItem(
                        text = { Text("الحجم الأصلي") },
                        onClick = { zoom = 1f; pan = Offset.Zero; openMenu = "" }
                    )
                }
            }

            EditIconBtn("↶") {
                if (strokes.isNotEmpty()) strokes = strokes.dropLast(if (thick > 1) thick else 1)
            }
            EditIconBtn("🗑") {
                strokes = emptyList()
                current = emptyList()
            }
            EditIconBtn("↺") {
                val orig = Images.load(block.imagePath, 2400)
                if (orig != null) {
                    bmp = orig
                    strokes = emptyList()
                    current = emptyList()
                    zoom = 1f
                    pan = Offset.Zero
                    cropA = null
                    cropB = null
                    mode = "draw"
                    edited = true
                    ToastCompat.show(context, "رجعت للصورة الأصلية")
                }
            }
        }
    }
}
