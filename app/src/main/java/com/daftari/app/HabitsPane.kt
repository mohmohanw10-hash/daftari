package com.daftari.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** متابعة العادات: تختار عادة، تعلّمها كل يوم، وتشوف السلسلة والأسبوع. */
object Habits {

    private const val KEY = "habits"

    class Habit(val id: String, val name: String, val days: MutableList<String>)

    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun today(): String = dayFmt.format(Date())

    fun dayBefore(daysAgo: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return dayFmt.format(c.time)
    }

    fun list(ctx: android.content.Context): List<Habit> {
        val o = ExtraPrefs.json(ctx, KEY)
        val arr = o.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<Habit>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val days = ArrayList<String>()
            val d = item.optJSONArray("days") ?: JSONArray()
            for (j in 0 until d.length()) days.add(d.optString(j, ""))
            out.add(Habit(item.optString("id", "h$i"), item.optString("name", "عادة"), days))
        }
        return out
    }

    fun save(ctx: android.content.Context, habits: List<Habit>) {
        val arr = JSONArray()
        for (h in habits) {
            val item = JSONObject()
            item.put("id", h.id)
            item.put("name", h.name)
            val days = JSONArray()
            for (d in h.days.sorted()) days.put(d)
            item.put("days", days)
            arr.put(item)
        }
        val o = JSONObject()
        o.put("items", arr)
        ExtraPrefs.putJson(ctx, KEY, o)
    }

    fun streak(h: Habit): Int {
        var n = 0
        var i = 0
        // لو النهاردة مش متعلّم، السلسلة بتتحسب من إمبارح
        if (!h.days.contains(dayBefore(0))) i = 1
        while (h.days.contains(dayBefore(i))) {
            n++
            i++
        }
        return n
    }
}

@Composable
fun HabitsPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var habits by remember { mutableStateOf(Habits.list(context)) }
    var newName by remember { mutableStateOf("") }

    fun refresh() {
        habits = Habits.list(context)
    }

    ExtraScroll {
        ExtraTitle("العادات اليومية", "علّم العادة كل يوم، وشوف السلسلة وآخر أسبوع")

        ExtraSection("عادة جديدة") {
            ExtraField("اسم العادة", newName, numeric = false) { newName = it }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = {
                settings.click()
                val name = newName.trim()
                if (name.isEmpty()) return@TextButton
                val current = Habits.list(context).toMutableList()
                current.add(Habits.Habit("h" + System.currentTimeMillis(), name, ArrayList()))
                Habits.save(context, current)
                newName = ""
                refresh()
            }) { Text("＋ ضيف") }
        }

        if (habits.isEmpty()) {
            ExtraNote("مفيش عادات لسه. اكتب اسم عادة واضغط ضيف.")
        }

        for (h in habits) {
            ExtraSection(h.name) {
                val doneToday = h.days.contains(Habits.today())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(
                                if (doneToday) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surface,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                settings.click()
                                val current = Habits.list(context).toMutableList()
                                val index = current.indexOfFirst { it.id == h.id }
                                if (index >= 0) {
                                    val habit = current[index]
                                    if (habit.days.contains(Habits.today())) {
                                        habit.days.remove(Habits.today())
                                    } else {
                                        habit.days.add(Habits.today())
                                    }
                                    Habits.save(context, current)
                                    refresh()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (doneToday) "✓" else "○", fontSize = 18.sp)
                    }
                    Spacer(Modifier.size(4.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (doneToday) "اتعملت النهاردة" else "لسه النهاردة",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text("سلسلة ${Habits.streak(h)} يوم", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = {
                        settings.click()
                        Habits.save(context, Habits.list(context).filter { it.id != h.id })
                        refresh()
                    }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val week = listOf("س", "ح", "ن", "ث", "ر", "خ", "ج")
                    for (i in 6 downTo 0) {
                        val day = Habits.dayBefore(i)
                        val on = h.days.contains(day)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(34.dp)
                                .background(
                                    if (on) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface,
                                    RoundedCornerShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                week[(6 - i) % 7],
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        ExtraNote("العادات محفوظة على الجهاز في دفتري، والسلسلة بتتقاس بأيام متتالية.")
    }
}
