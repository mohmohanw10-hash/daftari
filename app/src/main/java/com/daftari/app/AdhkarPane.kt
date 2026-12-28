package com.daftari.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import java.util.Calendar

/** ذِكر واحد: النص وعدد المرات. */
data class AdhkarItem(val text: String, val repeat: Int)

/**
 * أذكار الصباح والمساء + جدولة تذكير بعد الفجر وبعد العصر.
 * التذكير بيتبني على مواقيت دفتري نفسها (PrayerTimes) وبيعيد جدولة نفسه كل يوم.
 */
object Adhkar {

    const val KIND_MORNING = "morning"
    const val KIND_EVENING = "evening"

    fun morning(): List<AdhkarItem> = listOf(
        AdhkarItem("أعوذ بالله من الشيطان الرجيم. اللَّهُ لَا إِلَهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ… (آية الكرسي)", 1),
        AdhkarItem("قُلْ هُوَ اللَّهُ أَحَدٌ… والمعوذتين", 3),
        AdhkarItem("أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، والحمد لله، لا إله إلا الله وحده لا شريك له", 1),
        AdhkarItem("اللهم بك أصبحنا، وبك أمسينا، وبك نحيا، وبك نموت، وإليك النشور", 1),
        AdhkarItem("اللهم إني أسألك العفو والعافية في الدنيا والآخرة", 1),
        AdhkarItem("بسم الله الذي لا يضر مع اسمه شيء في الأرض ولا في السماء وهو السميع العليم", 3),
        AdhkarItem("رضيت بالله ربًا، وبالإسلام دينًا، وبمحمد ﷺ نبيًا", 3),
        AdhkarItem("حسبي الله لا إله إلا هو عليه توكلت وهو رب العرش العظيم", 7),
        AdhkarItem("سبحان الله وبحمده", 100),
        AdhkarItem("أستغفر الله وأتوب إليه", 100),
        AdhkarItem("اللهم صلِّ وسلّم على نبينا محمد", 10)
    )

    fun evening(): List<AdhkarItem> = listOf(
        AdhkarItem("أعوذ بالله من الشيطان الرجيم. اللَّهُ لَا إِلَهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ… (آية الكرسي)", 1),
        AdhkarItem("قُلْ هُوَ اللَّهُ أَحَدٌ… والمعوذتين", 3),
        AdhkarItem("أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، والحمد لله، لا إله إلا الله وحده لا شريك له", 1),
        AdhkarItem("اللهم بك أمسينا، وبك أصبحنا، وبك نحيا، وبك نموت، وإليك المصير", 1),
        AdhkarItem("اللهم إني أسألك العفو والعافية في الدنيا والآخرة", 1),
        AdhkarItem("بسم الله الذي لا يضر مع اسمه شيء في الأرض ولا في السماء وهو السميع العليم", 3),
        AdhkarItem("رضيت بالله ربًا، وبالإسلام دينًا، وبمحمد ﷺ نبيًا", 3),
        AdhkarItem("حسبي الله لا إله إلا هو عليه توكلت وهو رب العرش العظيم", 7),
        AdhkarItem("سبحان الله وبحمده", 100),
        AdhkarItem("أستغفر الله وأتوب إليه", 100),
        AdhkarItem("اللهم صلِّ وسلّم على نبينا محمد", 10)
    )

    fun countsOf(ctx: Context, kind: String): IntArray {
        val stored = ExtraPrefs.str(ctx, "adhkar_counts_$kind", "")
        val out = IntArray(16)
        if (stored.isNotBlank()) {
            val parts = stored.split(',')
            for (i in parts.indices) {
                if (i >= out.size) break
                out[i] = parts[i].toIntOrNull() ?: 0
            }
        }
        return out
    }

    fun saveCounts(ctx: Context, kind: String, counts: IntArray) {
        ExtraPrefs.putStr(ctx, "adhkar_counts_$kind", counts.joinToString(","))
    }

    fun resetCounts(ctx: Context, kind: String) {
        ExtraPrefs.putStr(ctx, "adhkar_counts_$kind", IntArray(16).joinToString(","))
    }

    // ------------------------------------------------------- التذكيرات
    private fun requestCode(kind: String): Int = if (kind == KIND_MORNING) 7301 else 7302

    fun pending(ctx: Context, kind: String): PendingIntent {
        val intent = Intent(ctx, AdhkarReceiver::class.java).apply {
            putExtra("kind", kind)
        }
        return PendingIntent.getBroadcast(
            ctx,
            requestCode(kind),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** يحدّد وقت التذكير الجاي (بعد الفجر أو بعد العصر) ويعيد الجدولة. */
    fun schedule(ctx: Context, settings: Settings, kind: String) {
        val enabled = ExtraPrefs.bool(ctx, "adhkar_on_$kind", false)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (am == null) return
        val pi = pending(ctx, kind)
        if (!enabled) {
            try {
                am.cancel(pi)
            } catch (e: Exception) {
            }
            return
        }
        val offset = ExtraPrefs.int(ctx, "adhkar_offset", 20).coerceIn(0, 180)
        val times = PrayerTimes.compute(
            settings.lat.toDouble(),
            settings.lng.toDouble(),
            settings.tzHours.toDouble(),
            PrayerTimes.method(settings.prayerMethod)
        )
        val base = if (kind == KIND_MORNING) times.fajr else times.asr
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, base + offset)
        }
        if (target.timeInMillis <= System.currentTimeMillis() + 60_000L) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.timeInMillis, pi)
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, target.timeInMillis, pi)
            }
        } catch (e: Exception) {
            try {
                am.set(AlarmManager.RTC_WAKEUP, target.timeInMillis, pi)
            } catch (e2: Exception) {
            }
        }
    }

    fun scheduleAll(ctx: Context, settings: Settings) {
        schedule(ctx, settings, KIND_MORNING)
        schedule(ctx, settings, KIND_EVENING)
    }
}

/** تذكير الأذكار: بيظهر إشعار وبيعيد الجدولة لبكرة. */
class AdhkarReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind") ?: Adhkar.KIND_MORNING
        val title = if (kind == Adhkar.KIND_MORNING) "أذكار الصباح" else "أذكار المساء"
        try {
            Notify.ensureChannels(context)
            val open = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "adhkar")
            }
            val pi = PendingIntent.getActivity(
                context,
                7400,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, Notify.CHANNEL_REMINDER)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText("وقت الأذكار — افتح دفتري واقرأهم بالعدّاد")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            Notify.show(context, Notify.notifyId("adhkar-$kind"), notification)
        } catch (e: Exception) {
        }
        try {
            val settings = Settings(context)
            Adhkar.schedule(context, settings, kind)
        } catch (e: Exception) {
        }
    }
}

@Composable
fun AdhkarPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var kind by remember { mutableStateOf(Adhkar.KIND_MORNING) }
    var counts by remember { mutableStateOf(Adhkar.countsOf(context, kind)) }
    var morningOn by remember { mutableStateOf(ExtraPrefs.bool(context, "adhkar_on_morning", false)) }
    var eveningOn by remember { mutableStateOf(ExtraPrefs.bool(context, "adhkar_on_evening", false)) }
    var offset by remember { mutableStateOf(ExtraPrefs.int(context, "adhkar_offset", 20).toString()) }

    val list = if (kind == Adhkar.KIND_MORNING) Adhkar.morning() else Adhkar.evening()
    val times = PrayerTimes.compute(
        settings.lat.toDouble(),
        settings.lng.toDouble(),
        settings.tzHours.toDouble(),
        PrayerTimes.method(settings.prayerMethod)
    )

    ExtraScroll {
        ExtraTitle("أذكار الصباح والمساء", "عدّاد لكل ذِكر، وتذكير بعد الفجر وبعد العصر على مواقيت دفتري")

        ExtraChips(
            listOf(Adhkar.KIND_MORNING to "الصباح", Adhkar.KIND_EVENING to "المساء"),
            kind
        ) {
            kind = it
            counts = Adhkar.countsOf(context, it)
        }
        Spacer(Modifier.height(6.dp))

        ExtraSection("التذكير") {
            ExtraToggle(
                "تذكير بعد الفجر",
                "الفجر النهاردة: " + Tools.hhmm(times.fajr),
                morningOn
            ) {
                morningOn = it
                ExtraPrefs.putBool(context, "adhkar_on_morning", it)
                Adhkar.schedule(context, settings, Adhkar.KIND_MORNING)
            }
            ExtraToggle(
                "تذكير بعد العصر",
                "العصر النهاردة: " + Tools.hhmm(times.asr),
                eveningOn
            ) {
                eveningOn = it
                ExtraPrefs.putBool(context, "adhkar_on_evening", it)
                Adhkar.schedule(context, settings, Adhkar.KIND_EVENING)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExtraField("بعد كام دقيقة؟", offset) {
                    offset = it
                    ExtraPrefs.putInt(context, "adhkar_offset", it.toIntOrNull() ?: 20)
                }
            }
            TextButton(onClick = {
                settings.click()
                Adhkar.scheduleAll(context, settings)
            }) { Text("ظبّط المواعيد من جديد") }
            Text(
                "التذكير بيشتغل على مواقيت الصلاة المضبوطة في دفتري (${settings.cityName}).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        ExtraSection("العدّاد") {
            TextButton(onClick = {
                settings.click()
                Adhkar.resetCounts(context, kind)
                counts = Adhkar.countsOf(context, kind)
            }) { Text("تصفير العدّادات") }
        }

        for ((index, dhikr) in list.withIndex()) {
            val count = counts.getOrElse(index) { 0 }
            val done = count >= dhikr.repeat
            ExtraSection {
                Text(dhikr.text, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$count / ${dhikr.repeat}",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .background(
                                if (done) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                if (count < dhikr.repeat) {
                                    settings.buzz()
                                    val updated = counts.copyOf()
                                    updated[index] = count + 1
                                    counts = updated
                                    Adhkar.saveCounts(context, kind, updated)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (done) "تم ✓" else "دوس للتسبيح", fontSize = 12.sp)
                    }
                }
            }
        }

        ExtraNote("العدّاد بيتصفّر لوحده لما تبدأ يوم جديد أو تختار الصباح/المساء من تاني.")
    }
}
