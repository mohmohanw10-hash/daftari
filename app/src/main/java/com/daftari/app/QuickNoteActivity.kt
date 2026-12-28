package com.daftari.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ملاحظة سريعة من فقاعة النظام: نافذة شبه شفافة بتفتح فوق التطبيق اللي المستخدم فيه،
 * الحفظ فيها بيعمل مذكرة على طول ويقفل النافذة ويرجع للتطبيق اللي وراها.
 * الشكل نفسه اللي في التطبيق (QuickCaptureDialog) عشان التجربة تبقى واحدة.
 */
class QuickNoteActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
        // خلفية شفافة وتعتيم خفيف على اللي وراها عشان النافذة تبان عائمة
        runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.35f)
        }
        setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()
                Surface(color = Color.Transparent) {
                    QuickCaptureDialog(
                        onDismiss = { finish() },
                        onSave = { text ->
                            scope.launch {
                                val lines = text.split('\n')
                                val blocks = if (lines.isEmpty()) {
                                    listOf(Block())
                                } else {
                                    lines.map { Block(spans = listOf(Span(it))) }
                                }
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        Documents.save(applicationContext, NoteDates.withToday(Doc(title = "", blocks = blocks)))
                                    }
                                }
                                ToastCompat.show(applicationContext, "اتحفظت ملاحظة سريعة")
                                finish()
                            }
                        }
                    )
                }
            }
        }
    }
}
