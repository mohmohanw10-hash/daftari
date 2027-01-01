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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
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
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

@Composable
fun ToolChip(label: String, onClick: () -> Unit) {
    val settings = LocalSettings.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp)
    ) {
        TextButton(onClick = {
            settings.click()
            onClick()
        }) { Text(label, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
fun PaletteDialog(
    title: String,
    colors: List<Palette.C>,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                for (c in colors) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(c.argb) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .background(
                                    if (c.argb == 0) MaterialTheme.colorScheme.surface
                                    else Color(c.argb),
                                    CircleShape
                                )
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(c.name)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("قفل") }
        }
    )
}

@Composable
fun ReminderDialog(
    reminder: NoteReminders.Item?,
    onDismiss: () -> Unit,
    onPickTime: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تذكير بالملاحظة") },
        text = {
            Column {
                if (reminder == null) {
                    Text("مفيش تذكير مربوط بالملاحظة دي.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(
                        "التذكير الحالي: " + Tools.stamp(reminder.at),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "لما التذكير يرنّ، بيوصل إشعار، ولما تضغط عليه بيفتح الملاحظة.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onPickTime) {
                Text(if (reminder == null) "حدّد وقت" else "غيّر الوقت")
            }
        },
        dismissButton = {
            Row {
                if (reminder != null) {
                    TextButton(onClick = onCancel) {
                        Text("إلغاء التذكير", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("قفل") }
            }
        }
    )
}

@Composable
fun TableSizeDialog(
    onDismiss: () -> Unit,
    onCreate: (Int, Int) -> Unit
) {
    var rows by remember { mutableStateOf("3") }
    var cols by remember { mutableStateOf("3") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("جدول جديد") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rows,
                        textStyle = dirTextStyle(rows),
                        onValueChange = { rows = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("صفوف") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cols,
                        textStyle = dirTextStyle(cols),
                        onValueChange = { cols = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("أعمدة") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "بعد الإضافة هتقدر تكتب جوه الخلايا وتزود أو تشيل صفوف وأعمدة.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onCreate(
                    (rows.toIntOrNull() ?: 3).coerceIn(1, 12),
                    (cols.toIntOrNull() ?: 3).coerceIn(1, 8)
                )
            }) { Text("أضف") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun TableEditorDialog(
    initial: List<List<String>>,
    onDismiss: () -> Unit,
    onSave: (List<List<String>>) -> Unit
) {
    var rows by remember { mutableStateOf(initial.ifEmpty { List(3) { List(3) { "" } } }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل الجدول") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                rows.forEachIndexed { rIdx, row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        row.forEachIndexed { cIdx, cell ->
                            OutlinedTextField(
                                value = cell,
                                onValueChange = { v ->
                                    rows = rows.mapIndexed { i, r ->
                                        if (i == rIdx) r.mapIndexed { j, c -> if (j == cIdx) v else c } else r
                                    }
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    TextButton(onClick = {
                        val cols = rows.firstOrNull()?.size ?: 1
                        rows = rows + listOf(List(cols) { "" })
                    }) { Text("+ صف") }
                    TextButton(onClick = {
                        if (rows.size > 1) rows = rows.dropLast(1)
                    }) { Text("- صف") }
                    TextButton(onClick = {
                        rows = rows.map { it + "" }
                    }) { Text("+ عمود") }
                    TextButton(onClick = {
                        val cols = rows.firstOrNull()?.size ?: 0
                        if (cols > 1) rows = rows.map { it.dropLast(1) }
                    }) { Text("- عمود") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(rows) }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
fun BlockRow(
    block: Block,
    active: Boolean,
    fontSize: Float,
    number: Int,
    selStart: Int,
    selEnd: Int,
    onActivate: (Int) -> Unit,
    onChange: (List<Span>, TextRange) -> Unit,
    onEditTable: () -> Unit,
    onDeleteBlock: () -> Unit,
    onToggleCheck: () -> Unit = {},
    onAnnotate: (Block) -> Unit = {},
    onEditInk: (Block) -> Unit = {},
    onExtractText: (Block) -> Unit = {},
    onSaveOcr: (Block, String) -> Unit = { _, _ -> },
    onTranscribeAudio: (Block) -> Unit = {},
    captionEditable: Boolean = false,
    onCaptionChange: (Block, String) -> Unit = { _, _ -> }
) {
    when (block.type) {
        BlockType.IMAGE -> AnnotatedImageBlockView(
            block = block,
            onAnnotate = { onAnnotate(block) },
            onExtractText = { onExtractText(block) },
            onRemove = onDeleteBlock,
            onSaveOcr = { text -> onSaveOcr(block, text) },
            captionEditable = captionEditable,
            onCaptionChange = { cap -> onCaptionChange(block, cap) }
        )
        BlockType.INK -> InkBlockView(
            block = block,
            onEdit = { onEditInk(block) },
            onRemove = onDeleteBlock
        )
        BlockType.ANCHOR -> Box(Modifier.padding(vertical = 3.dp)) {
            AnchorBlockView(block, onDeleteBlock)
        }
        BlockType.PDF -> PdfBlockView(block, onDeleteBlock)
        BlockType.TABLE -> TableBlockView(block, onEditTable, onDeleteBlock)
        BlockType.AUDIO -> Box(Modifier.padding(vertical = 3.dp)) {
            AudioChip(block, onDeleteBlock, onTranscribe = { onTranscribeAudio(block) })
        }
        BlockType.CHECK -> CheckBlockRow(
            block = block,
            active = active,
            fontSize = fontSize,
            selStart = selStart,
            selEnd = selEnd,
            onActivate = onActivate,
            onChange = onChange,
            onToggleCheck = onToggleCheck,
            onDelete = onDeleteBlock
        )
        else -> {
            val base = if (block.type == BlockType.HEADING) fontSize * 1.45f else fontSize
            val textAlign = when (block.align) {
                BlockAlign.CENTER -> TextAlign.Center
                BlockAlign.END -> TextAlign.End
                else -> TextAlign.Start
            }
            val color = MaterialTheme.colorScheme.onSurface

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.Top
            ) {
                when (block.type) {
                    BlockType.BULLET -> Text(
                        "•",
                        color = color,
                        fontSize = base.sp,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    BlockType.NUMBERED -> Text(
                        "$number.",
                        color = color,
                        fontSize = base.sp,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    else -> Unit
                }

                Box(Modifier.weight(1f)) {
                    if (active) {
                        ActiveBlockField(block, base, textAlign, color, selStart, selEnd, onChange)
                    } else {
                        PassiveBlock(block, base, textAlign, color, onActivate)
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageBlockView(block: Block, onRemove: () -> Unit) {
    val bitmap = remember(block.imagePath) { Images.load(block.imagePath, 1200) }
    ElevatedCard(
        modifier = Modifier.padding(vertical = 4.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(8.dp)) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = block.imageName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Text("الصورة مش موجودة على الجهاز", style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "🖼 " + block.imageName.ifBlank { "صورة" },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRemove) { Text("حذف") }
            }
        }
    }
}

/** بند قائمة: مربع اختيار + نص (يتشطّب لما يتعلّم عليه). */
@Composable
private fun CheckBlockRow(
    block: Block,
    active: Boolean,
    fontSize: Float,
    selStart: Int,
    selEnd: Int,
    onActivate: (Int) -> Unit,
    onChange: (List<Span>, TextRange) -> Unit,
    onToggleCheck: () -> Unit,
    onDelete: () -> Unit
) {
    val color = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = block.checked,
            onCheckedChange = { onToggleCheck() }
        )
        Box(Modifier.weight(1f)) {
            if (active) {
                ActiveBlockField(
                    block = block,
                    baseSize = fontSize,
                    align = TextAlign.Start,
                    color = color,
                    selStart = selStart,
                    selEnd = selEnd,
                    onChange = onChange
                )
            } else {
                Text(
                    text = SpanOps.annotated(block.spans, fontSize),
                    color = if (block.checked) color.copy(alpha = 0.55f) else color,
                    fontSize = fontSize.sp,
                    textDecoration = if (block.checked) TextDecoration.LineThrough else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(block.id) {
                            detectTapGestures { onActivate(block.text.length) }
                        }
                )
            }
        }
        TextButton(onClick = onDelete) {
            Text("✕", color = MaterialTheme.colorScheme.error)
        }
    }
}

/** مرفق PDF جوه الملاحظة: كارت باسم الملف + فتحه بتطبيق الجهاز. */
@Composable
private fun PdfBlockView(block: Block, onRemove: () -> Unit) {
    val context = LocalContext.current
    ElevatedCard(
        modifier = Modifier.padding(vertical = 4.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("📄", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    block.pdfName.ifBlank { "ملف PDF" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("مرفق جوه الملاحظة", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = {
                val file = File(block.pdfPath)
                if (block.pdfPath.isBlank() || !file.exists()) {
                    ToastCompat.show(context, "الملف مش موجود على الجهاز")
                } else {
                    Exporter.openFile(context, file, Exporter.PDF_MIME)
                }
            }) { Text("افتح") }
            TextButton(onClick = onRemove) {
                Text("حذف", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun TableBlockView(block: Block, onEdit: () -> Unit, onRemove: () -> Unit) {
    val border = MaterialTheme.colorScheme.outline
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        for (row in block.rows) {
            Row(Modifier.fillMaxWidth()) {
                for (cell in row) {
                    Box(
                        Modifier
                            .weight(1f)
                            .border(1.dp, border)
                            .padding(6.dp)
                    ) {
                        Text(
                            cell,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onEdit) { Text("▦ تعديل الجدول") }
            TextButton(onClick = onRemove) { Text("حذف", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ActiveBlockField(
    block: Block,
    baseSize: Float,
    align: TextAlign,
    color: Color,
    selStart: Int,
    selEnd: Int,
    onChange: (List<Span>, TextRange) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val viewRequester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var layout by remember(block.id) { mutableStateOf<TextLayoutResult?>(null) }
    var focused by remember(block.id) { mutableStateOf(false) }

    fun keepCursorVisible(offset: Int) {
        if (!V525Scroll.follow) return
        val l = layout ?: return
        val len = l.layoutInput.text.length
        val pos = offset.coerceIn(0, len)
        val rect = runCatching { l.getCursorRect(pos) }.getOrNull() ?: return
        // 5.26.1: السطر اللي بيتكتب يفضل فوق شريط «حفظ/كلمات» العائم وفوق الكيبورد بمسافة كافية.
        // الهدف اللي بنطلبه أطول من السطر بمقدار (ارتفاع الشريط + 120dp) مقصوص على قد الـviewport.
        val dens = V5261Scroll.density.coerceAtLeast(1f)
        val lineH = (rect.bottom - rect.top).coerceAtLeast(1f)
        val wantBelow = V5261Scroll.extraBottomPx.coerceAtLeast(0f)
        val viewport = V5261Scroll.viewportPx
        val maxExtra = if (viewport > 0f) (viewport - lineH - 16f * dens).coerceAtLeast(0f) else wantBelow
        val extra = minOf(wantBelow, maxExtra)
        val padTop = 16f * dens
        val target = androidx.compose.ui.geometry.Rect(
            rect.left,
            (rect.top - padTop).coerceAtLeast(0f),
            rect.right,
            rect.bottom + extra
        )
        scope.launch {
            runCatching { viewRequester.bringIntoView(target) }
        }
    }

    LaunchedEffect(block.id) {
        try {
            focusRequester.requestFocus()
        } catch (e: Exception) {
            // الخانة لسه مش جاهزة
        }
    }

    LaunchedEffect(focused) {
        if (focused && V525Scroll.follow) {
            delay(120)
            keepCursorVisible(selEnd)
            delay(260)
            keepCursorVisible(selEnd)
        }
    }

    // 5.26.1: أول ما الكيبورد يفتح والخانة مركّزة — نسحب السطر فوق الشريط العائم.
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0 && focused && V525Scroll.follow) {
            delay(140)
            keepCursorVisible(selEnd)
            delay(280)
            keepCursorVisible(selEnd)
        }
    }

    val text = SpanOps.annotated(block.spans, baseSize)
    val length = text.length
    val start = selStart.coerceIn(0, length)
    val end = selEnd.coerceIn(0, length)
    BasicTextField(
        value = TextFieldValueCompat.of(text, start, end),
        onValueChange = { value ->
            val spans = SpanOps.fromAnnotated(value.annotatedString)
            onChange(spans, value.selection)
            keepCursorVisible(value.selection.end)
        },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .bringIntoViewRequester(viewRequester)
            .onFocusChanged { focused = it.isFocused },
        textStyle = TextStyle(
            color = color,
            fontSize = baseSize.sp,
            textAlign = align
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        onTextLayout = { result ->
            layout = result
            if (focused) keepCursorVisible(end)
        }
    )
}

@Composable
private fun PassiveBlock(
    block: Block,
    baseSize: Float,
    align: TextAlign,
    color: Color,
    onActivate: (Int) -> Unit
) {
    var layout by remember(block.id) { mutableStateOf<TextLayoutResult?>(null) }
    val annotated = SpanOps.annotated(block.spans, baseSize)
    Text(
        text = annotated,
        color = if (annotated.isEmpty()) color.copy(alpha = 0.5f) else color,
        fontSize = baseSize.sp,
        textAlign = align,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(block.id) {
                detectTapGestures { pos ->
                    val offset = layout?.getOffsetForPosition(pos) ?: block.text.length
                    onActivate(offset)
                }
            },
        onTextLayout = { layout = it }
    )
}

/** يساعد في بناء TextFieldValue بنص منسّق وتحديد. */
private object TextFieldValueCompat {
    fun of(text: androidx.compose.ui.text.AnnotatedString, start: Int, end: Int) =
        androidx.compose.ui.text.input.TextFieldValue(
            annotatedString = text,
            selection = TextRange(start, end)
        )
}

@Composable
private fun AudioChip(block: Block, onRemove: () -> Unit, onTranscribe: () -> Unit = {}) {
    val context = LocalContext.current
    val player = remember(block.id) { AudioPlayer() }
    var playing by remember(block.id) { mutableStateOf(false) }
    var progress by remember(block.id) { mutableStateOf(0) }
    val transcribeProgress = AudioBlockTranscribe.running[block.id]

    DisposableEffect(block.id) {
        onDispose { player.stop() }
    }

    LaunchedEffect(playing) {
        while (playing) {
            progress = player.positionMs()
            if (!player.isPlaying()) playing = false
            delay(300)
        }
    }

    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        TextButton(
                            onClick = {
                                if (playing) {
                                    player.stop()
                                    playing = false
                                } else {
                                    val f = File(block.audioPath)
                                    if (f.exists()) playing = player.play(f, 1f)
                                }
                            },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Text(
                                if (playing) "⏸" else "▶",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "🎙 " + block.audioName.ifBlank { "تسجيل صوتي" },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (playing) {
                        Text(Tools.duration(progress.toLong()), style = MaterialTheme.typography.labelSmall)
                    }
                }
                // ٥٫٣٦: زر صغير يودّي للتسجيل نفسه في المسجّل
                TextButton(
                    onClick = { V522Nav.openRecording(context, block.audioPath) },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) { Text("🎯", fontSize = 13.sp) }
                // ٥٫٣٦: زر صغير يودّي لقايمة التسجيلات
                TextButton(
                    onClick = { V522Nav.recordings(context) },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) { Text("📼", fontSize = 13.sp) }
                if (transcribeProgress != null) {
                    Text(
                        if (transcribeProgress < 0) "⏳" else transcribeProgress.toString() + "٪",
                        style = MaterialTheme.typography.labelSmall
                    )
                } else {
                    TextButton(
                        onClick = onTranscribe,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            if (block.transcript.isBlank()) "تفريغ" else "إعادة",
                            fontSize = 11.sp
                        )
                    }
                }
                TextButton(
                    onClick = onRemove,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) { Text("حذف", fontSize = 11.sp) }
            }
            if (block.transcript.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        "📝 " + block.transcript,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { Exporter.copy(context, block.transcript) }) { Text("نسخ") }
                }
            }
        }
    }
}

/** تسجيل مقطع جديد مباشرة جوه الملاحظة. */
@Composable
fun RecordClipDialog(
    noteTitle: String,
    onDismiss: () -> Unit,
    onSaved: (File) -> Unit
) {
    val context = LocalContext.current
    val engine = remember { RecorderEngine(context) }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0L) }
    var error by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            if (engine.isRecording) engine.stop()
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            elapsed = engine.elapsedMs()
            delay(200)
        }
    }

    fun begin() {
        val f = engine.start()
        if (f == null) {
            error = "مش قادر أبدأ التسجيل — اتأكد من إذن المايك"
        } else {
            recording = true
            elapsed = 0L
            error = ""
        }
    }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) begin() else error = "التسجيل محتاج إذن المايك"
    }

    // ٥٫٢٤: التسجيل يبدأ على طول أول ما الكارت يظهر — مفيش خطوة «ابدأ التسجيل»
    LaunchedEffect(Unit) {
        if (!recording) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) {
                begin()
            } else {
                permission.launch(android.Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (engine.isRecording) engine.stop()
            onDismiss()
        },
        title = { Text("تسجيل مقطع جوه الملاحظة") },
        text = {
            Column {
                Text(Tools.duration(elapsed), style = MaterialTheme.typography.headlineMedium)
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (recording) "بيسجّل… اضغط «إيقاف وإضافة» لما تخلص" else "بجهّز التسجيل…",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (recording) {
                    val f = engine.stop()
                    recording = false
                    if (f == null) {
                        error = "التسجيل كان قصير جدًا"
                    } else {
                        Recordings.rename(context, f, "مقطع في «$noteTitle»")
                        onSaved(f)
                    }
                } else {
                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.RECORD_AUDIO
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (granted) begin() else permission.launch(android.Manifest.permission.RECORD_AUDIO)
                }
            }) { Text(if (recording) "إيقاف وإضافة" else "ابدأ التسجيل") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (engine.isRecording) engine.stop()
                onDismiss()
            }) { Text("إغلاق") }
        }
    )
}

/** اختيار تسجيل لإدراجه في الملاحظة. */
@Composable
fun RecordingPicker(onDismiss: () -> Unit, onPick: (RecItem) -> Unit) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<RecItem>>(emptyList()) }
    LaunchedEffect(Unit) {
        items = withContext(Dispatchers.IO) { Recordings.list(context) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اربط تسجيل داخل الملاحظة") },
        text = {
            if (items.isEmpty()) {
                Text("مفيش تسجيلات لسه — سجّل من تبويب المسجل")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (it in items) {
                        TextButton(onClick = { onPick(it) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(it.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Tools.duration(it.durationMs) + " • " + Tools.date(it.created),
                                    style = MaterialTheme.typography.labelSmall
                                )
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
