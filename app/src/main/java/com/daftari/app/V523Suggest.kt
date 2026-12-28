package com.daftari.app

import android.content.Context
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * ٥٫٢٣: اقتراحات ذكية للفولدر والوسم — بتتعلّم من آخر ٣ استخدامات.
 * لو آخر ٣ استخدامات (للملاحظات أو للتسجيلات) كانوا نفس الفولدر/الوسم، يظهر شريط اختياري
 * بضغطة واحدة (✓ يطبّق، ✕ يرفض ويرجّع التعلّم من الأول).
 * قواعد ثابتة:
 *  - الشريط بعد الحفظ بس، ومش بيزوّد أي خطوة: لو سيبته هو بيتقفل لوحده.
 *  - ما بيظهرش خالص وقت التسجيل السريع ولا الملاحظة السريعة.
 *  - ما بيغطّيش على فولدر أو وسم اختارهم المستخدم.
 */
object SmartSuggest {

    data class Suggestion(val kind: String, val folder: String, val tag: String) {
        fun label(): String {
            val parts = ArrayList<String>()
            if (folder.isNotBlank()) parts.add("لفولدر $folder")
            if (tag.isNotBlank()) parts.add("وسم $tag")
            if (parts.isEmpty()) return ""
            return "أضيف " + parts.joinToString(" + ") + "؟"
        }
    }

    private const val SEP = "\u0001"

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_suggest_v523", Context.MODE_PRIVATE)

    private fun histKey(kind: String) = "hist_" + kind

    private fun history(ctx: Context, kind: String): List<String> {
        val raw = sp(ctx).getString(histKey(kind), "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.takeLast(3)
    }

    private fun push(ctx: Context, kind: String, entry: String) {
        val next = (history(ctx, kind) + entry).takeLast(3)
        sp(ctx).edit().putString(histKey(kind), next.joinToString("|")).apply()
    }

    /** بتتسجّل لما المستخدم يختار فولدر/وسم لملاحظة (مش الملاحظة السريعة). */
    fun recordNote(ctx: Context, folder: String, tag: String) {
        val f = folder.trim()
        val t = tag.trim()
        if (f.isEmpty() && t.isEmpty()) return
        push(ctx, "note", f + SEP + t)
    }

    /** بتتسجّل لما تسجيل يتحط في فولدر. */
    fun recordRec(ctx: Context, folder: String) {
        val f = folder.trim()
        if (f.isEmpty()) return
        push(ctx, "rec", f)
    }

    fun noteSuggestion(ctx: Context): Suggestion? {
        val h = history(ctx, "note")
        if (h.size < 3 || h.distinct().size != 1) return null
        val parts = h.last().split(SEP)
        val folder = parts.getOrElse(0) { "" }.trim()
        val tag = parts.getOrElse(1) { "" }.trim()
        if (folder.isEmpty() && tag.isEmpty()) return null
        return Suggestion("note", folder, tag)
    }

    fun recSuggestion(ctx: Context): Suggestion? {
        val h = history(ctx, "rec")
        if (h.size < 3 || h.distinct().size != 1) return null
        val folder = h.last().trim()
        if (folder.isEmpty()) return null
        return Suggestion("rec", folder, "")
    }

    /** ✕: يرفض الاقتراح ويمسح التعلّم عشان ما يتكررش على طول. */
    fun dismiss(ctx: Context, kind: String) {
        sp(ctx).edit().remove(histKey(kind)).apply()
    }
}

/** شريط اقتراح اختياري بضغطة واحدة: ✓ يطبّق، ✕ يرفض. */
@Composable
fun SmartSuggestBar(
    suggestion: SmartSuggest.Suggestion,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    val label = suggestion.label()
    if (label.isBlank()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "✨ " + label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAccept) { Text("✓") }
            TextButton(onClick = onDismiss) { Text("✕") }
        }
    }
}
