package com.daftari.app

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** ٥٫٥٥: صورة واحدة في شيت «الصورة جاهزة» — مسارها واسمها ووصفها (لكل صورة وصفها). */
data class V555PhotoItem(
    val path: String,
    val name: String,
    val caption: String = ""
)

/** ٥٫٥٥: أرقام عربية للترقيم (١، ٢، ٣…). */
fun v555Digits(n: Int): String {
    val digits = "٠١٢٣٤٥٦٧٨٩"
    return n.toString().map { digits[it - '0'] }.joinToString("")
}

/**
 * ٥٫٥٥: حفظ الصور في الملاحظة — كل وصف/تعليق نص عادي فوق صورته ملزوق بيها،
 * وقبله رقم الصورة (١، ٢، ٣…) حسب ترتيب الصور في الملاحظة، وبين كل صورة واللي بعدها خط فاصل.
 * (ويمكن إطفاء الترقيم من الإعداد «ترقيم الصور ووصف فوق كل صورة وخط فاصل».)
 */
object V555PhotoAttach {

    const val SEP = "――――――――――――――――"

    private fun hasContent(doc: Doc): Boolean = doc.blocks.any { b ->
        when (b.type) {
            BlockType.PARAGRAPH, BlockType.HEADING, BlockType.BULLET, BlockType.NUMBERED, BlockType.CHECK -> b.text.isNotBlank()
            else -> true
        }
    }

    private fun imageBlocks(items: List<V555PhotoItem>, startNumber: Int, numbered: Boolean, leadSep: Boolean): List<Block> {
        val out = ArrayList<Block>()
        if (numbered && leadSep) {
            out.add(Block(type = BlockType.PARAGRAPH, spans = listOf(Span(SEP))))
        }
        var num = startNumber
        for ((idx, it) in items.withIndex()) {
            val cap = it.caption.trim()
            if (numbered) {
                if (cap.isNotEmpty()) {
                    out.add(
                        Block(
                            type = BlockType.PARAGRAPH,
                            spans = listOf(Span(v555Digits(num) + ") " + cap))
                        )
                    )
                }
                out.add(Block(type = BlockType.IMAGE, imagePath = it.path, imageName = it.name))
                if (idx < items.size - 1) {
                    out.add(Block(type = BlockType.PARAGRAPH, spans = listOf(Span(SEP))))
                }
            } else {
                out.add(Block(type = BlockType.IMAGE, imagePath = it.path, imageName = it.name))
                if (cap.isNotEmpty()) {
                    out.add(Block(type = BlockType.PARAGRAPH, spans = listOf(Span(cap))))
                }
            }
            num++
        }
        return out
    }

    /** ملاحظة جديدة فيها كل الصور (ووصف كل واحدة فوقها) — بيرجع عنوان الملاحظة. */
    fun newNote(ctx: Context, items: List<V555PhotoItem>, title: String): String {
        val numbered = Settings(ctx).photoNumbering
        val blocks = imageBlocks(items, 1, numbered, false)
        val doc = Doc(title = title.trim(), blocks = blocks.ifEmpty { listOf(Block()) })
        val saved = Documents.save(ctx, doc)
        for (b in saved.blocks) {
            if (b.type == BlockType.IMAGE) {
                runCatching { AutoOcr.start(ctx, saved.id, b.id, b.imagePath) }
            }
        }
        return saved.displayTitle
    }

    /** إضافة الصور (ووصف كل واحدة فوقها) لملاحظة موجودة في آخرها. */
    fun addToNote(ctx: Context, docId: String, items: List<V555PhotoItem>): Boolean {
        val doc = runCatching { Documents.load(ctx, docId) }.getOrNull() ?: return false
        val numbered = Settings(ctx).photoNumbering
        val existing = doc.blocks.count { it.type == BlockType.IMAGE }
        val add = imageBlocks(items, existing + 1, numbered, hasContent(doc))
        return try {
            Documents.save(ctx, doc.copy(blocks = doc.blocks + add, updatedAt = System.currentTimeMillis()))
            NoteWidgets.refreshFor(ctx, docId)
            for (b in add) {
                if (b.type == BlockType.IMAGE) {
                    runCatching { AutoOcr.start(ctx, docId, b.id, b.imagePath) }
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}

@Composable
private fun V555Thumb(path: String, name: String, sizeDp: Int) {
    val bmp = remember(path) { runCatching { Images.load(path, 320) }.getOrNull() }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(8.dp))
        )
    } else {
        Box(
            Modifier
                .size(sizeDp.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) { Text("🖼", fontSize = 20.sp) }
    }
}

/**
 * ٥٫٥٥: شيت «الصورة جاهزة» — قايمة صور متعددة (كل واحدة بوصفها وخانتها الكبيرة)،
 * زر «✏️ الكتابة على الصورة» يفتح محرر الصورة قبل الإضافة، وزر «➕ إضافة صورة أخرى» يضيف
 * صور تالتة ورابعة وخامسة… زي ما هو عايز، مع «ملاحظة جديدة» أو «ملاحظة موجودة» وزرار «أضف».
 */
@Composable
fun V555PhotoAttachSheet(
    photos: List<V555PhotoItem>,
    onItemsChange: (List<V555PhotoItem>) -> Unit,
    onAddMore: () -> Unit,
    onNewNote: (title: String) -> Unit,
    onExistingNote: (docId: String) -> Unit,
    onDefault: () -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf("new") }
    var title by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var docs by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pickedId by remember { mutableStateOf("") }
    var editingIdx by remember { mutableStateOf(-1) }

    LaunchedEffect(Unit) {
        docs = withContext(Dispatchers.IO) {
            runCatching {
                Documents.list(context).filter {
                    it.trashed == 0L && !it.locked && !it.vault && it.archivedAt == 0L &&
                        it.kind != "journal" && it.kind != "shopping"
                }
            }.getOrElse { emptyList() }
        }
        loading = false
    }

    // ٥٫٥٥: محرر الصورة (الكتابة/الرسم على الصورة) قبل الإضافة — النسخة المعدّلة هي اللي تتحفظ
    if (editingIdx in photos.indices) {
        val cur = photos[editingIdx]
        val editBlock = remember(editingIdx, cur.path) {
            Block(type = BlockType.IMAGE, imagePath = cur.path, imageName = cur.name)
        }
        BackHandler { editingIdx = -1 }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            V535ImageEditScreen(
                block = editBlock,
                onClose = { editingIdx = -1 },
                onSaved = { path, _ ->
                    val copy = photos.toMutableList()
                    if (editingIdx in copy.indices) {
                        copy[editingIdx] = copy[editingIdx].copy(path = path, name = File(path).name)
                        onItemsChange(copy)
                    }
                    editingIdx = -1
                }
            )
        }
        return
    }

    BackHandler { onDefault() }

    val filtered = remember(docs, query) {
        val qq = query.trim()
        if (qq.isBlank()) docs.take(60)
        else docs.filter { d ->
            d.displayTitle.contains(qq, true) ||
                d.plainText.contains(qq, true) ||
                d.tags.any { t -> t.contains(qq, true) }
        }.take(60)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .imePadding()
                .background(
                    MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                )
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (photos.size > 1) "الصور جاهزة (${v555Digits(photos.size)}) — تحب تضيفها فين؟"
                else "الصورة جاهزة — تحب تضيفها فين؟",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                "اكتب وصف لكل صورة (يتحفظ فوقها برقمها)، وعايز تعدّل أو تكتب عليها؟ اضغط «الكتابة على الصورة»",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(8.dp))

            // ٥٫٥٥: صور متعددة في نفس الشيت — كل صورة بوصفها وخانتها الكبيرة
            for ((i, item) in photos.withIndex()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Column(Modifier.padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            V555Thumb(item.path, item.name, 58)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("صورة ${v555Digits(i + 1)}", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    item.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (photos.size > 1) {
                                TextButton(onClick = {
                                    val copy = photos.toMutableList()
                                    copy.removeAt(i)
                                    onItemsChange(copy)
                                }) { Text("✕") }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { editingIdx = i },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("✏️ الكتابة على الصورة") }
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = item.caption,
                            textStyle = dirTextStyle(item.caption).copy(fontSize = 16.sp, lineHeight = 24.sp),
                            onValueChange = { v ->
                                val copy = photos.toMutableList()
                                copy[i] = item.copy(caption = v)
                                onItemsChange(copy)
                            },
                            label = { Text("وصف الصورة ${v555Digits(i + 1)} (اختياري)") },
                            placeholder = { Text("اكتب وصف الصورة — يتحفظ فوقها برقمها") },
                            minLines = 4,
                            maxLines = 6,
                            modifier = Modifier
                                .keepInViewOnFocus()
                                .fillMaxWidth()
                        )
                    }
                }
                if (i < photos.size - 1) Spacer(Modifier.height(2.dp))
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = onAddMore,
                modifier = Modifier.fillMaxWidth()
            ) { Text("➕ إضافة صورة أخرى") }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = tab == "new",
                    onClick = { tab = "new" },
                    label = { Text("📝 ملاحظة جديدة") }
                )
                FilterChip(
                    selected = tab == "existing",
                    onClick = { tab = "existing" },
                    label = { Text("📒 ملاحظة موجودة") }
                )
            }
            Spacer(Modifier.height(6.dp))
            if (tab == "new") {
                OutlinedTextField(
                    value = title,
                    textStyle = dirTextStyle(title),
                    onValueChange = { title = it },
                    label = { Text("اسم الملاحظة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier
                        .keepInViewOnFocus()
                        .fillMaxWidth()
                )
            } else {
                OutlinedTextField(
                    value = query,
                    textStyle = dirTextStyle(query),
                    onValueChange = { query = it },
                    label = { Text("ابحث في الملاحظات") },
                    singleLine = true,
                    modifier = Modifier
                        .keepInViewOnFocus()
                        .fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                when {
                    loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    filtered.isEmpty() -> Text(
                        "مفيش ملاحظات مطابقة — تقدر تضيفها في ملاحظة جديدة",
                        style = MaterialTheme.typography.labelSmall
                    )
                    else -> LazyColumn(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 150.dp)
                    ) {
                        items(filtered, key = { it.id }) { d ->
                            val sel = d.id == pickedId
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (sel) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clickable { pickedId = d.id }
                            ) {
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(
                                        (if (sel) "✓ " else "") + d.displayTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        Tools.stamp(d.updatedAt),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (tab == "new") {
                        onNewNote(title.trim())
                    } else {
                        if (pickedId.isNotBlank()) onExistingNote(pickedId)
                        else ToastCompat.show(context, "اختار ملاحظة من القايمة الأول")
                    }
                },
                enabled = photos.isNotEmpty() && (tab == "new" || pickedId.isNotBlank()),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (photos.size > 1) "أضف — ${v555Digits(photos.size)} صور" else "أضف"
                )
            }
            TextButton(
                onClick = onDefault,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("تخطي — ملاحظة جديدة بسرعة") }
            Text(
                "لو قفلت الشيت من غير اختيار، الصور تتحفظ في ملاحظة جديدة لوحدها.",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}
