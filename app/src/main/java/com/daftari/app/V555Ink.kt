package com.daftari.app

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * ٥٫٥٥: قلم الحبر في محرر الصورة — خط ملساء من غير تقطيع/تعرّجات.
 * ٥٫٥٦: أطراف أقل رفعًا (مش زي الشعر: الطرف يفضل ٦٥٪ من السمك على الأقل)،
 * ضغطة خفيفة من غير سحب تعمل نقطة، و«تحسين الخط تلقائيًا» (تنعيم المنحنيات +
 * تسوية الخطوط القريبة من الاستقامة + سماكة منتظمة) — افتراضيًا مفعّل ويتقفل من الإعدادات.
 */

/** تنعيم النقط (Chaikin) مع تثبيت أول وآخر نقطة — يزيل اهتزاز اللمس ويمنع التعرّجات. */
private fun v555Smooth(points: List<Offset>): List<Offset> {
    if (points.size < 3) return points
    val out = ArrayList<Offset>(points.size * 2)
    out.add(points.first())
    for (i in 0 until points.size - 1) {
        val a = points[i]
        val b = points[i + 1]
        out.add(Offset(a.x * 0.75f + b.x * 0.25f, a.y * 0.75f + b.y * 0.25f))
        out.add(Offset(a.x * 0.25f + b.x * 0.75f, a.y * 0.25f + b.y * 0.75f))
    }
    out.add(points.last())
    return out
}

private fun v555Ease(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun v556PathLength(pts: List<Offset>): Float {
    var t = 0f
    for (i in 1 until pts.size) t += hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
    return t
}

/** إعادة توزيع النقط بمسافات متقاربة على طول الخط لتنعيم متجانس. */
private fun v556Resample(pts: List<Offset>, step: Float): List<Offset> {
    if (pts.size < 2 || step <= 0f) return pts
    val out = ArrayList<Offset>()
    out.add(pts.first())
    var carry = 0f
    for (i in 1 until pts.size) {
        val a = pts[i - 1]
        val b = pts[i]
        val seg = hypot(b.x - a.x, b.y - a.y)
        if (seg < 1e-6f) continue
        var pos = step - carry
        while (pos <= seg) {
            val t = pos / seg
            out.add(Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t))
            pos += step
        }
        carry = seg - (pos - step)
    }
    val lastIn = pts.last()
    if (out.last() != lastIn) out.add(lastIn)
    return out
}

/** تنعيم متوسط متحرك (نافذة ٣) مع تثبيت الطرفين — يزيل رجفة اليد ويخلي المنحنيات ناعمة. */
private fun v556SmoothPass(pts: List<Offset>): List<Offset> {
    if (pts.size < 3) return pts
    val out = ArrayList<Offset>(pts.size)
    out.add(pts.first())
    for (i in 1 until pts.size - 1) {
        val a = pts[i - 1]
        val b = pts[i]
        val c = pts[i + 1]
        out.add(Offset((a.x + 2f * b.x + c.x) / 4f, (a.y + 2f * b.y + c.y) / 4f))
    }
    out.add(pts.last())
    return out
}

/**
 * ٥٫٥٧: تحسين الخط — نسخة خفيفة: تنعيم بسيط مرة واحدة بس، ومن غير أي تسوية/فرد
 * للخطوط المستقيمة (اللي كانت بتفرد سنان الحروف زي السين والشين والصاد) — شكل الحرف محفوظ.
 */
private fun v556Beautify(pts: List<Offset>, fullW: Float): List<Offset> {
    if (pts.size < 3) return pts
    val total = v556PathLength(pts)
    if (total < 1e-3f) return pts
    // ٥٫٥٨: عينات أدق (تحفظ سنان الحروف) + تنعيم خفيف جدًا (١٨٪) مرة واحدة — مفيش أي تغيير في شكل الحرف
    var cur = v556Resample(pts, max(total / 120f, fullW * 0.12f))
    cur = v558LightSmooth(cur)
    return cur
}

/** ٥٫٥٨: تنعيم خفيف جدًا — كل نقطة تتحرك ١٨٪ بس ناحية متوسط جيرانها، فالسنان والزوايا تفضل زي ما هي. */
private fun v558LightSmooth(pts: List<Offset>): List<Offset> {
    if (pts.size < 3) return pts
    val out = ArrayList<Offset>(pts.size)
    out.add(pts.first())
    for (i in 1 until pts.size - 1) {
        val a = pts[i - 1]
        val b = pts[i]
        val c = pts[i + 1]
        val mx = (a.x + c.x) / 2f
        val my = (a.y + c.y) / 2f
        out.add(Offset(b.x + (mx - b.x) * 0.18f, b.y + (my - b.y) * 0.18f))
    }
    out.add(pts.last())
    return out
}

/** ٥٫٥٨: أنواع الأقلام الجديدة — رصاص (أرفع وشبه شفاف) وفرشاة (أسمك بأطراف مستدقة وانتفاخ في النص). */
private fun v558KindMult(kind: String): Float = when (kind) {
    "marker" -> 1.9f
    "highlighter" -> 2.8f
    "pencil" -> 0.62f
    "brush" -> 1.35f
    else -> 1f
}

private fun v558KindAlphaC(kind: String): Float = when (kind) {
    "highlighter" -> 0.38f
    "marker" -> 0.92f
    "pencil" -> 0.82f
    "brush" -> 1f
    else -> 1f
}

private fun v558KindAlphaI(kind: String): Int = when (kind) {
    "highlighter" -> 95
    "marker" -> 235
    "pencil" -> 215
    "brush" -> 255
    else -> 255
}

/**
 * ٥٫٥٧: السماكة — مع «تحسين الخط» شبه منتظمة (٨٠٪–١٠٠٪) بأطراف مستدقة بخفة،
 * ومن غيره استدباق خفيف بس: الطرف يفضل ≥ ٦٥٪ من السمك (مش زي الشعر).
 */
private fun v555Widths(pts: List<Offset>, fullW: Float, beautify: Boolean, brush: Boolean = false): FloatArray {
    val n = pts.size
    val w = FloatArray(n)
    if (n == 0) return w
    if (n < 3) {
        for (i in 0 until n) w[i] = fullW
        return w
    }
    val cum = FloatArray(n)
    for (i in 1 until n) {
        cum[i] = cum[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
    }
    val total = cum[n - 1]
    if (total < 0.5f) {
        for (i in 0 until n) w[i] = fullW
        return w
    }
    if (brush) {
        // ٥٫٥٨: فرشاة — أطراف رفيعة وانتفاخ في نص الضربة زي الفرشاة الحقيقية
        val tIn = min(total * 0.16f, fullW * 2.2f).coerceAtLeast(0.01f)
        val tOut = min(total * 0.22f, fullW * 3.0f).coerceAtLeast(0.01f)
        for (i in 0 until n) {
            val sLen = cum[i]
            val a = v555Ease(sLen / tIn)
            val b = v555Ease((total - sLen) / tOut)
            val bulge = 0.62f + 0.38f * kotlin.math.sin(Math.PI * (sLen / total).toDouble()).toFloat()
            w[i] = fullW * (0.22f + 0.78f * min(a, b)) * bulge
        }
        return w
    }
    if (beautify) {
        // ٥٫٥٧: سماكة شبه موحدة وأطراف مستدقة بخفة بس (بدون أطراف دايرة غليظة)
        val bIn = min(total * 0.10f, fullW * 1.6f).coerceAtLeast(0.01f)
        val bOut = min(total * 0.12f, fullW * 2.0f).coerceAtLeast(0.01f)
        for (i in 0 until n) {
            val s = cum[i]
            val a = v555Ease(s / bIn)
            val b = v555Ease((total - s) / bOut)
            w[i] = fullW * (0.80f + 0.20f * min(a, b))
        }
        return w
    }
    val taperIn = min(total * 0.20f, fullW * 3.5f).coerceAtLeast(0.01f)
    val taperOut = min(total * 0.26f, fullW * 4.5f).coerceAtLeast(0.01f)
    for (i in 0 until n) {
        val s = cum[i]
        val a = v555Ease(s / taperIn)
        val b = v555Ease((total - s) / taperOut)
        w[i] = fullW * (0.65f + 0.35f * min(a, b))
    }
    return w
}

private class V556Geo(val dot: Boolean, val center: Offset, val radius: Float)

/**
 * يبني شكل الخط: نقطة كاملة للضغطة الخفيفة/الخط القصير جدًا، أو شريط (ريبن)
 * جانبين شمال/يمين على طول الخط.
 */
private fun v556Build(
    ptsIn: List<Offset>,
    fullW: Float,
    beautify: Boolean,
    left: MutableList<Offset>,
    right: MutableList<Offset>,
    ptsOut: MutableList<Offset>,
    brush: Boolean = false
): V556Geo {
    left.clear()
    right.clear()
    ptsOut.clear()
    if (ptsIn.isEmpty()) return V556Geo(false, Offset.Zero, 0f)
    val rawLen = v556PathLength(ptsIn)
    // ٥٫٥٦: ضغطة خفيفة من غير سحب (أو خط أقصر من قطر القلم) = نقطة دايرة كاملة على طول
    if (ptsIn.size <= 1 || rawLen <= max(fullW * 1.15f, 1f)) {
        val c: Offset = if (ptsIn.size <= 1) ptsIn[0] else {
            var sx = 0f
            var sy = 0f
            for (p in ptsIn) {
                sx += p.x
                sy += p.y
            }
            Offset(sx / ptsIn.size, sy / ptsIn.size)
        }
        return V556Geo(true, c, fullW / 2f)
    }
    val shaped: List<Offset> = if (beautify) v556Beautify(ptsIn, fullW) else v555Smooth(ptsIn)
    val pts = if (shaped.size < 2) ptsIn else shaped
    ptsOut.addAll(pts)
    val ws = v555Widths(pts, fullW, beautify, brush)
    val n = pts.size
    for (i in 0 until n) {
        val prev = pts[max(i - 1, 0)]
        val next = pts[min(i + 1, n - 1)]
        var tx = next.x - prev.x
        var ty = next.y - prev.y
        val len = hypot(tx, ty)
        if (len < 1e-4f) {
            tx = 1f
            ty = 0f
        } else {
            tx /= len
            ty /= len
        }
        val nx = -ty
        val ny = tx
        val hw = ws[i] / 2f
        left.add(Offset(pts[i].x + nx * hw, pts[i].y + ny * hw))
        right.add(Offset(pts[i].x - nx * hw, pts[i].y - ny * hw))
    }
    return V556Geo(false, Offset.Zero, 0f)
}

/** رسم الخطوط على الشاشة (معاينة مباشرة) — نفس شكل الحفظ بالظبط. */
fun DrawScope.drawTaperedInk(
    strokes: List<InkStroke>,
    widthPx: Float,
    map: (Offset) -> Offset,
    beautify: Boolean = true,
    alphaMult: Float = 1f
) {
    val left = ArrayList<Offset>()
    val right = ArrayList<Offset>()
    val pts = ArrayList<Offset>()
    for (s in strokes) {
        if (s.points.isEmpty()) continue
        val mult = v558KindMult(s.kind)
        val alpha = (v558KindAlphaC(s.kind) * alphaMult).coerceIn(0f, 1f)
        val color = Color(s.color).copy(alpha = alpha)
        val fullW = (widthPx * (s.width / 4f) * mult).coerceAtLeast(1f)
        val raw = s.points.map(map)
        val geo = v556Build(raw, fullW, beautify, left, right, pts, s.kind == "brush")
        if (geo.dot) {
            drawCircle(color = color, radius = max(geo.radius, 1f), center = geo.center)
            continue
        }
        if (left.size < 2) continue
        val path = Path()
        path.moveTo(left[0].x, left[0].y)
        for (i in 1 until left.size) path.lineTo(left[i].x, left[i].y)
        for (i in right.size - 1 downTo 0) path.lineTo(right[i].x, right[i].y)
        path.close()
        drawPath(path, color)
    }
}

object V555Ink {

    /** طبع الخطوط على الصورة نفسها (نسخة معدّلة PNG) بنفس شكل المعاينة. */
    fun bake(base: Bitmap, strokes: List<InkStroke>, beautify: Boolean = true): Bitmap {
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val w = base.width
        val h = base.height
        val penWidth = (w / 170f).coerceAtLeast(3f)
        val left = ArrayList<Offset>()
        val right = ArrayList<Offset>()
        val pts = ArrayList<Offset>()
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val mult = v558KindMult(s.kind)
            val alpha = v558KindAlphaI(s.kind)
            val fullW = (penWidth * (s.width / 4f) * mult).coerceAtLeast(1f)
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = s.color
                this.alpha = alpha
                style = AndroidPaint.Style.FILL
            }
            val raw = s.points.map { Offset(it.x * w, it.y * h) }
            val geo = v556Build(raw, fullW, beautify, left, right, pts, s.kind == "brush")
            if (geo.dot) {
                canvas.drawCircle(geo.center.x, geo.center.y, max(geo.radius, 1f), paint)
                continue
            }
            if (left.size < 2) continue
            val path = AndroidPath()
            path.moveTo(left[0].x, left[0].y)
            for (i in 1 until left.size) path.lineTo(left[i].x, left[i].y)
            for (i in right.size - 1 downTo 0) path.lineTo(right[i].x, right[i].y)
            path.close()
            canvas.drawPath(path, paint)
        }
        return out
    }
}
