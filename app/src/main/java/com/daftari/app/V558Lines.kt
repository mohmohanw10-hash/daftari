package com.daftari.app

import androidx.compose.ui.geometry.Offset
import kotlin.math.max

/**
 * ٥٫٥٨: «سطور» المرن — الكتابة بتتجمّع في pending، وبعد ما تسكت مدة التأخير (١–٤ ثواني من الإعدادات)
 * أو تدوس «↵» بتتصغّر وتترصّ في السطر المتدفق من اليمين للشمال (نفس منطق ٥٫٥٦).
 *  • شريط الكتابة: بتكتب حر في شريط نصف شفاف تحت الصورة (قواعد بكسل الشاشة) والمعاينة بتوريك مكانها النهائي.
 *  • التثبيت المباشر: بتكتب على مكانها الطبيعي في الصورة (إحداثيات ٠..١) وبعد التأخير تثبت في السطر.
 */
object V558HandLines {

    const val RIGHT = V556HandLines.RIGHT
    const val LEFT = V556HandLines.LEFT
    const val TOP = V556HandLines.TOP
    const val LINE_H = V556HandLines.LINE_H
    const val LINE_ADV = V556HandLines.LINE_ADV
    const val INK_FILL = V556HandLines.INK_FILL
    const val GAP = V556HandLines.GAP

    data class Placed(val stroke: InkStroke?, val lineTop: Float, val cursorX: Float, val wrapped: Boolean)

    /**
     * يحوّل ضربة بوحدات بكسل موحّدة (نفس المقياس في X و Y — سواء من الشاشة أو من الصورة)
     * لحرف صغير مرصوص في السطر الحالي (الناتج إحداثيات ٠..١ من الصورة).
     */
    fun placePx(
        ptsPx: List<Offset>,
        imgW: Int,
        imgH: Int,
        color: Int,
        thick: Int,
        lineTop: Float,
        cursorX: Float,
        kind: String = "pen"
    ): Placed {
        if (ptsPx.isEmpty() || imgW <= 0 || imgH <= 0) return Placed(null, lineTop, cursorX, false)
        val w = imgW.toFloat()
        val h = imgH.toFloat()
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in ptsPx) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val bw = max(maxX - minX, 1f)
        val bh = max(maxY - minY, 1f)
        val penPx = (w / 170f).coerceAtLeast(3f) * thick
        // نقطة/ضغطة صغيرة تتحسب كحرف نقطة على الأقل بحجم سن القلم
        val effW = max(bw, penPx * 2f)
        val effH = max(bh, penPx * 2f)
        val lineH = LINE_H * h
        val targetH = lineH * INK_FILL
        // تتصغر لحجم السطر (ومش تتكبر لو هي أصغر من كده)
        val k = (targetH / effH).coerceIn(0.02f, 1f)
        val sw = effW * k
        val sh = effH * k
        val gap = lineH * GAP
        val rightPx = RIGHT * w
        val leftPx = LEFT * w
        var top = lineTop
        var cx = cursorX
        var wrapped = false
        // سطر جديد تلقائيًا لو الكلمة مش هتستنى في السطر الحالي
        if (cx * w < rightPx - 1f && (cx * w - sw) < leftPx) {
            top += LINE_ADV
            cx = RIGHT
            wrapped = true
        }
        // لو خلصت الصورة من تحت نبدأ من فوق تاني
        if (top + LINE_H > 0.985f) {
            top = TOP
            cx = RIGHT
        }
        val topPx = top * h
        val x0 = (cx * w - sw).coerceAtLeast(0f)
        val y0 = topPx + (lineH - sh) / 2f
        val sx = sw / bw
        val sy = sh / bh
        val out = ptsPx.map { p ->
            val x = x0 + (p.x - minX) * sx
            val y = y0 + (p.y - minY) * sy
            Offset((x / w).coerceIn(0f, 1f), (y / h).coerceIn(0f, 1f))
        }
        // السمك يتصغّر مع الكتابة بس يفضل مقروء (مش أقل من ~٥٥٪ من سن القلم)
        val sWidth = max(4f * thick * k, 2.2f)
        val stroke = InkStroke(out, color, width = sWidth, kind = kind)
        return Placed(stroke, top, (cx * w - sw - gap) / w, wrapped)
    }

    /** نفس placePx لكن النقاط بإحداثيات الصورة (٠..١) — للتثبيت المباشر. */
    fun place(
        ptsNorm: List<Offset>,
        imgW: Int,
        imgH: Int,
        color: Int,
        thick: Int,
        lineTop: Float,
        cursorX: Float,
        kind: String = "pen"
    ): Placed {
        if (ptsNorm.isEmpty() || imgW <= 0 || imgH <= 0) return Placed(null, lineTop, cursorX, false)
        val px = ptsNorm.map { Offset(it.x * imgW, it.y * imgH) }
        return placePx(px, imgW, imgH, color, thick, lineTop, cursorX, kind)
    }

    /** سطر جديد (زر «↵»). */
    fun newLine(lineTop: Float): Pair<Float, Float> {
        var top = lineTop + LINE_ADV
        if (top + LINE_H > 0.985f) top = TOP
        return top to RIGHT
    }
}
