package com.daftari.app

import android.app.TimePickerDialog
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun ToolsTab(initialSub: String) {

    val tabs = listOf("حاسبة", "مؤقت", "ساعة إيقاف", "منبهات", "قبلة", "ماسح")
    val keys = listOf("calc", "timer", "stopwatch", "alarms", "qibla", "scan")
    var selected by remember {
        mutableStateOf(keys.indexOf(initialSub).let { if (it < 0) 0 else it })
    }

    LaunchedEffect(initialSub) {
        val idx = keys.indexOf(initialSub)
        if (idx >= 0) selected = idx
    }

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selected, edgePadding = 4.dp) {
            tabs.forEachIndexed { index, label ->
                Tab(
                    selected = selected == index,
                    onClick = { selected = index },
                    text = { Text(label, fontSize = 13.sp, maxLines = 1) }
                )
            }
        }
        Box(Modifier.weight(1f)) {
            when (selected) {
                0 -> CalcPanel()
                1 -> TimerPane()
                2 -> StopwatchPane()
                3 -> AlarmsPane()
                4 -> QiblaPane()
                else -> ScannerTab()
            }
        }
    }
}

// ---------------------------------------------------------------- الحاسبة

/** مقيّم تعبيرات بسقوط تكراري (أقواس، أس، جذر، نسبة، دوال). */
object Calc {

    /**
     * 5.19: تنظيف المدخل قبل الحساب — الأرقام العربية/الفارسية والفاصلة العشرية العربية،
     * وعلامات الضرب والقسمة اللي بتيجي من لوحة مفاتيح الموبايل.
     */
    /**
     * ٥٫٤٠: تطبيع المدخل — يشيل علامات الاتجاه الخفية، يحوّل الأرقام العربية/الفارسية والفاصلة العشرية
     * العربية، ويحوّل أي سطور جديدة لـ«+» عشان العملية الملصوقة من ملاحظة أو واتساب تتقيّم كسطر واحد طويل.
     */
    fun normInput(raw: String): String {
        if (raw.isEmpty()) return raw
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when {
                ch == '\u200B' || ch == '\u200C' || ch == '\u200D' || ch == '\u200E' || ch == '\u200F' ||
                    ch == '\u2060' || ch == '\uFEFF' || ch == '\u061C' || ch == '\u00AD' ||
                    ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069' -> Unit
                ch in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                ch in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                ch == '٫' || ch == '٬' || ch == ',' -> sb.append('.')
                ch == '٪' -> sb.append('%')
                ch == '×' -> sb.append('*')
                ch == '÷' -> sb.append('/')
                ch == '−' || ch == '–' || ch == '—' -> sb.append('-')
                ch == '\r' || ch == '\n' -> sb.append('\n')
                else -> sb.append(ch)
            }
        }
        var text = sb.toString()
        if (text.contains('\n')) {
            val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            val out = StringBuilder()
            for (line in lines) {
                if (out.isEmpty()) {
                    out.append(line)
                    continue
                }
                val last = out[out.length - 1]
                val first = line[0]
                val prevOp = last == '+' || last == '-' || last == '*' || last == '/' || last == '^' || last == '('
                val nextOp = first == '+' || first == '-' || first == '*' || first == '/' || first == '^' || first == ')' || first == '%'
                if (prevOp || nextOp) out.append(line) else out.append('+').append(line)
            }
            text = out.toString()
            while (text.contains("++")) text = text.replace("++", "+")
        }
        return text.trim()
    }

    private fun clean(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in normInput(raw)) {
            when {
                ch in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                ch in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                ch == '٫' || ch == ',' || ch == '٬' -> sb.append('.')
                ch == '٪' -> sb.append('%')
                ch == '×' || ch == '*' || ch == 'x' || ch == 'X' -> sb.append('*')
                ch == '÷' || ch == '/' -> sb.append('/')
                ch == '−' || ch == '–' || ch == '—' -> sb.append('-')
                ch == ' ' || ch == '\u00A0' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    fun evaluate(raw: String): Double {
        val src = clean(raw)
        if (src.isEmpty()) throw IllegalArgumentException("فاضي")
        val parser = ExprParser(src)
        return parser.parse()
    }

    /** ناتج لو التعبير سليم، أو null لو لسه ناقص/غلط. */
    fun tryEvaluate(raw: String): Double? {
        if (raw.isBlank()) return null
        return runCatching { evaluate(raw) }.getOrNull()
    }

    fun format(v: Double): String {
        if (v.isNaN()) return "خطأ"
        if (v.isInfinite()) return "∞"
        val rounded = Math.round(v * 1e8) / 1e8
        if (rounded == Math.floor(rounded) && kotlin.math.abs(rounded) < 1e15) {
            return rounded.toLong().toString()
        }
        val s = String.format(Locale.US, "%.8f", rounded)
        return s.trimEnd('0').trimEnd('.')
    }

    private class ExprParser(private val src: String) {

        private var i = 0

        fun parse(): Double {
            val v = expr()
            skip()
            if (i < src.length) throw IllegalArgumentException("رمز غريب")
            return v
        }

        private fun skip() {
            while (i < src.length && (src[i] == ' ' || src[i] == '\u00A0')) i++
        }

        private fun peek(): Char = if (i < src.length) src[i] else '\u0000'

        private fun expr(): Double {
            var v = term()
            while (true) {
                skip()
                val c = peek()
                when (c) {
                    '+' -> {
                        i++
                        v += term()
                    }
                    '-' -> {
                        i++
                        v -= term()
                    }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = unary()
            while (true) {
                skip()
                val c = peek()
                when (c) {
                    '*', '×' -> {
                        i++
                        v *= unary()
                    }
                    '/', '÷' -> {
                        i++
                        val d = unary()
                        if (d == 0.0) throw IllegalArgumentException("قسمة على صفر")
                        v /= d
                    }
                    else -> return v
                }
            }
        }

        private fun unary(): Double {
            skip()
            val c = peek()
            if (c == '-') {
                i++
                return -unary()
            }
            if (c == '+') {
                i++
                return unary()
            }
            return power()
        }

        private fun power(): Double {
            val base = atom()
            skip()
            if (peek() == '^') {
                i++
                return Math.pow(base, unary())
            }
            return base
        }

        private fun atom(): Double {
            skip()
            if (i >= src.length) throw IllegalArgumentException("تعبير ناقص")
            val c = src[i]
            if (c == '(') {
                i++
                val v = expr()
                skip()
                if (peek() == ')') i++
                return v
            }
            if (c == '√') {
                i++
                return Math.sqrt(unary())
            }
            if (c.isLetter()) {
                val start = i
                while (i < src.length && src[i].isLetter()) i++
                val name = src.substring(start, i).lowercase(Locale.US)
                skip()
                if (name == "pi") return Math.PI
                if (name == "e") return Math.E
                if (peek() == '(') {
                    i++
                    val arg = expr()
                    skip()
                    if (peek() == ')') i++
                    return when (name) {
                        "sqrt" -> Math.sqrt(arg)
                        "abs" -> kotlin.math.abs(arg)
                        "sin" -> Math.sin(Math.toRadians(arg))
                        "cos" -> Math.cos(Math.toRadians(arg))
                        "tan" -> Math.tan(Math.toRadians(arg))
                        "log" -> Math.log10(arg)
                        "ln" -> kotlin.math.ln(arg)
                        else -> throw IllegalArgumentException("دالة غير معروفة")
                    }
                }
                throw IllegalArgumentException("دالة غير معروفة")
            }
            val start = i
            while (i < src.length && (src[i].isDigit() || src[i] == '.')) i++
            if (i == start) throw IllegalArgumentException("رمز غريب")
            var v = src.substring(start, i).toDoubleOrNull()
                ?: throw IllegalArgumentException("رقم غلط")
            skip()
            if (peek() == '%') {
                i++
                v /= 100.0
            }
            return v
        }
    }
}

// ---------------------------------------------------------------- المؤقت

@Composable
private fun TimerPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    var minutes by remember { mutableStateOf("5") }
    var seconds by remember { mutableStateOf("0") }
    var remaining by remember { mutableStateOf(0L) }
    var running by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var endAt by remember { mutableStateOf(0L) }

    LaunchedEffect(running) {
        while (running) {
            val left = endAt - System.currentTimeMillis()
            remaining = if (left > 0) left else 0L
            if (left <= 0) {
                running = false
                finished = true
                Sound.startRing(context)
                Tools.vibrate(context, 1200)
            }
            delay(200)
        }
    }

    fun startTimer() {
        val fromInputs = ((minutes.toLongOrNull() ?: 0L) * 60L + (seconds.toLongOrNull() ?: 0L)) * 1000L
        val target = when {
            remaining > 0 && !finished -> remaining
            else -> fromInputs
        }
        if (target <= 0) return
        remaining = target
        endAt = System.currentTimeMillis() + target
        running = true
        finished = false
        settings.click()
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (remaining > 0) Tools.duration(remaining) else "00:00",
            style = MaterialTheme.typography.displayLarge
        )
        if (finished) {
            Spacer(Modifier.height(8.dp))
            Text("!خلص الوقت", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                Sound.stopRing()
                finished = false
                remaining = 0L
            }) { Text("إيقاف الرنين") }
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { minutes = it.filter { c -> c.isDigit() }.take(3) },
                label = { Text("دقايق") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().weight(1f)
            )
            OutlinedTextField(
                value = seconds,
                onValueChange = { seconds = it.filter { c -> c.isDigit() }.take(2) },
                label = { Text("ثواني") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                minutes = "1"; seconds = "0"
            }) { Text("١ د") }
            TextButton(onClick = {
                minutes = "3"; seconds = "0"
            }) { Text("٣ د") }
            TextButton(onClick = {
                minutes = "5"; seconds = "0"
            }) { Text("٥ د") }
            TextButton(onClick = {
                minutes = "10"; seconds = "0"
            }) { Text("١٠ د") }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!running) {
                Card(modifier = Modifier.clickable { startTimer() }) {
                    Text("ابدأ", Modifier.padding(horizontal = 30.dp, vertical = 14.dp))
                }
            } else {
                Card(modifier = Modifier.clickable {
                    running = false
                    settings.click()
                }) {
                    Text("إيقاف مؤقت", Modifier.padding(horizontal = 30.dp, vertical = 14.dp))
                }
            }
            Card(modifier = Modifier.clickable {
                running = false
                remaining = 0L
                finished = false
                Sound.stopRing()
                settings.click()
            }) {
                Text("تصفير", Modifier.padding(horizontal = 30.dp, vertical = 14.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

// ---------------------------------------------------------------- ساعة الإيقاف

@Composable
private fun StopwatchPane() {

    val settings = LocalSettings.current
    var running by remember { mutableStateOf(false) }
    var base by remember { mutableStateOf(0L) }
    var startedAt by remember { mutableStateOf(0L) }
    var laps by remember { mutableStateOf<List<Long>>(emptyList()) }
    var now by remember { mutableStateOf(0L) }

    LaunchedEffect(running) {
        while (running) {
            now = base + (System.currentTimeMillis() - startedAt)
            delay(50)
        }
    }

    val elapsed = if (running) now else base

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stopwatchText(elapsed), style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(modifier = Modifier.clickable {
                settings.click()
                if (running) {
                    base = base + (System.currentTimeMillis() - startedAt)
                    running = false
                } else {
                    startedAt = System.currentTimeMillis()
                    running = true
                }
                now = base
            }) {
                Text(
                    if (running) "إيقاف" else "ابدأ",
                    Modifier.padding(horizontal = 26.dp, vertical = 12.dp)
                )
            }
            Card(modifier = Modifier.clickable {
                settings.click()
                if (running) {
                    val t = base + (System.currentTimeMillis() - startedAt)
                    laps = laps + t
                }
            }) { Text("لفة", Modifier.padding(horizontal = 26.dp, vertical = 12.dp)) }
            Card(modifier = Modifier.clickable {
                settings.click()
                running = false
                base = 0L
                now = 0L
                laps = emptyList()
            }) { Text("تصفير", Modifier.padding(horizontal = 26.dp, vertical = 12.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(Modifier.fillMaxWidth()) {
            items(laps.size) { index ->
                val lapTime = laps[index]
                val previous = if (index == 0) 0L else laps[index - 1]
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("لفة ${index + 1}", modifier = Modifier.weight(1f))
                    Text(stopwatchText(lapTime - previous), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(10.dp))
                    Text(stopwatchText(lapTime), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun stopwatchText(ms: Long): String {
    val total = (ms / 10).coerceAtLeast(0)
    val cent = total % 100
    val sec = (total / 100) % 60
    val min = (total / 6000) % 60
    val hour = total / 360000
    return if (hour > 0) {
        String.format(Locale.US, "%d:%02d:%02d.%02d", hour, min, sec, cent)
    } else {
        String.format(Locale.US, "%02d:%02d.%02d", min, sec, cent)
    }
}

// ---------------------------------------------------------------- المنبهات

@Composable
private fun AlarmsPane() {

    val context = LocalContext.current
    val settings = LocalSettings.current
    var alarms by remember { mutableStateOf<List<AlarmItem>>(emptyList()) }
    var pendingTime by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingLabel by remember { mutableStateOf("منبه") }
    var editing by remember { mutableStateOf<AlarmItem?>(null) }

    LaunchedEffect(Unit) {
        alarms = Alarms.list(context)
    }

    fun refresh() {
        alarms = Alarms.list(context)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("منبهاتك", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (settings.reminderMinutes > 0 && settings.preAlert) {
                        "بيوصلك تنبيه قبل المنبه بـ ${settings.reminderMinutes} دقيقة"
                    } else {
                        "من غير تنبيه مسبق"
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
            TextButton(onClick = {
                settings.click()
                val cal = java.util.Calendar.getInstance()
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        pendingTime = hour to minute
                        pendingLabel = "منبه"
                    },
                    cal.get(java.util.Calendar.HOUR_OF_DAY),
                    cal.get(java.util.Calendar.MINUTE),
                    true
                ).show()
            }) { Text("＋ منبه جديد") }
        }

        if (alarms.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                Text("مفيش منبهات — ضيف واحد", style = MaterialTheme.typography.bodyLarge)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(alarms, key = { it.id }) { alarm ->
                Card(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            settings.click()
                            editing = alarm
                        },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(alarm.timeText, style = MaterialTheme.typography.headlineSmall)
                            Text(alarm.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (alarm.daily) "كل يوم • اضغط للتعديل" else "مرة واحدة • اضغط للتعديل",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Switch(
                            checked = alarm.enabled,
                            onCheckedChange = { on ->
                                settings.click()
                                Alarms.setEnabled(context, alarm, on)
                                refresh()
                            }
                        )
                        TextButton(onClick = {
                            settings.click()
                            Alarms.remove(context, alarm)
                            refresh()
                        }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    val time = pendingTime
    if (time != null) {
        AlertDialog(
            onDismissRequest = { pendingTime = null },
            title = { Text("تسمية المنبه ${Tools.hhmm(time.first, time.second)}") },
            text = {
                OutlinedTextField(
                    value = pendingLabel,
                    onValueChange = { pendingLabel = it },
                    label = { Text("التسمية") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val item = AlarmItem(
                        hour = time.first,
                        minute = time.second,
                        label = pendingLabel.ifBlank { "منبه" },
                        enabled = true,
                        daily = true
                    )
                    Alarms.upsert(context, item)
                    pendingTime = null
                    refresh()
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTime = null }) { Text("إلغاء") }
            }
        )
    }

    // تعديل منبه موجود: الوقت والتسمية والتكرار
    val edit = editing
    if (edit != null) {
        var hour by remember(edit.id) { mutableStateOf(edit.hour) }
        var minute by remember(edit.id) { mutableStateOf(edit.minute) }
        var label by remember(edit.id) { mutableStateOf(edit.label) }
        var daily by remember(edit.id) { mutableStateOf(edit.daily) }
        var enabled by remember(edit.id) { mutableStateOf(edit.enabled) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("تعديل المنبه") },
            text = {
                Column {
                    TextButton(onClick = {
                        TimePickerDialog(
                            context,
                            { _, h, m ->
                                hour = h
                                minute = m
                            },
                            hour,
                            minute,
                            true
                        ).show()
                    }) {
                        Text(
                            "الوقت: " + Tools.hhmm(hour, minute),
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(40) },
                        label = { Text("التسمية") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("كل يوم", modifier = Modifier.weight(1f))
                        Switch(
                            checked = daily,
                            onCheckedChange = { daily = it }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("مفعّل", modifier = Modifier.weight(1f))
                        Switch(
                            checked = enabled,
                            onCheckedChange = { enabled = it }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    settings.click()
                    Alarms.upsert(
                        context,
                        edit.copy(
                            hour = hour,
                            minute = minute,
                            label = label.trim().ifBlank { "منبه" },
                            daily = daily,
                            enabled = enabled
                        )
                    )
                    editing = null
                    refresh()
                }) { Text("حفظ") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        settings.click()
                        Alarms.remove(context, edit)
                        editing = null
                        refresh()
                    }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { editing = null }) { Text("إلغاء") }
                }
            }
        )
    }
}
