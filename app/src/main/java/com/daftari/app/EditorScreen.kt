package com.daftari.app

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

/** تبويب المحرر: قائمة الملاحظات، السلة، أو ملاحظة مفتوحة. */

@Composable
fun NoteEditorLegacy(docId: String, settings: Settings, onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loaded by remember(docId) { mutableStateOf<Doc?>(null) }

    LaunchedEffect(docId) {
        loaded = withContext(Dispatchers.IO) { Documents.load(context, docId) }
    }

    LaunchedEffect(docId) {
        runCatching { DocTouch.opened(context, docId) }
    }

    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("بيحمّل الملاحظة…")
        }
        return
    }

    val startDoc = loaded ?: Documents.newDoc().copy(id = docId)
    val state = remember(docId, startDoc.id) {
        EditorState(context, startDoc, settings.editorFontSize)
    }

    fun startAutoOcr(block: Block) {
        val path = if (block.annotatedPath.isNotBlank()) block.annotatedPath else block.imagePath
        runCatching { state.save() }
        AutoOcr.start(context, state.doc.id, block.id, path) { text ->
            state.setBlockOcr(block.id, text)
            runCatching { state.save() }
        }
    }


    var showExports by remember { mutableStateOf(false) }
    var showRecordings by remember { mutableStateOf(false) }
    var showHighlights by remember { mutableStateOf(false) }
    var showClassify by remember { mutableStateOf(false) }
    var showReminder by remember { mutableStateOf(false) }
    var showRecordClip by remember { mutableStateOf(false) }
    var showTableCreate by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showHome by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var editingTable by remember { mutableStateOf<Block?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reminderTick by remember { mutableIntStateOf(0) }
    var annotating by remember { mutableStateOf<Block?>(null) }
    var editingInk by remember { mutableStateOf<Block?>(null) }
    var anchorMode by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf("") }
    var ocrBlock by remember { mutableStateOf<Block?>(null) }
    var showDatePick by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var duplicateDateNote by remember { mutableStateOf<Doc?>(null) }
    var savedOnce by remember(docId) { mutableStateOf(false) }
    var smartDismissed by remember(docId) { mutableStateOf(false) }
    var smartTick by remember { mutableIntStateOf(0) }
    var fullWriting by remember(docId) { mutableStateOf(settings.writeFullDefault) }
    var showToolOrder by remember { mutableStateOf(false) }
    var toolOrder by remember { mutableStateOf(EditorToolsStore.savedOrder(context)) }
    var barPx by remember { mutableIntStateOf(0) }
    var viewportPx by remember { mutableIntStateOf(0) }
    var trText by remember { mutableStateOf<String?>(null) }
    // ٥٫٣٣: وضع القراءة للبحث في النص المحدد + مزوّد شريط التحديد العربي
    var readerOpen by remember { mutableStateOf(false) }
    var readerQuery by remember { mutableStateOf<String?>(null) }

    DisposableEffect(state) {
        V533Sel.selectionText = {
            runCatching {
                val b = state.currentBlock()
                if (b != null) {
                    val len = b.text.length
                    val a = minOf(state.selStart, state.selEnd).coerceIn(0, len)
                    val z = maxOf(state.selStart, state.selEnd).coerceIn(0, len)
                    if (z > a) b.text.substring(a, z) else ""
                } else ""
            }.getOrDefault("")
        }
        V533Sel.copyAll = { V533.copyAll(context, state.doc.plainText) }
        V533Sel.onSearch = { t ->
            readerQuery = t.trim().take(60)
            readerOpen = true
        }
        onDispose { V533Sel.clearHost() }
    }

    // حفظ تلقائي بعد توقّف الكتابة
    LaunchedEffect(
        state.doc.blocks,
        state.doc.title,
        state.doc.color,
        state.doc.reminderAt,
        state.doc.pinned,
        state.doc.folder,
        settings.autosave
    ) {
        if (settings.autosave) {
            delay(900)
            state.save()
            savedOnce = true
        }
    }

    DisposableEffect(state) {
        onDispose {
            // حفظ أخير عند الخروج من الملاحظة (من غير لمس حالة الواجهة)
            Documents.save(context, state.doc)
        }
    }

    val dictation = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = words?.firstOrNull()
            if (!text.isNullOrBlank()) state.insertText(text.trim() + " ")
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val file = withContext(Dispatchers.IO) { Images.import(context, uri) }
                if (file == null) {
                    ToastCompat.show(context, "مش قادر أضيف الصورة")
                } else {
                    val blk = state.insertImageBlock(file.name, file.absolutePath)
                    ToastCompat.show(context, "اتضافت الصورة في الملاحظة")
                    startAutoOcr(blk)
                }
            }
        }
    }

    val cameraFileState = cameraFile
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val shot = cameraFileState
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            val blk = state.insertImageBlock(shot.name, shot.absolutePath)
            ToastCompat.show(context, "اتضافت صورة الكاميرا في الملاحظة")
            startAutoOcr(blk)
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val name = PdfFiles.displayName(context, uri)
                    val file = PdfFiles.import(context, uri)
                    if (file == null) null else name to file
                }
                if (result == null) {
                    ToastCompat.show(context, "مش قادر أضيف الملف")
                } else {
                    state.insertPdfBlock(result.first, result.second.absolutePath)
                    ToastCompat.show(context, "اتضاف ملف PDF في الملاحظة")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val name = withContext(Dispatchers.IO) { ImportDoc.displayName(context, uri) }
                val mime = try {
                    context.contentResolver.getType(uri) ?: ""
                } catch (e: Exception) {
                    ""
                }
                val res = withContext(Dispatchers.IO) {
                    ImportDoc.fromUri(context, uri, name, mime)
                }
                busy = false
                val imported = res.doc
                if (!res.ok || imported == null) {
                    ToastCompat.show(context, res.message.ifBlank { "الاستيراد فشل" }, true)
                } else {
                    val added = state.insertBlocks(imported.blocks)
                    state.save()
                    ToastCompat.show(context, "اتضاف ${imported.blocks.size} مقطع من الملف")
                    for (b in added) {
                        if (b.type == BlockType.IMAGE) startAutoOcr(b)
                        if (b.type == BlockType.AUDIO && settings.autoTranscribeAudio &&
                            Transcribe.isReady(context)
                        ) {
                            state.save()
                            AudioBlockTranscribe.start(context, state.doc.id, b.id, b.audioPath) { text ->
                                state.setBlockTranscript(b.id, text)
                                runCatching { state.save() }
                            }
                        }
                    }
                }
            }
        }
    }

    fun runOcr(target: Block) {
        val path = if (target.annotatedPath.isNotBlank()) target.annotatedPath else target.imagePath
        if (path.isBlank()) {
            ToastCompat.show(context, "مفيش صورة أقرأ منها")
            return
        }
        ocrBusy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                Ocr.recognize(context, path, Ocr.langsOf(settings.ocrLang), settings.ocrQuality)
            }
            ocrBusy = false
            if (!res.ok) {
                ToastCompat.show(context, res.message.ifBlank { "القراءة فشلت" }, true)
            } else {
                ocrText = res.text
                ocrBlock = target
            }
        }
    }

    fun startCamera() {
        try {
            val file = CameraShots.newFile(context)
            cameraFile = file
            cameraLauncher.launch(CameraShots.uri(context, file))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أفتح الكاميرا")
        }
    }

    fun pickPdf() {
        try {
            pdfPicker.launch(arrayOf("application/pdf"))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أفتح اختيار الملفات")
        }
    }

    fun startDictation() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم وأنا هكتب")
        }
        try {
            dictation.launch(intent)
        } catch (e: Exception) {
            ToastCompat.show(context, "محرك التعرف على الصوت مش متاح")
        }
    }

    fun exportDocx(open: Boolean) {
        scope.launch {
            busy = true
            val f = withContext(Dispatchers.IO) {
                runCatching { Exporter.docx(context, state.doc) }.getOrNull()
            }
            busy = false
            if (f == null) {
                ToastCompat.show(context, "التصدير فشل")
            } else if (open) {
                Exporter.openInWord(context, f)
            } else {
                Exporter.shareFile(context, f, Exporter.DOCX_MIME, "مشاركة Word")
            }
        }
    }

    fun exportPdf() {
        scope.launch {
            busy = true
            val f = withContext(Dispatchers.IO) {
                runCatching { Exporter.pdf(context, state.doc) }.getOrNull()
            }
            busy = false
            if (f == null) {
                ToastCompat.show(context, "التصدير فشل")
            } else {
                Exporter.shareFile(context, f, Exporter.PDF_MIME, "مشاركة PDF")
            }
        }
    }

    fun pickReminderTime() {
        val cal = Calendar.getInstance()
        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val c = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, month)
                            set(Calendar.DAY_OF_MONTH, day)
                            set(Calendar.HOUR_OF_DAY, hour)
                            set(Calendar.MINUTE, minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        val at = c.timeInMillis
                        if (at <= System.currentTimeMillis() + 5000) {
                            ToastCompat.show(context, "الوقت ده فات — اختار وقت جاي")
                        } else {
                            val saved = state.save()
                            NoteReminders.save(context, saved.id, saved.displayTitle, at)
                            state.setReminderAt(at)
                            state.save()
                            reminderTick++
                            ToastCompat.show(context, "التذكير اتضبط على " + Tools.stamp(at))
                        }
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    false
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fun toggleLock() {
        if (!NoteLock.canLock(context)) {
            ToastCompat.show(context, "لازم تضبط قفل شاشة أو بصمة على الموبايل الأول", true)
            return
        }
        val before = state.doc.locked
        state.setLocked(!before)
        state.save()
        ToastCompat.show(
            context,
            if (before) "القفل اتلغى" else "الملاحظة اتقفلت 🔒"
        )
    }

    fun convertToTask() {
        val cal = Calendar.getInstance()
        DatePickerDialog(
            context,
            { _, year, month, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val c = Calendar.getInstance().apply {
                            set(Calendar.YEAR, year)
                            set(Calendar.MONTH, month)
                            set(Calendar.DAY_OF_MONTH, day)
                            set(Calendar.HOUR_OF_DAY, hour)
                            set(Calendar.MINUTE, minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        val at = c.timeInMillis
                        if (at <= System.currentTimeMillis() + 5000) {
                            ToastCompat.show(context, "الوقت ده فات — اختار وقت جاي")
                        } else {
                            val saved = state.save()
                            NoteTasks.save(context, saved.id, saved.displayTitle, at)
                            state.setTaskAt(at)
                            state.save()
                            reminderTick++
                            ToastCompat.show(context, "بقت مهمة على " + Tools.stamp(at))
                        }
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    false
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    val reminder = remember(reminderTick, docId) { NoteReminders.forNote(context, docId) }

    val annotateTarget = annotating
    if (annotateTarget != null) {
        V535ImageEditScreen(
            block = annotateTarget,
            onClose = { annotating = null },
            onSaved = { path, strokes ->
                state.setImageAnnotation(annotateTarget.id, path, strokes)
                state.save()
                annotating = null
            }
        )
        return
    }

    if (scanning) {
        DocScanScreen(
            onClose = { scanning = false },
            onInsert = { files ->
                if (files.isNotEmpty()) {
                    val added = state.addImageBlocks(files.map { it.name to it.absolutePath })
                    state.save()
                    ToastCompat.show(context, "اتضافت ${files.size} صفحة في الملاحظة")
                    for (b in added) startAutoOcr(b)
                }
            },
            onText = { text ->
                if (text.isNotBlank()) {
                    state.insertParagraphs(text)
                    state.save()
                    ToastCompat.show(context, "اتضاف نص الصفحات في الملاحظة")
                }
            }
        )
        return
    }

    if (readerOpen) {
        ReaderScreen(
            doc = state.doc,
            onClose = {
                readerOpen = false
                readerQuery = null
            },
            initialQuery = readerQuery
        )
        return
    }

    val density = LocalDensity.current
    val barDp = with(density) { barPx.toDp() }
    val extraBottom = when {
        fullWriting -> 48.dp
        settings.saveBarFloat -> barDp + 120.dp
        else -> 120.dp
    }
    val bottomPad = extraBottom + 12.dp
    LaunchedEffect(fullWriting, settings.saveBarFloat, barPx, viewportPx) {
        V5261Scroll.density = density.density
        V5261Scroll.viewportPx = viewportPx.toFloat()
        V5261Scroll.extraBottomPx = with(density) { extraBottom.toPx() }
    }
    val trSelection: String = run {
        if (!settings.translateEnabled) return@run ""
        val b = state.currentBlock() ?: return@run ""
        val len = b.text.length
        val a = minOf(state.selStart, state.selEnd).coerceIn(0, len)
        val z = maxOf(state.selStart, state.selEnd).coerceIn(0, len)
        if (z > a) b.text.substring(a, z) else ""
    }
    val tools: List<EdTool> = EditorToolsStore.apply(
        listOf(
            EdTool("bold", "B", "عريض") { state.toggleBold() },
            EdTool("italic", "I", "مائل") { state.toggleItalic() },
            EdTool("underline", "U̲", "تحته خط") { state.toggleUnderline() },
            EdTool("highlight", "🖍", "لون التظليل") { showHighlights = true },
            EdTool("heading", "H", "عنوان كبير") { state.setBlockType(BlockType.HEADING) },
            EdTool("bullet", "•", "نقطة") { state.setBlockType(BlockType.BULLET) },
            EdTool("numbered", "1.", "ترقيم") { state.setBlockType(BlockType.NUMBERED) },
            EdTool("align", "≡", "محاذاة") { state.cycleAlign() },
            EdTool("size_up", "A+", "تكبير الخط") { state.changeSize(2f) },
            EdTool("size_down", "A-", "تصغير الخط") { state.changeSize(-2f) },
            EdTool("date", "📅", "إدراج التاريخ") { state.insertDate() },
            EdTool("image", "🖼", "صورة من المعرض") { imagePicker.launch(arrayOf("image/*")) },
            EdTool("camera", "📷", "صورة بالكاميرا") { startCamera() },
            EdTool("pdf", "📄", "ملف PDF") { pickPdf() },
            EdTool("check", "☑", "مربع تحقق") { state.insertCheckBlock() },
            EdTool("table", "▦", "جدول") { showTableCreate = true },
            EdTool("recordings", "🔗", "تسجيل من المسجل") { showRecordings = true },
            EdTool("dictate", "🎙", "إملاء صوتي") { startDictation() },
            EdTool("clip", "⏺", "تسجيل مقطع") { showRecordClip = true },
            EdTool("classify", "🏷", "تصنيف: فولدر ووسم") { showClassify = true },
            EdTool("reminder", "🔔", "تذكير") { showReminder = true },
            EdTool("ink", "✍", "رسم بالخط") {
                val fresh = state.insertInkBlock()
                editingInk = fresh
            },
            EdTool("anchor", "🎯", "علامة موضع") { anchorMode = !anchorMode },
            EdTool("scan", "📑", "مسح مستندات") { scanning = true },
            EdTool("import", "📥", "استيراد ملف") { importLauncher.launch(arrayOf("*/*")) },
            EdTool("undo", "↶", "تراجع") { state.undo() },
            EdTool("redo", "↷", "إعادة") { state.redo() },
            EdTool("translate", "🌐", "ترجمة النص المحدد") {
                if (trSelection.isNotBlank()) trText = trSelection
                else ToastCompat.show(context, "علّم على النص اللي عايز تترجمه الأول")
            }
        ),
        toolOrder
    )
    Column(Modifier.fillMaxSize()) {
        if (!fullWriting) {
        // شريط علوي: رجوع + أدوات الملف
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                state.save()
                onClose()
            }) { Text("‹ رجوع") }
            Spacer(Modifier.width(4.dp))
            Text(
                if (busy) "بيجهّز الملف…" else ("آخر حفظ: " + (if (state.lastSavedAt > 0) Tools.clock(state.lastSavedAt) else "—")),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { showClassify = true }) { Text("🏷 تصنيف") }
            TextButton(onClick = { showDatePick = true }) { Text("📅 التاريخ") }
            TextButton(onClick = { showExports = true }) { Text("ملف") }
        }

        OutlinedTextField(
            value = state.doc.title,
            textStyle = dirTextStyle(state.doc.title),
            onValueChange = { state.setTitle(it) },
            label = { Text("عنوان الملاحظة") },
            singleLine = true,
            modifier = Modifier
                .keepInViewOnFocus()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        )

        if (settings.smartSuggest && savedOnce && !smartDismissed &&
            state.doc.folder.isBlank() && state.doc.tags.isEmpty()
        ) {
            val sug = remember(smartTick, savedOnce, settings.smartSuggest) {
                runCatching { SmartSuggest.noteSuggestion(context) }.getOrNull()
            }
            if (sug != null) {
                SmartSuggestBar(
                    suggestion = sug,
                    onAccept = {
                        if (sug.folder.isNotBlank()) state.setFolder(sug.folder)
                        if (sug.tag.isNotBlank()) state.setTags(state.doc.tags + sug.tag)
                        state.save()
                        smartDismissed = true
                        ToastCompat.show(context, "اتضاف للاقتراح")
                    },
                    onDismiss = {
                        SmartSuggest.dismiss(context, "note")
                        smartDismissed = true
                    }
                )
            }
        }

        if (settings.autoTitle && state.doc.title.isBlank()) {
            val suggestion = remember(state.doc.blocks) {
                state.doc.blocks.firstOrNull { it.text.isNotBlank() }?.text?.trim()?.take(60).orEmpty()
            }
            if (suggestion.isNotBlank()) {
                TextButton(
                    onClick = {
                        state.setTitle(suggestion)
                        state.save()
                        ToastCompat.show(context, "العنوان اتكتب من أول سطر")
                    },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) { Text("✨ أول سطر كعنوان: " + suggestion) }
            }
        }

        if (reminder != null) {
            Text(
                "🔔 تذكير: " + Tools.stamp(reminder.at),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }

        // ٥٫٢١: شريحة «ذكّرني؟» — بتفهم التاريخ/الوقت من نص الملاحظة وتضبط التذكير بضغطة
        if (settings.smartReminder && reminder == null) {
            val smartAt = remember(state.doc.blocks) { SmartDates.parse(state.doc.plainText) }
            if (smartAt != null) {
                TextButton(
                    onClick = {
                        val saved = state.save()
                        NoteReminders.save(context, saved.id, saved.displayTitle, smartAt)
                        state.setReminderAt(smartAt)
                        state.save()
                        reminderTick++
                        ToastCompat.show(context, "التذكير اتضبط على " + Tools.stamp(smartAt))
                    },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) { Text("⏰ ذكّرني؟ " + SmartDates.chipLabel(smartAt)) }
            }
        }

        val noteTask = remember(reminderTick, docId) { NoteTasks.forNote(context, docId) }
        if (noteTask != null) {
            Text(
                "🎯 مهمة: " + Tools.stamp(noteTask.at),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }

        if (settings.noteTasks && noteTask == null) {
            TaskSuggestionChip(
                text = state.doc.plainText,
                onAccept = { s ->
                    NoteTasks.save(context, docId, s.title, s.at)
                    state.setTaskAt(s.at)
                    state.save()
                    reminderTick++
                    ToastCompat.show(context, "المهمة اتضافت: " + s.title)
                }
            )
        }
        if (settings.autoSummary) {
            val plain = state.doc.plainText
            val isTranscript = state.doc.kind == "transcript" || state.doc.title.startsWith("تفريغ")
            if (plain.length > 1000 || (isTranscript && plain.length > 120)) {
                val bullets = remember(plain) {
                    runCatching { AutoSummary.cached(docId, plain) }.getOrDefault(emptyList())
                }
                if (bullets.isNotEmpty()) SummaryBar(bullets)
            }
        }

        if (state.doc.locked) {
            Text(
                "🔒 الملاحظة مقفولة",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }

        Spacer(Modifier.height(4.dp))

        }
        if (anchorMode) {
            AnchorRecorderBar(
                onAnchor = { path, name, offset ->
                    state.insertAnchorBlock(path, name, offset)
                    state.save()
                },
                onEnd = { path, name ->
                    state.insertAudioBlock(name, path)
                    state.save()
                },
                onClose = { anchorMode = false }
            )
        }

        if (!fullWriting) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorFormatMenu(tools = tools, onOpenOrder = { showToolOrder = true })
                Spacer(Modifier.weight(1f))
                if (trSelection.isNotBlank()) {
                    TextButton(
                        onClick = { trText = trSelection },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) { Text("🌐 ترجم", fontSize = 12.sp) }
                }
                TextButton(
                    onClick = {
                        state.save()
                        fullWriting = true
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) { Text("⛶ وضع الكتابة الكامل", fontSize = 12.sp) }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewportPx = it.height }
        ) {
            EditorPage(
                themeId = settings.themeId,
                styleId = settings.pageStyle,
                modifier = Modifier.fillMaxSize()
            ) {
            var number = 0
            for (b in state.doc.blocks) {
                if (b.type == BlockType.NUMBERED) number++ else number = 0
                BlockRow(
                    block = b,
                    active = b.id == state.activeId,
                    fontSize = settings.editorFontSize,
                    number = number,
                    selStart = state.selStart,
                    selEnd = state.selEnd,
                    onActivate = { offset -> state.activate(b.id, offset) },
                    onChange = { spans, selection ->
                        state.onTextChange(b.id, spans, selection)
                    },
                    onEditTable = { editingTable = b },
                    onToggleCheck = { state.toggleCheck(b.id) },
                    onAnnotate = { annotating = it },
                    onEditInk = { editingInk = it },
                    onExtractText = { target -> runOcr(target) },
                    onSaveOcr = { b, text ->
                        state.setBlockOcr(b.id, text)
                        state.save()
                    },
                    onTranscribeAudio = { b ->
                        if (b.audioPath.isNotBlank()) {
                            state.save()
                            AudioBlockTranscribe.start(
                                context,
                                state.doc.id,
                                b.id,
                                b.audioPath
                            ) { text ->
                                state.setBlockTranscript(b.id, text)
                                runCatching { state.save() }
                            }
                        }
                    },
                    onDeleteBlock = {
                        if (b.type == BlockType.PARAGRAPH || b.type == BlockType.HEADING ||
                            b.type == BlockType.BULLET || b.type == BlockType.NUMBERED
                        ) {
                            state.activate(b.id, 0)
                            state.deleteActiveBlock()
                        } else {
                            state.removeBlock(b.id)
                        }
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { state.addBlockAfter() }) { Text("+ مقطع") }
                OutlinedButton(onClick = {
                    if (state.doc.blocks.isNotEmpty()) {
                        state.activate(state.doc.blocks.last().id, 0)
                        state.addBlockAfter()
                    }
                }) { Text("+ في الآخر") }
            }
                Spacer(Modifier.height(bottomPad))
            }
            if (!fullWriting && settings.saveBarFloat) {
                FloatingSaveBar(
                    words = state.doc.wordCount,
                    readLabel = ReadingTime.label(state.doc.wordCount),
                    showWords = settings.wordCount,
                    onSave = {
                        state.save()
                        savedOnce = true
                        ToastCompat.show(context, "اتحفظ")
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp)
                        .onSizeChanged { barPx = it.height }
                )
            }
            if (fullWriting) {
                if (trSelection.isNotBlank()) {
                    TextButton(
                        onClick = { trText = trSelection },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .height(30.dp)
                    ) { Text("🌐 ترجم", fontSize = 12.sp) }
                }
                TextButton(
                    onClick = {
                        state.save()
                        fullWriting = false
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .height(30.dp)
                ) { Text("✕ خروج", fontSize = 12.sp) }
            }
        }

        if (!fullWriting && !settings.saveBarFloat) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (settings.wordCount) {
                        "${state.doc.wordCount} كلمة • " + ReadingTime.label(state.doc.wordCount)
                    } else {
                        ReadingTime.label(state.doc.wordCount)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    state.save()
                    savedOnce = true
                    ToastCompat.show(context, "اتحفظ")
                }) { Text("حفظ") }
            }
        }
    }

    if (showToolOrder) {
        ToolOrderDialog(
            tools = tools,
            initial = EditorToolsStore.apply(tools, toolOrder).map { it.id },
            onSave = { ids ->
                toolOrder = ids
                EditorToolsStore.saveOrder(context, ids)
                showToolOrder = false
                ToastCompat.show(context, "اتحفظ ترتيب الأدوات")
            },
            onCancel = { showToolOrder = false }
        )
    }


    // قائمة الملف
    Box {
        DropdownMenu(expanded = showExports, onDismissRequest = { showExports = false }) {
            DropdownMenuItem(text = { Text("ℹ️ تفاصيل") }, onClick = {
                showExports = false
                showDetails = true
            })
            DropdownMenuItem(text = { Text("تصدير Word ومشاركة") }, onClick = {
                showExports = false
                exportDocx(false)
            })
            DropdownMenuItem(text = { Text("فتح في Word") }, onClick = {
                showExports = false
                exportDocx(true)
            })
            DropdownMenuItem(text = { Text("تصدير PDF") }, onClick = {
                showExports = false
                exportPdf()
            })
            DropdownMenuItem(text = { Text("🖼 مشاركة كصورة") }, onClick = {
                showExports = false
                scope.launch {
                    busy = true
                    val f = withContext(Dispatchers.IO) { NoteImageShare.render(context, state.doc) }
                    busy = false
                    if (f == null) {
                        ToastCompat.show(context, "مش قادر أجهّز الصورة")
                    } else {
                        Exporter.shareFile(context, f, "image/png", "مشاركة الملاحظة كصورة")
                    }
                }
            })
            DropdownMenuItem(text = {
                Text(if (state.doc.locked) "🔓 إلغاء قفل الملاحظة" else "🔒 قفل الملاحظة")
            }, onClick = {
                showExports = false
                toggleLock()
            })
            if (settings.noteTasks) {
                DropdownMenuItem(text = { Text("🎯 حوّلها لمهمة بموعد") }, onClick = {
                    showExports = false
                    convertToTask()
                })
            }
            DropdownMenuItem(text = { Text("مشاركة نص") }, onClick = {
                showExports = false
                Exporter.shareText(context, state.doc.plainText)
            })
            DropdownMenuItem(text = { Text("مشاركة على واتساب") }, onClick = {
                showExports = false
                Exporter.shareWhatsApp(context, state.doc.plainText)
            })
            DropdownMenuItem(text = { Text("نسخ النص") }, onClick = {
                showExports = false
                Exporter.copy(context, state.doc.plainText)
            })
            DropdownMenuItem(text = { Text("📋 نسخ الكل") }, onClick = {
                showExports = false
                V533.copyAll(context, state.doc.plainText)
            })
            DropdownMenuItem(text = {
                Text(if (state.doc.pinned) "📌 إلغاء التثبيت" else "📌 تثبيت الملاحظة فوق")
            }, onClick = {
                showExports = false
                state.setPinned(!state.doc.pinned)
                state.save()
                ToastCompat.show(
                    context,
                    if (state.doc.pinned) "الملاحظة اتثبتت فوق" else "التثبيت اتلغى"
                )
            })
            DropdownMenuItem(text = { Text("📁 المجلد") }, onClick = {
                showExports = false
                showFolders = true
            })
            DropdownMenuItem(text = { Text("📲 إضافة للشاشة الرئيسية") }, onClick = {
                showExports = false
                showHome = true
            })
            DropdownMenuItem(text = { Text("🕘 النسخ السابقة") }, onClick = {
                showExports = false
                state.save()
                showHistory = true
            })
            DropdownMenuItem(text = { Text("حذف المقطع الحالي") }, onClick = {
                showExports = false
                state.deleteActiveBlock()
            })
        }
    }

    if (showHighlights) {
        PaletteDialog(
            title = "لون التظليل — على الكلمة أو الجملة المحدّدة",
            colors = Palette.highlights,
            onDismiss = { showHighlights = false },
            onPick = { argb ->
                state.setHighlight(argb)
                showHighlights = false
            }
        )
    }

    if (showClassify) {
        NoteClassifyDialog(
            doc = state.doc,
            folders = remember { Documents.folders(Documents.list(context)) },
            allTags = remember { allNoteTags(context) },
            onDismiss = { showClassify = false },
            onFolder = { name ->
                state.setFolder(name)
                state.save()
                if (name.isNotBlank()) {
                    runCatching {
                        SmartSuggest.recordNote(context, name, state.doc.tags.lastOrNull().orEmpty())
                    }
                }
            },
            onColor = { argb ->
                state.setNoteColor(argb)
                state.save()
            },
            onTags = { list ->
                state.setTags(list)
                state.save()
                val lastTag = list.lastOrNull().orEmpty()
                if (lastTag.isNotBlank()) {
                    runCatching { SmartSuggest.recordNote(context, state.doc.folder, lastTag) }
                }
            }
        )
    }

    if (showReminder) {
        ReminderDialog(
            reminder = reminder,
            onDismiss = { showReminder = false },
            onPickTime = {
                showReminder = false
                pickReminderTime()
            },
            onCancel = {
                NoteReminders.cancel(context, docId)
                state.setReminderAt(0L)
                state.save()
                reminderTick++
                showReminder = false
                ToastCompat.show(context, "التذكير اتلغى")
            }
        )
    }

    if (showRecordings) {
        RecordingPicker(
            onDismiss = { showRecordings = false },
            onPick = { item ->
                state.insertAudioBlock(item.name, item.file.absolutePath)
                RecNoteLinks.link(context, item.file.absolutePath, state.doc.id)
                showRecordings = false
            }
        )
    }

    if (showRecordClip) {
        RecordClipDialog(
            noteTitle = state.doc.displayTitle,
            onDismiss = { showRecordClip = false },
            onSaved = { file ->
                state.insertAudioBlock(file.nameWithoutExtension, file.absolutePath)
                RecNoteLinks.link(context, file.absolutePath, state.doc.id)
                showRecordClip = false
                ToastCompat.show(context, "اتضاف المقطع في الملاحظة")
            }
        )
    }

    if (showTableCreate) {
        TableSizeDialog(
            onDismiss = { showTableCreate = false },
            onCreate = { rows, cols ->
                val block = state.insertTable(List(rows) { List(cols) { "" } })
                showTableCreate = false
                editingTable = block
            }
        )
    }

    val table = editingTable
    if (table != null) {
        TableEditorDialog(
            initial = table.rows,
            onDismiss = { editingTable = null },
            onSave = { rows ->
                state.updateTable(table.id, rows)
                editingTable = null
                state.save()
            }
        )
    }

    if (showFolders) {
        FolderPickerDialog(
            current = state.doc.folder,
            onDismiss = { showFolders = false },
            onPick = { name ->
                state.setFolder(name)
                state.save()
                if (name.isNotBlank()) {
                    runCatching {
                        SmartSuggest.recordNote(context, name, state.doc.tags.lastOrNull().orEmpty())
                    }
                }
                showFolders = false
                ToastCompat.show(
                    context,
                    if (name.isBlank()) "الملاحظة بقت بدون مجلد" else "اتنقلت لمجلد «$name»"
                )
            }
        )
    }

    if (showHome) {
        AlertDialog(
            onDismissRequest = { showHome = false },
            title = { Text("إضافة للشاشة الرئيسية") },
            text = {
                Column {
                    Text(
                        "اختار الشكل اللي تحبه للملاحظة «${state.doc.displayTitle.take(30)}».",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            showHome = false
                            state.save()
                            val ok = NoteWidgets.pinShortcut(context, state.doc)
                            ToastCompat.show(
                                context,
                                if (ok) "اختار مكان الاختصار على الشاشة الرئيسية" else "الشاشة الرئيسية مش بتدعم الاختصارات",
                                !ok
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("🔗 اختصار يفتح الملاحظة") }
                    TextButton(
                        onClick = {
                            showHome = false
                            state.save()
                            val ok = NoteWidgets.pinWidget(context, state.doc.id, small = false)
                            ToastCompat.show(
                                context,
                                if (ok) "اختار مكان الويدجت ٤×١ على الشاشة الرئيسية" else "الشاشة الرئيسية مش بتدعم الويدجتس",
                                !ok
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("▭ ويدجت ٤×١: العنوان + فتح/تسجيل/صورة") }
                    TextButton(
                        onClick = {
                            showHome = false
                            state.save()
                            val ok = NoteWidgets.pinWidget(context, state.doc.id, small = true)
                            ToastCompat.show(
                                context,
                                if (ok) "اختار مكان الويدجت ١×١ على الشاشة الرئيسية" else "الشاشة الرئيسية مش بتدعم الويدجتس",
                                !ok
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("▫ ويدجت ١×١ صغير") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHome = false }) { Text("إغلاق") }
            }
        )
    }

    if (showHistory) {
        NoteHistoryDialog(
            docId = docId,
            onDismiss = { showHistory = false },
            onRestored = { restored ->
                showHistory = false
                state.loadRestored(restored)
                ToastCompat.show(context, "رجعت للنسخة القديمة")
            }
        )
    }

    val inkTarget = editingInk
    if (inkTarget != null) {
        InkEditorDialog(
            initial = inkTarget.inkData,
            onDismiss = { editingInk = null },
            onSave = { data ->
                state.setInkData(inkTarget.id, data)
                state.save()
                editingInk = null
            }
        )
    }

    if (ocrBusy) {
        BusyDialog(
            title = "قراءة النص من الصورة",
            message = "بقرأ العربي من الصورة. أول مرة بس بيتحمّل ملف اللغة (حجمه صغير) ومحتاج نت."
        )
    }

    val ocrTarget = ocrBlock
    if (ocrTarget != null) {
        TextResultDialog(
            title = "النص المستخرج",
            text = ocrText,
            confirmLabel = "أضفه للملاحظة",
            onConfirm = {
                state.insertParagraphs(ocrText, ocrTarget.id)
                state.save()
                ocrBlock = null
                ToastCompat.show(context, "اتضاف النص في الملاحظة")
            },
            onDismiss = { ocrBlock = null }
        )
    }
    if (showDetails) {
        val d = state.doc
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("تفاصيل الملاحظة") },
            text = {
                Column {
                    Text("تاريخ الإنشاء: " + Tools.stamp(d.createdAt), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text("آخر تعديل: " + Tools.stamp(d.updatedAt), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text("عدد الكلمات: " + d.wordCount + " كلمة", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text("المجلد: " + d.folder.ifBlank { "بدون مجلد" }, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text("تاريخ الملاحظة: " + NoteDates.display(NoteDates.docKey(d)), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text("تمام") }
            }
        )
    }

    if (showDatePick) {
        var pickCal by remember(showDatePick) { mutableStateOf(NoteDates.calOf(NoteDates.docKey(state.doc))) }
        fun setCal(c: java.util.Calendar) {
            val d = c.get(java.util.Calendar.DAY_OF_MONTH)
            val max = c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
            if (d > max) c.set(java.util.Calendar.DAY_OF_MONTH, max)
            pickCal = c
        }
        AlertDialog(
            onDismissRequest = { showDatePick = false },
            title = { Text("تاريخ الملاحظة") },
            text = {
                Column {
                    Text(
                        "التاريخ المختار: " + NoteDates.weekdayName(pickCal) + " " +
                            String.format(
                                java.util.Locale.US, "%02d-%02d-%04d",
                                pickCal.get(java.util.Calendar.DAY_OF_MONTH),
                                pickCal.get(java.util.Calendar.MONTH) + 1,
                                pickCal.get(java.util.Calendar.YEAR)
                            ),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    DateDropdown(
                        label = "اليوم",
                        value = NoteDates.weekdayName(pickCal),
                        options = NoteDates.weekdayNames.mapIndexed { idx, n -> (idx + 1).toString() to n }
                    ) { key ->
                        val target = key.toIntOrNull() ?: 1
                        val cur = pickCal.get(java.util.Calendar.DAY_OF_WEEK)
                        var d = target - cur
                        if (d > 3) d -= 7
                        if (d < -3) d += 7
                        val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.add(java.util.Calendar.DAY_OF_YEAR, d)
                        setCal(c)
                    }
                    DateDropdown(
                        label = "رقم اليوم",
                        value = pickCal.get(java.util.Calendar.DAY_OF_MONTH).toString(),
                        options = (1..pickCal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)).map { it.toString() to it.toString() }
                    ) { key ->
                        val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.set(java.util.Calendar.DAY_OF_MONTH, key.toIntOrNull() ?: 1)
                        setCal(c)
                    }
                    DateDropdown(
                        label = "الشهر",
                        value = NoteDates.monthName(pickCal),
                        options = NoteDates.monthNames.mapIndexed { idx, n -> idx.toString() to n }
                    ) { key ->
                        val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.set(java.util.Calendar.MONTH, key.toIntOrNull() ?: 0)
                        setCal(c)
                    }
                    DateDropdown(
                        label = "السنة",
                        value = pickCal.get(java.util.Calendar.YEAR).toString(),
                        options = ((pickCal.get(java.util.Calendar.YEAR) - 2)..(pickCal.get(java.util.Calendar.YEAR) + 6)).map { it.toString() to it.toString() }
                    ) { key ->
                        val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.set(java.util.Calendar.YEAR, key.toIntOrNull() ?: pickCal.get(java.util.Calendar.YEAR))
                        setCal(c)
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = {
                        val c = java.util.Calendar.getInstance()
                        c.set(java.util.Calendar.HOUR_OF_DAY, 12)
                        c.set(java.util.Calendar.MINUTE, 0)
                        c.set(java.util.Calendar.SECOND, 0)
                        c.set(java.util.Calendar.MILLISECOND, 0)
                        setCal(c)
                    }) { Text("النهاردة") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val newKey = NoteDates.keyOf(pickCal)
                    val existing = runCatching {
                        Documents.list(context)
                            .filter { it.id != docId && NoteDates.docKey(it) == newKey }
                            .minByOrNull { it.createdAt }
                    }.getOrNull()
                    state.setNoteDate(newKey)
                    state.save()
                    runCatching { NoteDateAlarms.schedule(context) }
                    showDatePick = false
                    if (existing != null) {
                        duplicateDateNote = existing
                    } else {
                        ToastCompat.show(context, "تاريخ الملاحظة: " + NoteDates.display(newKey))
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePick = false }) { Text("إلغاء") }
            }
        )
    }

    val dupNote = duplicateDateNote
    if (dupNote != null) {
        AlertDialog(
            onDismissRequest = { duplicateDateNote = null },
            title = { Text("تنبيه") },
            text = { Text("فيه ملاحظة بتاريخ اليوم ده: " + dupNote.displayTitle) },
            confirmButton = {
                TextButton(onClick = {
                    val targetId = dupNote.id
                    duplicateDateNote = null
                    try {
                        val i = Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                            putExtra(MainActivity.EXTRA_OPEN_DOC, targetId)
                        }
                        context.startActivity(i)
                    } catch (e: Exception) {
                    }
                }) { Text("افتحها") }
            },
            dismissButton = {
                TextButton(onClick = { duplicateDateNote = null }) { Text("كمّل") }
            }
        )
    }

    val trNow = trText
    if (trNow != null && settings.translateEnabled) {
        Tr27Dialog(
            sourceText = trNow,
            initialFrom = Tr27.resolveFrom(trNow, settings),
            onClose = { trText = null }
        )
    }

}

@Composable
private fun DateDropdown(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f))
        Box(Modifier.weight(1.3f)) {
            OutlinedButton(onClick = { open = true }) {
                Text(value + " ▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((k, lab) in options) {
                    DropdownMenuItem(
                        text = { Text(lab) },
                        onClick = {
                            open = false
                            onPick(k)
                        }
                    )
                }
            }
        }
    }
}

