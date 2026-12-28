package com.daftari.app

import android.content.Context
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

/** المفكرة اليومية: مذكرة لكل يوم بتتعمل لوحدها أول ما تفتحها. */
object Journal {

    const val KIND = "journal"

    fun keyOf(cal: Calendar): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )

    fun todayKey(): String = keyOf(Calendar.getInstance())

    fun dateOfKey(key: String): Calendar {
        val cal = Calendar.getInstance()
        val parts = key.split("-")
        if (parts.size == 3) {
            val y = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            val d = parts[2].toIntOrNull()
            if (y != null && m != null && d != null) {
                cal.set(Calendar.YEAR, y)
                cal.set(Calendar.MONTH, m - 1)
                cal.set(Calendar.DAY_OF_MONTH, d)
                cal.set(Calendar.HOUR_OF_DAY, 12)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
            }
        }
        return cal
    }

    fun titleOf(key: String): String = "مفكرة " + Tools.date(dateOfKey(key).timeInMillis)

    fun all(ctx: Context): List<Doc> =
        Documents.all(ctx)
            .filter { it.kind == KIND && it.trashed == 0L && it.journalDate.isNotBlank() }
            .sortedByDescending { it.journalDate }

    fun find(ctx: Context, key: String): Doc? =
        Documents.all(ctx).firstOrNull {
            it.kind == KIND && it.journalDate == key && it.trashed == 0L
        }

    fun openOrCreate(ctx: Context, key: String): Doc {
        val found = find(ctx, key)
        if (found != null) return found
        val created = Doc(
            title = titleOf(key),
            blocks = listOf(Block()),
            kind = KIND,
            journalDate = key
        )
        return Documents.save(ctx, created)
    }
}

/** شاشة المفكرة اليومية: تنقّل بين الأيام + تقويم شهر + آخر الأيام المكتوبة. */
@Composable
fun JournalScreen(
    onClose: () -> Unit,
    onOpenDoc: (String) -> Unit
) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var month by remember { mutableStateOf(Calendar.getInstance()) }
    var entries by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(tick) {
        entries = withContext(Dispatchers.IO) { Journal.all(context) }
    }

    fun open(key: String) {
        if (busy) return
        busy = true
        scope.launch {
            val doc = withContext(Dispatchers.IO) { Journal.openOrCreate(context, key) }
            busy = false
            tick++
            onOpenDoc(doc.id)
        }
    }

    val today = Journal.todayKey()
    val entriesByKey = remember(entries) { entries.associateBy { it.journalDate } }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                "مفكرة اليوم",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { open(today) }) { Text("اليوم") }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            month = (month.clone() as Calendar).apply {
                                add(Calendar.MONTH, -1)
                            }
                        }) { Text("‹") }
                        Text(
                            monthTitle(month),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            month = (month.clone() as Calendar).apply {
                                add(Calendar.MONTH, 1)
                            }
                        }) { Text("›") }
                    }

                    Row(Modifier.fillMaxWidth()) {
                        listOf("سبت", "أحد", "اثن", "ثلا", "أرب", "خمي", "جمع").forEach { d ->
                            Text(
                                d,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))

                    val cells = monthCells(month)
                    var index = 0
                    while (index < cells.size) {
                        Row(Modifier.fillMaxWidth()) {
                            for (col in 0 until 7) {
                                val day = cells.getOrNull(index + col)
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .padding(2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (day == null) {
                                        Spacer(Modifier.size(34.dp))
                                    } else {
                                        val key = dayKey(month, day)
                                        val hasEntry = entriesByKey.containsKey(key)
                                        val isToday = key == today
                                        Box(
                                            Modifier
                                                .size(34.dp)
                                                .background(
                                                    when {
                                                        isToday -> MaterialTheme.colorScheme.primary
                                                        hasEntry -> MaterialTheme.colorScheme.primaryContainer
                                                        else -> androidx.compose.ui.graphics.Color.Transparent
                                                    },
                                                    CircleShape
                                                )
                                                .clickable { open(key) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                arabicNumber(day),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (hasEntry || isToday) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isToday) MaterialTheme.colorScheme.onPrimary
                                                else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                            index += 7
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { open(today) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("افتح مفكرة النهاردة") }

            Spacer(Modifier.height(14.dp))
            Text("آخر الأيام", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            if (entries.isEmpty()) {
                Text(
                    "لسه مفيش أيام مكتوبة — أول يوم هيتسجل هنا.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                for (doc in entries.take(20)) {
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable { onOpenDoc(doc.id) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    Journal.titleOf(doc.journalDate),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val line = doc.snippetLine
                                if (line.isNotBlank()) {
                                    Text(
                                        line,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text("${doc.wordCount} كلمة", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

private fun monthTitle(cal: Calendar): String {
    val fmt = java.text.SimpleDateFormat("MMMM yyyy", Locale("ar"))
    return fmt.format(cal.time)
}

private fun monthCells(month: Calendar): List<Int?> {
    val first = (month.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    val max = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    val offset = first.get(Calendar.DAY_OF_WEEK) % 7 // السبت أول الأسبوع
    val cells = ArrayList<Int?>()
    for (i in 0 until offset) cells.add(null)
    for (d in 1..max) cells.add(d)
    while (cells.size % 7 != 0) cells.add(null)
    return cells
}

private fun dayKey(month: Calendar, day: Int): String {
    val cal = (month.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, 12)
    }
    return Journal.keyOf(cal)
}

private fun arabicNumber(n: Int): String {
    val digits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    val sb = StringBuilder()
    for (c in n.toString()) {
        val d = c - '0'
        sb.append(if (d in 0..9) digits[d] else c)
    }
    return sb.toString()
}
