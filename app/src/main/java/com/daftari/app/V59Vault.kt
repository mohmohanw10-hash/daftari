package com.daftari.app

import android.content.Context
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * الخزنة السرية (٥٫٩): الملاحظات اللي عليها علامة «في الخزنة» بتختفي من قايمة
 * الملاحظات والبحث والتقويم لحد ما الخزنة تتفتح بالبصمة أو بقفل الجهاز.
 * الفتح بيفضل شغّال طول ما التطبيق في المقدمة، وبيقفل لوحده لما يروح ورا.
 */
object Vault {

    private var open = false

    fun isUnlocked(): Boolean = open

    fun unlock() {
        open = true
    }

    fun lock() {
        open = false
    }
}

/** علامة «في الخزنة» على ملاحظة. */
object NoteVault {

    fun set(ctx: Context, id: String, on: Boolean): Doc? {
        val d = Documents.load(ctx, id) ?: return null
        return Documents.save(ctx, d.copy(vault = on))
    }

    fun count(ctx: Context): Int = Documents.listVault(ctx).size
}

/** شاشة الخزنة: مقفولة بالبصمة/قفل الجهاز، ولما تتفتح بتعرض ملاحظاتها. */
@Composable
fun VaultPane(onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var unlocked by remember { mutableStateOf(Vault.isUnlocked()) }
    var tick by remember { mutableIntStateOf(0) }
    var docs by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var readId by remember { mutableStateOf<String?>(null) }
    var addOpen by remember { mutableStateOf(false) }
    var addList by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var addQuery by remember { mutableStateOf("") }

    LaunchedEffect(tick, unlocked) {
        if (!unlocked) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Documents.listVault(context) }.getOrDefault(emptyList())
        }
        docs = loaded
    }

    LaunchedEffect(addOpen) {
        if (!addOpen) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching { Documents.visible(context) }.getOrDefault(emptyList())
        }
        addList = loaded
    }

    val readDoc = readId?.let { id -> docs.firstOrNull { it.id == id } }
    if (readDoc != null) {
        ReaderScreen(doc = readDoc, onClose = { readId = null })
        return
    }

    Column(Modifier.fillMaxSize()) {

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("◀ رجوع") }
            Text(
                "🔒 الخزنة السرية",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (unlocked) {
                TextButton(onClick = {
                    Vault.lock()
                    unlocked = false
                }) { Text("اقفل") }
            }
        }

        if (!unlocked) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("🔒", fontSize = 44.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "الملاحظات اللي في الخزنة مخفية من القايمة والبحث والتقويم.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "افتح بالبصمة أو بقفل الجهاز عشان تشوفها.",
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center
                    )
                }
            }
            LockPrompt(
                title = "فتح الخزنة",
                auto = true,
                onCancel = onClose,
                onUnlocked = {
                    Vault.unlock()
                    unlocked = true
                    tick++
                }
            )
            return
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { addOpen = true }) { Text("＋ ضيف ملاحظة للخزنة") }
            Spacer(Modifier.weight(1f))
            Text(
                docs.size.toString() + " ملاحظة",
                style = MaterialTheme.typography.labelSmall
            )
        }

        if (docs.isEmpty()) {
            Text(
                "الخزنة فاضية. دوس «ضيف ملاحظة للخزنة» واختار من ملاحظاتك — هتختفي من القايمة على طول.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(14.dp)
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(docs) { doc ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            doc.displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.clickable { readId = doc.id }
                        )
                        Text(
                            Tools.stamp(doc.updatedAt),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.clickable { readId = doc.id }
                        )
                        Row {
                            TextButton(onClick = { readId = doc.id }) { Text("اقرا") }
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { NoteVault.set(context, doc.id, false) }
                                    tick++
                                }
                            }) { Text("شيل من الخزنة") }
                        }
                    }
                }
            }
        }
    }

    if (addOpen) {
        val filtered = remember(addList, addQuery) {
            if (addQuery.isBlank()) addList
            else addList.filter {
                ArText.matches(it.displayTitle, addQuery) || ArText.matches(it.plainText, addQuery)
            }
        }
        AlertDialog(
            onDismissRequest = { addOpen = false },
            title = { Text("ضيف للخزنة") },
            text = {
                Column {
                    OutlinedTextField(
                        value = addQuery,
                        textStyle = dirTextStyle(addQuery),
                        onValueChange = { addQuery = it },
                        label = { Text("دور على ملاحظة") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.fillMaxWidth().height(280.dp)) {
                        items(filtered) { d ->
                            Text(
                                d.displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { NoteVault.set(context, d.id, true) }
                                            addOpen = false
                                            tick++
                                        }
                                    }
                                    .padding(vertical = 8.dp)
                            )
                        }
                        if (filtered.isEmpty()) {
                            item {
                                Text(
                                    "مفيش ملاحظات بالكلمة دي.",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(6.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { addOpen = false }) { Text("إلغاء") } }
        )
    }
}
