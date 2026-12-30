package com.daftari.app

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * قائمة تسوق مشتركة: مذكرة نوعها «تسوق» وبنداتها ☑ قابلة للتعليم.
 * المشاركة نص/واتساب، وتصدير واستيراد ملف صغير عشان تتنقل بين الموبايلين.
 * (المزامنة اللحظية بين جهازين محتاجة سيرفر — مش موجود هنا.)
 */
object Shopping {

    const val KIND = "shopping"
    const val HEADER = "#دفتري-قائمة"

    fun create(ctx: Context, title: String = "قائمة تسوق"): Doc {
        val doc = Doc(
            title = title,
            kind = KIND,
            blocks = listOf(
                Block(type = BlockType.CHECK, spans = listOf(Span("خبز"))),
                Block(type = BlockType.CHECK, spans = listOf(Span("لبن"))),
                Block(type = BlockType.CHECK)
            )
        )
        return Documents.save(ctx, doc)
    }

    fun isShopping(doc: Doc?): Boolean = doc != null && doc.kind == KIND

    fun itemsOf(doc: Doc): List<Block> = doc.blocks.filter { it.type == BlockType.CHECK }

    fun addItem(ctx: Context, doc: Doc, text: String): Doc {
        val clean = text.trim()
        if (clean.isEmpty()) return doc
        val blocks = doc.blocks.toMutableList()
        blocks.add(Block(type = BlockType.CHECK, spans = listOf(Span(clean))))
        return Documents.save(ctx, doc.copy(blocks = blocks))
    }

    fun toggle(ctx: Context, doc: Doc, id: String): Doc {
        val blocks = doc.blocks.map {
            if (it.id == id) it.copy(checked = !it.checked) else it
        }
        return Documents.save(ctx, doc.copy(blocks = blocks))
    }

    fun remove(ctx: Context, doc: Doc, id: String): Doc {
        val blocks = doc.blocks.filterNot { it.id == id }
        return Documents.save(
            ctx,
            doc.copy(blocks = if (blocks.isEmpty()) listOf(Block(type = BlockType.CHECK)) else blocks)
        )
    }

    fun clearChecked(ctx: Context, doc: Doc): Doc {
        val blocks = doc.blocks.filterNot { it.type == BlockType.CHECK && it.checked }
        return Documents.save(
            ctx,
            doc.copy(blocks = if (blocks.isEmpty()) listOf(Block(type = BlockType.CHECK)) else blocks)
        )
    }

    fun textOf(doc: Doc): String {
        val sb = StringBuilder()
        sb.append(doc.displayTitle).append('\n')
        for (b in itemsOf(doc)) {
            val t = b.text.trim()
            if (t.isEmpty()) continue
            sb.append(if (b.checked) "☑ " else "☐ ").append(t).append('\n')
        }
        return sb.toString().trim()
    }

    fun fileText(doc: Doc): String {
        val sb = StringBuilder()
        sb.append(HEADER).append('\n')
        sb.append("#").append(doc.displayTitle).append('\n')
        for (b in itemsOf(doc)) {
            val t = b.text.trim()
            if (t.isEmpty()) continue
            sb.append(if (b.checked) "[x] " else "[ ] ").append(t).append('\n')
        }
        return sb.toString()
    }

    data class Parsed(val title: String, val items: List<Pair<String, Boolean>>)

    fun parse(raw: String): Parsed {
        var title = ""
        val items = ArrayList<Pair<String, Boolean>>()
        for (line in raw.replace("\r\n", "\n").split('\n')) {
            val t = line.trim()
            if (t.isEmpty()) continue
            if (t == HEADER) continue
            if (t.startsWith("#")) {
                if (title.isBlank() && t.length > 1) title = t.substring(1).trim()
                continue
            }
            var checked = false
            var name = t
            when {
                t.startsWith("[x]") || t.startsWith("[X]") -> {
                    checked = true
                    name = t.substring(3)
                }
                t.startsWith("[ ]") -> {
                    name = t.substring(3)
                }
                t.startsWith("☑") -> {
                    checked = true
                    name = t.substring(1)
                }
                t.startsWith("☐") -> {
                    name = t.substring(1)
                }
            }
            val clean = name.trim()
            if (clean.isNotEmpty()) items.add(clean to checked)
        }
        return Parsed(title, items)
    }

    /** دمج ملف مستورد في القائمة (بدون تكرار). */
    fun merge(ctx: Context, doc: Doc, raw: String): Pair<Doc, Int> {
        val parsed = parse(raw)
        val existing = itemsOf(doc).map { ArText.norm(it.text.trim()) }.toSet()
        val blocks = doc.blocks.toMutableList()
        var added = 0
        for ((name, checked) in parsed.items) {
            if (existing.contains(ArText.norm(name))) continue
            blocks.add(Block(type = BlockType.CHECK, spans = listOf(Span(name)), checked = checked))
            added++
        }
        if (blocks.lastOrNull()?.type != BlockType.CHECK) {
            blocks.add(Block(type = BlockType.CHECK))
        }
        return Documents.save(ctx, doc.copy(blocks = blocks)) to added
    }

    fun readText(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            input.reader(Charsets.UTF_8).readText()
        }
    } catch (e: Exception) {
        null
    }

    fun writeFile(ctx: Context, doc: Doc, uri: Uri): Boolean = try {
        ctx.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(fileText(doc).toByteArray(Charsets.UTF_8))
        }
        true
    } catch (e: Exception) {
        false
    }

    fun tempFile(ctx: Context, doc: Doc): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "قائمة-" + System.currentTimeMillis() + ".txt")
        f.writeText(fileText(doc), Charsets.UTF_8)
        return f
    }
}

/** شاشة قائمة التسوق. */
@Composable
fun ShoppingScreen(docId: String, onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var doc by remember(docId) { mutableStateOf<Doc?>(null) }
    var draft by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(docId) {
        doc = withContext(Dispatchers.IO) { Documents.load(context, docId) }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val cur = doc
        if (uri != null && cur != null) {
            val ok = Shopping.writeFile(context, cur, uri)
            message = if (ok) "الملف اتصدّر" else "التصدير فشل"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cur = doc
        if (uri != null && cur != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) { Shopping.readText(context, uri) }
                if (raw == null) {
                    message = "مش قادر أقرأ الملف"
                } else {
                    val result = withContext(Dispatchers.IO) { Shopping.merge(context, cur, raw) }
                    doc = result.first
                    message = if (result.second > 0) "اتضاف ${result.second} بند" else "مفيش بنود جديدة"
                }
            }
        }
    }

    val current = doc

    if (current == null) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClose) { Text("‹ رجوع") }
                Text("قائمة تسوق", style = MaterialTheme.typography.titleMedium)
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("بيحمّل…")
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                current.displayTitle,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            val all = Shopping.itemsOf(current)
            Text(
                "${all.count { it.checked }}/${all.size}",
                style = MaterialTheme.typography.labelMedium
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = draft,
                textStyle = dirTextStyle(draft),
                onValueChange = { draft = it },
                label = { Text("بند جديد") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().weight(1f)
            )
            Spacer(Modifier.size(6.dp))
            TextButton(onClick = {
                val text = draft.trim()
                if (text.isNotEmpty()) {
                    scope.launch {
                        doc = withContext(Dispatchers.IO) { Shopping.addItem(context, current, text) }
                        draft = ""
                    }
                }
            }) { Text("＋ ضيف") }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { Exporter.shareText(context, Shopping.textOf(current)) }) {
                Text("شارك نص")
            }
            TextButton(onClick = { Exporter.shareWhatsApp(context, Shopping.textOf(current)) }) {
                Text("واتساب")
            }
            TextButton(onClick = { exportLauncher.launch("قائمة-تسوق.txt") }) {
                Text("صدّر ملف")
            }
            TextButton(onClick = { importLauncher.launch(arrayOf("text/*")) }) {
                Text("استورد")
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                val f = Shopping.tempFile(context, current)
                Exporter.shareFile(context, f, "text/plain", "مشاركة القائمة كملف")
            }) { Text("ابعت الملف") }
            TextButton(onClick = {
                scope.launch {
                    doc = withContext(Dispatchers.IO) { Shopping.clearChecked(context, current) }
                    message = "اتشال اللي متعلّم"
                }
            }) { Text("شيل المتعلّم") }
        }

        if (message.isNotBlank()) {
            Text(
                message,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 14.dp)
            )
        }

        val items = Shopping.itemsOf(current)
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(items, key = { it.id }) { block ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clickable {
                                scope.launch {
                                    doc = withContext(Dispatchers.IO) {
                                        Shopping.toggle(context, current, block.id)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (block.checked) "☑" else "☐",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    BasicTextField(
                        value = block.text,
                        onValueChange = { newText ->
                            doc = current.copy(
                                blocks = current.blocks.map {
                                    if (it.id == block.id) it.copy(spans = listOf(Span(newText))) else it
                                }
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = if (block.checked) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.keepInViewOnFocus().weight(1f)
                    )
                    TextButton(onClick = {
                        scope.launch {
                            doc = withContext(Dispatchers.IO) {
                                Shopping.remove(context, current, block.id)
                            }
                        }
                    }) { Text("✕") }
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    "المزامنة اللحظية بين جهازين محتاجة سيرفر — الأسهل تشاركوا نفس الملف.",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(6.dp)
                )
                Spacer(Modifier.height(30.dp))
            }
        }
    }

    LaunchedEffect(doc?.blocks) {
        val d = doc ?: return@LaunchedEffect
        withContext(Dispatchers.IO) { Documents.save(context, d) }
    }
}
