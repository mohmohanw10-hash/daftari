package com.daftari.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 5.26.1: أداة واحدة في قايمة «✎ تنسيق ▾» في المحرر.
 * الـid ثابت (بيتحفظ بيه الترتيب) والـrun هي اللي بتنفّذ الأداة.
 */
data class EdTool(val id: String, val emoji: String, val label: String, val run: () -> Unit)

/** 5.26.1: ترتيب أدوات المحرر اللي المستخدم يسحبه بنفسه — محفوظ في SharedPreferences. */
object EditorToolsStore {
    private const val PREFS = "daftari_v5261"
    private const val KEY_ORDER = "editor_tool_order"

    private fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun savedOrder(ctx: Context): List<String> =
        (sp(ctx).getString(KEY_ORDER, "") ?: "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun saveOrder(ctx: Context, ids: List<String>) {
        sp(ctx).edit().putString(KEY_ORDER, ids.joinToString(",")).apply()
    }

    fun clearOrder(ctx: Context) {
        sp(ctx).edit().remove(KEY_ORDER).apply()
    }

    /** الترتيب المحفوظ الأول (بالـid)، وأي أداة جديدة أو مش موجودة في الآخر بترتيبها الأصلي. */
    fun apply(tools: List<EdTool>, saved: List<String>): List<EdTool> {
        if (saved.isEmpty()) return tools
        val byId = HashMap<String, EdTool>()
        for (t in tools) byId[t.id] = t
        val seen = HashSet<String>()
        val out = ArrayList<EdTool>()
        for (id in saved) {
            val t = byId[id]
            if (t != null && seen.add(id)) out.add(t)
        }
        for (t in tools) if (seen.add(t.id)) out.add(t)
        return out
    }
}

/**
 * 5.26.1: مقاسات منطقة الكتابة في المحرر — عشان السطر اللي بيتكتب (المؤشر)
 * يفضل فوق شريط «حفظ/كلمات» العائم وفوق الكيبورد بمسافة كافية.
 */
object V5261Scroll {
    /** المسافة المطلوبة تحت السطر الحالي (ارتفاع الشريط العائم + الهامش) بالبكسل. */
    var extraBottomPx: Float = 0f
    /** ارتفاع منطقة الكتابة (الـviewport) بالبكسل. */
    var viewportPx: Float = 0f
    var density: Float = 3f
}

/** 5.26.1: زر «✎ تنسيق ▾» — قايمة منسدلة فيها كل الأدوات بترتيب المستخدم + «ترتيب الأدوات». */
@Composable
fun EditorFormatMenu(
    tools: List<EdTool>,
    onOpenOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier.height(34.dp)
        ) {
            Text("✎ تنسيق ▾", fontSize = 13.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("☰ ترتيب الأدوات…") },
                onClick = {
                    open = false
                    onOpenOrder()
                }
            )
            for (t in tools) {
                DropdownMenuItem(
                    text = { Text(t.emoji + "  " + t.label) },
                    onClick = {
                        open = false
                        t.run()
                    }
                )
            }
        }
    }
}

/** 5.26.1: شريط «حفظ/كلمات» العائم الشفاف فوق الكتابة. */
@Composable
fun FloatingSaveBar(
    words: Int,
    readLabel: String,
    showWords: Boolean,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        tonalElevation = 0.dp
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (showWords) "$words كلمة • $readLabel" else readLabel,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                maxLines = 1
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = onSave,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp)
            ) {
                Text("حفظ", fontSize = 11.sp)
            }
        }
    }
}

/** 5.26.1: نافذة «ترتيب الأدوات» — سحب ☰ أو ▲▼ والترتيب يتحفظ. */
@Composable
fun ToolOrderDialog(
    tools: List<EdTool>,
    initial: List<String>,
    onSave: (List<String>) -> Unit,
    onCancel: () -> Unit
) {
    val meta = remember(tools) { tools.map { t -> t.id to (t.emoji + "  " + t.label) } }
    var ids by remember { mutableStateOf(initial) }

    fun move(id: String, dir: Int) {
        val i = ids.indexOf(id)
        val j = i + dir
        if (i < 0 || j < 0 || j >= ids.size) return
        val m = ids.toMutableList()
        val a = m[i]
        m[i] = m[j]
        m[j] = a
        ids = m
    }

    AlertDialog(
        onDismissRequest = { onCancel() },
        title = { Text("☰ ترتيب الأدوات") },
        text = {
            Column {
                Text(
                    "اسحب ☰ فوق أو تحت، أو استخدم ▲▼. الترتيب بيتحفظ لما تدوس «تمام».",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(6.dp))
                val rows = ids.mapNotNull { id -> meta.firstOrNull { it.first == id } }
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    for (row in rows) {
                        ToolOrderRow(
                            id = row.first,
                            label = row.second,
                            isFirst = row.first == ids.firstOrNull(),
                            isLast = row.first == ids.lastOrNull(),
                            onUp = { move(row.first, -1) },
                            onDown = { move(row.first, 1) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ids) }) { Text("تمام") }
        },
        dismissButton = {
            TextButton(onClick = { onCancel() }) { Text("إلغاء") }
        }
    )
}

@Composable
private fun ToolOrderRow(
    id: String,
    label: String,
    isFirst: Boolean,
    isLast: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    val dens = LocalDensity.current
    val rowPx = with(dens) { 44.dp.toPx() }
    val up by rememberUpdatedState(onUp)
    val down by rememberUpdatedState(onDown)
    var acc by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
            .height(44.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "☰",
            fontSize = 16.sp,
            modifier = Modifier
                .padding(horizontal = 6.dp)
                .pointerInput(id) {
                    detectDragGestures(
                        onDragStart = { acc = 0f },
                        onDragEnd = { acc = 0f },
                        onDragCancel = { acc = 0f }
                    ) { change, dragAmount ->
                        change.consume()
                        acc += dragAmount.y
                        if (acc > rowPx * 0.55f) {
                            down()
                            acc = 0f
                        } else if (acc < -rowPx * 0.55f) {
                            up()
                            acc = 0f
                        }
                    }
                }
        )
        Text(
            label,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = up,
            enabled = !isFirst,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .width(34.dp)
                .height(32.dp)
        ) { Text("▲", fontSize = 12.sp) }
        TextButton(
            onClick = down,
            enabled = !isLast,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier
                .width(34.dp)
                .height(32.dp)
        ) { Text("▼", fontSize = 12.sp) }
    }
}
