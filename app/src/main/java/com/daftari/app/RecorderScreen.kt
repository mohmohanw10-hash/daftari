package com.daftari.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecorderTab(settings: Settings, signals: UiSignals) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { RecorderHub.engine(context) }
    val player = remember { AudioPlayer() }

    var recording by remember { mutableStateOf(RecorderHub.recording) }
    var paused by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0L) }
    var items by remember { mutableStateOf<List<RecItem>>(emptyList()) }
    var trashItems by remember { mutableStateOf<List<RecItem>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    var sort by remember { mutableStateOf(settings.recSort) }
    var showTrash by remember { mutableStateOf(false) }
    var playingName by remember { mutableStateOf<String?>(null) }
    var position by remember { mutableStateOf(0) }
    var speed by remember { mutableStateOf(1f) }
    var playerSheetItem by remember { mutableStateOf<RecItem?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var renameAfterSave by remember { mutableStateOf<RecItem?>(null) }
    var busy by remember { mutableStateOf(false) }

    var renameTarget by remember { mutableStateOf<RecItem?>(null) }
    var notesTarget by remember { mutableStateOf<RecItem?>(null) }
    var linkTarget by remember { mutableStateOf<RecItem?>(null) }
    var deleteTarget by remember { mutableStateOf<RecItem?>(null) }
    var saveTarget by remember { mutableStateOf<RecItem?>(null) }
    var transcriptTarget by remember { mutableStateOf<RecItem?>(null) }
    var modelAsk by remember { mutableStateOf<RecItem?>(null) }
    var transcribeBusy by remember { mutableStateOf(false) }
    var transcribeMsg by remember { mutableStateOf("") }
    var transcribeProgress by remember { mutableIntStateOf(-1) }
    var mergeTarget by remember { mutableStateOf<RecItem?>(null) }
    var silenceTarget by remember { mutableStateOf<RecItem?>(null) }
    // ٥٫٣١: قايمة أدوات التسجيل العمودية + الاقتطاع + المشاركة + الإشارة
    var menuTarget by remember { mutableStateOf<RecItem?>(null) }
    var cutTarget by remember { mutableStateOf<RecItem?>(null) }
    var shareTarget by remember { mutableStateOf<RecItem?>(null) }
    var markTarget by remember { mutableStateOf<RecItem?>(null) }
    var appendTarget by remember { mutableStateOf<RecItem?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var folderTarget by remember { mutableStateOf<RecItem?>(null) }
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var postFile by remember { mutableStateOf<File?>(null) }
    var pendingTranscribe by remember { mutableStateOf<File?>(null) }
    var reviewTarget by remember { mutableStateOf<RecItem?>(null) }
    var reviewText by remember { mutableStateOf("") }
    var reviewSegs by remember { mutableStateOf<List<Transcribe.Seg>>(emptyList()) }
    var suggestFile by remember { mutableStateOf<File?>(null) }
    var allowSuggest by remember { mutableStateOf(true) }
    var localStart by remember { mutableStateOf(false) }
    // ٥٫٣٣: إعدادات المسجّل + التحديد المتعدد + فلترة الفولدر + مراجعة الموجة
    var showRecSettings by remember { mutableStateOf(false) }
    var pickMode by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var folderFilter by remember { mutableStateOf("") }
    var newFolderOpen by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newFolderForPicked by remember { mutableStateOf(false) }
    var movePickedOpen by remember { mutableStateOf(false) }
    var confirmDeletePicked by remember { mutableStateOf(false) }
    var waveFile by remember { mutableStateOf<File?>(null) }
    var wavePlaying by remember { mutableStateOf(false) }
    var wavePos by remember { mutableStateOf(0L) }

    val importAudio = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var added = 0
                withContext(Dispatchers.IO) {
                    for ((idx, u) in uris.withIndex()) {
                        val ok = runCatching {
                            val name = ImportDoc.displayName(context, u)
                            val ext = name.substringAfterLast('.', "m4a").lowercase()
                            val safeExt = if (ext in Recordings.audioExts) ext else "m4a"
                            val target = File(
                                Recordings.dir(context),
                                "import-" + System.currentTimeMillis() + "-" + idx + "." + safeExt
                            )
                            val copied = runCatching {
                                context.contentResolver.openInputStream(u)?.use { input ->
                                    target.outputStream().use { out -> input.copyTo(out) }
                                }
                            }.isSuccess
                            if (copied && target.exists() && target.length() > 512) {
                                val base = name.substringBeforeLast('.').ifBlank { "تسجيل مستورد" }
                                Recordings.rename(context, target, base)
                                true
                            } else {
                                runCatching { target.delete() }
                                false
                            }
                        }.getOrDefault(false)
                        if (ok) added++
                    }
                }
                reload++
                ToastCompat.show(
                    context,
                    if (added > 0) "اتضاف $added تسجيل" else "الاستيراد فشل",
                    added == 0
                )
            }
        }
    }

    fun togglePick(item: RecItem) {
        val n = item.file.name
        picked = if (picked.contains(n)) picked - n else picked + n
    }

    fun runTranscribe(item: RecItem) {
        if (transcribeBusy) return
        modelAsk = null
        transcribeBusy = true
        transcribeProgress = -1
        transcribeMsg = "بجهّز التفريغ…"
        scope.launch {
            if (!Transcribe.isReady(context)) {
                transcribeMsg = "بينزّل موديل التفريغ العربي (٣١٨ م.ب) — مرة واحدة بس، سيبه شغال…"
                transcribeProgress = 0
                val ok = withContext(Dispatchers.IO) {
                    Transcribe.downloadModel(context) { p, _ -> transcribeProgress = p }
                }
                if (!ok) {
                    transcribeBusy = false
                    transcribeProgress = -1
                    ToastCompat.show(
                        context,
                        "مش قادر أنزّل الموديل — جرب لما يكون فيه نت كويس",
                        true
                    )
                    return@launch
                }
            }
            transcribeMsg = "بفرّغ التسجيل لنص… (التسجيلات الطويلة بتاخد وقت)"
            transcribeProgress = -1
            val res = withContext(Dispatchers.IO) { Transcribe.transcribe(context, item.file) }
            transcribeBusy = false
            transcribeProgress = -1
            if (!res.ok) {
                ToastCompat.show(context, res.message.ifBlank { "التفريغ فشل" }, true)
            } else {
                Recordings.setTranscript(context, item.file, res.text, Transcribe.segsToJson(res.segments))
                reload++
                if (settings.transcribeReview) {
                    // ٥٫٢٣: «مراجعة النص» بعد التفريغ — تعديل في مكانه وحفظ
                    reviewTarget = item
                    reviewText = res.text
                    reviewSegs = res.segments
                } else {
                    ToastCompat.show(context, "النص اتحفظ مع التسجيل")
                }
            }
        }
    }

    LaunchedEffect(reload) {
        val result = withContext(Dispatchers.IO) {
            Recordings.purgeExpired(context, settings.trashDays)
            Recordings.list(context) to Recordings.listTrash(context)
        }
        items = result.first
        trashItems = result.second
        folders = withContext(Dispatchers.IO) { RecFolders.allFolders(context) }
        val pend = pendingTranscribe
        if (pend != null) {
            pendingTranscribe = null
            val item = items.firstOrNull { it.file.name == pend.name }
            if (item != null && !transcribeBusy && Transcribe.isReady(context)) {
                runTranscribe(item)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // التسجيل بيكمّل في الخلفية (خدمة + إشعار) — بنقفل المشغّل بس
            player.stop()
        }
    }

    // مزامنة الواجهة مع محرّك التسجيل المشترك (حتى لو الإيقاف جاي من الإشعار)
    LaunchedEffect(Unit) {
        while (true) {
            if (RecorderHub.recording) {
                recording = true
                paused = RecorderHub.isPaused()
                elapsed = RecorderHub.elapsedMs()
            } else if (recording) {
                val finished = RecorderHub.lastFile
                val target = appendTarget
                val wasLocal = localStart
                localStart = false
                recording = false
                paused = false
                elapsed = 0L
                appendTarget = null
                if (finished != null && target != null) {
                    busy = true
                    val ok = withContext(Dispatchers.IO) { appendTo(context, target, finished) }
                    busy = false
                    if (!ok) {
                        ToastCompat.show(
                            context,
                            "الاستكمال فشل — مقدرتش أدمج التسجيلين",
                            true
                        )
                    } else {
                        ToastCompat.show(context, "التسجيل اتكمّل: " + target.name)
                    }
                } else if (finished == null) {
                    ToastCompat.show(context, "التسجيل كان قصير جدًا")
                } else {
                    val attachId = signals.attachNote
                    signals.attachNote = null
                    if (attachId != null) {
                        val name = "تسجيل " + java.text.SimpleDateFormat(
                            "yyyy-MM-dd HH:mm",
                            java.util.Locale.US
                        ).format(java.util.Date())
                        try {
                            Recordings.rename(context, finished, name)
                        } catch (e: Exception) {
                        }
                        val ok = withContext(Dispatchers.IO) {
                            NoteAttach.appendAudio(context, attachId, finished, name)
                        }
                        ToastCompat.show(
                            context,
                            if (ok) "التسجيل اتضاف للملاحظة" else "مش قادر أضيف التسجيل للملاحظة",
                            !ok
                        )
                    } else {
                        ToastCompat.show(context, "اتحفظ التسجيل")
                        val autoFolder = folderFilter.takeIf { it.isNotBlank() && it != "__none__" }
                        if (autoFolder != null) {
                            withContext(Dispatchers.IO) { RecFolders.setFolder(context, finished, autoFolder) }
                            ToastCompat.show(context, "اتحفظ في فولدر: $autoFolder")
                        } else if (settings.recChip) {
                            postFile = finished
                        }
                        // ٥٫٣٣: شاشة الموجة بعد التسجيل (Replace/Pause/Save/Discard)
                        if (settings.recWave) waveFile = finished
                        // ٥٫٢٣: اقتراح ذكي اختياري بعد الحفظ بس للتسجيل العادي (مش السريع)
                        if (wasLocal && settings.smartSuggest) suggestFile = finished
                        if (settings.autoTranscribe) {
                            if (Transcribe.isReady(context)) {
                                AutoTranscribe.enqueue(context, finished)
                            } else {
                                ToastCompat.show(
                                    context,
                                    "التفريغ التلقائي محتاج تنزيل موديل التفريغ من «🔤 تفريغ تلقائي»",
                                    true
                                )
                            }
                        }
                    }
                }
                reload++
            }
            delay(250)
        }
    }

    LaunchedEffect(playingName) {
        while (playingName != null) {
            position = player.positionMs()
            if (!player.isPlaying() && !player.isPaused()) playingName = null
            delay(300)
        }
    }

    // ٥٫٣٣: متابعة تشغيل الموجة في شاشة المراجعة
    LaunchedEffect(wavePlaying) {
        while (wavePlaying) {
            val wf = waveFile ?: break
            wavePos = player.positionMs().toLong()
            if (!player.isPlaying()) {
                wavePlaying = false
                wavePos = 0L
                if (playingName == wf.absolutePath) playingName = null
            }
            delay(200)
        }
    }

    BackHandler(enabled = pickMode) {
        pickMode = false
        picked = emptySet()
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        val item = saveTarget
        saveTarget = null
        if (uri != null && item != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            item.file.inputStream().use { input -> input.copyTo(out) }
                        }
                    }.isSuccess
                }
                ToastCompat.show(
                    context,
                    if (ok) "اتحفظ في المكان اللي اخترته" else "الحفظ فشل"
                )
            }
        }
    }

    fun beginRecording(target: RecItem?) {
        if (player.isPlaying()) {
            player.stop()
            playingName = null
        }
        if (RecorderHub.recording) return
        localStart = allowSuggest
        allowSuggest = true
        appendTarget = target
        val file = RecorderHub.start(context)
        if (file == null) {
            appendTarget = null
            ToastCompat.show(context, "مش قادر أبدأ التسجيل — اتأكد من إذن المايك", true)
        } else {
            settings.buzz(40)
            recording = true
            paused = false
            elapsed = 0L
        }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginRecording(null)
        } else {
            ToastCompat.show(context, "التسجيل محتاج إذن المايك", true)
        }
    }

    fun askMic() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) beginRecording(null) else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun recordOrStop() {
        settings.click()
        if (RecorderHub.recording) {
            RecorderHub.stop(context)
            // حلقة المزامنة هي اللي بتقفل الحالة وتحدّث القائمة
        } else {
            askMic()
        }
    }

    // بدء تسجيل فوري لما الفقاعة العائمة تطلب كده
    // ٥٫٣٦: فتح تسجيل معيّن جاي من الملاحظة
    LaunchedEffect(signals.openRecordingSignal, items) {
        val p = signals.openRecording
        if (signals.openRecordingSignal > 0 && p != null && items.isNotEmpty()) {
            val found = items.firstOrNull { it.file.absolutePath == p }
            if (found != null) {
                folderFilter = found.folder
                menuTarget = found
            } else {
                ToastCompat.show(context, "التسجيل مش موجود", true)
            }
            signals.openRecording = null
            signals.openRecordingSignal = 0
        }
    }

    LaunchedEffect(signals.record) {
        if (signals.record > 0) {
            signals.record = 0
            if (!RecorderHub.recording) {
                // طلب من الفقاعة العائمة = تسجيل سريع: من غير اقتراح ذكي
                allowSuggest = false
                askMic()
            }
        }
    }

    if (showTrash) {
        RecorderTrash(
            recList = trashItems,
            onBack = { showTrash = false },
            onRestore = { item ->
                scope.launch {
                    withContext(Dispatchers.IO) { Recordings.restore(context, item) }
                    reload++
                }
            },
            onDeleteForever = { item ->
                scope.launch {
                    withContext(Dispatchers.IO) { Recordings.deleteForever(context, item) }
                    reload++
                }
            },
            onEmpty = {
                scope.launch {
                    withContext(Dispatchers.IO) { Recordings.emptyTrash(context) }
                    reload++
                }
            }
        )
        return
    }

    val searched = Recordings.sorted(Recordings.search(items, query), sort)
    val filtered = when {
        folderFilter.isBlank() -> searched
        folderFilter == "__none__" -> searched.filter { it.folder.isBlank() }
        else -> searched.filter { it.folder == folderFilter }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {

            // ٥٫٣٥: شريط علوي مصغّر — أيقونات صغيرة في سطر واحد
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        settings.click()
                        showRecSettings = true
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) { Text("⚙", fontSize = 17.sp) }
                TextButton(
                    onClick = {
                        settings.click()
                        showSearch = !showSearch
                        if (!showSearch) query = ""
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) { Text("🔍", fontSize = 15.sp) }
                if (!pickMode) {
                    var sortMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(
                            onClick = { settings.click(); sortMenu = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) { Text("⇅", fontSize = 15.sp) }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            for (pair in SortMode.recordings) {
                                DropdownMenuItem(
                                    text = { Text((if (sort == pair.first) "✓ " else "") + pair.second) },
                                    onClick = {
                                        sortMenu = false
                                        settings.click()
                                        sort = pair.first
                                        settings.setRecSort(pair.first)
                                    }
                                )
                            }
                        }
                    }
                    var folderMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(
                            onClick = { settings.click(); folderMenu = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) { Text(if (folderFilter.isBlank()) "📁" else "📁✓", fontSize = 15.sp) }
                        DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                            DropdownMenuItem(
                                text = { Text((if (folderFilter.isBlank()) "✓ " else "") + "الكل") },
                                onClick = { folderMenu = false; folderFilter = "" }
                            )
                            DropdownMenuItem(
                                text = { Text((if (folderFilter == "__none__") "✓ " else "") + "بدون فولدر") },
                                onClick = { folderMenu = false; folderFilter = "__none__" }
                            )
                            for (f in folders) {
                                DropdownMenuItem(
                                    text = { Text((if (folderFilter == f) "✓ " else "") + "📁 " + f) },
                                    onClick = {
                                        folderMenu = false
                                        folderFilter = if (folderFilter == f) "" else f
                                    }
                                )
                            }
                        }
                    }
                    var viewMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(
                            onClick = { settings.click(); viewMenu = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) { Text("👁", fontSize = 15.sp) }
                        DropdownMenu(expanded = viewMenu, onDismissRequest = { viewMenu = false }) {
                            DropdownMenuItem(
                                text = { Text((if (settings.recShowTranscript) "✓ " else "") + "نص التفريغ في القايمة") },
                                onClick = {
                                    viewMenu = false
                                    settings.setRecShowTranscript(!settings.recShowTranscript)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text((if (settings.recShowMeta) "✓ " else "") + "تفاصيل التسجيل (المدة/الحجم/التاريخ)") },
                                onClick = {
                                    viewMenu = false
                                    settings.setRecShowMeta(!settings.recShowMeta)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("🗑 السلة" + if (trashItems.isNotEmpty()) " (${trashItems.size})" else "") },
                                onClick = { viewMenu = false; showTrash = true }
                            )
                        }
                    }
                    var topMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(
                            onClick = { settings.click(); topMenu = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp)
                        ) { Text("⋮", fontSize = 17.sp) }
                        DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }) {
                            DropdownMenuItem(text = { Text("📁 فولدر جديد") }, onClick = {
                                topMenu = false
                                newFolderName = ""
                                newFolderForPicked = false
                                newFolderOpen = true
                            })
                            DropdownMenuItem(text = { Text("☑ تحديد الكل") }, onClick = {
                                topMenu = false
                                pickMode = true
                                picked = filtered.map { it.file.name }.toSet()
                            })
                            DropdownMenuItem(text = { Text("📥 استيراد ملف صوتي") }, onClick = {
                                topMenu = false
                                runCatching { importAudio.launch(arrayOf("audio/*")) }
                            })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${filtered.size}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }

            if (showSearch) {
                OutlinedTextField(
                    value = query,
                    textStyle = dirTextStyle(query),
                    onValueChange = { query = it },
                    label = { Text("ابحث في الأسماء والملاحظات والنصوص") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus()
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                )
            }

            // بطاقة التسجيل
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        when {
                            busy -> "بيعالج الصوت…"
                            recording && paused -> "متوقف مؤقتًا"
                            recording -> "بيسجّل… (بيكمّل في الخلفية)"
                            else -> "جاهز للتسجيل"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        Tools.duration(elapsed),
                        style = MaterialTheme.typography.displaySmall
                    )
                    val target = appendTarget
                    if (target != null) {
                        Text(
                            "بيكمّل «${target.name}»",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(76.dp)
                                .clickable { recordOrStop() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    if (recording) "⏹" else "🎙",
                                    style = MaterialTheme.typography.headlineMedium
                                )
                            }
                        }
                        if (recording) {
                            TextButton(onClick = {
                                settings.click()
                                if (paused) {
                                    RecorderHub.resume()
                                    paused = false
                                } else {
                                    RecorderHub.pause()
                                    paused = true
                                }
                            }) {
                                Text(if (paused) "استكمال" else "إيقاف مؤقت")
                            }
                        }
                    }
                    if (!recording) {
                        Text(
                            "التسجيل بيكمّل والتطبيق في الخلفية — هيوصلك إشعار فيه زرار إيقاف.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            val pf = postFile
            if (pf != null) {
                val recents = RecFolders.recent(context)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "التسجيل اتحفظ",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                postFile = null
                                folderTarget = RecItem(
                                    file = pf,
                                    name = pf.nameWithoutExtension,
                                    notes = "",
                                    created = 0L,
                                    durationMs = 0L,
                                    sizeBytes = pf.length()
                                )
                            }) { Text("📁 أضف لفولدر") }
                            TextButton(onClick = { postFile = null }) { Text("✕") }
                        }
                        Text(
                            "التسجيل محفوظ في الفولدر الافتراضي — لو عايز تحطه في مكان تاني اختار:",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (f in recents) {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        RecFolders.setFolder(context, pf, f)
                                        postFile = null
                                        reload++
                                        ToastCompat.show(context, "اتنقل لفولدر: $f")
                                    },
                                    label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            FilterChip(
                                selected = false,
                                onClick = {
                                    RecFolders.setFolder(context, pf, "")
                                    postFile = null
                                    reload++
                                    ToastCompat.show(context, "بقى من غير فولدر")
                                },
                                label = { Text("بدون فولدر", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            // ٥٫٢٣: شريط اقتراح الفولدر الذكي بعد حفظ التسجيل (اختياري بضغطة واحدة)
            val sf = suggestFile
            if (sf != null && settings.smartSuggest && RecFolders.folderOf(context, sf.name).isBlank()) {
                val sug = remember(suggestFile) {
                    runCatching { SmartSuggest.recSuggestion(context) }.getOrNull()
                }
                if (sug != null) {
                    SmartSuggestBar(
                        suggestion = sug,
                        onAccept = {
                            RecFolders.setFolder(context, sf, sug.folder)
                            suggestFile = null
                            reload++
                            ToastCompat.show(context, "اتنقل لفولدر: " + sug.folder)
                        },
                        onDismiss = {
                            SmartSuggest.dismiss(context, "rec")
                            suggestFile = null
                        }
                    )
                }
            }

            // ٥٫٣٣: شريط خيارات التسجيلات المحددة
            if (pickMode) {
                V533RecBar(
                    selectedCount = picked.size,
                    allSelected = filtered.isNotEmpty() && filtered.all { picked.contains(it.file.name) },
                    onSelectAll = {
                        settings.click()
                        picked = if (filtered.isNotEmpty() && filtered.all { picked.contains(it.file.name) }) {
                            emptySet()
                        } else {
                            filtered.map { it.file.name }.toSet()
                        }
                    },
                    onShare = {
                        settings.click()
                        val files = items.filter { picked.contains(it.file.name) }.map { it.file }
                        V533.shareMany(context, files)
                    },
                    onMove = {
                        settings.click()
                        movePickedOpen = true
                    },
                    onDelete = {
                        settings.click()
                        confirmDeletePicked = true
                    },
                    onCancel = {
                        pickMode = false
                        picked = emptySet()
                    }
                )
            }

            if (filtered.isEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(30.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (items.isEmpty()) "مفيش تسجيلات — اضغط المايك وابدأ" else "مفيش نتائج",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.file.name }) { item ->
                    val isCurrent = playingName == item.file.absolutePath
                    val isPicked = picked.contains(item.file.name)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (pickMode) {
                                        settings.click()
                                        togglePick(item)
                                    }
                                },
                                onLongClick = {
                                    settings.click()
                                    if (pickMode) togglePick(item) else {
                                        pickMode = true
                                        picked = setOf(item.file.name)
                                    }
                                }
                            ),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isPicked) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (pickMode) {
                                    Text(
                                        if (isPicked) "☑" else "☐",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(Modifier.width(6.dp))
                                } else {
                                    // ٥٫٣٥: المثلث — تشغيل / وقف مؤقت / استئناف + يفتح المشغّل المصغّر
                                    V535PlayButton(
                                        isCurrent = isCurrent,
                                        isPaused = isCurrent && player.isPaused(),
                                        onClick = {
                                            settings.click()
                                            if (isCurrent) {
                                                if (player.isPaused()) player.resume() else player.pause()
                                            } else {
                                                if (player.play(item.file, speed)) {
                                                    playingName = item.file.absolutePath
                                                    position = 0
                                                    runCatching { DocTouch.played(context, item.file.name) }
                                                }
                                            }
                                            playerSheetItem = item
                                        }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    item.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isCurrent) {
                                    Text(
                                        Tools.duration(position.toLong()),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            if (settings.recShowMeta) {
                            Text(
                                "${Tools.duration(item.durationMs)} • ${Tools.size(item.sizeBytes)} • ${Tools.stamp(item.created)}" +
                                    if (item.folder.isNotBlank()) " • 📁 ${item.folder}" else "",
                                style = MaterialTheme.typography.labelSmall
                            )
                            }
                            if (item.notes.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    item.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (settings.recShowTranscript && item.transcript.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "📝 " + item.transcript,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (settings.autoSummary && item.transcript.length > 120) {
                                    val bullets = remember(item.transcript) {
                                        runCatching { AutoSummary.cached("rec_" + item.file.name, item.transcript) }.getOrDefault(emptyList())
                                    }
                                    if (bullets.isNotEmpty()) SummaryBar(bullets)
                                }
                                if (settings.noteTasks) {
                                    TaskSuggestionChip(
                                        text = item.transcript,
                                        onAccept = { s ->
                                            val noteId = runCatching { TranscriptNotes.sync(context, item.file, item.transcript) }.getOrDefault("")
                                            if (noteId.isNotBlank()) {
                                                NoteTasks.save(context, noteId, s.title, s.at)
                                                val d = Documents.load(context, noteId)
                                                if (d != null) Documents.save(context, d.copy(taskAt = s.at))
                                                ToastCompat.show(context, "المهمة اتضافت: " + s.title)
                                            } else {
                                                ToastCompat.show(context, "مش قادر أضيف المهمة", true)
                                            }
                                            reload++
                                        }
                                    )
                                }
                            }

                            if (item.marks.isNotEmpty()) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    for (mk in item.marks) {
                                        TextButton(onClick = {
                                            settings.click()
                                            if (player.play(item.file, speed, mk.atMs)) {
                                                playingName = item.file.absolutePath
                                                runCatching { DocTouch.played(context, item.file.name) }
                                            }
                                        }) {
                                            Text(
                                                "🔖 " + Tools.duration(mk.atMs) +
                                                    if (mk.label.isNotBlank() && mk.label != "إشارة " + Tools.duration(mk.atMs)) " " + mk.label.take(14) else ""
                                            )
                                        }
                                    }
                                }
                            }

                            // ٥٫٣١: زر واحد لكل تسجيل يفتح قايمة أدواته العمودية
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCurrent) {
                                    Text(
                                        "بيتشغّل دلوقتي • " + Tools.duration(position.toLong()),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                                // ٥٫٣٦: زر صغير يودّي للملاحظة المرتبطة بالتسجيل
                                val linkedNote = remember(item.file.absolutePath, reload) {
                                    RecNoteLinks.noteFor(context, item.file.absolutePath)
                                }
                                TextButton(
                                    onClick = {
                                        settings.click()
                                        if (linkedNote.isNotBlank()) {
                                            V522Nav.openDoc(context, linkedNote)
                                        } else {
                                            ToastCompat.show(context, "مربوطش بملاحظة — من ☰ أدوات التسجيل ← 📎 اربط بملاحظة")
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                    modifier = Modifier.height(36.dp)
                                ) { Text("📝", fontSize = 14.sp) }
                                TextButton(onClick = {
                                    settings.click()
                                    menuTarget = if (menuTarget?.file?.name == item.file.name) null else item
                                }) {
                                    Text(
                                        if (menuTarget?.file?.name == item.file.name) "✕ إغلاق"
                                        else "☰ أدوات التسجيل"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ٥٫٣١: القايمة العمودية لأدوات التسجيل — تفتح ناحية اليمين (أو الشمال حسب الإعداد)
        val menuItem = menuTarget
        if (menuItem != null) {
            val mCurrent = playingName == menuItem.file.absolutePath
            RecVerticalMenuOverlay(
                title = "أدوات «" + menuItem.name + "»",
                openRight = settings.recMenuRight,
                onClose = { menuTarget = null },
                entries = buildList {
                    add(RecMenuEntry(label = if (mCurrent) "🎧 المشغّل المصغّر" else "▶ تشغيل", onClick = {
                        // ٥٫٣٥٫١: زر التشغيل يفتح المشغّل المصغّر الجديد (وقف/استئناف، قفز، سرعة، سحب)
                        menuTarget = null
                        settings.click()
                        if (!mCurrent) {
                            if (player.play(menuItem.file, speed)) {
                                playingName = menuItem.file.absolutePath
                                runCatching { DocTouch.played(context, menuItem.file.name) }
                            }
                        }
                        playerSheetItem = menuItem
                    }))
                    add(RecMenuEntry(label = "⚡ السرعة ${speed}×", onClick = {
                        menuTarget = null
                        speed = when (speed) {
                            1f -> 1.5f
                            1.5f -> 2f
                            else -> 1f
                        }
                        player.setSpeed(speed)
                    }))
                    add(RecMenuEntry(label = "✏️ اسم", onClick = { menuTarget = null; renameTarget = menuItem }))
                    add(RecMenuEntry(label = "📝 ملاحظات", onClick = { menuTarget = null; notesTarget = menuItem }))
                    add(RecMenuEntry(label = "📄 تحويل لنص", onClick = { menuTarget = null; transcriptTarget = menuItem }))
                    add(RecMenuEntry(label = "🔤 تفريغ تلقائي", onClick = {
                        menuTarget = null
                        if (transcribeBusy) {
                            ToastCompat.show(context, "فيه تفريغ شغال دلوقتي")
                        } else if (Transcribe.isReady(context)) {
                            runTranscribe(menuItem)
                        } else {
                            modelAsk = menuItem
                        }
                    }))
                    add(RecMenuEntry(label = "✂️ اقتطاع", onClick = { menuTarget = null; cutTarget = menuItem }))
                    add(RecMenuEntry(label = "🧹 تقليم الصمت", onClick = { menuTarget = null; silenceTarget = menuItem }))
                    add(RecMenuEntry(label = "🔖 إشارة", onClick = { menuTarget = null; markTarget = menuItem }))
                    add(RecMenuEntry(label = "📤 مشاركة/واتساب", onClick = { menuTarget = null; shareTarget = menuItem }))
                    add(RecMenuEntry(label = "🔗 دمج", onClick = { menuTarget = null; mergeTarget = menuItem }))
                    add(RecMenuEntry(label = "⏺ استكمال", onClick = {
                        menuTarget = null
                        settings.click()
                        beginRecording(menuItem)
                    }))
                    add(RecMenuEntry(label = "📎 اربط بملاحظة", onClick = { menuTarget = null; linkTarget = menuItem }))
                    val linkedIdNow = RecNoteLinks.noteFor(context, menuItem.file.absolutePath)
                    if (linkedIdNow.isNotBlank()) {
                        add(RecMenuEntry(label = "📝 افتح الملاحظة المرتبطة", onClick = {
                            menuTarget = null
                            V522Nav.openDoc(context, linkedIdNow)
                        }))
                    }
                    add(RecMenuEntry(label = "📁 نقل لفولدر", onClick = { menuTarget = null; folderTarget = menuItem }))
                    add(RecMenuEntry(label = "💾 تنزيل", onClick = {
                        menuTarget = null
                        saveTarget = menuItem
                        saveLauncher.launch(menuItem.file.name)
                    }))
                    add(RecMenuEntry(label = "🗑 حذف", danger = true, onClick = { menuTarget = null; deleteTarget = menuItem }))
                }
            )
        }

        // ٥٫٣٣: مراجعة الموجة بعد التسجيل (Replace / Pause / Save / Discard)
        val wf = waveFile
        if (wf != null) {
            val wi = items.firstOrNull { it.file.name == wf.name } ?: RecItem(
                file = wf,
                name = Recordings.nameOf(context, wf.name).ifBlank { wf.nameWithoutExtension },
                notes = Recordings.notesOf(context, wf.name),
                created = wf.lastModified(),
                durationMs = runCatching { Recordings.durationMs(wf) }.getOrDefault(0L),
                sizeBytes = wf.length()
            )
            RecWaveReview(
                item = wi,
                playing = wavePlaying,
                positionMs = wavePos,
                speed = speed,
                onPlayPause = {
                    settings.click()
                    if (wavePlaying) {
                        wavePos = player.positionMs().toLong()
                        player.stop()
                        wavePlaying = false
                        if (playingName == wf.absolutePath) playingName = null
                    } else {
                        if (player.play(wf, 1f, wavePos)) {
                            wavePlaying = true
                            playingName = wf.absolutePath
                        }
                    }
                },
                onReplace = {
                    settings.click()
                    player.stop()
                    wavePlaying = false
                    if (playingName == wf.absolutePath) playingName = null
                    Recordings.trash(context, wi)
                    waveFile = null
                    wavePos = 0L
                    reload++
                    beginRecording(null)
                },
                onSave = {
                    settings.click()
                    player.stop()
                    wavePlaying = false
                    if (playingName == wf.absolutePath) playingName = null
                    waveFile = null
                    wavePos = 0L
                    renameAfterSave = wi
                    reload++
                },
                onDiscard = {
                    settings.click()
                    player.stop()
                    wavePlaying = false
                    if (playingName == wf.absolutePath) playingName = null
                    Recordings.trash(context, wi)
                    waveFile = null
                    wavePos = 0L
                    reload++
                    ToastCompat.show(context, "التسجيل اتشال — تلاقيه في السلة")
                }
            )
        }

        // ٥٫٣٣: إعدادات المسجّل (⚙)
        if (showRecSettings) {
            RecSettingsDialog(settings = settings, onClose = { showRecSettings = false })
        }
    }

    // ------- حوارات

    val moveTarget = folderTarget
    if (moveTarget != null) {
        AlertDialog(
            onDismissRequest = { folderTarget = null },
            title = { Text("نقل «${moveTarget.name}» لفولدر") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        "الفولدر الحالي: " + moveTarget.folder.ifBlank { "بدون فولدر" },
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = {
                            RecFolders.setFolder(context, moveTarget.file, "")
                            folderTarget = null
                            reload++
                            ToastCompat.show(context, "بقى من غير فولدر")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("بدون فولدر") }
                    for (f in folders) {
                        TextButton(
                            onClick = {
                                RecFolders.setFolder(context, moveTarget.file, f)
                                folderTarget = null
                                reload++
                                ToastCompat.show(context, "اتنقل لفولدر: $f")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("📁 $f") }
                    }
                    if (folders.isEmpty()) {
                        Text(
                            "مفيش فولدرات لسه — اكتب اسم فولدر جديد تحت.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    var newFolder by remember(moveTarget.file.name) { mutableStateOf("") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newFolder,
                        textStyle = dirTextStyle(newFolder),
                        onValueChange = { newFolder = it.take(40) },
                        label = { Text("فولدر جديد") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            val n = newFolder.trim()
                            if (n.isEmpty()) {
                                ToastCompat.show(context, "اكتب اسم الفولدر", true)
                            } else {
                                RecFolders.createFolder(context, n)
                                RecFolders.setFolder(context, moveTarget.file, n)
                                folderTarget = null
                                reload++
                                ToastCompat.show(context, "اتنقل لفولدر: $n")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("➕ إنشاء فولدر ونقل") }
                }
            },
            confirmButton = {
                TextButton(onClick = { folderTarget = null }) { Text("إلغاء") }
            }
        )
    }

    V535PlayerSheet(
        item = playerSheetItem,
        player = player,
        playingName = playingName,
        speed = speed,
        skipSec = settings.recSkipSec,
        onChangeSpeed = { s ->
            speed = s
            player.setSpeed(s)
        },
        onPlayItem = { it ->
            if (player.play(it.file, speed)) {
                playingName = it.file.absolutePath
                position = 0
            }
        },
        onStop = {
            player.stop()
            playingName = null
            position = 0
        },
        onDismiss = { playerSheetItem = null }
    )

    val quickRename = renameAfterSave
    if (quickRename != null) {
        V535QuickRenameDialog(
            initial = quickRename.name,
            onDismiss = { renameAfterSave = null },
            onSave = { newName ->
                Recordings.rename(context, quickRename.file, newName)
                renameAfterSave = null
                reload++
                ToastCompat.show(context, "اتغيّر الاسم: $newName")
            }
        )
    }

    val rename = renameTarget
    if (rename != null) {
        var text by remember(rename.file.name) { mutableStateOf(rename.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("اسم التسجيل") },
            text = {
                OutlinedTextField(
                    value = text,
                    textStyle = dirTextStyle(text),
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("الاسم") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Recordings.rename(context, rename.file, text.trim())
                    renameTarget = null
                    reload++
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("إلغاء") }
            }
        )
    }

    val notes = notesTarget
    if (notes != null) {
        var text by remember(notes.file.name) { mutableStateOf(notes.notes) }
        AlertDialog(
            onDismissRequest = { notesTarget = null },
            title = { Text("ملاحظات على التسجيل") },
            text = {
                OutlinedTextField(
                    value = text,
                    textStyle = dirTextStyle(text),
                    onValueChange = { text = it },
                    label = { Text("اكتب ملاحظاتك") },
                    minLines = 3
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Recordings.setNotes(context, notes.file, text)
                    notesTarget = null
                    reload++
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { notesTarget = null }) { Text("إلغاء") }
            }
        )
    }

    // تحويل التسجيل لنص
    val transcriptItem = transcriptTarget
    if (transcriptItem != null) {
        var text by remember(transcriptItem.file.name) { mutableStateOf(transcriptItem.transcript) }
        AlertDialog(
            onDismissRequest = { transcriptTarget = null },
            title = { Text("نص التسجيل") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "اكتب أو الصق نص التسجيل هنا، وهيتحفظ معاه ويظهر في القايمة والبحث.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = text,
                        textStyle = dirTextStyle(text),
                        onValueChange = { text = it },
                        label = { Text("النص") },
                        minLines = 5,
                        maxLines = 14,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "تقدر تكتب النص بنفسك، أو تسيبه وتضغط «تفريغ تلقائي» — التحويل بيشتغل " +
                            "أوفلاين بعد ما ينزل موديل العربية مرة واحدة.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        TextButton(onClick = {
                            reviewTarget = transcriptItem
                            reviewText = text
                            reviewSegs = runCatching {
                                Transcribe.segsFromJson(
                                    Recordings.transcriptSegsOf(context, transcriptItem.file.name)
                                )
                            }.getOrDefault(emptyList())
                            transcriptTarget = null
                        }) { Text("مراجعة النص") }
                        TextButton(onClick = {
                            transcriptTarget = null
                            if (Transcribe.isReady(context)) {
                                runTranscribe(transcriptItem)
                            } else {
                                modelAsk = transcriptItem
                            }
                        }) { Text("🔤 تفريغ تلقائي") }
                        TextButton(onClick = {
                            Exporter.copy(context, text)
                        }) { Text("نسخ") }
                        TextButton(onClick = {
                            if (text.isBlank()) {
                                ToastCompat.show(context, "مفيش نص تشاركه")
                            } else {
                                Exporter.shareText(context, text)
                            }
                        }) { Text("مشاركة") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Recordings.setTranscript(context, transcriptItem.file, text.trim())
                    transcriptTarget = null
                    reload++
                    ToastCompat.show(context, "النص اتحفظ")
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { transcriptTarget = null }) { Text("إلغاء") }
            }
        )
    }

    // ٥٫٢٣: مراجعة النص بعد التفريغ (تعديل + حفظ + جمل بتوقيتاتها تدوس عليها تشتغل من وقتها)
    val reviewItem = reviewTarget
    if (reviewItem != null) {
        TranscriptReviewDialog(
            itemName = reviewItem.file.name,
            initialText = reviewText,
            segments = reviewSegs,
            timingsEnabled = settings.transcriptTimings,
            onDismiss = { reviewTarget = null },
            onSave = { newText ->
                val keptSegs = if (newText.trim() == reviewText.trim()) {
                    Transcribe.segsToJson(reviewSegs)
                } else {
                    ""
                }
                Recordings.setTranscript(context, reviewItem.file, newText.trim(), keptSegs)
                reviewTarget = null
                reload++
                ToastCompat.show(context, "النص اتحفظ")
            },
            onPlayFrom = { ms ->
                settings.click()
                if (player.play(reviewItem.file, speed, ms)) {
                    playingName = reviewItem.file.absolutePath
                    runCatching { DocTouch.played(context, reviewItem.file.name) }
                }
            },
            onCopy = { Exporter.copy(context, it) },
            onShare = { t ->
                if (t.isBlank()) ToastCompat.show(context, "مفيش نص") else Exporter.shareText(context, t)
            }
        )
    }

    // ٥٫٣١: تقليم الصمت الطويل (الأول والوسط والآخر) — نسخة جديدة والأصل يفضل
    val silence = silenceTarget
    if (silence != null) {
        var working by remember(silence.file.name) { mutableStateOf(false) }
        var made by remember(silence.file.name) { mutableStateOf<File?>(null) }
        var madeLabel by remember(silence.file.name) { mutableStateOf("") }
        val level = settings.recSilenceLevel
        AlertDialog(
            onDismissRequest = { if (!working) silenceTarget = null },
            title = { Text("🧹 تقليم الصمت") },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "هنشيل الصمت الطويل من التسجيل كله — من الأول والآخر ومن النص كمان — والتسجيل الأصلي يفضل زي ما هو، " +
                            "والنسخة النضيفة تتحفظ جنبه.\nقوة التقليم: " + v531SilenceLevelName(level) +
                            " (تتغير من الإعدادات ← «٥٫٣١: التسجيلات وأذكار الصلاة»).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (working) {
                        Spacer(Modifier.height(8.dp))
                        Text("بيقلم…", style = MaterialTheme.typography.labelMedium)
                    }
                    val m = made
                    if (m != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "اتحفظ: $madeLabel — المدة ${Tools.duration(Recordings.durationMs(m))} بدل ${Tools.duration(silence.durationMs)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = {
                                settings.click()
                                if (player.play(m, speed)) playingName = m.absolutePath
                            }) { Text("▶ اسمع") }
                            if (settings.recCutUndo) {
                                TextButton(onClick = {
                                    settings.click()
                                    runCatching { m.delete() }
                                    Recordings.forget(context, m.name)
                                    made = null
                                    madeLabel = ""
                                    reload++
                                    ToastCompat.show(context, "اترجعت — النسخة المقلمة اتشالت والأصل زي ما هو")
                                }) { Text("↩ استرجاع") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = {
                    working = true
                    scope.launch {
                        val dir = Recordings.dir(context)
                        val out = File(dir, "silence-" + System.currentTimeMillis() + ".m4a")
                        val prm = v531SilenceParams(level)
                        val ok = withContext(Dispatchers.IO) {
                            AudioTools.trimSilences(silence.file, out, prm.first, prm.second, prm.third)
                        }
                        working = false
                        if (ok) {
                            Recordings.rename(context, out, silence.name + " (بدون صمت)")
                            Recordings.setNotes(context, out, silence.notes)
                            Recordings.setTranscript(context, out, silence.transcript)
                            made = out
                            madeLabel = silence.name + " (بدون صمت)"
                            reload++
                            ToastCompat.show(context, "اتحفظ مقطع من غير صمت")
                            if (!settings.recCutUndo) silenceTarget = null
                        } else {
                            ToastCompat.show(context, "مفيش صمت طويل يستاهل القص", true)
                        }
                    }
                }) { Text("قص واحفظ نسخة") }
            },
            dismissButton = {
                TextButton(onClick = { silenceTarget = null }, enabled = !working) { Text("إغلاق") }
            }
        )
    }

    // دمج تسجيلين
    val merging = mergeTarget
    if (merging != null) {
        val others = items.filter { it.file.name != merging.file.name }
        var working by remember(merging.file.name) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!working) mergeTarget = null },
            title = { Text("دمج «${merging.name}» مع") },
            text = {
                Column {
                    Text(
                        "اختار التسجيل التاني، وهيتعمل ملف جديد فيه الاتنين ورا بعض.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (others.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("محتاج تسجيلين على الأقل عشان تدمج.", style = MaterialTheme.typography.bodyMedium)
                    }
                    Column(
                        Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        for (other in others) {
                            TextButton(
                                enabled = !working,
                                onClick = {
                                    working = true
                                    scope.launch {
                                        val dir = Recordings.dir(context)
                                        val out = File(dir, "merge-" + System.currentTimeMillis() + ".m4a")
                                        val ok = withContext(Dispatchers.IO) {
                                            AudioTools.merge(merging.file, other.file, out)
                                        }
                                        working = false
                                        if (ok) {
                                            Recordings.rename(
                                                context,
                                                out,
                                                merging.name + " + " + other.name
                                            )
                                            ToastCompat.show(context, "اتعمل ملف مدموج")
                                            mergeTarget = null
                                            reload++
                                        } else {
                                            ToastCompat.show(
                                                context,
                                                "الدمج فشل — مقدرتش أدمج التسجيلين",
                                                true
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(other.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        Tools.duration(other.durationMs),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                    if (working) {
                        Text("بيدمج…", style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mergeTarget = null }, enabled = !working) { Text("إلغاء") }
            }
        )
    }

    // ٥٫٣١: ✂️ اقتطاع بيدين (بداية/نهاية) + استرجاع
    val cut = cutTarget
    if (cut != null) {
        val totalMs = cut.durationMs.coerceAtLeast(1000L)
        var startMs by remember(cut.file.name) { mutableLongStateOf(0L) }
        var endMs by remember(cut.file.name) { mutableLongStateOf(totalMs) }
        var working by remember(cut.file.name) { mutableStateOf(false) }
        var made by remember(cut.file.name) { mutableStateOf<File?>(null) }
        var madeLabel by remember(cut.file.name) { mutableStateOf("") }
        fun previewFrom(ms: Long) {
            settings.click()
            if (player.play(cut.file, speed, ms.coerceAtLeast(0L))) {
                playingName = cut.file.absolutePath
                runCatching { DocTouch.played(context, cut.file.name) }
            }
        }
        AlertDialog(
            onDismissRequest = { if (!working) cutTarget = null },
            title = { Text("✂️ اقتطاع «${cut.name}»") },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "المدة الكاملة: ${Tools.duration(totalMs)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "من ${Tools.duration(startMs)} إلى ${Tools.duration(endMs)} — المدة ${Tools.duration(endMs - startMs)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    V531RangeBar(
                        totalMs = totalMs,
                        startMs = startMs,
                        endMs = endMs,
                        onChange = { s2, e2 -> startMs = s2; endMs = e2 }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { previewFrom(startMs) }) { Text("▶ من البداية") }
                        TextButton(onClick = { previewFrom((endMs - 3000L).coerceAtLeast(0L)) }) { Text("▶ قبل النهاية") }
                        TextButton(
                            enabled = startMs > 0L || endMs < totalMs,
                            onClick = {
                                settings.click()
                                startMs = 0L
                                endMs = totalMs
                            }
                        ) { Text("↩ استرجاع") }
                    }
                    if (working) {
                        Spacer(Modifier.height(6.dp))
                        Text("بيقص…", style = MaterialTheme.typography.labelMedium)
                    }
                    val m = made
                    if (m != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "اتحفظ: $madeLabel — المدة ${Tools.duration(Recordings.durationMs(m))}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = {
                                settings.click()
                                if (player.play(m, speed)) playingName = m.absolutePath
                            }) { Text("▶ اسمع") }
                            if (settings.recCutUndo) {
                                TextButton(onClick = {
                                    settings.click()
                                    runCatching { m.delete() }
                                    Recordings.forget(context, m.name)
                                    made = null
                                    madeLabel = ""
                                    reload++
                                    ToastCompat.show(context, "اترجعت — النسخة المقصوصة اتشالت والأصل زي ما هو")
                                }) { Text("↩ استرجاع") }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = {
                    working = true
                    scope.launch {
                        val dir = Recordings.dir(context)
                        val out = File(dir, "trim-" + System.currentTimeMillis() + ".m4a")
                        val ok = withContext(Dispatchers.IO) {
                            Trimmer.trim(cut.file, out, startMs, endMs)
                        }
                        working = false
                        if (ok) {
                            Recordings.rename(context, out, cut.name + " (مقصوص)")
                            Recordings.setNotes(context, out, cut.notes)
                            Recordings.setTranscript(context, out, cut.transcript)
                            made = out
                            madeLabel = cut.name + " (مقصوص)"
                            reload++
                            ToastCompat.show(context, "اتحفظ المقطع الجديد")
                            if (!settings.recCutUndo) cutTarget = null
                        } else {
                            ToastCompat.show(context, "القص فشل — جرّب مدى تاني", true)
                        }
                    }
                }) { Text("قص واحفظ نسخة") }
            },
            dismissButton = {
                TextButton(onClick = { cutTarget = null }, enabled = !working) { Text("إغلاق") }
            }
        )
    }

    // ٥٫٣١: 📤 مشاركة/واتساب — الملف الصوتي أو نص التفريغ
    val share = shareTarget
    if (share != null) {
        val text = share.transcript.trim()
        AlertDialog(
            onDismissRequest = { shareTarget = null },
            title = { Text("📤 مشاركة «${share.name}»") },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    Text("الملف الصوتي:", style = MaterialTheme.typography.labelMedium)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = {
                            settings.click()
                            V531Share.audio(context, share.file, if (settings.recShareText) text else "", false)
                        }) { Text("📤 مشاركة الملف") }
                        TextButton(onClick = {
                            settings.click()
                            V531Share.audio(context, share.file, if (settings.recShareText) text else "", true)
                        }) { Text("💬 واتساب") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("نص التفريغ:", style = MaterialTheme.typography.labelMedium)
                    if (text.isBlank()) {
                        Text(
                            "مفيش نص لسه — اعمل «🔤 تفريغ تلقائي» أو اكتب النص من «📄 تحويل لنص».",
                            style = MaterialTheme.typography.labelSmall
                        )
                    } else {
                        Text(
                            text.take(160),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextButton(onClick = {
                                settings.click()
                                Exporter.shareText(context, text)
                            }) { Text("📤 مشاركة النص") }
                            TextButton(onClick = {
                                settings.click()
                                Exporter.shareWhatsApp(context, text)
                            }) { Text("💬 واتساب") }
                            TextButton(onClick = { Exporter.copy(context, text) }) { Text("📋 نسخ") }
                        }
                    }
                    if (settings.recShareText) {
                        Text(
                            "مفتاح «إرفاق النص مع الملف» شغال: الملف بيتشارك ومعه نص التفريغ.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { shareTarget = null }) { Text("إغلاق") }
            }
        )
    }

    // ٥٫٣١: 🔖 إشارة — حدد لحظة واحفظها وارجع لها بعدين
    val mark = markTarget
    if (mark != null) {
        val totalMs = mark.durationMs.coerceAtLeast(1000L)
        var posF by remember(mark.file.name) { mutableFloatStateOf(0f) }
        var label by remember(mark.file.name) { mutableStateOf("") }
        val isPlayingThis = playingName == mark.file.absolutePath
        LaunchedEffect(mark.file.name) {
            if (playingName == mark.file.absolutePath) {
                posF = player.positionMs().toFloat().coerceIn(0f, totalMs.toFloat())
            }
        }
        val marks = remember(mark.file.name, reload) { Recordings.marksOf(context, mark.file.name) }
        AlertDialog(
            onDismissRequest = { markTarget = null },
            title = { Text("🔖 إشارة على «${mark.name}»") },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "الوقت المختار: " + Tools.duration(posF.toLong()) +
                            if (isPlayingThis) " (بيتشغّل دلوقتي: " + Tools.duration(player.positionMs().toLong()) + ")" else "",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = posF.coerceIn(0f, totalMs.toFloat()),
                        onValueChange = { posF = it },
                        valueRange = 0f..totalMs.toFloat()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            settings.click()
                            if (player.play(mark.file, speed, posF.toLong())) playingName = mark.file.absolutePath
                        }) { Text("▶ من هنا") }
                        if (isPlayingThis) {
                            TextButton(onClick = {
                                posF = player.positionMs().toFloat().coerceIn(0f, totalMs.toFloat())
                            }) { Text("⏱ خُد اللحظة الحالية") }
                        }
                    }
                    OutlinedTextField(
                        value = label,
                        textStyle = dirTextStyle(label),
                        onValueChange = { label = it },
                        singleLine = true,
                        label = { Text("اسم للإشارة (اختياري)") },
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    TextButton(onClick = {
                        settings.click()
                        val at = posF.toLong().coerceIn(0L, totalMs)
                        val lbl = label.trim().ifBlank {
                            if (settings.recMarkAutoLabel) "إشارة " + Tools.duration(at) else ""
                        }
                        Recordings.addMark(context, mark.file, at, lbl)
                        label = ""
                        reload++
                        ToastCompat.show(context, "اتحفظت الإشارة عند " + Tools.duration(at))
                    }) { Text("＋ أضف إشارة هنا") }

                    Spacer(Modifier.height(8.dp))
                    Text("الإشارات المحفوظة (${marks.size}):", style = MaterialTheme.typography.labelMedium)
                    if (marks.isEmpty()) {
                        Text("مفيش إشارات على التسجيل ده.", style = MaterialTheme.typography.labelSmall)
                    }
                    for ((idx, mk) in marks.withIndex()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                settings.click()
                                if (player.play(mark.file, speed, mk.atMs)) playingName = mark.file.absolutePath
                            }) {
                                Text("▶ " + Tools.duration(mk.atMs) + (if (mk.label.isNotBlank()) " " + mk.label else ""))
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                settings.click()
                                Recordings.removeMark(context, mark.file, idx)
                                reload++
                            }) { Text("✕") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { markTarget = null }) { Text("إغلاق") }
            }
        )
    }

    val link = linkTarget
    if (link != null) {
        LinkToNoteDialog(
            recording = link,
            onDismiss = { linkTarget = null },
            onLinked = {
                linkTarget = null
                ToastCompat.show(context, "اتربط بالملاحظة")
            }
        )
    }

    val del = deleteTarget
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف التسجيل؟") },
            text = { Text("«${del.name}» هيتنقل لسلة المهملات، وتقدر ترجّعه من هناك.") },
            confirmButton = {
                TextButton(onClick = {
                    if (playingName == del.file.absolutePath) {
                        player.stop()
                        playingName = null
                    }
                    Recordings.trash(context, del)
                    deleteTarget = null
                    reload++
                }) { Text("احذف") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            }
        )
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("تفريغ السلة؟") },
            text = { Text("كل التسجيلات اللي في السلة هتتحذف نهائي.") },
            confirmButton = {
                TextButton(onClick = {
                    Recordings.emptyTrash(context)
                    confirmEmpty = false
                    reload++
                }) { Text("افضيها") }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text("إلغاء") }
            }
        )
    }

    if (transcribeBusy) {
        BusyDialog(
            title = "تفريغ تلقائي",
            message = transcribeMsg,
            progress = transcribeProgress
        )
    }

    val asking = modelAsk
    if (asking != null) {
        AlertDialog(
            onDismissRequest = { modelAsk = null },
            title = { Text("تنزيل موديل التفريغ") },
            text = {
                Text(
                    "موديل العربية للتفريغ حجمه ٣١٨ م.ب، بيتحمّل مرة واحدة على الموبايل وبعد كده " +
                        "التفريغ بيشتغل من غير نت. الأفضل تكون على واي فاي ومقفول على الكهربا."
                )
            },
            confirmButton = {
                TextButton(onClick = { runTranscribe(asking) }) { Text("نزّله وفرّغ") }
            },
            dismissButton = {
                TextButton(onClick = { modelAsk = null }) { Text("بعدين") }
            }
        )
    }

    // ٥٫٣٣: فولدر جديد
    if (newFolderOpen) {
        AlertDialog(
            onDismissRequest = {
                newFolderOpen = false
                newFolderForPicked = false
            },
            title = { Text("فولدر جديد") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    textStyle = dirTextStyle(newFolderName),
                    onValueChange = { newFolderName = it },
                    singleLine = true,
                    label = { Text("اسم الفولدر") },
                    modifier = Modifier.keepInViewOnFocus()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = newFolderName.trim()
                    if (n.isNotEmpty()) {
                        RecFolders.createFolder(context, n)
                        if (newFolderForPicked) {
                            for (it2 in items.filter { picked.contains(it.file.name) }) {
                                RecFolders.setFolder(context, it2.file, n)
                            }
                            ToastCompat.show(context, "اتنقل لفولدر: $n")
                            picked = emptySet()
                            pickMode = false
                        } else {
                            ToastCompat.show(context, "اتعمل فولدر: $n")
                        }
                        newFolderForPicked = false
                        newFolderOpen = false
                        reload++
                    }
                }) { Text("إنشاء") }
            },
            dismissButton = {
                TextButton(onClick = {
                    newFolderOpen = false
                    newFolderForPicked = false
                }) { Text("إلغاء") }
            }
        )
    }

    // ٥٫٣٣: نقل التسجيلات المحددة لفولدر
    if (movePickedOpen) {
        AlertDialog(
            onDismissRequest = { movePickedOpen = false },
            title = { Text("نقل ${picked.size} تسجيل لفولدر") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    TextButton(
                        onClick = {
                            for (it2 in items.filter { picked.contains(it.file.name) }) {
                                RecFolders.setFolder(context, it2.file, "")
                            }
                            movePickedOpen = false
                            picked = emptySet()
                            pickMode = false
                            reload++
                            ToastCompat.show(context, "بقى من غير فولدر")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("بدون فولدر") }
                    for (f in folders) {
                        TextButton(
                            onClick = {
                                for (it2 in items.filter { picked.contains(it.file.name) }) {
                                    RecFolders.setFolder(context, it2.file, f)
                                }
                                movePickedOpen = false
                                picked = emptySet()
                                pickMode = false
                                reload++
                                ToastCompat.show(context, "اتنقل لفولدر: $f")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("📁 $f") }
                    }
                    TextButton(
                        onClick = {
                            movePickedOpen = false
                            newFolderName = ""
                            newFolderForPicked = true
                            newFolderOpen = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("＋ فولدر جديد") }
                }
            },
            confirmButton = {
                TextButton(onClick = { movePickedOpen = false }) { Text("إلغاء") }
            }
        )
    }

    // ٥٫٣٣: حذف التسجيلات المحددة
    if (confirmDeletePicked) {
        AlertDialog(
            onDismissRequest = { confirmDeletePicked = false },
            title = { Text("حذف ${picked.size} تسجيل؟") },
            text = { Text("التسجيلات المحددة هتتنقل لسلة المهملات، وتقدر ترجّعها من هناك.") },
            confirmButton = {
                TextButton(onClick = {
                    val targets = items.filter { picked.contains(it.file.name) }
                    for (it2 in targets) {
                        if (playingName == it2.file.absolutePath) {
                            player.stop()
                            playingName = null
                        }
                        Recordings.trash(context, it2)
                    }
                    confirmDeletePicked = false
                    picked = emptySet()
                    pickMode = false
                    reload++
                }) { Text("احذف") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeletePicked = false }) { Text("إلغاء") }
            }
        )
    }
}

/** سلة مهملات التسجيلات. */
@Composable
private fun RecorderTrash(
    recList: List<RecItem>,
    onBack: () -> Unit,
    onRestore: (RecItem) -> Unit,
    onDeleteForever: (RecItem) -> Unit,
    onEmpty: () -> Unit
) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ رجوع") }
            Text(
                "سلة التسجيلات (${recList.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { confirm = true }, enabled = recList.isNotEmpty()) {
                Text("تفريغ", color = MaterialTheme.colorScheme.error)
            }
        }
        if (recList.isEmpty()) {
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
                items(recList, key = { it.file.name }) { item ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "اتحذف: " + Tools.stamp(item.trashedAt) +
                                    " • ${Tools.duration(item.durationMs)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                TextButton(onClick = { onRestore(item) }) { Text("استرجاع") }
                                TextButton(onClick = { onDeleteForever(item) }) {
                                    Text("حذف نهائي", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("تفريغ السلة؟") },
            text = { Text("كل التسجيلات هتتحذف نهائي ومش هينفع ترجّعها.") },
            confirmButton = {
                TextButton(onClick = {
                    onEmpty()
                    confirm = false
                }) { Text("افضيها") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("إلغاء") }
            }
        )
    }
}

/** ربط تسجيل بملاحظة موجودة أو بملاحظة جديدة. */
@Composable
private fun LinkToNoteDialog(recording: RecItem, onDismiss: () -> Unit, onLinked: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf<List<Doc>>(emptyList()) }

    LaunchedEffect(Unit) {
        docs = withContext(Dispatchers.IO) { Documents.list(context) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اربط «${recording.name}» بملاحظة") },
        text = {
            Column(Modifier.height(320.dp)) {
                TextButton(
                    onClick = {
                        scope.launch {
                            val doc = NoteDates.withToday(Documents.newDoc())
                            val withAudio = doc.copy(
                                blocks = doc.blocks + Block(
                                    type = BlockType.AUDIO,
                                    audioName = recording.name,
                                    audioPath = recording.file.absolutePath
                                )
                            )
                            withContext(Dispatchers.IO) { Documents.save(context, withAudio) }
                            RecNoteLinks.link(context, recording.file.absolutePath, doc.id)
                            onLinked()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("＋ ملاحظة جديدة فيها التسجيل") }

                if (docs.isEmpty()) {
                    Text("مفيش ملاحظات محفوظة", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(docs, key = { it.id }) { doc ->
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            val fresh = withContext(Dispatchers.IO) {
                                                Documents.load(context, doc.id)
                                            } ?: doc
                                            val updated = fresh.copy(
                                                blocks = fresh.blocks + Block(
                                                    type = BlockType.AUDIO,
                                                    audioName = recording.name,
                                                    audioPath = recording.file.absolutePath
                                                ),
                                                updatedAt = System.currentTimeMillis()
                                            )
                                            withContext(Dispatchers.IO) { Documents.save(context, updated) }
                                            RecNoteLinks.link(context, recording.file.absolutePath, fresh.id)
                                            onLinked()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(doc.displayTitle, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            Tools.stamp(doc.updatedAt),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("قفل") }
        }
    )
}

/** دمج مقطع جديد مع تسجيل موجود (نفس الطريقة اللي بيتعمل بيها الدمج). */
private suspend fun appendTo(context: android.content.Context, target: RecItem, segment: File): Boolean {
    val dir = Recordings.dir(context)
    val out = File(dir, "append-" + System.currentTimeMillis() + ".m4a")
    val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        AudioTools.merge(target.file, segment, out)
    }
    if (!ok) {
        if (out.exists()) out.delete()
        segment.delete()
        return false
    }
    return try {
        val original = target.file
        val combined = File(dir, original.name)
        if (combined.exists()) combined.delete()
        val moved = out.renameTo(combined)
        segment.delete()
        moved
    } catch (e: Exception) {
        false
    }
}
