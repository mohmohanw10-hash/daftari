package com.daftari.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp

/**
 * نافذة «ملاحظة سريعة»: خانة صغيرة فوق أي شاشة، الحفظ فيها بيعمل مذكرة على طول
 * من غير ما تفتح المحرر الكامل.
 */
@Composable
fun QuickCaptureDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {

    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    val view = LocalView.current
    LaunchedEffect(Unit) {
        delay(160)
        runCatching { focus.requestFocus() }
        delay(140)
        V535.showKeyboard(view)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ملاحظة سريعة") },
        text = {
            Column {
                Text(
                    "اكتب اللي في دماغك وسيبه — بيتحفظ على طول في قايمة الملاحظات.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    textStyle = dirTextStyle(text),
                    onValueChange = { text = it },
                    label = { Text("النص") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.keepInViewOnFocus()
                        .fillMaxWidth()
                        .focusRequester(focus)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = { onSave(text) }
            ) { Text("حفظ") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}

/** نافذة انتظار فيها نسبة تقدّم — للتحميل والقراءة الطويلة. */
@Composable
fun BusyDialog(
    title: String,
    message: String,
    progress: Int = -1,
    onCancel: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(title) },
        text = {
            Column {
                Text(message, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                if (progress >= 0) {
                    LinearProgressIndicator(
                        progress = { (progress.coerceIn(0, 100)) / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "$progress٪",
                        style = MaterialTheme.typography.labelSmall
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { },
        dismissButton = {
            if (onCancel != null) {
                TextButton(onClick = onCancel) { Text("إلغاء") }
            }
        }
    )
}

/** نتيجة نص طويل (نص مستخرج أو تفريغ) مع قرار: إدراجه أو إغلاقه. */
@Composable
fun TextResultDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(280.dp)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(text, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}
