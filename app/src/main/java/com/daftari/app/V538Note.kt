package com.daftari.app

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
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

/** ٥٫٣٨: إعدادات شاشة الملاحظة الجديدة (حجم الخط، تباعد الأسطر، الخلفية، الورقة المسطرة، المحاذاة). */
object V538Prefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun fontScale(c: Context): Float = sp(c).getFloat("note_font_scale", 1f).coerceIn(0.7f, 1.6f)
    fun setFontScale(c: Context, v: Float) { sp(c).edit().putFloat("note_font_scale", v).apply() }

    fun lineFactor(c: Context): Float = sp(c).getFloat("note_line", 1.5f).coerceIn(1.4f, 2.2f)
    fun setLineFactor(c: Context, v: Float) { sp(c).edit().putFloat("note_line", v.coerceIn(1.4f, 2.2f)).apply() }

    fun bgId(c: Context): String = sp(c).getString("note_bg", "default") ?: "default"
    fun setBgId(c: Context, v: String) { sp(c).edit().putString("note_bg", v).apply() }

    fun ruled(c: Context): Boolean = sp(c).getBoolean("note_ruled", false)
    fun setRuled(c: Context, v: Boolean) { sp(c).edit().putBoolean("note_ruled", v).apply() }

    fun alignId(c: Context): String = sp(c).getString("note_align", "start") ?: "start"
    fun setAlignId(c: Context, v: String) { sp(c).edit().putString("note_align", v).apply() }

    fun mode(c: Context, docId: String): String =
        sp(c).getString("v538_mode_" + docId, "read") ?: "read"
    fun setMode(c: Context, docId: String, v: String) { sp(c).edit().putString("v538_mode_" + docId, v).apply() }

    // ٥٫٤٠: فقاعة أدوات الملاحظة العائمة (تشغيل/إيقاف + آخر مكان اتسحبت له)
    fun bubbleOn(c: Context): Boolean = sp(c).getBoolean("note_bubble", true)
    fun setBubbleOn(c: Context, v: Boolean) { sp(c).edit().putBoolean("note_bubble", v).apply() }

    fun bubbleX(c: Context): Float = sp(c).getFloat("note_bubble_x", -1f)
    fun bubbleY(c: Context): Float = sp(c).getFloat("note_bubble_y", -1f)
    fun setBubblePos(c: Context, x: Float, y: Float) {
        sp(c).edit().putFloat("note_bubble_x", x).putFloat("note_bubble_y", y).apply()
    }
}

/** لون خلفية الملاحظة. null = يتبع ثيم التطبيق. */
data class V538Paper(val id: String, val label: String, val bg: Color?, val fg: Color?, val muted: Color?)

val v538Papers: List<V538Paper> = listOf(
    V538Paper("default", "افتراضي", null, null, null),
    V538Paper("white", "أبيض", Color(0xFFFFFFFF), Color(0xFF1B1B1B), Color(0xFF6F6F6F)),
    V538Paper("cream", "كريمي", Color(0xFFFBF3E4), Color(0xFF3A3221), Color(0xFF7A6B4D)),
    V538Paper("blue", "أزرق فاتح", Color(0xFFEAF3FF), Color(0xFF16233A), Color(0xFF5C6B84)),
    V538Paper("green", "أخضر فاتح", Color(0xFFEAF6EC), Color(0xFF17301F), Color(0xFF5A7362)),
    V538Paper("gray", "رمادي", Color(0xFFE7E9EC), Color(0xFF22262A), Color(0xFF5F666B))
)

/** تنسيق حرف واحد في نص الملاحظة الموحّد. */
data class V538Char(
    val b: Boolean = false,
    val i: Boolean = false,
    val u: Boolean = false,
    val c: Int = 0,
    val h: Int = 0,
    val sz: Float = 0f,
    val hd: Boolean = false
)

/** نص الملاحظة كله كنص واحد + تنسيق لكل حرف. */
data class V538Rich(val text: String, val chars: List<V538Char>) {

    fun styleRange(a: Int, z: Int, f: (V538Char) -> V538Char): V538Rich {
        if (z <= a) return this
        val out = chars.toMutableList()
        for (k in a.coerceAtLeast(0) until z.coerceAtMost(out.size)) {
            out[k] = f(out[k])
        }
        return V538Rich(text, out)
    }

    fun styleAt(pos: Int): V538Char =
        chars.getOrNull(pos - 1) ?: chars.getOrNull(pos) ?: V538Char()

    /** يبني مقاطع المستند من النص الموحد + المقاطع الوسائط (صور، سكتش، جدول، صوت...). */
    fun toBlocks(align: BlockAlign, prevText: List<Block>): List<Block> {
        if (text.isEmpty()) {
            val first = prevText.firstOrNull()?.copy(type = BlockType.PARAGRAPH, spans = listOf(Span("")), align = align)
                ?: Block(align = align)
            return listOf(first)
        }
        val lines = ArrayList<Pair<Int, Int>>()
        var st = 0
        for (idx in text.indices) {
            if (text[idx] == '\n') {
                lines.add(st to idx)
                st = idx + 1
            }
        }
        lines.add(st to text.length)
        val out = ArrayList<Block>()
        var number = 0
        lines.forEachIndexed { li, (s, e) ->
            var a = s
            var type = BlockType.PARAGRAPH
            var checked = false
            val line = text.substring(s, e)
            if (line.startsWith("• ")) {
                type = BlockType.BULLET
                a = s + 2
            } else if (line.startsWith("☐ ") || line.startsWith("☑ ")) {
                type = BlockType.CHECK
                checked = line.startsWith("☑")
                a = s + 2
            } else {
                val m = Regex("^(\\d+)\\. ").find(line)
                if (m != null) {
                    type = BlockType.NUMBERED
                    a = s + m.value.length
                }
            }
            if (type == BlockType.NUMBERED) number++ else number = 0
            var heading = false
            if (type == BlockType.PARAGRAPH) {
                for (k in s until e) {
                    if (!text[k].isWhitespace()) {
                        heading = chars.getOrNull(k)?.hd == true
                        break
                    }
                }
            }
            if (heading) type = BlockType.HEADING
            val spans = ArrayList<Span>()
            var cur: Span? = null
            val sb = StringBuilder()
            fun flush() {
                val sp = cur ?: Span("")
                spans.add(sp.copy(text = sb.toString()))
                sb.setLength(0)
            }
            var k = a
            while (k < e) {
                val ch = chars.getOrNull(k) ?: V538Char()
                val sp = Span(
                    text = text[k].toString(),
                    bold = ch.b || heading,
                    italic = ch.i,
                    underline = ch.u,
                    sizeSp = ch.sz,
                    highlight = ch.h,
                    color = ch.c
                )
                val same = cur != null &&
                    cur.bold == sp.bold && cur.italic == sp.italic && cur.underline == sp.underline &&
                    cur.sizeSp == sp.sizeSp && cur.highlight == sp.highlight && cur.color == sp.color
                if (cur == null) {
                    cur = sp.copy(text = "")
                    sb.append(sp.text)
                } else if (same) {
                    sb.append(sp.text)
                } else {
                    flush()
                    cur = sp.copy(text = "")
                    sb.append(sp.text)
                }
                k++
            }
            if (sb.isNotEmpty()) flush()
            if (spans.isEmpty()) spans.add(Span(""))
            val id = prevText.getOrNull(li)?.id ?: java.util.UUID.randomUUID().toString()
            out.add(Block(id = id, type = type, align = align, spans = spans, checked = checked))
        }
        return out
    }

    companion object {
        fun isMedia(b: Block): Boolean =
            b.type == BlockType.IMAGE || b.type == BlockType.TABLE || b.type == BlockType.AUDIO ||
                b.type == BlockType.PDF || b.type == BlockType.INK || b.type == BlockType.ANCHOR

        fun fromBlocks(blocks: List<Block>): V538Rich {
            val sb = StringBuilder()
            val out = ArrayList<V538Char>()
            var firstLine = true
            var number = 0
            for (b in blocks) {
                if (isMedia(b)) continue
                if (!firstLine) {
                    sb.append('\n')
                    out.add(V538Char())
                }
                firstLine = false
                if (b.type == BlockType.NUMBERED) number++ else number = 0
                val prefix = when (b.type) {
                    BlockType.BULLET -> "• "
                    BlockType.NUMBERED -> number.toString() + ". "
                    BlockType.CHECK -> if (b.checked) "☑ " else "☐ "
                    else -> ""
                }
                for (ch in prefix) {
                    sb.append(ch)
                    out.add(V538Char())
                }
                val heading = b.type == BlockType.HEADING
                for (s in b.spans) {
                    for (ch in s.text) {
                        sb.append(ch)
                        out.add(
                            V538Char(
                                b = s.bold || heading,
                                i = s.italic,
                                u = s.underline,
                                c = s.color,
                                h = s.highlight,
                                sz = s.sizeSp,
                                hd = heading
                            )
                        )
                    }
                }
            }
            return V538Rich(sb.toString(), out)
        }

        /** تعديل نص مع الحفاظ على التنسيق (فرق البادئة/اللاحقة). */
        fun applyEdit(old: V538Rich, newText: String, pending: V538Char?): V538Rich {
            if (newText == old.text) return old
            val o = old.text
            val n = newText
            val max = minOf(o.length, n.length)
            var p = 0
            while (p < max && o[p] == n[p]) p++
            var s = 0
            while (s < max - p && o[o.length - 1 - s] == n[n.length - 1 - s]) s++
            val removedEnd = o.length - s
            if (p > removedEnd) {
                return V538Rich(n, List(n.length) { V538Char() })
            }
            val inserted = n.substring(p, n.length - s)
            val res = ArrayList<V538Char>(n.length)
            res.addAll(old.chars.subList(0, p))
            val cur = old.chars.getOrNull(p - 1) ?: old.chars.getOrNull(p) ?: V538Char()
            var curStyle = pending ?: cur
            for (ch in inserted) {
                if (ch == '\n') {
                    res.add(V538Char(b = curStyle.b, i = curStyle.i, u = curStyle.u, c = curStyle.c, h = curStyle.h, sz = curStyle.sz, hd = false))
                    curStyle = curStyle.copy(hd = false)
                } else {
                    res.add(curStyle)
                }
            }
            res.addAll(old.chars.subList(removedEnd.coerceAtLeast(0), old.chars.size))
            while (res.size < n.length) res.add(V538Char())
            while (res.size > n.length) res.removeAt(res.size - 1)
            return V538Rich(n, res)
        }
    }
}

/**
 * ٥٫٥٠: تحويل النص المنسق لعرضه جوه الحقل (ألوان/عريض/حجم/هايلايت + نتائج البحث).
 * مهم: بيرجع نفس النص اللي جاله بالظبط (نفس الطول حرف بحرف) — التنسيق بيتبني من rich بس
 * لو النص مطابق ليه حرف بحرف؛ غير كده النص يتعرض عادي. كده OffsetMapping.Identity
 * ما يطلعش خطأ «mapping out of range» وقت الـ IME/composing أو فتح الكيبورد.
 */
class V538Visual(
    private val rich: V538Rich,
    private val baseSp: Float,
    private val matches: List<IntRange>
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val ann = buildAnnotatedString {
            append(src)
            val chars = rich.chars
            val same = src == rich.text && chars.size == src.length
            if (same && src.isNotEmpty()) {
                val n = chars.size
                var i = 0
                while (i < n) {
                    val st = chars[i]
                    var j = i + 1
                    while (j < n && chars[j] == st) j++
                    val size: TextUnit = when {
                        st.sz > 0f -> st.sz.sp
                        st.hd -> (baseSp * 1.3f).sp
                        else -> TextUnit.Unspecified
                    }
                    val style = SpanStyle(
                        color = if (st.c != 0) Color(st.c) else Color.Unspecified,
                        fontSize = size,
                        fontWeight = if (st.b || st.hd) FontWeight.Bold else null,
                        fontStyle = if (st.i) FontStyle.Italic else null,
                        textDecoration = if (st.u) TextDecoration.Underline else null,
                        background = if (st.h != 0) Color(st.h) else Color.Unspecified
                    )
                    addStyle(style, i, j)
                    i = j
                }
            }
            val len = src.length
            for (m in matches) {
                val a = m.first.coerceIn(0, len)
                val z = (m.last + 1).coerceIn(0, len)
                if (z > a) addStyle(SpanStyle(background = Color(0x66FFE082)), a, z)
            }
        }
        return TransformedText(ann, OffsetMapping.Identity)
    }
}

/** مراقب ضغطة مزدوجة بدون ما يستهلك اللمس (عشان التحديد يفضل شغال). */
fun Modifier.v538DoubleTap(onDouble: () -> Unit): Modifier = this.pointerInput(Unit) {
    var lastTap = 0L
    var lastX = 0f
    var lastY = 0f
    awaitPointerEventScope {
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            for (ch in ev.changes) {
                if (ch.changedToDown()) {
                    val now = ch.uptimeMillis
                    if (now - lastTap in 1..330 && abs(ch.position.x - lastX) < 140f && abs(ch.position.y - lastY) < 140f) {
                        lastTap = 0L
                        onDouble()
                    } else {
                        lastTap = now
                        lastX = ch.position.x
                        lastY = ch.position.y
                    }
                }
            }
        }
    }
}

/** خطوط ورقة مسطرة ورا النص بالمسافات نفسها. */
fun Modifier.drawBehindRules(linePx: Float, color: Color): Modifier = this.drawBehind {
    if (linePx <= 0f) return@drawBehind
    var y = linePx
    while (y < size.height) {
        drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += linePx
    }
}

/** ٥٫٣٨: شاشة الملاحظة الجديدة — محرر نص حقيقي واحد لكل الملاحظة. */
@Composable
fun NoteEditor(docId: String, settings: Settings, onClose: () -> Unit) {
    V538NoteHost(docId, settings, onClose, null, initialQuery = null)
}

/** ٥٫٣٨: وضع القارئ بقى نفس شاشة الملاحظة الجديدة (وضع القراءة افتراضيًا). */
@Composable
fun ReaderScreen(doc: Doc, onClose: () -> Unit, initialQuery: String? = null) {
    V538NoteHost(doc.id, LocalSettings.current, onClose, doc, initialQuery)
}

@Composable
fun V538NoteHost(
    docId: String,
    settings: Settings,
    onClose: () -> Unit,
    preloaded: Doc?,
    initialQuery: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var loaded by remember(docId) { mutableStateOf<Doc?>(preloaded) }
    LaunchedEffect(docId) {
        if (loaded == null) loaded = withContext(Dispatchers.IO) { Documents.load(context, docId) }
        runCatching { DocTouch.opened(context, docId) }
    }
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("بيحمّل الملاحظة…") }
        return
    }
    val state = remember(docId) { EditorState(context, loaded!!, settings.editorFontSize) }

    var fontScale by remember { mutableStateOf(V538Prefs.fontScale(context)) }
    var lineFactor by remember { mutableStateOf(V538Prefs.lineFactor(context)) }
    var paperId by remember { mutableStateOf(V538Prefs.bgId(context)) }
    var ruled by remember { mutableStateOf(V538Prefs.ruled(context)) }
    var alignId by remember { mutableStateOf(V538Prefs.alignId(context)) }
    var readMode by remember(docId) { mutableStateOf(V538Prefs.mode(context, docId) == "read") }
    var paperPickerOpen by remember { mutableStateOf(false) }

    var rich by remember(docId) { mutableStateOf(V538Rich.fromBlocks(loaded!!.blocks)) }
    var tf by remember(docId) { mutableStateOf(TextFieldValue(rich.text, TextRange(0))) }
    var pending by remember { mutableStateOf<V538Char?>(null) }
    val undoStack = remember(docId) { ArrayList<V538Rich>() }
    val redoStack = remember(docId) { ArrayList<V538Rich>() }
    var undoTick by remember { mutableIntStateOf(0) }
    var lastUndoAt by remember { mutableStateOf(0L) }

    var menuOpen by remember { mutableStateOf(false) }
    var showTools by remember { mutableStateOf(false) }
    var showHighlights by remember { mutableStateOf(false) }
    var showTextColors by remember { mutableStateOf(false) }
    var showClassify by remember { mutableStateOf(false) }
    var showReminder by remember { mutableStateOf(false) }
    var showRecordings by remember { mutableStateOf(false) }
    var showRecordClip by remember { mutableStateOf(false) }
    var showTableCreate by remember { mutableStateOf(false) }
    var showFolders by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showHome by remember { mutableStateOf(false) }
    var showExports by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var showDatePick by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(!initialQuery.isNullOrBlank()) }
    var query by remember { mutableStateOf(initialQuery ?: "") }
    var hitIndex by remember { mutableIntStateOf(0) }
    var trText by remember { mutableStateOf<String?>(null) }
    var readAloudText by remember { mutableStateOf<String?>(null) }
    var annotating by remember { mutableStateOf<Block?>(null) }
    var editingInk by remember { mutableStateOf<Block?>(null) }
    var editingTable by remember { mutableStateOf<Block?>(null) }
    var anchorMode by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf("") }
    var ocrBlock by remember { mutableStateOf<Block?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var reminderTick by remember { mutableIntStateOf(0) }
    var savedOnce by remember(docId) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()

    val baseSp = (settings.editorFontSize * fontScale).coerceIn(11f, 40f)
    val paper = v538Papers.firstOrNull { it.id == paperId } ?: v538Papers[0]
    val themeFg = MaterialTheme.colorScheme.onSurface
    val themeBg = MaterialTheme.colorScheme.background
    val fg = paper.fg ?: themeFg
    val bg = paper.bg ?: themeBg
    val muted = paper.muted ?: MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val align = when (alignId) {
        "center" -> TextAlign.Center
        "end" -> TextAlign.End
        else -> TextAlign.Start
    }
    val blockAlign = when (alignId) {
        "center" -> BlockAlign.CENTER
        "end" -> BlockAlign.END
        else -> BlockAlign.START
    }

    val matches = remember(rich.text, query) {
        val res = ArrayList<IntRange>()
        val q = query.trim()
        if (q.isNotEmpty()) {
            var from = 0
            while (true) {
                val at = rich.text.indexOf(q, from, ignoreCase = true)
                if (at < 0) break
                res.add(at..(at + q.length - 1))
                from = at + q.length.coerceAtLeast(1)
                if (res.size > 200) break
            }
        }
        res
    }

    fun newTf(text: String, sel: TextRange): TextFieldValue {
        val a = sel.min.coerceIn(0, text.length)
        val z = sel.max.coerceIn(0, text.length)
        return TextFieldValue(text, TextRange(a, z))
    }

    fun setMode(read: Boolean) {
        readMode = read
        V538Prefs.setMode(context, docId, if (read) "read" else "edit")
        if (!read) runCatching { focus.requestFocus() } else pending = null
    }

    fun textBlocksPrev(): List<Block> = state.doc.blocks.filter { !V538Rich.isMedia(it) }
    fun mediaNow(): List<Block> = state.doc.blocks.filter { V538Rich.isMedia(it) }

    fun sync() {
        val textBlocks = rich.toBlocks(blockAlign, textBlocksPrev())
        state.replaceBlocks(textBlocks + mediaNow())
    }

    fun pushUndo() {
        val now = System.currentTimeMillis()
        if (now - lastUndoAt < 700L && undoStack.isNotEmpty()) return
        lastUndoAt = now
        undoStack.add(rich)
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
        undoTick++
    }

    fun applyRich(newRich: V538Rich) {
        rich = newRich
        tf = newTf(newRich.text, tf.selection)
        sync()
        undoTick++
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        lastUndoAt = 0L
        val prev = undoStack.removeAt(undoStack.size - 1)
        redoStack.add(rich)
        rich = prev
        tf = newTf(prev.text, tf.selection)
        sync()
        undoTick++
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        lastUndoAt = 0L
        val next = redoStack.removeAt(redoStack.size - 1)
        undoStack.add(rich)
        rich = next
        tf = newTf(next.text, tf.selection)
        sync()
        undoTick++
    }

    fun insertAtCursor(text: String, style: V538Char? = null) {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val z = tf.selection.max.coerceIn(0, rich.text.length)
        val newText = rich.text.substring(0, a) + text + rich.text.substring(z)
        pushUndo()
        val nr = V538Rich.applyEdit(rich, newText, style)
        val caret = a + text.length
        rich = nr
        tf = newTf(nr.text, TextRange(caret))
        sync()
        undoTick++
    }

    fun appendTextPlain(text: String) {
        val cur = rich.text
        val add = if (cur.isEmpty() || cur.endsWith("\n")) text else "\n" + text
        val newText = cur + add
        pushUndo()
        rich = V538Rich.applyEdit(rich, newText, null)
        tf = newTf(rich.text, tf.selection)
        sync()
        undoTick++
    }

    fun addIncoming(blocks: List<Block>) {
        val textPart = blocks.filter { !V538Rich.isMedia(it) }
        val mediaPart = blocks.filter { V538Rich.isMedia(it) }
        if (textPart.isNotEmpty()) {
            val r = V538Rich.fromBlocks(textPart)
            if (r.text.isNotBlank()) appendTextPlain(r.text)
        }
        if (mediaPart.isNotEmpty()) {
            val added = state.insertBlocks(mediaPart)
            state.save()
            for (b in added) {
                if (b.type == BlockType.IMAGE) {
                    val path = if (b.annotatedPath.isNotBlank()) b.annotatedPath else b.imagePath
                    AutoOcr.start(context, state.doc.id, b.id, path) { text ->
                        state.setBlockOcr(b.id, text)
                        runCatching { state.save() }
                    }
                }
            }
        }
    }

    fun selTextNow(): String {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val z = tf.selection.max.coerceIn(0, rich.text.length)
        return if (z > a) rich.text.substring(a, z) else ""
    }

    fun toggleFmt(get: (V538Char) -> Boolean, set: (V538Char, Boolean) -> V538Char) {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val z = tf.selection.max.coerceIn(0, rich.text.length)
        if (z > a) {
            var all = true
            for (k in a until z) if (!get(rich.chars.getOrNull(k) ?: V538Char())) { all = false; break }
            pushUndo()
            rich = rich.styleRange(a, z) { set(it, !all) }
            tf = newTf(rich.text, TextRange(a, z))
            sync()
            undoTick++
        } else {
            val cur = pending ?: rich.styleAt(tf.selection.start)
            pending = set(cur, !get(cur))
        }
    }

    fun applyColorToSel(isHighlight: Boolean, argb: Int) {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val z = tf.selection.max.coerceIn(0, rich.text.length)
        if (z > a) {
            pushUndo()
            rich = rich.styleRange(a, z) { if (isHighlight) it.copy(h = argb) else it.copy(c = argb) }
            tf = newTf(rich.text, TextRange(a, z))
            sync()
            undoTick++
        } else {
            val cur = pending ?: rich.styleAt(tf.selection.start)
            pending = if (isHighlight) cur.copy(h = argb) else cur.copy(c = argb)
        }
    }

    fun changeSizeSel(delta: Float) {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val z = tf.selection.max.coerceIn(0, rich.text.length)
        if (z > a) {
            pushUndo()
            rich = rich.styleRange(a, z) { c ->
                val curSize = if (c.sz > 0f) c.sz else baseSp
                c.copy(sz = (curSize + delta).coerceIn(10f, 48f))
            }
            tf = newTf(rich.text, TextRange(a, z))
            sync()
            undoTick++
        } else {
            val cur = pending ?: rich.styleAt(tf.selection.start)
            val curSize = if (cur.sz > 0f) cur.sz else baseSp
            pending = cur.copy(sz = (curSize + delta).coerceIn(10f, 48f))
        }
    }

    fun toggleLinePrefix(prefix: String) {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val text = rich.text
        val lineStart = if (a == 0) 0 else text.lastIndexOf('\n', a - 1) + 1
        if (text.startsWith(prefix, lineStart)) {
            val newText = text.removeRange(lineStart, lineStart + prefix.length)
            val chars = rich.chars.toMutableList()
            repeat(prefix.length.coerceAtMost((chars.size - lineStart).coerceAtLeast(0))) { chars.removeAt(lineStart) }
            pushUndo()
            rich = V538Rich(newText, chars)
            tf = newTf(newText, TextRange((a - prefix.length).coerceAtLeast(0)))
        } else {
            val newText = text.substring(0, lineStart) + prefix + text.substring(lineStart)
            val chars = rich.chars.toMutableList()
            for (k in prefix.indices) chars.add((lineStart + k).coerceIn(0, chars.size), V538Char())
            pushUndo()
            rich = V538Rich(newText, chars)
            tf = newTf(newText, TextRange((a + prefix.length).coerceIn(0, newText.length)))
        }
        sync()
        undoTick++
    }

    fun toggleHeading() {
        val a = tf.selection.min.coerceIn(0, rich.text.length)
        val text = rich.text
        val lineStart = if (a == 0) 0 else text.lastIndexOf('\n', a - 1) + 1
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        if (lineEnd <= lineStart) return
        var all = true
        for (k in lineStart until lineEnd) if (rich.chars.getOrNull(k)?.hd != true) { all = false; break }
        pushUndo()
        rich = rich.styleRange(lineStart, lineEnd) { it.copy(hd = !all, b = if (!all) true else it.b) }
        tf = newTf(rich.text, TextRange(a))
        sync()
        undoTick++
    }

    fun startAutoOcr(block: Block) {
        val path = if (block.annotatedPath.isNotBlank()) block.annotatedPath else block.imagePath
        runCatching { state.save() }
        AutoOcr.start(context, state.doc.id, block.id, path) { text ->
            state.setBlockOcr(block.id, text)
            runCatching { state.save() }
        }
    }

    fun runOcr(target: Block) {
        val path = if (target.annotatedPath.isNotBlank()) target.annotatedPath else target.imagePath
        if (path.isBlank()) return
        ocrBusy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                Ocr.recognize(context, path, Ocr.langsOf(settings.ocrLang), settings.ocrQuality)
            }
            ocrBusy = false
            if (!res.ok) ToastCompat.show(context, res.message.ifBlank { "القراءة فشلت" }, true)
            else {
                ocrText = res.text
                ocrBlock = target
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
                            set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, day)
                            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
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
                    cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false
                ).show()
            },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    val dictation = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = words?.firstOrNull()
            if (!text.isNullOrBlank()) insertAtCursor(text.trim() + " ")
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val file = withContext(Dispatchers.IO) { Images.import(context, uri) }
                if (file == null) ToastCompat.show(context, "مش قادر أضيف الصورة")
                else {
                    val blk = state.insertImageBlock(file.name, file.absolutePath)
                    ToastCompat.show(context, "اتضافت الصورة في الملاحظة")
                    startAutoOcr(blk)
                }
            }
        }
    }
    val cameraFileState = cameraFile
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val shot = cameraFileState
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            val blk = state.insertImageBlock(shot.name, shot.absolutePath)
            ToastCompat.show(context, "اتضافت صورة الكاميرا في الملاحظة")
            startAutoOcr(blk)
        }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    val name = PdfFiles.displayName(context, uri)
                    val file = PdfFiles.import(context, uri)
                    if (file == null) null else name to file
                }
                if (result == null) ToastCompat.show(context, "مش قادر أضيف الملف")
                else {
                    state.insertPdfBlock(result.first, result.second.absolutePath)
                    ToastCompat.show(context, "اتضاف ملف PDF في الملاحظة")
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val name = withContext(Dispatchers.IO) { ImportDoc.displayName(context, uri) }
                val mime = try { context.contentResolver.getType(uri) ?: "" } catch (e: Exception) { "" }
                val res = withContext(Dispatchers.IO) { ImportDoc.fromUri(context, uri, name, mime) }
                busy = false
                if (!res.ok || res.doc == null) {
                    ToastCompat.show(context, res.message.ifBlank { "الاستيراد فشل" }, true)
                } else {
                    addIncoming(res.doc!!.blocks)
                    ToastCompat.show(context, "اتضاف محتوى الملف للملاحظة")
                }
            }
        }
    }

    fun startDictation() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "اتكلم وأنا هكتب")
        }
        try { dictation.launch(intent) } catch (e: Exception) { ToastCompat.show(context, "محرك التعرف على الصوت مش متاح") }
    }

    fun startCamera() {
        try {
            val file = CameraShots.newFile(context)
            cameraFile = file
            cameraLauncher.launch(CameraShots.uri(context, file))
        } catch (e: Exception) { ToastCompat.show(context, "مش قادر أفتح الكاميرا") }
    }

    fun exportDocx(open: Boolean) {
        scope.launch {
            busy = true
            val f = withContext(Dispatchers.IO) { runCatching { Exporter.docx(context, state.doc) }.getOrNull() }
            busy = false
            if (f == null) ToastCompat.show(context, "التصدير فشل")
            else if (open) Exporter.openInWord(context, f)
            else Exporter.shareFile(context, f, Exporter.DOCX_MIME, "مشاركة Word")
        }
    }

    fun exportPdf() {
        scope.launch {
            busy = true
            val f = withContext(Dispatchers.IO) { runCatching { Exporter.pdf(context, state.doc) }.getOrNull() }
            busy = false
            if (f == null) ToastCompat.show(context, "التصدير فشل")
            else Exporter.shareFile(context, f, Exporter.PDF_MIME, "مشاركة PDF")
        }
    }

    fun shareAsImage() {
        scope.launch {
            busy = true
            val f = withContext(Dispatchers.IO) { NoteImageShare.render(context, state.doc) }
            busy = false
            if (f == null) ToastCompat.show(context, "مش قادر أجهز الصورة")
            else Exporter.shareFile(context, f, "image/png", "مشاركة الملاحظة كصورة")
        }
    }

    fun toggleLock() {
        if (!NoteLock.canLock(context)) {
            ToastCompat.show(context, "لازم تضبط قفل شاشة أو بصمة على الموبايل الأول", true)
            return
        }
        val before = state.doc.locked
        state.setLocked(!before)
        state.save()
        ToastCompat.show(context, if (before) "القفل اتلغى" else "الملاحظة اتقفلت 🔒")
    }

    fun deleteNote() {
        state.save()
        Documents.trash(context, docId)
        ToastCompat.show(context, "الملاحظة اتنقلت للسلة 🗑")
        onClose()
    }

    LaunchedEffect(state.doc.blocks, state.doc.title, settings.autosave) {
        if (settings.autosave) {
            delay(900)
            state.save()
            savedOnce = true
        }
    }
    DisposableEffect(state) {
        onDispose { runCatching { Documents.save(context, state.doc) } }
    }

    DisposableEffect(docId) {
        V533Sel.clearHost()
        V533Sel.standardMenu = true
        V533Sel.selectionText = { selTextNow() }
        V533Sel.copyAll = { V533.copyAll(context, rich.text) }
        V533Sel.onBold = { toggleFmt({ it.b }, { c, v -> c.copy(b = v) }) }
        V533Sel.onItalic = { toggleFmt({ it.i }, { c, v -> c.copy(i = v) }) }
        V533Sel.onUnderline = { toggleFmt({ it.u }, { c, v -> c.copy(u = v) }) }
        V533Sel.onColor = { showTextColors = true }
        V533Sel.onHighlight = { showHighlights = true }
        V533Sel.selectAllHost = { tf = newTf(rich.text, TextRange(0, rich.text.length)) }
        onDispose {
            V533Sel.clearHost()
            V533Sel.standardMenu = false
        }
    }

    BackHandler {
        if (!readMode) setMode(true)
        else {
            state.save()
            onClose()
        }
    }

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
                    appendTextPlain(text)
                    ToastCompat.show(context, "اتضاف نص الصفحات في الملاحظة")
                }
            }
        )
        return
    }

    val reminder = remember(reminderTick, docId) { NoteReminders.forNote(context, docId) }
    // ٥٫٣٩: تباعد الأسطر يزيد مع حجم الخط فعليًا — لو في كلام مكبّر بـ A+ أو عنوان، السطر بياخد مساحته
    val maxCharSp = remember(rich, baseSp) {
        var mx = baseSp
        for (c in rich.chars) {
            val v = when {
                c.sz > 0f -> c.sz
                c.hd -> baseSp * 1.3f
                else -> baseSp
            }
            if (v > mx) mx = v
        }
        mx
    }
    val lineSp = (maxCharSp * lineFactor.coerceAtLeast(1.4f)).sp

    Surface(Modifier.fillMaxSize(), color = bg) {
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {

            Row(
                Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        state.save()
                        onClose()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) { Text("‹", color = fg, fontSize = 22.sp) }
                BasicTextField(
                    value = state.doc.title,
                    onValueChange = { state.setTitle(it) },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        textDirection = TextDir.textDirOf(state.doc.title)
                    ),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                    decorationBox = { inner ->
                        Box {
                            if (state.doc.title.isBlank()) Text("اسم الملاحظة", color = muted.copy(alpha = 0.6f), fontSize = 16.sp)
                            inner()
                        }
                    }
                )
                if (!readMode) {
                    val canUndo = remember(undoTick) { undoStack.isNotEmpty() }
                    val canRedo = remember(undoTick) { redoStack.isNotEmpty() }
                    TextButton(
                        onClick = { undo() },
                        enabled = canUndo,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) { Text("↶", color = if (canUndo) fg else muted.copy(alpha = 0.3f), fontSize = 20.sp) }
                    TextButton(
                        onClick = { redo() },
                        enabled = canRedo,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) { Text("↷", color = if (canRedo) fg else muted.copy(alpha = 0.3f), fontSize = 20.sp) }
                    TextButton(
                        onClick = {
                            state.save()
                            setMode(true)
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp)
                    ) { Text("✓ تم", color = accent, fontSize = 13.sp) }
                } else {
                    TextButton(
                        onClick = { setMode(false) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp)
                    ) { Text("✏️", fontSize = 16.sp) }
                }
                Box {
                    TextButton(
                        onClick = { menuOpen = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp)
                    ) { Text("⋮", color = fg, fontSize = 22.sp) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("🔍 بحث") }, onClick = {
                            menuOpen = false
                            showSearch = !showSearch
                            if (!showSearch) query = ""
                        })
                        DropdownMenuItem(text = { Text(if (state.doc.pinned) "📌 إلغاء التثبيت" else "📌 تثبيت فوق") }, onClick = {
                            menuOpen = false
                            state.setPinned(!state.doc.pinned)
                            state.save()
                        })
                        DropdownMenuItem(text = { Text("📤 مشاركة") }, onClick = {
                            menuOpen = false
                            showShare = true
                        })
                        DropdownMenuItem(text = { Text("🗑 حذف الملاحظة") }, onClick = {
                            menuOpen = false
                            deleteNote()
                        })
                        DropdownMenuItem(text = { Text("🌐 ترجمة") }, onClick = {
                            menuOpen = false
                            if (!settings.translateEnabled) {
                                ToastCompat.show(context, "الترجمة مقفولة من الإعدادات")
                            } else {
                                val sel = selTextNow()
                                val src = if (sel.isNotBlank()) sel else rich.text
                                if (src.isNotBlank()) trText = src
                                else ToastCompat.show(context, "الملاحظة فاضية")
                            }
                        })
                        DropdownMenuItem(text = { Text("🔊 اقرأ بصوت") }, onClick = {
                            menuOpen = false
                            val sel = selTextNow()
                            readAloudText = if (sel.isNotBlank()) sel else rich.text
                        })
                        DropdownMenuItem(text = { Text(if (readMode) "✏️ وضع التعديل" else "📖 وضع القراءة") }, onClick = {
                            menuOpen = false
                            setMode(!readMode)
                        })
                        DropdownMenuItem(text = { Text(if (ruled) "📄 إلغاء الورقة المسطرة" else "📄 ورقة مسطرة") }, onClick = {
                            menuOpen = false
                            ruled = !ruled
                            V538Prefs.setRuled(context, ruled)
                        })
                        DropdownMenuItem(text = { Text("🎨 لون خلفية الملاحظة") }, onClick = {
                            menuOpen = false
                            paperPickerOpen = true
                        })
                        DropdownMenuItem(text = { Text("🧰 أدوات الملاحظة") }, onClick = {
                            menuOpen = false
                            showTools = true
                        })
                        DropdownMenuItem(text = { Text("📁 المجلد") }, onClick = {
                            menuOpen = false
                            showFolders = true
                        })
                        DropdownMenuItem(text = { Text("🏷 تصنيف: فولدر ووسم") }, onClick = {
                            menuOpen = false
                            showClassify = true
                        })
                        DropdownMenuItem(text = { Text("🔔 تذكير") }, onClick = {
                            menuOpen = false
                            showReminder = true
                        })
                        DropdownMenuItem(text = { Text("📅 التاريخ") }, onClick = {
                            menuOpen = false
                            showDatePick = true
                        })
                        DropdownMenuItem(text = { Text("📤 تصدير Word / PDF / صورة") }, onClick = {
                            menuOpen = false
                            showExports = true
                        })
                        DropdownMenuItem(text = { Text("ℹ️ تفاصيل") }, onClick = {
                            menuOpen = false
                            showDetails = true
                        })
                        DropdownMenuItem(text = { Text("📲 إضافة للشاشة الرئيسية") }, onClick = {
                            menuOpen = false
                            showHome = true
                        })
                        DropdownMenuItem(text = { Text("🕘 النسخ السابقة") }, onClick = {
                            menuOpen = false
                            state.save()
                            showHistory = true
                        })
                        DropdownMenuItem(text = { Text(if (state.doc.locked) "🔓 إلغاء قفل الملاحظة" else "🔒 قفل الملاحظة") }, onClick = {
                            menuOpen = false
                            toggleLock()
                        })
                    }
                }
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

            if (!readMode) {
                Row(
                    Modifier.fillMaxWidth().background(bg).horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolbarBtn("B", fg = fg, bold = true, active = pending?.b == true) { toggleFmt({ it.b }, { c, v -> c.copy(b = v) }) }
                    ToolbarBtn("I", fg = fg, italic = true, active = pending?.i == true) { toggleFmt({ it.i }, { c, v -> c.copy(i = v) }) }
                    ToolbarBtn("U", fg = fg, underline = true, active = pending?.u == true) { toggleFmt({ it.u }, { c, v -> c.copy(u = v) }) }
                    ToolbarBtn("🎨", fg = fg) { showTextColors = true }
                    ToolbarBtn("🖍", fg = fg) { showHighlights = true }
                    ToolbarBtn("A−", fg = fg) { changeSizeSel(-2f) }
                    ToolbarBtn("A+", fg = fg) { changeSizeSel(2f) }
                    TextButton(
                        onClick = {
                            tf = newTf(rich.text, TextRange(0, rich.text.length))
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) { Text("تحديد الكل", color = accent, fontSize = 12.sp) }
                }
            } else if (selTextNow().isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().background(bg).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تحديد: ${selTextNow().take(24)}…", color = muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        if (!settings.translateEnabled) ToastCompat.show(context, "الترجمة مقفولة من الإعدادات") else trText = selTextNow()
                    }) { Text("🌐 ترجم", color = accent, fontSize = 12.sp) }
                    TextButton(onClick = { readAloudText = selTextNow() }) { Text("🔊 اقرأ", color = accent, fontSize = 12.sp) }
                }
            }

            if (showSearch) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        textStyle = dirTextStyle(query),
                        onValueChange = { query = it; hitIndex = 0 },
                        placeholder = { Text("ابحث في الملاحظة") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (query.isNotBlank()) {
                        Text(
                            if (matches.isEmpty()) "٠/٠" else "${(hitIndex % matches.size) + 1}/${matches.size}",
                            color = muted, fontSize = 11.sp
                        )
                        TextButton(onClick = {
                            if (matches.isNotEmpty()) {
                                hitIndex = ((hitIndex - 1) % matches.size + matches.size) % matches.size
                                val m = matches[hitIndex]
                                tf = newTf(rich.text, TextRange(m.first, m.last + 1))
                                if (!readMode) runCatching { focus.requestFocus() }
                            }
                        }) { Text("▲", color = fg) }
                        TextButton(onClick = {
                            if (matches.isNotEmpty()) {
                                hitIndex = (hitIndex + 1) % matches.size
                                val m = matches[hitIndex]
                                tf = newTf(rich.text, TextRange(m.first, m.last + 1))
                                if (!readMode) runCatching { focus.requestFocus() }
                            }
                        }) { Text("▼", color = fg) }
                    }
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(bg)
                    .verticalScroll(scroll)
            ) {
                val hPad = 6.dp
                Box(Modifier.fillMaxWidth().background(bg)) {
                    if (ruled) {
                        val linePx = with(density) { lineSp.toPx() }
                        Box(Modifier.matchParentSize().drawBehindRules(linePx, fg.copy(alpha = 0.18f)))
                    }
                    BasicTextField(
                        value = tf,
                        onValueChange = { new ->
                            // ٥٫٥٠: حالة واحدة للكيبورد/الصوت — اللي الـ IME يبعته يتاخد زي ما هو
                            // (بالـ selection والـ composing) من غير إعادة إدخال أو مسح، عشان
                            // الكتابة بالصوت ما تتكررش جوه محرر الملاحظة.
                            if (readMode) {
                                if (new.text == rich.text) tf = new
                            } else {
                                if (new.text != rich.text) {
                                    if (new.composition == null) pushUndo()
                                    val upd = V538Rich.applyEdit(rich, new.text, pending)
                                    rich = upd
                                    pending = null
                                    tf = if (new.text == upd.text) new else newTf(upd.text, new.selection)
                                    sync()
                                    undoTick++
                                } else {
                                    tf = new
                                }
                            }
                        },
                        readOnly = readMode,
                        textStyle = TextStyle(
                            color = fg,
                            fontSize = baseSp.sp,
                            lineHeight = lineSp,
                            fontFamily = FontFamily.SansSerif,
                            textAlign = align,
                            textDirection = TextDir.textDirOf(tf.text)
                        ),
                        visualTransformation = V538Visual(rich, baseSp, matches),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .let { if (readMode) it.v538DoubleTap { setMode(false) } else it }
                            .padding(horizontal = hPad, vertical = 8.dp)
                    )
                }

                val media = mediaNow()
                if (media.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = hPad, vertical = 4.dp)) {
                        var imgSeen = 0
                        for (b in media) {
                            // ٥٫٥٦: خط فاصل بين كل صورة واللي بعدها — والوصف بقى ملزوق بالصورة نفسها
                            // فبقى الترتيب: وصف ١ ← صورة ١ ← خط ← وصف ٢ ← صورة ٢ …
                            if (b.type == BlockType.IMAGE && imgSeen > 0 && settings.photoNumbering) {
                                Text(
                                    V555PhotoAttach.SEP,
                                    color = muted,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                )
                            }
                            if (b.type == BlockType.IMAGE) imgSeen++
                            BlockRow(
                                block = b,
                                active = false,
                                fontSize = baseSp,
                                number = 1,
                                selStart = 0,
                                selEnd = 0,
                                onActivate = {},
                                onChange = { _, _ -> },
                                onEditTable = { editingTable = b },
                                onDeleteBlock = {
                                    state.removeBlock(b.id)
                                    state.save()
                                },
                                onToggleCheck = {},
                                onAnnotate = { annotating = it },
                                onEditInk = { editingInk = it },
                                onExtractText = { runOcr(it) },
                                onSaveOcr = { blk, text ->
                                    state.setBlockOcr(blk.id, text)
                                    state.save()
                                },
                                onTranscribeAudio = { blk ->
                                    if (blk.audioPath.isNotBlank()) {
                                        state.save()
                                        AudioBlockTranscribe.start(context, state.doc.id, blk.id, blk.audioPath) { text ->
                                            state.setBlockTranscript(blk.id, text)
                                            runCatching { state.save() }
                                        }
                                    }
                                },
                                captionEditable = !readMode,
                                onCaptionChange = { blk, cap ->
                                    state.setBlockCaption(blk.id, cap)
                                    state.save()
                                }
                            )
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = hPad, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (settings.wordCount) "${state.doc.wordCount} كلمة" else "",
                        color = muted, fontSize = 11.sp, modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (readMode) "دوس مرتين عشان تعدّل" else ("آخر حفظ: " + (if (state.lastSavedAt > 0) Tools.clock(state.lastSavedAt) else "—")),
                        color = muted, fontSize = 11.sp
                    )
                }
                Spacer(Modifier.height(40.dp))
            }
        }
            if (V538Prefs.bubbleOn(context)) {
                NoteToolsBubble(accent = accent) { showTools = true }
            }
        }
    }

    if (paperPickerOpen) {
        AlertDialog(
            onDismissRequest = { paperPickerOpen = false },
            title = { Text("لون خلفية الملاحظة") },
            text = {
                Column {
                    for (p in v538Papers) {
                        TextButton(onClick = {
                            paperId = p.id
                            V538Prefs.setBgId(context, p.id)
                            paperPickerOpen = false
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text((if (p.id == paperId) "✓ " else "") + p.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { paperPickerOpen = false }) { Text("إغلاق") } }
        )
    }

    if (showTextColors) {
        PaletteDialog(
            title = "لون النص — على المحدد أو للكتابة الجاية",
            colors = Palette.notes,
            onDismiss = { showTextColors = false },
            onPick = { argb ->
                applyColorToSel(false, argb)
                showTextColors = false
            }
        )
    }
    if (showHighlights) {
        PaletteDialog(
            title = "لون التظليل — على المحدد أو للكتابة الجاية",
            colors = Palette.highlights,
            onDismiss = { showHighlights = false },
            onPick = { argb ->
                applyColorToSel(true, argb)
                showHighlights = false
            }
        )
    }

    if (showTools) {
        AlertDialog(
            onDismissRequest = { showTools = false },
            title = { Text("أدوات الملاحظة") },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    val tool: @Composable (String, () -> Unit) -> Unit = { label, act ->
                        TextButton(onClick = {
                            showTools = false
                            act()
                        }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    }
                    // ٥٫٤٠: الفقاعة بتفتح كل الأدوات — التنسيق الأول زي الشريط العلوي
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolbarBtn("B", fg = fg, bold = true, active = pending?.b == true) {
                            showTools = false
                            if (readMode) setMode(false)
                            toggleFmt({ it.b }, { c, v -> c.copy(b = v) })
                        }
                        ToolbarBtn("I", fg = fg, italic = true, active = pending?.i == true) {
                            showTools = false
                            if (readMode) setMode(false)
                            toggleFmt({ it.i }, { c, v -> c.copy(i = v) })
                        }
                        ToolbarBtn("U", fg = fg, underline = true, active = pending?.u == true) {
                            showTools = false
                            if (readMode) setMode(false)
                            toggleFmt({ it.u }, { c, v -> c.copy(u = v) })
                        }
                        ToolbarBtn("🎨", fg = fg) { showTools = false; showTextColors = true }
                        ToolbarBtn("🖍", fg = fg) { showTools = false; showHighlights = true }
                        ToolbarBtn("A−", fg = fg) { showTools = false; changeSizeSel(-2f) }
                        ToolbarBtn("A+", fg = fg) { showTools = false; changeSizeSel(2f) }
                    }
                    tool("🔤 تحديد الكل") { tf = newTf(rich.text, TextRange(0, rich.text.length)) }
                    tool("↶ تراجع") { undo() }
                    tool("↷ إعادة") { redo() }
                    tool("🔍 بحث") {
                        showSearch = !showSearch
                        if (!showSearch) query = ""
                    }
                    tool("🌐 ترجمة") {
                        if (!settings.translateEnabled) {
                            ToastCompat.show(context, "الترجمة مقفولة من الإعدادات")
                        } else {
                            val sel = selTextNow()
                            val src = if (sel.isNotBlank()) sel else rich.text
                            if (src.isNotBlank()) trText = src
                            else ToastCompat.show(context, "الملاحظة فاضية")
                        }
                    }
                    tool("🔊 اقرأ بصوت") {
                        val sel = selTextNow()
                        readAloudText = if (sel.isNotBlank()) sel else rich.text
                    }
                    tool("📤 مشاركة") { showShare = true }
                    tool(if (readMode) "✏️ وضع التعديل" else "📖 وضع القراءة") { setMode(!readMode) }
                    tool("H عنوان") { toggleHeading() }
                    tool("• نقطة") { toggleLinePrefix("• ") }
                    tool("1. ترقيم") { toggleLinePrefix("1. ") }
                    tool("☐ مربع تحقق") { insertAtCursor("\n☐ ") }
                    tool("≡ محاذاة") {
                        alignId = when (alignId) { "start" -> "center"; "center" -> "end"; else -> "start" }
                        V538Prefs.setAlignId(context, alignId)
                        sync()
                    }
                    tool("✍ رسم بالخط (سكتش)") {
                        val fresh = state.insertInkBlock()
                        state.save()
                        editingInk = fresh
                    }
                    tool("📅 إدراج التاريخ") { insertAtCursor(Tools.date(System.currentTimeMillis()) + " ") }
                    tool("🖼 صورة من المعرض") { imagePicker.launch(arrayOf("image/*")) }
                    tool("📷 صورة بالكاميرا") { startCamera() }
                    tool("📄 ملف PDF") { pdfPicker.launch(arrayOf("application/pdf")) }
                    tool("▦ جدول") { showTableCreate = true }
                    tool("🔗 تسجيل من المسجل") { showRecordings = true }
                    tool("🎙 إملاء صوتي") { startDictation() }
                    tool("⏺ تسجيل مقطع") { showRecordClip = true }
                    tool("🎯 علامة موضع") { anchorMode = true }
                    tool("📑 مسح مستندات") { scanning = true }
                    tool("📥 استيراد ملف") { importLauncher.launch(arrayOf("*/*")) }
                    tool("📋 نسخ الكل") { V533.copyAll(context, rich.text) }
                    tool(if (ruled) "📄 إلغاء الورقة المسطرة" else "📄 ورقة مسطرة") {
                        ruled = !ruled
                        V538Prefs.setRuled(context, ruled)
                    }
                    tool("🎨 لون خلفية الملاحظة") { paperPickerOpen = true }
                    tool(if (state.doc.pinned) "📌 إلغاء التثبيت" else "📌 تثبيت فوق") {
                        state.setPinned(!state.doc.pinned)
                        state.save()
                    }
                    tool("📁 المجلد") { showFolders = true }
                    tool("🏷 تصنيف: فولدر ووسم") { showClassify = true }
                    tool("🔔 تذكير") { showReminder = true }
                    tool("📅 التاريخ") { showDatePick = true }
                    tool("📤 تصدير Word / PDF / صورة") { showExports = true }
                    tool("ℹ️ تفاصيل") { showDetails = true }
                    tool("📲 إضافة للشاشة الرئيسية") { showHome = true }
                    tool("🕘 النسخ السابقة") { state.save(); showHistory = true }
                    tool(if (state.doc.locked) "🔓 إلغاء قفل الملاحظة" else "🔒 قفل الملاحظة") { toggleLock() }
                    tool("🗑 حذف الملاحظة") { deleteNote() }
                }
            },
            confirmButton = { TextButton(onClick = { showTools = false }) { Text("إغلاق") } }
        )
    }

    if (showShare) {
        AlertDialog(
            onDismissRequest = { showShare = false },
            title = { Text("مشاركة الملاحظة") },
            text = {
                Column {
                    val sh: @Composable (String, () -> Unit) -> Unit = { label, act ->
                        TextButton(onClick = { showShare = false; act() }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    }
                    sh("📤 مشاركة نص") { Exporter.shareText(context, rich.text) }
                    sh("💬 مشاركة على واتساب") { Exporter.shareWhatsApp(context, rich.text) }
                    sh("🖼 مشاركة كصورة") { shareAsImage() }
                    sh("Word") { exportDocx(false) }
                    sh("فتح في Word") { exportDocx(true) }
                    sh("PDF") { exportPdf() }
                    sh("📋 نسخ النص كله") { V533.copyAll(context, rich.text) }
                }
            },
            confirmButton = { TextButton(onClick = { showShare = false }) { Text("إغلاق") } }
        )
    }

    if (showExports) {
        AlertDialog(
            onDismissRequest = { showExports = false },
            title = { Text("تصدير") },
            text = {
                Column {
                    TextButton(onClick = { showExports = false; exportDocx(false) }, modifier = Modifier.fillMaxWidth()) { Text("تصدير Word ومشاركة") }
                    TextButton(onClick = { showExports = false; exportDocx(true) }, modifier = Modifier.fillMaxWidth()) { Text("فتح في Word") }
                    TextButton(onClick = { showExports = false; exportPdf() }, modifier = Modifier.fillMaxWidth()) { Text("تصدير PDF") }
                    TextButton(onClick = { showExports = false; shareAsImage() }, modifier = Modifier.fillMaxWidth()) { Text("🖼 مشاركة كصورة") }
                }
            },
            confirmButton = { TextButton(onClick = { showExports = false }) { Text("إغلاق") } }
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
            },
            onColor = { argb ->
                state.setNoteColor(argb)
                state.save()
            },
            onTags = { list ->
                state.setTags(list)
                state.save()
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
                state.save()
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
                state.save()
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
                showFolders = false
            }
        )
    }

    if (showHome) {
        AlertDialog(
            onDismissRequest = { showHome = false },
            title = { Text("إضافة للشاشة الرئيسية") },
            text = {
                Column {
                    TextButton(onClick = {
                        showHome = false
                        state.save()
                        val ok = NoteWidgets.pinShortcut(context, state.doc)
                        ToastCompat.show(context, if (ok) "اختار مكان الاختصار" else "الشاشة الرئيسية مش بتدعم الاختصارات", !ok)
                    }, modifier = Modifier.fillMaxWidth()) { Text("🔗 اختصار يفتح الملاحظة") }
                    TextButton(onClick = {
                        showHome = false
                        state.save()
                        val ok = NoteWidgets.pinWidget(context, state.doc.id, small = false)
                        ToastCompat.show(context, if (ok) "اختار مكان الويدجت ٤×١" else "الشاشة الرئيسية مش بتدعم الويدجتس", !ok)
                    }, modifier = Modifier.fillMaxWidth()) { Text("▭ ويدجت ٤×١") }
                    TextButton(onClick = {
                        showHome = false
                        state.save()
                        val ok = NoteWidgets.pinWidget(context, state.doc.id, small = true)
                        ToastCompat.show(context, if (ok) "اختار مكان الويدجت ١×١" else "الشاشة الرئيسية مش بتدعم الويدجتس", !ok)
                    }, modifier = Modifier.fillMaxWidth()) { Text("▫ ويدجت ١×١ صغير") }
                }
            },
            confirmButton = { TextButton(onClick = { showHome = false }) { Text("إغلاق") } }
        )
    }

    if (showHistory) {
        NoteHistoryDialog(
            docId = docId,
            onDismiss = { showHistory = false },
            onRestored = { restored ->
                showHistory = false
                state.loadRestored(restored)
                rich = V538Rich.fromBlocks(restored.blocks)
                tf = newTf(rich.text, TextRange(0))
                undoStack.clear()
                redoStack.clear()
                undoTick++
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
        BusyDialog(title = "قراءة النص من الصورة", message = "بقرأ العربي من الصورة…")
    }
    val ocrTarget = ocrBlock
    if (ocrTarget != null) {
        TextResultDialog(
            title = "النص المستخرج",
            text = ocrText,
            confirmLabel = "أضفه للملاحظة",
            onConfirm = {
                if (ocrText.isNotBlank()) appendTextPlain(ocrText)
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
                }
            },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("تمام") } }
        )
    }

    if (showDatePick) {
        var pickCal by remember(showDatePick) { mutableStateOf(NoteDates.calOf(NoteDates.docKey(state.doc))) }
        AlertDialog(
            onDismissRequest = { showDatePick = false },
            title = { Text("تاريخ الملاحظة") },
            text = {
                Column {
                    Text(
                        "التاريخ المختار: " + NoteDates.weekdayName(pickCal) + " " +
                            String.format(
                                java.util.Locale.US, "%02d-%02d-%04d",
                                pickCal.get(Calendar.DAY_OF_MONTH),
                                pickCal.get(Calendar.MONTH) + 1,
                                pickCal.get(Calendar.YEAR)
                            ),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    V538DateDropdown(
                        label = "اليوم",
                        value = NoteDates.weekdayName(pickCal),
                        options = NoteDates.weekdayNames.mapIndexed { idx, n -> (idx + 1).toString() to n }
                    ) { key ->
                        val target = key.toIntOrNull() ?: 1
                        val cur = pickCal.get(Calendar.DAY_OF_WEEK)
                        var d = target - cur
                        if (d > 3) d -= 7
                        if (d < -3) d += 7
                        val c = Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.add(Calendar.DAY_OF_YEAR, d)
                        pickCal = c
                    }
                    V538DateDropdown(
                        label = "رقم اليوم",
                        value = pickCal.get(Calendar.DAY_OF_MONTH).toString(),
                        options = (1..pickCal.getActualMaximum(Calendar.DAY_OF_MONTH)).map { it.toString() to it.toString() }
                    ) { key ->
                        val c = Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.set(Calendar.DAY_OF_MONTH, key.toIntOrNull() ?: 1)
                        pickCal = c
                    }
                    V538DateDropdown(
                        label = "الشهر",
                        value = NoteDates.monthName(pickCal),
                        options = NoteDates.monthNames.mapIndexed { idx, n -> idx.toString() to n }
                    ) { key ->
                        val c = Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                        c.set(Calendar.MONTH, key.toIntOrNull() ?: 0)
                        pickCal = c
                    }
                    TextButton(onClick = {
                        val c = Calendar.getInstance()
                        c.set(Calendar.HOUR_OF_DAY, 12); c.set(Calendar.MINUTE, 0)
                        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
                        pickCal = c
                    }) { Text("النهاردة") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val newKey = NoteDates.keyOf(pickCal)
                    state.setNoteDate(newKey)
                    state.save()
                    runCatching { NoteDateAlarms.schedule(context) }
                    showDatePick = false
                    ToastCompat.show(context, "تاريخ الملاحظة: " + NoteDates.display(newKey))
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { showDatePick = false }) { Text("إلغاء") } }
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
    val readNow = readAloudText
    if (readNow != null) {
        ReadAloudDialog(
            text = readNow,
            title = "اقرأ الملاحظة",
            onClose = { readAloudText = null }
        )
    }
    if (busy) {
        BusyDialog(title = "بيجهّز الملف…", message = "استنى لحظة")
    }
}

/** ٥٫٤٠: فقاعة صغيرة عائمة جوه الملاحظة — تتسحب لأي مكان، وضغطة تفتح كل أدوات الملاحظة. */
@Composable
private fun NoteToolsBubble(accent: Color, onClick: () -> Unit) {
    val context = LocalContext.current
    val cfg = LocalConfiguration.current
    val maxW = cfg.screenWidthDp.toFloat().coerceAtLeast(200f)
    val maxH = cfg.screenHeightDp.toFloat().coerceAtLeast(300f)
    val bubbleDp = 44f
    var bx by remember {
        mutableStateOf(V538Prefs.bubbleX(context).let { if (it < 0f) maxW - bubbleDp - 6f else it })
    }
    var by by remember {
        mutableStateOf(V538Prefs.bubbleY(context).let { if (it < 0f) maxH * 0.55f else it })
    }
    Box(
        Modifier
            .offset { IntOffset(bx.dp.roundToPx(), by.dp.roundToPx()) }
            .size(bubbleDp.dp)
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.9f))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { V538Prefs.setBubblePos(context, bx, by) },
                    onDragCancel = { V538Prefs.setBubblePos(context, bx, by) },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val dx = dragAmount.x / density
                        val dy = dragAmount.y / density
                        bx = (bx + dx).coerceIn(0f, (maxW - bubbleDp).coerceAtLeast(0f))
                        by = (by + dy).coerceIn(8f, (maxH - bubbleDp - 8f).coerceAtLeast(8f))
                    }
                )
            }
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text("🧰", fontSize = 19.sp, color = Color.White)
    }
}

@Composable
private fun ToolbarBtn(
    label: String,
    fg: Color,
    bold: Boolean = false,
    italic: Boolean = false,
    underline: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
        modifier = Modifier.height(36.dp)
    ) {
        Text(
            label,
            color = if (active) MaterialTheme.colorScheme.primary else fg,
            fontSize = 15.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (underline) TextDecoration.Underline else null
        )
    }
}

@Composable
private fun V538DateDropdown(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f))
        Box(Modifier.weight(1.3f)) {
            TextButton(onClick = { open = true }) { Text(value + " ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((k, lab) in options) {
                    DropdownMenuItem(text = { Text(lab) }, onClick = {
                        open = false
                        onPick(k)
                    })
                }
            }
        }
    }
}
