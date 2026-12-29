package com.daftari.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** ضغط صور الملاحظات: إعادة ترميز JPEG بجودة أقل ومقاس أصغر، مع تقرير بالمساحة اللي اتوفّرت. */
object ImageShrink {

    class Report(val files: Int, val before: Long, val after: Long)

    fun shrink(ctx: android.content.Context, quality: Int, maxPx: Int): Report {
        val dir = Images.dir(ctx)
        var files = 0
        var before = 0L
        var after = 0L
        val list = dir.listFiles() ?: return Report(0, 0, 0)
        for (f in list) {
            val name = f.name.lowercase(Locale.US)
            if (!(name.endsWith(".jpg") || name.endsWith(".jpeg"))) continue
            if (f.length() < 60_000L) continue
            before += f.length()
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                val w = bounds.outWidth
                val h = bounds.outHeight
                if (w <= 0 || h <= 0) {
                    after += f.length()
                    continue
                }
                var sample = 1
                while (w / (sample * 2) >= maxPx || h / (sample * 2) >= maxPx) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = BitmapFactory.decodeFile(f.absolutePath, opts)
                if (decoded == null) {
                    after += f.length()
                    continue
                }
                val scale = maxPx.toFloat() / maxOf(decoded.width, decoded.height)
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(1),
                        (decoded.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    decoded
                }
                val tmp = File(dir, "shrink-" + System.currentTimeMillis() + ".jpg")
                val ok = try {
                    tmp.outputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 92), out)
                    }
                    true
                } catch (e: Exception) {
                    false
                }
                if (scaled !== decoded) scaled.recycle()
                decoded.recycle()
                if (ok && tmp.exists() && tmp.length() in 1 until f.length()) {
                    f.delete()
                    tmp.renameTo(f)
                    files += 1
                } else {
                    tmp.delete()
                }
                after += f.length()
            } catch (e: Exception) {
                after += f.length()
            }
        }
        return Report(files, before, after)
    }
}

/** إحصائيات الاستخدام: عدد الملاحظات والتسجيلات والساعات والصور والأدوات. */
@Composable
fun StatsPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var notes by remember { mutableStateOf(0) }
    var words by remember { mutableStateOf(0) }
    var recs by remember { mutableStateOf(0) }
    var recMs by remember { mutableStateOf(0L) }
    var recSize by remember { mutableStateOf(0L) }
    var images by remember { mutableStateOf(0) }
    var imageSize by remember { mutableStateOf(0L) }
    var months by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var tools by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }

    var quality by remember { mutableStateOf(ExtraPrefs.int(context, "img_quality", 72).toString()) }
    var maxPx by remember { mutableStateOf(ExtraPrefs.int(context, "img_max_px", 1600).toString()) }
    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("") }

    fun load() {
        val docs = Documents.all(context)
        notes = docs.size
        words = docs.sumOf { it.wordCount }
        val items = Recordings.list(context)
        recs = items.size
        recMs = items.sumOf { it.durationMs }
        recSize = items.sumOf { it.sizeBytes }
        val imgs = Images.dir(context).listFiles()?.filter { it.isFile } ?: emptyList()
        images = imgs.size
        imageSize = imgs.sumOf { it.length() }
        tools = ExtraPrefs.toolUse(context).take(5)

        val fmt = SimpleDateFormat("MMM yyyy", Locale("ar"))
        val out = ArrayList<Pair<String, Int>>()
        val cal = Calendar.getInstance()
        for (i in 0 until 6) {
            val month = cal.get(Calendar.MONTH)
            val year = cal.get(Calendar.YEAR)
            val start = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val end = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, 1)
            }.timeInMillis
            val c = docs.count { it.createdAt in start until end }
            out.add(fmt.format(Date(start)) to c)
            cal.add(Calendar.MONTH, -1)
        }
        months = out
    }

    LaunchedEffect(Unit) { load() }

    ExtraScroll {
        ExtraTitle("إحصائيات الاستخدام", "كل اللي اتكتب واتسجّل واتصوّر في دفتري")

        ExtraSection("نظرة سريعة") {
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraResult("ملاحظات", "$notes")
                }
                Column(Modifier.weight(1f)) {
                    ExtraResult("كلمات", "$words")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraResult("تسجيلات", "$recs")
                }
                Column(Modifier.weight(1f)) {
                    ExtraResult("ساعات تسجيل", num(recMs / 3_600_000.0, 1))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraResult("صور وماسح", "$images")
                }
                Column(Modifier.weight(1f)) {
                    ExtraResult("مساحة الصور", Tools.size(imageSize))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("مساحة التسجيلات: ${Tools.size(recSize)}", style = MaterialTheme.typography.labelSmall)
        }

        ExtraSection("ملاحظات جديدة كل شهر") {
            for (m in months) {
                Row {
                    Text(m.first, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${m.second}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        ExtraSection("أكتر أدوات بتستخدمها") {
            if (tools.isEmpty()) {
                Text("لسه مفيش استخدام مسجّل للأدوات", style = MaterialTheme.typography.labelSmall)
            } else {
                for (t in tools) {
                    Row {
                        Text(toolLabel(t.first), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("${t.second} مرة", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            TextButton(onClick = { settings.click(); load() }) { Text("حدّث الأرقام") }
        }

        ExtraSection("ضغط الصور") {
            Text(
                "بيعيد ترميز صور الملاحظات بجودة أقل ومقاس أصغر وبيشيل الأصل بعد ما يتحقق إن الجديد أخف.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(8.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraField("الجودة %", quality) {
                        quality = it
                        ExtraPrefs.putInt(context, "img_quality", it.toIntOrNull() ?: 72)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    ExtraField("أقصى مقاس px", maxPx) {
                        maxPx = it
                        ExtraPrefs.putInt(context, "img_max_px", it.toIntOrNull() ?: 1600)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                if (busy) return@TextButton
                settings.click()
                busy = true
                report = ""
                scope.launch {
                    val q = (quality.toIntOrNull() ?: 72).coerceIn(40, 92)
                    val px = (maxPx.toIntOrNull() ?: 1600).coerceIn(600, 4000)
                    val r = withContext(Dispatchers.IO) { ImageShrink.shrink(context, q, px) }
                    busy = false
                    val saved = (r.before - r.after).coerceAtLeast(0)
                    report = if (r.files == 0) {
                        "مفيش صور محتاجة ضغط"
                    } else {
                        "اتضغطت ${r.files} صورة واتوفّر ${Tools.size(saved)} من ${Tools.size(r.before)}"
                    }
                    load()
                }
            }) { Text(if (busy) "بيضغط…" else "اضغط صور الملاحظات") }
            if (report.isNotBlank()) {
                Text(report, style = MaterialTheme.typography.labelSmall)
            }
        }

        ExtraNote("الأرقام بتتحسب من الملفات الموجودة على الجهاز، مش من تقديرات.")
    }
}

/** اسم الأداة بالعربي من مفتاحها. */
fun toolLabel(key: String): String = when (key) {
    "today" -> "لوحة اليوم"
    "oldstuff" -> "حاجات قديمة"
    "calc" -> "الحاسبة"
    "timer" -> "المؤقت"
    "stopwatch" -> "ساعة إيقاف"
    "alarms" -> "المنبهات"
    "qibla" -> "القبلة"
    "scan" -> "الماسح"
    "pomodoro" -> "بومودورو"
    "convert" -> "تحويل الوحدات"
    "zakat" -> "الزكاة"
    "habits" -> "العادات"
    "stats" -> "الإحصائيات"
    "adhkar" -> "الأذكار"
    "pricelist" -> "قائمة أسعار"
    "quickcontacts" -> "جهات اتصال سريعة"
    "pdfsign" -> "توقيع PDF"
    "pdfreader" -> "قارئ PDF"
    "pdftools" -> "أدوات PDF"
    "help58" -> "دليل ٥٫٨"
    "place" -> "تنبيه مكان"
    "audioexport" -> "تحويل التسجيلات"
    "clipboard" -> "حافظة النصوص"
    else -> key
}
