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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ٥٫٥٤: بعد ما الصورة تتصور من برّه التطبيق (شريط الإشعارات أو ويدجت الكاميرا/المعرض) —
 * شيت من تحت بيفضل لحد ما المستخدم يتصرف عليه: يضيفها لملاحظة موجودة (بحث في الملاحظات)
 * أو ملاحظة جديدة باسم، مع وصف/تعليق اختياري للصورة، وزرار «أضف».
 * ولو قفل الشيت من غير اختيار، الصورة تتحفظ في ملاحظة جديدة على طول (زي السلوك القديم).
 */
object V554PhotoAttach {

    /** ملاحظة جديدة فيها الصورة (ووصفها لو موجود) — بيرجع عنوان الملاحظة. */
    fun newNote(ctx: Context, photo: File, name: String, title: String, caption: String): String {
        val blocks = ArrayList<Block>()
        blocks.add(Block(type = BlockType.IMAGE, imagePath = photo.absolutePath, imageName = name))
        if (caption.isNotBlank()) {
            blocks.add(Block(type = BlockType.PARAGRAPH, spans = listOf(Span(caption))))
        }
        val doc = Doc(title = title.trim(), blocks = blocks)
        val saved = Documents.save(ctx, doc)
        for (b in saved.blocks) {
            if (b.type == BlockType.IMAGE) {
                runCatching { AutoOcr.start(ctx, saved.id, b.id, b.imagePath) }
            }
        }
        return saved.displayTitle
    }

    /** إضافة الصورة (ووصفها لو موجود) لملاحظة موجودة في آخرها. */
    fun addToNote(ctx: Context, photo: File, name: String, docId: String, caption: String): Boolean {
        val doc = runCatching { Documents.load(ctx, docId) }.getOrNull() ?: return false
        val add = ArrayList<Block>()
        val img = Block(type = BlockType.IMAGE, imagePath = photo.absolutePath, imageName = name)
        add.add(img)
        if (caption.isNotBlank()) {
            add.add(Block(type = BlockType.PARAGRAPH, spans = listOf(Span(caption))))
        }
        return try {
            Documents.save(ctx, doc.copy(blocks = doc.blocks + add, updatedAt = System.currentTimeMillis()))
            NoteWidgets.refreshFor(ctx, docId)
            runCatching { AutoOcr.start(ctx, docId, img.id, photo.absolutePath) }
            true
        } catch (e: Exception) {
            false
        }
    }
}

@Composable
fun V554PhotoAttachSheet(
    photo: File,
    photoName: String,
    onNewNote: (title: String, caption: String) -> Unit,
    onExistingNote: (docId: String, caption: String) -> Unit,
    onDefault: () -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf("new") }
    var title by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var docs by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pickedId by remember { mutableStateOf("") }
    val thumb = remember(photo.absolutePath) {
        runCatching { Images.load(photo.absolutePath, 480) }.getOrNull()
    }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = photoName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("الصورة جاهزة — تحب تضيفها فين؟", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "اختار ملاحظة جديدة أو موجودة، واكتب وصف للصورة لو عايز",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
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
                            .heightIn(max = 170.dp)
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
            OutlinedTextField(
                value = caption,
                textStyle = dirTextStyle(caption),
                onValueChange = { caption = it },
                label = { Text("وصف/تعليق للصورة (اختياري)") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier
                    .keepInViewOnFocus()
                    .fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (tab == "new") {
                        onNewNote(title.trim(), caption.trim())
                    } else {
                        if (pickedId.isNotBlank()) onExistingNote(pickedId, caption.trim())
                        else ToastCompat.show(context, "اختار ملاحظة من القايمة الأول")
                    }
                },
                enabled = tab == "new" || pickedId.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("أضف") }
            TextButton(
                onClick = onDefault,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("تخطي — ملاحظة جديدة بسرعة") }
            Text(
                "لو قفلت الشيت من غير اختيار، الصورة تتحفظ في ملاحظة جديدة لوحدها.",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}
