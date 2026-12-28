package com.daftari.app

import android.app.NotificationManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * مؤقت بومودورو: تركيز ٢٥ / راحة ٥، وراحة طويلة بعد ٤ جلسات.
 * المدد قابلة للتعديل، وكل مرحلة بتخلص بيوصلك إشعار واهتزاز.
 */
@Composable
fun PomodoroPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var focusMin by remember { mutableStateOf(ExtraPrefs.int(context, "pomo_focus", 25).toString()) }
    var shortMin by remember { mutableStateOf(ExtraPrefs.int(context, "pomo_short", 5).toString()) }
    var longMin by remember { mutableStateOf(ExtraPrefs.int(context, "pomo_long", 20).toString()) }
    var roundTarget by remember { mutableStateOf(ExtraPrefs.int(context, "pomo_rounds", 4).toString()) }

    var phase by remember { mutableStateOf("focus") }
    var doneSessions by remember { mutableStateOf(ExtraPrefs.int(context, "pomo_done", 0)) }
    var running by remember { mutableStateOf(false) }
    var remaining by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(0L) }

    fun minutesOf(p: String): Int = when (p) {
        "short" -> shortMin.toIntOrNull() ?: 5
        "long" -> longMin.toIntOrNull() ?: 20
        else -> focusMin.toIntOrNull() ?: 25
    }

    fun labelOf(p: String): String = when (p) {
        "short" -> "راحة قصيرة"
        "long" -> "راحة طويلة"
        else -> "تركيز"
    }

    fun arm(p: String) {
        val ms = minutesOf(p).coerceIn(1, 120) * 60_000L
        total = ms
        remaining = ms
    }

    fun notifyPhaseEnd(next: String) {
        try {
            Notify.ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(
                Notify.notifyId("pomodoro"),
                Notify.preAlertNotification(
                    context,
                    if (next == "focus") "يلا نكمّل تركيز" else "خد راحة",
                    if (next == "focus") "الجلسة الجاية بتبدأ دلوقتي" else "استراحة ${minutesOf(next)} دقيقة"
                )
            )
        } catch (e: Exception) {
        }
        Tools.vibrate(context, 900L)
    }

    LaunchedEffect(Unit) {
        if (total == 0L) arm("focus")
    }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val endAt = System.currentTimeMillis() + remaining
        while (running) {
            val left = endAt - System.currentTimeMillis()
            remaining = if (left > 0) left else 0L
            if (left <= 0) {
                running = false
                val next = when (phase) {
                    "focus" -> {
                        doneSessions += 1
                        ExtraPrefs.putInt(context, "pomo_done", doneSessions)
                        if (doneSessions % (roundTarget.toIntOrNull() ?: 4) == 0) "long" else "short"
                    }
                    else -> "focus"
                }
                notifyPhaseEnd(next)
                phase = next
                arm(next)
            }
            delay(250)
        }
    }

    ExtraScroll {
        ExtraTitle("بومودورو", "٢٥ دقيقة تركيز، ٥ راحة، وراحة طويلة بعد ٤ جلسات (الكل قابل للتعديل)")

        ExtraSection("الجلسة") {
            Text(
                labelOf(phase),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                Tools.duration(remaining),
                style = MaterialTheme.typography.displayMedium
            )
            Spacer(Modifier.height(8.dp))
            val fraction = if (total > 0) (1f - (remaining.toFloat() / total)).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(
                progress = fraction,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    settings.click()
                    if (running) {
                        running = false
                    } else {
                        if (remaining <= 0) arm(phase)
                        running = true
                    }
                }) { Text(if (running) "إيقاف مؤقت" else if (remaining < total) "كمّل" else "ابدأ") }
                TextButton(onClick = {
                    settings.click()
                    running = false
                    phase = "focus"
                    arm("focus")
                }) { Text("من الأول") }
                TextButton(onClick = {
                    settings.click()
                    running = false
                    phase = if (phase == "focus") "short" else "focus"
                    arm(phase)
                }) { Text("بدّل المرحلة") }
            }
            Text("خلصت $doneSessions جلسة تركيز", style = MaterialTheme.typography.labelSmall)
        }

        ExtraSection("المدد بالدقايق") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    ExtraField("تركيز", focusMin) {
                        focusMin = it
                        ExtraPrefs.putInt(context, "pomo_focus", it.toIntOrNull() ?: 25)
                    }
                }
                Column(Modifier.weight(1f)) {
                    ExtraField("راحة", shortMin) {
                        shortMin = it
                        ExtraPrefs.putInt(context, "pomo_short", it.toIntOrNull() ?: 5)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    ExtraField("راحة طويلة", longMin) {
                        longMin = it
                        ExtraPrefs.putInt(context, "pomo_long", it.toIntOrNull() ?: 20)
                    }
                }
                Column(Modifier.weight(1f)) {
                    ExtraField("جلسات للراحة الطويلة", roundTarget) {
                        roundTarget = it
                        ExtraPrefs.putInt(context, "pomo_rounds", it.toIntOrNull() ?: 4)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = {
                settings.click()
                running = false
                phase = "focus"
                arm("focus")
            }) { Text("طبّق المدد الجديدة") }
        }

        ExtraNote("المؤقت بيكمّل شغل وهو التطبيق مفتوح. لو قفلت التطبيق أو الشاشة، الإشعار بيوصل بس العدّاد بيرجع لبداية المرحلة.")
    }
}
