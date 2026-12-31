package com.daftari.app

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.launch

/** شكل صفحة وضع القراءة: خلفية + لون النص. */
private data class ReaderSkin(
    val id: String,
    val label: String,
    val bg: Color,
    val fg: Color,
    val muted: Color
)

private val readerSkins: List<ReaderSkin> = listOf(
    ReaderSkin("white", "أبيض", Color(0xFFFFFFFF), Color(0xFF1B1B1B), Color(0xFF6F6F6F)),
    ReaderSkin("cream", "كريمي", Color(0xFFFBF3E4), Color(0xFF3A3221), Color(0xFF7A6B4D)),
    ReaderSkin("gray", "رمادي", Color(0xFFE7E9EC), Color(0xFF22262A), Color(0xFF5F666B)),
    ReaderSkin("dark", "داكن", Color(0xFF12141A), Color(0xFFECECEC), Color(0xFF9AA0A6))
)

/** خط عربي عادي واضح + ارتفاع سطر مريح. */
private val readerFont = FontFamily.SansSerif

private fun readerAlign(a: BlockAlign): TextAlign = when (a) {
    BlockAlign.CENTER -> TextAlign.Center
    BlockAlign.END -> TextAlign.End
    else -> TextAlign.Start
}

/**
 * وضع القارئ: نص الملاحظة في صفحة نظيفة، خط النظام Sans، ارتفاع سطر ١٫٩،
 * شريط تحكم نحيف فوق، ملء شاشة حقيقي، وبحث جوه الملاحظة.
 */
@Composable
fun ReaderScreenLegacy(doc: Doc, onClose: () -> Unit, initialQuery: String? = null) {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val listState = rememberLazyListState()
    val bodyScroll = rememberScrollState()

    val sp = remember {
        context.getSharedPreferences("daftari_settings", android.content.Context.MODE_PRIVATE)
    }

    var sizeSp by remember { mutableStateOf(sp.getFloat("reader_font", 20f).coerceIn(14f, 46f)) }
    var lineFactor by remember { mutableStateOf(sp.getFloat("reader_line", 1.9f).coerceIn(1.3f, 2.6f)) }
    var skinId by remember { mutableStateOf(sp.getString("reader_bg", "white") ?: "white") }
    var fullscreen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(initialQuery ?: "") }
    var hitIndex by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(!initialQuery.isNullOrBlank()) }
    var skinsOpen by remember { mutableStateOf(false) }
    var readAloudOpen by remember { mutableStateOf(false) }
    var trText by remember { mutableStateOf<String?>(null) }
    var selReadText by remember { mutableStateOf<String?>(null) }
    var selTrText by remember { mutableStateOf<String?>(null) }

    val skin = readerSkins.firstOrNull { it.id == skinId } ?: readerSkins[0]
    val hits = remember(doc.id, doc.updatedAt, query) { NoteSearch.hits(doc.blocks, query) }
    val chunks = remember(doc.id, doc.updatedAt, query) { build537ReaderChunks(doc, hits) }

    // ٥٫٣٣: شريط التحديد العربي — نسخ الكل للنص كله، والبحث جوه الملاحظة
    DisposableEffect(doc.id) {
        V533Sel.selectionText = { "" }
        V533Sel.copyAll = { V533.copyAll(context, doc.plainText) }
        V533Sel.onSearch = { t ->
            query = t.trim().take(60)
            hitIndex = 0
            searching = true
        }
        onDispose { V533Sel.clearHost() }
    }

    fun setSize(v: Float) {
        sizeSp = v.coerceIn(14f, 46f)
        sp.edit().putFloat("reader_font", sizeSp).apply()
    }

    fun setSkin(id: String) {
        skinId = id
        sp.edit().putString("reader_bg", id).apply()
    }

    fun setBars(hidden: Boolean) {
        val window = (context as? Activity)?.window ?: return
        val controller = WindowCompat.getInsetsController(window, view)
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun goTo(delta: Int) {
        if (hits.isEmpty()) return
        val next = ((hitIndex + delta) % hits.size + hits.size) % hits.size
        hitIndex = next
        val target = hits[next].blockIndex.coerceIn(0, (doc.blocks.size - 1).coerceAtLeast(0))
        val ci = chunks.indexOfFirst { it is R537Chunk.Txt && target >= it.chunk.blockStart && target <= it.chunk.blockEnd }
        val idx = if (ci >= 0) ci else 0
        scope.launch { listState.animateScrollToItem(idx + 1) }
    }

    LaunchedEffect(fullscreen) {
        UiChrome.immersive = fullscreen
        setBars(fullscreen)
    }

    DisposableEffect(Unit) {
        onDispose {
            UiChrome.immersive = false
            setBars(false)
        }
    }

    Surface(Modifier.fillMaxSize(), color = skin.bg) {
        Column(Modifier.fillMaxSize()) {

            if (!fullscreen) {
                // شريط تحكم نحيف فوق الصفحة (مش فوق النص)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(skin.bg)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        settings.click()
                        onClose()
                    }) { Text("‹", color = skin.fg, fontSize = 18.sp) }

                    TextButton(onClick = {
                        settings.click()
                        setSize(sizeSp - 2f)
                    }) { Text("A−", color = skin.fg) }
                    Text(
                        sizeSp.toInt().toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.muted
                    )
                    TextButton(onClick = {
                        settings.click()
                        setSize(sizeSp + 2f)
                    }) { Text("A+", color = skin.fg) }

                    Box {
                        TextButton(onClick = {
                            settings.click()
                            skinsOpen = true
                        }) { Text("🎨", color = skin.fg) }
                        DropdownMenu(
                            expanded = skinsOpen,
                            onDismissRequest = { skinsOpen = false }
                        ) {
                            readerSkins.forEach { s ->
                                DropdownMenuItem(
                                    text = {
                                        Text(if (s.id == skinId) "✓ " + s.label else s.label)
                                    },
                                    onClick = {
                                        setSkin(s.id)
                                        skinsOpen = false
                                    }
                                )
                            }
                        }
                    }

                    TextButton(onClick = {
                        settings.click()
                        searching = !searching
                        if (!searching) query = ""
                    }) { Text("🔍", color = skin.fg) }

                    // ٥٫٣٣: نسخ كل نص الملاحظة
                    TextButton(onClick = {
                        settings.click()
                        V533.copyAll(context, doc.plainText)
                    }) { Text("📋", color = skin.fg) }

                    Spacer(Modifier.weight(1f))

                    TextButton(onClick = {
                        settings.click()
                        readAloudOpen = true
                    }) { Text("🔊 اقرأ", color = skin.fg) }

                    if (query.isNotBlank()) {
                        Text(
                            if (hits.isEmpty()) "٠/٠" else "${hitIndex + 1}/${hits.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.muted
                        )
                        TextButton(onClick = { goTo(-1) }) { Text("▲", color = skin.fg) }
                        TextButton(onClick = { goTo(1) }) { Text("▼", color = skin.fg) }
                    }

                    TextButton(onClick = {
                        settings.click()
                        fullscreen = true
                    }) { Text("⛶", color = skin.fg, fontSize = 18.sp) }
                }

                if (searching) {
                    OutlinedTextField(
                        value = query,
                        textStyle = dirTextStyle(query),
                        onValueChange = {
                            query = it
                            hitIndex = 0
                        },
                        label = { Text("ابحث جوه الملاحظة") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.keepInViewOnFocus()
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                    )
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(skin.muted.copy(alpha = 0.3f))
                )
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "اضغط على النص عشان ترجّع الشرايط",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.muted,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        settings.click()
                        fullscreen = false
                    }) { Text("⤡ رجوع", color = skin.fg) }
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clickable(enabled = fullscreen) {
                        settings.click()
                        fullscreen = false
                    }
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 180.dp)
                ) {
                    item {
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                doc.displayTitle,
                                fontSize = (sizeSp + 8f).sp,
                                lineHeight = ((sizeSp + 8f) * 1.5f).sp,
                                fontFamily = readerFont,
                                fontWeight = FontWeight.Bold,
                                color = skin.fg
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                Tools.stamp(doc.updatedAt) + " • " + doc.wordCount + " كلمة",
                                fontSize = 12.sp,
                                lineHeight = (12f * 1.4f).sp,
                                fontFamily = readerFont,
                                color = skin.muted
                            )
                            Spacer(Modifier.height(14.dp))
                        }
                    }
                    itemsIndexed(chunks) { _, ch ->
                        when (ch) {
                            is R537Chunk.Txt -> Reader537TextChunk537(
                                chunk = ch.chunk,
                                sizeSp = sizeSp,
                                lineFactor = lineFactor,
                                fg = skin.fg,
                                muted = skin.muted,
                                onTranslate = { t -> selTrText = t },
                                onRead = { t -> selReadText = t },
                                onSearch = { t ->
                                    query = t.trim().take(60)
                                    hitIndex = 0
                                    searching = true
                                }
                            )
                            is R537Chunk.Img -> {
                                val block = ch.block
                                val bmp = remember(block.annotatedPath, block.imagePath) {
                                    Images.loadFor(block, 1400)
                                }
                                if (bmp != null) {
                                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                        androidx.compose.foundation.Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = block.imageName,
                                            modifier = Modifier.fillMaxWidth(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.FillWidth
                                        )
                                        if (block.annotatedPath.isNotBlank()) {
                                            Text(
                                                "✍ عليها كتابة/رسم",
                                                fontSize = (sizeSp - 6f).sp,
                                                color = skin.muted
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        "🖼 " + block.imageName.ifBlank { "صورة" },
                                        fontSize = (sizeSp - 4f).sp,
                                        color = skin.muted,
                                        modifier = Modifier.padding(vertical = 6.dp)
                                    )
                                }
                            }
                            is R537Chunk.Draw -> {
                                val block = ch.block
                                val strokes = remember(block.inkData) { Ink.parse(block.inkData) }
                                val aspect = remember(block.inkData) { Ink.aspectOf(block.inkData) }
                                androidx.compose.foundation.Canvas(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(180.dp)
                                        .padding(vertical = 8.dp)
                                ) {
                                    drawInkCropped(strokes, 4f, aspect)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (readAloudOpen) {
        ReadAloudDialog(
            text = doc.plainText,
            title = "اقرأ الملاحظة",
            onClose = { readAloudOpen = false }
        )
    }
    val selRead = selReadText
    if (selRead != null) {
        ReadAloudDialog(
            text = selRead,
            title = "اقرأ التحديد",
            onClose = { selReadText = null }
        )
    }
    val selTr = selTrText
    if (selTr != null && settings.translateEnabled) {
        Tr27Dialog(
            sourceText = selTr,
            initialFrom = Tr27.resolveFrom(selTr, settings),
            onClose = { selTrText = null }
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
private fun ReaderBlockView(
    block: Block,
    index: Int,
    blocks: List<Block>,
    sizeSp: Float,
    lineFactor: Float,
    skinFg: Color,
    skinMuted: Color,
    query: String,
    hits: List<NoteSearch.Hit>,
    onTranslate: ((String) -> Unit)? = null
) {
    val ranges = NoteSearch.rangesIn(hits, index)
    val lineHeight = (sizeSp * lineFactor).sp

    var number = 0
    if (block.type == BlockType.NUMBERED) {
        for (i in 0..index) {
            if (blocks.getOrNull(i)?.type == BlockType.NUMBERED) number++ else number = 0
        }
    }

    when (block.type) {
        BlockType.HEADING -> ReaderTextWithLinks(
            annotated = NoteSearch.highlighted(block.spans, sizeSp + 4f, ranges),
            sizeSp = sizeSp + 4f,
            lineFactor = 1.6f,
            color = skinFg,
            bold = true,
            textAlign = readerAlign(block.align),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 8.dp), onTranslate = onTranslate )

        BlockType.BULLET -> Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                "•",
                fontSize = sizeSp.sp,
                lineHeight = lineHeight,
                fontFamily = readerFont,
                color = skinFg,
                modifier = Modifier.padding(end = 8.dp)
            )
            ReaderTextWithLinks(
                annotated = NoteSearch.highlighted(block.spans, sizeSp, ranges),
                sizeSp = sizeSp,
                lineFactor = lineFactor,
                color = skinFg,
                modifier = Modifier.weight(1f), onTranslate = onTranslate )
        }

        BlockType.NUMBERED -> Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                "$number.",
                fontSize = sizeSp.sp,
                lineHeight = lineHeight,
                fontFamily = readerFont,
                color = skinFg,
                modifier = Modifier.padding(end = 8.dp)
            )
            ReaderTextWithLinks(
                annotated = NoteSearch.highlighted(block.spans, sizeSp, ranges),
                sizeSp = sizeSp,
                lineFactor = lineFactor,
                color = skinFg,
                modifier = Modifier.weight(1f), onTranslate = onTranslate )
        }

        BlockType.CHECK -> Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top
        ) {
            Text(
                if (block.checked) "☑" else "☐",
                fontSize = sizeSp.sp,
                lineHeight = lineHeight,
                fontFamily = readerFont,
                color = skinFg,
                modifier = Modifier.padding(end = 8.dp)
            )
            ReaderTextWithLinks(
                annotated = NoteSearch.highlighted(block.spans, sizeSp, ranges),
                sizeSp = sizeSp,
                lineFactor = lineFactor,
                color = if (block.checked) skinMuted else skinFg,
                strike = block.checked,
                modifier = Modifier.weight(1f), onTranslate = onTranslate )
        }

        BlockType.IMAGE -> {
            val bmp = remember(block.annotatedPath, block.imagePath) {
                Images.loadFor(block, 1400)
            }
            if (bmp != null) {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = block.imageName,
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = androidx.compose.ui.layout.ContentScale.FillWidth
                    )
                    if (block.annotatedPath.isNotBlank()) {
                        Text(
                            "✍ عليها كتابة/رسم",
                            fontSize = (sizeSp - 6f).sp,
                            color = skinMuted
                        )
                    }
                }
            } else {
                Text(
                    "🖼 " + block.imageName.ifBlank { "صورة" },
                    fontSize = (sizeSp - 4f).sp,
                    lineHeight = lineHeight,
                    fontFamily = readerFont,
                    color = skinMuted,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
        }

        BlockType.INK -> {
            val strokes = remember(block.inkData) { Ink.parse(block.inkData) }
            val aspect = remember(block.inkData) { Ink.aspectOf(block.inkData) }
            androidx.compose.foundation.Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .padding(vertical = 8.dp)
            ) {
                drawInkCropped(strokes, 4f, aspect)
            }
        }

        BlockType.ANCHOR -> Text(
            "⏱ علامة عند " + Tools.duration(block.anchorOffsetMs),
            fontSize = (sizeSp - 4f).sp,
            lineHeight = lineHeight,
            fontFamily = readerFont,
            color = skinMuted,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        BlockType.PDF -> Text(
            "📄 " + block.pdfName.ifBlank { "ملف PDF" },
            fontSize = (sizeSp - 4f).sp,
            lineHeight = lineHeight,
            fontFamily = readerFont,
            color = skinMuted,
            modifier = Modifier.padding(vertical = 6.dp)
        )

        BlockType.AUDIO -> Text(
            "🎙 " + block.audioName.ifBlank { "تسجيل صوتي" },
            fontSize = (sizeSp - 4f).sp,
            lineHeight = lineHeight,
            fontFamily = readerFont,
            color = skinMuted,
            modifier = Modifier.padding(vertical = 6.dp)
        )

        BlockType.TABLE -> Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            for (row in block.rows) {
                Text(
                    row.joinToString("  |  ") { it.trim() },
                    fontSize = (sizeSp - 3f).sp,
                    lineHeight = ((sizeSp - 3f) * 1.7f).sp,
                    fontFamily = readerFont,
                    color = skinFg,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }

        BlockType.PARAGRAPH -> ReaderTextWithLinks(
            annotated = NoteSearch.highlighted(block.spans, sizeSp, ranges),
            sizeSp = sizeSp,
            lineFactor = lineFactor,
            color = skinFg,
            textAlign = readerAlign(block.align),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp), onTranslate = onTranslate )
    }
}


/** ٥٫٣٧: تقسيم نص الملاحظة لكتل: نص متواصل (كل الفقرات في حقل واحد) + صور + رسومات. */
data class R537Mark(val start: Int, val end: Int, val kind: String)
data class R537HitRange(val start: Int, val end: Int)
data class R537TextChunk(
    val text: String,
    val marks: List<R537Mark>,
    val hits: List<R537HitRange>,
    val blockStart: Int,
    val blockEnd: Int
)

sealed class R537Chunk {
    data class Txt(val chunk: R537TextChunk) : R537Chunk()
    data class Img(val block: Block) : R537Chunk()
    data class Draw(val block: Block) : R537Chunk()
}

private fun r537IsArabic(s: String): Boolean {
    var ar = 0
    var other = 0
    for (c in s) {
        if (c in '\u0600'..'\u06FF') ar++ else if (c.isLetter()) other++
    }
    return ar >= other
}

private fun build537ReaderChunks(doc: Doc, hits: List<NoteSearch.Hit>): List<R537Chunk> {
    val out = ArrayList<R537Chunk>()
    val sb = StringBuilder()
    val marks = ArrayList<R537Mark>()
    val hr = ArrayList<R537HitRange>()
    var numbered = 0
    var firstBlock = -1
    var lastBlock = -1
    fun flush() {
        if (sb.isNotEmpty()) {
            out.add(
                R537Chunk.Txt(
                    R537TextChunk(
                        text = sb.toString().trimEnd('\n'),
                        marks = marks.toList(),
                        hits = hr.toList(),
                        blockStart = if (firstBlock < 0) 0 else firstBlock,
                        blockEnd = if (lastBlock < 0) 0 else lastBlock
                    )
                )
            )
            sb.setLength(0)
            marks.clear()
            hr.clear()
            firstBlock = -1
            lastBlock = -1
        }
    }
    doc.blocks.forEachIndexed { idx, b ->
        when (b.type) {
            BlockType.IMAGE -> {
                flush()
                out.add(R537Chunk.Img(b))
            }
            BlockType.INK -> {
                flush()
                out.add(R537Chunk.Draw(b))
            }
            else -> {
                if (firstBlock < 0) firstBlock = idx
                lastBlock = idx
                val prefix = when (b.type) {
                    BlockType.BULLET -> "• "
                    BlockType.NUMBERED -> {
                        numbered++
                        "$numbered. "
                    }
                    BlockType.CHECK -> if (b.checked) "☑ " else "☐ "
                    else -> ""
                }
                if (b.type != BlockType.NUMBERED) numbered = 0
                val start = sb.length
                sb.append(prefix)
                val bodyStart = sb.length
                val txt = when (b.type) {
                    BlockType.TABLE -> b.rows.joinToString("\n") { row -> row.joinToString("  |  ") { it.trim() } }
                    BlockType.ANCHOR -> "⏱ علامة عند " + Tools.duration(b.anchorOffsetMs)
                    BlockType.PDF -> "📄 " + b.pdfName.ifBlank { "ملف PDF" }
                    BlockType.AUDIO -> "🎙 " + b.audioName.ifBlank { "تسجيل صوتي" }
                    else -> b.text
                }
                sb.append(txt)
                val end = sb.length
                when (b.type) {
                    BlockType.HEADING -> marks.add(R537Mark(bodyStart, end, "heading"))
                    BlockType.CHECK -> if (b.checked) marks.add(R537Mark(bodyStart, end, "strike"))
                    BlockType.ANCHOR, BlockType.PDF, BlockType.AUDIO -> marks.add(R537Mark(start, end, "muted"))
                    else -> {}
                }
                for (h in hits) {
                    if (h.blockIndex != idx) continue
                    val hs = (bodyStart + h.start).coerceIn(bodyStart, end)
                    val he = (bodyStart + h.end).coerceIn(hs, end)
                    if (he > hs) hr.add(R537HitRange(hs, he))
                }
                sb.append('\n')
                if (b.type == BlockType.HEADING) sb.append('\n')
                sb.append('\n')
            }
        }
    }
    flush()
    return out
}

@Composable
private fun Reader537TextChunk537(
    chunk: R537TextChunk,
    sizeSp: Float,
    lineFactor: Float,
    fg: Color,
    muted: Color,
    onTranslate: (String) -> Unit,
    onRead: (String) -> Unit,
    onSearch: (String) -> Unit
) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    var tfv by remember(chunk.text) { mutableStateOf(TextFieldValue(chunk.text)) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    fun clearSel() {
        if (!tfv.selection.collapsed) {
            val idx = tfv.selection.end.coerceIn(0, tfv.text.length)
            tfv = tfv.copy(selection = TextRange(idx))
        }
    }
    val sel = tfv.selection.takeIf { !it.collapsed && chunk.text.isNotEmpty() }
    val vt = remember(chunk, sizeSp, fg, muted) {
        VisualTransformation { text ->
            val ann = buildAnnotatedString {
                append(text.text)
                val len = text.length
                for (m in chunk.marks) {
                    val a = m.start.coerceIn(0, len)
                    val z = m.end.coerceIn(a, len)
                    if (z <= a) continue
                    when (m.kind) {
                        "heading" -> addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = (sizeSp + 4f).sp), a, z)
                        "strike" -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = muted), a, z)
                        "muted" -> addStyle(SpanStyle(color = muted, fontSize = (sizeSp - 4f).sp), a, z)
                    }
                }
                for (h in chunk.hits) {
                    val a = h.start.coerceIn(0, len)
                    val z = h.end.coerceIn(a, len)
                    if (z > a) addStyle(SpanStyle(background = Color(0x66FFD54F)), a, z)
                }
                for (r in LinkUtil.urlRanges(text.text)) {
                    val a = r.first.coerceIn(0, len)
                    val z = (r.last + 1).coerceIn(a, len)
                    if (z > a) addStyle(
                        SpanStyle(color = Color(0xFF58A6FF), textDecoration = TextDecoration.Underline),
                        a, z
                    )
                }
            }
            TransformedText(ann, OffsetMapping.Identity)
        }
    }
    val dir = remember(chunk.text) { if (r537IsArabic(chunk.text)) LayoutDirection.Rtl else LayoutDirection.Ltr }
    CompositionLocalProvider(LocalLayoutDirection provides dir) {
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            BasicTextField(
                value = tfv,
                onValueChange = { nv -> if (nv.text == tfv.text) tfv = nv },
                readOnly = true,
                textStyle = TextStyle(
                    color = fg,
                    fontSize = sizeSp.sp,
                    lineHeight = (sizeSp * lineFactor).sp,
                    fontFamily = readerFont
                ),
                cursorBrush = SolidColor(Color.Transparent),
                visualTransformation = vt,
                onTextLayout = { layout = it },
                modifier = Modifier.fillMaxWidth().pointerInput(chunk.text) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation()
                        if (up != null && (up.position - down.position).getDistance() < 16f) {
                            val l = layout
                            if (l != null) {
                                val off = l.getOffsetForPosition(up.position)
                                val urls = LinkUtil.urlRanges(chunk.text)
                                val hit = urls.firstOrNull { off >= it.first && off <= it.last }
                                if (hit != null) {
                                    LinkActions.openFromNote(context, chunk.text.substring(hit.first, hit.last + 1))
                                }
                            }
                        }
                    }
                }
            )
            if (sel != null) {
                val a = sel.min.coerceIn(0, chunk.text.length)
                val z = sel.max.coerceIn(a, chunk.text.length)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        V533.copyAll(context, chunk.text)
                        clearSel()
                    }) { Text("📋 نسخ الكل", fontSize = 12.sp, color = fg) }
                    TextButton(onClick = {
                        if (z > a) V533.copyAll(context, chunk.text.substring(a, z))
                        clearSel()
                    }) { Text("📋 نسخ", fontSize = 12.sp, color = fg) }
                    TextButton(onClick = {
                        if (!settings.translateEnabled) {
                            ToastCompat.show(context, "الترجمة مقفولة من الإعدادات")
                        } else if (z > a) {
                            onTranslate(chunk.text.substring(a, z))
                        }
                        clearSel()
                    }) { Text("🌐 ترجم", fontSize = 12.sp, color = fg) }
                    TextButton(onClick = {
                        if (z > a) onRead(chunk.text.substring(a, z))
                        clearSel()
                    }) { Text("🔊 اقرأ بصوت", fontSize = 12.sp, color = fg) }
                    TextButton(onClick = {
                        val t = if (z > a) chunk.text.substring(a, z).trim() else ""
                        if (t.isNotBlank()) onSearch(t)
                        clearSel()
                    }) { Text("🔍 بحث", fontSize = 12.sp, color = fg) }
                }
            }
        }
    }
}
