package com.daftari.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ٥٫٣٢: «قصاصة» — نص سريع من الفقاعة أو ويدجت «قصاصة» بيتحفظ على طول
 * في قسم «قصاصات» جوه الملاحظات.
 */
class QuickClipActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
        runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.35f)
        }
        setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()
                var text by remember { mutableStateOf("") }
                val focus = remember { FocusRequester() }
                val view = androidx.compose.ui.platform.LocalView.current
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(140)
                    runCatching { focus.requestFocus() }
                    kotlinx.coroutines.delay(140)
                    V535.showKeyboard(view)
                }
                Surface(color = Color.Transparent) {
                    AlertDialog(
                        onDismissRequest = { finish() },
                        title = { Text("✂️ قصاصة سريعة") },
                        text = {
                            Column {
                                Text(
                                    "اكتب أي حاجة — بتتحفظ في قسم «قصاصات» جوه الملاحظات.",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = text,
                                    onValueChange = { text = it },
                                    label = { Text("القصاصة") },
                                    minLines = 2,
                                    maxLines = 6,
                                    modifier = Modifier
                                        .keepInViewOnFocus()
                                        .fillMaxWidth()
                                        .focusRequester(focus)
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = text.isNotBlank(),
                                onClick = {
                                    scope.launch {
                                        val saved = saveClip(text)
                                        if (saved) ToastCompat.show(applicationContext, "اتحفظت في قصاصات ✓")
                                        finish()
                                    }
                                }
                            ) { Text("حفظ") }
                        },
                        dismissButton = {
                            Row {
                                TextButton(onClick = { finish() }) { Text("إلغاء") }
                            }
                        }
                    )
                }
            }
        }
    }

    private suspend fun saveClip(text: String): Boolean {
        val lines = text.trim().split('\n')
        val blocks = lines.map { Block(spans = listOf(Span(it))) }.ifEmpty { listOf(Block()) }
        val title = lines.firstOrNull()?.trim().orEmpty().take(40).ifBlank { "قصاصة" }
        return withContext(Dispatchers.IO) {
            runCatching {
                val doc = Doc(title = title, blocks = blocks, folder = "قصاصات")
                Documents.save(applicationContext, NoteDates.withToday(doc))
            }.isSuccess
        }
    }
}
