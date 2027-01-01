package com.daftari.app

import androidx.compose.ui.geometry.Offset
import kotlin.math.max

/**
 * ٥٫٥٦: «كتابة باليد في سطور» في محرر الصورة — المستخدم يكتب كبير بإصبعه، وكل ضربة/كلمة
 * تتصغّر تلقائيًا لحجم سطر صغير وتتضاف جنب اللي قبلها في سطر متدفق من اليمين للشمال (عربي RTL)،
 * ومع امتلاء السطر تنزل تلقائيًا لسطر جديد تحت. وفيه زر «سطر جديد» بنفس المكان.
 */
object V556HandLines {
    const val RIGHT = 0.94f      // بداية السطر (يمين)
    const val LEFT = 0.06f       // آخر السطر (شمال)
    const val TOP = 0.055f       // أول سطر من فوق
    const val LINE_H = 0.048f    // ارتفاع السطر كنسبة من ارتفاع الصورة
    const val LINE_ADV = 0.074f  // المسافة بين بداية سطر وبداية اللي بعده
    const val INK_FILL = 0.74f   // ارتفاع الكتابة جوه السطر
    const val GAP = 0.11f        // فراغ بين الكلمات كنسبة من ارتفاع السطر

    data class Result(
        val stroke: InkStroke?,
        val lineTop: Float,
        val cursorX: Float,
        val wrapped: Boolean
    )

    /**
     * يحوّل ضربة (نقاط ٠..١ في إحداثيات الصورة) لحرف صغير مرتّب في السطر الحالي.
     * lineTop/cursorX هما مكان السطر الحالي ونقطة الإدراج (نسبة من الصورة).
     */
    fun place(
        ptsNorm: List<Offset>,
        imgW: Int,
        imgH: Int,
        color: Int,
        thick: Int,
        lineTop: Float,
        cursorX: Float
    ): Result {
        if (ptsNorm.isEmpty() || imgW <= 0 || imgH <= 0) return Result(null, lineTop, cursorX, false)
        val w = imgW.toFloat()
        val h = imgH.toFloat()
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in ptsNorm) {
            val px = p.x * w
            val py = p.y * h
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            if (py < minY) minY = py
            if (py > maxY) maxY = py
        }
        val bw = max(maxX - minX, 1f)
        val bh = max(maxY - minY, 1f)
        val penPx = (w / 170f).coerceAtLeast(3f) * thick
        // نقطة/ضغطة صغيرة تتحسب كحرف نقطة على الأقل بحجم سن القلم
        val effW = max(bw, penPx * 2f)
        val effH = max(bh, penPx * 2f)
        val lineH = LINE_H * h
        val targetH = lineH * INK_FILL
        // ٥٫٥٦: تتصغر دايمًا لحجم السطر (ومش تتكبّر لو هي أصغر من كده)
        val k = (targetH / effH).coerceIn(0.04f, 1f)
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
        val out = ptsNorm.map { p ->
            val x = x0 + (p.x * w - minX) * sx
            val y = y0 + (p.y * h - minY) * sy
            Offset((x / w).coerceIn(0f, 1f), (y / h).coerceIn(0f, 1f))
        }
        // ٥٫٥٦: السمك يتصغّر مع الكتابة بس يفضل مقروء (مش أقل من ~٥٥٪ من سن القلم)
        val sWidth = max(4f * thick * k, 2.2f)
        val stroke = InkStroke(out, color, width = sWidth, kind = "pen")
        return Result(stroke, top, (cx * w - sw - gap) / w, wrapped)
    }

    /** سطر جديد (زر «سطر جديد»). */
    fun newLine(lineTop: Float): Pair<Float, Float> {
        var top = lineTop + LINE_ADV
        if (top + LINE_H > 0.985f) top = TOP
        return top to RIGHT
    }
}
