package com.daftari.app

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale
import kotlin.math.sqrt

/**
 * ٥٫٢٢: ملخص تلقائي محلي (استخراجي) — من غير إنترنت خالص.
 * تطبيع عربي + تقسيم جمل + كلمات توقف + كلمات دالة + TextRank على تشابه الجمل
 * + مكافآت للأرقام والتواريخ والأسماء + إزالة التكرار + ترتيب أصلي.
 */
object AutoSummary {

    private val cache = HashMap<String, Pair<Int, List<String>>>()

    fun cached(key: String, text: String): List<String> {
        val h = text.hashCode()
        val hit = cache[key]
        if (hit != null && hit.first == h) return hit.second
        val out = summarize(text)
        cache[key] = h to out
        return out
    }

    private val stop = setOf(
        "من", "في", "علي", "عن", "الي", "اللي", "التي", "الذي", "يا", "و", "ف", "ب", "ل", "ك",
        "ده", "دي", "دا", "هو", "هي", "هم", "هما", "انا", "انت", "انتي", "احنا", "نحن",
        "كان", "كانت", "كانوا", "يكون", "تكون", "مش", "ما", "لا", "لم", "لن", "قد", "كل",
        "بعض", "زي", "كده", "كدا", "بس", "بعد", "قبل", "عند", "مع", "كمان", "برضه", "بردو",
        "طب", "او", "ثم", "حتي", "اذا", "لو", "انه", "انها", "فيه", "فيها", "عليه", "عليها",
        "ليه", "ليها", "بين", "فوق", "تحت", "خلال", "ضد", "نفس", "غير", "اي", "اكتر", "اقل",
        "جدا", "اوي", "اهو", "عشان", "علشان", "لان", "بدون", "حول", "حوالين", "ناحية"
    )

    private val cues = listOf(
        "المهم", "لازم", "النتيجه", "يعني", "خلاصه", "عايز", "بكره", "فكرني",
        "متنساش", "ماتنساش", "تذكر", "الافضل", "احسن", "قررت", "اتفقنا", "موعد",
        "الساعه", "تاريخ", "نهايه", "الخلاصه", "المشكله", "الحل", "السبب"
    )

    private val monthWords = listOf(
        "يناير", "فبراير", "مارس", "ابريل", "مايو", "يونيو", "يوليو",
        "اغسطس", "سبتمبر", "اكتوبر", "نوفمبر", "ديسمبر"
    )

    private val dayWords = listOf(
        "الاحد", "الاتنين", "الثلاثاء", "الاربعاء", "الخميس", "الجمعه", "السبت", "بكره", "بكرة", "النهارده"
    )

    private fun splitSentences(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            if (ch == '.' || ch == '!' || ch == '?' || ch == '؟' || ch == '،' || ch == '\n' || ch == '؛') {
                val s = sb.toString().trim()
                if (s.length >= 12) out.add(s)
                sb.setLength(0)
            } else {
                sb.append(ch)
            }
        }
        val last = sb.toString().trim()
        if (last.length >= 12) out.add(last)
        return out
    }

    private fun tokensOf(sentence: String): List<String> {
        val n = ArText.norm(sentence)
        return n.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 && it !in stop }
    }

    private fun tf(tokens: List<String>): Map<String, Double> {
        val m = HashMap<String, Double>()
        for (t in tokens) m[t] = (m[t] ?: 0.0) + 1.0
        return m
    }

    private fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for ((k, v) in a) {
            na += v * v
            val bv = b[k]
            if (bv != null) dot += v * bv
        }
        for ((_, v) in b) nb += v * v
        if (na <= 0.0 || nb <= 0.0) return 0.0
        return dot / (sqrt(na) * sqrt(nb))
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var inter = 0
        for (x in a) if (x in b) inter++
        val union = a.size + b.size - inter
        return if (union <= 0) 0.0 else inter.toDouble() / union.toDouble()
    }

    fun summarize(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val sentences = splitSentences(text)
        if (sentences.isEmpty()) return emptyList()
        if (sentences.size <= 3) return sentences.map { "• " + trimBullet(it) }

        val n = sentences.size
        val tokenLists = sentences.map { tokensOf(it) }
        val vectors = tokenLists.map { tf(it) }

        val sim = Array(n) { DoubleArray(n) }
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val c = cosine(vectors[i], vectors[j])
                if (c > 0.08) {
                    sim[i][j] = c
                    sim[j][i] = c
                }
            }
        }

        val score = DoubleArray(n) { 1.0 }
        for (round in 0 until 20) {
            val next = DoubleArray(n)
            for (i in 0 until n) {
                var sum = 0.0
                var norm = 0.0
                for (j in 0 until n) {
                    if (j == i) continue
                    val w = sim[i][j]
                    if (w > 0.0) {
                        sum += w * score[j]
                        norm += w
                    }
                }
                next[i] = 0.15 + 0.85 * (if (norm > 0.0) sum else 0.0)
            }
            System.arraycopy(next, 0, score, 0, n)
        }

        val sel = sentences.map { it }.toMutableList()
        for (i in 0 until n) {
            val nrm = ArText.norm(sel[i])
            var bonus = 0.0
            if (Regex("\\d").containsMatchIn(nrm)) bonus += 0.20
            if (monthWords.any { nrm.contains(it) } || dayWords.any { nrm.contains(it) }) bonus += 0.15
            var cueHits = 0
            for (c in cues) {
                if (nrm.contains(ArText.norm(c))) cueHits++
            }
            bonus += 0.12 * cueHits.coerceAtMost(3)
            // تقريب للأسماء: كلمة طويلة فيها «ال» مش كلمة توقف
            val longNamed = tokenLists[i].any { it.length >= 5 && it.contains("ال") }
            if (longNamed) bonus += 0.08
            val wc = tokenLists[i].size
            if (wc < 4) bonus -= 0.06
            if (wc > 45) bonus -= 0.06
            score[i] += bonus
        }

        val target = (text.length / 380 + 2).coerceIn(3, 5).coerceAtMost(n)
        val cap = (text.length * 0.25).toInt().coerceAtLeast(120)

        val order = (0 until n).sortedByDescending { score[it] }
        val picked = ArrayList<Int>()
        val pickedSets = ArrayList<Set<String>>()
        var chars = 0
        for (idx in order) {
            if (picked.size >= target) break
            val set = tokenLists[idx].toSet()
            var dup = false
            for (prev in pickedSets) {
                if (jaccard(prev, set) > 0.62) {
                    dup = true
                    break
                }
            }
            if (dup) continue
            val len = sel[idx].length
            if (picked.size >= 3 && chars + len > cap) continue
            if (picked.size == 0 && len > cap * 2) {
                // جملة واحدة طويلة جدًا — نقصها
            }
            picked.add(idx)
            pickedSets.add(set)
            chars += len
            if (chars >= cap && picked.size >= 3) break
        }
        if (picked.isEmpty()) picked.add(order.first())
        picked.sort()
        return picked.map { "• " + trimBullet(sel[it]) }
    }

    private fun trimBullet(s: String): String {
        val clean = s.replace('\n', ' ').trim()
        return if (clean.length > 170) clean.take(168).trimEnd() + "…" else clean
    }
}

/** ٥٫٢٢: استخراج مهمة مقترحة من نص عربي/عامية + تعلّم من ✓ و ✕. */
object TaskSuggest {

    data class Suggestion(val title: String, val at: Long, val keyword: String, val label: String)

    private val cues = listOf(
        "لازم", "ماتنساش", "متنساش", "فكرني", "ذكرني", "زكرني", "اتصل", "كلم",
        "ابعت", "وريني", "اعمل", "خلص", "سلم", "روح", "قولي", "جاوب",
        "عايز ا", "محتاج", "لسه ما", "ناقص"
    )

    private val doneOrNegated = listOf(
        "مش لازم", "مش محتاج", "خلاص", "عملت", "خلصت", "اتعمل", "تم ", "تمت"
    )

    private val dropLead = setOf(
        "لازم", "ماتنساش", "متنساش", "فكرني", "ذكرني", "زكرني", "يا", "عايز", "عايزه",
        "ا", "محتاج", "محتاجه", "لسه", "ما", "وريني", "قولي", "اعمل", "ابعت", "كلم",
        "اتصل", "روح", "سلم", "خلص", "جاوب", "مينفعش", "ضروري"
    )

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_task_suggest_v522", Context.MODE_PRIVATE)

    private fun rejects(ctx: Context, kw: String): Int = sp(ctx).getInt("rej_" + ArText.norm(kw), 0)

    fun accept(ctx: Context, s: Suggestion) {
        val key = "acc_" + ArText.norm(s.keyword)
        sp(ctx).edit().putInt(key, sp(ctx).getInt(key, 0) + 1).apply()
    }

    fun dismiss(ctx: Context, s: Suggestion) {
        val key = "rej_" + ArText.norm(s.keyword)
        sp(ctx).edit().putInt(key, sp(ctx).getInt(key, 0) + 1).apply()
    }

    fun acceptedKeywords(ctx: Context): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        for ((k, v) in sp(ctx).all) {
            if (k.startsWith("acc_") && v is Int && v > 0) out.add(k.removePrefix("acc_") to v)
        }
        return out.sortedByDescending { it.second }
    }

    fun suggest(ctx: Context, text: String, nowMs: Long = System.currentTimeMillis()): Suggestion? {
        val t = text.trim()
        if (t.isBlank()) return null
        if (t.endsWith("؟") || t.endsWith("?")) return null
        val parts = t.split('\n', '.', '!', '؟', '?', '،', '؛')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        for (sentence in parts) {
            if (sentence.endsWith("؟") || sentence.endsWith("?")) continue
            val n = ArText.norm(sentence)
            if (doneOrNegated.any { n.contains(ArText.norm(it)) }) continue
            val kw = cues.firstOrNull { n.contains(ArText.norm(it)) } ?: continue
            val normalizedKw = if (kw == "عايز ا") "عايز" else kw
            if (rejects(ctx, normalizedKw) >= 3) continue
            val title = cleanTitle(sentence)
            if (title.length < 3) continue
            val at = parseWhen(sentence, nowMs)
            return Suggestion(title.take(70), at, normalizedKw, label(at))
        }
        return null
    }

    private fun cleanTitle(sentence: String): String {
        val words = sentence.split(' ').filter { it.isNotBlank() }
        var i = 0
        while (i < words.size - 1) {
            val w = ArText.norm(words[i]).trim('.', ',', ':', '،', '؛', '!')
            if (w in dropLead) i++ else break
        }
        return words.drop(i).joinToString(" ").trim().trimEnd('.', '،', ',', '؛', '!')
    }

    private fun dayAt(nowMs: Long, daysFromNow: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, daysFromNow)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private val monthMap = mapOf(
        "يناير" to 1, "فبراير" to 2, "مارس" to 3, "ابريل" to 4, "مايو" to 5, "يونيو" to 6,
        "يوليو" to 7, "اغسطس" to 8, "سبتمبر" to 9, "اكتوبر" to 10, "نوفمبر" to 11, "ديسمبر" to 12
    )

    private fun colloquialHour(n: String): Int {
        return when {
            n.contains("العصر") || n.contains("بالعصر") || n.contains("عصر") -> 16
            n.contains("بالليل") || n.contains("ليل") -> 21
            n.contains("الظهر") || n.contains("بالظهر") || n.contains("ظهر") -> 14
            n.contains("الصبح") || n.contains("صباح") -> 8
            n.contains("الفجر") || n.contains("فجر") -> 5
            else -> -1
        }
    }

    fun parseWhen(sentence: String, nowMs: Long): Long {
        val n = ArText.norm(sentence)
        val hasClock = n.contains("الساع") || n.contains(":") ||
            Regex("\\d\\s*(ص|م|مساء|صباح|عصر|ليل|ظهر|فجر)").containsMatchIn(n)
        var txt = sentence
        val h = colloquialHour(n)
        if (h > 0 && !hasClock) {
            txt = sentence + " الساعة " + h
        }

        // «بعد ٣ أيام»
        val dm = Regex("بعد\\s*(\\d{1,3})\\s*(يوم|ايام|ازمه|أيام)").find(n)
        if (dm != null) {
            val days = dm.groupValues[1].toIntOrNull() ?: 1
            val hour = if (hasClock) 9 else if (h > 0) h else 9
            return dayAt(nowMs, days, hour, 0)
        }
        // «الأسبوع الجاي»
        if (n.contains("الاسبوع الجاي") || n.contains("الاسبوع القادم")) {
            val hour = if (hasClock) 9 else if (h > 0) h else 9
            return dayAt(nowMs, 7, hour, 0)
        }
        // «٢٠ ديسمبر»
        val mm = Regex("(\\d{1,2})\\s*(يناير|فبراير|مارس|ابريل|مايو|يونيو|يوليو|اغسطس|سبتمبر|اكتوبر|نوفمبر|ديسمبر)").find(n)
        if (mm != null) {
            val day = mm.groupValues[1].toIntOrNull()
            val mon = monthMap[mm.groupValues[2]]
            if (day != null && mon != null && day in 1..31) {
                txt = txt + " " + day + "/" + mon
            }
        }

        val parsed = SmartDates.parse(txt, nowMs)
        if (parsed != null && parsed > nowMs + 60_000L) return parsed
        return dayAt(nowMs, 1, 10, 0)
    }

    fun label(at: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = at }
        val now = Calendar.getInstance()
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val suf = if (hour < 12) "ص" else "م"
        val tm = h12.toString() + ":" + String.format(Locale.US, "%02d", cal.get(Calendar.MINUTE)) + suf
        return when (NoteDates.keyOf(cal)) {
            NoteDates.keyOf(now) -> "النهاردة " + tm
            NoteDates.keyOf(tomorrow) -> "بكرة " + tm
            else -> NoteDates.display(NoteDates.keyOf(cal)) + " " + tm
        }
    }
}

/** شريط «ملخص» رفيع — بيدوس عليه يفتح الكارت بالنقاط. */
@Composable
fun SummaryBar(bullets: List<String>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { open = !open }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "📝 ملخص",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(if (open) "▾" else "▸", style = MaterialTheme.typography.labelMedium)
            }
            if (open) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                    for (b in bullets) {
                        Text(
                            b,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

/** شريحة «مهمة مقترحة» تحت الملاحظة أو التفريغ — ✓ تنشئ المهمة، ✕ تلغي وتتعلّم. */
@Composable
fun TaskSuggestionChip(
    text: String,
    onAccept: (TaskSuggest.Suggestion) -> Unit
) {
    val context = LocalContext.current
    var hiddenFor by remember(text) { mutableStateOf("") }
    val s = remember(text, hiddenFor) {
        runCatching { TaskSuggest.suggest(context, text) }.getOrNull()
    }
    if (s == null) return
    if (hiddenFor == s.title) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "مهمة مقترحة: ${s.title} — ${s.label}",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        )
        TextButton(onClick = {
            runCatching { TaskSuggest.accept(context, s) }
            onAccept(s)
            hiddenFor = s.title
        }) { Text("✓") }
        TextButton(onClick = {
            runCatching { TaskSuggest.dismiss(context, s) }
            hiddenFor = s.title
        }) { Text("✕") }
    }
}
