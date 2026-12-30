package com.daftari.app

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

/** اختيار مجلد للملاحظة (مع إنشاء مجلد جديد). */
@Composable
fun FolderPickerDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var newName by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        folders = withContext(Dispatchers.IO) {
            Documents.folders(Documents.list(context))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مجلد الملاحظة") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                TextButton(onClick = { onPick("") }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (current.isBlank()) "✓ بدون مجلد" else "بدون مجلد")
                }
                for (f in folders) {
                    TextButton(onClick = { onPick(f) }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (f == current) "✓ $f" else f)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newName,
                    textStyle = dirTextStyle(newName),
                    onValueChange = { newName = it.take(30) },
                    label = { Text("مجلد جديد") },
                    singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val name = newName.trim()
                        if (name.isNotEmpty()) onPick(name)
                    }
                ) { Text("＋ انقل للمجلد الجديد") }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("قفل") }
        }
    )
}

/** النسخ السابقة للملاحظة: عرض + استرجاع. */
@Composable
fun NoteHistoryDialog(docId: String, onDismiss: () -> Unit, onRestored: (Doc) -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var versions by remember { mutableStateOf<List<Pair<File, Doc>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var restored by remember { mutableStateOf(false) }

    LaunchedEffect(docId) {
        val list = withContext(Dispatchers.IO) {
            Documents.history(context, docId).mapNotNull { f ->
                val d = Documents.readHistoryFile(f)
                if (d == null) null else f to d
            }
        }
        versions = list
        loading = false
    }

    AlertDialog(
        onDismissRequest = { if (!restored) onDismiss() },
        title = { Text("النسخ السابقة") },
        text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                if (loading) {
                    Text("بيحمّل…", style = MaterialTheme.typography.bodyMedium)
                } else if (versions.isEmpty()) {
                    Text(
                        "مفيش نسخ قديمة لسه — النسخة بتتسجل كل دقيقة تقريبًا وأنت بتعدّل، وآخر ١٠ نسخ بيتحفظوا.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    LazyColumn(Modifier.fillMaxWidth()) {
                        items(versions.size) { index ->
                            val (file, doc) = versions[index]
                            val stamp = file.name.removeSuffix(".json").toLongOrNull() ?: doc.updatedAt
                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(
                                        Tools.stamp(stamp) + " • " + doc.wordCount + " كلمة",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        doc.plainText.replace('\n', ' ').take(90),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TextButton(onClick = {
                                        scope.launch {
                                            val restoredDoc = withContext(Dispatchers.IO) {
                                                Documents.restoreVersion(context, docId, file)
                                            }
                                            if (restoredDoc != null) {
                                                restored = true
                                                onRestored(restoredDoc)
                                            }
                                        }
                                    }) { Text("استرجع النسخة دي") }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("قفل") }
        }
    )
}
