package com.daftari.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** ٥٫٣٢: «ملفاتي» — مكان واحد لكل ملف اتحفظ من واتساب أو أي تطبيق. */
@Composable
fun MyFilesPane(onClose: () -> Unit = {}) {

    val context = LocalContext.current
    var files by remember { mutableStateOf<List<MineFile>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var readItem by remember { mutableStateOf<MineFile?>(null) }
    var deleteTarget by remember { mutableStateOf<MineFile?>(null) }

    fun reload() {
        files = MyFilesStore.load(context)
    }

    LaunchedEffect(Unit) { reload() }

    val shown = MyFilesStore.search(files, query)

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = query,
            textStyle = dirTextStyle(query),
            onValueChange = { query = it },
            label = { Text("دوّر بالاسم أو بالكلام جوه الملف") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))

        if (files.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("لسه مفيش ملفات في «ملفاتي»", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "من واتساب (أو أي تطبيق): دوس على الملف ← مشاركة ← «احفظ في دفتري». " +
                        "الملف بيتحفظ هنا على الجهاز وتقدر تدوّر عليه بالاسم أو بالكلام اللي جواه، " +
                        "وتفتحه أو تشاركه أو تسمعه بصوت.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 40.dp)
            ) {
                Text(
                    "${files.size} ملف • مساحة الملفات على جهازك",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
                if (shown.isEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("مفيش ملف فيه «$query»", style = MaterialTheme.typography.bodySmall)
                }
                for (f in shown) {
                    Card(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                f.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                Tools.size(f.size) + " • " + Tools.stamp(f.at),
                                style = MaterialTheme.typography.labelSmall
                            )
                            if (f.text.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    f.text.take(180).replace('\n', ' '),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    onClick = {
                                        if (!MyFilesStore.open(context, f)) {
                                            ToastCompat.show(context, "مفيش تطبيق يفتح الملف ده", true)
                                        }
                                    }
                                ) { Text("فتح") }
                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    onClick = {
                                        if (!MyFilesStore.share(context, f)) {
                                            ToastCompat.show(context, "مش قادر أشارك الملف ده", true)
                                        }
                                    }
                                ) { Text("مشاركة") }
                                if (f.text.isNotBlank()) {
                                    TextButton(
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        onClick = { readItem = f }
                                    ) { Text("🔊 اقرأ") }
                                }
                                TextButton(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    onClick = { deleteTarget = f }
                                ) { Text("🗑") }
                            }
                        }
                    }
                }
            }
        }
    }

    val item = readItem
    if (item != null) {
        ReadAloudDialog(
            text = item.text,
            title = item.name,
            onClose = { readItem = null }
        )
    }

    val del = deleteTarget
    if (del != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("امسح الملف؟") },
            text = { Text("هيتشال «${del.name}» من ملفاتي ومن الجهاز.") },
            confirmButton = {
                TextButton(onClick = {
                    MyFilesStore.delete(context, del)
                    deleteTarget = null
                    reload()
                }) { Text("امسح") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            }
        )
    }
}
