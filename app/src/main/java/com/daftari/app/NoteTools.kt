package com.daftari.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** وقت قراءة تقديري: ٢٠٠ كلمة في الدقيقة. */
object ReadingTime {

    private const val WPM = 200

    fun minutes(words: Int): Int = if (words <= 0) 0 else (words + WPM - 1) / WPM

    fun label(words: Int): String {
        val m = minutes(words)
        return when {
            words <= 0 -> "قراءة: —"
            m <= 1 -> "قراءة: دقيقة"
            m == 2 -> "قراءة: دقيقتين"
            m <= 10 -> "قراءة: $m دقايق"
            else -> "قراءة: $m دقيقة"
        }
    }
}

/** مقطع جوه قالب جاهز. */
data class TplBlock(val type: BlockType, val text: String)

/** قالب جاهز لملاحظة جديدة. {date} بيتبدّل بتاريخ النهاردة. */
data class NoteTemplate(
    val id: String,
    val name: String,
    val emoji: String,
    val blocks: List<TplBlock>
) {
    fun doc(): Doc {
        val today = Tools.date(System.currentTimeMillis())
        val made = blocks.map { b ->
            Block(
                type = b.type,
                spans = listOf(Span(b.text.replace("{date}", today), bold = b.type == BlockType.HEADING))
            )
        }
        return Doc(blocks = if (made.isEmpty()) listOf(Block()) else made)
    }
}

object NoteTemplates {

    private fun h(t: String) = TplBlock(BlockType.HEADING, t)
    private fun p(t: String) = TplBlock(BlockType.PARAGRAPH, t)
    private fun b(t: String) = TplBlock(BlockType.BULLET, t)
    private fun c(t: String) = TplBlock(BlockType.CHECK, t)

    val all: List<NoteTemplate> = listOf(
        NoteTemplate(
            id = "meeting",
            name = "محضر اجتماع",
            emoji = "🗒",
            blocks = listOf(
                h("محضر اجتماع"),
                p("التاريخ: {date}"),
                p("المكان: "),
                p("الحضور: "),
                h("جدول الأعمال"),
                b(""),
                b(""),
                h("المناقشات"),
                p(""),
                h("القرارات"),
                c(""),
                c(""),
                h("المهام المطلوبة"),
                c("")
            )
        ),
        NoteTemplate(
            id = "memo",
            name = "مذكرة",
            emoji = "📝",
            blocks = listOf(
                h("مذكرة"),
                p("إلى: "),
                p("من: "),
                p("التاريخ: {date}"),
                h("الموضوع"),
                p(""),
                h("التفاصيل"),
                p(""),
                p("التوقيع: ")
            )
        ),
        NoteTemplate(
            id = "shopping",
            name = "قائمة مشتريات",
            emoji = "🛒",
            blocks = listOf(
                h("قائمة مشتريات"),
                c("لبن"),
                c("خبز"),
                c("بيض"),
                c("")
            )
        ),
        NoteTemplate(
            id = "diary",
            name = "مفكرة يومية",
            emoji = "📔",
            blocks = listOf(
                h("مفكرة {date}"),
                h("أهم حاجة النهاردة"),
                p(""),
                h("اللي عملته"),
                c(""),
                c(""),
                h("مهام بكرة"),
                c("")
            )
        )
    )
}

/** اختيار قالب عند إنشاء ملاحظة جديدة (أو ملاحظة فاضية). */
@Composable
fun TemplatePickerDialog(onDismiss: () -> Unit, onPick: (NoteTemplate?) -> Unit) {

    var picked by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ملاحظة جديدة") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "ابدأ فاضية أو من قالب جاهز — تقدر تعدّل أي حاجة بعده.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = picked == null,
                        onClick = { picked = null },
                        label = { Text("فاضية") }
                    )
                }
                Spacer(Modifier.height(4.dp))
                for (t in NoteTemplates.all) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = picked == t.id,
                            onClick = { picked = t.id },
                            label = { Text(t.emoji + " " + t.name) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(NoteTemplates.all.firstOrNull { it.id == picked })
            }) { Text("ابدأ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
