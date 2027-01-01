package com.daftari.app

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * ٥٫٥٥: قلم الحبر في محرر الصورة — خط ملساء من غير تقطيع/تعرّجات، وأطراف الخط
 * تبدأ رفيعة وتنتهي مستدبقة (tapered) زي قلم الحبر الحقيقي بدل الطرف المدوّر الغليظ.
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

/** عرض كل نقطة على طول الخط: رفيع عند البداية، يكتمل بسرعة، ويستدقّ في النهاية (طرف قلم). */
private fun v555Widths(pts: List<Offset>, fullW: Float): FloatArray {
    val n = pts.size
    val w = FloatArray(n)
    if (n == 0) return w
    val cum = FloatArray(n)
    for (i in 1 until n) {
        cum[i] = cum[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
    }
    val total = cum[n - 1]
    if (total < 0.5f) {
        for (i in 0 until n) w[i] = fullW * 0.5f
        return w
    }
    val taperIn = max(fullW * 1.6f, min(total * 0.22f, fullW * 6f))
    val taperOut = max(fullW * 3.4f, min(total * 0.34f, fullW * 12f))
    for (i in 0 until n) {
        val s = cum[i]
        val a = v555Ease(s / taperIn)
        val b = v555Ease((total - s) / taperOut)
        val f = min(a, b)
        w[i] = fullW * (0.05f + 0.95f * f)
    }
    // الطرفين يبقوا مدبّبين فعلًا (نقطة تقريبًا)
    w[0] = min(w[0], fullW * 0.08f)
    w[n - 1] = min(w[n - 1], fullW * 0.06f)
    return w
}

private fun v555Ribbon(pts: List<Offset>, ws: FloatArray, left: MutableList<Offset>, right: MutableList<Offset>) {
    val n = pts.size
    left.clear()
    right.clear()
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
}

/** رسم الخطوط على الشاشة (معاينة مباشرة) — نفس شكل الحفظ بالظبط. */
fun DrawScope.drawTaperedInk(strokes: List<InkStroke>, widthPx: Float, map: (Offset) -> Offset) {
    val left = ArrayList<Offset>()
    val right = ArrayList<Offset>()
    for (s in strokes) {
        if (s.points.isEmpty()) continue
        val mult = when (s.kind) { "marker" -> 1.9f; "highlighter" -> 2.8f; else -> 1f }
        val alpha = when (s.kind) { "highlighter" -> 0.38f; "marker" -> 0.92f; else -> 1f }
        val color = Color(s.color).copy(alpha = alpha)
        val fullW = (widthPx * (s.width / 4f) * mult).coerceAtLeast(1f)
        val pts = v555Smooth(s.points.map(map))
        if (pts.size == 1) {
            drawCircle(color = color, radius = fullW / 2f, center = pts[0])
            continue
        }
        if (pts.size == 2) {
            drawLine(color, pts[0], pts[1], strokeWidth = fullW * 0.8f, cap = StrokeCap.Round)
            continue
        }
        val ws = v555Widths(pts, fullW)
        v555Ribbon(pts, ws, left, right)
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
    fun bake(base: Bitmap, strokes: List<InkStroke>): Bitmap {
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawBitmap(base, 0f, 0f, null)
        val w = base.width
        val h = base.height
        val penWidth = (w / 170f).coerceAtLeast(3f)
        val left = ArrayList<Offset>()
        val right = ArrayList<Offset>()
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            val mult = when (s.kind) { "marker" -> 1.9f; "highlighter" -> 2.8f; else -> 1f }
            val alpha = when (s.kind) { "highlighter" -> 95; "marker" -> 235; else -> 255 }
            val fullW = (penWidth * (s.width / 4f) * mult).coerceAtLeast(1f)
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = s.color
                this.alpha = alpha
                style = AndroidPaint.Style.FILL
            }
            val pts = v555Smooth(s.points.map { Offset(it.x * w, it.y * h) })
            if (pts.size == 1) {
                canvas.drawCircle(pts[0].x, pts[0].y, fullW / 2f, paint)
                continue
            }
            if (pts.size == 2) {
                paint.style = AndroidPaint.Style.STROKE
                paint.strokeWidth = fullW * 0.8f
                paint.strokeCap = AndroidPaint.Cap.ROUND
                canvas.drawLine(pts[0].x, pts[0].y, pts[1].x, pts[1].y, paint)
                continue
            }
            val ws = v555Widths(pts, fullW)
            v555Ribbon(pts, ws, left, right)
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
