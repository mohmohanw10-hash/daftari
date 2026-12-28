package com.daftari.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import java.util.Locale

/** إعدادات القراءة بصوت: الصوت العربي والإنجليزي والسرعة ولغة القراءة ووضع الأونلاين (محفوظة). */
object TtsPrefs {

    private fun sp(ctx: Context) = ctx.getSharedPreferences("daftari_tts", Context.MODE_PRIVATE)

    /** الصوت العربي (نفس المفتاح القديم "voice" عشان الإعدادات القديمة تفضل شغالة). */
    fun voice(ctx: Context): String = sp(ctx).getString("voice", "") ?: ""

    fun setVoice(ctx: Context, name: String) {
        sp(ctx).edit().putString("voice", name).apply()
    }

    /** ٥٫٢٥: الصوت الإنجليزي. */
    fun voiceEn(ctx: Context): String = sp(ctx).getString("voice_en", "") ?: ""

    fun setVoiceEn(ctx: Context, name: String) {
        sp(ctx).edit().putString("voice_en", name).apply()
    }

    fun rate(ctx: Context): Float = sp(ctx).getFloat("rate", 1f).coerceIn(0.5f, 2f)

    fun setRate(ctx: Context, v: Float) {
        sp(ctx).edit().putFloat("rate", v.coerceIn(0.5f, 2f)).apply()
    }

    /** ٥٫٢٥: لغة القراءة: auto = حسب لغة النص / ar = عربي / en = إنجليزي. */
    fun langMode(ctx: Context): String {
        val v = sp(ctx).getString("lang_mode", "auto") ?: "auto"
        return if (v == "ar" || v == "en") v else "auto"
    }

    fun setLangMode(ctx: Context, v: String) {
        sp(ctx).edit().putString("lang_mode", if (v == "ar" || v == "en") v else "auto").apply()
    }

    /** ٥٫٢٥: auto = يستخدم أصوات الشبكة لو فيه نت (ويرجع للمحلي أوفلاين) / local = المحلي بس. */
    fun onlineMode(ctx: Context): String =
        if (sp(ctx).getString("online_mode", "auto") == "local") "local" else "auto"

    fun setOnlineMode(ctx: Context, v: String) {
        sp(ctx).edit().putString("online_mode", if (v == "local") "local" else "auto").apply()
    }
}

/** ٥٫٢٥: هل فيه نت دلوقتي؟ (لأصوات الكلام الأونلاين). */
fun isOnline(ctx: Context): Boolean {
    return try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val cap = cm.getNetworkCapabilities(net) ?: return false
        cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (e: Exception) {
        false
    }
}

/** قراءة أصوات المحرك من غير ما نخلي محرك شغال (لقسم الإعدادات). */
private class VoiceLoader(private val ctx: Context, private val onResult: (List<Voice>, String) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var done = false

    fun start(pkg: String) {
        var made: TextToSpeech? = null
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS && made != null) {
                finish(made, if (pkg.isBlank()) "محرك النظام" else "Google")
            } else {
                try {
                    made?.shutdown()
                } catch (e: Exception) {
                }
                if (pkg.isNotBlank()) start("") else finish(null, "")
            }
        }
        made = if (pkg.isBlank()) {
            TextToSpeech(ctx.applicationContext, listener)
        } else {
            TextToSpeech(ctx.applicationContext, listener, pkg)
        }
    }

    private fun finish(tts: TextToSpeech?, label: String) {
        if (done) return
        done = true
        val list = ArrayList<Voice>()
        try {
            tts?.voices?.forEach { v ->
                if (v.locale.language == "ar" || v.locale.language == "en") list.add(v)
            }
            if (list.isEmpty()) tts?.voices?.forEach { v -> list.add(v) }
        } catch (e: Exception) {
        }
        try {
            tts?.shutdown()
        } catch (e: Exception) {
        }
        val sorted = list.distinctBy { it.name }.sortedWith(
            compareBy<Voice> { it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
                .thenBy { it.name }
        )
        handler.post { onResult(sorted, label) }
    }
}

object TtsInventory {
    fun load(ctx: Context, onResult: (List<Voice>, String) -> Unit) {
        VoiceLoader(ctx, onResult).start("com.google.android.tts")
    }
}

/**
 * محرّك القراءة بصوت (٥٫٩ + ٥٫٢٥):
 * بيجرّب محرك Google للكلام الأول ولو مش موجود بيرجع لمحرك النظام.
 * ٥٫٢٥: بيقرا العربي بصوت عربي والإنجليزي بصوت إنجليزي، وممكن يبدّل الصوت لكل جملة
 * حسب لغتها (وضع «حسب لغة النص»)، وفيه اختيار عربي/إنجليزي ثابت. أصوات الشبكة
 * بتظهر وتشتغل لو فيه نت، ولو مفيش نت بيرجع للمحلي من غير خطأ.
 */
class ReadAloudEngine(private val ctx: Context) {

    private data class Seg(val range: IntRange, val lang: String)

    private var tts: TextToSpeech? = null
    private var text: String = ""
    private var segments: List<Seg> = emptyList()
    private var index: Int = 0
    private var playing: Boolean = false
    private var engineLabel: String = ""

    var voices: List<Voice> = emptyList()
        private set

    var onVoices: ((List<Voice>) -> Unit)? = null
    var onMark: ((IntRange?) -> Unit)? = null
    var onState: ((Boolean) -> Unit)? = null
    var onNotice: ((String) -> Unit)? = null

    val engineName: String get() = engineLabel

    /** بيهيّئ المحرك من غير ما ينطق حاجة (عشان قايمة الأصوات تظهر على طول). */
    fun warmUp() {
        ensure { }
    }

    fun start(
        body: String,
        voiceName: String = "",
        rate: Float = TtsPrefs.rate(ctx),
        from: Int = 0,
        langMode: String = TtsPrefs.langMode(ctx),
        voiceEn: String = TtsPrefs.voiceEn(ctx),
        onlineMode: String = TtsPrefs.onlineMode(ctx)
    ) {
        text = body
        segments = splitSegments(body, langMode)
        if (segments.isEmpty()) {
            onNotice?.invoke("مفيش كلام يتقرا في الملاحظة دي")
            return
        }
        index = indexAt(from)
        playing = true
        onState?.invoke(true)
        ensure {
            try {
                tts?.setSpeechRate(rate.coerceIn(0.5f, 2f))
            } catch (e: Exception) {
            }
            say(index)
        }
    }

    /** وقف مؤقت: بنسجّل مكان الوقوف ونرجعله لما يكمّل. */
    fun pause() {
        playing = false
        try {
            tts?.stop()
        } catch (e: Exception) {
        }
        onState?.invoke(false)
    }

    fun stop() {
        playing = false
        index = 0
        try {
            tts?.stop()
        } catch (e: Exception) {
        }
        onMark?.invoke(null)
        onState?.invoke(false)
    }

    fun setRate(v: Float) {
        try {
            tts?.setSpeechRate(v.coerceIn(0.5f, 2f))
        } catch (e: Exception) {
        }
    }

    fun shutdown() {
        playing = false
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
        }
        tts = null
    }

    // ---------------------------------------------------------------- داخلي

    private fun ensure(after: () -> Unit) {
        if (tts != null) {
            after()
            return
        }
        startEngine("com.google.android.tts", after)
    }

    private fun startEngine(pkg: String, after: () -> Unit) {
        var made: TextToSpeech? = null
        val callback = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS && made != null) {
                tts = made
                engineLabel = if (pkg.isBlank()) "محرك النظام" else "Google"
                prepareVoices()
                after()
            } else {
                try {
                    made?.shutdown()
                } catch (e: Exception) {
                }
                if (pkg.isNotBlank()) {
                    startEngine("", after)
                } else {
                    onNotice?.invoke("مفيش محرك كلام على الموبايل — نزّل «Google Speech Services» من المتجر")
                }
            }
        }
        made = if (pkg.isBlank()) {
            TextToSpeech(ctx.applicationContext, callback)
        } else {
            TextToSpeech(ctx.applicationContext, callback, pkg)
        }
    }

    private fun prepareVoices() {
        val t = tts ?: return
        val list = ArrayList<Voice>()
        try {
            t.voices?.forEach { v ->
                val l = v.locale.language
                if (l == "ar" || l == "en") list.add(v)
            }
            if (list.isEmpty()) t.voices?.forEach { v -> list.add(v) }
        } catch (e: Exception) {
            list.clear()
        }
        val sorted = list.distinctBy { it.name }.sortedWith(
            compareBy<Voice> { it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
                .thenBy { it.name }
        )
        voices = sorted
        onVoices?.invoke(sorted)
    }

    /** ٥٫٢٥: يقفل صوت اللغة المطلوبة ويطبّق الصوت المحفوظ ليها، ويرجع لمحلي لو الشبكة مش متاحة. */
    private fun pickVoice(lang: String, allowNetwork: Boolean): Voice? {
        val wanted = if (lang == "en") TtsPrefs.voiceEn(ctx) else TtsPrefs.voice(ctx)
        val usable = voices.filter {
            it.locale.language == lang && (allowNetwork || !it.isNetworkConnectionRequired)
        }
        if (wanted.isNotBlank()) {
            usable.firstOrNull { it.name == wanted }?.let { return it }
        }
        return usable.filter { !it.isNetworkConnectionRequired }
            .sortedByDescending { it.quality }
            .firstOrNull()
            ?: usable.sortedByDescending { it.quality }.firstOrNull()
    }

    private fun applyVoiceFor(lang: String) {
        val t = tts ?: return
        if (voices.isEmpty()) prepareVoices()
        val allowNet = TtsPrefs.onlineMode(ctx) != "local" && isOnline(ctx)
        val v = pickVoice(lang, allowNet)
        try {
            if (v != null) {
                t.setVoice(v)
            } else {
                t.setLanguage(if (lang == "en") Locale.US else Locale("ar"))
            }
        } catch (e: Exception) {
        }
    }

    private fun indexAt(from: Int): Int {
        if (from <= 0) return 0
        val i = segments.indexOfFirst { from >= it.range.first && from <= it.range.last + 1 }
        return if (i < 0) 0 else i
    }

    private fun say(i: Int) {
        if (!playing) return
        val t = tts ?: return
        if (i >= segments.size) {
            playing = false
            onMark?.invoke(null)
            onState?.invoke(false)
            return
        }
        index = i
        val seg = segments[i]
        val body = text.substring(seg.range.first, seg.range.last + 1)
        onMark?.invoke(seg.range)
        try {
            applyVoiceFor(seg.lang)
            t.setOnUtteranceProgressListener(listener)
            val params = Bundle()
            params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
            t.speak(body, TextToSpeech.QUEUE_FLUSH, params, "c$i")
        } catch (e: Exception) {
            onNotice?.invoke("المحرك رفض يقرا النص ده")
            playing = false
            onState?.invoke(false)
        }
    }

    private val listener = object : UtteranceProgressListener() {

        override fun onStart(utteranceId: String?) {
        }

        override fun onDone(utteranceId: String?) {
            val i = utteranceId?.removePrefix("c")?.toIntOrNull() ?: return
            if (!playing) return
            if (i == index) say(i + 1)
        }

        override fun onError(utteranceId: String?) {
            playing = false
            onState?.invoke(false)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            playing = false
            onState?.invoke(false)
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            val i = utteranceId?.removePrefix("c")?.toIntOrNull() ?: return
            val seg = segments.getOrNull(i) ?: return
            // 5.26.2: التظليل على الجملة كاملة مش كلمة كلمة — والجملة الجاية بتتظلل كلها أول ما تبدأ.
            onMark?.invoke(seg.range)
        }
    }

    /** تقسيم النص لجُمل قصيرة: عند علامة وقف، أو كل ١٨٠ حرف. */
    private fun splitChunks(body: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        if (body.isBlank()) return out
        var start = 0
        var i = 0
        while (i < body.length) {
            val c = body[i]
            val decimal = c == '.' && i > 0 && i + 1 < body.length && body[i - 1].isDigit() && body[i + 1].isDigit()
            // 5.26.2: الجملة كاملة لحد علامة الوقف (مش كل ١٨٠ حرف) عشان التظليل يبقى على الجملة كلها.
            val hardStop = !decimal && (c == '.' || c == '!' || c == '?' || c == '؟' || c == '۔' || c == '\n' || c == '؛')
            val softStop = c == ':' || c == '…'
            val long = i - start >= 220
            if ((hardStop && i - start >= 8) || (softStop && i - start >= 24) || long) {
                out.add(start..i)
                start = i + 1
            }
            i++
        }
        if (start < body.length) out.add(start..(body.length - 1))
        return out.filter { it.last >= it.first && body.substring(it.first, it.last + 1).isNotBlank() }
    }

    private fun isArabicLetter(c: Char): Boolean =
        c in '\u0600'..'\u06FF' && Character.isLetter(c)

    private fun isLatinLetter(c: Char): Boolean =
        (c in 'A'..'Z') || (c in 'a'..'z') || (c in '\u00C0'..'\u024F' && Character.isLetter(c))

    private fun scriptOfChar(c: Char): String = when {
        isArabicLetter(c) -> "ar"
        isLatinLetter(c) -> "en"
        else -> ""
    }

    private fun scriptOf(s: String): String {
        var ar = false
        var en = false
        for (c in s) {
            when (scriptOfChar(c)) {
                "ar" -> ar = true
                "en" -> en = true
            }
        }
        return when {
            ar && en -> "mixed"
            ar -> "ar"
            en -> "en"
            else -> ""
        }
    }

    /** ٥٫٢٥: تقسيم الجزء اللي فيه لغتين لنُصوص بلغة واحدة عشان كل جزء ياخد صوته. */
    private fun splitRuns(body: String, r: IntRange): List<Seg> {
        val out = ArrayList<Seg>()
        var start = r.first
        var cur = ""
        for (i in r.first..r.last) {
            val sc = scriptOfChar(body[i])
            if (sc.isEmpty()) continue
            if (cur.isEmpty()) {
                cur = sc
                continue
            }
            if (sc != cur) {
                if (i > start) {
                    val txt = body.substring(start, i)
                    if (txt.isNotBlank()) out.add(Seg(start..(i - 1), cur))
                }
                start = i
                cur = sc
            }
        }
        if (start <= r.last) {
            val txt = body.substring(start, r.last + 1)
            if (txt.isNotBlank()) out.add(Seg(start..r.last, cur.ifEmpty { "ar" }))
        }
        return out
    }

    private fun splitSegments(body: String, langMode: String): List<Seg> {
        val chunks = splitChunks(body)
        if (langMode == "ar" || langMode == "en") return chunks.map { Seg(it, langMode) }
        val out = ArrayList<Seg>()
        for (r in chunks) {
            val sub = body.substring(r.first, r.last + 1)
            val sc = scriptOf(sub)
            if (sc == "ar" || sc == "en") {
                out.add(Seg(r, sc))
            } else if (sc == "mixed") {
                out.addAll(splitRuns(body, r))
            } else {
                out.add(Seg(r, "ar"))
            }
        }
        return out
    }
}

/**
 * ٥٫٢٥: لوحة إعدادات القراءة بصوت (لغة القراءة، وضع الأونلاين، الصوت العربي والإنجليزي، السرعة).
 * مستخدمة في نافذة القراءة وفي الإعدادات.
 */
@Composable
fun TtsSettingsPanel(
    voices: List<Voice>,
    engineLabel: String = "",
    onRate: (Float) -> Unit = {}
) {
    val context = LocalContext.current
    var rate by remember { mutableFloatStateOf(TtsPrefs.rate(context)) }
    var langMode by remember { mutableStateOf(TtsPrefs.langMode(context)) }
    var onlineMode by remember { mutableStateOf(TtsPrefs.onlineMode(context)) }
    var voiceAr by remember { mutableStateOf(TtsPrefs.voice(context)) }
    var voiceEn by remember { mutableStateOf(TtsPrefs.voiceEn(context)) }
    var menu by remember { mutableStateOf("") }
    val online = isOnline(context)
    val allowNet = online && onlineMode != "local"

    Text("لغة القراءة:", style = MaterialTheme.typography.labelMedium)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("auto" to "حسب لغة النص", "ar" to "عربي", "en" to "إنجليزي").forEach { pair ->
            FilterChip(
                selected = langMode == pair.first,
                onClick = {
                    langMode = pair.first
                    TtsPrefs.setLangMode(context, pair.first)
                },
                label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
    Text(
        "العربي بيتقرا بصوت عربي والإنجليزي بصوت إنجليزي. «حسب لغة النص» بيبدّل الصوت لوحده لكل جملة بلغتها، " +
            "ولو اخترت عربي أو إنجليزي كل النص بيتقرا بالصوت ده.",
        style = MaterialTheme.typography.labelSmall
    )

    Text("الأصوات أونلاين:", style = MaterialTheme.typography.labelMedium)
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("auto" to "أونلاين لو فيه نت", "local" to "محلي فقط").forEach { pair ->
            FilterChip(
                selected = onlineMode == pair.first,
                onClick = {
                    onlineMode = pair.first
                    TtsPrefs.setOnlineMode(context, pair.first)
                },
                label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
    Text(
        if (online) "متصل بالنت: أصوات الشبكة عالية الجودة ظاهرة كاختيارات زيادة. لو النت قطع التطبيق بيرجع للمحلي لوحده."
        else "مش متصل بالنت دلوقتي: الأصوات المحلية شغالة، وأصوات الشبكة بتظهر تاني أول ما النت يرجع.",
        style = MaterialTheme.typography.labelSmall
    )

    fun voiceLabel(lang: String, saved: String): String {
        val v = voices.firstOrNull { it.name == saved }
        return if (saved.isBlank()) "الافتراضي"
        else if (v == null) "محفوظ"
        else (v.locale.displayName + (if (v.isNetworkConnectionRequired) " • أونلاين" else ""))
    }

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.weight(1f)) {
            TextButton(onClick = { menu = if (menu == "ar") "" else "ar" }) {
                Text("🎙 العربي: " + voiceLabel("ar", voiceAr), style = MaterialTheme.typography.labelSmall)
            }
            DropdownMenu(expanded = menu == "ar", onDismissRequest = { menu = "" }) {
                DropdownMenuItem(
                    text = { Text("الصوت الافتراضي") },
                    onClick = {
                        voiceAr = ""
                        TtsPrefs.setVoice(context, "")
                        menu = ""
                    }
                )
                voices.filter {
                    it.locale.language == "ar" && (allowNet || !it.isNetworkConnectionRequired)
                }.take(30).forEach { v ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                v.locale.displayName +
                                    (if (v.isNetworkConnectionRequired) " • أونلاين" else " • محلي") +
                                    " • " + v.name
                            )
                        },
                        onClick = {
                            voiceAr = v.name
                            TtsPrefs.setVoice(context, v.name)
                            menu = ""
                        }
                    )
                }
            }
        }
        Box(Modifier.weight(1f)) {
            TextButton(onClick = { menu = if (menu == "en") "" else "en" }) {
                Text("🎙 الإنجليزي: " + voiceLabel("en", voiceEn), style = MaterialTheme.typography.labelSmall)
            }
            DropdownMenu(expanded = menu == "en", onDismissRequest = { menu = "" }) {
                DropdownMenuItem(
                    text = { Text("الصوت الافتراضي") },
                    onClick = {
                        voiceEn = ""
                        TtsPrefs.setVoiceEn(context, "")
                        menu = ""
                    }
                )
                voices.filter {
                    it.locale.language == "en" && (allowNet || !it.isNetworkConnectionRequired)
                }.take(30).forEach { v ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                v.locale.displayName +
                                    (if (v.isNetworkConnectionRequired) " • أونلاين" else " • محلي") +
                                    " • " + v.name
                            )
                        },
                        onClick = {
                            voiceEn = v.name
                            TtsPrefs.setVoiceEn(context, v.name)
                            menu = ""
                        }
                    )
                }
            }
        }
    }
    if (engineLabel.isNotBlank()) {
        Text("المحرك: " + engineLabel, style = MaterialTheme.typography.labelSmall)
    }

    Text(
        "السرعة: " + String.format(Locale.US, "%.1f", rate) + "×",
        style = MaterialTheme.typography.labelSmall
    )
    Slider(
        value = rate,
        onValueChange = {
            rate = it
            TtsPrefs.setRate(context, it)
            onRate(it)
        },
        valueRange = 0.5f..2f,
        steps = 14
    )
}

/**
 * 5.26.2: نافذة القراءة بصوت — نص كبير بياخد أغلب الشاشة، بيظلّل الجملة اللي بتتقرا كلها
 * (في كل أماكن القراءة بصوت: قارئ الروابط والملاحظات و PDF)، وبيتابعها لوحده لما تقرب من آخر الشاشة.
 * إعدادات الصوت ورا زر «⚙ الإعدادات ▾» (مطوية افتراضيًا).
 */
@Composable
fun ReadAloudDialog(
    text: String,
    title: String = "اقرأ بصوت",
    onClose: () -> Unit,
    onMark: ((IntRange?) -> Unit)? = null
) {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val engine = remember { ReadAloudEngine(context) }

    var playing by remember { mutableStateOf(false) }
    var mark by remember { mutableStateOf<IntRange?>(null) }
    var voices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var engineLabel by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var settingsOpen by remember { mutableStateOf(!settings.ttsSettingsCollapsed) }
    val scroll = rememberScrollState()
    val layoutRef = remember { arrayOfNulls<TextLayoutResult>(1) }
    var viewportH by remember { mutableIntStateOf(0) }

    engine.onVoices = { list -> voices = list }
    engine.onMark = { m ->
        mark = m
        onMark?.invoke(m)
    }
    engine.onState = { playing = it }
    engine.onNotice = { notice = it }

    DisposableEffect(Unit) {
        engine.warmUp()
        onDispose {
            engine.shutdown()
            onMark?.invoke(null)
        }
    }

    val highlighted = remember(text, mark) {
        buildAnnotatedString {
            val m = mark
            if (m == null || m.first >= text.length || text.isEmpty()) {
                append(text)
            } else {
                val s = m.first.coerceIn(0, text.length)
                val e = (m.last + 1).coerceIn(s, text.length)
                append(text.substring(0, s))
                withStyle(SpanStyle(background = Color(0xFFFFD54F), color = Color(0xFF1E2430))) {
                    append(text.substring(s, e))
                }
                append(text.substring(e))
            }
        }
    }

    // 5.26.2: التمرير التلقائي — أول ما الجملة اللي بتتقرا تقرب من آخر الشاشة بسطر، النص ينزل لوحده عشان الجملة الجاية تبقى ظاهرة.
    LaunchedEffect(mark, settingsOpen, viewportH, text, settings.readerAutoScroll) {
        val m = mark ?: return@LaunchedEffect
        if (!settings.readerAutoScroll) return@LaunchedEffect
        if (text.isEmpty()) return@LaunchedEffect
        val lay = layoutRef[0] ?: return@LaunchedEffect
        val vh = viewportH
        if (vh <= 0) return@LaunchedEffect
        val s = m.first.coerceIn(0, text.length - 1)
        val e = (m.last + 1).coerceIn(s, text.length)
        val l1 = lay.getLineForOffset(s)
        val l2 = lay.getLineForOffset((e - 1).coerceAtLeast(s))
        val lineTop = lay.getLineTop(l1)
        val lineBottom = lay.getLineBottom(l2)
        val lineH = (lay.getLineBottom(l1) - lineTop).coerceAtLeast(1f)
        val cur = scroll.value.toFloat()
        val viewBottom = cur + vh.toFloat()
        if (lineBottom > viewBottom - lineH || lineTop < cur) {
            val target = (lineTop - vh / 3f).toInt().coerceAtLeast(0).coerceAtMost(scroll.maxValue)
            scroll.animateScrollTo(target)
        }
    }

    fun play() {
        notice = ""
        engineLabel = engine.engineName
        engine.setRate(TtsPrefs.rate(context))
        engine.start(
            body = text,
            voiceName = TtsPrefs.voice(context),
            rate = TtsPrefs.rate(context),
            from = mark?.first ?: 0,
            langMode = TtsPrefs.langMode(context),
            voiceEn = TtsPrefs.voiceEn(context),
            onlineMode = TtsPrefs.onlineMode(context)
        )
    }

    Dialog(
        onDismissRequest = {
            engine.stop()
            onClose()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "🔊 " + title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = {
                        engine.stop()
                        onClose()
                    }) { Text("تم") }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        if (playing) engine.pause() else play()
                    }) { Text(if (playing) "⏸ وقف مؤقت" else if (mark != null) "▶ كمّل" else "▶ اقرأ") }
                    TextButton(onClick = {
                        engine.stop()
                        mark = null
                    }) { Text("⏹ إيقاف") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { settingsOpen = !settingsOpen }) {
                        Text(if (settingsOpen) "⚙ الإعدادات ▴" else "⚙ الإعدادات ▾")
                    }
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .onSizeChanged { viewportH = it.height }
                        .padding(10.dp)
                ) {
                    Text(
                        highlighted,
                        style = MaterialTheme.typography.bodyLarge,
                        onTextLayout = { layoutRef[0] = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scroll)
                    )
                }

                if (settingsOpen) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 6.dp)
                    ) {
                        TtsSettingsPanel(
                            voices = voices,
                            engineLabel = engineLabel,
                            onRate = { engine.setRate(it) }
                        )
                    }
                }

                if (notice.isNotBlank()) {
                    Text(notice, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                } else {
                    Text(
                        "بيظلّل الجملة اللي بتتقرا كلها وبيتنقل للجملة اللي بعدها لوحده، والنص بينزل مع القراءة. " +
                            "الجودة بتعتمد على محرك الكلام اللي على الموبايل — أصوات Google الشبكية أوضح ومحتاجة إنترنت.",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}
