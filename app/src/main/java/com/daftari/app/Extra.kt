package com.daftari.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.util.Locale

/**
 * إعدادات وبيانات الأدوات الجديدة في النسخة ٥٫٠.
 * في SharedPreferences مستقلة عشان مفيش تعارض مع ملف إعدادات النسخ القديمة.
 */
object ExtraPrefs {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_v50", Context.MODE_PRIVATE)

    fun str(ctx: Context, key: String, def: String = ""): String =
        sp(ctx).getString(key, def) ?: def

    fun putStr(ctx: Context, key: String, v: String) {
        sp(ctx).edit().putString(key, v).apply()
    }

    fun bool(ctx: Context, key: String, def: Boolean = false): Boolean =
        sp(ctx).getBoolean(key, def)

    fun putBool(ctx: Context, key: String, v: Boolean) {
        sp(ctx).edit().putBoolean(key, v).apply()
    }

    fun int(ctx: Context, key: String, def: Int = 0): Int = sp(ctx).getInt(key, def)

    fun putInt(ctx: Context, key: String, v: Int) {
        sp(ctx).edit().putInt(key, v).apply()
    }

    fun long(ctx: Context, key: String, def: Long = 0L): Long = sp(ctx).getLong(key, def)

    fun putLong(ctx: Context, key: String, v: Long) {
        sp(ctx).edit().putLong(key, v).apply()
    }

    fun json(ctx: Context, key: String): JSONObject = try {
        JSONObject(str(ctx, key, "{}"))
    } catch (e: Exception) {
        JSONObject()
    }

    fun putJson(ctx: Context, key: String, o: JSONObject) {
        putStr(ctx, key, o.toString())
    }

    /** عدّاد استخدام الأدوات — للإحصائيات. */
    fun bumpTool(ctx: Context, key: String) {
        val o = json(ctx, "tool_use")
        o.put(key, o.optInt(key, 0) + 1)
        putJson(ctx, "tool_use", o)
    }

    /** الأدوات المثبّتة في المقدمة، بترتيب التثبيت. */
    fun pinnedTools(ctx: Context): List<String> {
        val raw = str(ctx, "tool_pins", "")
        if (raw.isBlank()) return emptyList()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** تثبيت/إلغاء تثبيت أداة وبيرجّع القايمة الجديدة. */
    fun togglePinTool(ctx: Context, key: String): List<String> {
        val cur = pinnedTools(ctx).toMutableList()
        if (cur.contains(key)) cur.remove(key) else cur.add(key)
        putStr(ctx, "tool_pins", cur.joinToString("|"))
        return cur
    }

    fun isToolPinned(ctx: Context, key: String): Boolean = pinnedTools(ctx).contains(key)

    fun toolUse(ctx: Context): List<Pair<String, Int>> {
        val o = json(ctx, "tool_use")
        val out = ArrayList<Pair<String, Int>>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out.add(k to o.optInt(k, 0))
        }
        return out.sortedByDescending { it.second }
    }
}

/** تنسيق أرقام موحّد للأدوات. */
fun num(v: Double, dec: Int = 2): String {
    if (v.isNaN() || v.isInfinite()) return "—"
    val d = dec.coerceIn(0, 6)
    val s = String.format(Locale.US, "%.${d}f", v)
    return if (d > 0) s.trimEnd('0').trimEnd('.') else s
}

fun num(v: Float, dec: Int = 2): String = num(v.toDouble(), dec)

/** عنوان أداة مع سطر شرح. */
@Composable
fun ExtraTitle(title: String, subtitle: String = "") {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotBlank()) {
            Text(subtitle, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** كارت قسم جوه الأداة. */
@Composable
fun ExtraSection(title: String = "", content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            if (title.isNotBlank()) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
            }
            content()
        }
    }
}

@Composable
fun ExtraField(
    label: String,
    value: String,
    numeric: Boolean = true,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v ->
            onChange(if (numeric) v.filter { c -> c.isDigit() || c == '.' || c == '-' }.take(14) else v.take(60))
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text
        ),
        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
    )
}

@Composable
fun ExtraToggle(
    label: String,
    description: String = "",
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (description.isNotBlank()) {
                Text(description, style = MaterialTheme.typography.labelSmall)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** سطر نتيجة كبير. */
@Composable
fun ExtraResult(label: String, value: String, note: String = "") {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.headlineSmall)
        if (note.isNotBlank()) {
            Text(note, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp)
        }
    }
}

@Composable
fun ExtraNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 11.sp,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

/** جسم أداة قابل للتمرير. */
@Composable
fun ExtraScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 18.dp)
    ) {
        content()
    }
}

/** شريط اختيار أفقي بسيط (شرائح نصية). */
@Composable
fun ExtraChips(
    items: List<Pair<String, String>>,
    selected: String,
    onPick: (String) -> Unit
) {
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        items(items.size) { index ->
            val (key, label) = items[index]
            val on = key == selected
            Box(
                Modifier
                    .padding(end = 6.dp)
                    .clickable { onPick(key) }
                    .background(
                        if (on) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    label,
                    fontSize = 12.sp,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
