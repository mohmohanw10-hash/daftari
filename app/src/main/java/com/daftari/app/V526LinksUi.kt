package com.daftari.app

import android.content.Context
import android.graphics.Color as AgColor
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ٥٫٢٦: نص وضع القراءة مع تظليل بالألوان.
 * تحديد النص بالضغط المطوّل والسحب بيطلع قائمة فيها ألوان التظليل،
 * والدوس على تظليل موجود بيفتح تغيير اللون أو إزالته.
 */
class LinkTextView(context: Context) : TextView(context) {

    private var lastText: String? = null
    private var lastHighlights: List<LinkHighlight>? = null
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    var pickCallback: ((Int, Int, String) -> Unit)? = null
    var tapCallback: ((LinkHighlight) -> Unit)? = null
    private var currentHighlights: List<LinkHighlight> = emptyList()

    init {
        setTextIsSelectable(true)
        includeFontPadding = false
        setLineSpacing(0f, 1.65f)
        setCustomSelectionActionModeCallback(object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                menu.add(0, ID_YELLOW, 0, "تظليل أصفر")
                menu.add(0, ID_GREEN, 1, "تظليل أخضر")
                menu.add(0, ID_BLUE, 2, "تظليل أزرق")
                menu.add(0, ID_PINK, 3, "تظليل وردي")
                return true
            }

            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                val s = minOf(selectionStart, selectionEnd)
                val e = maxOf(selectionStart, selectionEnd)
                val len = text?.length ?: 0
                if (s >= 0 && e > s && e <= len) {
                    val color = when (item.itemId) {
                        ID_YELLOW -> "yellow"
                        ID_GREEN -> "green"
                        ID_BLUE -> "blue"
                        ID_PINK -> "pink"
                        else -> ""
                    }
                    if (color.isNotEmpty()) pickCallback?.invoke(s, e, color)
                }
                mode.finish()
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {}
        })
    }

    fun applyReader(text: String, highlights: List<LinkHighlight>, dark: Boolean, fontSp: Float) {
        currentHighlights = highlights
        setTextColor(if (dark) AgColor.parseColor("#E6EFEA") else AgColor.parseColor("#18201C"))
        setHighlightColor(if (dark) 0x554FD39A else 0x5517754F)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSp.coerceIn(12f, 40f))
        if (lastText != text || lastHighlights != highlights) {
            lastText = text
            lastHighlights = highlights
            val sp = SpannableString(text)
            for (h in highlights) {
                val s = h.start.coerceIn(0, text.length)
                val e = h.end.coerceIn(0, text.length)
                if (e > s) {
                    sp.setSpan(
                        BackgroundColorSpan(LinkHighlights.color(h.color)),
                        s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            setText(sp)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }
            MotionEvent.ACTION_UP -> {
                val moved = kotlin.math.abs(event.x - downX) + kotlin.math.abs(event.y - downY) > slop
                if (!moved && selectionStart == selectionEnd) {
                    val lay = layout
                    if (lay != null && lay.lineCount > 0) {
                        val line = lay.getLineForVertical(event.y.toInt().coerceIn(0, lay.lineCount - 1))
                        val off = lay.getOffsetForHorizontal(line, event.x)
                        val hit = currentHighlights.firstOrNull { off in it.start..it.end }
                        if (hit != null) {
                            tapCallback?.invoke(hit)
                            return true
                        }
                    }
                }
            }
        }
        return super.onTouchEvent(event)
    }

    companion object {
        private const val ID_YELLOW = 101
        private const val ID_GREEN = 102
        private const val ID_BLUE = 103
        private const val ID_PINK = 104
    }
}

/** ٥٫٢٦: نص في قارئ الملاحظات يتفتح لو دوست على رابط جواه. */
@Composable
fun ReaderTextWithLinks(
    annotated: AnnotatedString,
    sizeSp: Float,
    lineFactor: Float,
    color: Color,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    textAlign: TextAlign = TextAlign.Start,
    strike: Boolean = false,
    onTranslate: ((String) -> Unit)? = null
) {
    val ctx = LocalContext.current
    val raw = annotated.text
    val urls = remember(raw) { LinkUtil.urlRanges(raw) }
    val styled = remember(annotated, urls) {
        if (urls.isEmpty()) annotated else buildAnnotatedString {
            append(annotated)
            for (r in urls) {
                addStyle(
                    SpanStyle(color = Color(0xFF58A6FF), textDecoration = TextDecoration.Underline),
                    r.first, r.last + 1
                )
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val tapMod = if (urls.isEmpty() && onTranslate == null) Modifier else Modifier.pointerInput(styled, onTranslate != null) {
        detectTapGestures(
            onTap = { pos ->
                if (urls.isNotEmpty()) {
                    val l = layout
                    if (l != null) {
                        val off = l.getOffsetForPosition(pos)
                        val hit = urls.firstOrNull { off in it }
                        if (hit != null) {
                            LinkActions.openFromNote(ctx, raw.substring(hit.first, hit.last + 1))
                        }
                    }
                }
            },
            onLongPress = { pos ->
                if (onTranslate != null) {
                    val l = layout
                    if (l != null) {
                        val off = l.getOffsetForPosition(pos)
                        val sentence = Tr27.sentenceAround(raw, off)
                        if (sentence.isNotBlank()) onTranslate(sentence)
                    } else if (raw.isNotBlank()) {
                        onTranslate(raw)
                    }
                }
            }
        )
    }
    Text(
        text = styled,
        fontSize = sizeSp.sp,
        lineHeight = (sizeSp * lineFactor).sp,
        fontFamily = FontFamily.SansSerif,
        fontWeight = if (bold) FontWeight.Bold else null,
        color = color,
        textAlign = textAlign,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
        onTextLayout = { layout = it },
        modifier = modifier.then(tapMod)
    )
}

/** ٥٫٢٦: «روابطي» — الروابط المحفوظة، البحث، والاقتراح من الحافظة، وفتح القارئ. */
@Composable
fun LinksPane(initialUrl: String? = null, onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var reload by remember { mutableIntStateOf(0) }
    var links by remember { mutableStateOf<List<SavedLink>>(emptyList()) }
    var readerUrl by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var folderFilter by remember { mutableStateOf("") }
    var clipUrl by remember { mutableStateOf<String?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var addText by remember { mutableStateOf("") }
    var folderFor by remember { mutableStateOf<SavedLink?>(null) }
    var folderText by remember { mutableStateOf("") }
    var deleteFor by remember { mutableStateOf<SavedLink?>(null) }

    LaunchedEffect(reload) {
        val list = withContext(Dispatchers.IO) {
            runCatching { Links.all(context) }.getOrDefault(emptyList())
        }
        links = list.sortedByDescending { it.date }
        clipUrl = if (settings.linkSuggest) runCatching { LinkUtil.clipboardUrl(context) }.getOrNull() else null
    }

    LaunchedEffect(initialUrl) {
        if (!initialUrl.isNullOrBlank()) {
            readerUrl = initialUrl
        }
    }

    val reading = readerUrl
    if (reading != null) {
        LinkReaderView(url = reading, onBack = {
            readerUrl = null
            reload++
        })
        return
    }

    Column(Modifier.fillMaxSize()) {
        val suggested = clipUrl
        if (settings.linkSuggest && suggested != null) {
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable {
                                settings.click()
                                LinkActions.saveUrl(context, suggested)
                                ToastCompat.show(context, "اتحفظ ✓")
                                clipUrl = null
                                reload++
                            }
                            .padding(4.dp)
                    ) {
                        Text("🔗 تحفظ الرابط ده؟ ✓", style = MaterialTheme.typography.titleSmall)
                        Text(
                            suggested,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { clipUrl = null }) { Text("✕") }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                textStyle = dirTextStyle(query),
                onValueChange = { query = it },
                label = { Text("دوّر بالعنوان أو الموقع") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().weight(1f)
            )
            TextButton(onClick = {
                addText = ""
                showAdd = true
            }) { Text("＋ رابط") }
        }

        val folders = links.map { it.folder.trim() }.filter { it.isNotEmpty() }.distinct()
        if (folders.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = folderFilter.isEmpty(),
                    onClick = { folderFilter = "" },
                    label = { Text("الكل") }
                )
                for (f in folders) {
                    FilterChip(
                        selected = folderFilter == f,
                        onClick = { folderFilter = f },
                        label = { Text(f) }
                    )
                }
            }
        }

        val q = query.trim()
        val shown = links.filter { l ->
            (folderFilter.isEmpty() || l.folder.trim() == folderFilter) &&
                (q.isEmpty() || ArText.matches(l.title, q) || ArText.matches(l.domain, q) || ArText.matches(l.url, q))
        }

        if (shown.isEmpty()) {
            Text(
                if (links.isEmpty()) "مفيش روابط محفوظة لسه\nشارك رابط ← دفتري، أو استخدم ويدجت «حفظ رابط»، أو ＋ رابط"
                else "مفيش نتايج",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(16.dp)
            )
        } else {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(shown, key = { it.id }) { l ->
                    LinkCard(
                        l = l,
                        onOpen = {
                            settings.click()
                            readerUrl = l.url
                        },
                        onBrowser = { LinkActions.openInBrowser(context, l.url) },
                        onCopy = {
                            LinkUtil.copy(context, l.url)
                            ToastCompat.show(context, "اتنسخ الرابط")
                        },
                        onFolder = {
                            folderFor = l
                            folderText = l.folder
                        },
                        onDelete = { deleteFor = l }
                    )
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("أضف رابط") },
            text = {
                OutlinedTextField(
                    value = addText,
                    textStyle = dirTextStyle(addText),
                    onValueChange = { addText = it },
                    label = { Text("الرابط") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val u = LinkUtil.normUrl(addText)
                    if (u == null) {
                        ToastCompat.show(context, "الرابط مش صحيح")
                    } else {
                        LinkActions.saveUrl(context, u)
                        ToastCompat.show(context, "اتحفظ ✓")
                        showAdd = false
                        reload++
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("إلغاء") }
            }
        )
    }

    val fFor = folderFor
    if (fFor != null) {
        AlertDialog(
            onDismissRequest = { folderFor = null },
            title = { Text("فولدر الرابط") },
            text = {
                OutlinedTextField(
                    value = folderText,
                    textStyle = dirTextStyle(folderText),
                    onValueChange = { folderText = it },
                    label = { Text("اسم الفولدر (فاضي = بدون فولدر)") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { Links.setFolder(context, fFor.id, folderText) }
                        folderFor = null
                        reload++
                    }
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { folderFor = null }) { Text("إلغاء") }
            }
        )
    }

    val del = deleteFor
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("حذف الرابط") },
            text = { Text("تحذف «" + (if (del.title.isBlank() || del.title == del.url) del.domain else del.title).take(60) + "» من روابطي؟") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { Links.delete(context, del.id) }
                        runCatching { V526Widgets.refreshAll(context) }
                        deleteFor = null
                        reload++
                    }
                }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deleteFor = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun LinkCard(
    l: SavedLink,
    onOpen: () -> Unit,
    onBrowser: () -> Unit,
    onCopy: () -> Unit,
    onFolder: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth().clickable { onOpen() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            val title = if (l.title.isBlank() || l.title == l.url) l.domain else l.title
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                l.domain + " • " + Tools.stamp(l.date) +
                    (if (l.folder.isNotBlank()) " • 📁 " + l.folder else "") +
                    (if (l.highlights.isNotEmpty()) " • 🖍 " + l.highlights.size else ""),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBrowser) { Text("🌐") }
                TextButton(onClick = onCopy) { Text("📋") }
                TextButton(onClick = onFolder) { Text("📁") }
                TextButton(onClick = onDelete) { Text("🗑") }
            }
        }
    }
}

/** ٥٫٢٦: وضع القراءة للرابط — نص نظيف، صوت، حفظ كملاحظة، وتظليل بالألوان. */
/** 5.26.1: تحديد في وضع القراءة (بداية ونهاية بالحروف في نص الصفحة). */
private data class ReaderSel(val start: Int, val end: Int)

private data class ReaderPara(val start: Int, val end: Int)

/** 5.26.1: تقسيم نص الصفحة لفقرات بمواضعها في النص الكامل. */
private fun readerParagraphs(body: String): List<ReaderPara> {
    val out = ArrayList<ReaderPara>()
    val n = body.length
    var i = 0
    while (i < n) {
        while (i < n && body[i] == '\n') i++
        if (i >= n) break
        val s = i
        var j = body.indexOf("\n\n", i)
        if (j < 0) j = n
        var e = j
        while (e > s && body[e - 1] == '\n') e--
        if (e > s) out.add(ReaderPara(s, e))
        i = if (j >= n) n else j + 2
    }
    if (out.isEmpty() && body.isNotBlank()) out.add(ReaderPara(0, body.length))
    return out
}

private fun readerMostlyArabic(s: String): Boolean {
    var ar = 0
    var la = 0
    var seen = 0
    for (c in s) {
        when {
            c in '\u0600'..'\u06FF' -> ar++
            (c in 'a'..'z') || (c in 'A'..'Z') -> la++
            else -> {}
        }
        seen++
        if (seen > 6000) break
    }
    return ar > la
}

private fun readerWordBounds(text: String, pos: Int): Pair<Int, Int> {
    val n = text.length
    if (n == 0) return 0 to 0
    var i = pos.coerceIn(0, n - 1)
    if (!text[i].isLetterOrDigit() && i > 0 && text[i - 1].isLetterOrDigit()) i--
    var s = i
    while (s > 0 && text[s - 1].isLetterOrDigit()) s--
    var e = i
    while (e < n && text[e].isLetterOrDigit()) e++
    if (e == s) {
        s = i
        e = (i + 1).coerceAtMost(n)
    }
    return s to e
}

private fun readerFetchError(res: LinkFetcher.Result?): String {
    if (res == null) return "مش قادر أجيب الصفحة — جرّب ↻ أو دوس «افتح في المتصفح»"
    val code = res.code
    return when {
        res.reason == "network" -> "مفيش نت أو الموقع مش رادّ — جرّب ↻ أو دوس «افتح في المتصفح»"
        code == 403 || code == 429 || code == 451 || res.reason == "refused" ->
            "الموقع رفض الفتح الآلي (كود $code) — دوس «افتح في المتصفح» تقراه عادي"
        res.reason == "blocked" -> "الموقع حاطط حماية ضد القراءة الآلية — دوس «افتح في المتصفح» تقراه عادي"
        res.reason == "empty" -> "الصفحة مفيهاش نص يتقرا (يمكن مش مقال نصي أو بيعتمد على جافاسكريبت) — دوس «افتح في المتصفح»"
        else -> "مش قادر أجيب الصفحة (كود $code) — جرّب ↻ أو دوس «افتح في المتصفح»"
    }
}

/** 5.26.1: فقرة واحدة في وضع القراءة — تظليل بالألوان وتحديد بالضغط المطوّل والسحب. */
@Composable
private fun ReaderParaText(
    body: String,
    start: Int,
    end: Int,
    highlights: List<LinkHighlight>,
    sel: ReaderSel?,
    fg: Color,
    dark: Boolean,
    fontSp: Float,
    onSelect: (ReaderSel?) -> Unit,
    onTapHighlight: (LinkHighlight) -> Unit
) {
    var lay by remember { mutableStateOf<TextLayoutResult?>(null) }
    val hlNow by rememberUpdatedState(highlights)
    val selNow by rememberUpdatedState(sel)
    val onSelNow by rememberUpdatedState(onSelect)
    val onTapNow by rememberUpdatedState(onTapHighlight)
    val raw = remember(body, start, end) { body.substring(start, end) }
    // 5.26.2: هوامش متساوية — كل فقرة بتاخد اتجاهها بنفسها عشان العربي والإنجليزي يبانوا مضبوطين.
    val rtl = remember(raw) { readerMostlyArabic(raw) }
    val annotated = remember(raw, highlights, sel, dark) {
        buildAnnotatedString {
            append(raw)
            val selColor = if (dark) Color(0xFF4FD39A) else Color(0xFF17754F)
            for (h in highlights) {
                val s = maxOf(h.start, start) - start
                val e = minOf(h.end, end) - start
                if (e > s) addStyle(SpanStyle(background = Color(LinkHighlights.color(h.color))), s, e)
            }
            val s0 = sel
            if (s0 != null) {
                val s = maxOf(s0.start, start) - start
                val e = minOf(s0.end, end) - start
                if (e > s) addStyle(SpanStyle(background = selColor.copy(alpha = 0.35f)), s, e)
            }
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Text(
            text = annotated,
            color = fg,
            fontSize = fontSp.sp,
            lineHeight = (fontSp * 1.65f).sp,
            textAlign = TextAlign.Start,
            onTextLayout = { lay = it },
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(start, end) {
                    detectTapGestures { pos ->
                        val l = lay
                        if (l != null) {
                            val g = start + l.getOffsetForPosition(pos)
                            val hit = hlNow.firstOrNull { g in it.start until it.end }
                            if (hit != null) onTapNow(hit)
                        }
                    }
                }
                .pointerInput(start, end) {
                    var wbStart = start
                    var wbEnd = end
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pos ->
                            val l = lay
                            if (l != null) {
                                val g0 = (start + l.getOffsetForPosition(pos)).coerceIn(0, body.length)
                                val wb = readerWordBounds(body, g0)
                                wbStart = wb.first
                                wbEnd = wb.second
                                onSelNow(ReaderSel(wb.first, wb.second))
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val l = lay
                            if (l != null) {
                                val g = (start + l.getOffsetForPosition(change.position)).coerceIn(0, body.length)
                                val cur = selNow
                                if (g < wbStart) {
                                    val s = readerWordBounds(body, g).first
                                    val e = maxOf(wbEnd, cur?.end ?: wbEnd)
                                    onSelNow(ReaderSel(s, e))
                                } else if (g > wbEnd) {
                                    val s = minOf(wbStart, cur?.start ?: wbStart)
                                    val e = readerWordBounds(body, g).second
                                    onSelNow(ReaderSel(s, e))
                                } else {
                                    onSelNow(ReaderSel(wbStart, wbEnd))
                                }
                            }
                        },
                        onDragEnd = {},
                        onDragCancel = {}
                    )
                }
        )
    }
}

/** 5.26.2: خلفيات وضع القراءة المريحة للعين (خصوصًا بالليل) — لون الخلفية والنص واللون الباهت لكل خلفية. */
object ReaderThemes {
    data class Def(val id: String, val label: String, val bg: Long, val fg: Long, val muted: Long, val dark: Boolean)

    val all: List<Def> = listOf(
        Def("white", "أبيض", 0xFFFFFFFF, 0xFF1A1A1A, 0xFF666666, false),
        Def("paper", "ورقي", 0xFFFBF3E0, 0xFF2A2118, 0xFF7A6A55, false),
        Def("yellow", "أصفر دافي", 0xFFFFF3C4, 0xFF3A2E12, 0xFF7D6B3A, false),
        Def("green", "أخضر باهت", 0xFFE7F0E4, 0xFF1E2E1E, 0xFF5E725E, false),
        Def("darkgray", "رمادي غامق", 0xFF2B2F33, 0xFFE8ECEF, 0xFFA4AEB5, true),
        Def("black", "أسود", 0xFF000000, 0xFFF2F2F2, 0xFFA8A8A8, true)
    )

    fun byId(id: String?): Def = all.firstOrNull { it.id == id } ?: all[1]
}

/** 5.26.1: وضع القراءة — الشرائط فوق والنص تحت في عمود عادي (مفيش تداخل)، النص بعرض الصفحة بهوامش متساوية، وتعديل النص بيتحفظ كنسخة شخصية للرابط. */
@Composable
fun LinkReaderView(url: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var link by remember { mutableStateOf<SavedLink?>(null) }
    var title by remember { mutableStateOf("") }
    var original by remember { mutableStateOf("") }
    var edited by remember { mutableStateOf("") }
    var highlights by remember { mutableStateOf<List<LinkHighlight>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var showTts by remember { mutableStateOf(false) }
    var tapHl by remember { mutableStateOf<LinkHighlight?>(null) }
    var barsOpen by remember { mutableStateOf(!settings.linkReaderSlim) }
    var themeOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var editBuf by remember { mutableStateOf("") }
    var spoken by remember { mutableStateOf<IntRange?>(null) }
    // ٥٫٣٣: قارئ الروابط — ترجمة النص المحدد، قراءة التحديد بصوت، ونسخ الكل، وبحث جوه المقال
    var trText by remember { mutableStateOf<String?>(null) }
    var selTts by remember { mutableStateOf<String?>(null) }
    var findOpen by remember { mutableStateOf(false) }
    var findQ by remember { mutableStateOf("") }
    var findIdx by remember { mutableIntStateOf(0) }
    var layResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val bodyScroll = rememberScrollState()
    var viewportH by remember { mutableIntStateOf(0) }
    val densityNow = LocalDensity.current
    val topPadPx = with(densityNow) { 8.dp.toPx() }
    val jumpPadPx = with(densityNow) { 32.dp.toPx() }

    val body = if (edited.isNotBlank()) edited else original

    // 5.35.1: تحديد متواصل بمقبضَي بداية ونهاية في نص المقال (زي قارئ الملاحظة) عبر حقل قراءة واحد
    var tfv by remember(body) { mutableStateOf(TextFieldValue(body)) }
    val sel: ReaderSel? = tfv.selection.let { r ->
        if (r.collapsed || body.isEmpty()) null
        else ReaderSel(r.min.coerceIn(0, body.length), r.max.coerceIn(0, body.length))
    }
    fun clearSel() {
        if (!tfv.selection.collapsed) {
            val idx = tfv.selection.end.coerceIn(0, tfv.text.length)
            tfv = tfv.copy(selection = TextRange(idx))
        }
    }

    // 5.35.1: شريط التحديد العربي — نسخ الكل للنص كله والبحث جوه المقال
    DisposableEffect(body, editing) {
        if (!editing) {
            V533Sel.selectionText = { "" }
            V533Sel.copyAll = { V533.copyAll(context, body) }
            V533Sel.onSearch = { t ->
                findOpen = true
                findQ = t.trim().take(80)
                findIdx = 0
            }
        }
        onDispose { if (!editing) V533Sel.clearHost() }
    }

    fun persistHighlights(nh: List<LinkHighlight>) {
        highlights = nh
        val cur = link ?: return
        scope.launch {
            withContext(Dispatchers.IO) { Links.setHighlights(context, cur.id, nh) }
        }
    }

    LaunchedEffect(url, tick) {
        loading = true
        error = null
        val seeded = withContext(Dispatchers.IO) {
            runCatching { Links.addUrl(context, url) }.getOrNull()
        }
        if (seeded != null) {
            link = seeded
            title = if (seeded.title.isBlank() || seeded.title == seeded.url) seeded.domain else seeded.title
            original = seeded.text
            edited = seeded.editedText
            highlights = seeded.highlights
            if (seeded.text.isBlank() || tick > 0) {
                val res = withContext(Dispatchers.IO) {
                    runCatching { LinkFetcher.fetchResult(seeded.url) }.getOrNull()
                }
                val page = res?.page
                if (page != null && page.text.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        Links.updateMeta(context, seeded.id, page.title, page.text, true)
                    }
                    val upd = withContext(Dispatchers.IO) { Links.byUrl(context, seeded.url) }
                    if (upd != null) {
                        link = upd
                        title = if (upd.title.isBlank() || upd.title == upd.url) upd.domain else upd.title
                        original = upd.text
                        edited = upd.editedText
                        highlights = upd.highlights
                        runCatching { V526Widgets.refreshAll(context) }
                    }
                } else if (seeded.text.isBlank() && seeded.editedText.isBlank()) {
                    error = readerFetchError(res)
                }
            }
        } else {
            error = "الرابط مش صحيح"
        }
        loading = false
    }

    fun saveAsNote() {
        val docTitle = title.take(80).ifBlank { LinkUtil.domainOf(url) }
        val blocks = paragraphsToBlocks(body, highlights)
        val doc = NoteDates.withToday(
            Doc(title = docTitle, blocks = if (blocks.isEmpty()) listOf(Block(spans = listOf(Span(body)))) else blocks)
        )
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { Documents.save(context, doc) }.getOrNull()
            }
            ToastCompat.show(context, if (saved != null) "اتحفظت ملاحظة" else "مش قادر أحفظ الملاحظة")
        }
    }

    fun saveEdit() {
        val cur = link
        if (cur == null) {
            editing = false
            return
        }
        val t = editBuf.trim()
        if (t.isBlank()) {
            ToastCompat.show(context, "النص فاضي — اكتب حاجة أو دوس إلغاء")
            return
        }
        val backToOriginal = t == original.trim()
        scope.launch {
            withContext(Dispatchers.IO) {
                if (backToOriginal) Links.clearEditedText(context, cur.id)
                else Links.setEditedText(context, cur.id, t)
            }
            val upd = withContext(Dispatchers.IO) { Links.byUrl(context, cur.url) }
            if (upd != null) {
                link = upd
                edited = upd.editedText
                highlights = upd.highlights
            } else {
                edited = if (backToOriginal) "" else t
                highlights = emptyList()
            }
            clearSel()
            editing = false
            ToastCompat.show(context, if (backToOriginal) "اترجّع النص الأصلي" else "اتحفظ تعديلك مع الرابط")
        }
    }

    BackHandler { onBack() }

    if (themeOpen) {
        AlertDialog(
            onDismissRequest = { themeOpen = false },
            title = { Text("خلفية القراءة") },
            text = {
                Column {
                    Text(
                        "اختار لون مريح لعينك — بيتحفظ لكل الروابط ولما تفتح القارئ تاني.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    for (t in ReaderThemes.all) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { settings.setLinkReaderTheme(t.id) }
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(t.bg))
                                    .border(1.dp, Color(0x40000000), RoundedCornerShape(6.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                t.label + (if (settings.linkReaderTheme == t.id) " ✓" else ""),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { themeOpen = false }) { Text("تم") }
            }
        )
    }

    val readerTheme = ReaderThemes.byId(settings.linkReaderTheme)
    val dark = readerTheme.dark
    val bg = Color(readerTheme.bg)
    val fg = Color(readerTheme.fg)
    val muted = Color(readerTheme.muted)
    val paras = remember(body) { readerParagraphs(body) }

    // ٥٫٣٣: بحث جوه المقال (من قايمة التحديد «بحث» أو من خانة البحث)
    val findMatches = remember(body, findQ, paras) {
        val q = findQ.trim()
        if (q.isEmpty()) emptyList()
        else paras.mapIndexedNotNull { i, p ->
            if (body.substring(p.start, p.end).contains(q, ignoreCase = true)) i else null
        }
    }

    fun scrollToPara(idx: Int) {
        val l = layResult ?: return
        val p = paras.getOrNull(idx) ?: return
        val line = l.getLineForOffset(p.start.coerceIn(0, body.length))
        val y = (l.getLineTop(line) + topPadPx - jumpPadPx).toInt().coerceAtLeast(0)
        scope.launch { runCatching { bodyScroll.animateScrollTo(y) } }
    }

    fun jumpFind(delta: Int) {
        val q = findQ.trim()
        if (q.isEmpty() || findMatches.isEmpty()) return
        val n = ((findIdx + delta) % findMatches.size + findMatches.size) % findMatches.size
        findIdx = n
        scrollToPara(findMatches[n])
    }

    LaunchedEffect(findMatches, findOpen) {
        if (findOpen && findMatches.isNotEmpty()) {
            runCatching { scrollToPara(findMatches[findIdx.coerceIn(0, findMatches.size - 1)]) }
        }
    }

    Column(Modifier.fillMaxSize().background(bg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                settings.click()
                onBack()
            }) { Text("◀ رجوع", color = fg) }
            Column(Modifier.weight(1f)) {
                Text(
                    title.ifBlank { LinkUtil.domainOf(url) },
                    color = fg,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    LinkUtil.domainOf(url),
                    color = muted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            TextButton(onClick = { themeOpen = true }) { Text("🎨", color = fg) }
            TextButton(onClick = { barsOpen = !barsOpen }) { Text(if (barsOpen) "▴" else "▾", color = fg) }
            TextButton(onClick = { tick++ }) { Text("↻", color = fg) }
        }

        if (barsOpen) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(enabled = body.isNotBlank(), onClick = { LinkActions.openInBrowser(context, url) }) {
                    Text("🌐 افتح في المتصفح", color = fg)
                }
                // ٥٫٣٣: نسخ نص المقال كله بكلمة «تم النسخ ✓»
                TextButton(enabled = body.isNotBlank(), onClick = {
                    settings.click()
                    if (body.isNotBlank()) V533.copyAll(context, body)
                }) {
                    Text("📋 نسخ الكل", color = if (body.isNotBlank()) fg else muted)
                }
                TextButton(enabled = body.isNotBlank(), onClick = { showTts = true }) {
                    Text("🔊 اقرأ بصوت", color = if (body.isNotBlank()) fg else muted)
                }
                TextButton(enabled = body.isNotBlank(), onClick = { saveAsNote() }) {
                    Text("📝 احفظ النص كملاحظة", color = if (body.isNotBlank()) fg else muted)
                }
                if (settings.linkEditText) {
                    TextButton(enabled = body.isNotBlank(), onClick = {
                        editBuf = body
                        clearSel()
                        editing = true
                    }) {
                        Text("✏️ تعديل النص", color = if (body.isNotBlank()) fg else muted)
                    }
                }
                TextButton(onClick = { settings.setLinkFont(settings.linkFont - 1f) }) {
                    Text("A−", color = fg)
                }
                TextButton(onClick = { settings.setLinkFont(settings.linkFont + 1f) }) {
                    Text("A+", color = fg)
                }
            }
        }

        if (findOpen) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = findQ,
                    textStyle = dirTextStyle(findQ),
                    onValueChange = {
                        findQ = it
                        findIdx = 0
                    },
                    label = { Text("ابحث في المقال") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).keepInViewOnFocus()
                )
                Text(
                    if (findMatches.isEmpty()) "٠/٠" else "${findIdx + 1}/${findMatches.size}",
                    color = muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                TextButton(onClick = { jumpFind(-1) }) { Text("▲", color = fg) }
                TextButton(onClick = { jumpFind(1) }) { Text("▼", color = fg) }
                TextButton(onClick = {
                    findOpen = false
                    findQ = ""
                }) { Text("✕", color = fg) }
            }
        }

        if (loading && body.isBlank()) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(10.dp))
                Text("بجيب الصفحة…", color = muted)
            }
        } else if (editing) {
            Column(Modifier.fillMaxSize().background(bg)) {
                BasicTextField(
                    value = editBuf,
                    onValueChange = { editBuf = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .keepInViewOnFocus(),
                    textStyle = TextStyle(
                        color = fg,
                        fontSize = settings.linkFont.sp,
                        lineHeight = (settings.linkFont * 1.6f).sp
                    ),
                    cursorBrush = SolidColor(fg)
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { saveEdit() }) { Text("حفظ التعديل") }
                    TextButton(onClick = { editBuf = original }) { Text("رجّع الأصل") }
                    TextButton(onClick = { editing = false }) { Text("إلغاء") }
                }
                Text(
                    "التعديل بيتحفظ كنسختك الشخصية للرابط — لما تفتحه تاني في وضع القراءة هتلاقيها، والأصل في المتصفح يفضل زي ما هو.",
                    color = muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                )
            }
        } else if (body.isBlank()) {
            Column(
                Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    error ?: "مفيش نص مقروء في الصفحة",
                    color = fg,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { LinkActions.openInBrowser(context, url) }) {
                    Text("افتح في المتصفح")
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { tick++ }) { Text("↻ جرّب تاني") }
            }
        } else {
            Text(
                if (edited.isNotBlank())
                    "✏️ بتشوف نسختك المعدّلة • دوس مطوّلاً على كلمة واسحب المقبضين لتحديد أي جزء"
                else
                    "دوس مطوّلاً على أي كلمة واسحب المقبضين لتحديد أي جزء • الدوس على التظليل يغيّره أو يشيله",
                color = muted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            )
            Column(Modifier.fillMaxWidth().weight(1f)) {
                val dir = remember(body) { if (readerMostlyArabic(body)) LayoutDirection.Rtl else LayoutDirection.Ltr }
                val hlTransform = remember(body, highlights, dark) {
                    VisualTransformation { text ->
                        val ann = buildAnnotatedString {
                            append(text.text)
                            for (h in highlights) {
                                val s = h.start.coerceIn(0, text.length)
                                val e = h.end.coerceIn(0, text.length)
                                if (e > s) addStyle(SpanStyle(background = Color(LinkHighlights.color(h.color))), s, e)
                            }
                        }
                        TransformedText(ann, OffsetMapping.Identity)
                    }
                }
                // 5.26.2: تمرير تلقائي للقراءة — أول ما الجملة اللي بتتقرا تقرب من آخر الشاشة بسطر، الصفحة تنزل لوحده.
                LaunchedEffect(spoken, settings.readerAutoScroll, paras, body) {
                    val m = spoken ?: return@LaunchedEffect
                    if (!settings.readerAutoScroll || paras.isEmpty()) return@LaunchedEffect
                    val l = layResult ?: return@LaunchedEffect
                    val idx = paras.indexOfFirst { m.first >= it.start && m.first <= it.end }
                    if (idx < 0) return@LaunchedEffect
                    val vh = viewportH
                    if (vh <= 0) return@LaunchedEffect
                    val line = l.getLineForOffset(m.first.coerceIn(0, body.length))
                    val lineH = (l.getLineBottom(line) - l.getLineTop(line)).coerceAtLeast(1f)
                    val estY = (l.getLineTop(line) + topPadPx).toInt()
                    val cur = bodyScroll.value
                    val remaining = cur + vh - estY
                    when {
                        remaining in 0 until (lineH * 2f).toInt() -> scope.launch {
                            runCatching {
                                bodyScroll.animateScrollTo(
                                    (estY + (lineH * 1.6f).toInt() - vh + (lineH * 0.5f).toInt()).coerceAtLeast(0)
                                )
                            }
                        }
                        estY < cur -> scope.launch {
                            runCatching { bodyScroll.animateScrollTo((estY - vh / 4).coerceAtLeast(0)) }
                        }
                    }
                }
                // 5.35.1: نص المقال كله في حقل قراءة واحد — تحديد متواصل بمقبضَي بداية ونهاية زي قارئ الملاحظة
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .onSizeChanged { viewportH = it.height }
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides dir) {
                        BasicTextField(
                            value = tfv,
                            onValueChange = { nv ->
                                if (nv.text == tfv.text) {
                                    val oldSel = tfv.selection
                                    tfv = nv
                                    val ns = nv.selection
                                    if (ns.collapsed && oldSel != ns && oldSel.collapsed) {
                                        val off = ns.start.coerceIn(0, body.length)
                                        val hit = highlights.firstOrNull { off > it.start && off < it.end }
                                        if (hit != null) tapHl = hit
                                    }
                                }
                            },
                            readOnly = true,
                            textStyle = TextStyle(
                                color = fg,
                                fontSize = settings.linkFont.sp,
                                lineHeight = (settings.linkFont * 1.65f).sp,
                                textAlign = TextAlign.Start
                            ),
                            cursorBrush = SolidColor(Color.Transparent),
                            visualTransformation = hlTransform,
                            onTextLayout = { layResult = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(bodyScroll)
                                .padding(top = 8.dp, bottom = 12.dp)
                        )
                    }
                }
                val curSel = sel
                if (curSel != null && curSel.end > curSel.start) {
                    // ٥٫٣٣: قايمة تحديد عربية — نسخ الكل، نسخ، ترجم، اقرأ بصوت، بحث + ألوان التظليل
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = {
                                settings.click()
                                V533.copyAll(context, body)
                                clearSel()
                            }) { Text("📋 نسخ الكل", fontSize = 12.sp, color = fg) }
                            TextButton(onClick = {
                                settings.click()
                                val s = curSel.start.coerceIn(0, body.length)
                                val e = curSel.end.coerceIn(0, body.length)
                                if (e > s) V533.copyAll(context, body.substring(s, e))
                                clearSel()
                            }) { Text("📋 نسخ", fontSize = 12.sp, color = fg) }
                            TextButton(onClick = {
                                settings.click()
                                if (!settings.translateEnabled) {
                                    ToastCompat.show(context, "الترجمة مقفولة من الإعدادات")
                                } else {
                                    val s = curSel.start.coerceIn(0, body.length)
                                    val e = curSel.end.coerceIn(0, body.length)
                                    if (e > s) trText = body.substring(s, e)
                                }
                                clearSel()
                            }) { Text("🌐 ترجم", fontSize = 12.sp, color = fg) }
                            TextButton(onClick = {
                                settings.click()
                                val s = curSel.start.coerceIn(0, body.length)
                                val e = curSel.end.coerceIn(0, body.length)
                                if (e > s) selTts = body.substring(s, e)
                                clearSel()
                            }) { Text("🔊 اقرأ بصوت", fontSize = 12.sp, color = fg) }
                            TextButton(onClick = {
                                settings.click()
                                val s = curSel.start.coerceIn(0, body.length)
                                val e = curSel.end.coerceIn(0, body.length)
                                val t = if (e > s) body.substring(s, e).trim() else ""
                                findOpen = true
                                findQ = t.take(80)
                                findIdx = 0
                                clearSel()
                            }) { Text("🔍 بحث", fontSize = 12.sp, color = fg) }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (id in LinkHighlights.ids) {
                                TextButton(onClick = {
                                    val s = curSel.start.coerceIn(0, body.length)
                                    val e = curSel.end.coerceIn(0, body.length)
                                    if (e > s) persistHighlights(highlights.filterNot { it.start < e && it.end > s } + LinkHighlight(s, e, id))
                                    clearSel()
                                }) { Text(LinkHighlights.label(id), fontSize = 12.sp) }
                            }
                            val existing = highlights.firstOrNull { it.start < curSel.end && it.end > curSel.start }
                            if (existing != null) {
                                TextButton(onClick = {
                                    persistHighlights(
                                        highlights.filterNot { it.start == existing.start && it.end == existing.end }
                                    )
                                    clearSel()
                                }) { Text("إزالة التظليل", fontSize = 12.sp) }
                            }
                            TextButton(onClick = { clearSel() }) { Text("إلغاء", fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
    }

    if (showTts) {
        ReadAloudDialog(
            text = body,
            title = "اقرأ الرابط",
            onClose = {
                showTts = false
                spoken = null
            },
            onMark = { spoken = it }
        )
    }

    // ٥٫٣٣: قراءة النص المحدد بس بصوت
    val ttsSel = selTts
    if (ttsSel != null) {
        ReadAloudDialog(
            text = ttsSel,
            title = "اقرأ بصوت",
            onClose = { selTts = null }
        )
    }

    // ٥٫٣٣: ترجمة النص المحدد (أوفلاين ML Kit + أونلاين جوجل حسب الإعداد)
    val trSel = trText
    if (trSel != null) {
        Tr27Dialog(
            sourceText = trSel,
            initialFrom = Tr27.resolveFrom(trSel, settings),
            onClose = { trText = null }
        )
    }

    val hl = tapHl
    if (hl != null) {
        AlertDialog(
            onDismissRequest = { tapHl = null },
            title = { Text("التظليل") },
            text = {
                Column {
                    Text("غيّر اللون أو شيل التظليل", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (id in LinkHighlights.ids) {
                            TextButton(onClick = {
                                val nh = highlights.map {
                                    if (it.start == hl.start && it.end == hl.end) it.copy(color = id) else it
                                }
                                persistHighlights(nh)
                                tapHl = null
                            }) { Text(LinkHighlights.label(id)) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    persistHighlights(highlights.filterNot { it.start == hl.start && it.end == hl.end })
                    tapHl = null
                }) { Text("إزالة التظليل") }
            },
            dismissButton = {
                TextButton(onClick = { tapHl = null }) { Text("إلغاء") }
            }
        )
    }
}

/** ٥٫٢٦: أداة «وضع القراءة» من برّه: تلصق رابط أو تفتحه من الحافظة أو من آخر الروابط. */
@Composable
fun LinkReaderToolPane(onClose: () -> Unit = {}) {
    val context = LocalContext.current
    var urlText by remember { mutableStateOf("") }
    var reading by remember { mutableStateOf<String?>(null) }
    var links by remember { mutableStateOf<List<SavedLink>>(emptyList()) }

    LaunchedEffect(Unit) {
        links = withContext(Dispatchers.IO) {
            runCatching { Links.all(context) }.getOrDefault(emptyList())
        }.sortedByDescending { it.date }
    }

    val cur = reading
    if (cur != null) {
        LinkReaderView(url = cur, onBack = { reading = null })
        return
    }

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        OutlinedTextField(
            value = urlText,
            textStyle = dirTextStyle(urlText),
            onValueChange = { urlText = it },
            label = { Text("الرابط") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(onClick = {
                val u = LinkUtil.normUrl(urlText)
                if (u == null) ToastCompat.show(context, "الرابط مش صحيح") else {
                    urlText = ""
                    reading = u
                }
            }) { Text("اقرأ") }
            TextButton(onClick = {
                val u = LinkUtil.clipboardUrl(context)
                if (u == null) ToastCompat.show(context, "مفيش رابط في الحافظة") else {
                    urlText = ""
                    reading = u
                }
            }) { Text("من الحافظة") }
        }
        Text(
            "آخر الروابط",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(links, key = { it.id }) { l ->
                Card(
                    Modifier.fillMaxWidth().clickable { reading = l.url },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            if (l.title.isBlank() || l.title == l.url) l.domain else l.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(l.domain, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/** ٥٫٢٦: تحويل نص الصفحة لفقرات مع الحفاظ على ألوان التظليل جوه الملاحظة. */
private fun paragraphsToBlocks(text: String, highlights: List<LinkHighlight>): List<Block> {
    val out = ArrayList<Block>()
    val sep = Regex("\\n\\s*\\n")
    val ranges = ArrayList<IntRange>()
    var last = 0
    for (m in sep.findAll(text)) {
        if (m.range.first > last) ranges.add(last until m.range.first)
        last = m.range.last + 1
    }
    if (last < text.length) ranges.add(last until text.length)
    for (r in ranges) {
        val raw = text.substring(r.first, r.last + 1)
        val lead = raw.indexOfFirst { !it.isWhitespace() }
        if (lead < 0) continue
        val tail = raw.indexOfLast { !it.isWhitespace() }
        val ps = r.first + lead
        val pe = r.first + tail + 1
        val para = text.substring(ps, pe)
        val overlaps = highlights.filter { it.end > ps && it.start < pe }.sortedBy { it.start }
        if (overlaps.isEmpty()) {
            out.add(Block(spans = listOf(Span(para))))
            continue
        }
        val segs = ArrayList<Span>()
        var cursor = ps
        for (h in overlaps) {
            val hs = h.start.coerceAtLeast(ps)
            val he = h.end.coerceAtMost(pe)
            if (he <= cursor) continue
            if (hs > cursor) segs.add(Span(text.substring(cursor, hs)))
            val from = hs.coerceAtLeast(cursor)
            if (he > from) segs.add(Span(text.substring(from, he), highlight = LinkHighlights.color(h.color)))
            cursor = he
        }
        if (cursor < pe) segs.add(Span(text.substring(cursor, pe)))
        out.add(Block(spans = if (segs.isEmpty()) listOf(Span(para)) else segs))
    }
    return out
}
