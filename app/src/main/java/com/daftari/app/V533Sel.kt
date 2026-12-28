package com.daftari.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * ٥٫٣٣: شريط التحديد العربي بدل قايمة أندرويد الإنجليزية (Copy/Paste/Cut/Select all):
 * «نسخ الكل، نسخ، قص، لصق، ترجم، اقرأ بصوت، بحث».
 */
object V533Sel {
    var visible by mutableStateOf(false)
    var rect by mutableStateOf(Rect.Zero)
    var canCopy by mutableStateOf(false)
    var canCut by mutableStateOf(false)
    var canPaste by mutableStateOf(false)
    var canSelectAll by mutableStateOf(false)
    var copyCb: (() -> Unit)? = null
    var cutCb: (() -> Unit)? = null
    var pasteCb: (() -> Unit)? = null
    var selectAllCb: (() -> Unit)? = null

    /** مسجّل من الشاشة الحالية (المحرر): النص المحدد، ونسخ الكل، والبحث. */
    var selectionText: (() -> String)? = null
    var copyAll: (() -> Unit)? = null
    var onSearch: ((String) -> Unit)? = null

    /** ٥٫٣٨: فقاعة التحديد العائمة الجديدة (نسخ/قص/لصق/تحديد الكل/تنسيق) القابلة للسحب. */
    var standardMenu by mutableStateOf(false)
    var onBold: (() -> Unit)? = null
    var onItalic: (() -> Unit)? = null
    var onUnderline: (() -> Unit)? = null
    var onColor: (() -> Unit)? = null
    var onHighlight: (() -> Unit)? = null
    var dragDX by mutableStateOf(0f)
    var dragDY by mutableStateOf(0f)
    var selectAllHost: (() -> Unit)? = null

    fun hide() {
        visible = false
    }

    fun clearHost() {
        selectionText = null
        copyAll = null
        onSearch = null
        onBold = null
        onItalic = null
        onUnderline = null
        onColor = null
        onHighlight = null
        selectAllHost = null
        dragDX = 0f
        dragDY = 0f
        visible = false
    }

    /** النص المحدد: من مزوّد الشاشة لو موجود، وإلا بننسخ المحدود ونقرا الحافظة. */
    fun getSelected(ctx: Context): String {
        val direct = runCatching { selectionText?.invoke() ?: "" }.getOrDefault("").trim()
        if (direct.isNotBlank()) return direct
        runCatching { copyCb?.invoke() }
        return runCatching { V533.readClip(ctx).trim() }.getOrDefault("")
    }
}

/** ٥٫٣٣: شريط الأدوات المخصص — Compose بيتكلم معاه بدل قايمة أندرويد. */
class V533TextToolbar : TextToolbar {
    override var status: TextToolbarStatus = TextToolbarStatus.Hidden

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        show(rect, onCopyRequested, onPasteRequested, onCutRequested, onSelectAllRequested)
    }

    private fun show(
        rect: Rect,
        copy: (() -> Unit)?,
        paste: (() -> Unit)?,
        cut: (() -> Unit)?,
        selectAll: (() -> Unit)?
    ) {
        V533Sel.rect = rect
        V533Sel.copyCb = copy
        V533Sel.cutCb = cut
        V533Sel.pasteCb = paste
        V533Sel.selectAllCb = selectAll
        V533Sel.canCopy = copy != null
        V533Sel.canCut = cut != null
        V533Sel.canPaste = paste != null
        V533Sel.canSelectAll = selectAll != null
        V533Sel.visible = true
        status = TextToolbarStatus.Shown
    }

    override fun hide() {
        V533Sel.visible = false
        status = TextToolbarStatus.Hidden
    }
}

/** ٥٫٣٣: بحث على النص المحدد في المتصفح (لو الشاشة مفيهاش بحث جوه التطبيق). */
fun V533WebSearch(ctx: Context, text: String) {
    try {
        val url = "https://www.google.com/search?q=" + Uri.encode(text.trim())
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        ToastCompat.show(ctx, "مش قادر أفتح البحث", true)
    }
}

/**
 * ٥٫٣٣: طبقة شريط التحديد العربي — تتحط مرة واحدة في جذر التطبيق فوق كل الشاشات،
 * ومعاها نوافذ «ترجم» و«اقرأ بصوت».
 */
@Composable
fun V533SelectionOverlay() {
    val context = LocalContext.current
    val settings = LocalSettings.current
    var trText by remember { mutableStateOf<String?>(null) }
    var readText by remember { mutableStateOf<String?>(null) }
    var barW by remember { mutableStateOf(0) }
    var barH by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val cfg = LocalConfiguration.current
    val screenW = with(density) { cfg.screenWidthDp.dp.toPx() }

    if (V533Sel.visible && V533Sel.standardMenu) {
        val r = V533Sel.rect
        val screenH = with(density) { cfg.screenHeightDp.dp.toPx() }
        val baseY = (r.top - with(density) { 58.dp.toPx() }).coerceAtLeast(0f)
        val maxX = (screenW - barW.toFloat()).coerceAtLeast(0f)
        val maxY = (screenH - barH.toFloat()).coerceAtLeast(0f)
        val xPx = (r.left + V533Sel.dragDX).coerceIn(0f, maxX)
        val yPx = (baseY + V533Sel.dragDY).coerceIn(0f, maxY)
        Box(Modifier.fillMaxSize()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .onSizeChanged { barW = it.width; barH = it.height }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            var last: Offset? = null
                            var dragged = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull() ?: continue
                                if (!ch.pressed) {
                                    last = null
                                    dragged = false
                                    continue
                                }
                                val cur = ch.position
                                val prev = last
                                if (prev == null) {
                                    last = cur
                                    dragged = false
                                    continue
                                }
                                val delta = cur - prev
                                if (dragged || delta.getDistance() > 4f) {
                                    dragged = true
                                    V533Sel.dragDX += delta.x
                                    V533Sel.dragDY += delta.y
                                    last = cur
                                    ch.consume()
                                } else {
                                    last = cur
                                }
                            }
                        }
                    }
            ) {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "⠿",
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    SelBtn("نسخ", enabled = V533Sel.canCopy) {
                        V533Sel.hide()
                        runCatching { V533Sel.copyCb?.invoke() }
                        ToastCompat.show(context, "تم النسخ ✓")
                    }
                    SelBtn("قص", enabled = V533Sel.canCut) {
                        V533Sel.hide()
                        runCatching { V533Sel.cutCb?.invoke() }
                    }
                    SelBtn("لصق", enabled = V533Sel.canPaste) {
                        V533Sel.hide()
                        runCatching { V533Sel.pasteCb?.invoke() }
                    }
                    SelBtn("تحديد الكل", enabled = true) {
                        V533Sel.hide()
                        val host = V533Sel.selectAllHost
                        if (host != null) runCatching { host() }
                        else runCatching { V533Sel.selectAllCb?.invoke() }
                    }
                    SelBtn("B") {
                        V533Sel.hide()
                        runCatching { V533Sel.onBold?.invoke() }
                    }
                    SelBtn("I") {
                        V533Sel.hide()
                        runCatching { V533Sel.onItalic?.invoke() }
                    }
                    SelBtn("U̲") {
                        V533Sel.hide()
                        runCatching { V533Sel.onUnderline?.invoke() }
                    }
                    SelBtn("🎨") {
                        V533Sel.hide()
                        runCatching { V533Sel.onColor?.invoke() }
                    }
                    SelBtn("🖍") {
                        V533Sel.hide()
                        runCatching { V533Sel.onHighlight?.invoke() }
                    }
                }
            }
        }
    } else if (V533Sel.visible) {
        val r = V533Sel.rect
        val yPx = (r.top - with(density) { 58.dp.toPx() }).coerceAtLeast(0f)
        val maxX = (screenW - barW.toFloat()).coerceAtLeast(0f)
        val xPx = r.left.coerceIn(0f, maxX)
        Box(Modifier.fillMaxSize()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .onSizeChanged { barW = it.width }
            ) {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SelBtn("نسخ الكل") {
                        V533Sel.hide()
                        val host = V533Sel.copyAll
                        if (host != null) {
                            host()
                        } else {
                            runCatching { V533Sel.selectAllCb?.invoke() }
                            runCatching { V533Sel.copyCb?.invoke() }
                            ToastCompat.show(context, "تم النسخ ✓")
                        }
                    }
                    SelBtn("نسخ", enabled = V533Sel.canCopy) {
                        V533Sel.hide()
                        runCatching { V533Sel.copyCb?.invoke() }
                        ToastCompat.show(context, "تم النسخ ✓")
                    }
                    SelBtn("قص", enabled = V533Sel.canCut) {
                        V533Sel.hide()
                        runCatching { V533Sel.cutCb?.invoke() }
                    }
                    SelBtn("لصق", enabled = V533Sel.canPaste) {
                        V533Sel.hide()
                        runCatching { V533Sel.pasteCb?.invoke() }
                    }
                    SelBtn("ترجم") {
                        if (!settings.translateEnabled) {
                            V533Sel.hide()
                            ToastCompat.show(context, "الترجمة مقفولة من الإعدادات")
                        } else {
                            val t = V533Sel.getSelected(context)
                            V533Sel.hide()
                            if (t.isNotBlank()) trText = t
                            else ToastCompat.show(context, "علّم على النص اللي عايز تترجمه الأول")
                        }
                    }
                    SelBtn("اقرأ بصوت") {
                        val t = V533Sel.getSelected(context)
                        V533Sel.hide()
                        if (t.isNotBlank()) readText = t
                        else ToastCompat.show(context, "علّم على النص اللي عايز تسمعه الأول")
                    }
                    SelBtn("بحث") {
                        val t = V533Sel.getSelected(context)
                        V533Sel.hide()
                        if (t.isNotBlank()) {
                            val host = V533Sel.onSearch
                            if (host != null) host(t) else V533WebSearch(context, t)
                        } else {
                            ToastCompat.show(context, "علّم على الكلام اللي عايز تبحث عنه الأول")
                        }
                    }
                }
            }
        }
    }

    val tr = trText
    if (tr != null) {
        Tr27Dialog(
            sourceText = tr,
            initialFrom = Tr27.resolveFrom(tr, settings),
            onClose = { trText = null }
        )
    }
    val rd = readText
    if (rd != null) {
        ReadAloudDialog(
            text = rd,
            title = "اقرأ بصوت",
            onClose = { readText = null }
        )
    }
}

@Composable
private fun SelBtn(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val tint = if (enabled) MaterialTheme.colorScheme.inverseOnSurface
    else MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.35f)
    TextButton(onClick = onClick, enabled = enabled) {
        Text(
            label,
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}
