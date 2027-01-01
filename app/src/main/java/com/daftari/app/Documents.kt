package com.daftari.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** نوع المقطع داخل المستند. */
enum class BlockType { PARAGRAPH, HEADING, BULLET, NUMBERED, AUDIO, IMAGE, TABLE, CHECK, PDF, INK, ANCHOR }

/** اتجاه المقطع. */
enum class BlockAlign { START, CENTER, END }

/**
 * قطعة نص واحدة بنفس التنسيق.
 * sizeSp = 0 يعني «باستخدام حجم خط المحرر الافتراضي».
 * highlight = 0 يعني بدون تظليل، color = 0 يعني لون النص الافتراضي.
 */
data class Span(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val sizeSp: Float = 0f,
    val highlight: Int = 0,
    val color: Int = 0
)

/** مقطع من المستند: فقرة، عنوان، نقطة، شريط صوتي، صورة، جدول، بند قائمة، أو مرفق PDF. */
data class Block(
    val id: String = UUID.randomUUID().toString(),
    val type: BlockType = BlockType.PARAGRAPH,
    val align: BlockAlign = BlockAlign.START,
    val spans: List<Span> = listOf(Span("")),
    val audioName: String = "",
    val audioPath: String = "",
    val imagePath: String = "",
    val imageName: String = "",
    val rows: List<List<String>> = emptyList(),
    /** لبند القائمة (CHECK): اتعلّم خلاص ولا لأ. */
    val checked: Boolean = false,
    val pdfName: String = "",
    val pdfPath: String = "",
    /** رسم بالقلم بأداة الرسم (نقاط مقاسة ٠..١ مع لون كل خط). */
    val inkData: String = "",
    /** صورة جديدة عليها الكتابة/الرسم — الأصل ما بيتغيرش. */
    val annotatedPath: String = "",
    /** الرسم المحفوظ فوق الصورة (قابل للتعديل والتراجع). */
    val annotation: String = "",
    /** علامة موضع جوه تسجيل: اللحظة بالمللي ثانية. */
    val anchorOffsetMs: Long = 0L,
    /** ٥٫٢٣: نص الصورة المستخرج بالقراءة التلقائية (OCR) — بيتعدّل ويتنسخ ويتفتش فى البحث. */
    val ocrText: String = "",
    /** ٥٫٢٤: نص تفريغ المقطع الصوتي (من زر «تفريغ» على المقطع). */
    val transcript: String = "",
    /** ٥٫٥٦: وصف الصورة — نص عادي ملزوق بالصورة نفسها (فوقها برقمها افتراضيًا، أو تحتها). */
    val caption: String = "",
    /** ٥٫٥٦: الوصف تحت الصورة مش فوقها (وضع من غير ترقيم). */
    val captionBelow: Boolean = false
) {
    val text: String get() = SpanOps.text(spans)

    /** مسار الصورة اللي تتفرج عليها: المعدّلة لو موجودة، وإلا الأصل. */
    val shownImage: String
        get() = if (annotatedPath.isNotBlank()) annotatedPath else imagePath

    /** عدد أعمدة الجدول (صفر لو مفيش صفوف). */
    val columns: Int get() = rows.firstOrNull()?.size ?: 0

    companion object {
        fun table(rows: List<List<String>>): Block = Block(type = BlockType.TABLE, spans = listOf(Span("")), rows = rows)

        fun emptyTable(rowsCount: Int, colsCount: Int): Block =
            table(List(rowsCount.coerceIn(1, 12)) { List(colsCount.coerceIn(1, 8)) { "" } })
    }
}

/** مستند كامل. */
data class Doc(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val blocks: List<Block> = listOf(Block()),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** لون شريط الملاحظة في القائمة (0 = افتراضي). */
    val color: Int = 0,
    /** 0 = في القائمة، أي قيمة تانية = وقت الحذف (في السلة). */
    val trashed: Long = 0L,
    /** وقت تذكير مربوط بالملاحظة (0 = مفيش). */
    val reminderAt: Long = 0L,
    /** مثبّتة فوق القائمة. */
    val pinned: Boolean = false,
    /** اسم المجلد (فاضي = بدون مجلد). */
    val folder: String = "",
    /** مقفولة بالبصمة أو بقفل الجهاز. */
    val locked: Boolean = false,
    /** وقت المهمة المربوطة بالملاحظة (٠ = مفيش). */
    val taskAt: Long = 0L,
    /** نوع خاص للمذكرة: فاضي = ملاحظة عادية، journal = مفكرة يوم، shopping = قائمة تسوق. */
    val kind: String = "",
    /** يوم المفكرة بصيغة YYYY-MM-DD (فاضي = مش مفكرة). */
    val journalDate: String = "",
    /** ٥٫٩: ملاحظة جوه الخزنة السرية — ما بتظهرش وهي مقفولة. */
    val vault: Boolean = false,
    /** ٥٫١٨: تاريخ الملاحظة بصيغة YYYY-MM-DD (فاضي = تاريخ آخر تعديل). */
    val noteDate: String = "",
    /** ٥٫١٩: وسوم الملاحظة (زي «شغل» و«فواتير») — بتتفلتر من فوق قايمة الملاحظات. */
    val tags: List<String> = emptyList(),
    /** ٥٫٢٢: وقت الأرشفة (٠ = مش مؤرشف). */
    val archivedAt: Long = 0L,
    /** ٥٫٢٢: «احتفظ» — مخفي عن شاشة حاجات قديمة لحد الوقت ده. */
    val keptUntil: Long = 0L
) {
    val plainText: String
        get() {
            val body = blocks.filter {
                it.type != BlockType.AUDIO && it.type != BlockType.IMAGE &&
                    it.type != BlockType.TABLE && it.type != BlockType.PDF &&
                    it.type != BlockType.INK && it.type != BlockType.ANCHOR
            }
                .joinToString("\n") { b ->
                    if (b.type == BlockType.CHECK) (if (b.checked) "☑ " else "☐ ") + b.text else b.text
                } +
                blocks.filter { it.type == BlockType.TABLE }
                    .joinToString("\n") { b -> b.rows.joinToString(" | ") { it.joinToString(" ") } }
            // ٥٫٥٦: أوصاف الصور جزء من نص الملاحظة (بحث وتصدير ونسخ)
            val caps = blocks.filter { it.type == BlockType.IMAGE && it.caption.isNotBlank() }
                .joinToString("\n") { it.caption }
            return if (caps.isBlank()) body else body + "\n" + caps
        }

    val wordCount: Int
        get() {
            var n = 0
            for (w in plainText.split(' ', '\n', '\t', '\u00A0')) {
                if (w.isNotBlank()) n++
            }
            return n
        }

    val displayTitle: String
        get() {
            val t = title.trim()
            if (t.isNotEmpty()) return t
            for (b in blocks) {
                if (b.type == BlockType.AUDIO || b.type == BlockType.IMAGE || b.type == BlockType.TABLE) continue
                val line = b.text.trim()
                if (line.isNotEmpty()) return line.take(40)
            }
            return "بدون عنوان"
        }

    val snippetLine: String
        get() {
            for (b in blocks) {
                if (b.type == BlockType.AUDIO) continue
                if (b.type == BlockType.IMAGE) {
                    if (b.imageName.isNotBlank()) return "🖼 " + b.imageName
                    continue
                }
                if (b.type == BlockType.TABLE) {
                    val first = b.rows.firstOrNull()?.joinToString(" | ") { it.trim() }.orEmpty().trim()
                    if (first.isNotEmpty()) return "▦ " + first
                    continue
                }
                if (b.type == BlockType.PDF) {
                    if (b.pdfName.isNotBlank()) return "📄 " + b.pdfName
                    continue
                }
                val line = b.text.trim()
                if (line.isNotEmpty()) return line.replace('\n', ' ')
            }
            return ""
        }
}

/** عمليات على قوائم الـ Span. */
object SpanOps {

    fun text(spans: List<Span>): String {
        val sb = StringBuilder()
        for (s in spans) sb.append(s.text)
        return sb.toString()
    }

    /** كل حرف كـ Span منفصل (بنفس تنسيقه). */
    fun charList(spans: List<Span>): List<Span> {
        val out = ArrayList<Span>()
        for (s in spans) {
            for (ch in s.text) out.add(s.copy(text = ch.toString()))
        }
        return out
    }

    private fun sameStyle(a: Span, b: Span): Boolean =
        a.bold == b.bold &&
            a.italic == b.italic &&
            a.underline == b.underline &&
            a.sizeSp == b.sizeSp &&
            a.highlight == b.highlight &&
            a.color == b.color

    /** يدمج الحروف اللي ليها نفس التنسيق في قطع أطول. */
    fun merge(chars: List<Span>): List<Span> {
        if (chars.isEmpty()) return listOf(Span(""))
        val out = ArrayList<Span>()
        for (c in chars) {
            val last = out.lastOrNull()
            if (last != null && sameStyle(last, c)) {
                out[out.size - 1] = last.copy(text = last.text + c.text)
            } else {
                out.add(c)
            }
        }
        return out
    }

    fun slice(spans: List<Span>, start: Int, end: Int): List<Span> {
        val chars = charList(spans)
        val a = start.coerceIn(0, chars.size)
        val b = end.coerceIn(a, chars.size)
        return merge(chars.subList(a, b).toList())
    }

    /** يطبّق تنسيق على نطاق [start, end). */
    fun styleRange(spans: List<Span>, start: Int, end: Int, f: (Span) -> Span): List<Span> {
        val chars = charList(spans).toMutableList()
        if (chars.isEmpty()) return listOf(f(Span("")))
        val a = start.coerceIn(0, chars.size)
        val b = end.coerceIn(a, chars.size)
        for (i in a until b) chars[i] = f(chars[i])
        return merge(chars)
    }

    /**
     * يحافظ على التنسيق لما النص يتغيّر: بيقارن البداية والنهاية المشتركة
     * ويسند التنسيق القديم على النص الجديد.
     */
    fun retype(oldSpans: List<Span>, newText: String): List<Span> {
        val oldText = text(oldSpans)
        val oldChars = charList(oldSpans)
        if (newText == oldText) return oldSpans
        val minLen = kotlin.math.min(oldText.length, newText.length)
        var p = 0
        while (p < minLen && oldText[p] == newText[p]) p++
        val maxSuffix = minLen - p
        var s = 0
        while (s < maxSuffix &&
            oldText[oldText.length - 1 - s] == newText[newText.length - 1 - s]
        ) s++
        val out = ArrayList<Span>(newText.length)
        for (i in 0 until p) out.add(oldChars[i])
        val middle = newText.length - p - s
        for (i in 0 until middle) {
            out.add(Span(newText[p + i].toString()))
        }
        for (i in oldText.length - s until oldText.length) {
            if (i >= 0 && i < oldChars.size) out.add(oldChars[i])
        }
        return merge(out)
    }

    /** يحوّل الـ spans لنص منسّق يتعرض في Compose. */
    fun annotated(spans: List<Span>, baseSizeSp: Float): AnnotatedString = buildAnnotatedString {
        for (s in spans) {
            withStyle(
                SpanStyle(
                    color = if (s.color != 0) Color(s.color) else Color.Unspecified,
                    fontWeight = if (s.bold) FontWeight.Bold else null,
                    fontStyle = if (s.italic) FontStyle.Italic else null,
                    textDecoration = if (s.underline) TextDecoration.Underline else null,
                    fontSize = if (s.sizeSp > 0f) s.sizeSp.sp else TextUnit.Unspecified,
                    background = if (s.highlight != 0) Color(s.highlight) else Color.Unspecified
                )
            ) {
                append(s.text)
            }
        }
    }

    /** يستخرج الـ spans من نص أندرويد المنسّق (اللي جاي من خانة الكتابة). */
    fun fromAnnotated(a: AnnotatedString): List<Span> {
        val n = a.length
        val chars = ArrayList<Span>(n)
        for (i in 0 until n) chars.add(Span(a.text[i].toString()))
        for (range in a.spanStyles) {
            val st = range.item
            val fw = st.fontWeight
            val bold = fw != null && fw.weight >= 500
            val italic = st.fontStyle == FontStyle.Italic
            val underline = st.textDecoration == TextDecoration.Underline
            val size = st.fontSize?.value ?: 0f
            val bg = if (st.background == Color.Unspecified) 0 else st.background.toArgb()
            val fg = if (st.color == Color.Unspecified) 0 else st.color.toArgb()
            val from = range.start.coerceIn(0, n)
            val to = range.end.coerceIn(0, n)
            for (i in from until to) {
                val c = chars[i]
                chars[i] = c.copy(
                    bold = c.bold || bold,
                    italic = c.italic || italic,
                    underline = c.underline || underline,
                    sizeSp = if (size > 0f) size else c.sizeSp,
                    highlight = if (bg != 0) bg else c.highlight,
                    color = if (fg != 0) fg else c.color
                )
            }
        }
        return merge(chars)
    }
}

/** ألوان الملاحظات والتظليل. */
object Palette {

    data class C(val name: String, val argb: Int)

    val notes: List<C> = listOf(
        C("أخضر", 0xFF2E7D5B.toInt()),
        C("أزرق", 0xFF2C6FA8.toInt()),
        C("بنفسجي", 0xFF6A4FA3.toInt()),
        C("أحمر", 0xFFA83B3B.toInt()),
        C("برتقالي", 0xFFB06A22.toInt()),
        C("أصفر", 0xFF9C8412.toInt()),
        C("رمادي", 0xFF5A6B63.toInt()),
        C("بدون لون", 0)
    )

    val highlights: List<C> = listOf(
        C("أصفر", 0x66FFE082.toInt()),
        C("أخضر", 0x6634D399.toInt()),
        C("أزرق", 0x6689C2FF.toInt()),
        C("وردي", 0x66FF9EC4.toInt()),
        C("بدون", 0)
    )

    fun noteName(argb: Int): String = notes.firstOrNull { it.argb == argb }?.name ?: "لون"
}

/** ترتيب قوائم الملاحظات والتسجيلات. */
object SortMode {
    const val NEWEST = "newest"
    const val OLDEST = "oldest"
    const val NAME = "name"
    const val SIZE = "size"
    const val DURATION = "duration"

    val notes: List<Pair<String, String>> = listOf(
        NEWEST to "الأحدث",
        OLDEST to "الأقدم",
        NAME to "الاسم أ→ي"
    )

    val recordings: List<Pair<String, String>> = listOf(
        NEWEST to "الأحدث",
        OLDEST to "الأقدم",
        NAME to "الاسم أ→ي",
        SIZE to "الحجم",
        DURATION to "المدة"
    )

    fun label(mode: String): String =
        (notes + recordings).firstOrNull { it.first == mode }?.second ?: "الأحدث"
}

/** تحويل المستند لـ JSON والعكس. */
object DocJson {

    fun to(d: Doc): JSONObject {
        val o = JSONObject()
        o.put("id", d.id)
        o.put("title", d.title)
        o.put("createdAt", d.createdAt)
        o.put("updatedAt", d.updatedAt)
        o.put("color", d.color)
        o.put("trashed", d.trashed)
        o.put("reminderAt", d.reminderAt)
        o.put("pinned", d.pinned)
        o.put("folder", d.folder)
        o.put("locked", d.locked)
        o.put("taskAt", d.taskAt)
        o.put("kind", d.kind)
        o.put("journalDate", d.journalDate)
        o.put("vault", d.vault)
        o.put("noteDate", d.noteDate)
        val tagsArr = JSONArray()
        for (tg in d.tags) tagsArr.put(tg)
        o.put("tags", tagsArr)
        o.put("archivedAt", d.archivedAt)
        o.put("keptUntil", d.keptUntil)
        val blocks = JSONArray()
        for (b in d.blocks) {
            val bo = JSONObject()
            bo.put("id", b.id)
            bo.put("type", b.type.name)
            bo.put("align", b.align.name)
            bo.put("audioName", b.audioName)
            bo.put("audioPath", b.audioPath)
            bo.put("imagePath", b.imagePath)
            bo.put("imageName", b.imageName)
            bo.put("checked", b.checked)
            bo.put("pdfName", b.pdfName)
            bo.put("pdfPath", b.pdfPath)
            bo.put("inkData", b.inkData)
            bo.put("annotatedPath", b.annotatedPath)
            bo.put("annotation", b.annotation)
            bo.put("anchorOffsetMs", b.anchorOffsetMs)
            bo.put("ocrText", b.ocrText)
            bo.put("transcript", b.transcript)
            bo.put("caption", b.caption)
            bo.put("captionBelow", b.captionBelow)
            if (b.rows.isNotEmpty()) {
                val rowsArr = JSONArray()
                for (row in b.rows) {
                    val r = JSONArray()
                    for (cell in row) r.put(cell)
                    rowsArr.put(r)
                }
                bo.put("rows", rowsArr)
            }
            val spans = JSONArray()
            for (s in b.spans) {
                val so = JSONObject()
                so.put("text", s.text)
                so.put("bold", s.bold)
                so.put("italic", s.italic)
                so.put("underline", s.underline)
                so.put("sizeSp", s.sizeSp.toDouble())
                so.put("highlight", s.highlight)
                so.put("color", s.color)
                spans.put(so)
            }
            bo.put("spans", spans)
            blocks.put(bo)
        }
        o.put("blocks", blocks)
        return o
    }

    fun from(o: JSONObject): Doc {
        val blocks = ArrayList<Block>()
        val arr = o.optJSONArray("blocks") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val bo = arr.optJSONObject(i) ?: continue
            val type = runCatching {
                BlockType.valueOf(bo.optString("type", BlockType.PARAGRAPH.name))
            }.getOrDefault(BlockType.PARAGRAPH)
            val align = runCatching {
                BlockAlign.valueOf(bo.optString("align", BlockAlign.START.name))
            }.getOrDefault(BlockAlign.START)
            val spans = ArrayList<Span>()
            val sa = bo.optJSONArray("spans") ?: JSONArray()
            for (j in 0 until sa.length()) {
                val so = sa.optJSONObject(j) ?: continue
                spans.add(
                    Span(
                        text = so.optString("text", ""),
                        bold = so.optBoolean("bold", false),
                        italic = so.optBoolean("italic", false),
                        underline = so.optBoolean("underline", false),
                        sizeSp = so.optDouble("sizeSp", 0.0).toFloat(),
                        highlight = so.optInt("highlight", 0),
                        color = so.optInt("color", 0)
                    )
                )
            }
            val rows = ArrayList<List<String>>()
            val rowsArr = bo.optJSONArray("rows")
            if (rowsArr != null) {
                for (r in 0 until rowsArr.length()) {
                    val rowArr = rowsArr.optJSONArray(r) ?: continue
                    val row = ArrayList<String>()
                    for (c in 0 until rowArr.length()) row.add(rowArr.optString(c, ""))
                    rows.add(row)
                }
            }
            blocks.add(
                Block(
                    id = bo.optString("id", UUID.randomUUID().toString()),
                    type = type,
                    align = align,
                    spans = if (spans.isEmpty()) listOf(Span("")) else spans,
                    audioName = bo.optString("audioName", ""),
                    audioPath = bo.optString("audioPath", ""),
                    imagePath = bo.optString("imagePath", ""),
                    imageName = bo.optString("imageName", ""),
                    rows = rows,
                    checked = bo.optBoolean("checked", false),
                    pdfName = bo.optString("pdfName", ""),
                    pdfPath = bo.optString("pdfPath", ""),
                    inkData = bo.optString("inkData", ""),
                    annotatedPath = bo.optString("annotatedPath", ""),
                    annotation = bo.optString("annotation", ""),
                    anchorOffsetMs = bo.optLong("anchorOffsetMs", 0L),
                    ocrText = bo.optString("ocrText", ""),
                    transcript = bo.optString("transcript", ""),
                    caption = bo.optString("caption", ""),
                    captionBelow = bo.optBoolean("captionBelow", false)
                )
            )
        }
        return Doc(
            id = o.optString("id", UUID.randomUUID().toString()),
            title = o.optString("title", ""),
            blocks = if (blocks.isEmpty()) listOf(Block()) else blocks,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            color = o.optInt("color", 0),
            trashed = o.optLong("trashed", 0L),
            reminderAt = o.optLong("reminderAt", 0L),
            pinned = o.optBoolean("pinned", false),
            folder = o.optString("folder", ""),
            locked = o.optBoolean("locked", false),
            taskAt = o.optLong("taskAt", 0L),
            kind = o.optString("kind", ""),
            journalDate = o.optString("journalDate", ""),
            vault = o.optBoolean("vault", false),
            noteDate = o.optString("noteDate", ""),
            archivedAt = o.optLong("archivedAt", 0L),
            keptUntil = o.optLong("keptUntil", 0L),
            tags = run {
                val arr = o.optJSONArray("tags")
                val list = ArrayList<String>()
                if (arr != null) {
                    for (k in 0 until arr.length()) {
                        val tg = arr.optString(k, "").trim()
                        if (tg.isNotEmpty() && !list.contains(tg)) list.add(tg)
                    }
                }
                list
            }
        )
    }
}

/** تخزين المستندات على الجهاز (ملف JSON لكل مستند). */
object Documents {

    fun dir(ctx: Context): File = File(ctx.filesDir, "documents").apply { mkdirs() }

    fun fileOf(ctx: Context, id: String): File = File(dir(ctx), "$id.json")

    /** كل الملفات (بما فيها اللي في السلة). */
    fun all(ctx: Context): List<Doc> {
        val files = dir(ctx).listFiles() ?: return emptyList()
        val out = ArrayList<Doc>()
        for (f in files) {
            if (!f.name.endsWith(".json")) continue
            try {
                val text = NoteCrypto.open(f.readText()) ?: continue
                out.add(DocJson.from(JSONObject(text)))
            } catch (e: Exception) {
                // ملف تالف — نتخطاه بدل ما نكسر القائمة
            }
        }
        return out
    }

    /**
     * ٥٫٩: الملاحظات الظاهرة دلوقتي — من غير السلة، ومن غير الخزنة طول ما هي مقفولة.
     * القايمة والبحث والتقويم كلهم بيعدّوا من هنا، فالخزنة بتختفي منهم كلهم مرة واحدة.
     */
    fun visible(ctx: Context): List<Doc> =
        all(ctx).filter { it.trashed == 0L && it.archivedAt == 0L && (Vault.isUnlocked() || !it.vault) }

    fun list(ctx: Context): List<Doc> = sortPinnedFirst(visible(ctx), SortMode.NEWEST)

    fun listArchived(ctx: Context): List<Doc> =
        all(ctx).filter { it.trashed == 0L && it.archivedAt != 0L }.sortedByDescending { it.archivedAt }

    fun setArchived(ctx: Context, id: String, archived: Boolean) {
        val d = load(ctx, id) ?: return
        val r = d.copy(archivedAt = if (archived) System.currentTimeMillis() else 0L)
        try {
            fileOf(ctx, id).writeText(NoteCrypto.seal(DocJson.to(r).toString()))
        } catch (e: Exception) {
        }
    }

    fun setKeptUntil(ctx: Context, id: String, until: Long) {
        val d = load(ctx, id) ?: return
        val r = d.copy(keptUntil = until)
        try {
            fileOf(ctx, id).writeText(NoteCrypto.seal(DocJson.to(r).toString()))
        } catch (e: Exception) {
        }
    }

    fun deleteForeverDoc(ctx: Context, id: String) {
        try {
            fileOf(ctx, id).delete()
        } catch (e: Exception) {
        }
    }

    /** ملاحظات الخزنة بس (للشاشة بتاعتها). */
    fun listVault(ctx: Context): List<Doc> =
        all(ctx).filter { it.trashed == 0L && it.vault }.sortedByDescending { it.updatedAt }

    fun listTrash(ctx: Context): List<Doc> = all(ctx).filter { it.trashed != 0L }
        .sortedByDescending { it.trashed }

    private fun sortPinnedFirst(docs: List<Doc>, mode: String): List<Doc> {
        val base = when (mode) {
            SortMode.OLDEST -> docs.sortedBy { it.createdAt }
            SortMode.NAME -> docs.sortedBy { ArText.norm(it.displayTitle) }
            else -> docs.sortedByDescending { it.updatedAt }
        }
        return base.sortedByDescending { it.pinned }
    }

    fun sorted(docs: List<Doc>, mode: String): List<Doc> = sortPinnedFirst(docs, mode)

    /** مجلدات المستخدم — من الملاحظات نفسها (مفيش جدول مجلدات منفصل). */
    fun folders(docs: List<Doc>): List<String> =
        docs.map { it.folder.trim() }.filter { it.isNotEmpty() }.distinct().sortedBy { ArText.norm(it) }

    fun renameFolder(ctx: Context, from: String, to: String) {
        val f = from.trim()
        if (f.isEmpty()) return
        for (d in all(ctx)) {
            if (d.folder.trim() == f) save(ctx, d.copy(folder = to.trim()))
        }
    }

    /** حذف مجلد = ملاحظاته ترجع لـ«بدون مجلد». */
    fun deleteFolder(ctx: Context, name: String) = renameFolder(ctx, name, "")

    fun load(ctx: Context, id: String): Doc? {
        val f = fileOf(ctx, id)
        if (!f.exists()) return null
        return try {
            val text = NoteCrypto.open(f.readText()) ?: return null
            DocJson.from(JSONObject(text))
        } catch (e: Exception) {
            null
        }
    }

    /** كل النسخ السابقة للملاحظة — الأحدث الأول. */
    fun history(ctx: Context, id: String): List<File> {
        val hdir = File(File(dir(ctx), "history"), id)
        val files = hdir.listFiles() ?: return emptyList()
        return files.filter { it.name.endsWith(".json") }.sortedByDescending { it.name }
    }

    fun readHistoryFile(file: File): Doc? {
        return try {
            val text = NoteCrypto.open(file.readText()) ?: return null
            DocJson.from(JSONObject(text))
        } catch (e: Exception) {
            null
        }
    }

    /** يرجّع نسخة قديمة كنسخة حالية (والنسخة الحالية تتسجّل في السجل قبل الرجوع). */
    fun restoreVersion(ctx: Context, id: String, historyFile: File): Doc? {
        val old = readHistoryFile(historyFile) ?: return null
        return save(ctx, old.copy(id = id, trashed = 0L))
    }

    private fun snapshot(ctx: Context, id: String, currentJson: String) {
        try {
            val hdir = File(File(dir(ctx), "history"), id).apply { mkdirs() }
            val existing = hdir.listFiles()?.filter { it.name.endsWith(".json") }
                ?.sortedByDescending { it.name } ?: emptyList()
            val newest = existing.firstOrNull()
            val now = System.currentTimeMillis()
            if (newest != null) {
                val age = now - ((newest.name.removeSuffix(".json").toLongOrNull()) ?: 0L)
                if (age in 0 until 60_000L) return
                if (newest.readText() == currentJson) return
            }
            File(hdir, "$now.json").writeText(NoteCrypto.seal(currentJson))
            val all = hdir.listFiles()?.filter { it.name.endsWith(".json") }
                ?.sortedByDescending { it.name } ?: emptyList()
            if (all.size > 10) {
                for (old in all.drop(10)) old.delete()
            }
        } catch (e: Exception) {
            // السجل مش حرج — لو فشل الحفظ بيكمّل عادي
        }
    }

    /** يحفظ المستند ويرجّع النسخة المحفوظة (بتاريخ تحديث جديد). */
    fun save(ctx: Context, doc: Doc): Doc {
        val saved = doc.copy(updatedAt = System.currentTimeMillis())
        val target = fileOf(ctx, saved.id)
        val json = DocJson.to(saved).toString()
        try {
            if (target.exists()) {
                val before = target.readText()
                val beforePlain = NoteCrypto.open(before) ?: ""
                if (beforePlain != json) snapshot(ctx, saved.id, before)
            }
            target.writeText(NoteCrypto.seal(json))
        } catch (e: Exception) {
            // مساحة ممتلئة أو مشكلة صلاحيات — نتجاهل بهدوء، الحفظ التالي بيحاول تاني
        }
        return saved
    }

    /** نقل الملاحظة لسلة المهملات (مش حذف نهائي). */
    fun trash(ctx: Context, id: String): Doc? {
        val d = load(ctx, id) ?: return null
        val t = d.copy(trashed = System.currentTimeMillis())
        try {
            fileOf(ctx, t.id).writeText(DocJson.to(t).toString())
        } catch (e: Exception) {
        }
        return t
    }

    fun restore(ctx: Context, id: String) {
        val d = load(ctx, id) ?: return
        val r = d.copy(trashed = 0L)
        try {
            fileOf(ctx, r.id).writeText(DocJson.to(r).toString())
        } catch (e: Exception) {
        }
    }

    /** حذف نهائي من السلة. */
    fun deleteForever(ctx: Context, id: String) {
        fileOf(ctx, id).delete()
    }

    fun emptyTrash(ctx: Context) {
        for (d in listTrash(ctx)) fileOf(ctx, d.id).delete()
    }

    /** حذف تلقائي للي قعد في السلة أكتر من المدة المحددة (٠ = مفيش). */
    fun purgeExpired(ctx: Context, days: Int) {
        if (days <= 0) return
        val limit = System.currentTimeMillis() - days.toLong() * 24L * 3600L * 1000L
        for (d in listTrash(ctx)) {
            if (d.trashed > 0 && d.trashed < limit) fileOf(ctx, d.id).delete()
        }
    }

    fun search(docs: List<Doc>, query: String): List<Doc> {
        val q = query.trim()
        if (q.isEmpty()) return docs
        return docs.filter { d ->
            ArText.matches(d.displayTitle, q) || ArText.matches(d.plainText, q)
        }
    }

    /** مقتطف فيه مكان التطابق (عنوان أو نص). */
    fun matchSnippet(doc: Doc, query: String): String {
        val q = query.trim()
        if (q.isEmpty()) return doc.snippetLine
        if (ArText.matches(doc.title, q)) {
            val rest = doc.snippetLine
            if (rest.isEmpty()) return doc.title
            return ArText.snippet(rest, q)
        }
        val body = doc.plainText
        if (body.isBlank()) return doc.snippetLine
        return ArText.snippet(body, q)
    }

    fun newDoc(): Doc = Doc(blocks = listOf(Block()))
}
