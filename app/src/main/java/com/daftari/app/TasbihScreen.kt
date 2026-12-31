package com.daftari.app

import android.content.Context
import java.util.Calendar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** ذكر واحد في المسبحة. */
internal data class Dhikr(val text: String, val target: Int)

private val adhkarList = listOf(
    Dhikr("سبحان الله", 33),
    Dhikr("الحمد لله", 33),
    Dhikr("الله أكبر", 34),
    Dhikr("لا إله إلا الله وحده لا شريك له", 100),
    Dhikr("أستغفر الله وأتوب إليه", 100),
    Dhikr("اللهم صلّ على محمد", 100),
    Dhikr("سبحان الله وبحمده", 100),
    Dhikr("لا حول ولا قوة إلا بالله", 100)
)

/** أذكار بعد الصلاة بالترتيب. */
internal val postPrayerList = listOf(
    Dhikr("أستغفر الله", 3),
    Dhikr("اللهم أنت السلام ومنك السلام، تباركت يا ذا الجلال والإكرام", 1),
    Dhikr("لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير", 1),
    Dhikr("سبحان الله", 33),
    Dhikr("الحمد لله", 33),
    Dhikr("الله أكبر", 34),
    Dhikr("لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير", 1),
    Dhikr(
        "آية الكرسي: اللَّهُ لَا إِلَهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ، لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ، " +
            "لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ، مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ، " +
            "يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ، وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ، " +
            "وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ، وَلَا يَئُودُهُ حِفْظُهُمَا، وَهُوَ الْعَلِيُّ الْعَظِيمُ",
        1
    ),
    Dhikr("قل هو الله أحد", 1),
    Dhikr("قل أعوذ برب الفلق", 1),
    Dhikr("قل أعوذ برب الناس", 1)
)

/**
 * ٥٫٥١: «قل هو الله أحد» و«الفلق» و«الناس» تُقرأ ثلاث مرات بعد صلاة الفجر والمغرب،
 * ومرة واحدة في غيرها — بنفس مواقيت دفتري (PrayerTimes).
 */
internal fun postPrayerListFor(nowMinutes: Int, times: PrayerTimes.Times?): List<Dhikr> {
    val triple = times != null && (
        (nowMinutes >= times.fajr && nowMinutes <= times.fajr + 150) ||
            (nowMinutes >= times.maghrib && nowMinutes <= times.maghrib + 150)
        )
    if (!triple) return postPrayerList
    return postPrayerList.mapIndexed { i, d ->
        if (i >= postPrayerList.size - 3) d.copy(target = 3) else d
    }
}

/** ذكر احتياطي لو القائمة فاضية لأي سبب — عشان الشاشة ما تقعش أبدًا. */
internal val fallbackDhikr = Dhikr("سبحان الله", 33)

@Composable
fun TasbihTab() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val prefs = remember(context) {
        runCatching { context.getSharedPreferences("daftari_tasbih", Context.MODE_PRIVATE) }.getOrNull()
    }

    // قراءة آمنة من التخزين: قيمة من نوع غلط أو رقم قديم بيرجع الافتراضي بدل ما يرمي استثناء
    fun pInt(key: String, def: Int): Int {
        val p = prefs ?: return def
        return try {
            p.getInt(key, def)
        } catch (e: Throwable) {
            try {
                p.getString(key, null)?.trim()?.toIntOrNull() ?: def
            } catch (e2: Throwable) {
                def
            }
        }
    }

    fun pStr(key: String, def: String): String {
        val p = prefs ?: return def
        return try {
            p.getString(key, def) ?: def
        } catch (e: Throwable) {
            def
        }
    }

    val maxDhikr = (adhkarList.size - 1).coerceAtLeast(0)
    val postList = remember {
        val times = runCatching {
            PrayerTimes.compute(
                settings.lat.toDouble(),
                settings.lng.toDouble(),
                settings.tzHours.toDouble(),
                PrayerTimes.method(settings.prayerMethod)
            )
        }.getOrNull()
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        postPrayerListFor(nowMin, times)
    }
    val maxStep = (postList.size - 1).coerceAtLeast(0)

    var mode by remember { mutableStateOf(if (pStr("mode", "free") == "post") "post" else "free") }
    var dhikrIndex by remember { mutableIntStateOf(pInt("dhikr", 0).coerceIn(0, maxDhikr)) }
    var count by remember { mutableIntStateOf(pInt("count", 0).coerceIn(0, 1_000_000)) }
    var cycles by remember { mutableIntStateOf(pInt("cycles", 0).coerceIn(0, 1_000_000)) }
    var target by remember { mutableIntStateOf(pInt("target", 33).coerceIn(1, 100_000)) }
    var step by remember { mutableIntStateOf(pInt("step", 0).coerceIn(0, maxStep)) }
    var stepCount by remember { mutableIntStateOf(pInt("step_count", 0).coerceIn(0, 100_000)) }
    // ٥٫٣١: عدّادات «أذكار بعد الصلاة» (المتبقي لكل ذكر) — محفوظة زي باقي عدّادات المسبحة
    var postCounts by remember {
        mutableStateOf(v531ParsePostCounts(pStr("post_counts", ""), postList))
    }

    fun persist() {
        val p = prefs ?: return
        runCatching {
            p.edit()
                .putString("mode", mode)
                .putInt("dhikr", dhikrIndex)
                .putInt("count", count)
                .putInt("cycles", cycles)
                .putInt("target", target)
                .putInt("step", step)
                .putInt("step_count", stepCount)
                .putString("post_counts", postCounts.joinToString(","))
                .apply()
        }
    }

    // ٥٫١١: مفيش return مبكر ولا return@Column جوه الشاشة — كان ده سبب انهيار
    // IndexOutOfBounds في ComposerImpl.exitGroup. كله if/else وقوس واحد متوازن.
    if (adhkarList.isEmpty() || postPrayerList.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("قائمة الأذكار مش موجودة", style = MaterialTheme.typography.titleMedium)
        }
    } else if (mode == "post") {
        PostPrayerCardsPage(
            counts = postCounts,
            list = postList,
            cycles = cycles,
            autoNext = settings.adhkarAutoNext,
            onTap = { i ->
                val cur = postCounts.getOrNull(i) ?: 0
                if (cur > 0) {
                    val next = postCounts.toMutableList()
                    next[i] = cur - 1
                    postCounts = next
                    settings.buzz(18)
                    if (cur - 1 == 0) {
                        settings.buzz(120)
                        Tools.vibrate(context, 120)
                        if (postCounts.all { it <= 0 }) {
                            cycles++
                            ToastCompat.show(context, "تمت أذكار ما بعد الصلاة — تقبّل الله")
                        }
                    }
                    persist()
                }
            },
            onReset = {
                settings.click()
                postCounts = postList.map { it.target.coerceAtLeast(1) }
                persist()
            },
            onBack = {
                settings.click()
                mode = "free"
                persist()
            }
        )
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == "free",
                    onClick = {
                        settings.click()
                        mode = "free"
                        persist()
                    },
                    label = { Text("مسبحة حرة") }
                )
                FilterChip(
                    selected = mode == "post",
                    onClick = {
                        settings.click()
                        mode = "post"
                        step = 0
                        stepCount = 0
                        persist()
                    },
                    label = { Text("أذكار بعد الصلاة") }
                )
            }

            Spacer(Modifier.height(12.dp))

                val dhikr = adhkarList.getOrNull(dhikrIndex.coerceIn(0, maxDhikr)) ?: fallbackDhikr
                val goal = target.coerceAtLeast(1)

                Text(
                    dhikr.text,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "$count / $goal",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(14.dp))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(260.dp)
                        .clickable {
                            settings.buzz(18)
                            if (settings.autoAdvanceTasbih && count >= goal) {
                                // ٥٫٢٤: خلص الذكر — الضغطة الجاية تنقل للذكر اللي بعده
                                val nextIdx = if (dhikrIndex < maxDhikr) dhikrIndex + 1 else 0
                                val nextItem = adhkarList.getOrNull(nextIdx) ?: fallbackDhikr
                                dhikrIndex = nextIdx
                                count = 0
                                target = nextItem.target.coerceAtLeast(1)
                                stepCount = 0
                                settings.buzz(100)
                                Tools.vibrate(context, 100)
                                ToastCompat.show(context, "الذكر اللي بعده: " + nextItem.text)
                            } else {
                                count++
                                if (count >= goal) {
                                    if (settings.autoAdvanceTasbih) {
                                        count = goal
                                        cycles++
                                        settings.buzz(120)
                                        Tools.vibrate(context, 120)
                                        ToastCompat.show(
                                            context,
                                            "خلصت «" + dhikr.text + "» ✓ — دوس تاني للذكر اللي بعده"
                                        )
                                    } else {
                                        count = 0
                                        cycles++
                                        settings.buzz(120)
                                        Tools.vibrate(context, 120)
                                    }
                                }
                            }
                            persist()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                count.toString(),
                                style = MaterialTheme.typography.displayLarge,
                                fontSize = 72.sp
                            )
                            Text(
                                if (settings.autoAdvanceTasbih && count >= goal) "✓ خلصت — دوس للتالي"
                                else "اضغط للتسبيح",
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("الدورات: $cycles", style = MaterialTheme.typography.titleSmall)

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(33, 99, 100).forEach { value ->
                        FilterChip(
                            selected = target == value,
                            onClick = {
                                settings.click()
                                target = value
                                persist()
                            },
                            label = { Text(value.toString()) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = {
                        settings.click()
                        count = 0
                        persist()
                    }) { Text("تصفير العداد") }
                    TextButton(onClick = {
                        settings.click()
                        count = 0
                        cycles = 0
                        persist()
                    }) { Text("تصفير الكل") }
                    TextButton(onClick = {
                        settings.click()
                        count = 1
                        persist()
                    }) { Text("واحد") }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    "الأذكار",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))

                for ((index, item) in adhkarList.withIndex()) {
                    key(index) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable {
                                    settings.click()
                                    dhikrIndex = index
                                    count = 0
                                    target = item.target.coerceAtLeast(1)
                                    stepCount = 0
                                    persist()
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (index == dhikrIndex) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                        ) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.text, modifier = Modifier.weight(1f))
                                Text("${item.target}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

            Spacer(Modifier.height(30.dp))
        }
    }
}
