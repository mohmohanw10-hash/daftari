package com.daftari.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * حالة تحميل موديلات المحركات (القراءة العربية OCR وتفريغ التسجيل Vosk).
 *
 * الموديلات مش جوه ملف التطبيق — التطبيق خفيف، وأول استخدام بيحمّل الموديل من
 * مصدره الرسمي المباشر، بيتحفظ في filesDir، وبعد كده الشغل أوفلاين بالكامل.
 * الشاشة بتعرض الميجا المتفّلة من المجموع، ولو التحميل فشل بتظهر رسالة وزرار «جرّب تاني».
 */
object ModelDownloads {

    /** null = مفيش تحميل شغال. */
    var title by mutableStateOf<String?>(null)
    var done by mutableStateOf(0L)

    // الخاصية دي للقراءة بس من بره؛ التحديث من خلال setTotal عشان مفيش تعارض أسماء.
    private var totalState by mutableStateOf(0L)
    val total: Long get() = totalState

    var error by mutableStateOf<String?>(null)
    var retry by mutableStateOf<(() -> Unit)?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun begin(title: String, retry: (() -> Unit)? = null) {
        this.title = title
        this.done = 0L
        this.totalState = 0L
        this.error = null
        this.retry = retry
    }

    fun setTotal(bytes: Long) {
        if (bytes > 0L) totalState = bytes
    }

    fun progress(bytes: Long) {
        if (bytes >= 0L) done = bytes
    }

    fun fail(message: String) {
        error = message
    }

    fun finish() {
        title = null
        done = 0L
        totalState = 0L
        error = null
        retry = null
    }

    fun megabytes(bytes: Long): String =
        String.format(Locale.US, "%.1f", bytes / 1048576.0)

    /** زرار «جرّب تاني» بيشتغل في الخلفية. */
    fun runRetry() {
        val action = retry
        if (action != null) {
            runCatching { action.invoke() }
        }
    }

    fun runInBackground(block: suspend () -> Unit) {
        scope.launch { runCatching { block() } }
    }
}

/** ديالوج التحميل — بيتعرض فوق أي شاشة في التطبيق مع الميجا المتفّلة من المجموع. */
@Composable
fun ModelDownloadHost() {
    val title = ModelDownloads.title ?: return
    val error = ModelDownloads.error
    val total = ModelDownloads.total
    val done = ModelDownloads.done
    AlertDialog(
        onDismissRequest = { },
        title = { Text(title) },
        text = {
            Column {
                if (error == null) {
                    if (total > 0L) {
                        val value = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = value,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            ModelDownloads.megabytes(done) + " / " +
                                ModelDownloads.megabytes(total) + " ميجا",
                            style = MaterialTheme.typography.titleSmall
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        Text(
                            ModelDownloads.megabytes(done) + " ميجا اتحمّلت…",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "بيتحمّل مرة واحدة من المصدر الرسمي وبيتحفظ على جهازك، وبعد كده الشغل أوفلاين.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(error, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "الملف الناقص اتمسح، فمفيش حاجة بايظة على الجهاز.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            if (error != null) {
                TextButton(onClick = { ModelDownloads.runRetry() }) { Text("جرّب تاني") }
            } else {
                TextButton(onClick = { }) { Text("بيتحمّل…") }
            }
        },
        dismissButton = {
            if (error != null) {
                TextButton(onClick = { ModelDownloads.finish() }) { Text("إلغاء") }
            }
        }
    )
}
