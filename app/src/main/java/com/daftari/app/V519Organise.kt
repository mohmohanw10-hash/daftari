package com.daftari.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ٥٫١٩ — تنظيم الملاحظات:
 * سطر فلتر واحد فوق القايمة (ألوان ووسوم بعدّاداتهم، ظاهر بس لو فيه حاجة مستخدمة)،
 * وزرار «تصنيف» واحد جوه الملاحظة بيفتح شاشة فيها المجلد + اللون + الوسوم.
 */

/** كل الوسوم المستخدمة في الملاحظات (مرة واحدة من غير تكرار). */
fun allNoteTags(ctx: Context): List<String> {
    val out = ArrayList<String>()
    for (d in Documents.list(ctx)) {
        for (t in d.tags) if (!out.contains(t)) out.add(t)
    }
    return out.sorted()
}

/** سطر الفلتر: لون أو وسم أو الاتنين مع بعض — والضغط تاني بيشيل الفلتر. */
@Composable
fun NoteFilterRow(
    docs: List<Doc>,
    selectedColor: Int,
    selectedTag: String,
    onColor: (Int) -> Unit,
    onTag: (String) -> Unit
) {
    val colorCounts = LinkedHashMap<Int, Int>()
    val tagCounts = LinkedHashMap<String, Int>()
    for (d in docs) {
        if (d.color != 0) colorCounts[d.color] = (colorCounts[d.color] ?: 0) + 1
        for (t in d.tags) tagCounts[t] = (tagCounts[t] ?: 0) + 1
    }
    val hasColors = colorCounts.isNotEmpty()
    val hasTags = tagCounts.isNotEmpty()

    if (hasColors || hasTags) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for ((argb, count) in colorCounts) {
                FilterChip(
                    selected = selectedColor == argb,
                    onClick = { onColor(if (selectedColor == argb) 0 else argb) },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .background(Color(argb), CircleShape)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                Palette.noteName(argb) + " " + count,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                )
            }
            for ((tag, count) in tagCounts) {
                FilterChip(
                    selected = selectedTag == tag,
                    onClick = { onTag(if (selectedTag == tag) "" else tag) },
                    label = {
                        Text("#" + tag + " " + count, style = MaterialTheme.typography.labelSmall)
                    }
                )
            }
        }
    }
}

/** شاشة «تصنيف»: المجلد + اللون + الوسوم في مكان واحد. */
@Composable
fun NoteClassifyDialog(
    doc: Doc,
    folders: List<String>,
    allTags: List<String>,
    onDismiss: () -> Unit,
    onFolder: (String) -> Unit,
    onColor: (Int) -> Unit,
    onTags: (List<String>) -> Unit
) {
    var newFolder by remember { mutableStateOf("") }
    var tagText by remember { mutableStateOf("") }
    var tags by remember(doc.id) { mutableStateOf(doc.tags) }
    val suggestions = allTags.filter { !tags.contains(it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تصنيف الملاحظة") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // ------------------------------------------------ المجلد
                Text("المجلد", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = doc.folder.isBlank(),
                        onClick = { onFolder("") },
                        label = { Text("بدون مجلد", fontSize = 11.sp) }
                    )
                    for (f in folders) {
                        FilterChip(
                            selected = doc.folder == f,
                            onClick = { onFolder(f) },
                            label = { Text(f, fontSize = 11.sp) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newFolder,
                        textStyle = dirTextStyle(newFolder),
                        onValueChange = { newFolder = it.take(24) },
                        label = { Text("مجلد جديد", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().weight(1f)
                    )
                    TextButton(onClick = {
                        val n = newFolder.trim()
                        if (n.isNotEmpty()) {
                            onFolder(n)
                            newFolder = ""
                        }
                    }) { Text("أضف") }
                }

                Spacer(Modifier.height(8.dp))

                // ------------------------------------------------ اللون
                Text("اللون", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                val rows = Palette.notes.chunked(4)
                for (row in rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (c in row) {
                            val on = doc.color == c.argb
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .background(
                                        if (c.argb == 0) MaterialTheme.colorScheme.surface
                                        else Color(c.argb),
                                        CircleShape
                                    )
                                    .border(
                                        if (on) 3.dp else 1.dp,
                                        if (on) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    )
                                    .clickable { onColor(c.argb) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                Spacer(Modifier.height(4.dp))

                // ------------------------------------------------ الوسوم
                Text("الوسوم", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = tagText,
                        textStyle = dirTextStyle(tagText),
                        onValueChange = { tagText = it.take(20) },
                        label = { Text("وسم جديد (شغل، فواتير…)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().weight(1f)
                    )
                    TextButton(onClick = {
                        val n = tagText.trim().replace("#", "")
                        if (n.isNotEmpty() && !tags.contains(n)) {
                            tags = tags + n
                            onTags(tags)
                            tagText = ""
                        }
                    }) { Text("أضف") }
                }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (t in tags) {
                            FilterChip(
                                selected = true,
                                onClick = {
                                    tags = tags.filter { it != t }
                                    onTags(tags)
                                },
                                label = { Text("#" + t + "  ✕", fontSize = 11.sp) }
                            )
                        }
                    }
                }
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "وسوم استخدمتها قبل كده",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (t in suggestions.take(18)) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    tags = tags + t
                                    onTags(tags)
                                },
                                label = { Text("+" + t, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        }
    )
}
