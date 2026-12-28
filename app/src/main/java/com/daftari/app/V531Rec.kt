package com.daftari.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** ٥٫٣١: سطر واحد في قايمة أدوات التسجيل العمودية. */
data class RecMenuEntry(
    val label: String,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    val onClick: () -> Unit
)

/**
 * ٥٫٣١: القايمة العمودية لكل تسجيل — بتفتح ملزوقة في حافة الشاشة (اليمين افتراضيًا،
 * قريبة من الإبهام اليمين)، وأي ضغطة برّه أو على زرها بتقفلها.
 */
@Composable
fun RecVerticalMenuOverlay(
    title: String,
    entries: List<RecMenuEntry>,
    openRight: Boolean,
    onClose: () -> Unit
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // في الاتجاه العربي (RTL) «البداية» = يمين الشاشة
    val rightEdge = if (rtl) Alignment.CenterStart else Alignment.CenterEnd
    val leftEdge = if (rtl) Alignment.CenterEnd else Alignment.CenterStart
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClose() }
    ) {
        Card(
            modifier = Modifier
                .align(if (openRight) rightEdge else leftEdge)
                .padding(vertical = 10.dp)
                .width(252.dp)
                .heightIn(max = 560.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                for (e in entries) {
                    TextButton(
                        onClick = { e.onClick() },
                        enabled = e.enabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            e.label,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                            color = if (e.danger) MaterialTheme.colorScheme.error else Color.Unspecified
                        )
                    }
                }
            }
        }
    }
}

/** ٥٫٣١: شريط اقتطاع بمقبضين (بداية ونهاية) — اسحب أي مقبض أو دوس على الشريط يحدد مكان القص. */
@Composable
fun V531RangeBar(
    totalMs: Long,
    startMs: Long,
    endMs: Long,
    onChange: (Long, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val total = totalMs.coerceAtLeast(1L)
    val startRef = rememberUpdatedState(startMs)
    val endRef = rememberUpdatedState(endMs)
    val totalRef = rememberUpdatedState(total)
    val rtlRef = rememberUpdatedState(rtl)
    val changeRef = rememberUpdatedState(onChange)
    var widthPx by remember { mutableStateOf(1f) }
    var active by remember { mutableIntStateOf(0) }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = MaterialTheme.colorScheme.primary
    val handleColor = MaterialTheme.colorScheme.primary

    fun xFor(ms: Long, w: Float, rtlNow: Boolean, tot: Long): Float {
        val f = (ms.toFloat() / tot.toFloat()).coerceIn(0f, 1f)
        return if (rtlNow) w * (1f - f) else w * f
    }

    fun msFor(x: Float, w: Float, rtlNow: Boolean, tot: Long): Long {
        val f = (if (rtlNow) 1f - x / w else x / w).coerceIn(0f, 1f)
        return (f * tot.toFloat()).toLong()
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos ->
                        val w = widthPx.coerceAtLeast(1f)
                        val xs = xFor(startRef.value, w, rtlRef.value, totalRef.value)
                        val xe = xFor(endRef.value, w, rtlRef.value, totalRef.value)
                        active = if (abs(pos.x - xs) <= abs(pos.x - xe)) 0 else 1
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val w = widthPx.coerceAtLeast(1f)
                        val ms = msFor(change.position.x, w, rtlRef.value, totalRef.value)
                        val s = startRef.value
                        val e = endRef.value
                        if (active == 0) {
                            changeRef.value(ms.coerceIn(0L, max(0L, e - 300L)), e)
                        } else {
                            changeRef.value(s, ms.coerceIn(min(s + 300L, totalRef.value), totalRef.value))
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val w = widthPx.coerceAtLeast(1f)
                    val ms = msFor(pos.x, w, rtlRef.value, totalRef.value)
                    val s = startRef.value
                    val e = endRef.value
                    val xs = xFor(s, w, rtlRef.value, totalRef.value)
                    val xe = xFor(e, w, rtlRef.value, totalRef.value)
                    if (abs(pos.x - xs) <= abs(pos.x - xe)) {
                        changeRef.value(ms.coerceIn(0L, max(0L, e - 300L)), e)
                    } else {
                        changeRef.value(s, ms.coerceIn(min(s + 300L, totalRef.value), totalRef.value))
                    }
                }
            }
    ) {
        val cy = size.height / 2f
        val barH = 10.dp.toPx()
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, cy - barH / 2f),
            size = Size(size.width, barH),
            cornerRadius = CornerRadius(barH / 2f, barH / 2f)
        )
        val xs = xFor(startMs, size.width, rtl, total)
        val xe = xFor(endMs, size.width, rtl, total)
        val left = min(xs, xe)
        val right = max(xs, xe)
        drawRoundRect(
            color = activeColor.copy(alpha = 0.55f),
            topLeft = Offset(left, cy - barH / 2f),
            size = Size((right - left).coerceAtLeast(1f), barH),
            cornerRadius = CornerRadius(barH / 2f, barH / 2f)
        )
        val r = 14.dp.toPx()
        drawCircle(color = handleColor, radius = r, center = Offset(xs, cy))
        drawCircle(color = Color.White, radius = r * 0.35f, center = Offset(xs, cy))
        drawCircle(color = handleColor, radius = r, center = Offset(xe, cy))
        drawCircle(color = Color.White, radius = r * 0.35f, center = Offset(xe, cy))
    }
}

/** ٥٫٣١: إعدادات قوة تقليم الصمت: (حد الصمت بالديسيبل، هامش حول الكلام، أقل مدة صمت تتشال). */
internal fun v531SilenceParams(level: String): Triple<Float, Long, Long> = when (level) {
    "light" -> Triple(-42f, 200L, 1200L)
    "strong" -> Triple(-32f, 120L, 400L)
    else -> Triple(-38f, 150L, 700L)
}

/** ٥٫٣١: نص مستوى تقليم الصمت للإعدادات والرسائل. */
internal fun v531SilenceLevelName(level: String): String = when (level) {
    "light" -> "خفيف"
    "strong" -> "قوي"
    else -> "متوسط"
}

/** ٥٫٣١: مشاركة الملف الصوتي مع نص التفريغ (اختياري) على واتساب أو أي تطبيق. */
object V531Share {

    private fun uri(ctx: Context, f: File) =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    fun audio(ctx: Context, file: File, text: String = "", toWhatsApp: Boolean = false) {
        val mime = "audio/mp4"
        if (toWhatsApp) {
            for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                try {
                    ctx.startActivity(
                        Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            putExtra(Intent.EXTRA_STREAM, uri(ctx, file))
                            if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            setPackage(pkg)
                        }
                    )
                    return
                } catch (e: Exception) {
                    // نجرب واتساب بزنس، وبعدين المشاركة العادية
                }
            }
            ToastCompat.show(ctx, "واتساب مش متسطّب — هنشارك بشكل عام")
        }
        try {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri(ctx, file))
                if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(
                Intent.createChooser(share, if (toWhatsApp) "مشاركة على واتساب" else "مشاركة التسجيل")
            )
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أشارك الملف")
        }
    }
}
