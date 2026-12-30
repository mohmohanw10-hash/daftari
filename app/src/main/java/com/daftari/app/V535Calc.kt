package com.daftari.app

import androidx.compose.foundation.clickable
import android.content.Context
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** ٥٫٣٥: سطر في ورقة حاسبة الملاحظات. */
data class Cn535Line(
    val id: String,
    val note: String = "",
    val expr: String = ""
)

/** ٥٫٣٥: ورقة (صفحة) في حاسبة الملاحظات — لكل ورقة اسم وسطور خاصة. */
data class Cn535Sheet(
    val id: String,
    val name: String,
    val lines: List<Cn535Line> = emptyList(),
    val created: Long = 0L
)

object Cn535Store {

    private const val FILE = "calcnote535.json"

    private fun file(ctx: Context): File = File(ctx.applicationContext.filesDir, FILE)

    fun newId(prefix: String): String =
        prefix + System.currentTimeMillis().toString(36) +
            (100 + (Math.random() * 900).toInt()).toString(36)

    fun load(ctx: Context): List<Cn535Sheet> {
        val f = file(ctx)
        if (f.exists()) {
            return try {
                val arr = JSONArray(f.readText())
                val out = ArrayList<Cn535Sheet>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val lines = ArrayList<Cn535Line>()
                    val la = o.optJSONArray("lines")
                    if (la != null) {
                        for (k in 0 until la.length()) {
                            val lo = la.optJSONObject(k) ?: continue
                            lines.add(
                                Cn535Line(
                                    id = lo.optString("id", newId("ln_")),
                                    note = lo.optString("note", ""),
                                    expr = lo.optString("expr", "")
                                )
                            )
                        }
                    }
                    out.add(
                        Cn535Sheet(
                            id = o.optString("id", newId("sh_")),
                            name = o.optString("name", "ورقة"),
                            lines = lines,
                            created = o.optLong("created", 0L)
                        )
                    )
                }
                out
            } catch (e: Exception) {
                emptyList()
            }
        }
        // ترقية من النسخة القديمة (ورقة واحدة)
        return try {
            val old = CalcNoteStore.load(ctx)
            if (old.isEmpty()) emptyList()
            else listOf(
                Cn535Sheet(
                    id = newId("sh_"),
                    name = "ورقة 1",
                    lines = old.map { Cn535Line(newId("ln_"), it.note, it.expr) },
                    created = System.currentTimeMillis()
                )
            )
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, sheets: List<Cn535Sheet>) {
        try {
            val arr = JSONArray()
            for (s in sheets) {
                val o = JSONObject()
                o.put("id", s.id)
                o.put("name", s.name)
                o.put("created", s.created)
                val la = JSONArray()
                for (l in s.lines) {
                    val lo = JSONObject()
                    lo.put("id", l.id)
                    lo.put("note", l.note)
                    lo.put("expr", l.expr)
                    la.put(lo)
                }
                o.put("lines", la)
                arr.put(o)
            }
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun sheetTotal(s: Cn535Sheet): Double =
        s.lines.mapNotNull { CalcExpr.eval(it.expr) }.sum()

    fun sheetTotalText(s: Cn535Sheet): String = CalcExpr.format(sheetTotal(s))

    fun grandTotal(sheets: List<Cn535Sheet>): Double = sheets.sumOf { sheetTotal(it) }

    /** ملخص الدمج: سطر لكل ورقة بمجموعها + المجموع الكلي في الآخر. */
    fun mergeSummary(sheets: List<Cn535Sheet>): String {
        val sb = StringBuilder()
        for (s in sheets) {
            sb.append(s.name.ifBlank { "ورقة" }).append(": ")
                .append(sheetTotalText(s)).append('\n')
        }
        sb.append("المجموع الكلي: ").append(CalcExpr.format(grandTotal(sheets)))
        return sb.toString()
    }
}

/** ٥٫٣٥: حاسبة الملاحظات — ورقات متعددة بأسماء، تبديل وتعديل أي ورقة، ودمج الورقات في ملخص. */
@Composable
fun Cn535Pane(onClose: () -> Unit) {

    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var sheets by remember { mutableStateOf<List<Cn535Sheet>>(emptyList()) }
    var activeId by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var focusTick by remember { mutableStateOf(0) }
    var activeLine by remember { mutableStateOf("") }
    var newSheetOpen by remember { mutableStateOf(false) }
    var newSheetName by remember { mutableStateOf("") }
    var renameSheetOpen by remember { mutableStateOf(false) }
    var renameSheetText by remember { mutableStateOf("") }
    var mergeOpen by remember { mutableStateOf(false) }
    var mergePicked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expandLine by remember { mutableStateOf<Cn535Line?>(null) }
    var expandSheet by remember { mutableStateOf("") }
    var expandText by remember { mutableStateOf("") }
    val focusers = remember { mutableMapOf<String, FocusRequester>() }

    fun persist(list: List<Cn535Sheet>) {
        sheets = list
        scope.launch {
            withContext(Dispatchers.IO) { Cn535Store.save(context, list) }
        }
    }

    LaunchedEffect(Unit) {
        var list = withContext(Dispatchers.IO) { Cn535Store.load(context) }
        if (V535Nav.calcNewSheet) {
            V535Nav.calcNewSheet = false
            list = list + Cn535Sheet(
                id = Cn535Store.newId("sh_"),
                name = "ورقة " + (list.size + 1),
                lines = listOf(Cn535Line(Cn535Store.newId("ln_"))),
                created = System.currentTimeMillis()
            )
        }
        if (list.isEmpty()) {
            list = listOf(
                Cn535Sheet(
                    id = Cn535Store.newId("sh_"),
                    name = "ورقة 1",
                    lines = listOf(Cn535Line(Cn535Store.newId("ln_"))),
                    created = System.currentTimeMillis()
                )
            )
        }
        sheets = list
        activeId = list.last().id
        loaded = true
    }

    val active = sheets.firstOrNull { it.id == activeId } ?: sheets.firstOrNull()

    fun updateLines(sheetId: String, change: (List<Cn535Line>) -> List<Cn535Line>) {
        persist(sheets.map { if (it.id == sheetId) it.copy(lines = change(it.lines)) else it })
    }

    fun addLine(sheetId: String) {
        val nl = Cn535Line(Cn535Store.newId("ln_"))
        updateLines(sheetId) { it + nl }
        activeLine = nl.id
        focusTick++
    }

    LaunchedEffect(focusTick) {
        if (focusTick > 0 && activeLine.isNotBlank()) {
            delay(140)
            runCatching { focusers[activeLine]?.requestFocus() }
            delay(140)
            V535.showKeyboard(view)
        }
    }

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
                maxLines = 1
            )
        }

        // شرايط الورقات: تبديل بضغطة + ورقة جديدة + إعادة تسمية/حذف
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (s in sheets) {
                FilterChip(
                    selected = s.id == (active?.id ?: ""),
                    onClick = {
                        activeId = s.id
                        activeLine = ""
                    },
                    label = { Text("📄 " + s.name, fontSize = 12.sp) }
                )
            }
            FilterChip(
                selected = false,
                onClick = {
                    newSheetName = "ورقة " + (sheets.size + 1)
                    newSheetOpen = true
                },
                label = { Text("＋ ورقة جديدة", fontSize = 12.sp) }
            )
        }

        if (active != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = {
                    renameSheetText = active.name
                    renameSheetOpen = true
                }) { Text("✏️ اسم الورقة", fontSize = 12.sp) }
                OutlinedButton(onClick = {
                    mergePicked = sheets.map { it.id }.toSet()
                    mergeOpen = true
                }) { Text("🔗 دمج الورقات", fontSize = 12.sp) }
                if (sheets.size > 1) {
                    OutlinedButton(onClick = {
                        val left = sheets.filter { it.id != active.id }
                        persist(left)
                        activeId = left.lastOrNull()?.id ?: ""
                    }) { Text("🗑 مسح الورقة", fontSize = 12.sp) }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        if (loaded && active != null) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(active.lines, key = { it.id }) { line ->
                    val fr = focusers.getOrPut(line.id) { FocusRequester() }
                    val res = CalcExpr.eval(line.expr)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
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
                                    updateLines(active.id) { list ->
                                        list.map { if (it.id == line.id) it.copy(note = v.take(60)) else it }
                                    }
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
                                    activeLine = line.id
                                    updateLines(active.id) { list ->
                                        list.map { if (it.id == line.id) it.copy(expr = v.take(400)) else it }
                                    }
                                },
                                label = { Text("العملية", fontSize = 10.sp) },
                                singleLine = true,
                                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                                ),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .focusRequester(fr)
                                    .keepInViewOnFocus()
                            )
                            Text(
                                "= " + CalcExpr.format(res),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                                ),
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.widthIn(min = 48.dp)
                            )
                            TextButton(
                                onClick = {
                                    expandLine = line
                                    expandSheet = active.id
                                    expandText = line.expr
                                },
                                contentPadding = PaddingValues(2.dp),
                                modifier = Modifier.height(44.dp)
                            ) { Text("⛶", fontSize = 15.sp) }
                            TextButton(
                                onClick = {
                                    val left = active.lines.filter { it.id != line.id }
                                    updateLines(active.id) {
                                        if (left.isEmpty()) listOf(Cn535Line(Cn535Store.newId("ln_"))) else left
                                    }
                                },
                                contentPadding = PaddingValues(2.dp),
                                modifier = Modifier.height(44.dp)
                            ) { Text("🗑", fontSize = 15.sp) }
                        }
                    }
                }
                item {
                    Button(
                        onClick = { addLine(active.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("➕ سطر جديد") }
                }
                item { Spacer(Modifier.height(6.dp)) }
            }

            // خاتمة المجموع
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "مجموع «" + active.name + "»",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    Text(
                        CalcExpr.format(Cn535Store.sheetTotal(active)),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // شريط المفاتيح + − × ÷ ( ) وزرار الكيبورد
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ops = listOf("+", "−", "×", "÷", "(", ")")
                for (op in ops) {
                    OutlinedButton(
                        onClick = {
                            val id = activeLine.takeIf { lid -> active.lines.any { it.id == lid } }
                                ?: active.lines.lastOrNull()?.id
                            if (id != null) {
                                activeLine = id
                                updateLines(active.id) { list ->
                                    list.map { if (it.id == id) it.copy(expr = (it.expr + op).take(400)) else it }
                                }
                            }
                        },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) { Text(op, fontSize = 18.sp) }
                }
                OutlinedButton(
                    onClick = {
                        val id = activeLine.takeIf { lid -> active.lines.any { it.id == lid } }
                            ?: active.lines.lastOrNull()?.id
                        if (id != null) {
                            activeLine = id
                            focusTick++
                        }
                    },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                ) { Text("⌨️", fontSize = 18.sp) }
            }

            Text(
                "اكتب في «العملية» زي 150+200 أو 2×(50+30) والنتيجة تظهر على طول. حوّل بين الورقات من الشرايط فوق، و«دمج الورقات» تختار منه الورقات اللي تتجمع في الملخص.",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
            )
        }
    }

    if (newSheetOpen) {
        AlertDialog(
            onDismissRequest = { newSheetOpen = false },
            title = { Text("ورقة جديدة") },
            text = {
                OutlinedTextField(
                    value = newSheetName,
                    textStyle = dirTextStyle(newSheetName),
                    onValueChange = { newSheetName = it.take(40) },
                    label = { Text("اسم الورقة") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newSheetName.trim().ifBlank { "ورقة " + (sheets.size + 1) }
                    val ns = Cn535Sheet(
                        id = Cn535Store.newId("sh_"),
                        name = name,
                        lines = listOf(Cn535Line(Cn535Store.newId("ln_"))),
                        created = System.currentTimeMillis()
                    )
                    persist(sheets + ns)
                    activeId = ns.id
                    newSheetOpen = false
                }) { Text("إضافة") }
            },
            dismissButton = { TextButton(onClick = { newSheetOpen = false }) { Text("إلغاء") } }
        )
    }

    if (renameSheetOpen && active != null) {
        AlertDialog(
            onDismissRequest = { renameSheetOpen = false },
            title = { Text("اسم الورقة") },
            text = {
                OutlinedTextField(
                    value = renameSheetText,
                    textStyle = dirTextStyle(renameSheetText),
                    onValueChange = { renameSheetText = it.take(40) },
                    label = { Text("الاسم") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = renameSheetText.trim()
                    if (name.isNotBlank()) {
                        persist(sheets.map { if (it.id == active.id) it.copy(name = name) else it })
                    }
                    renameSheetOpen = false
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { renameSheetOpen = false }) { Text("إلغاء") } }
        )
    }

    if (mergeOpen) {
        val pickedSheets = sheets.filter { mergePicked.contains(it.id) }
        AlertDialog(
            onDismissRequest = { mergeOpen = false },
            title = { Text("🔗 دمج الورقات") },
            text = {
                Column {
                    Text(
                        "دوس على اسم الورقة عشان تدخّلها أو تشيلها من الدمج — المختار بس هو اللي بيتجمع.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    for (s in sheets) {
                        val on = mergePicked.contains(s.id)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    mergePicked = if (on) mergePicked - s.id else mergePicked + s.id
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (on) "☑" else "☐",
                                fontSize = 16.sp,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                s.name.ifBlank { "ورقة" },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                Cn535Store.sheetTotalText(s),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "المجموع الكلي (" + pickedSheets.size + " ورقة)",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            CalcExpr.format(Cn535Store.grandTotal(pickedSheets)),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (pickedSheets.isEmpty()) {
                        ToastCompat.show(context, "اختار ورقة واحدة على الأقل", true)
                    } else {
                        V533.copyAll(context, Cn535Store.mergeSummary(pickedSheets))
                        ToastCompat.show(context, "اتنسخ ملخص الورقات المختارة")
                    }
                }) { Text("📋 نسخ الملخص") }
            },
            dismissButton = { TextButton(onClick = { mergeOpen = false }) { Text("إغلاق") } }
        )
    }

    val ex = expandLine
    if (ex != null) {
        AlertDialog(
            onDismissRequest = { expandLine = null },
            title = { Text("توسعة العملية") },
            text = {
                Column {
                    OutlinedTextField(
                        value = expandText,
                        onValueChange = { expandText = it.take(400) },
                        label = { Text("العملية") },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                            fontSize = 20.sp
                        ),
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "= " + CalcExpr.format(CalcExpr.eval(expandText)),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = ex.id
                    val sid = expandSheet
                    if (sid.isNotBlank()) {
                        updateLines(sid) { list ->
                            list.map { if (it.id == id) it.copy(expr = expandText.trim()) else it }
                        }
                    }
                    expandLine = null
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(onClick = { expandLine = null }) { Text("إلغاء") } }
        )
    }
}
