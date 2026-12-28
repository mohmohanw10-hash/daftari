package com.daftari.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** ٥٫٣٣: مساعدات عامة جديدة لنسخة ٥٫٣٣ (المسجّل + القص/النسخ). */
object V533 {

    /** ينسخ نص للحافظة ويقول «تم النسخ ✓». */
    fun copyAll(ctx: Context, text: String) {
        try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("دفتري", text))
            ToastCompat.show(ctx, "تم النسخ ✓")
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أنسخ", true)
        }
    }

    /** يقرا اللي في الحافظة (عشان «ترجم»/«اقرأ»/«بحث» بعد النسخ). */
    fun readClip(ctx: Context): String {
        return try {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = cm.primaryClip
            if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx)?.toString() ?: "" else ""
        } catch (e: Exception) {
            ""
        }
    }

    /** نوع الملف الصوتي من امتداده. */
    fun audioMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "aac" -> "audio/aac"
        "amr" -> "audio/amr"
        "flac" -> "audio/flac"
        "3gp" -> "audio/3gpp"
        else -> "audio/mp4"
    }

    /** مشاركة أكتر من تسجيل مرة واحدة (ACTION_SEND_MULTIPLE). */
    fun shareMany(ctx: Context, files: List<File>) {
        if (files.isEmpty()) return
        try {
            val uris = ArrayList<Uri>()
            for (f in files) {
                uris.add(FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f))
            }
            val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(share, "مشاركة ${files.size} تسجيل"))
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أشارك الملفات", true)
        }
    }

}

/** ٥٫٣٣: قراءة مفاتيح المسجّل من أي مكان (المحرّك/الخدمة) من غير كائن Settings. */
object RecV533 {
    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun noiseOn(ctx: Context): Boolean = sp(ctx).getBoolean("rec_noise_suppress", false)
    fun pauseOnCall(ctx: Context): Boolean = sp(ctx).getBoolean("rec_pause_call", true)
}

/** ٥٫٣٣: مكان حفظ التسجيلات — مجلد من مساحة المستخدم (SAF) أو مجلد التطبيق. */
object RecStorage {
    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun uri(ctx: Context): Uri? = runCatching {
        val s = sp(ctx).getString("rec_tree_uri", "") ?: ""
        if (s.isBlank()) null else Uri.parse(s)
    }.getOrNull()

    fun enabled(ctx: Context): Boolean = uri(ctx) != null

    fun display(ctx: Context): String {
        val name = sp(ctx).getString("rec_tree_name", "") ?: ""
        return if (name.isBlank()) "مجلد التطبيق (files/recordings)" else name
    }

    fun save(ctx: Context, tree: Uri) {
        val c = ctx.applicationContext
        runCatching {
            c.contentResolver.takePersistableUriPermission(
                tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val label = treeDocLabel(tree)
        sp(ctx).edit().putString("rec_tree_uri", tree.toString())
            .putString("rec_tree_name", label).apply()
    }

    fun clear(ctx: Context) {
        sp(ctx).edit().putString("rec_tree_uri", "").putString("rec_tree_name", "").apply()
    }

    fun treeDocLabel(tree: Uri): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
        val vol = id.substringBefore(':', "")
        val path = id.substringAfter(':', id)
        val root = when {
            vol.equals("primary", true) -> "ذاكرة الموبايل"
            vol.isNotBlank() -> vol
            else -> ""
        }
        return when {
            path.isBlank() -> root.ifBlank { tree.toString() }
            root.isNotBlank() -> "$root/$path"
            else -> path
        }
    }

    /** يصدّر نسخة من التسجيل لمجلد المستخدم المختار (لو متحدد) — بيرجع اسم الملف أو null. */
    fun exportCopy(ctx: Context, file: File): String? {
        val tree = uri(ctx) ?: return null
        return try {
            val res = ctx.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = DocumentsContract.createDocument(res, parent, V533.audioMime(file.name), file.name)
                ?: return null
            res.openOutputStream(doc)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            doc.lastPathSegment?.substringAfterLast('/') ?: file.name
        } catch (e: Throwable) {
            null
        }
    }
}

/** ٥٫٣٣: إيقاف التسجيل مؤقتًا وقت المكالمات والاستكمال بعدها. */
object RecCallGuard {
    private var tm: TelephonyManager? = null
    private var listener: PhoneStateListener? = null
    private var autoPaused = false
    private var lastState = TelephonyManager.CALL_STATE_IDLE

    fun start(ctx: Context) {
        if (!RecV533.pauseOnCall(ctx)) return
        val c = ctx.applicationContext
        val granted = ContextCompat.checkSelfPermission(c, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return
        if (listener != null) return
        try {
            val t = c.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
            @Suppress("DEPRECATION")
            val l = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    handle(state)
                }
            }
            @Suppress("DEPRECATION")
            t.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
            tm = t
            listener = l
            lastState = TelephonyManager.CALL_STATE_IDLE
            autoPaused = false
        } catch (e: Throwable) {
            // الجهاز/الإذن مش مسموح — نتجاهل
        }
    }

    private fun handle(state: Int) {
        if (state == lastState) return
        lastState = state
        try {
            val c = RecorderHub.ctx()
            if (state == TelephonyManager.CALL_STATE_RINGING || state == TelephonyManager.CALL_STATE_OFFHOOK) {
                if (RecorderHub.recording && !RecorderHub.isPaused()) {
                    RecorderHub.pause()
                    autoPaused = true
                    if (c != null) ToastCompat.show(c, "التسجيل اتوقف مؤقتًا — فيه مكالمة")
                }
            } else if (state == TelephonyManager.CALL_STATE_IDLE) {
                if (autoPaused && RecorderHub.recording && RecorderHub.isPaused()) {
                    RecorderHub.resume()
                    if (c != null) ToastCompat.show(c, "المكالمة خلصت — التسجيل كمّل")
                }
                autoPaused = false
            }
        } catch (e: Throwable) {
        }
    }

    fun stop() {
        try {
            val t = tm
            val l = listener
            if (t != null && l != null) {
                @Suppress("DEPRECATION")
                t.listen(l, PhoneStateListener.LISTEN_NONE)
            }
        } catch (e: Throwable) {
        }
        tm = null
        listener = null
        autoPaused = false
        lastState = TelephonyManager.CALL_STATE_IDLE
    }
}

/** ٥٫٣٣: مغلّف الموجة الصوتية من ملف التسجيل. */
object V533Wave {

    fun samples(file: File, bars: Int = 80): FloatArray {
        val out = FloatArray(bars)
        var ex: android.media.MediaExtractor? = null
        var codec: android.media.MediaCodec? = null
        return try {
            val extractor = android.media.MediaExtractor()
            ex = extractor
            extractor.setDataSource(file.absolutePath)
            var track = -1
            var fmt: android.media.MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = if (f.containsKey(android.media.MediaFormat.KEY_MIME)) f.getString(android.media.MediaFormat.KEY_MIME) else null
                if (mime != null && mime.startsWith("audio/")) {
                    track = i
                    fmt = f
                    break
                }
            }
            if (track < 0 || fmt == null) {
                extractor.release()
                return FloatArray(0)
            }
            extractor.selectTrack(track)
            val mime = fmt.getString(android.media.MediaFormat.KEY_MIME) ?: ""
            val dec = android.media.MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(fmt, null, null, 0)
            dec.start()
            val info = android.media.MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val peaks = ArrayList<Float>()
            var chunk = 0f
            var chunkN = 0
            var guard = 0
            while (!outputDone && guard < 40000) {
                guard++
                if (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val buf = dec.getInputBuffer(inIdx)
                        val size = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (size < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0, android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = dec.dequeueOutputBuffer(info, 5000)
                if (outIdx >= 0) {
                    val buf = dec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val s16 = buf.asShortBuffer()
                        val n = s16.remaining()
                        for (i in 0 until n) {
                            val v = kotlin.math.abs(s16.get(i).toInt()) / 32768f
                            if (v > chunk) chunk = v
                            chunkN++
                            if (chunkN >= 256) {
                                peaks.add(chunk)
                                chunk = 0f
                                chunkN = 0
                            }
                        }
                    }
                    dec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            runCatching { dec.stop() }
            runCatching { dec.release() }
            runCatching { extractor.release() }
            if (peaks.isEmpty()) return FloatArray(0)
            for (b in 0 until bars) {
                val a = (b.toFloat() / bars * peaks.size).toInt().coerceIn(0, peaks.size - 1)
                val z = (((b + 1f) / bars) * peaks.size).toInt().coerceIn(a + 1, peaks.size)
                var mx = 0f
                for (k in a until z) if (peaks[k] > mx) mx = peaks[k]
                out[b] = mx
            }
            val maxAll = out.maxOrNull() ?: 0f
            if (maxAll > 0f) for (i in out.indices) out[i] = (out[i] / maxAll).coerceIn(0f, 1f)
            out
        } catch (e: Throwable) {
            runCatching { codec?.release() }
            runCatching { ex?.release() }
            FloatArray(0)
        }
    }
}

@Composable
fun V533SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** ٥٫٣٣: إعدادات المسجّل — نفس البانل في شاشة المسجّل (⚙) وفي الإعدادات ← «المسجل». */
@Composable
fun RecSettingsPanel(settings: Settings) {
    val context = LocalContext.current
    var treeLabel by remember { mutableStateOf(RecStorage.display(context)) }
    var treeEnabled by remember { mutableStateOf(RecStorage.enabled(context)) }

    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching { RecStorage.save(context, uri) }
            settings.setRecTree(
                uri.toString(),
                RecStorage.treeDocLabel(uri)
            )
            treeLabel = RecStorage.display(context)
            treeEnabled = RecStorage.enabled(context)
            ToastCompat.show(context, "مكان الحفظ: " + treeLabel)
        }
    }

    val phonePerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            settings.setRecPauseCall(true)
            ToastCompat.show(context, "هيتوقف مؤقتًا وقت المكالمات ويكمّل بعدها")
        } else {
            settings.setRecPauseCall(false)
            ToastCompat.show(context, "من غير إذن التليفون مش هقدر أعرف المكالمات", true)
        }
    }

    V533SwitchRow("إبقاء الشاشة مضاءة أثناء التسجيل", settings.recKeepScreen) { on ->
        settings.click()
        settings.setRecKeepScreen(on)
    }
    V533SwitchRow("إيقاف التسجيل مؤقتًا أثناء المكالمات", settings.recPauseCall) { on ->
        settings.click()
        if (on) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED
            if (granted) {
                settings.setRecPauseCall(true)
            } else {
                phonePerm.launch(Manifest.permission.READ_PHONE_STATE)
            }
        } else {
            settings.setRecPauseCall(false)
        }
    }
    V533SwitchRow("تقليل الضوضاء", settings.recNoise) { on ->
        settings.click()
        settings.setRecNoise(on)
    }
    Text(
        "مكان حفظ التسجيلات: " + treeLabel,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 6.dp)
    )
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TextButton(onClick = {
            settings.click()
            runCatching { treeLauncher.launch(null) }
        }) { Text(if (treeEnabled) "غيّر المجلد" else "اختار مجلد الحفظ") }
        if (treeEnabled) {
            TextButton(onClick = {
                settings.click()
                RecStorage.clear(context)
                settings.setRecTree("", "")
                treeLabel = RecStorage.display(context)
                treeEnabled = false
                ToastCompat.show(context, "رجع لمجلد التطبيق")
            }) { Text("رجّع لمجلد التطبيق") }
        }
    }
    Text(
        "التسجيلات بتتحفظ جوه التطبيق زي الأول، ولو اخترت مجلد من الموبايل بتتحفظ منه نسخة تلقائيًا بعد كل تسجيل. " +
            "«تقليل الضوضاء» بيشغّل معالجة الصوت بتاعة النظام (Voice Communication) — أوضح في الأماكن الهاديّة.",
        style = MaterialTheme.typography.labelSmall
    )
}

/** ٥٫٣٣: نافذة إعدادات المسجّل اللي بتفتح من زر ⚙ في شاشة المسجّل. */
@Composable
fun RecSettingsDialog(settings: Settings, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "⚙ إعدادات المسجّل",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClose) { Text("إغلاق") }
                }
                Spacer(Modifier.height(4.dp))
                RecSettingsPanel(settings)
            }
        }
    }
}

/** ٥٫٣٣: شريط الموجة في مراجعة التسجيل. */
@Composable
fun V533WaveBars(samples: FloatArray, progress: Float, modifier: Modifier = Modifier) {
    val barColor = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(96.dp)
    ) {
        val n = if (samples.isEmpty()) 48 else samples.size
        val gap = size.width / n
        val w = (gap * 0.6f).coerceAtLeast(1.5f)
        val cy = size.height / 2f
        for (i in 0 until n) {
            val v = if (samples.isEmpty()) {
                0.25f + 0.35f * kotlin.math.abs(kotlin.math.sin(i * 0.7f))
            } else {
                samples[i].coerceIn(0.04f, 1f)
            }
            val h = (size.height * 0.85f) * v
            val x = i * gap + (gap - w) / 2f
            val frac = (i + 0.5f) / n
            drawRoundRect(
                color = if (frac <= progress) barColor else dim,
                topLeft = Offset(x, cy - h / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f, w / 2f)
            )
        }
    }
}

/** ٥٫٣٣: شاشة الموجة بعد ما التسجيل يخلص: Replace / Pause / Save / Discard. */
@Composable
fun RecWaveReview(
    item: RecItem,
    playing: Boolean,
    positionMs: Long,
    speed: Float,
    onPlayPause: () -> Unit,
    onReplace: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit
) {
    val context = LocalContext.current
    val samples by produceState(initialValue = FloatArray(0), key1 = item.file.name) {
        value = withContext(Dispatchers.IO) { V533Wave.samples(item.file, 80) }
    }
    val total = item.durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Dialog(onDismissRequest = { if (!playing) onSave() }) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    "🎙 " + item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    Tools.duration(item.durationMs) + " • " + Tools.size(item.sizeBytes) +
                        if (playing) " • بيتشغّل " + Tools.duration(positionMs) else "",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(10.dp))
                V533WaveBars(samples = samples, progress = progress)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onPlayPause) {
                        Text(if (playing) "⏸ إيقاف مؤقت" else "▶ تشغيل")
                    }
                    TextButton(onClick = onReplace) { Text("↩ استبدال") }
                    TextButton(onClick = onSave) { Text("💾 حفظ") }
                    TextButton(onClick = onDiscard) {
                        Text("🗑 إلغاء", color = MaterialTheme.colorScheme.error)
                    }
                }
                Text(
                    "«حفظ» يسيب التسجيل في القايمة، «إلغاء» يمسحه، و«استبدال» يمسحه ويبدأ تسجيل جديد على طول. " +
                        "اختيارياً من الإعدادات ← «المسجّل» ← «مراجعة الموجة بعد التسجيل».",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/** ٥٫٣٣: شريط خيارات التسجيلات المحددة (مشاركة/نقل لفولدر/حذف/تحديد الكل). */
@Composable
fun V533RecBar(
    selectedCount: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "✓ محدد $selectedCount",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) { Text("✕ إلغاء") }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(enabled = selectedCount > 0, onClick = onShare) { Text("📤 مشاركة") }
                TextButton(enabled = selectedCount > 0, onClick = onMove) { Text("📁 نقل لفولدر") }
                TextButton(enabled = selectedCount > 0, onClick = onDelete) {
                    Text("🗑 حذف", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onSelectAll) {
                    Text(if (allSelected) "إلغاء تحديد الكل" else "☑ تحديد الكل")
                }
            }
        }
    }
}
