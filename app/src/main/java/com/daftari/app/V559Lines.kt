package com.daftari.app

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ٥٫٥٩: وضع «سطور» المعتمد من المعاينة (daftari-pen-test-14.html) — الكتابة مباشرة على الصورة:
 *  • الكلمة الكبيرة تتصغّر بعد التأخير لحجم سطر (~٥٫٥٪ من ارتفاع الصورة) وتترصّ في سطر متدفق من اليمين للشمال.
 *  • الكلمة الطويلة بتتصغّر للمساحة المتاحة للسطر (أقصى عرض ٩٢٪ = هامش ٤٪ يمين وشمال).
 *  • الكلمة المكتوبة بالطول (أطول من عرضها ١٫٦×) تتلف ٩٠° حوالين مركزها وتنزل مفرودة في السطر (تتقرا صح RTL).
 *  • السمك بعد الانتقال يتناسب مع حجم الكلمة (رفيع وواضح) — والكتابة وقت الرسم بتبان بنص السمك.
 *  • أول سطر قريب من فوق (٢٫٥٪) والمسافة بين السطور ١٫٧٥× ارتفاع الكلمة.
 */
object V559HandLines {

    const val TARGET_H = 0.055f                 // ارتفاع الكلمة في السطر كنسبة من ارتفاع الصورة (٥٫٥٪)
    const val MARGIN = 0.04f                    // هامش يمين/شمال (٤٪) → أقصى عرض للسطر ٩٢٪
    const val MAX_W = 1f - 2f * MARGIN          // ٩٢٪
    const val TOP = 0.025f                      // بداية أول سطر من فوق (٢٫٥٪)
    const val ADV_MULT = 1.75f                  // المسافة بين السطور × ارتفاع الكلمة
    const val GAP_X = 0.03f                     // فراغ بعد الكلمة (٣٪ من عرض الصورة)
    const val ROT_RATIO = 1.6f                  // أطول من عرضها ١٫٦× = كتابة بالطول → تتلف ٩٠°
    const val THICK_MULT = 2.64f                // معامل السمك: ١٫٤ × ٢ (قلم التطبيق في وضع سطور نص سمك المعاينة)
    const val MIN_THICK = 1.5f                  // أقل سمك (في وحدات InkStroke.width) — رفيع بس مش مختفي
    const val LIVE_THIN = 0.5f                  // وقت الكتابة الخط يبان بنص السمك (عشان الكلام ياخد مكان أكبر)
    const val WRAP_LIMIT = 0.9f                 // لما نخلص الصورة من تحت نبدأ من فوق تاني

    /** لقطة حالة السطر قبل تثبيت كلمة — عشان ↶ يرجّع المؤشر لمكان الكلمة الممسوحة والجديدة تحل مكانها. */
    data class Snap(val cursorX: Float, val lineTop: Float, val hasLine: Boolean, val strokeCount: Int)

    data class Placed(
        val strokes: List<InkStroke>,
        val lineTop: Float,
        val cursorX: Float,
        val wrapped: Boolean
    )

    /** «1.5ث» / «2ث» — عرض مدة التأخير بخطوة ٠٫١ ثانية. */
    fun delayLabel(sec: Float): String {
        val t = (sec * 10f).roundToInt().coerceIn(2, 40)
        return if (t % 10 == 0) (t / 10).toString() + "ث" else (t / 10).toString() + "." + (t % 10).toString() + "ث"
    }

    /**
     * يحوّل كلمة (مجموعة الضربات المكتوبة من آخر تثبيت) لخطوط مرصوصة في السطر الحالي.
     * lineTop / cursorX بإحداثيات ٠..١ من الصورة، وhasLine=false يعني لسه أول كلمة (السطر الأول من فوق).
     */
    fun commit(
        word: List<InkStroke>,
        imgW: Int,
        imgH: Int,
        lineTop: Float,
        cursorX: Float,
        hasLine: Boolean
    ): Placed? {
        if (word.isEmpty() || imgW <= 0 || imgH <= 0) return null
        val w = imgW.toFloat()
        val h = imgH.toFloat()
        // ١) كل النقط بإحداثيات بيكسل الصورة + حدود الكلمة
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (st in word) {
            for (p in st.points) {
                val x = p.x * w
                val y = p.y * h
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        if (minX > maxX) return null
        var bw = max(maxX - minX, 0.004f * w)
        var bh = max(maxY - minY, 0.004f * h)
        // ٢) الكتابة بالطول (أطول من عرضها ١٫٦×): تتلف ٩٠° حوالين مركزها — أول حرف (تحت) يبقى يمين فيتقرا صح
        val rotated = bh > bw * ROT_RATIO
        val px: List<List<Offset>> = if (rotated) {
            val cx = (minX + maxX) / 2f
            val cy = (minY + maxY) / 2f
            var rMinX = Float.MAX_VALUE
            var rMaxX = -Float.MAX_VALUE
            var rMinY = Float.MAX_VALUE
            var rMaxY = -Float.MAX_VALUE
            val out = ArrayList<List<Offset>>(word.size)
            for (st in word) {
                val np = ArrayList<Offset>(st.points.size)
                for (p in st.points) {
                    val dx = p.x * w - cx
                    val dy = p.y * h - cy
                    val nx = cx + dy
                    val ny = cy - dx
                    if (nx < rMinX) rMinX = nx
                    if (nx > rMaxX) rMaxX = nx
                    if (ny < rMinY) rMinY = ny
                    if (ny > rMaxY) rMaxY = ny
                    np.add(Offset(nx, ny))
                }
                out.add(np)
            }
            minX = rMinX
            maxX = rMaxX
            minY = rMinY
            maxY = rMaxY
            bw = max(maxX - minX, 0.004f * w)
            bh = max(maxY - minY, 0.004f * h)
            out
        } else {
            word.map { st -> st.points.map { p -> Offset(p.x * w, p.y * h) } }
        }
        // ٣) التصغير: الارتفاع = ٥٫٥٪ من ارتفاع الصورة، والعرض ≤ ٩٢٪ من عرضها (المساحة المتاحة للسطر)
        val targetH = TARGET_H * h
        val marginPx = MARGIN * w
        val maxW = MAX_W * w
        val sc = min(targetH / bh, maxW / bw).coerceAtMost(1f)
        // ٤) مكان السطر: أول كلمة من فوق على اليمين؛ ولو الكلمة مش هتستنى في السطر الحالي ننزل لسطر جديد
        var top = lineTop * h
        if (top < 0f) top = TOP * h
        var curPx: Float
        var wrapped = false
        if (!hasLine) {
            curPx = (1f - MARGIN) * w
        } else {
            curPx = cursorX * w
            if (curPx - bw * sc < marginPx) {
                curPx = (1f - MARGIN) * w
                top += TARGET_H * ADV_MULT * h
                wrapped = true
                if (top > WRAP_LIMIT * h) top = TOP * h
            }
        }
        val ox = curPx - bw * sc
        val oy = top
        // ٥) تحويل النقط للسطر + السمك يتناسب مع حجم الكلمة (رفيع وواضح مش مكلبش)
        val out = ArrayList<InkStroke>(word.size)
        for (i in 0 until word.size) {
            val st = word[i]
            val pts = px[i]
            val np = ArrayList<Offset>(pts.size)
            for (p in pts) {
                val nx = (ox + (p.x - minX) * sc) / w
                val ny = (oy + (p.y - minY) * sc) / h
                np.add(Offset(nx.coerceIn(0f, 1f), ny.coerceIn(0f, 1f)))
            }
            val nw = max(st.width * sc * THICK_MULT, MIN_THICK)
            out.add(InkStroke(np, st.color, width = nw, kind = st.kind))
        }
        val newCursor = (ox - GAP_X * w) / w
        return Placed(out, top / h, newCursor, wrapped)
    }

    /** سطر جديد (زر «↵») بنفس قواعد الالتفاف. */
    fun newLine(lineTop: Float): Pair<Float, Float> {
        var top = lineTop + TARGET_H * ADV_MULT
        if (top > WRAP_LIMIT) top = TOP
        return top to (1f - MARGIN)
    }
}
