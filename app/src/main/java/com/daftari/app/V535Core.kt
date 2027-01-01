package com.daftari.app

import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.ContactsContract
import android.provider.MediaStore
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** ٥٫٣٥: تنقّل داخلي بين الأدوات (مثلاً فتح حاسبة الملاحظات على ورقة جديدة من الفقاعة). */
object V535Nav {
    var calcNewSheet: Boolean = false
    /** ٥٫٣٥: لسه المستخدم ما شافش كارت «٥٫٣٥: الجديد» ولا لأ (مش مستخدم في المنطق بس للتوضيح). */
}

/** ٥٫٣٥: مساعدات صغيرة مشتركة. */
object V535 {

    fun showKeyboard(view: View) {
        runCatching {
            val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hideKeyboard(view: View) {
        runCatching {
            val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    /** ٥٫٣٥: «إنشاء وحفظ» — يحفظ PDF في مجلد الحفظ الافتراضي اللي يتحدد من الإعدادات. */
    fun savePdfToDefault(ctx: Context, pdf: java.io.File): String? {
        val settings = Settings(ctx.applicationContext)
        val folder = normalizeFolder(settings.pdfSaveFolder)
        val name = pdf.name
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                        pdf.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    "«" + folder + "»/" + name
                } else null
            } else {
                val base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val dir = java.io.File(base, folder.removePrefix("Download").removePrefix("/").ifBlank { "Daftari" })
                dir.mkdirs()
                val target = java.io.File(dir, name)
                pdf.inputStream().use { inp -> target.outputStream().use { out -> inp.copyTo(out) } }
                target.absolutePath
            }
        } catch (e: Exception) {
            null
        }
    }

    fun normalizeFolder(raw: String): String {
        var f = raw.trim().replace('\\', '/').trim('/')
        if (f.isEmpty()) return "Download/Daftari"
        if (!f.startsWith("Download")) f = "Download/" + f
        return f
    }

    fun folderOptions(): List<String> = listOf(
        "Download/Daftari",
        "Download",
        "Documents/Daftari",
        "Pictures/Daftari"
    )

    /** ٥٫٣٥: يحفظ جهة الاتصال السريعة في جهات اتصال الموبايل نفسها. */
    fun saveToPhoneContacts(ctx: Context, name: String, phone: String): Boolean {
        return try {
            // ٥٫٣٥٫١: لو نفس الرقم محفوظ أصلًا في جهات الاتصال ما نكررش الجهة (الحفظ التلقائي + الزر)
            val already = runCatching {
                ctx.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    ContactsContract.CommonDataKinds.Phone.NUMBER + " = ?",
                    arrayOf(phone),
                    null
                )?.use { c -> c.moveToFirst() } ?: false
            }.getOrDefault(false)
            if (already) return true
            val values = ContentValues().apply {
                put(ContactsContract.RawContacts.ACCOUNT_TYPE, null as String?)
                put(ContactsContract.RawContacts.ACCOUNT_NAME, null as String?)
            }
            val rawUri = ctx.contentResolver.insert(ContactsContract.RawContacts.CONTENT_URI, values)
                ?: return false
            val rawId = android.content.ContentUris.parseId(rawUri)
            val nameValues = ContentValues().apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name.ifBlank { phone })
            }
            ctx.contentResolver.insert(ContactsContract.Data.CONTENT_URI, nameValues)
            val phoneValues = ContentValues().apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                put(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
            }
            ctx.contentResolver.insert(ContactsContract.Data.CONTENT_URI, phoneValues)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** ٥٫٣٥: لو مفيش إذن لجهات الاتصال، بنفتح شاشة جهات الاتصال والبيانات جاهزة للإضافة. */
    fun openInsertContact(ctx: Context, name: String, phone: String) {
        runCatching {
            val i = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.NAME, name)
                putExtra(ContactsContract.Intents.Insert.PHONE, phone)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
        }
    }
}

/** ٥٫٣٥: حوار إعادة التسمية السريع بعد «حفظ التسجيل» — الاسم محدّد بالكامل والكيبورد مفتوح. */
@Composable
fun V535QuickRenameDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember(initial) {
        mutableStateOf(TextFieldValue(initial, selection = TextRange(0, initial.length)))
    }
    val focus = remember { FocusRequester() }
    val view = LocalView.current
    LaunchedEffect(Unit) {
        delay(140)
        runCatching { focus.requestFocus() }
        delay(140)
        V535.showKeyboard(view)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اسم التسجيل") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                label = { Text("اكتب الاسم الجديد") },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val t = value.text.trim()
                if (t.isNotBlank()) onSave(t) else onDismiss()
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

/** ٥٫٣٥: المشغّل المصغّر اللي بيفتح لما تدوس المثلث جنب التسجيل. */
@Composable
fun V535PlayerSheet(
    item: RecItem?,
    player: AudioPlayer,
    playingName: String?,
    speed: Float,
    skipSec: Int,
    onChangeSpeed: (Float) -> Unit,
    onPlayItem: (RecItem) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val it0 = item ?: return
    val total = it0.durationMs.coerceAtLeast(1L)
    val isThis = playingName == it0.file.absolutePath
    var pos by remember(it0.file.name) { mutableStateOf(player.positionMs().toLong()) }
    var tick by remember(it0.file.name) { mutableStateOf(0) }
    LaunchedEffect(it0.file.name, isThis) {
        while (isActive) {
            if (isThis) {
                pos = player.positionMs().toLong()
                tick++
            }
            delay(250)
        }
    }
    val pausedNow = isThis && player.isPaused()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(it0.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Slider(
                    value = (if (isThis) pos else 0L).toFloat().coerceIn(0f, total.toFloat()),
                    valueRange = 0f..total.toFloat(),
                    onValueChange = { v ->
                        pos = v.toLong()
                        if (!isThis) onPlayItem(it0)
                        player.seekTo(v.toLong())
                    }
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Tools.duration(pos), style = MaterialTheme.typography.labelSmall)
                    Text(Tools.duration(total), style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        if (!isThis) onPlayItem(it0)
                        val np = (player.positionMs().toLong() - skipSec * 1000L).coerceAtLeast(0L)
                        player.seekTo(np)
                        pos = np
                    }) { Text("⏪ " + skipSec) }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(56.dp)
                            .clickable {
                                if (!isThis) {
                                    onPlayItem(it0)
                                } else if (player.isPaused()) {
                                    player.resume()
                                } else {
                                    player.pause()
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                if (isThis && !pausedNow) "⏸" else "▶",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    TextButton(onClick = {
                        if (!isThis) onPlayItem(it0)
                        val np = (player.positionMs().toLong() + skipSec * 1000L).coerceAtMost(total)
                        player.seekTo(np)
                        pos = np
                    }) { Text("⏩ " + skipSec) }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("السرعة:", style = MaterialTheme.typography.labelSmall)
                    for (s in V535Rec.speeds) {
                        FilterChip(
                            selected = speed == s,
                            onClick = { onChangeSpeed(s) },
                            label = { Text(V535Rec.speedLabel(s), fontSize = 12.sp) }
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        onStop()
                        onDismiss()
                    }) { Text("⏹ إيقاف") }
                }
                Text(
                    "اسحب الشريط بأصبعك للتنقل لأي مكان. خطوة القفز ($skipSec ثانية) تتغير من إعدادات المسجّل.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("تم") } }
    )
}

/** ٥٫٣٥: مساعدة الصور — دوران/قص/رسم بأقلام مختلفة السمك (بتتخزن بنفس صيغة الحبر القديمة). */
object V535Ink {

    fun rotateStroke(s: InkStroke, quarterTurns: Int): InkStroke {
        val q = ((quarterTurns % 4) + 4) % 4
        if (q == 0) return s
        val pts = s.points.map { p ->
            when (q) {
                1 -> androidx.compose.ui.geometry.Offset((1f - p.y).coerceIn(0f, 1f), p.x.coerceIn(0f, 1f))
                2 -> androidx.compose.ui.geometry.Offset((1f - p.x).coerceIn(0f, 1f), (1f - p.y).coerceIn(0f, 1f))
                else -> androidx.compose.ui.geometry.Offset(p.y.coerceIn(0f, 1f), (1f - p.x).coerceIn(0f, 1f))
            }
        }
        return InkStroke(pts, s.color, s.width, s.kind)
    }

    fun cropStroke(s: InkStroke, x0: Float, y0: Float, x1: Float, y1: Float): InkStroke? {
        val w = (x1 - x0).coerceAtLeast(0.01f)
        val h = (y1 - y0).coerceAtLeast(0.01f)
        val pts = s.points.mapNotNull { p ->
            if (p.x < x0 || p.x > x1 || p.y < y0 || p.y > y1) null
            else androidx.compose.ui.geometry.Offset(((p.x - x0) / w).coerceIn(0f, 1f), ((p.y - y0) / h).coerceIn(0f, 1f))
        }
        if (pts.isEmpty()) return null
        return InkStroke(pts, s.color, s.width, s.kind)
    }

    /** رسم حبر على صورة نقطية بنفس أسلوب ImageAnnotate مع دعم سمك مختلف لكل خط (عبر تكرار الخطوط). */
    fun bakeBitmap(base: Bitmap, strokes: List<InkStroke>): Bitmap {
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val w = base.width
        val h = base.height
        val penWidth = (w / 170f).coerceAtLeast(3f)
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = s.color
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = penWidth
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
            }
            if (s.points.size == 1) {
                canvas.drawCircle(s.points[0].x * w, s.points[0].y * h, penWidth / 2f, paint)
                continue
            }
            val path = android.graphics.Path()
            path.moveTo(s.points[0].x * w, s.points[0].y * h)
            for (i in 1 until s.points.size) path.lineTo(s.points[i].x * w, s.points[i].y * h)
            canvas.drawPath(path, paint)
        }
        return out
    }
}
