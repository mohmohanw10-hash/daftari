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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * الكتابة والرسم على الصور المرفوعة في الملاحظات.
 * الأصل ما بيتلمسش: بنطلّع نسخة جديدة (PNG) فيها الرسم فوق الصورة.
 */
object ImageAnnotate {

    fun shotsDir(ctx: Context): File = File(ctx.filesDir, "images").apply { mkdirs() }

    /** يحفظ نسخة عليها الرسم ويرجّع مسارها. */
    fun bake(ctx: Context, basePath: String, strokes: String, name: String = "annotation"): File? {
        if (basePath.isBlank()) return null
        val base = Images.load(basePath, 3200) ?: return null
        val ink = Ink.parse(strokes)
        return try {
            val w = base.width
            val h = base.height
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(out)
            canvas.drawBitmap(base, 0f, 0f, null)
            val penWidth = (w / 170f).coerceAtLeast(3f)
            for (s in ink) {
                if (s.points.isEmpty()) continue
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = s.color
                    style = AndroidPaint.Style.STROKE
                    strokeWidth = penWidth
                    strokeCap = AndroidPaint.Cap.ROUND
                    strokeJoin = AndroidPaint.Join.ROUND
                }
                if (s.points.size == 1) {
                    canvas.drawCircle(s.points[0].x * w, s.points[0].y * h, penWidth / 2f, paint)
                    continue
                }
                val path = AndroidPath()
                path.moveTo(s.points[0].x * w, s.points[0].y * h)
                for (i in 1 until s.points.size) {
                    path.lineTo(s.points[i].x * w, s.points[i].y * h)
                }
                canvas.drawPath(path, paint)
            }
            val f = File(shotsDir(ctx), "note-$name-" + System.currentTimeMillis() + ".png")
            FileOutputStream(f).use { out.compress(Bitmap.CompressFormat.PNG, 95, it) }
            out.recycle()
            base.recycle()
            f
        } catch (e: Exception) {
            null
        }
    }
}

/** شاشة تعديل الصورة: رسم وكتابة بالقلم مع اختيار لون وتراجع. */
@Composable
fun ImageAnnotateScreen(
    block: Block,
    onClose: () -> Unit,
    onSaved: (path: String, strokes: String) -> Unit
) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val basePath = block.imagePath
    val bitmap = remember(basePath) { Images.load(basePath, 2400) }

    var strokes by remember(block.id) { mutableStateOf(Ink.parse(block.annotation)) }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var color by remember { mutableStateOf(Ink.colors.first()) }
    var busy by remember { mutableStateOf(false) }

    if (bitmap == null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text("الصورة مش موجودة على الجهاز", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onClose) { Text("رجوع") }
        }
        return
    }

    val ratio = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                "اكتب أو ارسم على الصورة",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            TextButton(onClick = {
                if (strokes.isEmpty()) {
                    ToastCompat.show(context, "مفيش رسم — اعمل خط الأول")
                    return@TextButton
                }
                busy = true
                scope.launch {
                    val out = withContext(Dispatchers.IO) {
                        ImageAnnotate.bake(context, basePath, Ink.encode(strokes), block.id.take(6))
                    }
                    busy = false
                    if (out == null) {
                        ToastCompat.show(context, "مش قادر أحفظ النسخة المعدّلة")
                    } else {
                        onSaved(out.absolutePath, Ink.encode(strokes))
                        ToastCompat.show(context, "اتحفظت نسخة جديدة والاصل زي ما هو")
                    }
                }
            }) { Text(if (busy) "بيحفظ…" else "حفظ") }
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
                    .background(Color.Black, RoundedCornerShape(8.dp))
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            fun norm(p: Offset) = Offset(
                                (p.x / size.width.toFloat()).coerceIn(0f, 1f),
                                (p.y / size.height.toFloat()).coerceIn(0f, 1f)
                            )
                            detectDragGestures(
                                onDragStart = { p -> current = listOf(norm(p)) },
                                onDragEnd = {
                                    if (current.isNotEmpty()) {
                                        strokes = strokes + InkStroke(current, color)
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
                ) {
                    drawImage(
                        bitmap.asImageBitmap(),
                        dstSize = androidx.compose.ui.unit.IntSize(
                            size.width.toInt().coerceAtLeast(1),
                            size.height.toInt().coerceAtLeast(1)
                        )
                    )
                    drawInk(strokes + listOf(InkStroke(current, color)), 5f)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(onClick = {
                if (strokes.isNotEmpty()) strokes = strokes.dropLast(1)
            }) { Text("↶ تراجع") }
            TextButton(onClick = {
                strokes = emptyList()
                current = emptyList()
            }) { Text("امسح الكل") }
            if (block.annotatedPath.isNotBlank()) {
                TextButton(onClick = {
                    strokes = emptyList()
                    current = emptyList()
                    onSaved("", "")
                    ToastCompat.show(context, "رجعت للصورة الأصلية")
                }) { Text("رجّع الأصل") }
            }
        }
    }
}

/** صورة جوه الملاحظة مع زر تعديل. */
/** ٥٫٥٧: وصف الصورة — نص عادي فوق الصورة مباشرة (أو تحتها)، يتعدّل بالضغط عليه لو المحرر في وضع التعديل. */
@Composable
private fun ImageCaptionView(
    block: Block,
    editable: Boolean,
    onChange: (String) -> Unit
) {
    if (!editable) {
        Text(
            block.caption,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp)
        )
        return
    }
    // ٥٫٥٧: حقل نص عادي من غير إطار (زي نص الملاحظة) — يتعدّل في مكانه فوق الصورة
    var tv by remember(block.id) { mutableStateOf(TextFieldValue(block.caption)) }
    LaunchedEffect(block.caption) {
        if (tv.text != block.caption) tv = TextFieldValue(block.caption)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        if (tv.text.isBlank()) {
            Text(
                "وصف الصورة (اختياري)",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)
            )
        }
        BasicTextField(
            value = tv,
            onValueChange = { v ->
                tv = v
                onChange(v.text)
            },
            textStyle = dirTextStyle(tv.text).copy(
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .keepInViewOnFocus()
                .fillMaxWidth()
        )
    }
}

@Composable
fun AnnotatedImageBlockView(
    block: Block,
    onAnnotate: () -> Unit,
    onExtractText: () -> Unit = {},
    onRemove: () -> Unit,
    onSaveOcr: (String) -> Unit = {},
    captionEditable: Boolean = false,
    onCaptionChange: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var editingOcr by remember(block.id) { mutableStateOf(false) }
    var ocrDraft by remember(block.id, block.ocrText) { mutableStateOf(block.ocrText) }
    // ٥٫٥٧: الوصف يفضل ظاهر وهو بيتعدّل حتى لو اتمسح كله (يختفي بس لما تقفل الملاحظة)
    var captionOpen by remember(block.id) { mutableStateOf(block.caption.isNotBlank()) }
    LaunchedEffect(block.caption) {
        if (block.caption.isNotBlank()) captionOpen = true
    }

    ElevatedCard(
        modifier = Modifier.padding(vertical = 4.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(2.dp)) {
            // ٥٫٥٦: وصف الصورة ملزوق بيها — فوقها (أو تحتها) مباشرة، ويتعدّل من محرر الملاحظة
            if (captionOpen && !block.captionBelow) {
                ImageCaptionView(block, captionEditable, onCaptionChange)
            }
            NoteImageFull(block)
            if (captionOpen && block.captionBelow) {
                ImageCaptionView(block, captionEditable, onCaptionChange)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (block.annotatedPath.isNotBlank()) "✍ " else "🖼 ") +
                        block.imageName.ifBlank { "صورة" },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onAnnotate) { Text("✏️ تعديل") }
                TextButton(onClick = onExtractText) { Text("🔤 نص") }
                TextButton(onClick = {
                    val f = File(if (block.annotatedPath.isNotBlank()) block.annotatedPath else block.imagePath)
                    if (f.exists()) {
                        Exporter.shareFile(context, f, "image/*", "مشاركة الصورة")
                    } else {
                        ToastCompat.show(context, "الملف مش موجود")
                    }
                }) { Text("مشاركة") }
                TextButton(onClick = onRemove) { Text("حذف") }
            }
            // ٥٫٢٣: «نص الصورة» — القراءة التلقائية (أو زر 🔤 نص) + تعديل ونسخ
            val ocrBusy = AutoOcr.running[block.id]
            if (ocrBusy != null) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = if (ocrBusy > 0) (ocrBusy.toFloat() / 100f).coerceIn(0f, 1f) else 0f,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    if (ocrBusy > 0) "بيقرأ نص الصورة… $ocrBusy%" else "بيقرأ نص الصورة…",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            if (block.ocrText.isNotBlank() || editingOcr) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "نص الصورة",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (!editingOcr) {
                        TextButton(onClick = {
                            ocrDraft = block.ocrText
                            editingOcr = true
                        }) { Text("تعديل") }
                        TextButton(onClick = {
                            Exporter.copy(context, block.ocrText)
                            ToastCompat.show(context, "نص الصورة اتنسخ")
                        }) { Text("نسخ") }
                    }
                }
                if (editingOcr) {
                    OutlinedTextField(
                        value = ocrDraft,
                        onValueChange = { ocrDraft = it },
                        label = { Text("نص الصورة") },
                        minLines = 2,
                        maxLines = 10,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Row {
                        TextButton(onClick = {
                            onSaveOcr(ocrDraft.trim())
                            editingOcr = false
                            ToastCompat.show(context, "نص الصورة اتحفظ")
                        }) { Text("حفظ") }
                        TextButton(onClick = {
                            editingOcr = false
                            ocrDraft = block.ocrText
                        }) { Text("إلغاء") }
                    }
                } else {
                    Text(
                        block.ocrText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp)
                    )
                }
            }
        }
    }
}


/** ٥٫٥٣ + ٥٫٥٤: صورة الملاحظة بعرض الملاحظة كامل (هامش ١dp بس) فتبان أكبر وأطول، والضغط عليها يفتحها بملء الشاشة. */
@Composable
fun NoteImageFull(block: Block) {
    val shown = if (block.annotatedPath.isNotBlank()) block.annotatedPath else block.imagePath
    val bitmap = remember(shown, block.annotatedPath) { Images.loadFor(block, 1400) }
    var full by remember { mutableStateOf(false) }
    if (bitmap == null) {
        Text("الصورة مش موجودة على الجهاز", style = MaterialTheme.typography.bodySmall)
        return
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f))
                .background(Color.Black, RoundedCornerShape(4.dp))
                .clickable { full = true }
        ) {
            drawImage(
                bitmap.asImageBitmap(),
                dstSize = androidx.compose.ui.unit.IntSize(
                    size.width.toInt().coerceAtLeast(1),
                    size.height.toInt().coerceAtLeast(1)
                )
            )
        }
    }
    if (full) {
        Dialog(
            onDismissRequest = { full = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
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
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { full = false },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = block.imageName,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                    contentScale = ContentScale.Fit
                )
                Surface(
                    shape = CircleShape,
                    color = Color(0x99000000),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(36.dp)
                        .clickable { full = false }
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("✕", color = Color.White, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}
