package com.daftari.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * ٥٫٢٣: «مراجعة النص» بعد التفريغ — تعديل النص في مكانه وحفظه،
 * وقايمة الجمل بتوقيتاتها: دوس على أي سطر يشتغل التسجيل من اللحظة دي.
 */
@Composable
fun TranscriptReviewDialog(
    itemName: String,
    initialText: String,
    segments: List<Transcribe.Seg>,
    timingsEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onPlayFrom: (Long) -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit
) {
    var text by remember(itemName, initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مراجعة النص") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "راجع النص وعدّل أي غلطات، وبعدين اضغط «حفظ» — النص هيتحفظ مع التسجيل.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    textStyle = dirTextStyle(text),
                    onValueChange = { text = it },
                    label = { Text("نص التسجيل") },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                if (timingsEnabled && segments.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "الجمل بتوقيتاتها — دوس على أي سطر يشتغل التسجيل من اللحظة دي:",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    for (seg in segments) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPlayFrom(seg.startMs) }
                                .padding(vertical = 5.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                "⏱ " + Tools.duration(seg.startMs),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                seg.text,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row {
                    TextButton(onClick = { onCopy(text) }) { Text("نسخ") }
                    TextButton(onClick = { onShare(text) }) { Text("مشاركة") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
