package com.daftari.app

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun NotesTab(settings: Settings, signals: UiSignals) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var docs by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var trash by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var openId by remember { mutableStateOf<String?>(null) }
    var showTrash by remember { mutableStateOf(false) }
    var readId by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var sort by remember { mutableStateOf(settings.noteSort) }
    var folderFilter by remember { mutableStateOf("") }
    var showFolders by remember { mutableStateOf(false) }
    var showPdfTool by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var showTasks by remember { mutableStateOf(false) }
    var showReminders by remember { mutableStateOf(false) }
    var lockedId by remember { mutableStateOf<String?>(null) }
    var showJournal by remember { mutableStateOf(false) }
    var v52Pane by remember { mutableStateOf("") }

    LaunchedEffect(reloadTick) {
        loading = true
        val result = withContext(Dispatchers.IO) {
            Documents.purgeExpired(context, settings.trashDays)
            Documents.list(context) to Documents.listTrash(context)
        }
        docs = result.first
        trash = result.second
        loading = false
    }

    LaunchedEffect(signals.note) {
        if (signals.note > 0) {
            val d = NoteDates.withToday(Documents.newDoc()).copy(folder = folderFilter)
            withContext(Dispatchers.IO) { Documents.save(context, d) }
            openId = d.id
            showTrash = false
            reloadTick++
            signals.note = 0
        }
    }

    LaunchedEffect(signals.tasks) {
        if (signals.tasks > 0) {
            showTasks = true
            signals.tasks = 0
        }
    }

    LaunchedEffect(signals.journal) {
        if (signals.journal > 0) {
            showJournal = true
            signals.journal = 0
        }
    }

    LaunchedEffect(signals.reminders) {
        if (signals.reminders > 0) {
            showReminders = true
            signals.reminders = 0
        }
    }

    // ٥٫٥٠: فتح ملف Word (.docx) كملاحظة غنية جديدة
    val wordImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) { ImportDoc.displayName(context, uri) }
                val mime = try {
                    context.contentResolver.getType(uri) ?: ""
                } catch (e: Exception) {
                    ""
                }
                val res = withContext(Dispatchers.IO) { ImportDoc.fromUri(context, uri, name, mime) }
                val imported = res.doc
                if (!res.ok || imported == null) {
                    ToastCompat.show(context, res.message.ifBlank { "الاستيراد فشل" }, true)
                } else {
                    val base = Documents.newDoc()
                    val d = NoteDates.withToday(
                        base.copy(
                            title = imported.title,
                            blocks = imported.blocks,
                            folder = folderFilter
                        )
                    )
                    withContext(Dispatchers.IO) { Documents.save(context, d) }
                    openId = d.id
                    showTrash = false
                    reloadTick++
                    ToastCompat.show(context, "اتفتح ملف Word كملاحظة جديدة ✓")
                }
            }
        }
    }

    LaunchedEffect(signals.openDocSignal) {
        if (signals.openDocSignal > 0) {
            val id = signals.openDoc
            if (id != null) {
                openId = id
                showTrash = false
                reloadTick++
            }
            signals.openDoc = null
            signals.openDocSignal = 0
        }
    }

    BackHandler(
        enabled = openId != null || showTrash || readId != null || showPdfTool ||
            showTasks || showJournal || showReminders || v52Pane.isNotBlank()
    ) {
        if (openId != null) {
            openId = null
            reloadTick++
        } else if (readId != null) {
            readId = null
        } else if (showPdfTool) {
            showPdfTool = false
        } else if (showTasks) {
            showTasks = false
        } else if (showReminders) {
            showReminders = false
        } else if (showJournal) {
            showJournal = false
        } else if (v52Pane.isNotBlank()) {
            v52Pane = ""
        } else {
            showTrash = false
        }
    }

    val current = openId
    val reading = readId?.let { id -> docs.firstOrNull { it.id == id } }

    when {
        current != null -> {
            NoteEditor(
                docId = current,
                settings = settings,
                onClose = {
                    openId = null
                    reloadTick++
                }
            )
        }
        reading != null -> {
            ReaderScreen(
                doc = reading,
                onClose = { readId = null }
            )
        }
        showPdfTool -> {
            ImagesToPdfScreen(onClose = { showPdfTool = false })
        }
        showJournal -> {
            JournalScreen(
                onClose = { showJournal = false },
                onOpenDoc = { id ->
                    showJournal = false
                    val doc = docs.firstOrNull { it.id == id }
                    if (doc != null && doc.locked) lockedId = id else openId = id
                }
            )
        }
        showTasks -> {
            NoteTasksScreen(
                onClose = { showTasks = false },
                onOpenNote = { id ->
                    showTasks = false
                    val doc = docs.firstOrNull { it.id == id }
                    if (doc != null && doc.locked) lockedId = id else openId = id
                }
            )
        }
        showReminders -> {
            NoteRemindersScreen(
                onClose = { showReminders = false },
                onOpenNote = { id ->
                    showReminders = false
                    val doc = docs.firstOrNull { it.id == id }
                    if (doc != null && doc.locked) lockedId = id else openId = id
                }
            )
        }
        v52Pane.isNotBlank() -> {
            when (v52Pane) {
                "backup" -> BackupPane(onClose = { v52Pane = "" })
                "export" -> MultiExportPane(onClose = { v52Pane = "" })
                "guide" -> GuideScreen(onClose = { v52Pane = "" })
                "vault" -> VaultPane(onClose = {
                    v52Pane = ""
                    reloadTick++
                })
                else -> V52HelpPane(onClose = { v52Pane = "" })
            }
        }
        showTrash -> {
            TrashScreen(
                items = trash,
                onBack = { showTrash = false },
                onRestore = { doc ->
                    scope.launch {
                        withContext(Dispatchers.IO) { Documents.restore(context, doc.id) }
                        reloadTick++
                    }
                },
                onDeleteForever = { doc ->
                    scope.launch {
                        withContext(Dispatchers.IO) { Documents.deleteForever(context, doc.id) }
                        reloadTick++
                    }
                },
                onEmpty = {
                    scope.launch {
                        withContext(Dispatchers.IO) { Documents.emptyTrash(context) }
                        reloadTick++
                    }
                }
            )
        }
        else -> {
            NotesList(
                docs = docs,
                loading = loading,
                query = query,
                sort = sort,
                listMode = settings.noteListMode,
                trashCount = trash.size,
                folderFilter = folderFilter,
                onQueryChange = { query = it },
                onSortChange = {
                    sort = it
                    settings.setNoteSort(it)
                },
                onToggleMode = {
                    settings.click()
                    settings.setNoteListMode(if (settings.noteListMode == "lines") "dots" else "lines")
                },
                onOpen = { doc -> if (doc.locked) lockedId = doc.id else openId = doc.id },
                onRead = { doc -> if (doc.locked) lockedId = doc.id else readId = doc.id },
                onNew = { showTemplates = true },
                onImportWord = { runCatching { wordImportLauncher.launch(arrayOf("*/*")) } },
                onTrashOpen = { showTrash = true },
                onPdfTool = { showPdfTool = true },
                onTasks = { showTasks = true },
                onJournal = { showJournal = true },
                onV52 = { v52Pane = it },
                onFolderFilter = { folderFilter = it },
                onManageFolders = { showFolders = true },
                onDelete = { doc ->
                    scope.launch {
                        withContext(Dispatchers.IO) { Documents.trash(context, doc.id) }
                        reloadTick++
                    }
                },
                onTogglePin = { doc ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            Documents.save(context, doc.copy(pinned = !doc.pinned))
                        }
                        reloadTick++
                    }
                },
                onUndoDelete = { doc ->
                    scope.launch {
                        withContext(Dispatchers.IO) { Documents.restore(context, doc.id) }
                        reloadTick++
                    }
                },
                onReload = { reloadTick++ }
            )
        }
    }

    if (showFolders) {
        FolderManagerDialog(
            docs = docs,
            onDismiss = { showFolders = false },
            onChanged = { reloadTick++ }
        )
    }

    if (showTemplates) {
        TemplatePickerDialog(
            onDismiss = { showTemplates = false },
            onPick = { tpl ->
                showTemplates = false
                val d = NoteDates.withToday((if (tpl == null) Documents.newDoc() else tpl.doc()).copy(folder = folderFilter))
                scope.launch {
                    withContext(Dispatchers.IO) { Documents.save(context, d) }
                    openId = d.id
                    reloadTick++
                }
            }
        )
    }

    val locked = lockedId
    if (locked != null) {
        LockPrompt(
            title = docs.firstOrNull { it.id == locked }?.displayTitle ?: "ملاحظة مقفولة",
            onCancel = { lockedId = null },
            onUnlocked = {
                openId = locked
                lockedId = null
                reloadTick++
            }
        )
    }
}

@Composable
private fun NotesList(
    docs: List<Doc>,
    loading: Boolean,
    query: String,
    sort: String,
    listMode: String,
    trashCount: Int,
    folderFilter: String,
    onQueryChange: (String) -> Unit,
    onSortChange: (String) -> Unit,
    onToggleMode: () -> Unit,
    onOpen: (Doc) -> Unit,
    onRead: (Doc) -> Unit,
    onNew: () -> Unit,
    onImportWord: () -> Unit = {},
    onTrashOpen: () -> Unit,
    onPdfTool: () -> Unit,
    onTasks: () -> Unit,
    onJournal: () -> Unit,
    onV52: (String) -> Unit,
    onFolderFilter: (String) -> Unit,
    onManageFolders: () -> Unit,
    onDelete: (Doc) -> Unit,
    onUndoDelete: (Doc) -> Unit,
    onTogglePin: (Doc) -> Unit = {},
    onReload: () -> Unit = {}
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val folders = Documents.folders(docs)
    val inFolder = docs.filter { folderFilter.isBlank() || it.folder.trim() == folderFilter }
    // ٥٫١٩: فلتر الألوان والوسوم
    var colorFilter by remember { mutableStateOf(0) }
    var tagFilter by remember { mutableStateOf("") }
    val filtered = Documents.sorted(Documents.search(inFolder, query), sort)
        .filter { colorFilter == 0 || it.color == colorFilter }
        .filter { tagFilter.isBlank() || it.tags.contains(tagFilter) }
    // ٥٫١٨: تاريخ الملاحظة — «النهاردة» ثابت فوق، والأيام الجاية مرتبة بالأقرب
    val todayKey = NoteDates.todayKey()
    val todayCount = inFolder.count { NoteDates.docKey(it) == todayKey }
    val todayDocs = filtered.filter { NoteDates.docKey(it) == todayKey }
    val futureKeys = filtered.map { NoteDates.docKey(it) }
        .filter { it > todayKey }.distinct().sorted()
    val pastDocs = filtered.filter { NoteDates.docKey(it) < todayKey }

    fun deleteWithUndo(doc: Doc) {
        onDelete(doc)
        scope.launch {
            val r = snackbar.showSnackbar(
                message = "«${doc.displayTitle.take(30)}» اتنقلت للسلة",
                actionLabel = "تراجع",
                duration = SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) onUndoDelete(doc)
        }
    }

    // ٥٫٥٥: تحديد متعدد — الضغطة المطوّلة على أي ملاحظة فيها «☑️ تحديد»، وبعدها تعلّم أكتر من ملاحظة وتنفّذ عليهم إجراء
    var selectMode by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var bulkClassify by remember { mutableStateOf(false) }

    fun exitSelect() {
        selectMode = false
        selected.clear()
    }

    fun startSelect(id: String) {
        selectMode = true
        if (!selected.contains(id)) selected.add(id)
    }

    fun toggleSelect(id: String) {
        if (selected.contains(id)) selected.remove(id) else selected.add(id)
        if (selected.isEmpty()) selectMode = false
    }

    fun bulkSave(transform: (Doc) -> Doc) {
        val ids = selected.toSet()
        val targets = docs.filter { it.id in ids }
        if (targets.isEmpty()) {
            exitSelect()
            return
        }
        exitSelect()
        scope.launch {
            withContext(Dispatchers.IO) {
                for (d in targets) {
                    runCatching { Documents.save(context, transform(d)) }
                }
            }
            onReload()
        }
    }

    fun bulkDelete() {
        val ids = selected.toSet()
        val targets = docs.filter { it.id in ids }
        if (targets.isEmpty()) {
            exitSelect()
            return
        }
        exitSelect()
        scope.launch {
            withContext(Dispatchers.IO) {
                for (d in targets) runCatching { Documents.trash(context, d.id) }
            }
            onReload()
            val r = snackbar.showSnackbar(
                message = "${targets.size} ملاحظات اتنقلوا للسلة",
                actionLabel = "تراجع",
                duration = SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) {
                withContext(Dispatchers.IO) {
                    for (d in targets) runCatching { Documents.restore(context, d.id) }
                }
                onReload()
            }
        }
    }

    fun bulkText(): String {
        val ids = selected.toSet()
        return docs.filter { it.id in ids }.joinToString("\n\n――――――――\n\n") { d ->
            (if (d.title.isNotBlank()) d.displayTitle + "\n" else "") + d.plainText
        }
    }

    BackHandler(enabled = selectMode) { exitSelect() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (todayCount > 0) {
                var hideTodayBar by remember(todayKey) { mutableStateOf(false) }
                if (!hideTodayBar) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "📅 عندك " + todayCount + " ملاحظات بتاريخ النهاردة",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { hideTodayBar = true }) { Text("✕") }
                    }
                }
            }
            // ٥٫٤٩: الشريط العلوي بقى مضغوط — عدسة بحث صغيرة + زر واحد للترتيب والفلترة
            // وصف الأدوات زي ما هو (PDF من صور / مهام / مفكرة اليوم / السلة / ⋮)
            var searchOpen by remember { mutableStateOf(query.isNotBlank()) }
            var optsOpen by remember { mutableStateOf(false) }
            var moreOpen by remember { mutableStateOf(false) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                CompactBarBtn(if (searchOpen) "✕" else "🔍", if (searchOpen) "إغلاق البحث" else "بحث") {
                    if (searchOpen) {
                        searchOpen = false
                        onQueryChange("")
                    } else {
                        searchOpen = true
                    }
                }
                CompactBarBtn("⚙", "ترتيب وفلترة") { optsOpen = true }
                CompactBarBtn("📄 PDF من صور") { onPdfTool() }
                CompactBarBtn("🎯 مهام") { onTasks() }
                CompactBarBtn("📔 مفكرة اليوم") { onJournal() }
                CompactBarBtn("🗑 السلة" + if (trashCount > 0) " ($trashCount)" else "") { onTrashOpen() }
                Box {
                    CompactBarBtn("⋮", "المزيد") { moreOpen = true }
                    DropdownMenu(
                        expanded = moreOpen,
                        onDismissRequest = { moreOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("📥 فتح ملف Word (.docx)") },
                            onClick = {
                                moreOpen = false
                                onImportWord()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (listMode == "lines") "• نقاط" else "▤ أسطر") },
                            onClick = {
                                moreOpen = false
                                onToggleMode()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📁 مجلدات") },
                            onClick = {
                                moreOpen = false
                                onManageFolders()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("🗂 نسخة كاملة") },
                            onClick = {
                                moreOpen = false
                                onV52("backup")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📤 تصدير كذا ملاحظة") },
                            onClick = {
                                moreOpen = false
                                onV52("export")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("📘 دليل الاستخدام") },
                            onClick = {
                                moreOpen = false
                                onV52("guide")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("🔒 الخزنة السرية") },
                            onClick = {
                                moreOpen = false
                                onV52("vault")
                            }
                        )
                    }
                }
            }
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    textStyle = dirTextStyle(query),
                    onValueChange = onQueryChange,
                    label = { Text("ابحث في العنوان والنص") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus()
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            if (selectMode) {
                val selDocs = docs.filter { it.id in selected }
                val allPinned = selDocs.isNotEmpty() && selDocs.all { it.pinned }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "المحدد: ${v555Digits(selected.size)}",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                if (selected.size >= filtered.size && filtered.isNotEmpty()) selected.clear()
                                else {
                                    selected.clear()
                                    filtered.forEach { selected.add(it.id) }
                                }
                            }) {
                                Text(
                                    if (selected.size >= filtered.size && filtered.isNotEmpty()) "إلغاء الكل"
                                    else "تحديد الكل"
                                )
                            }
                            TextButton(onClick = { exitSelect() }) { Text("✕ إلغاء") }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BulkActBtn(if (allPinned) "📍 إلغاء التثبيت" else "📌 تثبيت") {
                                val pin = !allPinned
                                bulkSave { it.copy(pinned = pin) }
                            }
                            BulkActBtn("🏷 تصنيف") { bulkClassify = true }
                            BulkActBtn("📋 نسخ النصوص") {
                                val t = bulkText()
                                exitSelect()
                                if (t.isNotBlank()) Exporter.copy(context, t)
                            }
                            BulkActBtn("📤 مشاركة النصوص") {
                                val t = bulkText()
                                exitSelect()
                                if (t.isNotBlank()) Exporter.shareText(context, t)
                            }
                            BulkActBtn("🗑 حذف") { bulkDelete() }
                        }
                    }
                }
            }
            if (bulkClassify) {
                val first = docs.firstOrNull { it.id in selected }
                if (first != null) {
                    NoteClassifyDialog(
                        doc = first,
                        folders = folders,
                        allTags = remember { allNoteTags(context) },
                        onDismiss = { bulkClassify = false },
                        onFolder = { f ->
                            bulkClassify = false
                            bulkSave { it.copy(folder = f) }
                        },
                        onColor = { c ->
                            bulkClassify = false
                            bulkSave { it.copy(color = c) }
                        },
                        onTags = { list ->
                            bulkClassify = false
                            bulkSave { it.copy(tags = (it.tags + list).distinct()) }
                        }
                    )
                } else {
                    bulkClassify = false
                }
            }
            if (optsOpen) {
                NoteListOptionsDialog(
                    docs = inFolder,
                    sort = sort,
                    onSortChange = onSortChange,
                    folders = folders,
                    folderFilter = folderFilter,
                    onFolderFilter = onFolderFilter,
                    colorFilter = colorFilter,
                    onColor = { colorFilter = it },
                    tagFilter = tagFilter,
                    onTag = { tagFilter = it },
                    listMode = listMode,
                    onToggleMode = onToggleMode,
                    onManageFolders = { optsOpen = false; onManageFolders() },
                    onDismiss = { optsOpen = false }
                )
            }

            if (loading) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("بيحمّل…", style = MaterialTheme.typography.bodyMedium)
                }
            } else if (filtered.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when {
                            query.isNotBlank() -> "مفيش نتائج للبحث"
                            folderFilter.isNotBlank() -> "مفيش ملاحظات في المجلد ده"
                            else -> "مفيش ملاحظات لسه — اضغط ＋ وابدأ"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(key = "h_today") {
                        Text(
                            "النهاردة" + if (todayDocs.isNotEmpty()) " (" + todayDocs.size + ")" else "",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (todayDocs.isEmpty()) {
                        item(key = "h_today_empty") {
                            Text(
                                "مفيش ملاحظات بتاريخ النهاردة",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(todayDocs, key = { "t_" + it.id }) { doc ->
                        NoteSwipeCard(doc, query, listMode, onOpen, onRead, onTogglePin, selectMode, selected.contains(doc.id), onToggleSelect = { toggleSelect(doc.id) }, onSelect = { startSelect(doc.id) }) { d -> deleteWithUndo(d) }
                    }
                    for (fk in futureKeys) {
                        item(key = "h_" + fk) {
                            Text(
                                "📅 " + dateHeaderLabel(fk, todayKey),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(filtered.filter { NoteDates.docKey(it) == fk }, key = { "f_" + fk + "_" + it.id }) { doc ->
                            NoteSwipeCard(doc, query, listMode, onOpen, onRead, onTogglePin, selectMode, selected.contains(doc.id), onToggleSelect = { toggleSelect(doc.id) }, onSelect = { startSelect(doc.id) }) { d -> deleteWithUndo(d) }
                        }
                    }
                    if (pastDocs.isNotEmpty()) {
                        item(key = "h_past") {
                            Text(
                                "قبل كده",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(pastDocs, key = { "p_" + it.id }) { doc ->
                            NoteSwipeCard(doc, query, listMode, onOpen, onRead, onTogglePin, selectMode, selected.contains(doc.id), onToggleSelect = { toggleSelect(doc.id) }, onSelect = { startSelect(doc.id) }) { d -> deleteWithUndo(d) }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onNew,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            Text("＋", style = MaterialTheme.typography.headlineSmall)
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
        )
    }
}

@Composable
private fun BulkActBtn(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            label,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

private fun dateHeaderLabel(key: String, today: String): String {
    val c = NoteDates.calOf(key)
    val t = NoteDates.calOf(today)
    val diff = ((c.timeInMillis - t.timeInMillis) / 86400000L).toInt()
    return if (diff == 1) "غدًا • " + NoteDates.display(key) else NoteDates.display(key)
}

@Composable
private fun NoteSwipeCard(
    doc: Doc,
    query: String,
    listMode: String,
    onOpen: (Doc) -> Unit,
    onRead: (Doc) -> Unit,
    onTogglePin: (Doc) -> Unit,
    selectMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onSelect: () -> Unit = {},
    onDelete: (Doc) -> Unit
) {
    SwipeToDeleteRow(key = doc.id, enabled = !selectMode, onDelete = { onDelete(doc) }) {
        if (listMode == "dots") {
            DotNoteRow(
                doc = doc,
                query = query,
                onOpen = { onOpen(doc) },
                onRead = { onRead(doc) },
                onDelete = { onDelete(doc) },
                onTogglePin = { onTogglePin(doc) },
                selectMode = selectMode,
                selected = selected,
                onToggleSelect = onToggleSelect,
                onSelect = onSelect
            )
        } else {
            LineNoteCard(
                doc = doc,
                query = query,
                onOpen = { onOpen(doc) },
                onRead = { onRead(doc) },
                onDelete = { onDelete(doc) },
                onTogglePin = { onTogglePin(doc) },
                selectMode = selectMode,
                selected = selected,
                onToggleSelect = onToggleSelect,
                onSelect = onSelect
            )
        }
    }
}

/**
 * صف بيسحب بالعرض على جنب فينقل الملاحظة للسلة (والاسترجاع من الشريط السفلي).
 */
@Composable
private fun SwipeToDeleteRow(
    key: String,
    enabled: Boolean = true,
    onDelete: () -> Unit,
    content: @Composable () -> Unit
) {
    var offset by remember(key) { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val threshold = with(density) { 90.dp.toPx() }

    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (abs(offset) > threshold / 2) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                } else {
                    Color.Transparent
                }
            )
            .then(
                if (enabled) Modifier.pointerInput(key) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val passed = abs(offset) > threshold
                            offset = 0f
                            if (passed) onDelete()
                        },
                        onDragCancel = { offset = 0f }
                    ) { _, dragAmount ->
                        offset += dragAmount
                    }
                } else Modifier
            )
            .offset { IntOffset(offset.roundToInt(), 0) }
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineNoteCard(
    doc: Doc,
    query: String,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
    selectMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onSelect: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var noteMenu by remember(doc.id) { mutableStateOf(false) }
    Box {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (selectMode) onToggleSelect() else onOpen() },
                onLongClick = {
                    if (selectMode) {
                        onToggleSelect()
                    } else {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        noteMenu = true
                    }
                }
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column {
            if (doc.color != 0) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(Color(doc.color))
                )
            }
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selectMode) {
                        Text(if (selected) "☑️ " else "⬜ ", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        doc.displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (doc.pinned) {
                        Text("📌", style = MaterialTheme.typography.labelMedium)
                    }
                    if (doc.reminderAt > 0) {
                        Text("🔔", style = MaterialTheme.typography.labelMedium)
                    }
                }
                val snippet = Documents.matchSnippet(doc, query).trim().replace('\n', ' ')
                if (snippet.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        snippet,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "📅 " + NoteDates.display(NoteDates.docKey(doc)) + " • ${Tools.stamp(doc.updatedAt)} • ${doc.wordCount} كلمة" +
                            if (doc.folder.isNotBlank()) " • 📁 ${doc.folder}" else "" +
                            if (doc.tags.isNotEmpty()) doc.tags.joinToString(" ") { " • #" + it } else "",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRead) { Text("👁 قراءة") }
                    TextButton(onClick = onDelete) {
                        Text("حذف", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    NoteLongPressMenu(
        expanded = noteMenu,
        doc = doc,
        onDismiss = { noteMenu = false },
        onTogglePin = onTogglePin,
        onDelete = onDelete,
        onSelect = onSelect
    )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DotNoteRow(
    doc: Doc,
    query: String,
    onOpen: () -> Unit,
    onRead: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
    selectMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onSelect: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var noteMenu by remember(doc.id) { mutableStateOf(false) }
    Box {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                )
                .combinedClickable(
                    onClick = { if (selectMode) onToggleSelect() else onOpen() },
                    onLongClick = {
                        if (selectMode) {
                            onToggleSelect()
                        } else {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            noteMenu = true
                        }
                    }
                )
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectMode) {
                Text(if (selected) "☑️ " else "⬜ ", style = MaterialTheme.typography.bodyLarge)
            }
            Box(
                Modifier
                    .size(10.dp)
                    .background(
                        if (doc.color != 0) Color(doc.color) else MaterialTheme.colorScheme.primary,
                        CircleShape
                    )
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (doc.pinned) {
                        Text("📌 ", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        doc.displayTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (query.isNotBlank()) {
                    val snippet = Documents.matchSnippet(doc, query).trim().replace('\n', ' ')
                    if (snippet.isNotEmpty()) {
                        Text(
                            snippet,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Text("📅 " + NoteDates.display(NoteDates.docKey(doc)), style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = onRead) { Text("👁") }
            TextButton(onClick = onDelete) {
                Text("✕", color = MaterialTheme.colorScheme.error)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
    }
    NoteLongPressMenu(
        expanded = noteMenu,
        doc = doc,
        onDismiss = { noteMenu = false },
        onTogglePin = onTogglePin,
        onDelete = onDelete,
        onSelect = onSelect
    )
    }
}



/** ٥٫٢٧: منيو الضغطة المطولة على الملاحظة في القايمة — من غير أي زرار زيادة على الكارت. */
@Composable
private fun NoteLongPressMenu(
    expanded: Boolean,
    doc: Doc,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit = {}
) {
    val context = LocalContext.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("☑️ تحديد") },
            onClick = {
                onDismiss()
                onSelect()
            }
        )
        DropdownMenuItem(
            text = { Text("📤 مشاركة النص") },
            onClick = {
                onDismiss()
                Exporter.shareText(context, doc.plainText)
            }
        )
        DropdownMenuItem(
            text = { Text("📋 نسخ النص") },
            onClick = {
                onDismiss()
                Exporter.copy(context, doc.plainText)
            }
        )
        DropdownMenuItem(
            text = { Text(if (doc.pinned) "📍 إلغاء التثبيت" else "📌 تثبيت") },
            onClick = {
                onDismiss()
                onTogglePin()
            }
        )
        DropdownMenuItem(
            text = { Text("🗑 حذف") },
            onClick = {
                onDismiss()
                onDelete()
            }
        )
    }
}

/** إدارة المجلدات: إنشاء، إعادة تسمية، حذف (الملاحظات ترجع لـ«بدون مجلد»). */
@Composable
private fun FolderManagerDialog(
    docs: List<Doc>,
    onDismiss: () -> Unit,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var folders by remember { mutableStateOf(Documents.folders(docs)) }
    var newName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            folders = withContext(Dispatchers.IO) {
                Documents.folders(Documents.list(context))
            }
            onChanged()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("المجلدات") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                if (folders.isEmpty()) {
                    Text(
                        "مفيش مجلدات لسه — اعمل واحد وابدأ تنقل فيه ملاحظاتك.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                for (f in folders) {
                    val count = docs.count { it.folder.trim() == f }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("📁 $f ($count)", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            renameTarget = f
                            renameText = f
                        }) { Text("تغيير") }
                        TextButton(onClick = { deleteTarget = f }) {
                            Text("حذف", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = newName,
                    textStyle = dirTextStyle(newName),
                    onValueChange = { newName = it.take(30) },
                    label = { Text("مجلد جديد") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        newName = ""
                        scope.launch {
                            // المجلد بيتثبت أول ما ملاحظة تتنقل له، فبنعمل هنا ملاحظة فاضية باسمه
                            withContext(Dispatchers.IO) {
                                val d = NoteDates.withToday(Documents.newDoc()).copy(folder = name)
                                Documents.save(context, d)
                            }
                            folders = withContext(Dispatchers.IO) {
                                Documents.folders(Documents.list(context))
                            }
                            onChanged()
                        }
                    }
                ) { Text("＋ اعمل مجلد") }
                Text(
                    "حذف المجلد بينقل ملاحظاته لـ«بدون مجلد» ومش بيمسح أي ملاحظة.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("قفل") }
        }
    )

    val renaming = renameTarget
    if (renaming != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("اسم المجلد") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    textStyle = dirTextStyle(renameText),
                    onValueChange = { renameText = it.take(30) },
                    singleLine = true,
                    label = { Text("الاسم") }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        val from = renaming
                        val to = renameText.trim()
                        renameTarget = null
                        scope.launch {
                            withContext(Dispatchers.IO) { Documents.renameFolder(context, from, to) }
                            refresh()
                        }
                    }
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("إلغاء") }
            }
        )
    }

    val deleting = deleteTarget
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف مجلد «$deleting»؟") },
            text = { Text("الملاحظات اللي جواه هترجع لـ«بدون مجلد» ومش هتتحذف.") },
            confirmButton = {
                TextButton(onClick = {
                    val name = deleting
                    deleteTarget = null
                    scope.launch {
                        withContext(Dispatchers.IO) { Documents.deleteFolder(context, name) }
                        refresh()
                    }
                }) { Text("احذف المجلد") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun TrashScreen(
    items: List<Doc>,
    onBack: () -> Unit,
    onRestore: (Doc) -> Unit,
    onDeleteForever: (Doc) -> Unit,
    onEmpty: () -> Unit
) {
    var confirmEmpty by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ رجوع") }
            Text(
                "سلة المهملات (${items.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { confirmEmpty = true }, enabled = items.isNotEmpty()) {
                Text("تفريغ", color = MaterialTheme.colorScheme.error)
            }
        }
        if (items.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("السلة فاضية", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.id }) { doc ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                doc.displayTitle,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "اتحذفت: " + Tools.stamp(doc.trashed),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                TextButton(onClick = { onRestore(doc) }) { Text("استرجاع") }
                                TextButton(onClick = { onDeleteForever(doc) }) {
                                    Text("حذف نهائي", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("تفريغ السلة؟") },
            text = { Text("كل اللي في السلة هيتحذف نهائي ومش هينفع ترجّعه.") },
            confirmButton = {
                TextButton(onClick = {
                    onEmpty()
                    confirmEmpty = false
                }) { Text("افضيها") }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text("إلغاء") }
            }
        )
    }
}
