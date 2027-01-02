package com.daftari.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * ٥٫٥٨: أداة «ملف صوتي → نص» — وضعين:
 *  🎤 تسجيل مباشر: تتكلم والكلام يتحول نص وهو بيتكلم (TinyASR live)، وبعد الإيقاف تمريرة تانية أدق
 *     على نفس الصوت (full-context) بترقيم وحروف كبيرة وتوقيت كلمات.
 *  📁 ملف صوتي: تختار ملف (m4a/mp3/wav…) ويتفرّغ بالكامل — TinyASR (بكشف اللغة تلقائيًا) أو Vosk.
 * النتيجة تتحفظ ملاحظة بالنص (والتسجيل) وتتنسخ على الحافظة.
 */
class AudioTextActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "audio_text_mode"
        const val MODE_FILE = "file"
        const val MODE_LIVE = "live"
    }

    private var mode by mutableStateOf("")
    private var status by mutableStateOf("اختار: 🎤 تسجيل مباشر أو 📁 ملف صوتي")
    private var pct by mutableIntStateOf(-1)
    private var error by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var liveOn by mutableStateOf(false)
    private var liveText by mutableStateOf("")
    private var livePartial by mutableStateOf("")
    private var finalText by mutableStateOf("")
    private var langSel by mutableStateOf("ar")
    private var savedId by mutableStateOf("")
    private var started by mutableStateOf(false)

    @Volatile private var stopFlag = false

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            if (!busy) finish()
        } else {
            handle(uri)
        }
    }

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startLiveInternal()
        else error = "لازم تسمح بالمايك عشان التسجيل المباشر"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        Text("🎤 ملف صوتي → نص", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "🎤 تسجيل مباشر يحوّل الكلام نص وهو بيتكلم، أو 📁 اختر ملف صوتي (m4a/mp3/wav) يتفرّغ بالكامل.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { startLive() },
                                enabled = !busy && !liveOn
                            ) { Text(if (liveOn) "● بيسجّل…" else "🎤 تسجيل مباشر") }
                            OutlinedButton(
                                onClick = { launchPicker() },
                                enabled = !busy && !liveOn
                            ) { Text("📁 اختيار ملف صوتي") }
                        }
                        Spacer(Modifier.height(8.dp))
                        val langs: List<String> =
                            if (mode == "file") listOf("auto", "ar", "en", "fr") else listOf("ar", "en", "fr")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (lg in langs) {
                                FilterChip(
                                    selected = langSel == lg,
                                    onClick = { langSel = lg },
                                    label = {
                                        Text(
                                            if (lg == "auto") "تلقائي" else TinyAsr.langLabel(lg)
                                        )
                                    },
                                    enabled = !busy && !liveOn
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        if (pct >= 0) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = (pct / 100f).coerceIn(0f, 1f),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (error.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(error, color = MaterialTheme.colorScheme.error)
                        }
                        if (liveOn) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = {
                                stopFlag = true
                                status = "بوقف التسجيل وبجمّع النص…"
                            }) { Text("⏹ إيقاف وإنهاء النص") }
                        }
                        val shown: String = when {
                            finalText.isNotBlank() -> finalText
                            liveText.isNotBlank() && livePartial.isNotBlank() -> liveText + " " + livePartial
                            livePartial.isNotBlank() -> livePartial
                            else -> liveText
                        }
                        if (shown.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            SelectionContainer {
                                Text(shown, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (finalText.isNotBlank() && !liveOn && !busy) {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    runCatching { Exporter.copy(this@AudioTextActivity, finalText) }
                                    ToastCompat.show(this@AudioTextActivity, "اتنسخ النص ✓")
                                }) { Text("📋 نسخ") }
                                if (savedId.isNotBlank()) {
                                    Button(onClick = { openNote(savedId) }) { Text("📝 فتح الملاحظة") }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        TextButton(onClick = { if (!busy && !liveOn) finish() }) { Text("إغلاق") }
                    }
                }
            }
        }
        if (!started) {
            started = true
            when (intent?.getStringExtra(EXTRA_MODE) ?: "") {
                MODE_LIVE -> {
                    mode = "live"
                    status = "جاري تجهيز التسجيل المباشر…"
                    startLive()
                }
                MODE_FILE -> {
                    mode = "file"
                    launchPicker()
                }
                else -> {
                    mode = ""
                }
            }
        }
    }

    override fun onDestroy() {
        stopFlag = true
        super.onDestroy()
    }

    private fun launchPicker() {
        if (busy || liveOn) return
        try {
            mode = "file"
            error = ""
            status = "اختار ملف صوتي من الجهاز"
            if (langSel != "auto" && langSel != "ar" && langSel != "en" && langSel != "fr") langSel = "ar"
            picker.launch(arrayOf("audio/*"))
        } catch (e: Exception) {
            error = "مش قادر أفتح اختيار الملفات"
        }
    }

    private fun startLive() {
        if (liveOn || busy) return
        mode = "live"
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            micPerm.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startLiveInternal()
    }

    private fun startLiveInternal() {
        if (liveOn) return
        if (!TinyAsrNative.available) {
            liveOn = false
            error = "التسجيل المباشر محتاج مكتبة TinyASR — استخدم «📁 اختيار ملف صوتي» (بيشتغل بـ Vosk)."
            status = "التسجيل المباشر مش متاح"
            return
        }
        liveOn = true
        busy = false
        stopFlag = false
        error = ""
        liveText = ""
        livePartial = ""
        finalText = ""
        savedId = ""
        pct = -1
        status = "جاري التسجيل… اتكلم عادي والنص بيتكتب لوحده"
        val lang = if (langSel == "ar" || langSel == "en" || langSel == "fr") langSel else "ar"
        val t = Thread {
            var sess: TinyAsr.Live? = null
            var audioRec: AudioRecord? = null
            try {
                if (!TinyAsr.isReady(applicationContext, lang)) {
                    runOnUiThread { status = "بينزّل موديل TinyASR ${TinyAsr.langLabel(lang)} (~٣٥ ميجا) — مرة واحدة بس…" }
                    ModelDownloads.begin("موديل TinyASR — ${TinyAsr.langLabel(lang)} (~٣٥ ميجا)") { }
                    val ok = runCatching { runBlocking { TinyAsr.download(applicationContext, lang) } }
                        .getOrDefault(false)
                    if (!ok) {
                        runOnUiThread {
                            error = "مش قادر أنزّل موديل TinyASR — جرّب لما يكون فيه نت كويس"
                            liveOn = false
                            status = "محتاج الموديل"
                        }
                        return@Thread
                    }
                }
                val sess0 = TinyAsr.sessionNew(applicationContext, lang)
                sess = sess0
                if (sess0 == null) {
                    runOnUiThread {
                        error = "مش قادر أبدأ محرك TinyASR — جرّب تاني"
                        liveOn = false
                        status = "فشل التشغيل"
                    }
                    return@Thread
                }
                val minBuf = AudioRecord.getMinBufferSize(
                    16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val bufSize = if (minBuf > 0) maxOf(minBuf * 2, 4096) else 4096
                var record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    runCatching { record.release() }
                    record = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        16000,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                }
                audioRec = record
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    runOnUiThread {
                        error = "مش قادر أفتح المايك"
                        liveOn = false
                        status = "فشل التسجيل"
                    }
                    return@Thread
                }
                val pcmBuf = ByteArrayOutputStream()
                record.startRecording()
                val buf = ByteArray(3200)
                while (!stopFlag) {
                    val n = record.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n <= 0) continue
                    pcmBuf.write(buf, 0, n)
                    val s = sess
                    if (s != null) {
                        val samples = n / 2
                        if (samples > 0) {
                            val arr = FloatArray(samples)
                            var i = 0
                            while (i < samples) {
                                val lo = buf[i * 2].toInt() and 0xFF
                                val hi = buf[i * 2 + 1].toInt()
                                arr[i] = (((hi shl 8) or lo).toShort()).toFloat() / 32768f
                                i++
                            }
                            if (s.push(arr)) {
                                val f = s.finalText.trim()
                                val p = s.partialText
                                runOnUiThread {
                                    liveText = f
                                    livePartial = p
                                }
                            }
                        }
                    }
                }
                runCatching { record.stop() }
                runCatching { record.release() }
                audioRec = null
                runOnUiThread { liveOn = false; status = "خلص التسجيل — بجمّع النص النهائي…"; pct = 3 }
                val pcm = pcmBuf.toByteArray()
                if (sess != null) {
                    runCatching { sess!!.finish() }
                    val f = sess!!.finalText.trim()
                    val p = sess!!.partialText
                    runCatching { sess!!.free() }
                    sess = null
                    runOnUiThread { liveText = f; livePartial = p }
                }
                if (pcm.size < 3200) {
                    runOnUiThread {
                        error = "التسجيل قصير جدًا"
                        pct = -1
                        status = "مفيش كلام"
                    }
                    return@Thread
                }
                // تمريرة تانية أدق على كل الصوت (نص كامل + ترقيم وحروف كبيرة + توقيت كلمات)
                var text = ""
                val r = TinyAsr.transcribePcm(applicationContext, pcm, lang) { p2 ->
                    runOnUiThread { pct = p2 }
                }
                if (r.ok) text = r.text
                if (text.isBlank()) {
                    val lf = liveText.trim()
                    val lp = livePartial.trim()
                    text = (lf + " " + lp).trim()
                }
                if (text.isBlank()) {
                    runOnUiThread {
                        error = "مفيش كلام واضح في التسجيل"
                        pct = -1
                        status = "خلص"
                    }
                    return@Thread
                }
                val finalTxt = text
                val baseName = "تسجيل مباشر " + java.text.SimpleDateFormat(
                    "yyyy-MM-dd HH:mm", java.util.Locale.US
                ).format(java.util.Date())
                saveNote(finalTxt, baseName, null)
                runOnUiThread {
                    finalText = finalTxt
                    liveText = finalTxt
                    livePartial = ""
                    pct = 100
                    status = "جاهز ✓ — النص محفوظ في ملاحظة واتنسخ على الحافظة"
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    error = "التسجيل وقف: " + (e.message ?: "خطأ")
                    liveOn = false
                    status = "فشل التسجيل"
                }
            } finally {
                runCatching {
                    audioRec?.stop()
                    audioRec?.release()
                }
                runCatching { sess?.free() }
            }
        }
        t.isDaemon = true
        t.start()
    }

    private fun handle(uri: Uri) {
        if (busy) return
        mode = "file"
        busy = true
        error = ""
        pct = -1
        finalText = ""
        savedId = ""
        liveText = ""
        livePartial = ""
        lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) { ImportDoc.displayName(this@AudioTextActivity, uri) }
            val mime = runCatching { contentResolver.getType(uri) ?: "" }.getOrDefault("")
            status = "بستورد الملف…"
            val file = withContext(Dispatchers.IO) {
                AudioImport.copy(this@AudioTextActivity, uri, name, mime)
            }
            if (file == null) {
                busy = false
                error = "مش قادر أفتح الملف الصوتي"
                status = "فشل الاستيراد"
                return@launch
            }
            val langPick = langSel
            status = "بيفرّغ الملف لنص… (الملفات الطويلة بتاخد وقت)"
            val res = transcribeFile(file, langPick, { p -> runOnUiThread { pct = p } }, { s ->
                runOnUiThread { status = s }
            })
            if (!res.ok) {
                busy = false
                pct = -1
                error = res.message.ifBlank { "التفريغ فشل" }
                status = "مقدرتش أفرّغ الملف"
                return@launch
            }
            val baseName = name.substringBeforeLast('.').trim().ifBlank { file.nameWithoutExtension }
            withContext(Dispatchers.IO) { saveNote(res.text, baseName, file) }
            busy = false
            pct = 100
            finalText = res.text
            status = "جاهز ✓"
        }
    }

    private suspend fun transcribeFile(
        file: File,
        langPick: String,
        onProgress: (Int) -> Unit,
        onStatus: (String) -> Unit
    ): Transcribe.Result = withContext(Dispatchers.IO) {
        var lastErr = ""
        if (TinyAsrNative.available) {
            var lang: String? = if (langPick == "auto") null else langPick
            if (lang == null) {
                val pcmAll = runCatching { Transcribe.decodeToPcm16k(file) }.getOrNull()
                if (pcmAll != null) {
                    lang = runCatching { TinyAsr.detectLang(this@AudioTextActivity, pcmAll) }.getOrNull()
                }
            }
            val langCode: String = lang ?: "ar"
            if (!TinyAsr.isReady(this@AudioTextActivity, langCode)) {
                onStatus("بينزّل موديل TinyASR ${TinyAsr.langLabel(langCode)} (~٣٥ ميجا) — مرة واحدة بس…")
                ModelDownloads.begin("موديل TinyASR — ${TinyAsr.langLabel(langCode)} (~٣٥ ميجا)") { }
                val ok = runCatching { TinyAsr.download(this@AudioTextActivity, langCode) }
                    .getOrDefault(false)
                if (!ok) lastErr = "مش قادر أنزّل موديل TinyASR — جرّب لما يكون فيه نت كويس"
            }
            if (TinyAsr.isReady(this@AudioTextActivity, langCode)) {
                onStatus("بيفرّغ الملف لنص…")
                val r = TinyAsr.transcribeAudio(this@AudioTextActivity, file, langCode) { p -> onProgress(p) }
                if (r.ok) return@withContext r
                lastErr = r.message
            }
        }
        if (!Transcribe.isVoskReady(this@AudioTextActivity)) {
            onStatus("بينزّل موديل التفريغ (Vosk) — مرة واحدة بس…")
            val ok = runCatching {
                Transcribe.downloadModel(this@AudioTextActivity) { p, _ -> onProgress(p) }
            }.getOrDefault(false)
            if (!ok) {
                return@withContext Transcribe.Result(
                    false, "", lastErr.ifBlank { "مش قادر أنزّل موديل التفريغ — جرّب لما يكون فيه نت كويس" }
                )
            }
        }
        onStatus("بيفرّغ الملف لنص…")
        val r = Transcribe.transcribe(this@AudioTextActivity, file, { p -> onProgress(p) }, forceVosk = true)
        if (r.ok) r else Transcribe.Result(false, "", r.message.ifBlank {
            lastErr.ifBlank { "التفريغ فشل" }
        })
    }

    /** يحفظ النص ملاحظة جديدة (ومعاه مقطع الصوت لو موجود) وينسخه على الحافظة. */
    private fun saveNote(text: String, baseName: String, file: File?) {
        try {
            val lines = TranscriptNotes.linesOf(text)
            val blocks = ArrayList<Block>()
            if (file != null && file.exists()) {
                blocks.add(
                    Block(
                        type = BlockType.AUDIO,
                        audioName = baseName,
                        audioPath = file.absolutePath,
                        transcript = text
                    )
                )
            }
            if (lines.isEmpty()) {
                blocks.add(Block(spans = listOf(Span(text))))
            } else {
                for (line in lines) blocks.add(Block(spans = listOf(Span(line))))
            }
            var doc = Doc(title = "تفريغ: " + baseName, blocks = blocks)
            doc = NoteDates.withToday(doc)
            val saved = Documents.save(applicationContext, doc)
            runOnUiThread {
                savedId = saved.id
                runCatching { Exporter.copy(this@AudioTextActivity, text) }
                ToastCompat.show(this@AudioTextActivity, "اتحفظت ملاحظة بالنص واتنسخ على الحافظة")
            }
        } catch (e: Exception) {
        }
    }

    private fun openNote(id: String) {
        try {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                    putExtra(MainActivity.EXTRA_OPEN_DOC, id)
                }
            )
        } catch (e: Exception) {
        }
        finish()
    }
}

/**
 * ٥٫٢٤: شاشة ويدجت «OCR من الصور».
 * تختار صورة من الكاميرا أو المعرض، تقرأ نصها بمحرك Tesseract المحلي (بنفس اللغة والدقة
 * من الإعدادات)، وتعرض النص قابل للتحديد والنسخ أو تحفظه ملاحظة جديدة.
 */
class ImageOcrActivity : ComponentActivity() {

    private var stage by mutableStateOf("pick") // pick | working | done | error
    private var status by mutableStateOf("اختار صورة من الكاميرا أو المعرض")
    private var pct by mutableIntStateOf(-1)
    private var error by mutableStateOf("")
    private var text by mutableStateOf("")
    private var imageFile by mutableStateOf<File?>(null)
    private var cameraFile: File? = null
    private var launched by mutableStateOf(false)

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val shot = cameraFile
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            runOcr(shot)
        } else if (stage == "working" || stage == "pick") {
            stage = "pick"
            status = "اختار صورة من الكاميرا أو المعرض"
        }
    }

    private val gallery = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            stage = "working"
            status = "بستورد الصورة…"
            pct = -1
            val file = withContext(Dispatchers.IO) { Images.import(this@ImageOcrActivity, uri) }
            if (file == null) {
                stage = "error"
                error = "مش قادر أفتح الصورة"
                status = "فشل استيراد الصورة"
            } else {
                runOcrOn(file)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp)
                    ) {
                        Text("📷 OCR من الصور", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        if (stage == "working") {
                            Spacer(Modifier.height(8.dp))
                            if (pct >= 0) {
                                LinearProgressIndicator(
                                    progress = (pct / 100f).coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        if (error.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(error, color = MaterialTheme.colorScheme.error)
                        }
                        if (stage == "pick" || stage == "error") {
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { startCamera() }) { Text("📷 كاميرا") }
                                OutlinedButton(onClick = { pickGallery() }) { Text("🖼 المعرض") }
                            }
                        }
                        if (stage == "done") {
                            Spacer(Modifier.height(12.dp))
                            SelectionContainer {
                                Text(
                                    text.ifBlank { "مفيش نص واضح في الصورة" },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    Exporter.copy(this@ImageOcrActivity, text)
                                }) { Text("📋 نسخ النص") }
                                Button(onClick = { saveAsNote() }) { Text("💾 حفظ كملاحظة") }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { startCamera() }) { Text("📷 صورة تانية") }
                                TextButton(onClick = {
                                    stage = "pick"
                                    error = ""
                                    text = ""
                                    status = "اختار صورة من الكاميرا أو المعرض"
                                }) { Text("🖼 من المعرض") }
                                TextButton(onClick = { finish() }) { Text("إغلاق") }
                            }
                        }
                        if (stage == "pick" || stage == "error" || stage == "working") {
                            Spacer(Modifier.height(10.dp))
                            TextButton(onClick = { if (stage != "working") finish() }) { Text("إغلاق") }
                        }
                    }
                }
            }
        }
        if (!launched) {
            launched = true
        }
    }

    private fun startCamera() {
        try {
            val file = CameraShots.newFile(this)
            cameraFile = file
            camera.launch(CameraShots.uri(this, file))
        } catch (e: Exception) {
            error = "مش قادر أفتح الكاميرا"
            stage = "error"
        }
    }

    private fun pickGallery() {
        try {
            gallery.launch(arrayOf("image/*"))
        } catch (e: Exception) {
            error = "مش قادر أفتح المعرض"
            stage = "error"
        }
    }

    private fun runOcr(file: File) {
        lifecycleScope.launch { runOcrOn(file) }
    }

    private suspend fun runOcrOn(file: File) {
        stage = "working"
        error = ""
        pct = -1
        status = "بقرأ النص من الصورة…"
        val settings = Settings(this)
        val langs = Ocr.langsOf(settings.ocrLang)
        val quality = settings.ocrQuality
        val res = withContext(Dispatchers.IO) {
            Ocr.recognize(this@ImageOcrActivity, file.absolutePath, langs, quality) { p ->
                runOnUiThread { pct = p }
            }
        }
        if (!res.ok) {
            runCatching { ModelDownloads.finish() }
            stage = "error"
            pct = -1
            error = res.message.ifBlank { "مش قادر أقرأ الصورة" }
            status = "القراءة فشلت"
        } else {
            imageFile = file
            text = res.text
            stage = "done"
            status = "النص اللي في الصورة:"
        }
    }

    private fun saveAsNote() {
        try {
            val clean = text.trim()
            val lines = clean.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            val blocks = ArrayList<Block>()
            imageFile?.let { f ->
                blocks.add(
                    Block(
                        type = BlockType.IMAGE,
                        imagePath = f.absolutePath,
                        imageName = f.name,
                        ocrText = clean
                    )
                )
            }
            if (lines.isEmpty()) {
                blocks.add(Block(spans = listOf(Span(clean))))
            } else {
                for (line in lines) blocks.add(Block(spans = listOf(Span(line))))
            }
            val title = clean.lineSequence().firstOrNull()?.trim()?.take(30).orEmpty().ifBlank { "OCR من صورة" }
            var doc = Doc(title = title, blocks = blocks)
            doc = NoteDates.withToday(doc)
            val saved = Documents.save(this, doc)
            ToastCompat.show(this, "اتحفظت ملاحظة بالنص")
            try {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        )
                        putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                        putExtra(MainActivity.EXTRA_OPEN_DOC, saved.id)
                    }
                )
            } catch (e: Exception) {
            }
            finish()
        } catch (e: Exception) {
            ToastCompat.show(this, "مقدرتش أحفظ الملاحظة", true)
        }
    }
}
