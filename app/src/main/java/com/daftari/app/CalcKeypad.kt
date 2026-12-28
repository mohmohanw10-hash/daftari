package com.daftari.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun cApplyOp(acc: Double, op: String, v: Double): Double = when (op) {
    "−", "-" -> acc - v
    "×", "*" -> acc * v
    "÷", "/" -> if (v == 0.0) acc else acc / v
    else -> acc + v
}

/** مجموع الشريط كله (سطور المجموع الجزئي ما بتتحسبش، والسطر المستقل بيبدأ رصيد جديد). */
internal fun cTapeTotal(lines: List<CalcLine>): Double {
    var acc = 0.0
    var first = true
    for (l in lines) {
        if (l.total) continue
        val v = Calc.tryEvaluate(l.text) ?: 0.0
        acc = if (first || l.start) v else cApplyOp(acc, l.op, v)
        first = false
    }
    return acc
}

/** فاصلة الألوف في العرض زي الصورة. */
internal fun cPretty(s: String): String {
    val neg = s.startsWith("-")
    val body = if (neg) s.substring(1) else s
    val dot = body.indexOf('.')
    val intPart = if (dot >= 0) body.substring(0, dot) else body
    val frac = if (dot >= 0) body.substring(dot) else ""
    if (intPart.length <= 3 || intPart.isEmpty() || !intPart.all { it.isDigit() }) return s
    val sb = StringBuilder()
    for (i in intPart.indices) {
        if (i > 0 && (intPart.length - i) % 3 == 0) sb.append(',')
        sb.append(intPart[i])
    }
    return (if (neg) "-" else "") + sb.toString() + frac
}

internal fun cPrettyOf(v: Double): String = cPretty(Calc.format(v))

internal fun cPrettyText(text: String): String {
    val d = text.toDoubleOrNull() ?: return text
    return cPrettyOf(d)
}

internal fun cFact(n: Double): Double? {
    if (n < 0.0 || n != Math.floor(n) || n > 170.0) return null
    var r = 1.0
    var i = 2.0
    while (i <= n) {
        r *= i
        i += 1.0
    }
    return r
}

// ------------------------------------------------------------------ ألوان

internal val C_PAPER = Color(0xFFEEEDF2)
internal val C_RULE = Color(0xFFDCE2EE)
internal val C_INK = Color(0xFF1E2430)
internal val C_INK_SOFT = Color(0xFF5D6675)
internal val C_ICON = Color(0xFF33405A)
internal val C_BLUE = Color(0xFF2E63A8)
internal val C_KEY_WHITE = Color(0xFFFCFCFE)
internal val C_KEY_BLUE = Color(0xFFC9D8E8)
internal val C_KEY_PALE = Color(0xFFDEE4F0)
internal val C_KEY_CUSTOM = Color(0xFFDBE5F2)
internal val C_AC = Color(0xFFC9642A)
internal val C_DEL = Color(0xFF7A8FAA)
internal val C_EDGE = Color(0xFFB7BFCC)

// ------------------------------------------------------------------ زر التخصيص

internal val C_CUSTOM_ACTIONS = listOf(
    Triple("convert", "تحويل وحدات", "تحويل"),
    Triple("history", "آخر العمليات", "آخر"),
    Triple("copy", "نسخ الناتج", "نسخ"),
    Triple("percent", "علامة النسبة ٪", "٪"),
    Triple("paren", "قوس فتح (", "( )"),
    Triple("power", "علامة الأس ^", "^"),
    Triple("sound", "إعدادات الصوت", "صوت"),
    Triple("mode", "تبديل K1 / K2", "K"),
    Triple("clear", "مسح الشريط", "مسح")
)

internal enum class KeyKind { Normal, Op, Fold, Mem, Pale, Ac, Del, CustomKey }

internal data class CalcKey(
    val label: String,
    val sub: String = "",
    val kind: KeyKind = KeyKind.Normal,
    val labelSize: Int = 19,
    /** عرض الزر بالنسبة لباقي زرار الصف (٥٫١٤: = و ↵ بقوا زرارين منفصلين) */
    val weight: Float = 1f,
    val onLong: (() -> Unit)? = null,
    /** نص تاني في نص الزر الشمال (زرار = / ↵) */
    val onAlt: (() -> Unit)? = null,
    val onClick: () -> Unit
)

internal fun cMemSign(m: Double, minus: Boolean): String {
    if (m == 0.0) return if (minus) "-0" else "+0"
    val a = cPrettyOf(Math.abs(m))
    val positive = if (minus) m < 0.0 else m > 0.0
    return (if (positive) "+" else "-") + a
}

@Composable
internal fun cRuleBlock() {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth(0.68f)
                .padding(start = 34.dp, top = 6.dp, bottom = 1.dp)
                .height(1.dp)
                .background(Color(0xFF30353F))
        )
        Box(
            Modifier
                .fillMaxWidth(0.68f)
                .padding(start = 34.dp, bottom = 2.dp)
                .height(1.dp)
                .background(Color(0xFF30353F))
        )
    }
}

@Composable
internal fun cTapeRow(line: CalcLine, bold: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            line.op,
            fontSize = 15.sp,
            color = C_INK,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.width(26.dp)
        )
        if (line.label.isNotBlank()) {
            Text(
                line.label,
                fontSize = 10.sp,
                color = C_BLUE,
                maxLines = 1,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            cPrettyText(line.text),
            fontSize = if (bold) 23.sp else 21.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = C_INK,
            maxLines = 1,
            textAlign = TextAlign.End
        )
    }
}

@Composable
internal fun cCircleMini(
    text: String,
    glyph: (@Composable () -> Unit)? = null,
    onTap: () -> Unit,
    onLong: (() -> Unit)? = null
) {
    val shape = CircleShape
    val base = Modifier
        .size(34.dp)
        .shadow(1.dp, shape, clip = false)
        .clip(shape)
        .background(Color.White)
        .border(1.dp, Color(0xFFD3D7E0), shape)
    val click = if (onLong != null) {
        base.pointerInput(Unit) {
            detectTapGestures(onTap = { onTap() }, onLongPress = { onLong() })
        }
    } else {
        base.clickable { onTap() }
    }
    Box(click, contentAlignment = Alignment.Center) {
        if (glyph != null) {
            glyph()
        } else {
            Text(
                if (text.length > 4) text.take(4) + "…" else text,
                fontSize = 12.sp,
                color = C_INK,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun cGlyphBtn(
    onClick: () -> Unit,
    onLong: (() -> Unit)? = null,
    glyph: @Composable () -> Unit
) {
    val base = Modifier.size(32.dp).clip(CircleShape)
    val click = if (onLong != null) {
        base.pointerInput(Unit) {
            detectTapGestures(onTap = { onClick() }, onLongPress = { onLong() })
        }
    } else {
        base.clickable { onClick() }
    }
    Box(click, contentAlignment = Alignment.Center) { glyph() }
}

@Composable
internal fun cKeyRow(height: Dp, keys: List<CalcKey>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (k in keys) {
            cKeyBox(k, Modifier.weight(1f).height(height))
        }
    }
}

/** يفتّح لون (لمعة المعدن فوق). */
internal fun cLighten(c: Color, f: Float): Color = Color(
    red = c.red + (1f - c.red) * f,
    green = c.green + (1f - c.green) * f,
    blue = c.blue + (1f - c.blue) * f,
    alpha = c.alpha
)

/** يغمّق لون (حرف المعدن تحت). */
internal fun cDarken(c: Color, f: Float): Color = Color(
    red = c.red * (1f - f),
    green = c.green * (1f - f),
    blue = c.blue * (1f - f),
    alpha = c.alpha
)

/**
 * زر معدني (٥٫٩): وجه بتدرّج رمادي، لمعة على الحد العلوي، حرف غامق تحت،
 * وظل داخلي — ولما تدوس الزر بينزل ويغمق شوية زي مفتاح حقيقي.
 */
@Composable
internal fun cKeyBox(key: CalcKey, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val base = when (key.kind) {
        KeyKind.Ac -> C_AC
        KeyKind.Del -> C_DEL
        KeyKind.Op -> C_KEY_BLUE
        KeyKind.Fold -> C_KEY_BLUE
        KeyKind.Mem -> C_KEY_BLUE
        KeyKind.Pale -> C_KEY_PALE
        KeyKind.CustomKey -> C_KEY_CUSTOM
        else -> C_KEY_WHITE
    }
    val fg = when (key.kind) {
        KeyKind.Ac, KeyKind.Del -> Color.White
        else -> C_INK
    }
    val faceTop = cLighten(base, 0.55f)
    val faceBottom = cDarken(base, 0.24f)
    val pressedRef = remember { mutableStateOf(false) }
    val pressed = pressedRef.value
    val sink by animateFloatAsState(if (pressed) 1f else 0f, label = "calcKeySink")

    val mod = modifier
        .graphicsLayer {
            scaleX = 1f - 0.028f * sink
            scaleY = 1f - 0.028f * sink
            translationY = 2.dp.toPx() * sink
        }
        .shadow((3f - 2.5f * sink).dp, shape, clip = false)
        .clip(shape)
        .drawBehind {
            // وجه المعدن
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to faceTop,
                    0.52f to base,
                    1.0f to faceBottom
                )
            )
            // لمعة الحد العلوي
            drawLine(
                color = Color(0xBBFFFFFF),
                start = Offset(7.dp.toPx(), 1.6.dp.toPx()),
                end = Offset(size.width - 7.dp.toPx(), 1.6.dp.toPx()),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            // حرف غامق تحت
            drawLine(
                color = Color(0x44000000),
                start = Offset(6.dp.toPx(), size.height - 1.8.dp.toPx()),
                end = Offset(size.width - 6.dp.toPx(), size.height - 1.8.dp.toPx()),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            // ظل داخلي من تحت
            drawRect(
                brush = Brush.verticalGradient(
                    0.70f to Color(0x00000000),
                    1.0f to Color(0x2E000000)
                )
            )
            // وهي مضغوطة بتغمق شوية
            if (sink > 0.01f) {
                drawRect(color = Color.Black.copy(alpha = 0.12f * sink))
            }
        }
        .pointerInput(key.label) {
            detectTapGestures(
                onPress = {
                    pressedRef.value = true
                    tryAwaitRelease()
                    pressedRef.value = false
                },
                onTap = { key.onClick() },
                onLongPress = {
                    pressedRef.value = false
                    key.onLong?.invoke()
                }
            )
        }

    Box(mod, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                key.label,
                fontSize = key.labelSize.sp,
                color = fg,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
            if (key.sub.isNotEmpty()) {
                Text(
                    key.sub,
                    fontSize = 10.sp,
                    color = fg.copy(alpha = 0.7f),
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ------------------------------------------------------------------ أيقونات

@Composable
internal fun cKeyboardGlyph(tint: Color) {
    Canvas(Modifier.size(21.dp)) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.04f, h * 0.24f),
            size = Size(w * 0.92f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.1f, h * 0.1f),
            style = Stroke(width = w * 0.08f)
        )
        for (row in 0 until 2) {
            for (c in 0 until 4) {
                drawCircle(
                    color = tint,
                    radius = w * 0.032f,
                    center = Offset(w * (0.22f + c * 0.19f), h * (0.4f + row * 0.15f))
                )
            }
        }
        drawLine(
            color = tint,
            start = Offset(w * 0.3f, h * 0.66f),
            end = Offset(w * 0.7f, h * 0.66f),
            strokeWidth = w * 0.06f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun cSpeakerGlyph(tint: Color) {
    Canvas(Modifier.size(21.dp)) {
        val w = size.width
        val h = size.height
        val p = Path()
        p.moveTo(w * 0.08f, h * 0.36f)
        p.lineTo(w * 0.24f, h * 0.36f)
        p.lineTo(w * 0.44f, h * 0.18f)
        p.lineTo(w * 0.44f, h * 0.82f)
        p.lineTo(w * 0.24f, h * 0.64f)
        p.lineTo(w * 0.08f, h * 0.64f)
        p.close()
        drawPath(p, tint)
        drawArc(
            color = tint,
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(w * 0.42f, h * 0.32f),
            size = Size(w * 0.26f, h * 0.36f),
            style = Stroke(width = w * 0.07f)
        )
        drawArc(
            color = tint,
            startAngle = -60f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(w * 0.38f, h * 0.2f),
            size = Size(w * 0.42f, h * 0.6f),
            style = Stroke(width = w * 0.07f)
        )
    }
}

@Composable
internal fun cUndoGlyph(tint: Color, mirror: Boolean) {
    Canvas(Modifier.size(19.dp).graphicsLayer { scaleX = if (mirror) -1f else 1f }) {
        val w = size.width
        val h = size.height
        drawArc(
            color = tint,
            startAngle = 30f,
            sweepAngle = 210f,
            useCenter = false,
            topLeft = Offset(w * 0.2f, h * 0.3f),
            size = Size(w * 0.62f, h * 0.5f),
            style = Stroke(width = w * 0.1f, cap = StrokeCap.Round)
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.12f, h * 0.42f),
            end = Offset(w * 0.12f, h * 0.64f),
            strokeWidth = w * 0.1f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.12f, h * 0.42f),
            end = Offset(w * 0.34f, h * 0.38f),
            strokeWidth = w * 0.1f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun cCopyGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.12f, h * 0.1f),
            size = Size(w * 0.48f, h * 0.5f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = Stroke(width = w * 0.09f)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.38f, h * 0.38f),
            size = Size(w * 0.5f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = Stroke(width = w * 0.09f)
        )
    }
}

@Composable
internal fun cExpandGlyph(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        drawLine(tint, Offset(w * 0.12f, h * 0.34f), Offset(w * 0.12f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, h * 0.12f), Offset(w * 0.34f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.88f, h * 0.34f), Offset(w * 0.88f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.88f, h * 0.12f), Offset(w * 0.66f, h * 0.12f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, h * 0.66f), Offset(w * 0.12f, h * 0.88f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.34f, h * 0.88f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.88f, h * 0.66f), Offset(w * 0.88f, h * 0.88f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.88f, h * 0.88f), Offset(w * 0.66f, h * 0.88f), sw, StrokeCap.Round)
    }
}
