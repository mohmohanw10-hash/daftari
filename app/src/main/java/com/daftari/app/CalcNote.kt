package com.daftari.app

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** ٥٫٣٤: سطر في حاسبة الملاحظات — ملاحظة/اسم + عملية حسابية. */
data class CalcNoteLine(
    val id: String,
    val note: String = "",
    val expr: String = ""
)

/** تقييم العمليات الحسابية البسيطة: + − × ÷ ( ) وأرقام عشرية. */
object CalcExpr {

    fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                '٫' -> sb.append('.')
                '×', 'x', 'X', '＊' -> sb.append('*')
                '÷', '／' -> sb.append('/')
                '−', '–', '—' -> sb.append('-')
                '،' -> sb.append(',')
                ' ', '\u00A0' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun eval(raw: String): Double? {
        val text = normalize(raw).trim()
        if (text.isEmpty()) return null
        return try {
            val p = Parser(text)
            val v = p.parseExpr()
            if (p.pos != text.length || v.isNaN() || v.isInfinite()) null else v
        } catch (e: Exception) {
            null
        }
    }

    fun format(v: Double?): String {
        if (v == null || v.isNaN() || v.isInfinite()) return "—"
        val r = Math.round(v * 10000.0) / 10000.0
        return if (Math.abs(r - Math.rint(r)) < 1e-9) {
            r.toLong().toString()
        } else {
            java.math.BigDecimal.valueOf(r).stripTrailingZeros().toPlainString()
        }
    }

    private class Parser(val s: String) {
        var pos = 0

        fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'

        fun parseExpr(): Double {
            var v = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += parseTerm() }
                    '-' -> { pos++; v -= parseTerm() }
                    else -> return v
                }
            }
        }

        fun parseTerm(): Double {
            var v = parseFactor()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= parseFactor() }
                    '/' -> {
                        pos++
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("div0")
                        v /= d
                    }
                    else -> return v
                }
            }
        }

        fun parseFactor(): Double {
            val c = peek()
            if (c == '+') { pos++; return parseFactor() }
            if (c == '-') { pos++; return -parseFactor() }
            if (c == '(') {
                pos++
                val v = parseExpr()
                if (peek() != ')') throw IllegalArgumentException("paren")
                pos++
                return v
            }
            val start = pos
            var dot = false
            while (pos < s.length) {
                val ch = s[pos]
                if (ch.isDigit()) { pos++ }
                else if (ch == '.' && !dot) { dot = true; pos++ }
                else break
            }
            if (pos == start) throw IllegalArgumentException("num")
            return s.substring(start, pos).toDouble()
        }
    }
}

/** تخزين أسطر حاسبة الملاحظات في JSON محلي. */
object CalcNoteStore {

    private const val FILE = "calcnote.json"

    private fun file(ctx: Context): File = File(ctx.applicationContext.filesDir, FILE)

    fun newId(): String =
        "cn_" + System.currentTimeMillis().toString(36) +
            (100 + (Math.random() * 900).toInt()).toString(36)

    fun load(ctx: Context): List<CalcNoteLine> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<CalcNoteLine>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    CalcNoteLine(
                        id = o.optString("id", newId()),
                        note = o.optString("note", ""),
                        expr = o.optString("expr", "")
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, list: List<CalcNoteLine>) {
        try {
            val arr = JSONArray()
            for (l in list) {
                val o = JSONObject()
                o.put("id", l.id)
                o.put("note", l.note)
                o.put("expr", l.expr)
                arr.put(o)
            }
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }
}

/** ٥٫٣٤: أداة «حاسبة الملاحظات» — سطور عمليات ونتايج + المجموع في الآخر. */
@Composable
fun CalcNotePane(onClose: () -> Unit) {

    val context = LocalContext.current
    val view = LocalView.current

    var lines by remember { mutableStateOf<List<CalcNoteLine>>(emptyList()) }
    var activeId by remember { mutableStateOf("") }
    var focusTick by remember { mutableStateOf(0) }
    val focusers = remember { mutableMapOf<String, FocusRequester>() }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { CalcNoteStore.load(context) }
        lines = if (loaded.isEmpty()) listOf(CalcNoteLine(CalcNoteStore.newId())) else loaded
        activeId = lines.lastOrNull()?.id ?: ""
    }

    fun persist(list: List<CalcNoteLine>) {
        lines = list
        CalcNoteStore.save(context, list)
    }

    fun addLine(focusIt: Boolean = true) {
        val nl = CalcNoteLine(CalcNoteStore.newId())
        persist(lines + nl)
        activeId = nl.id
        if (focusIt) focusTick++
    }

    fun appendOp(sym: String) {
        if (lines.isEmpty()) {
            val nl = CalcNoteLine(CalcNoteStore.newId(), "", sym)
            persist(listOf(nl))
            activeId = nl.id
            return
        }
        val id = activeId.takeIf { a -> lines.any { it.id == a } } ?: lines.last().id
        persist(lines.map { if (it.id == id) it.copy(expr = it.expr + sym) else it })
        activeId = id
    }

    fun openKeyboard() {
        val id = activeId.takeIf { a -> lines.any { it.id == a } } ?: lines.lastOrNull()?.id ?: return
        activeId = id
        focusTick++
    }

    LaunchedEffect(focusTick) {
        if (focusTick > 0 && activeId.isNotBlank()) {
            delay(120)
            runCatching { focusers[activeId]?.requestFocus() }
            delay(160)
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    val results = lines.map { CalcExpr.eval(it.expr) }
    val total = results.filterNotNull().sum()

    Column(
        Modifier
            .fillMaxSize()
            .padding(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("◀ كل الأدوات") }
            Text(
                "🧾 حاسبة الملاحظات",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(4.dp))

        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(lines, key = { it.id }) { line ->
                val fr = focusers.getOrPut(line.id) { FocusRequester() }
                val res = CalcExpr.eval(line.expr)
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = line.note,
                            textStyle = dirTextStyle(line.note),
                            onValueChange = { v ->
                                persist(lines.map { if (it.id == line.id) it.copy(note = v.take(60)) else it })
                            },
                            label = { Text("ملاحظة", fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.8f)
                                .keepInViewOnFocus()
                        )
                        OutlinedTextField(
                            value = line.expr,
                            onValueChange = { v ->
                                activeId = line.id
                                persist(lines.map { if (it.id == line.id) it.copy(expr = v.take(120)) else it })
                            },
                            label = { Text("العملية", fontSize = 10.sp) },
                            singleLine = true,
                            textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                            ),
                            modifier = Modifier
                                .weight(1.2f)
                                .focusRequester(fr)
                                .onFocusChanged { if (it.isFocused) activeId = line.id }
                                .keepInViewOnFocus()
                        )
                        Text(
                            "= " + CalcExpr.format(res),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier.widthIn(min = 48.dp)
                        )
                        TextButton(
                            onClick = {
                                val left = lines.filter { it.id != line.id }
                                persist(if (left.isEmpty()) listOf(CalcNoteLine(CalcNoteStore.newId())) else left)
                            },
                            contentPadding = PaddingValues(2.dp),
                            modifier = Modifier.height(44.dp)
                        ) { Text("🗑", fontSize = 15.sp) }
                    }
                }
            }
            item {
                Button(
                    onClick = { addLine() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("➕ سطر جديد") }
            }
            item { Spacer(Modifier.height(6.dp)) }
        }

        // خاتمة المجموع
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "المجموع",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    CalcExpr.format(total),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // شريط المفاتيح: + − × ÷ ( ) وزرار الكيبورد
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ops = listOf("+", "−", "×", "÷", "(", ")")
            for (op in ops) {
                OutlinedButton(
                    onClick = { appendOp(op) },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) { Text(op, fontSize = 18.sp) }
            }
            OutlinedButton(
                onClick = { openKeyboard() },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .weight(1.3f)
                    .height(48.dp)
            ) { Text("⌨️", fontSize = 18.sp) }
        }

        Text(
            "اكتب في كل سطر الملاحظة (زي «لحوم») والعملية (زي 150+200) والنتيجة تظهر على طول على جنب السطر، والمجموع تحت بيجمع كل النتايج. كل حاجة بتتحفظ لوحدها.",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
        )
    }
}
