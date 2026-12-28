package com.daftari.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/**
 * البحث جوه ملاحظة واحدة: بيدوّر بنفس تطبيع النص العربي اللي بيستخدمه البحث العام،
 * ويرجّع مواضع التطابق على النص الأصلي عشان يتظلّل بدقة.
 */
object NoteSearch {

    data class Hit(val blockIndex: Int, val start: Int, val end: Int)

    /** نص مطبّع + خريطة لكل حرف مطبّع لموضعه في النص الأصلي. */
    private fun normalised(input: String): Pair<String, IntArray> {
        val sb = StringBuilder(input.length)
        val map = IntArray(input.length)
        var n = 0
        for (i in input.indices) {
            val c = input[i]
            if (c.code in 0x064B..0x065F) continue
            if (c.code == 0x0670 || c.code == 0x0640) continue
            // ٥٫١٩: الهمزة المستقلة «ء» بتتشال زي التشكيل
            if (c == 'ء') continue
            val mapped = when (c) {
                'أ', 'إ', 'آ', 'ٱ', 'ٲ', 'ٳ', 'ٵ' -> 'ا'
                'ة' -> 'ه'
                'ى' -> 'ي'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                'ک' -> 'ك'
                'ی' -> 'ي'
                in '٠'..'٩' -> '0' + (c - '٠')
                in '۰'..'۹' -> '0' + (c - '۰')
                '٫' -> '.'
                '\u00A0' -> ' '
                else -> c
            }
            sb.append(mapped.lowercaseChar())
            if (n < map.size) map[n] = i
            n++
        }
        return sb.toString() to map.copyOf(n)
    }

    private fun blockText(b: Block): String {
        return when (b.type) {
            BlockType.TABLE -> b.rows.joinToString(" | ") { row -> row.joinToString(" ") { it } }
            BlockType.AUDIO, BlockType.IMAGE, BlockType.PDF -> ""
            else -> b.text
        }
    }

    fun hits(blocks: List<Block>, query: String): List<Hit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val nq = normalised(q).first
        if (nq.isEmpty()) return emptyList()
        val out = ArrayList<Hit>()
        blocks.forEachIndexed { index, b ->
            val text = blockText(b)
            if (text.isEmpty()) return@forEachIndexed
            val (n, map) = normalised(text)
            var from = 0
            while (from <= n.length - nq.length) {
                val at = n.indexOf(nq, from)
                if (at < 0) break
                val startChar = if (at < map.size) map[at] else 0
                val endChar = if (at + nq.length - 1 < map.size) map[at + nq.length - 1] + 1 else text.length
                out.add(Hit(index, startChar, endChar.coerceAtLeast(startChar + 1)))
                from = at + nq.length
            }
        }
        return out
    }

    fun rangesIn(hits: List<Hit>, blockIndex: Int): List<IntRange> =
        hits.filter { it.blockIndex == blockIndex }.map { it.start until it.end }

    /** النص المنسّق مع تظليل كل مواضع التطابق. */
    fun highlighted(
        spans: List<Span>,
        baseSize: Float,
        ranges: List<IntRange>,
        color: Int = 0x66FFD54F
    ): AnnotatedString {
        val base = SpanOps.annotated(spans, baseSize)
        if (ranges.isEmpty()) return base
        return buildAnnotatedString {
            append(base)
            for (r in ranges) {
                val a = r.first.coerceIn(0, base.length)
                val z = (r.last + 1).coerceIn(a, base.length)
                if (z > a) addStyle(SpanStyle(background = Color(color)), a, z)
            }
        }
    }
}
