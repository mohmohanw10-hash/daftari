package com.daftari.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * 5.27: ترجمة النصوص داخل التطبيق (عربي ↔ إنجليزي) بـ ML Kit على الجهاز.
 * مجاني ومن غير مفتاح؛ أول مرة لكل لغة بينزّل نموذج اللغة (~٣٠ ميجا) وبعدها أوفلاين.
 */
object Tr27 {

    val AR: String = TranslateLanguage.ARABIC
    val EN: String = TranslateLanguage.ENGLISH

    fun isArabicChar(c: Char): Boolean =
        c.code in 0x0600..0x06FF || c.code in 0x0750..0x077F ||
            c.code in 0xFB50..0xFDFF || c.code in 0xFE70..0xFEFF

    /** يكتشف اللغة من الحروف: عربي لو فيه حروف عربية أكتر من اللاتينية. */
    fun detect(text: String): String {
        var ar = 0
        var en = 0
        for (c in text) {
            if (isArabicChar(c)) ar++
            else if (c in 'a'..'z' || c in 'A'..'Z') en++
        }
        return if (ar > 0 && ar >= en) AR else EN
    }

    fun other(lang: String): String = if (lang == AR) EN else AR

    fun label(lang: String): String = if (lang == AR) "عربي" else "إنجليزي"

    fun pairLabel(from: String, to: String): String =
        "من " + label(from) + " إلى " + label(to)

    /** اتجاه البداية: تلقائي من النص أو الاتجاه اللي اختاره المستخدم في الإعدادات. */
    fun resolveFrom(text: String, settings: Settings): String =
        if (settings.translateAutoDetect) detect(text) else settings.translateFrom

    fun friendlyError(e: Throwable?): String {
        val m = ((e?.message ?: "") + " " + (e?.javaClass?.simpleName ?: ""))
        return if (m.contains("network", true) || m.contains("internet", true) ||
            m.contains("download", true) || m.contains("UNAVAILABLE", true) ||
            m.contains("connection", true) || m.contains("timeout", true)
        ) "أول مرة محتاج نت عشان ينزّل نموذج اللغة (~٣٠ ميجا لكل لغة)، وبعدها الترجمة بتشتغل أوفلاين"
        else "مقدرتش يترجم النص ده — جرّب تاني"
    }

    fun copy(context: Context, text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ترجمة", text))
        } catch (e: Exception) {
        }
    }

    /** يرجع الجملة اللي فيها الموضع ده (للترجمة بالضغط المطول في وضع القراءة). */
    fun sentenceAround(text: String, offset: Int): String {
        if (text.isBlank()) return ""
        val o = offset.coerceIn(0, text.length)
        val stops = charArrayOf('.', '!', '?', '؟', '…', '\n', '؛', ';')
        var a = o
        while (a > 0 && o - a < 420) {
            if (text[a - 1] in stops) break
            a--
        }
        var z = o
        while (z < text.length && z - o < 420) {
            z++
            if (text[z - 1] in stops) break
        }
        return text.substring(a, z).trim()
    }

    /** ٥٫٣٣: هل فيه نت شغال؟ */
    fun hasNetwork(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val n = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(n) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Throwable) {
            false
        }
    }

    /** ٥٫٣٣: جوجل ترجمة أونلاين من غير مفتاح — بيرجع النص المترجم أو null. */
    fun googleOnline(text: String, from: String, to: String): String? {
        return try {
            val sl = if (from == AR) "ar" else "en"
            val tl = if (to == AR) "ar" else "en"
            val q = URLEncoder.encode(text, "UTF-8")
            val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$q")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 9000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Daftari")
            val code = conn.responseCode
            if (code !in 200..299) {
                runCatching { conn.disconnect() }
                return null
            }
            val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            runCatching { conn.disconnect() }
            val arr = JSONArray(resp)
            val segs = arr.optJSONArray(0) ?: return null
            val sb = StringBuilder()
            for (i in 0 until segs.length()) {
                val seg = segs.optJSONArray(i) ?: continue
                val t = seg.optString(0, "")
                if (t.isNotEmpty()) sb.append(t)
            }
            sb.toString().ifBlank { null }
        } catch (e: Throwable) {
            null
        }
    }

    /** ٥٫٣٣: يترجم أوفلاين (ML Kit) + أونلاين (جوجل) لو الإعداد سامح والنت موجود. */
    suspend fun translateSmart(
        ctx: Context,
        online: Boolean,
        text: String,
        from: String,
        to: String,
        onStage: (String) -> Unit
    ): Result<String> {
        val t = text.trim()
        if (t.isEmpty()) return Result.success("")
        if (online) {
            val net = withContext(Dispatchers.IO) {
                if (hasNetwork(ctx)) googleOnline(t, from, to) else null
            }
            if (!net.isNullOrBlank()) return Result.success(net)
        }
        return translate(t, from, to, onStage)
    }

    /** يترجم فعليًا: يتأكد من نموذج اللغة ثم يترجم. */
    suspend fun translate(text: String, from: String, to: String, onStage: (String) -> Unit): Result<String> {
        val t = text.trim()
        if (t.isEmpty()) return Result.success("")
        return suspendCancellableCoroutine { cont ->
            var client: com.google.mlkit.nl.translate.Translator? = null
            try {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(from)
                    .setTargetLanguage(to)
                    .build()
                val c = Translation.getClient(options)
                client = c
                onStage("model")
                val conditions = DownloadConditions.Builder().build()
                c.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener {
                        onStage("translate")
                        c.translate(t)
                            .addOnSuccessListener { res ->
                                runCatching { c.close() }
                                if (cont.isActive) cont.resume(Result.success(res))
                            }
                            .addOnFailureListener { e ->
                                runCatching { c.close() }
                                if (cont.isActive) cont.resume(Result.failure(e))
                            }
                    }
                    .addOnFailureListener { e ->
                        runCatching { c.close() }
                        if (cont.isActive) cont.resume(Result.failure(e))
                    }
            } catch (t2: Throwable) {
                runCatching { client?.close() }
                if (cont.isActive) cont.resume(Result.failure(t2))
            }
        }
    }
}

/**
 * 5.27: لوحة الترجمة — الاتجاه، النص المترجم، نسخ، وعكس الاتجاه.
 * مستخدمة جوه قارئ PDF تحت التحديد، وجوه نافذة الترجمة للملاحظات والمحرر.
 */
@Composable
fun Tr27Panel(
    sourceText: String,
    initialFrom: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    var from by remember(sourceText, initialFrom) { mutableStateOf(initialFrom) }
    var result by remember(sourceText, initialFrom) { mutableStateOf("") }
    var stage by remember(sourceText, initialFrom) { mutableStateOf("") }
    var error by remember(sourceText, initialFrom) { mutableStateOf("") }
    var retry by remember(sourceText, initialFrom) { mutableIntStateOf(0) }

    LaunchedEffect(sourceText, from, retry, settings.translateOnline) {
        if (sourceText.isBlank()) return@LaunchedEffect
        error = ""
        result = ""
        stage = "model"
        val res = Tr27.translateSmart(
            context,
            settings.translateOnline,
            sourceText,
            from,
            Tr27.other(from)
        ) { st -> stage = st }
        stage = ""
        if (res.isSuccess) {
            result = res.getOrDefault("")
        } else {
            error = Tr27.friendlyError(res.exceptionOrNull())
        }
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "🌐 ترجمة: " + Tr27.pairLabel(from, Tr27.other(from)) +
                    if (settings.translateOnline) " • أوفلاين وأونلاين" else " • أوفلاين",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            if (onClose != null) {
                TextButton(onClick = onClose) { Text("✕") }
            }
        }
        when {
            stage == "model" -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "بيتأكد من نموذج اللغة (أول مرة ~٣٠ ميجا)…",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            stage == "translate" -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("بيترجم…", style = MaterialTheme.typography.bodySmall)
            }
            error.isNotBlank() -> {
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = { retry++ }) { Text("↻ جرّب تاني") }
            }
            result.isNotBlank() -> {
                Text(
                    result,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { from = Tr27.other(from) }) { Text("⇄ عكس الاتجاه") }
            if (result.isNotBlank()) {
                TextButton(onClick = {
                    Tr27.copy(context, result)
                    ToastCompat.show(context, "اتنسخت الترجمة")
                }) { Text("📋 نسخ الترجمة") }
            }
        }
    }
}

/** 5.27: نافذة ترجمة للملاحظات (قارئ الملاحظة / المحرر) بنفس آلية قارئ PDF. */
@Composable
fun Tr27Dialog(
    sourceText: String,
    initialFrom: String,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "ترجمة النص",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClose) { Text("إغلاق") }
                }
                Text(
                    sourceText.take(600) + (if (sourceText.length > 600) "…" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Spacer(Modifier.height(8.dp))
                Tr27Panel(
                    sourceText = sourceText,
                    initialFrom = initialFrom,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
