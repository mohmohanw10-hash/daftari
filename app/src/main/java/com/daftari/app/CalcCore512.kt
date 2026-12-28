package com.daftari.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

import java.util.Locale

/**
 * سطر في شريط الحاسبة: total = سطر مجموع، start = أول سطر في عملية مستقلة
 * (بعد «↵» الرصيد بيبدأ من السطر ده بدل ما يكمل على اللي قبله).
 */
data class CalcLine(
    val op: String,
    val text: String,
    val label: String = "",
    val total: Boolean = false,
    val start: Boolean = false
)

/** ورقة عمل واحدة: ليها شريطها وذاكرتها ووقتها. */
data class CalcDoc(
    val id: String,
    val name: String,
    val at: Long,
    val lines: List<CalcLine>,
    val memory: Double
)

/**
 * تخزين أوراق الحاسبة (٥٫١١): قايمة مستندات، كل واحد بشريطه وذاكرته،
 * والورقة اللي اتفتحت آخر مرة هي اللي تفتح أول مرة.
 */
object CalcDocs {

    private fun sp(ctx: Context) = ctx.getSharedPreferences("daftari_calc", Context.MODE_PRIVATE)

    fun stamp(at: Long): String =
        SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.US).format(Date(at))

    fun load(ctx: Context): List<CalcDoc> {
        val raw = sp(ctx).getString("docs", "") ?: ""
        val out = ArrayList<CalcDoc>()
        if (raw.isNotBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val lines = ArrayList<CalcLine>()
                    val la = o.optJSONArray("lines")
                    if (la != null) {
                        for (j in 0 until la.length()) {
                            val lo = la.optJSONObject(j) ?: continue
                            lines.add(
                                CalcLine(
                                    lo.optString("o", "+"),
                                    lo.optString("t", ""),
                                    lo.optString("l", ""),
                                    lo.optBoolean("s", false),
                                    lo.optBoolean("g", false)
                                )
                            )
                        }
                    }
                    out.add(
                        CalcDoc(
                            o.optString("id", "d$i"),
                            o.optString("name", "ورقة"),
                            o.optLong("at", System.currentTimeMillis()),
                            lines,
                            o.optDouble("mem", 0.0)
                        )
                    )
                }
            }
        }
        if (out.isEmpty()) {
            // هجرة من ٥٫٩: كان شريط واحد مش محفوظ في مستندات
            out.add(
                CalcDoc(
                    "d1",
                    "Calculation",
                    System.currentTimeMillis(),
                    legacy(ctx),
                    legacyMemory(ctx)
                )
            )
        }
        return out
    }

    fun save(ctx: Context, docs: List<CalcDoc>) {
        val arr = JSONArray()
        for (d in docs) {
            val o = JSONObject()
            o.put("id", d.id)
            o.put("name", d.name)
            o.put("at", d.at)
            o.put("mem", d.memory)
            val la = JSONArray()
            for (l in d.lines) {
                val lo = JSONObject()
                lo.put("o", l.op)
                lo.put("t", l.text)
                lo.put("l", l.label)
                lo.put("s", l.total)
                lo.put("g", l.start)
                la.put(lo)
            }
            o.put("lines", la)
            arr.put(o)
        }
        sp(ctx).edit().putString("docs", arr.toString()).apply()
    }

    fun currentId(ctx: Context): String = sp(ctx).getString("cur", "") ?: ""

    fun setCurrentId(ctx: Context, id: String) {
        sp(ctx).edit().putString("cur", id).apply()
    }

    private fun legacy(ctx: Context): List<CalcLine> {
        val raw = sp(ctx).getString("tape", "") ?: ""
        if (raw.isBlank()) return emptyList()
        val out = ArrayList<CalcLine>()
        for (row in raw.split("\n")) {
            if (row.isBlank()) continue
            val f = row.split("\u0001")
            if (f.size < 4) continue
            out.add(CalcLine(f[0], f[1], f[2], f[3] == "1"))
        }
        return out
    }

    private fun legacyMemory(ctx: Context): Double =
        sp(ctx).getString("memory", "0")?.toDoubleOrNull() ?: 0.0
}

/** إعدادات الحاسبة المحفوظة (وضع، صوت، مظهر، زر مخصص) + وصول الشريط الحالي. */
object CalcStore {

    private fun sp(ctx: Context) = ctx.getSharedPreferences("daftari_calc", Context.MODE_PRIVATE)

    fun mode(ctx: Context): String = sp(ctx).getString("mode", "K1") ?: "K1"

    fun setMode(ctx: Context, v: String) {
        sp(ctx).edit().putString("mode", v).apply()
    }

    fun sound(ctx: Context): Int =
        sp(ctx).getInt("sound", 0).coerceIn(0, CalcSound.names.size - 1)

    fun setSound(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("sound", v.coerceIn(0, CalcSound.names.size - 1)).apply()
    }

    /** قوة صوت الأزرار من ٠ لـ1.5 (الزيادة بتاخد النسخة الأعلي). */
    fun gain(ctx: Context): Float = sp(ctx).getFloat("gain", 0.9f).coerceIn(0f, 1.5f)

    fun setGain(ctx: Context, v: Float) {
        sp(ctx).edit().putFloat("gain", v.coerceIn(0f, 1.5f)).apply()
    }

    /** ٥٫٣٧: حجم خط الآلة الحاسبة العادية (٪ من الحجم الأصلي) — ١٠٠ / ١١٥ / ١٣٠ / ١٤٥. */
    fun fontSize(ctx: Context): Int = sp(ctx).getInt("font_size", 115).coerceIn(100, 150)

    fun setFontSize(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("font_size", v.coerceIn(100, 150)).apply()
    }

    /** ٥٫٣٩: حجم خط الكلام العربي المكتوب جنب الرقم في سطر الشريط (٪ من ١٥sp) — ١٠٠ / ١٤٠ / ١٧٠ / ٢٠٠. */
    fun textSize(ctx: Context): Int = sp(ctx).getInt("text_size", 140).coerceIn(100, 220)

    fun setTextSize(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("text_size", v.coerceIn(100, 220)).apply()
    }

    /** مظهر الحاسبة: paper / metal / metalDark / retro / flat / night. */
    fun skin(ctx: Context): String {
        val v = sp(ctx).getString("skin", "paper") ?: "paper"
        return if (v == "dark") "night" else if (C_SKINS.any { it.id == v }) v else "paper"
    }

    fun setSkin(ctx: Context, v: String) {
        val safe = if (C_SKINS.any { it.id == v }) v else "paper"
        sp(ctx).edit().putString("skin", safe).apply()
    }

    fun custom(ctx: Context): String = sp(ctx).getString("custom", "") ?: ""

    fun setCustom(ctx: Context, id: String) {
        sp(ctx).edit().putString("custom", id).apply()
    }

    // ------------------------------------------------ الورقة الحالية (متوافق مع الشاشات القديمة)

    fun current(ctx: Context): CalcDoc? {
        val docs = CalcDocs.load(ctx)
        if (docs.isEmpty()) return null
        val id = CalcDocs.currentId(ctx)
        return docs.firstOrNull { it.id == id } ?: docs.first()
    }

    fun memory(ctx: Context): Double = current(ctx)?.memory ?: 0.0

    fun setMemory(ctx: Context, v: Double) {
        val docs = CalcDocs.load(ctx).toMutableList()
        if (docs.isEmpty()) return
        val id = CalcDocs.currentId(ctx)
        val i = docs.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it }
        docs[i] = docs[i].copy(memory = v)
        CalcDocs.save(ctx, docs)
    }

    fun tape(ctx: Context): List<CalcLine> = current(ctx)?.lines ?: emptyList()

    fun setTape(ctx: Context, lines: List<CalcLine>) {
        val docs = CalcDocs.load(ctx).toMutableList()
        if (docs.isEmpty()) return
        val id = CalcDocs.currentId(ctx)
        val i = docs.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it }
        docs[i] = docs[i].copy(lines = lines, at = System.currentTimeMillis())
        CalcDocs.save(ctx, docs)
    }
}

/**
 * صوت أزرار ميكانيكي تقيل: طبقتين — رشّة نويز قصيرة + طرقة واطية —
 * بيتولّد جوه التطبيق على AudioTrack بقوة عالية، والقوة بتتظبط من المفتاح.
 */
object CalcSound {

    // 5.19: ٩ مجموعات صوت — كلها على مسار الموسيقى وبتتطبع للذروة
    val names = listOf(
        "ميكانيكية حادة",
        "ميكانيكية تقيلة",
        "حاسبة قديمة",
        "كيبورد كمبيوتر",
        "بيل خفيف",
        "تكة بكرة",
        "طبلة خشب",
        "زنبرك معدني",
        "نقرة بلاستيك"
    )

    private val RATE = 44100
    private val PI2 = 2.0 * Math.PI

    // مخزون الصوت: مفتاح "رقم المجموعة:عالي"
    private val tracks = HashMap<String, AudioTrack>()

    fun play(set: Int, gain: Float = 1f) {
        try {
            val hot = gain > 1.001f
            val t = track(set, hot) ?: return
            t.setVolume(if (hot) 1f else gain.coerceIn(0f, 1f))
            t.stop()
            t.reloadStaticData()
            t.play()
        } catch (e: Exception) {
            // بعض الأجهزة بترفض الصوت — نتجاهل
        }
    }

    fun preview(set: Int) {
        play(set, 1f)
    }

    fun release() {
        for (t in tracks.values) runCatching { t.release() }
        tracks.clear()
    }

    private fun track(set: Int, hot: Boolean): AudioTrack? {
        val safeSet = set.coerceIn(0, names.size - 1)
        val key = safeSet.toString() + if (hot) ":hot" else ":std"
        tracks[key]?.let { return it }
        return try {
            val pcm = synth(safeSet, if (hot) 3.4 else 2.0)
            val bytes = ByteArray(pcm.size * 2)
            for (i in pcm.indices) {
                val v = pcm[i].toInt()
                bytes[i * 2] = (v and 0xFF).toByte()
                bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val t = AudioTrack(attrs, format, bytes.size, AudioTrack.MODE_STATIC, 0)
            t.write(bytes, 0, bytes.size)
            t.setVolume(1f)
            tracks[key] = t
            t
        } catch (e: Exception) {
            null
        }
    }

    /**
     * تركيب الموجة: طبقات (نويز/نغمة/طرقة) لكل مجموعة، وبعدها limiter
     * ناعم (tanh) عشان ما يحصلش تشبع، وتطبيع للذروة عشان أعلى صوت من غير قطع.
     */
    private fun synth(set: Int, drive: Double): ShortArray {
        val dur = when (set) {
            4 -> 0.18
            5 -> 0.12
            2 -> 0.10
            6 -> 0.26
            7 -> 0.16
            8 -> 0.095
            else -> 0.085
        }
        val n = (RATE * dur).toInt()
        val buf = DoubleArray(n)
        val rnd = java.util.Random(set * 131L + 17L)
        var lp = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / RATE
            var v = 0.0
            when (set) {
                0 -> {
                    // ميكانيكية حادة: نقرة عالية جدًا + جسم خفيف
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.42 + noise * 0.58
                    v = lp * Math.exp(-t / 0.0011) * 0.95 +
                        Math.sin(PI2 * 3200.0 * t) * Math.exp(-t / 0.0008) * 0.55 +
                        Math.sin(PI2 * 118.0 * t) * Math.exp(-t / 0.005) * 0.45
                }
                1 -> {
                    // ميكانيكية تقيلة: طرقة واطية وذيل أطول
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.74 + noise * 0.26
                    v = lp * Math.exp(-t / 0.0028) * 0.85 +
                        Math.sin(PI2 * 82.0 * t) * Math.exp(-t / 0.034) * 1.05 +
                        Math.sin(PI2 * 2150.0 * t) * Math.exp(-t / 0.0016) * 0.42
                }
                2 -> {
                    // حاسبة قديمة: بيب مربع قصير زي الآلات القديمة
                    val sq = if (Math.sin(PI2 * 1245.0 * t) >= 0.0) 1.0 else -1.0
                    val gate = if (t > 0.075) 0.0 else 1.0
                    v = (sq * Math.exp(-t / 0.030) * 0.60 +
                        Math.sin(PI2 * 2490.0 * t) * Math.exp(-t / 0.011) * 0.22) * gate
                }
                3 -> {
                    // كيبورد كمبيوتر: نقرة جافة قصيرة برنين بلاستيك
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.30 + noise * 0.70
                    v = lp * Math.exp(-t / 0.0009) * 0.85 +
                        Math.sin(PI2 * 1750.0 * t) * Math.exp(-t / 0.0021) * 0.55 +
                        Math.sin(PI2 * 430.0 * t) * Math.exp(-t / 0.0075) * 0.30
                }
                4 -> {
                    // بيل خفيف: نغمة نقية بتوابع
                    v = Math.sin(PI2 * 1760.0 * t) * Math.exp(-t / 0.060) * 0.80 +
                        Math.sin(PI2 * 2640.0 * t) * Math.exp(-t / 0.032) * 0.32 +
                        Math.sin(PI2 * 3520.0 * t) * Math.exp(-t / 0.015) * 0.14
                }
                6 -> {
                    // طبلة خشب: طرقة واطية دافية وذيل قصير
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.86 + noise * 0.14
                    v = lp * Math.exp(-t / 0.0045) * 0.95 +
                        Math.sin(PI2 * 148.0 * t) * Math.exp(-t / 0.058) * 1.15 +
                        Math.sin(PI2 * 690.0 * t) * Math.exp(-t / 0.0075) * 0.35
                }
                7 -> {
                    // زنبرك معدني: رنين عالي بيرن
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.5 + noise * 0.5
                    v = lp * Math.exp(-t / 0.0012) * 0.75 +
                        Math.sin(PI2 * 2380.0 * t) * Math.exp(-t / 0.05) * 0.62 +
                        Math.sin(PI2 * 3170.0 * t) * Math.exp(-t / 0.034) * 0.40 +
                        Math.sin(PI2 * 1520.0 * t) * Math.exp(-t / 0.062) * 0.22
                }
                8 -> {
                    // نقرة بلاستيك: حادة وجافة
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.34 + noise * 0.66
                    v = lp * Math.exp(-t / 0.0011) * 0.95 +
                        Math.sin(PI2 * 1180.0 * t) * Math.exp(-t / 0.0026) * 0.45 +
                        Math.sin(PI2 * 520.0 * t) * Math.exp(-t / 0.006) * 0.30
                }
                else -> {
                    // تكة بكرة: نقرتين ورا بعض بمسافة ٣٢ مللي
                    val t2 = t - 0.032
                    val e1 = Math.exp(-t / 0.0022)
                    val e2 = if (t2 > 0.0) Math.exp(-t2 / 0.0018) else 0.0
                    val noise = rnd.nextDouble() * 2.0 - 1.0
                    lp = lp * 0.58 + noise * 0.42
                    v = lp * (e1 * 0.85 + e2 * 0.70) + Math.sin(PI2 * 900.0 * t) * e1 * 0.40
                }
            }
            buf[i] = v * drive
        }

        // limiter ناعم + تطبيع للذروة
        var peak = 0.0
        for (i in buf.indices) {
            val x = Math.tanh(buf[i])
            buf[i] = x
            val a = Math.abs(x)
            if (a > peak) peak = a
        }
        val k = if (peak > 1e-9) 0.985 / peak else 1.0
        val out = ShortArray(n)
        for (i in out.indices) {
            out[i] = (buf[i] * k * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }
}

// ------------------------------------------------------------------ المظاهر

class CalcSkin(
    val id: String,
    val title: String,
    val paper: Color,
    val rule: Color,
    val ink: Color,
    val soft: Color,
    val accent: Color,
    val keyNum: Color,
    val keyOp: Color,
    val keyPale: Color,
    val keyAc: Color,
    val keyDel: Color,
    val edge: Color,
    val metal: Boolean,
    /** مظهر غامق: أسطح غامقة ونص فاتح */
    val dark: Boolean = false,
    /** نصف قطر الأزرار بالـdp — ده اللي بيغيّر شكل الزر مش لونه بس */
    val radius: Float = 12f,
    /** خط أحادي المسافة (ريترو) */
    val mono: Boolean = false,
    /** من غير تدرّج ولا ظل (فلات) */
    val flat: Boolean = false,
    /** 5.19: حواف بارزة على الأزرار (bevel): حد فاتح فوق وحد غامق تحت */
    val bevel: Boolean = false
)

internal val C_SKIN_PAPER = CalcSkin(
    "paper", "ورق كلاسيك",
    Color(0xFFEEEDF2), Color(0xFFDCE2EE), Color(0xFF1E2430), Color(0xFF4E5766),
    Color(0xFF2E63A8), Color(0xFFFCFCFE), Color(0xFFC9D8E8), Color(0xFFDEE4F0),
    Color(0xFFC9642A), Color(0xFF6C7F96), Color(0xFFAEB7C6), false,
    dark = false, radius = 12f
)

internal val C_SKIN_METAL = CalcSkin(
    "metal", "معدني فاتح",
    Color(0xFFE6EAEF), Color(0xFFCBD2DC), Color(0xFF12161B), Color(0xFF3F4855),
    Color(0xFF1F5BA6), Color(0xFFF2F5F9), Color(0xFFB9CADD), Color(0xFFD5DCE5),
    Color(0xFFC05E28), Color(0xFF5E7288), Color(0xFF98A4B4), true,
    dark = false, radius = 14f
)

internal val C_SKIN_METAL_DARK = CalcSkin(
    "metalDark", "معدني غامق",
    Color(0xFF1B1F25), Color(0xFF2E3742), Color(0xFFF2F6FB), Color(0xFFB9C4D2),
    Color(0xFF7FB6FF), Color(0xFF3A424C), Color(0xFF46586E), Color(0xFF333B45),
    Color(0xFFC0692E), Color(0xFF55677C), Color(0xFF6B7887), true,
    dark = true, radius = 14f
)

internal val C_SKIN_RETRO = CalcSkin(
    "retro", "ريترو",
    Color(0xFFC9C3AC), Color(0xFFB3AC93), Color(0xFF2A2A24), Color(0xFF4A4A3E),
    Color(0xFF7A4E1E), Color(0xFFE8E3D2), Color(0xFFB9B49B), Color(0xFFCFC9B2),
    Color(0xFFB4552A), Color(0xFF8A8570), Color(0xFF8E8871), false,
    dark = false, radius = 2f, mono = true
)

internal val C_SKIN_FLAT = CalcSkin(
    "flat", "فلات حديث",
    Color(0xFFFFFFFF), Color(0xFFEDF0F4), Color(0xFF0F172A), Color(0xFF4A5568),
    Color(0xFF2563EB), Color(0xFFF4F6FA), Color(0xFFDCE7FB), Color(0xFFE9EDF4),
    Color(0xFFEF4444), Color(0xFF64748B), Color(0xFFE2E8F0), false,
    dark = false, radius = 8f, flat = true
)

internal val C_SKIN_NIGHT = CalcSkin(
    "night", "ليلي عالي التباين",
    Color(0xFF07090C), Color(0xFF1B222B), Color(0xFFFFFFFF), Color(0xFFC9D3DF),
    Color(0xFF8CC6FF), Color(0xFF20262E), Color(0xFF2B3A4E), Color(0xFF171C23),
    Color(0xFFE0621F), Color(0xFF5C7080), Color(0xFF4E6070), false,
    dark = true, radius = 12f
)

internal val C_SKIN_MECH_METAL = CalcSkin(
    "mechMetal", "معدني ميكانيكي",
    Color(0xFFDDE1E6), Color(0xFFBFC6D0), Color(0xFF101418), Color(0xFF404A56),
    Color(0xFF1B5FA8), Color(0xFFF5F7FA), Color(0xFFAFC2D6), Color(0xFFD2D9E2),
    Color(0xFFB95A2B), Color(0xFF5F7389), Color(0xFF94A0B0), true,
    dark = false, radius = 10f, bevel = true
)

internal val C_SKIN_CLASSIC_OLD = CalcSkin(
    "classic", "كلاسيك قديمة",
    Color(0xFFE7E2D3), Color(0xFFCFC8B4), Color(0xFF23241F), Color(0xFF4B4A40),
    Color(0xFF7A4E1E), Color(0xFFF7F3E7), Color(0xFFBFCDD8), Color(0xFFD8D2C0),
    Color(0xFFA8492A), Color(0xFF7C8A97), Color(0xFF9E9885), false,
    dark = false, radius = 5f, bevel = true
)

internal val C_SKIN_STEEL = CalcSkin(
    "steel", "فولاذي داكن",
    Color(0xFF1A1E23), Color(0xFF2C343D), Color(0xFFF3F7FC), Color(0xFFB9C6D4),
    Color(0xFF6FC0FF), Color(0xFF39424C), Color(0xFF47596D), Color(0xFF2E3740),
    Color(0xFFC2682C), Color(0xFF53657A), Color(0xFF68757F), true,
    dark = true, radius = 9f, bevel = true
)

internal val C_SKIN_GOLD = CalcSkin(
    "gold", "ذهبي فاخر",
    Color(0xFF1C1710), Color(0xFF3A2E1C), Color(0xFFF7E9C9), Color(0xFFC8B38A),
    Color(0xFFE3B341), Color(0xFF33291A), Color(0xFF4A3A1F), Color(0xFF2A2114),
    Color(0xFFB07A1E), Color(0xFF3E3524), Color(0xFF5A4A2C), true,
    dark = true, radius = 10f, bevel = true
)

internal val C_SKIN_OCEAN = CalcSkin(
    "ocean", "أزرق المحيط",
    Color(0xFFEAF4FB), Color(0xFFCFE0EE), Color(0xFF0E2A3D), Color(0xFF41647D),
    Color(0xFF0E7FB8), Color(0xFFF7FBFE), Color(0xFFCDE7F6), Color(0xFFDDEBF6),
    Color(0xFFE06A3B), Color(0xFF6E8FA6), Color(0xFFB7CCDC), false,
    dark = false, radius = 11f, flat = true
)

internal val C_SKIN_ROSE = CalcSkin(
    "rose", "وردي ناعم",
    Color(0xFFFDF1F4), Color(0xFFF0D5DE), Color(0xFF3A1C26), Color(0xFF7A4E5C),
    Color(0xFFC2185B), Color(0xFFFFFFFF), Color(0xFFF6D6E1), Color(0xFFF7E2E9),
    Color(0xFFD95C7E), Color(0xFF9C6B7B), Color(0xFFE8C6D2), false,
    dark = false, radius = 16f
)

internal val C_SKIN_FOREST = CalcSkin(
    "forest", "أخضر الغابة",
    Color(0xFF101B14), Color(0xFF1E3226), Color(0xFFEAF6EE), Color(0xFFA8C4B2),
    Color(0xFF4FC27D), Color(0xFF1C2E22), Color(0xFF274434), Color(0xFF17261C),
    Color(0xFFB05F2A), Color(0xFF4E6B58), Color(0xFF2F4B39), false,
    dark = true, radius = 12f
)

internal val C_SKIN_SAND = CalcSkin(
    "sand", "رملي دافي",
    Color(0xFFF4EAD7), Color(0xFFE0D0B4), Color(0xFF33291A), Color(0xFF6E5C42),
    Color(0xFF9A5B22), Color(0xFFFFFBF1), Color(0xFFE8D8BA), Color(0xFFEADCC3),
    Color(0xFFB5502B), Color(0xFF8A7A60), Color(0xFFCDBB9B), false,
    dark = false, radius = 12f
)

internal val C_SKINS = listOf(
    C_SKIN_PAPER, C_SKIN_METAL, C_SKIN_METAL_DARK, C_SKIN_RETRO, C_SKIN_FLAT, C_SKIN_NIGHT,
    C_SKIN_MECH_METAL, C_SKIN_CLASSIC_OLD, C_SKIN_STEEL,
    C_SKIN_GOLD, C_SKIN_OCEAN, C_SKIN_ROSE, C_SKIN_FOREST, C_SKIN_SAND
)

internal fun calcSkin(id: String): CalcSkin = when (id) {
    "dark" -> C_SKIN_NIGHT
    // «ليلي» القديم كان من غير ما ينكتب في أي مكان غير الاسم
    else -> C_SKINS.firstOrNull { it.id == id } ?: C_SKIN_PAPER
}

// ------------------------------------------------------------------ أرقام العرض

/** عرض مختصر للذاكرة: 1.1K / 2.4M — عشان ما تبزّش من الزر. */
internal fun scShort(v: Double): String {
    if (v == 0.0) return "+0"
    val a = Math.abs(v)
    val sign = if (v < 0) "-" else "+"
    fun unit(x: Double, suffix: String): String {
        var s = String.format(Locale.US, "%.1f", x)
        if (s.endsWith(".0")) s = s.substring(0, s.length - 2)
        return sign + s + suffix
    }
    return when {
        a >= 1_000_000_000.0 -> unit(a / 1_000_000_000.0, "B")
        a >= 1_000_000.0 -> unit(a / 1_000_000.0, "M")
        a >= 1_000.0 -> unit(a / 1_000.0, "K")
        else -> sign + scPlain(a)
    }
}

/** رقم كامل بفواصل الألوف من غير اختصار. */
internal fun scPlain(v: Double): String {
    val df = java.text.DecimalFormat("#,###.##########", java.text.DecimalFormatSymbols(Locale.US))
    return df.format(v)
}

/** عرض الشريط: فواصل عادية، وأرقام ضخمة بالصيغة العلمية. */
internal fun scTape(v: Double): String {
    if (v.isNaN()) return "خطأ"
    if (v.isInfinite()) return "∞"
    val a = Math.abs(v)
    if (a >= 1_000_000_000_000.0) return String.format(Locale.US, "%.5E", v)
    return cPrettyOf(v)
}

/** حجم الخط اللي يخلي الرقم يبان كامل جوه الشريط. */
internal fun scFit(text: String, base: Float): Float = when {
    text.length <= 8 -> base
    text.length <= 10 -> base * 0.87f
    text.length <= 13 -> base * 0.75f
    text.length <= 16 -> base * 0.64f
    text.length <= 20 -> base * 0.55f
    else -> base * 0.47f
}

/** نص سطر الشريط: لو رقم بنعرضه بفواصل، لو تعبير بنسيب شكله. */
internal fun scTapeText(text: String): String {
    val d = text.toDoubleOrNull() ?: return text
    return scTape(d)
}

// ------------------------------------------------------------------ حالة الشاشة
