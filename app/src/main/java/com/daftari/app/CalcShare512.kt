package com.daftari.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

// ------------------------------------------------------------------ المشاركة

internal object ScShare {

    fun asText(doc: CalcDoc, view: List<CalcLine>): String {
        val sb = StringBuilder()
        sb.append(doc.name).append('\n')
        sb.append(CalcDocs.stamp(doc.at)).append('\n')
        sb.append('\n')
        for (l in view) {
            if (l.total) {
                sb.append("= ").append(scTapeText(l.text))
                if (l.label.isNotBlank()) sb.append("  (").append(l.label).append(')')
            } else {
                sb.append(l.op).append(' ').append(scTapeText(l.text))
                if (l.label.isNotBlank()) sb.append("  (").append(l.label).append(')')
            }
            sb.append('\n')
        }
        sb.append('\n').append("المجموع: ").append(scTape(cTapeTotal(doc.lines))).append('\n')
        return sb.toString()
    }

    fun text(context: Context, doc: CalcDoc, view: List<CalcLine>) {
        try {
            val dir = File(context.cacheDir, "calc")
            if (!dir.exists()) dir.mkdirs()
            val safe = if (doc.name.isBlank()) "daftari" else doc.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val f = File(dir, "$safe.txt")
            f.writeText(asText(doc, view))
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, doc.name)
                putExtra(Intent.EXTRA_TEXT, asText(doc, view))
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "مشاركة الشريط"))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أشارك الملف", true)
        }
    }

    fun image(context: Context, doc: CalcDoc, view: List<CalcLine>, skin: CalcSkin) {
        try {
            val bmp = render(doc, view, skin)
            val dir = File(context.cacheDir, "calc")
            if (!dir.exists()) dir.mkdirs()
            val safe = if (doc.name.isBlank()) "daftari" else doc.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val f = File(dir, "$safe.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "مشاركة صورة الشريط"))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أعمل الصورة", true)
        }
    }

    fun render(doc: CalcDoc, view: List<CalcLine>, skin: CalcSkin): Bitmap {
        val w = 1000
        val head = 130f
        val lines = view.take(240)

        val numPaint = Paint().apply {
            color = skin.ink.toArgb()
            textSize = 40f
            isAntiAlias = true
        }
        val labelPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 34f
            color = skin.accent.toArgb()
        }
        val labelLeft = 90f
        val labelWidth = (w - labelLeft - 40f).toInt()

        fun makeLabelLayout(text: String): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, labelPaint, labelWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setTextDirection(TextDirectionHeuristics.LTR)
                .build()

        // ٥٫٣٩: الكلام العربي اللي جنب الأرقام بيتطبع مع العملية في الصورة كمان (مش الأرقام بس)
        val rows = ArrayList<Triple<CalcLine, Float, StaticLayout?>>()
        var totalH = head
        for (l in lines) {
            val size = if (l.total) 46f else 40f
            val lay = if (l.label.isNotBlank()) makeLabelLayout(l.label) else null
            rows.add(Triple(l, size, lay))
            totalH += size + 16f
            if (lay != null) totalH += lay.height + 10f
        }
        val h = (totalH + 150f).toInt().coerceAtLeast(260)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        c.drawColor(skin.paper.toArgb())

        val title = Paint().apply {
            color = skin.ink.toArgb()
            textSize = 40f
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }
        c.drawText(doc.name, 40f, 62f, title)
        val sub = Paint().apply {
            color = skin.soft.toArgb()
            textSize = 26f
            isAntiAlias = true
        }
        c.drawText(CalcDocs.stamp(doc.at), 40f, 100f, sub)

        val opPaint = Paint().apply {
            color = skin.ink.toArgb()
            textSize = 30f
            isAntiAlias = true
        }

        var yy = head + 8f
        for ((l, size, lay) in rows) {
            if (l.total) {
                numPaint.typeface = Typeface.DEFAULT_BOLD
                numPaint.textSize = 46f
                c.drawText("= " + scTapeText(l.text), 40f, yy + 46f, numPaint)
                numPaint.typeface = Typeface.DEFAULT
                numPaint.textSize = 40f
            } else {
                c.drawText(l.op, 40f, yy + 38f, opPaint)
                numPaint.typeface = Typeface.DEFAULT
                numPaint.textSize = 40f
                c.drawText(scTapeText(l.text), 90f, yy + 40f, numPaint)
            }
            yy += size + 16f
            if (lay != null) {
                c.save()
                c.translate(labelLeft, yy)
                lay.draw(c)
                c.restore()
                yy += lay.height + 10f
            }
        }

        val foot = Paint().apply {
            color = skin.accent.toArgb()
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }
        c.drawText("المجموع: " + scTape(cTapeTotal(doc.lines)), 40f, yy + 44f, foot)
        return bmp
    }

    fun backup(context: Context, docs: List<CalcDoc>) {
        try {
            val arr = JSONArray()
            for (d in docs) {
                val o = JSONObject()
                o.put("name", d.name)
                o.put("at", d.at)
                o.put("mem", d.memory)
                val la = JSONArray()
                for (l in d.lines) {
                    val lo = JSONObject()
                    lo.put("o", l.op)
                    lo.put("t", l.text)
                    lo.put("l", l.label)
                    lo.put("s", l.total)
                    lo.put("g", l.start)
                    la.put(lo)
                }
                o.put("lines", la)
                arr.put(o)
            }
            val dir = File(context.cacheDir, "calc")
            if (!dir.exists()) dir.mkdirs()
            val f = File(dir, "daftari-calc-backup.txt")
            f.writeText("DAFTARI-CALC-1\n" + arr.toString())
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "نسخة المستندات"))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أعمل النسخة", true)
        }
    }

    fun restore(context: Context, uri: Uri): Int {
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() } ?: return 0
            val body = raw.substringAfter("DAFTARI-CALC-1", raw).trim()
            if (body.isEmpty()) return 0
            val arr = JSONArray(body)
            val docs = ArrayList(CalcDocs.load(context))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lines = ArrayList<CalcLine>()
                val la = o.optJSONArray("lines")
                if (la != null) {
                    for (j in 0 until la.length()) {
                        val lo = la.optJSONObject(j) ?: continue
                        lines.add(
                            CalcLine(
                                lo.optString("o", "+"),
                                lo.optString("t", ""),
                                lo.optString("l", ""),
                                lo.optBoolean("s", false),
                                lo.optBoolean("g", false)
                            )
                        )
                    }
                }
                docs.add(
                    CalcDoc(
                        "r" + System.currentTimeMillis().toString().takeLast(9) + i,
                        o.optString("name", "مستند"),
                        o.optLong("at", System.currentTimeMillis()),
                        lines,
                        o.optDouble("mem", 0.0)
                    )
                )
            }
            CalcDocs.save(context, docs)
            arr.length()
        }.getOrDefault(0)
    }
}
