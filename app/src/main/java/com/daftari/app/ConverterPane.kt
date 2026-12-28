package com.daftari.app

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** وحدة قياس: معاملها بالنسبة للوحدة الأساسية في نفس الفئة. */
data class MeasureUnit(val key: String, val label: String, val factor: Double)

/** تحويل الوحدات والعملات — العملة بتشتغل من غير نت بآخر سعر محفوظ. */
object ConverterData {

    val categories: List<Pair<String, String>> = listOf(
        "length" to "طول",
        "weight" to "وزن",
        "temp" to "حرارة",
        "area" to "مساحة",
        "volume" to "حجم",
        "speed" to "سرعة",
        "time" to "وقت",
        "data" to "بيانات",
        "currency" to "عملة"
    )

    fun unitsOf(cat: String): List<MeasureUnit> = when (cat) {
        "length" -> listOf(
            MeasureUnit("mm", "مليمتر", 0.001),
            MeasureUnit("cm", "سنتيمتر", 0.01),
            MeasureUnit("m", "متر", 1.0),
            MeasureUnit("km", "كيلومتر", 1000.0),
            MeasureUnit("in", "بوصة", 0.0254),
            MeasureUnit("ft", "قدم", 0.3048),
            MeasureUnit("yd", "ياردة", 0.9144),
            MeasureUnit("mi", "ميل", 1609.344)
        )
        "weight" -> listOf(
            MeasureUnit("mg", "ملليجرام", 0.001),
            MeasureUnit("g", "جرام", 1.0),
            MeasureUnit("kg", "كيلوجرام", 1000.0),
            MeasureUnit("ton", "طن", 1_000_000.0),
            MeasureUnit("lb", "رطل", 453.59237),
            MeasureUnit("oz", "أونصة", 28.349523125)
        )
        "temp" -> listOf(
            MeasureUnit("c", "مئوي", 1.0),
            MeasureUnit("f", "فهرنهايت", 1.0),
            MeasureUnit("k", "كلفن", 1.0)
        )
        "area" -> listOf(
            MeasureUnit("m2", "متر مربع", 1.0),
            MeasureUnit("km2", "كيلومتر مربع", 1_000_000.0),
            MeasureUnit("ha", "هكتار", 10_000.0),
            MeasureUnit("fed", "فدان", 4200.83),
            MeasureUnit("ft2", "قدم مربع", 0.09290304),
            MeasureUnit("yd2", "ياردة مربعة", 0.83612736),
            MeasureUnit("acre", "أكر", 4046.8564224)
        )
        "volume" -> listOf(
            MeasureUnit("ml", "مللي", 0.001),
            MeasureUnit("l", "لتر", 1.0),
            MeasureUnit("m3", "متر مكعب", 1000.0),
            MeasureUnit("cup", "كوب", 0.24),
            MeasureUnit("galus", "جالون أمريكي", 3.785411784),
            MeasureUnit("galuk", "جالون إنجليزي", 4.54609)
        )
        "speed" -> listOf(
            MeasureUnit("kmh", "كم/س", 1.0),
            MeasureUnit("ms", "متر/ث", 3.6),
            MeasureUnit("mph", "ميل/س", 1.609344),
            MeasureUnit("knot", "عقدة", 1.852)
        )
        "time" -> listOf(
            MeasureUnit("s", "ثانية", 1.0),
            MeasureUnit("min", "دقيقة", 60.0),
            MeasureUnit("h", "ساعة", 3600.0),
            MeasureUnit("d", "يوم", 86400.0),
            MeasureUnit("w", "أسبوع", 604800.0)
        )
        "data" -> listOf(
            MeasureUnit("b", "بايت", 1.0),
            MeasureUnit("kb", "كيلوبايت", 1024.0),
            MeasureUnit("mb", "ميجابايت", 1024.0 * 1024),
            MeasureUnit("gb", "جيجابايت", 1024.0 * 1024 * 1024),
            MeasureUnit("tb", "تيرابايت", 1024.0 * 1024 * 1024 * 1024)
        )
        else -> listOf(
            MeasureUnit("EGP", "جنيه", 1.0),
            MeasureUnit("USD", "دولار", 1.0),
            MeasureUnit("EUR", "يورو", 1.0),
            MeasureUnit("SAR", "ريال سعودي", 1.0),
            MeasureUnit("AED", "درهم", 1.0),
            MeasureUnit("KWD", "دينار كويتي", 1.0),
            MeasureUnit("QAR", "ريال قطري", 1.0),
            MeasureUnit("GBP", "جنيه إسترليني", 1.0),
            MeasureUnit("TRY", "ليرة تركية", 1.0)
        )
    }

    /** الحرارة ليها معادلات مش معامل. */
    fun convertTemp(v: Double, from: String, to: String): Double {
        val c = when (from) {
            "f" -> (v - 32.0) * 5.0 / 9.0
            "k" -> v - 273.15
            else -> v
        }
        return when (to) {
            "f" -> c * 9.0 / 5.0 + 32.0
            "k" -> c + 273.15
            else -> c
        }
    }

    // ------------------------------------------------------------ العملات
    private const val RATES_URL = "https://open.er-api.com/v6/latest/EGP"

    class Cached(val rates: Map<String, Double>, val at: Long)

    fun cached(ctx: Context): Cached? {
        val o = ExtraPrefs.json(ctx, "rates_cache")
        val r = o.optJSONObject("rates") ?: return null
        val map = HashMap<String, Double>()
        val keys = r.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = r.optDouble(k, 0.0)
            if (v > 0) map[k] = v
        }
        if (map.isEmpty()) return null
        return Cached(map, o.optLong("at", 0L))
    }

    /** بيجيب أسعار الصرف الحقيقية وبيحفظها؛ بيرجّع null لو النت قطع. */
    fun fetch(ctx: Context): Cached? {
        return try {
            val conn = URL(RATES_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 9000
            conn.readTimeout = 9000
            conn.requestMethod = "GET"
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val o = JSONObject(body)
            val r = o.optJSONObject("rates") ?: return null
            val map = HashMap<String, Double>()
            val keys = r.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = r.optDouble(k, 0.0)
                if (v > 0) map[k] = v
            }
            if (map.isEmpty()) return null
            val saved = JSONObject()
            val savedRates = JSONObject()
            for ((k, v) in map) savedRates.put(k, v)
            saved.put("rates", savedRates)
            saved.put("at", System.currentTimeMillis())
            ExtraPrefs.putJson(ctx, "rates_cache", saved)
            Cached(map, System.currentTimeMillis())
        } catch (e: Exception) {
            null
        }
    }

    fun ratesOffline(): Map<String, Double> = mapOf(
        "EGP" to 1.0,
        "USD" to 1.0 / 48.0,
        "EUR" to 1.0 / 52.0,
        "SAR" to 1.0 / 12.8,
        "AED" to 1.0 / 13.1,
        "KWD" to 1.0 / 156.0,
        "QAR" to 1.0 / 13.2,
        "GBP" to 1.0 / 61.0,
        "TRY" to 1.0 / 1.4
    )
}

@Composable
fun ConverterPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var cat by remember { mutableStateOf("length") }
    var fromKey by remember { mutableStateOf("m") }
    var toKey by remember { mutableStateOf("km") }
    var amount by remember { mutableStateOf("1") }

    var rates by remember { mutableStateOf(ConverterData.cached(context)) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var curFrom by remember { mutableStateOf("EGP") }
    var curTo by remember { mutableStateOf("USD") }

    fun pickCategory(key: String) {
        cat = key
        val units = ConverterData.unitsOf(key)
        fromKey = units.first().key
        toKey = units.getOrNull(1)?.key ?: units.first().key
        message = ""
    }

    LaunchedEffect(cat) {
        if (cat == "currency" && rates == null) {
            loading = true
            rates = ConverterData.fetch(context)
            loading = false
            if (rates == null) message = "مفيش نت — بتحوّل بأسعار تقديرية محفوظة"
        }
    }

    val value = amount.toDoubleOrNull() ?: 0.0

    ExtraScroll {
        ExtraTitle("تحويل وحدات وعملات", "الطول والوزن والحرارة والمساحة والحجم والسرعة والوقت والبيانات، وكمان العملات")

        ExtraChips(ConverterData.categories, cat) { pickCategory(it) }
        Spacer(Modifier.height(6.dp))

        if (cat != "currency") {
            val units = ConverterData.unitsOf(cat)
            val from = units.firstOrNull { it.key == fromKey } ?: units.first()
            val to = units.firstOrNull { it.key == toKey } ?: units.first()
            val result = if (cat == "temp") {
                ConverterData.convertTemp(value, from.key, to.key)
            } else {
                value * from.factor / to.factor
            }

            ExtraSection("المقدار") {
                ExtraField("القيمة", amount) { amount = it }
                Spacer(Modifier.height(8.dp))
                Text("من", style = MaterialTheme.typography.labelMedium)
                ExtraChips(units.map { it.key to it.label }, from.key) { fromKey = it }
                Spacer(Modifier.height(6.dp))
                Text("إلى", style = MaterialTheme.typography.labelMedium)
                ExtraChips(units.map { it.key to it.label }, to.key) { toKey = it }
                Spacer(Modifier.height(10.dp))
                ExtraResult(
                    "من ${from.label} إلى ${to.label}",
                    num(result, 4) + " " + to.label
                )
            }
        } else {
            val table = rates?.rates ?: ConverterData.ratesOffline()
            val rf = table[curFrom] ?: 1.0
            val rt = table[curTo] ?: 1.0
            val result = if (rf > 0) value / rf * rt else 0.0

            ExtraSection("المبلغ") {
                ExtraField("القيمة", amount) { amount = it }
                Spacer(Modifier.height(8.dp))
                Text("العملة الأصلية", style = MaterialTheme.typography.labelMedium)
                ExtraChips(
                    ConverterData.unitsOf("currency").map { it.key to it.label },
                    curFrom
                ) { curFrom = it }
                Spacer(Modifier.height(6.dp))
                Text("العملة المطلوبة", style = MaterialTheme.typography.labelMedium)
                ExtraChips(
                    ConverterData.unitsOf("currency").map { it.key to it.label },
                    curTo
                ) { curTo = it }
                Spacer(Modifier.height(10.dp))
                ExtraResult(
                    "النتيجة",
                    num(result, 2) + " " + curTo,
                    when {
                        loading -> "بيجيب الأسعار دلوقتي…"
                        rates != null -> "آخر تحديث للأسعار: " + Tools.stamp(rates!!.at)
                        else -> "أسعار تقديرية محفوظة، بترجع تتحدّث أول ما النت يرجع"
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        settings.click()
                        scope.launch {
                            loading = true
                            val fresh = withContext(Dispatchers.IO) { ConverterData.fetch(context) }
                            loading = false
                            if (fresh != null) {
                                rates = fresh
                                message = ""
                            } else {
                                message = "مفيش نت — بتحوّل بآخر سعر محفوظ"
                            }
                        }
                    }) { Text("حدّث الأسعار") }
                }
                if (message.isNotBlank()) {
                    Text(message, style = MaterialTheme.typography.labelSmall)
                }
            }
            ExtraNote("الأسعار من مصدر عام مجاني وبتتحدّث لما تفتح الشاشة والنت شغال. التحويل تقديري ومش سعر بنك.")
        }
    }
}
