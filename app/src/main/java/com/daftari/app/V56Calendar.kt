package com.daftari.app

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

/** كل اللي التقويم بيلزمه من المصادر، بيتقرأ مرة واحدة. */
private data class V56Loaded(
    val notes: List<Doc>,
    val recs: List<RecItem>,
    val reminders: List<NoteReminders.Item>,
    val tasks: List<NoteTasks.Item>
)

/** عنصر واحد في يوم من التقويم. kind: prayer | note | rec | reminder | task */
data class V56DayItem(
    val kind: String,
    val title: String,
    val at: Long,
    val docId: String = "",
    val fileName: String = "",
    val note: String = ""
)

/**
 * تقويم الشهر: بيجمع في يوم واحد الملاحظات (بتاريخ الإنشاء والتعديل)،
 * والتسجيلات، والتذكيرات والمهام اللي جوه التطبيق، ومواقيت الصلاة.
 */
@Composable
fun V56CalendarPane(onClose: () -> Unit) {

    val context = LocalContext.current
    val settings = LocalSettings.current

    val today = remember { Calendar.getInstance() }
    var year by remember { mutableIntStateOf(today.get(Calendar.YEAR)) }
    var month by remember { mutableIntStateOf(today.get(Calendar.MONTH)) }
    var day by remember { mutableIntStateOf(today.get(Calendar.DAY_OF_MONTH)) }
    var tick by remember { mutableIntStateOf(0) }

    var notes by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var recs by remember { mutableStateOf<List<RecItem>>(emptyList()) }
    var reminders by remember { mutableStateOf<List<NoteReminders.Item>>(emptyList()) }
    var tasks by remember { mutableStateOf<List<NoteTasks.Item>>(emptyList()) }

    LaunchedEffect(tick) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                V56Loaded(
                    notes = Documents.visible(context),
                    recs = Recordings.list(context),
                    reminders = NoteReminders.list(context),
                    tasks = NoteTasks.list(context)
                )
            }.getOrNull()
        }
        if (loaded != null) {
            notes = loaded.notes
            recs = loaded.recs
            reminders = loaded.reminders
            tasks = loaded.tasks
        }
    }

    fun dayKey(ms: Long): Triple<Int, Int, Int> {
        val c = Calendar.getInstance()
        c.timeInMillis = ms
        return Triple(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }

    fun itemsOf(targetYear: Int, targetMonth: Int, targetDay: Int): List<V56DayItem> {
        val out = ArrayList<V56DayItem>()
        for (d in notes) {
            if (d.trashed != 0L) continue
            val created = dayKey(d.createdAt)
            val updated = dayKey(d.updatedAt)
            val createdHere = created.first == targetYear && created.second == targetMonth && created.third == targetDay
            val updatedHere = updated.first == targetYear && updated.second == targetMonth && updated.third == targetDay
            if (!createdHere && !updatedHere) continue
            val note = when {
                createdHere && updatedHere -> "اتعمل واتعدل النهاردة"
                createdHere -> "اتعمل النهاردة"
                else -> "اتعدل النهاردة"
            }
            out.add(V56DayItem("note", d.displayTitle, if (createdHere) d.createdAt else d.updatedAt, d.id, note = note))
        }
        for (r in recs) {
            val k = dayKey(r.created)
            if (k.first == targetYear && k.second == targetMonth && k.third == targetDay) {
                out.add(
                    V56DayItem(
                        "rec",
                        r.name,
                        r.created,
                        fileName = r.file.name,
                        note = "تسجيل " + Tools.duration(r.durationMs) +
                            (if (r.transcript.isNotBlank()) " • فيه تفريغ" else "")
                    )
                )
            }
        }
        for (rem in reminders) {
            val k = dayKey(rem.at)
            if (k.first == targetYear && k.second == targetMonth && k.third == targetDay) {
                out.add(V56DayItem("reminder", rem.title.ifBlank { "تذكير" }, rem.at, rem.noteId, note = "تذكير الساعة " + Tools.clock(rem.at)))
            }
        }
        for (t in tasks) {
            val k = dayKey(t.at)
            if (k.first == targetYear && k.second == targetMonth && k.third == targetDay) {
                out.add(V56DayItem("task", t.title.ifBlank { "مهمة" }, t.at, t.noteId, note = "مهمة الساعة " + Tools.clock(t.at)))
            }
        }
        return out.sortedBy { it.at }
    }

    fun prayersOf(targetYear: Int, targetMonth: Int, targetDay: Int): List<V56DayItem> {
        return try {
            val cal = Calendar.getInstance()
            cal.set(Calendar.YEAR, targetYear)
            cal.set(Calendar.MONTH, targetMonth)
            cal.set(Calendar.DAY_OF_MONTH, targetDay)
            cal.set(Calendar.HOUR_OF_DAY, 12)
            cal.set(Calendar.MINUTE, 0)
            val times = PrayerTimes.compute(
                settings.lat.toDouble(),
                settings.lng.toDouble(),
                settings.tzHours.toDouble(),
                PrayerTimes.method(settings.prayerMethod),
                cal
            )
            val startOfDay = Calendar.getInstance().apply {
                set(Calendar.YEAR, targetYear)
                set(Calendar.MONTH, targetMonth)
                set(Calendar.DAY_OF_MONTH, targetDay)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            times.list().map { (_, label, minutes) ->
                V56DayItem(
                    "prayer",
                    label,
                    startOfDay + minutes * 60_000L,
                    note = Tools.hhmm(minutes)
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    val monthNames = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )
    val weekNames = listOf("سبت", "أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة")

    val firstCal = remember(year, month) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }
    }
    val daysInMonth = firstCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val startColumn = firstCal.get(Calendar.DAY_OF_WEEK) % 7

    val selectedItems = remember(year, month, day, tick, notes, recs, reminders, tasks) {
        itemsOf(year, month, day) + prayersOf(year, month, day)
    }

    val monthCounts = remember(year, month, tick, notes, recs, reminders, tasks) {
        val map = HashMap<Int, Int>()
        for (d in 1..daysInMonth) {
            map[d] = itemsOf(year, month, d).size
        }
        map
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("◀ رجوع") }
            Text(
                "تقويم " + monthNames[month] + " " + year,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                if (settings.lat == 0f && settings.lng == 0f) {
                    ToastCompat.show(context, "حدد موقعك من تبويب الصلاة عشان المواقيت تتحسب")
                }
                tick++
            }) { Text("↻") }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                if (month == 0) {
                    month = 11
                    year -= 1
                } else {
                    month -= 1
                }
            }) { Text("◀") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                if (month == 11) {
                    month = 0
                    year += 1
                } else {
                    month += 1
                }
            }) { Text("▶") }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            for (w in weekNames) {
                Text(
                    w,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val totalCells = startColumn + daysInMonth
        val rows = ((totalCells + 6) / 7).coerceAtLeast(1)
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val index = r * 7 + c
                        val dayNumber = index - startColumn + 1
                        val inside = dayNumber in 1..daysInMonth
                        Box(
                            Modifier
                                .weight(1f)
                                .padding(2.dp)
                                .height(44.dp)
                                .background(
                                    if (inside && dayNumber == day) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = inside) {
                                    day = dayNumber
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (inside) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        dayNumber.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontSize = 12.sp
                                    )
                                    val count = monthCounts[dayNumber] ?: 0
                                    if (count > 0) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                                            for (i in 0 until count.coerceAtMost(3)) {
                                                Box(
                                                    Modifier
                                                        .size(4.dp)
                                                        .background(
                                                            MaterialTheme.colorScheme.primary,
                                                            CircleShape
                                                        )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Card(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                "يوم " + day + " " + monthNames[month] + " • " + selectedItems.size + " عنصر",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        if (selectedItems.isEmpty()) {
            Text(
                "مفيش حاجة متسجلة في اليوم ده. ملاحظاتك وتسجيلاتك وتذكيراتك هتظهر هنا.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            items(selectedItems) { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surface,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = item.kind != "prayer") {
                            val hit = V56Hit(
                                kind = if (item.kind == "rec") "rec" else "note",
                                title = item.title,
                                snippet = item.note,
                                at = item.at,
                                docId = item.docId,
                                fileName = item.fileName
                            )
                            v56OpenHit(context, hit)
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        emojiOf(item.kind),
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.note.isNotBlank()) {
                            Text(
                                item.note,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (item.kind != "prayer") {
                        Text("▸", style = MaterialTheme.typography.labelMedium, color = Color(0xFF7ED0A9.toInt()))
                    }
                }
            }
        }
    }
}

private fun emojiOf(kind: String): String = when (kind) {
    "prayer" -> "🕌"
    "rec" -> "🎙"
    "reminder" -> "⏰"
    "task" -> "✅"
    else -> "📝"
}

/** بطاقة الدليل الخاصة بالتقويم. */
object V56HelpCalendar {
    const val TITLE = "تقويم الشهر"
    const val KEYWORDS = "تقويم شهر مواقيت صلاة تسجيلات تذكيرات مهام"
    const val BODY = "شاشة واحدة بالشهر كله: كل يوم فيه نقط بتدل إن فيه حاجة، ودوسة على اليوم " +
        "بتفتح كل اللي فيه — الملاحظات اللي اتعملت أو اتعدلت فيه، التسجيلات، التذكيرات " +
        "والمهام اللي جوه التطبيق، ومواقيت الصلاة الستة. دوس على أي عنصر يفتحه في مكانه. " +
        "المواقيت بتتحسب من الموقع وطريقة الحساب اللي في تبويب الصلاة، وزرار ↻ بيحدث."
}
