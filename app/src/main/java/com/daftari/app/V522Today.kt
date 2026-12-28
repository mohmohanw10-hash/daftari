package com.daftari.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/** ٥٫٢٢: سجل الفتحات (آخر ما فتحت + لسه ما اتفرجتش عليه + حاجات قديمة). */
object DocTouch {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_touch_v522", Context.MODE_PRIVATE)

    fun opened(ctx: Context, id: String) {
        if (id.isBlank()) return
        runCatching {
            val now = System.currentTimeMillis()
            val prev = sp(ctx).getString("hist", "") ?: ""
            val rest = prev.split(",").map { it.trim() }.filter { it.isNotBlank() && it != id }
            val next = (listOf(id) + rest).take(50)
            sp(ctx).edit()
                .putLong("open_$id", now)
                .putString("hist", next.joinToString(","))
                .apply()
        }
    }

    fun lastOpened(ctx: Context, id: String): Long =
        runCatching { sp(ctx).getLong("open_$id", 0L) }.getOrDefault(0L)

    fun played(ctx: Context, fileName: String) {
        runCatching {
            sp(ctx).edit().putLong("play_$fileName", System.currentTimeMillis()).apply()
        }
    }

    fun lastPlayed(ctx: Context, fileName: String): Long =
        runCatching { sp(ctx).getLong("play_$fileName", 0L) }.getOrDefault(0L)

    fun history(ctx: Context): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        val raw = runCatching { sp(ctx).getString("hist", "") ?: "" }.getOrDefault("")
        for (part in raw.split(",")) {
            val id = part.trim()
            if (id.isBlank()) continue
            val at = lastOpened(ctx, id)
            if (at > 0L) out.add(id to at)
        }
        return out
    }
}

/** بيانات لوحة اليوم وويدجتسها. */
object TodayData {

    data class Rem(val noteId: String, val title: String, val at: Long, val task: Boolean) {
        val key: String get() = (if (task) "task:" else "rem:") + noteId
    }

    fun dayRange(nowMs: Long): Pair<Long, Long> {
        val a = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val b = (a.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        return a.timeInMillis to b.timeInMillis
    }

    fun todayNotes(ctx: Context): List<Doc> {
        val today = NoteDates.todayKey()
        return runCatching {
            Documents.list(ctx).filter { NoteDates.docKey(it) == today }
        }.getOrDefault(emptyList())
    }

    fun todayReminders(ctx: Context): List<Rem> {
        val (a, b) = dayRange(System.currentTimeMillis())
        val out = ArrayList<Rem>()
        runCatching {
            for (r in NoteReminders.list(ctx)) {
                if (r.at in a until b) out.add(Rem(r.noteId, r.title, r.at, false))
            }
            for (t in NoteTasks.list(ctx)) {
                if (t.at in a until b) out.add(Rem(t.noteId, t.title, t.at, true))
            }
        }
        return out.sortedBy { it.at }
    }

    fun complete(ctx: Context, rem: Rem) {
        runCatching {
            if (rem.task) {
                NoteTasks.done(ctx, rem.noteId)
                Documents.load(ctx, rem.noteId)?.let { Documents.save(ctx, it.copy(taskAt = 0L)) }
            } else {
                NoteReminders.cancel(ctx, rem.noteId)
                Documents.load(ctx, rem.noteId)?.let { Documents.save(ctx, it.copy(reminderAt = 0L)) }
            }
        }
        V522Widgets.refreshAll(ctx)
    }

    fun completeByKey(ctx: Context, key: String): Boolean {
        val rem = todayReminders(ctx).firstOrNull { it.key == key } ?: return false
        complete(ctx, rem)
        return true
    }

    fun yesterdayUnopened(ctx: Context): List<Doc> {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val key = NoteDates.keyOf(cal)
        return runCatching {
            Documents.list(ctx).filter {
                NoteDates.docKey(it) == key && DocTouch.lastOpened(ctx, it.id) == 0L
            }
        }.getOrDefault(emptyList())
    }

    fun recentOpened(ctx: Context, limit: Int = 5): List<Pair<Doc, Long>> {
        val out = ArrayList<Pair<Doc, Long>>()
        runCatching {
            val byId = Documents.all(ctx).associateBy { it.id }
            for ((id, at) in DocTouch.history(ctx)) {
                if (out.size >= limit) break
                val d = byId[id] ?: continue
                if (d.trashed != 0L || d.archivedAt != 0L) continue
                out.add(d to at)
            }
        }
        return out
    }

    fun counts(ctx: Context): Pair<Int, Int> = todayNotes(ctx).size to todayReminders(ctx).size
}

/** أوزان استخدام بلوكات لوحة اليوم — بتتخزن وتحدد الترتيب مع الوقت. */
object TodayWeights {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_today_weights", Context.MODE_PRIVATE)

    fun get(ctx: Context, id: String): Int = runCatching { sp(ctx).getInt(id, 0) }.getOrDefault(0)

    fun bump(ctx: Context, id: String) {
        runCatching {
            sp(ctx).edit().putInt(id, get(ctx, id) + 1).apply()
        }
    }
}

/** فتح حاجات من برّه (الأدوات/الويدجتس) عن طريق MainActivity. */
object V522Nav {

    private fun go(ctx: Context, build: (Intent) -> Unit) {
        runCatching {
            val i = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                build(this)
            }
            ctx.startActivity(i)
        }
    }

    fun openDoc(ctx: Context, id: String) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
        it.putExtra(MainActivity.EXTRA_OPEN_DOC, id)
    }

    fun newNote(ctx: Context) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
        it.putExtra(MainActivity.EXTRA_NEW_NOTE, true)
    }

    fun recordings(ctx: Context) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
    }

    fun openRecording(ctx: Context, path: String) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
        it.putExtra(MainActivity.EXTRA_OPEN_RECORDING, path)
    }

    fun record(ctx: Context) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
        it.putExtra(MainActivity.EXTRA_AUTO_RECORD, true)
    }

    fun today(ctx: Context) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TODAY)
    }

    fun oldStuff(ctx: Context) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
        it.putExtra(MainActivity.EXTRA_SUBTAB, "oldstuff")
    }

    fun search(ctx: Context) = go(ctx) {
        it.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
        it.putExtra(MainActivity.EXTRA_SUBTAB, "searchall")
    }
}

private data class TodayLoad(
    val notes: List<Doc>,
    val rems: List<TodayData.Rem>,
    val unopened: List<Doc>,
    val recent: List<Pair<Doc, Long>>
)

/** ٥٫٢٢: شاشة «لوحة اليوم». */
@Composable
fun TodayDashboardPane(
    onOpenNote: (String) -> Unit,
    onNewNote: () -> Unit,
    onRecord: () -> Unit,
    onClose: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }

    var todayNotes by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var reminders by remember { mutableStateOf<List<TodayData.Rem>>(emptyList()) }
    var unopened by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var recent by remember { mutableStateOf<List<Pair<Doc, Long>>>(emptyList()) }

    LaunchedEffect(tick) {
        val r = withContext(Dispatchers.IO) {
            runCatching {
                TodayLoad(
                    TodayData.todayNotes(context),
                    TodayData.todayReminders(context),
                    TodayData.yesterdayUnopened(context),
                    TodayData.recentOpened(context, 5)
                )
            }.getOrNull()
        }
        if (r != null) {
            todayNotes = r.notes
            reminders = r.rems
            unopened = r.unopened
            recent = r.recent
        }
    }

    val now = Calendar.getInstance()
    val hour = now.get(Calendar.HOUR_OF_DAY)
    val morning = hour < 16
    val dateText = NoteDates.weekdayName(now) + " " +
        now.get(Calendar.DAY_OF_MONTH) + " " +
        NoteDates.monthName(now) + " " + now.get(Calendar.YEAR)
    val prayer = remember(tick) { runCatching { Widgets.nextPrayer(context) }.getOrNull() }

    val defaultOrder = if (morning) {
        listOf("reminders", "today", "unopened", "recent")
    } else {
        listOf("recent", "unopened", "today", "reminders")
    }
    val ordered = defaultOrder.sortedWith(
        compareBy(
            { id -> defaultOrder.indexOf(id) - TodayWeights.get(context, id).coerceAtMost(5) },
            { id -> defaultOrder.indexOf(id) }
        )
    )

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onClose != null) {
                TextButton(onClick = onClose) { Text("◀ رجوع") }
            }
            Text(
                "لوحة اليوم",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
        }
        Text(dateText, style = MaterialTheme.typography.titleSmall)
        if (prayer != null) {
            Text(
                "🕌 الصلاة الجاية: " + prayer.name + " " + prayer.timeText,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "النهاردة: ${todayNotes.size} ملاحظات و${reminders.size} تذكيرات",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onRecord,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
            ) { Text("🎙 تسجيل") }
            OutlinedButton(
                onClick = onNewNote,
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp)
            ) { Text("✍ ملاحظة جديدة") }
        }
        Spacer(Modifier.height(8.dp))

        for (block in ordered) {
            when (block) {
                "reminders" -> TodaySection(
                    title = "تذكيراتك",
                    empty = "مفيش تذكيرات النهاردة",
                    isEmpty = reminders.isEmpty(),
                    onTapped = { TodayWeights.bump(context, "reminders") }
                ) {
                    for (r in reminders) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                Tools.clock(r.at),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Text(
                                r.title.ifBlank { "ملاحظة" },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        TodayWeights.bump(context, "reminders")
                                        onOpenNote(r.noteId)
                                    }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { TodayData.complete(context, r) }
                                    tick++
                                }
                            }) { Text("✓") }
                        }
                    }
                }
                "today" -> TodaySection(
                    title = "النهاردة",
                    empty = "مفيش ملاحظات بتاريخ النهاردة",
                    isEmpty = todayNotes.isEmpty(),
                    onTapped = { TodayWeights.bump(context, "today") }
                ) {
                    for (d in todayNotes) {
                        TodayNoteRow(d, Tools.clock(d.updatedAt)) {
                            TodayWeights.bump(context, "today")
                            onOpenNote(d.id)
                        }
                    }
                }
                "unopened" -> TodaySection(
                    title = "لسه ما اتفرجتش عليه",
                    empty = "مفيش حاجة من امبارح لسه ما اتفتحتش",
                    isEmpty = unopened.isEmpty(),
                    onTapped = { TodayWeights.bump(context, "unopened") }
                ) {
                    for (d in unopened) {
                        TodayNoteRow(d, "امبارح") {
                            TodayWeights.bump(context, "unopened")
                            onOpenNote(d.id)
                        }
                    }
                }
                "recent" -> TodaySection(
                    title = "آخر ما فتحت",
                    empty = "مفيش ملاحظات اتفتحت قريب",
                    isEmpty = recent.isEmpty(),
                    onTapped = { TodayWeights.bump(context, "recent") }
                ) {
                    for ((d, at) in recent) {
                        TodayNoteRow(d, Tools.clock(at)) {
                            TodayWeights.bump(context, "recent")
                            onOpenNote(d.id)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
private fun TodaySection(
    title: String,
    empty: String,
    isEmpty: Boolean,
    onTapped: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onTapped() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            if (isEmpty) {
                Text(empty, style = MaterialTheme.typography.labelSmall)
            } else {
                Box {
                    content()
                }
            }
        }
    }
}

@Composable
private fun TodayNoteRow(doc: Doc, right: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            doc.displayTitle,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Text(right, style = MaterialTheme.typography.labelSmall)
    }
}
