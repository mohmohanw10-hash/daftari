package com.daftari.app

import android.content.Intent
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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ٥٫٢٤: شاشة ويدجت «استخراج نص ملف صوتي».
 * تفتح منتقي ملف صوتي على طول، تستورد الملف في مجلد التطبيق، تفرّغه بـ Vosk
 * (في الخلفية مع شريط تقدّم وتحميل الموديل أول مرة لو ناقص)، وبعدين تحفظ النص
 * في ملاحظة جديدة وتنسخه على الحافظة وتفتح الملاحظة.
 */
class AudioTextActivity : ComponentActivity() {

    private var status by mutableStateOf("اختار ملف صوتي")
    private var pct by mutableIntStateOf(-1)
    private var error by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var started by mutableStateOf(false)

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            if (!busy) finish()
        } else {
            handle(uri)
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
                            .padding(18.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "🎧 استخراج نص ملف صوتي",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        if (pct >= 0) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = (pct / 100f).coerceIn(0f, 1f),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (error.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(error, color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!busy) {
                                OutlinedButton(onClick = { launchPicker() }) {
                                    Text(if (error.isNotBlank()) "جرّب ملف تاني" else "اختيار ملف")
                                }
                            }
                            TextButton(onClick = {
                                if (!busy) finish()
                            }) { Text("إغلاق") }
                        }
                    }
                }
            }
        }
        if (!started) {
            started = true
            launchPicker()
        }
    }

    private fun launchPicker() {
        try {
            error = ""
            status = "اختار ملف صوتي من الجهاز"
            picker.launch(arrayOf("audio/*"))
        } catch (e: Exception) {
            error = "مش قادر أفتح اختيار الملفات"
        }
    }

    private fun handle(uri: Uri) {
        busy = true
        error = ""
        pct = -1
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
            if (!Transcribe.isReady(this@AudioTextActivity)) {
                status = "بينزّل موديل التفريغ العربي (٣١٨ م.ب) — مرة واحدة بس، سيبه شغال…"
                pct = 0
                val ok = withContext(Dispatchers.IO) {
                    Transcribe.downloadModel(this@AudioTextActivity) { p, _ ->
                        runOnUiThread { pct = p }
                    }
                }
                if (!ok) {
                    runCatching { ModelDownloads.finish() }
                    busy = false
                    pct = -1
                    error = "مش قادر أنزّل الموديل — جرّب لما يكون فيه نت كويس"
                    status = "التفريغ محتاج الموديل"
                    return@launch
                }
            }
            status = "بيفرّغ الملف لنص… (الملفات الطويلة بتاخد وقت)"
            val res = withContext(Dispatchers.IO) {
                Transcribe.transcribe(this@AudioTextActivity, file) { p ->
                    runOnUiThread { pct = p }
                }
            }
            if (!res.ok) {
                busy = false
                pct = -1
                error = res.message.ifBlank { "التفريغ فشل" }
                status = "مقدرتش أفرّغ الملف"
                return@launch
            }
            val baseName = name.substringBeforeLast('.').trim().ifBlank { file.nameWithoutExtension }
            val lines = TranscriptNotes.linesOf(res.text)
            val blocks = ArrayList<Block>()
            blocks.add(
                Block(
                    type = BlockType.AUDIO,
                    audioName = baseName,
                    audioPath = file.absolutePath,
                    transcript = res.text
                )
            )
            if (lines.isEmpty()) {
                blocks.add(Block(spans = listOf(Span(res.text))))
            } else {
                for (line in lines) blocks.add(Block(spans = listOf(Span(line))))
            }
            val saved = withContext(Dispatchers.IO) {
                var doc = Doc(title = "تفريغ: " + baseName, blocks = blocks)
                doc = NoteDates.withToday(doc)
                Documents.save(this@AudioTextActivity, doc)
            }
            runCatching { Exporter.copy(this@AudioTextActivity, res.text) }
            ToastCompat.show(this@AudioTextActivity, "اتحفظت ملاحظة بالنص واتنسخ على الحافظة")
            busy = false
            pct = 100
            openNote(saved.id)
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
