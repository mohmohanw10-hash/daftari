package com.daftari.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** توقيع على صفحة PDF: الصفحة بتترسم كصورة، تمضي بالقلم، والتوقيع بيتطبع على نسخة جديدة. */
object PdfSign {

    /** بيرسم صفحة من الـPDF كـBitmap. */
    fun renderPage(ctx: Context, pdf: File, index: Int, maxWidth: Int = 1400): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val safe = index.coerceIn(0, renderer.pageCount - 1)
            val page = renderer.openPage(safe)
            val scale = maxWidth.toFloat() / page.width
            val w = maxWidth.coerceAtLeast(200)
            val h = (page.height * scale).toInt().coerceAtLeast(200)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            bitmap
        } catch (e: Exception) {
            null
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

    fun pageCount(pdf: File): Int {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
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

    /** بيرسم الخطوط فوق صورة الصفحة وبيرجّع صورة جديدة. */
    fun compose(base: Bitmap, strokes: List<List<Offset>>, scale: Float): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 4.5f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true
        }
        for (line in strokes) {
            if (line.size < 2) {
                if (line.size == 1) {
                    val p = line[0]
                    canvas.drawCircle(p.x * scale, p.y * scale, 2.2f * scale, paint)
                }
                continue
            }
            val path = android.graphics.Path()
            path.moveTo(line[0].x * scale, line[0].y * scale)
            for (i in 1 until line.size) path.lineTo(line[i].x * scale, line[i].y * scale)
            canvas.drawPath(path, paint)
        }
        return out
    }

    /** يحفظ نسخة PDF جديدة فيها الصفحة الموقّعة (الصفحة بتتحوّل صورة بالكامل). */
    fun stamp(ctx: Context, source: File, pageIndex: Int, composed: Bitmap): File? {
        return try {
            com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ctx.applicationContext)
            val dir = File(ctx.filesDir, "signed").apply { mkdirs() }
            val png = File(dir, "sign-" + System.currentTimeMillis() + ".png")
            png.outputStream().use { out ->
                composed.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val doc = com.tom_roush.pdfbox.pdmodel.PDDocument.load(source)
            try {
                val page = doc.getPage(pageIndex.coerceIn(0, doc.numberOfPages - 1))
                val image = com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
                    .createFromFile(png.absolutePath, doc)
                val box = page.mediaBox
                val cs = com.tom_roush.pdfbox.pdmodel.PDPageContentStream(
                    doc,
                    page,
                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                )
                cs.drawImage(image, 0f, 0f, box.width, box.height)
                cs.close()
                val out = File(dir, "signed-" + System.currentTimeMillis() + ".pdf")
                doc.save(out)
                out
            } finally {
                try {
                    doc.close()
                } catch (e: Exception) {
                }
                png.delete()
            }
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
fun PdfSignPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var pdf by remember { mutableStateOf<File?>(null) }
    var pageCount by remember { mutableStateOf(0) }
    var pageIndex by remember { mutableStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun loadPage(file: File, index: Int) {
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) { PdfSign.renderPage(context, file, index) }
            pageBitmap = bitmap
            strokes = emptyList()
            current = emptyList()
            pageIndex = index
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = ""
            val file = withContext(Dispatchers.IO) {
                try {
                    val target = File(File(context.cacheDir, "pdfs").apply { mkdirs() }, "src-" + System.currentTimeMillis() + ".pdf")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { out -> input.copyTo(out) }
                    }
                    target
                } catch (e: Exception) {
                    null
                }
            }
            if (file == null) {
                message = "مقدرتش أقرا الملف"
                return@launch
            }
            pdf = file
            val count = withContext(Dispatchers.IO) { PdfSign.pageCount(file) }
            pageCount = count
            if (count <= 0) {
                message = "الملف مش PDF سليم"
                return@launch
            }
            loadPage(file, 0)
        }
    }

    ExtraScroll {
        ExtraTitle("توقيع على PDF", "افتح صفحة من ملف PDF، امضي بإصبعك أو بالقلم، واحفظ نسخة موقّعة")

        ExtraSection("الملف") {
            TextButton(onClick = {
                settings.click()
                picker.launch("application/pdf")
            }) { Text("＋ اختار PDF") }
            val file = pdf
            if (file != null) {
                Text(file.name, style = MaterialTheme.typography.labelSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        settings.click()
                        if (pageIndex > 0) loadPage(file, pageIndex - 1)
                    }) { Text("◀ صفحة") }
                    Text("${pageIndex + 1} من $pageCount", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        settings.click()
                        if (pageIndex < pageCount - 1) loadPage(file, pageIndex + 1)
                    }) { Text("صفحة ▶") }
                }
            } else {
                Text("اختار ملف الأول", style = MaterialTheme.typography.labelSmall)
            }
        }

        val bitmap = pageBitmap
        if (bitmap != null) {
            val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
            ExtraSection("امضي على الصفحة") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                        .background(ComposeColor.White)
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ComposeCanvas(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .pointerInput(pageIndex) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        current = listOf(Offset(start.x, start.y))
                                    },
                                    onDrag = { change, _ ->
                                        current = current + Offset(change.position.x, change.position.y)
                                        change.consume()
                                    },
                                    onDragEnd = {
                                        if (current.isNotEmpty()) {
                                            strokes = strokes + listOf(current)
                                            current = emptyList()
                                        }
                                    }
                                )
                            }
                    ) {
                        for (line in strokes) {
                            if (line.size < 2) continue
                            val path = androidx.compose.ui.graphics.Path()
                            path.moveTo(line[0].x, line[0].y)
                            for (i in 1 until line.size) path.lineTo(line[i].x, line[i].y)
                            drawPath(
                                path,
                                color = ComposeColor.Black,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = 3.2f,
                                    cap = StrokeCap.Round
                                )
                            )
                        }
                        if (current.size >= 2) {
                            val path = androidx.compose.ui.graphics.Path()
                            path.moveTo(current[0].x, current[0].y)
                            for (i in 1 until current.size) path.lineTo(current[i].x, current[i].y)
                            drawPath(
                                path,
                                color = ComposeColor.Black,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = 3.2f,
                                    cap = StrokeCap.Round
                                )
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row {
                    TextButton(onClick = {
                        settings.click()
                        if (strokes.isNotEmpty()) strokes = strokes.dropLast(1)
                    }) { Text("تراجع") }
                    TextButton(onClick = {
                        settings.click()
                        strokes = emptyList()
                        current = emptyList()
                    }) { Text("مسح") }
                }
                if (message.isNotBlank()) {
                    Text(message, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = {
                    val file = pdf
                    if (busy || file == null) return@TextButton
                    settings.click()
                    busy = true
                    message = ""
                    val index = pageIndex
                    val lines = strokes
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val full = PdfSign.renderPage(context, file, index, 1600) ?: return@withContext null
                            val scale = full.width.toFloat() / bitmap.width.toFloat()
                            val composed = PdfSign.compose(full, lines, scale)
                            PdfSign.stamp(context, file, index, composed)
                        }
                        busy = false
                        if (result == null) {
                            message = "مقدرتش أحفظ النسخة الموقّعة"
                        } else {
                            message = "اتحفظت: " + result.name
                            try {
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    context.packageName + ".fileprovider",
                                    result
                                )
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "application/pdf")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                            }
                        }
                    }
                }) { Text(if (busy) "بيحفظ…" else "احفظ نسخة موقّعة") }
            }
        }

        ExtraNote("التوقيع بيترسم فوق الصفحة كصورة، فالصفحة اللي تمضيها بتتحول صورة جوه الملف الجديد (النص فيها ما بيتعدلش بعد كده).")
    }
}
