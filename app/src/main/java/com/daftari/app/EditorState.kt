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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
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

/** حالة تحرير مستند: المقاطع + التحديد + تراجع/إعادة. */
class EditorState(
    context: android.content.Context,
    start: Doc,
    val baseFontSize: Float
) {

    private val appContext = context.applicationContext

    var doc by mutableStateOf(start)
        private set

    var activeId by mutableStateOf<String?>(start.blocks.firstOrNull()?.id)
    var selStart by mutableStateOf(0)
    var selEnd by mutableStateOf(0)

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    var lastSavedAt by mutableStateOf(0L)
        private set

    private val undoStack = ArrayList<List<Block>>()
    private val redoStack = ArrayList<List<Block>>()
    private var lastTypedAt = 0L

    fun currentBlock(): Block? = doc.blocks.firstOrNull { it.id == activeId }

    private fun indexOf(id: String?): Int = if (id == null) -1 else doc.blocks.indexOfFirst { it.id == id }

    private fun pushUndo(before: List<Block>) {
        undoStack.add(before)
        if (undoStack.size > 80) undoStack.removeAt(0)
        redoStack.clear()
        canUndo = true
        canRedo = false
    }

    private fun apply(blocks: List<Block>, record: Boolean) {
        if (record) pushUndo(doc.blocks)
        doc = doc.copy(blocks = blocks)
    }

    fun activate(id: String, offset: Int) {
        activeId = id
        val max = doc.blocks.firstOrNull { it.id == id }?.text?.length ?: 0
        val off = offset.coerceIn(0, max)
        selStart = off
        selEnd = off
    }

    fun updateSelection(start: Int, end: Int) {
        selStart = start
        selEnd = end
    }

    /** تعديل نص مقطع، مع تقسيمه لو المستخدم كتب سطر جديد. */
    fun onTextChange(id: String, spans: List<Span>, selection: TextRange) {
        val idx = indexOf(id)
        if (idx < 0) return
        val text = SpanOps.text(spans)
        val now = System.currentTimeMillis()
        val record = now - lastTypedAt > 1200L
        lastTypedAt = now

        if (!text.contains('\n')) {
            val blocks = doc.blocks.toMutableList()
            blocks[idx] = blocks[idx].copy(spans = spans)
            apply(blocks, record)
            selStart = selection.start
            selEnd = selection.end
            return
        }

        val chars = SpanOps.charList(spans)
        val segments = ArrayList<List<Span>>()
        var segStart = 0
        for (k in chars.indices) {
            if (chars[k].text == "\n") {
                segments.add(chars.subList(segStart, k).toList())
                segStart = k + 1
            }
        }
        segments.add(chars.subList(segStart, chars.size).toList())
        if (segments.isEmpty()) segments.add(listOf(Span("")))

        val original = doc.blocks[idx]
        val built = ArrayList<Block>()
        val caret = selection.start.coerceIn(0, text.length)
        var caretBlock = 0
        var caretOffset = 0
        var found = false
        var offset = 0
        for (n in segments.indices) {
            val seg = segments[n]
            val blk = if (n == 0) {
                original.copy(spans = SpanOps.merge(seg))
            } else {
                val t = if (original.type == BlockType.CHECK) BlockType.CHECK else BlockType.PARAGRAPH
                Block(type = t, align = original.align, spans = SpanOps.merge(seg))
            }
            built.add(blk)
            if (!found && caret <= offset + seg.size) {
                caretBlock = n
                caretOffset = caret - offset
                found = true
            }
            offset += seg.size + 1
        }

        val blocks = doc.blocks.toMutableList()
        blocks.removeAt(idx)
        blocks.addAll(idx, built)
        apply(blocks, record)

        val target = built.getOrNull(caretBlock) ?: built.last()
        activeId = target.id
        val max = target.text.length
        selStart = caretOffset.coerceIn(0, max)
        selEnd = selStart
    }

    private fun rangeOfSelection(b: Block): Pair<Int, Int> {
        val len = b.text.length
        val a = minOf(selStart, selEnd).coerceIn(0, len)
        val z = maxOf(selStart, selEnd).coerceIn(0, len)
        return if (a == z) 0 to len else a to z
    }

    fun applyStyle(f: (Span) -> Span) {
        val b = currentBlock() ?: return
        val (a, z) = rangeOfSelection(b)
        if (z <= a) return
        val spans = SpanOps.styleRange(b.spans, a, z, f)
        apply(doc.blocks.map { if (it.id == b.id) it.copy(spans = spans) else it }, true)
    }

    fun toggleBold() {
        val b = currentBlock() ?: return
        val (a, z) = rangeOfSelection(b)
        if (z <= a) return
        val chars = SpanOps.charList(b.spans)
        val allBold = chars.subList(a, z).all { it.bold }
        applyStyle { it.copy(bold = !allBold) }
    }

    fun toggleItalic() {
        val b = currentBlock() ?: return
        val (a, z) = rangeOfSelection(b)
        if (z <= a) return
        val chars = SpanOps.charList(b.spans)
        val allItalic = chars.subList(a, z).all { it.italic }
        applyStyle { it.copy(italic = !allItalic) }
    }

    fun toggleUnderline() {
        val b = currentBlock() ?: return
        val (a, z) = rangeOfSelection(b)
        if (z <= a) return
        val chars = SpanOps.charList(b.spans)
        val allUnder = chars.subList(a, z).all { it.underline }
        applyStyle { it.copy(underline = !allUnder) }
    }

    /** تظليل التحديد بلون معيّن (0 = شيل التظليل). */
    fun setHighlight(argb: Int) {
        val b = currentBlock() ?: return
        val (a, z) = rangeOfSelection(b)
        if (z <= a) return
        applyStyle { it.copy(highlight = argb) }
    }

    fun changeSize(delta: Float) {
        val b = currentBlock() ?: return
        val (a, z) = rangeOfSelection(b)
        if (z <= a) return
        applyStyle { s ->
            val base = if (s.sizeSp > 0f) s.sizeSp else baseFontSize
            s.copy(sizeSp = (base + delta).coerceIn(10f, 40f))
        }
    }

    fun setBlockType(type: BlockType) {
        val b = currentBlock() ?: return
        if (b.type == BlockType.IMAGE || b.type == BlockType.TABLE || b.type == BlockType.AUDIO) return
        val spans = if (type == BlockType.HEADING) {
            b.spans.map { it.copy(bold = true) }
        } else {
            b.spans
        }
        val newType = if (b.type == type) BlockType.PARAGRAPH else type
        apply(doc.blocks.map { if (it.id == b.id) it.copy(type = newType, spans = spans) else it }, true)
    }

    fun cycleAlign() {
        val b = currentBlock() ?: return
        val next = when (b.align) {
            BlockAlign.START -> BlockAlign.CENTER
            BlockAlign.CENTER -> BlockAlign.END
            BlockAlign.END -> BlockAlign.START
        }
        apply(doc.blocks.map { if (it.id == b.id) it.copy(align = next) else it }, true)
    }

    fun setAlign(align: BlockAlign) {
        val b = currentBlock() ?: return
        apply(doc.blocks.map { if (it.id == b.id) it.copy(align = align) else it }, true)
    }

    /** يدرج نص في موضع المؤشر. */
    fun insertText(text: String) {
        val b = currentBlock() ?: return
        val chars = SpanOps.charList(b.spans)
        val a = minOf(selStart, selEnd).coerceIn(0, chars.size)
        val z = maxOf(selStart, selEnd).coerceIn(0, chars.size)
        val template = if (a > 0) chars[a - 1] else if (chars.isNotEmpty()) chars[0] else Span("")
        val out = ArrayList<Span>(chars.size + text.length)
        out.addAll(chars.subList(0, a))
        for (ch in text) {
            out.add(
                Span(
                    text = ch.toString(),
                    bold = template.bold,
                    italic = template.italic,
                    underline = template.underline,
                    sizeSp = template.sizeSp,
                    highlight = template.highlight,
                    color = template.color
                )
            )
        }
        out.addAll(chars.subList(z, chars.size))
        val spans = SpanOps.merge(out)
        apply(doc.blocks.map { if (it.id == b.id) it.copy(spans = spans) else it }, true)
        val caret = a + text.length
        selStart = caret
        selEnd = caret
    }

    fun insertDate() {
        insertText(Tools.date(System.currentTimeMillis()) + " ")
    }

    fun addBlockAfter() {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(type = BlockType.PARAGRAPH)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
        activeId = b.id
        selStart = 0
        selEnd = 0
    }

    fun deleteActiveBlock() {
        if (doc.blocks.size <= 1) {
            val only = doc.blocks.firstOrNull() ?: return
            apply(listOf(only.copy(spans = listOf(Span("")), type = BlockType.PARAGRAPH)), true)
            return
        }
        val idx = indexOf(activeId)
        if (idx < 0) return
        val blocks = doc.blocks.toMutableList()
        blocks.removeAt(idx)
        apply(blocks, true)
        val next = blocks.getOrNull((idx - 1).coerceAtLeast(0)) ?: blocks.first()
        activeId = next.id
        selStart = next.text.length
        selEnd = selStart
    }

    fun removeBlock(id: String) {
        if (doc.blocks.size <= 1) {
            val only = doc.blocks.firstOrNull() ?: return
            apply(listOf(only.copy(spans = listOf(Span("")), type = BlockType.PARAGRAPH)), true)
            return
        }
        val blocks = doc.blocks.filterNot { it.id == id }
        if (blocks.isEmpty()) return
        apply(blocks, true)
        if (activeId == id) {
            activeId = blocks.first().id
            selStart = 0
            selEnd = 0
        }
    }

    fun insertAudioBlock(name: String, path: String) {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(type = BlockType.AUDIO, audioName = name, audioPath = path)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
    }

    fun insertImageBlock(name: String, path: String): Block {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(type = BlockType.IMAGE, imageName = name, imagePath = path)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
        return b
    }

    fun insertPdfBlock(name: String, path: String) {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(type = BlockType.PDF, pdfName = name, pdfPath = path)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
    }

    /** بند قائمة (☑) جديد بعد المقطع الحالي. */
    fun insertCheckBlock() {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(type = BlockType.CHECK)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
        activeId = b.id
        selStart = 0
        selEnd = 0
    }

    fun toggleCheck(id: String) {
        val b = doc.blocks.firstOrNull { it.id == id } ?: return
        apply(doc.blocks.map { if (it.id == id) it.copy(checked = !b.checked) else it }, true)
    }

    fun setPinned(value: Boolean) {
        doc = doc.copy(pinned = value)
    }

    /** مقطع رسم بالقلم — بيرجّع المقطع عشان نفتح الرسم عليه فورًا. */
    fun insertInkBlock(): Block {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(type = BlockType.INK)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
        return b
    }

    /** علامة موضع جوه التسجيل الجاي. */
    fun insertAnchorBlock(path: String, name: String, offsetMs: Long) {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block(
            type = BlockType.ANCHOR,
            audioPath = path,
            audioName = name,
            anchorOffsetMs = offsetMs
        )
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
    }

    /** نص طويل (من OCR أو تفريغ) بيتقسم فقرات وبيتدرج بعد المقطع المحدّد. */
    fun insertParagraphs(text: String, afterId: String? = null) {
        val anchorId = afterId ?: activeId
        val idx = indexOf(anchorId)
        var at = if (idx < 0) doc.blocks.size else idx + 1
        val blocks = doc.blocks.toMutableList()
        val lines = text.split('\n')
        for (line in lines) {
            blocks.add(at, Block(spans = listOf(Span(line))))
            at++
        }
        apply(blocks, true)
    }

    /** إدراج مقاطع مستوردة من ملف بعد المقطع المحدّد (بمعرّفات جديدة). */
    fun insertBlocks(incoming: List<Block>): List<Block> {
        if (incoming.isEmpty()) return emptyList()
        val idx = indexOf(activeId)
        var at = if (idx < 0) doc.blocks.size else idx + 1
        val blocks = doc.blocks.toMutableList()
        val added = ArrayList<Block>()
        for (b in incoming) {
            val nb = b.copy(id = java.util.UUID.randomUUID().toString())
            blocks.add(at, nb)
            added.add(nb)
            at++
        }
        apply(blocks, true)
        return added
    }

    /** ٥٫٣٨: استبدال مقاطع المستند كلها (من المحرر الموحّد) من غير تسجيل تراجع قديم. */
    fun replaceBlocks(blocks: List<Block>) {
        doc = doc.copy(blocks = blocks)
        if (blocks.none { it.id == activeId }) {
            activeId = blocks.firstOrNull { !V538Rich.isMedia(it) }?.id ?: blocks.firstOrNull()?.id
        }
    }

    fun setInkData(id: String, data: String) {
        apply(doc.blocks.map { if (it.id == id) it.copy(inkData = data) else it }, true)
    }

    /** نسخة الصورة المعدّلة (الأصل بيفضل زي ما هو). */
    fun setImageAnnotation(id: String, path: String, strokes: String) {
        apply(
            doc.blocks.map {
                if (it.id == id) it.copy(annotatedPath = path, annotation = strokes) else it
            },
            true
        )
    }

    fun addImageBlocks(items: List<Pair<String, String>>): List<Block> {
        if (items.isEmpty()) return emptyList()
        val blocks = doc.blocks.toMutableList()
        val idx = indexOf(activeId)
        var at = if (idx < 0) blocks.size else idx + 1
        val added = ArrayList<Block>()
        for ((name, path) in items) {
            val nb = Block(type = BlockType.IMAGE, imageName = name, imagePath = path)
            blocks.add(at, nb)
            added.add(nb)
            at++
        }
        apply(blocks, true)
        return added
    }

    /** ٥٫٥٦: يحفظ وصف الصورة الملزوق بيها (فوقها أو تحتها) — نص عادي يتعدّل من محرر الملاحظة. */
    fun setBlockCaption(id: String, caption: String) {
        apply(doc.blocks.map { if (it.id == id) it.copy(caption = caption) else it }, false)
    }

    /** ٥٫٢٣: يحفظ «نص الصورة» لمقطع صورة معيّن (من القراءة التلقائية أو التعديل). */
    fun setBlockOcr(id: String, text: String) {
        val clean = text.trim()
        apply(doc.blocks.map { if (it.id == id) it.copy(ocrText = clean) else it }, false)
    }

    /** ٥٫٢٤: يحفظ نص تفريغ مقطع صوتي معيّن. */
    fun setBlockTranscript(id: String, text: String) {
        val clean = text.trim()
        apply(doc.blocks.map { if (it.id == id) it.copy(transcript = clean) else it }, false)
    }

    fun setLocked(value: Boolean) {
        doc = doc.copy(locked = value)
    }

    fun setTaskAt(at: Long) {
        doc = doc.copy(taskAt = at)
    }

    fun setFolder(name: String) {
        doc = doc.copy(folder = name.trim())
    }

    /** بعد استرجاع نسخة قديمة. */
    fun loadRestored(fresh: Doc) {
        doc = fresh
        activeId = fresh.blocks.firstOrNull()?.id
        selStart = 0
        selEnd = 0
        canUndo = false
        canRedo = false
    }

    /** يضيف جدول بعد المقطع الحالي ويرجّعه عشان المستخدم يعدّل خلاياه فورًا. */
    fun insertTable(rows: List<List<String>>): Block {
        val idx = indexOf(activeId)
        val at = if (idx < 0) doc.blocks.size else idx + 1
        val b = Block.table(rows)
        val blocks = doc.blocks.toMutableList()
        blocks.add(at, b)
        apply(blocks, true)
        return b
    }

    fun updateTable(id: String, rows: List<List<String>>) {
        apply(doc.blocks.map { if (it.id == id) it.copy(rows = rows) else it }, true)
    }

    fun setNoteColor(argb: Int) {
        doc = doc.copy(color = argb)
    }

    /** ٥٫١٩: وسوم الملاحظة من شاشة «تصنيف». */
    fun setTags(list: List<String>) {
        doc = doc.copy(tags = list.map { it.trim() }.filter { it.isNotEmpty() }.distinct())
    }

    fun setReminderAt(at: Long) {
        doc = doc.copy(reminderAt = at)
    }

    fun setTitle(title: String) {
        doc = doc.copy(title = title)
    }

    fun setNoteDate(key: String) {
        doc = doc.copy(noteDate = key)
    }

    fun undo() {
        val prev = undoStack.removeAtOrNull() ?: return
        redoStack.add(doc.blocks)
        doc = doc.copy(blocks = prev)
        canUndo = undoStack.isNotEmpty()
        canRedo = true
        fixActive()
    }

    fun redo() {
        val next = redoStack.removeAtOrNull() ?: return
        undoStack.add(doc.blocks)
        doc = doc.copy(blocks = next)
        canRedo = redoStack.isNotEmpty()
        canUndo = true
        fixActive()
    }

    private fun fixActive() {
        if (doc.blocks.none { it.id == activeId }) {
            val first = doc.blocks.firstOrNull()
            activeId = first?.id
            selStart = first?.text?.length ?: 0
            selEnd = selStart
        }
    }

    private fun ArrayList<List<Block>>.removeAtOrNull(): List<Block>? {
        if (isEmpty()) return null
        return removeAt(size - 1)
    }

    fun save(): Doc {
        val saved = Documents.save(appContext, doc)
        doc = saved
        lastSavedAt = System.currentTimeMillis()
        return saved
    }

    companion object {
        const val HIGHLIGHT = 0x66FFE082
    }
}
