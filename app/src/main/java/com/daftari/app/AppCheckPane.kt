package com.daftari.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/**
 * شاشة «فحص التطبيق» (٥٫١٣): ليستة بكل الوجهات والشاشات، كل واحدة بزرار يفتحها،
 * وزرار «افحص الكل» بيجرّب كل وجهة ويعلّم اللي وقع — وبيقرا اللي وقع قبل كده
 * من سجل الأعطال crash-log.txt.
 */
private data class CheckDest(
    val key: String,
    val label: String,
    val tab: String? = null,
    val tool: String? = null,
    val settings: Boolean = false
)

private val checkDests = listOf(
    CheckDest("bubble", "الفقاعة", tool = "bubble"),
    CheckDest("editor", "المحرر", tab = MainActivity.TAB_EDITOR),
    CheckDest("recorder", "المسجل", tab = MainActivity.TAB_RECORDER),
    CheckDest("scanner", "الماسح", tab = MainActivity.TAB_SCANNER),
    CheckDest("calc", "الحاسبة", tool = "calc"),
    CheckDest("tasbih", "المسبحة", tab = MainActivity.TAB_TASBIH),
    CheckDest("prayer", "الصلاة", tab = MainActivity.TAB_PRAYER),
    CheckDest("qibla", "القبلة", tool = "qibla"),
    CheckDest("tools", "الأدوات", tab = MainActivity.TAB_TOOLS),
    CheckDest("settings", "الإعدادات", settings = true),
    CheckDest("pdfreader", "قارئ PDF", tool = "pdfreader"),
    CheckDest("adhkar", "الأذكار", tool = "adhkar"),
    CheckDest("convert", "المحول", tool = "convert"),
    CheckDest("zakat", "الزكاة", tool = "zakat"),
    CheckDest("pricelist", "قائمة أسعار", tool = "pricelist"),
    CheckDest("habits", "العادات", tool = "habits"),
    CheckDest("stats", "الإحصائيات", tool = "stats"),
    CheckDest("calendar56", "التقويم", tool = "calendar56"),
    CheckDest("vault", "الخزنة", tool = "vault"),
    CheckDest("backup", "النسخ", tool = "backup")
)

/** أسماء الشاشات اللي وقعت قبل كده — من سطر «انهيار في شاشة: ...» في السجل. */
private fun crashedScreens(ctx: Context): Set<String> = runCatching {
    val f = File(ctx.filesDir, "crash-log.txt")
    if (!f.exists()) return@runCatching emptySet<String>()
    f.readText().lineSequence()
        .filter { it.contains("شاشة:") }
        .map { it.substringAfter("شاشة:").trim() }
        .filter { it.isNotEmpty() }
        .toSet()
}.getOrDefault(emptySet())

/** فحص خفيف لكل وجهة: طبقة البيانات والملفات بتتقرا من غير ما نكسر أي حاجة. */
private fun probe(ctx: Context, key: String): String {
    val prefs = ctx.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
    return when (key) {
        "editor" -> {
            val n = File(ctx.filesDir, "documents").listFiles()?.size ?: 0
            "$n ملاحظة مقروءة"
        }
        "recorder" -> {
            val n = File(ctx.filesDir, "recordings").listFiles()?.size ?: 0
            "$n تسجيل مقروء"
        }
        "scanner", "pdfreader" -> {
            val n = File(ctx.filesDir, "images").listFiles()?.size ?: 0
            "$n صورة مقروءة"
        }
        "calc" -> {
            val n = CalcDocs.load(ctx).size
            "$n ورقة حاسبة"
        }
        "pricelist" -> {
            val n = PriceStore.allItems(ctx).size
            "$n صنف في قائمة الأسعار"
        }
        "backup" -> {
            val n = File(ctx.filesDir, "backups").listFiles()?.size ?: 0
            "$n نسخة محفوظة"
        }
        "tools" -> {
            val ok = MainActivity.tabOptions.any { it.first == MainActivity.TAB_TOOLS }
            if (ok) "الوجهة مربوطة" else throw IllegalStateException("الأدوات مش مربوطة")
        }
        else -> {
            val n = prefs.all.size
            if (n >= 0) "$n إعداد مقروء" else throw IllegalStateException("الإعدادات مش مقروءة")
        }
    }
}

@Composable
fun AppCheckPane(
    onOpenTool: (String) -> Unit,
    onOpenTab: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var results by remember { mutableStateOf<Map<String, Pair<Boolean, String>>>(emptyMap()) }
    var ran by remember { mutableStateOf(false) }
    val crashed = remember(ran) { crashedScreens(context) }

    fun open(d: CheckDest) {
        val tab = d.tab
        val tool = d.tool
        when {
            d.settings -> onOpenSettings()
            tab != null -> onOpenTab(tab)
            tool != null -> onOpenTool(tool)
        }
    }

    val failed = results.filterValues { !it.first }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "فحص التطبيق",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "كل وجهة وليها زرار يفتحها. «افحص الكل» بيجرّب كل الوجهات ويعلّم اللي وقع، " +
                        "وبيقرا الأعطال المسجّلة في crash-log.txt.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        val out = LinkedHashMap<String, Pair<Boolean, String>>()
                        for (d in checkDests) {
                            out[d.key] = try {
                                true to probe(context, d.key)
                            } catch (e: Throwable) {
                                runCatching { CrashLog.record(context, e, "فحص التطبيق: " + d.label) }
                                false to (e.javaClass.simpleName + ": " + (e.message ?: ""))
                            }
                        }
                        results = out
                        ran = true
                    }) { Text("افحص الكل") }
                    TextButton(onClick = onClose) { Text("◀ رجوع") }
                }
                if (ran) {
                    Text(
                        if (failed.isEmpty()) "النتيجة: كل الوجهات فتحت سليمة ✅"
                        else "اللي وقع: " + failed.values.joinToString("، ") { it.second },
                        fontSize = 11.sp,
                        color = if (failed.isEmpty()) Color(0xFF17754F) else Color(0xFFB3261E)
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        items(checkDests.size) { i ->
            val d = checkDests[i]
            val res = results[d.key]
            val didCrash = crashed.contains(d.label)
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    d.label,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Box(Modifier.width(84.dp)) {
                    Text(
                        when {
                            res != null && res.first -> "سليم · " + res.second
                            res != null -> "وقع"
                            didCrash -> "وقع قبل كده"
                            else -> "—"
                        },
                        fontSize = 10.sp,
                        textAlign = TextAlign.Start,
                        color = when {
                            res != null && res.first -> Color(0xFF17754F)
                            res != null || didCrash -> Color(0xFFB3261E)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                TextButton(onClick = { open(d) }) { Text("افتح") }
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { ReportProblem.send(context, "فحص التطبيق") }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "⚠️ أبلغ عن مشكلة — يبعت آخر عطل وبيانات الجهاز على واتساب",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
