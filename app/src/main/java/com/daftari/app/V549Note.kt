package com.daftari.app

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** ٥٫٤٩: زر صغير مضغوط في شريط أعلى قايمة الملاحظات (رمز/كلمة قصيرة جنب بعض). */
@Composable
fun CompactBarBtn(label: String, desc: String = "", onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .semantics { if (desc.isNotEmpty()) contentDescription = desc }
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 7.dp)
    )
}

/** ٥٫٤٩: نافذة واحدة فيها الترتيب + اللون/الوسم + الفئة (المجلد) + شكل العرض — كل الاختيارات اللي كانت شرايح فوق. */
@Composable
fun NoteListOptionsDialog(
    docs: List<Doc>,
    sort: String,
    onSortChange: (String) -> Unit,
    folders: List<String>,
    folderFilter: String,
    onFolderFilter: (String) -> Unit,
    colorFilter: Int,
    onColor: (Int) -> Unit,
    tagFilter: String,
    onTag: (String) -> Unit,
    listMode: String,
    onToggleMode: () -> Unit,
    onManageFolders: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ترتيب وفلترة") },
        text = {
            Column {
                Text("الترتيب", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SortMode.notes.forEach { pair ->
                        FilterChip(
                            selected = sort == pair.first,
                            onClick = { onSortChange(pair.first) },
                            label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                NoteFilterRow(
                    docs = docs,
                    selectedColor = colorFilter,
                    selectedTag = tagFilter,
                    onColor = onColor,
                    onTag = onTag
                )
                Spacer(Modifier.height(8.dp))
                Text("الفئة (المجلد)", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = folderFilter.isBlank(),
                        onClick = { onFolderFilter("") },
                        label = { Text("كل الملاحظات", style = MaterialTheme.typography.labelSmall) }
                    )
                    folders.forEach { f ->
                        FilterChip(
                            selected = folderFilter == f,
                            onClick = { onFolderFilter(f) },
                            label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("شكل القايمة:", style = MaterialTheme.typography.labelMedium)
                    FilterChip(
                        selected = listMode == "lines",
                        onClick = onToggleMode,
                        label = { Text(if (listMode == "lines") "▤ أسطر" else "• نقاط", style = MaterialTheme.typography.labelSmall) }
                    )
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { onManageFolders() }) { Text("📁 إدارة المجلدات") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("تم") } }
    )
}

/** ٥٫٤٩: شاشة «تذكيراتي» — كل تذكيرات الملاحظات المضبوطة مرتبة بالوقت. */
@Composable
fun NoteRemindersScreen(onClose: () -> Unit, onOpenNote: (String) -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val list = remember(tick) { NoteReminders.list(context) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                "تذكيراتي",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
            )
            Text("${list.size}", style = MaterialTheme.typography.labelMedium)
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "مفيش تذكيرات لسه — من أي ملاحظة اضغط التذكير واختار الوقت.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(list, key = { it.noteId }) { item ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                item.title.ifBlank { "ملاحظة" },
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "⏰ " + Tools.stamp(item.at),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { onOpenNote(item.noteId) }) { Text("افتح الملاحظة") }
                                TextButton(onClick = {
                                    NoteReminders.cancel(context, item.noteId)
                                    tick++
                                }) { Text("🗑 إلغاء") }
                            }
                        }
                    }
                }
            }
        }
    }
}
