package com.daftari.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

// ------------------------------------------------------------------ شريط العمليات

@Composable
internal fun ScTape(state: ScState, modifier: Modifier) {
    val skin = state.skin
    val view = state.view()
    val listState = rememberLazyListState()

    LaunchedEffect(view.size) {
        if (view.isNotEmpty()) runCatching { listState.scrollToItem(view.size - 1) }
    }

    Column(modifier.fillMaxWidth()) {

        // ٥٫١٩: شريط صغير للذاكرة بس — الشريط بيبدأ من فوق على طول
        Row(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ScMini(
                skin = skin,
                text = scShort(state.doc.memory),
                onClick = {
                    state.tap()
                    state.entry = Calc.format(state.doc.memory)
                    state.toast("الذاكرة: " + scTape(state.doc.memory))
                },
                onLong = {
                    state.setMemory(0.0)
                    state.toast("الذاكرة اتصفّرت")
                }
            )
            Spacer(Modifier.weight(1f))
        }

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    itemsIndexed(view) { index, line ->
                        if (line.total) {
                            Column(Modifier.fillMaxWidth()) {
                                ScRule(skin)
                                ScTapeRow(state, line, index, true)
                            }
                        } else {
                            Column(Modifier.fillMaxWidth()) {
                                // ٥٫٣٦: خط ملوّن فوق أول سطر من عملية جديدة — يوضّح نهاية الحساب اللي قبله وبداية عملية جديدة
                                if (index > 0 && line.start) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 1.dp)
                                            .height(2.dp)
                                            .background(skin.accent)
                                    )
                                }
                                ScTapeRow(state, line, index, false)
                            }
                        }
                    }
                }

                if (view.isEmpty()) {
                    Text(
                        "اكتب رقم واضغط العملية، وكل سطر بينزل هنا من فوق. دوس على أي سطر عشان تسميه — «فطار»، «بقالة».",
                        fontSize = 11.sp,
                        color = skin.soft,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 36.dp, top = 4.dp, end = 12.dp)
                    )
                }
        }
    }
}

@Composable
internal fun ScRule(skin: CalcSkin) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth(0.7f)
                .padding(start = 34.dp, top = 5.dp, bottom = 1.dp)
                .height(1.dp)
                .background(skin.ink)
        )
        Box(
            Modifier
                .fillMaxWidth(0.7f)
                .padding(start = 34.dp, bottom = 2.dp)
                .height(1.dp)
                .background(skin.ink)
        )
    }
}

@Composable
internal fun ScTapeRow(state: ScState, line: CalcLine, index: Int, total: Boolean) {
    val skin = state.skin
    val ctx537 = LocalContext.current
    val sc537 = CalcStore.fontSize(ctx537) / 100f
    val txtScale = CalcStore.textSize(ctx537) / 100f
    val pretty = scTapeText(line.text)
    val base = (if (total) 29f else 25f) * sc537
    val fs = scFit(pretty, base)
    val labelSp = (15f * txtScale).coerceIn(14f, 40f)

    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 35.dp * minOf(sc537, 1.25f))
            .drawBehind {
                drawLine(
                    color = skin.rule,
                    start = Offset(0f, size.height - 1f),
                    end = Offset(size.width, size.height - 1f),
                    strokeWidth = 1.2f
                )
            }
            .clickable {
                state.labelFor = index
                state.labelText = if (index < state.doc.lines.size) state.doc.lines[index].label else ""
            }
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            line.op,
            fontSize = (17f * sc537).sp,
            fontWeight = FontWeight.Medium,
            color = skin.ink,
            maxLines = 1,
            modifier = Modifier.width(26.dp).padding(start = 6.dp)
        )
        if (line.label.isNotBlank()) {
            Text(
                line.label,
                fontSize = labelSp.sp,
                color = skin.accent,
                modifier = Modifier.weight(1f, fill = false).padding(end = 4.dp)
            )
        }
        Text(
            pretty,
            fontSize = fs.sp,
            fontWeight = if (total) FontWeight.Bold else FontWeight.Normal,
            color = skin.ink,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .padding(start = if (line.label.isBlank()) 12.dp else 2.dp)
                .pointerInput(pretty) {
                    detectTapGestures(
                        onTap = {},
                        onLongPress = {
                            val v = Calc.tryEvaluate(line.text)
                            if (v != null) state.toast(scPlain(v)) else state.toast(line.text)
                        }
                    )
                }
        )
        if (line.label.isBlank()) Spacer(Modifier.weight(1f))
    }
}

// ------------------------------------------------------------------ النتيجة الحية

@Composable
internal fun ScResult(state: ScState) {
    val skin = state.skin
    val focus = LocalFocusManager.current
    val focusReq = remember { FocusRequester() }
    val ctx537 = LocalContext.current
    val sc537 = CalcStore.fontSize(ctx537) / 100f
    val live = state.liveText()
    val fs = scFit(live, 32f * sc537)

    LaunchedEffect(state.kbMode) {
        if (state.kbMode) runCatching { focusReq.requestFocus() }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp * minOf(sc537, 1.25f))
            .background(if (skin.dark) skin.paper else Color.White.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("=", fontSize = (19f * sc537).sp, fontWeight = FontWeight.Bold, color = skin.accent)
        Spacer(Modifier.width(6.dp))

        if (state.kbMode) {
            BasicTextField(
                value = state.entry,
                onValueChange = { state.entry = Calc.normInput(it) },
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = (26f * sc537).sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.ink,
                    textAlign = TextAlign.Start
                ),
                cursorBrush = SolidColor(skin.ink),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = {
                    state.pressEquals()
                    focus.clearFocus()
                }),
                modifier = Modifier.keepInViewOnFocus()
                    .weight(1f)
                    .height(42.dp)
                    .focusRequester(focusReq)
                    .background(if (skin.dark) skin.keyNum else Color.White, RoundedCornerShape(8.dp))
                    .border(1.dp, skin.edge, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            // 5.19: الناتج الحيّ بيظهر وإنت بتكتب بلوحة المفاتيح (قبل أي عملية أو =)
            Text(
                live,
                fontSize = scFit(live, 26f * sc537).sp,
                fontWeight = FontWeight.Bold,
                color = skin.accent,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 8.dp)
            )
        } else {
            Text(
                live,
                fontSize = fs.sp,
                fontWeight = FontWeight.Bold,
                color = skin.ink,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .weight(1f)
                    .clickable {
                        state.tap()
                        state.toast(scPlain(state.pendingValue()))
                    }
            )
        }

        if (state.entry.isNotBlank() && !state.kbMode) {
            Text(
                state.op + " " + state.entry,
                fontSize = 13.sp,
                color = skin.soft,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
    HorizontalDivider(color = skin.edge, thickness = 1.dp)
}

// ------------------------------------------------------------------ الأزرار

@Composable
internal fun ScKeys(
    state: ScState,
    compact: Boolean,
    modifier: Modifier = Modifier,
    fill: Boolean = false
) {
    val skin = state.skin
    val rowH = if (compact) 34.dp else if (state.mode == "K2") 39.dp else 44.dp
    val toolH = if (compact) 36.dp else 44.dp
    val gap = if (compact) 3.dp else 4.dp

    Column(
        modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Row(
            Modifier.fillMaxWidth().height(toolH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (skin.dark) skin.keyPale else Color(0xFFE2E3EA))
                    .pointerInput(state.mode) {
                        detectTapGestures(
                            onTap = {
                                state.tap()
                                val next = if (state.mode == "K1") "K2" else "K1"
                                state.mode = next
                                CalcStore.setMode(state.context, next)
                            },
                            onLongPress = { state.settingsDlg = true }
                        )
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    state.mode,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.ink
                )
            }

            Text(
                "ABC",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = skin.ink,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        state.tap()
                        state.menu = true
                    }
                    .padding(horizontal = 4.dp, vertical = 3.dp)
            )

            ScGlyph(size = 28.dp, onClick = {
                state.kbMode = !state.kbMode
            }) { cKeyboardGlyph(if (state.kbMode) skin.accent else skin.soft) }

            Spacer(Modifier.weight(1f))

            ScGlyph(size = 28.dp, onClick = { state.undo() }) { cUndoGlyph(skin.ink, false) }
            ScGlyph(size = 28.dp, onClick = { state.redo() }) { cUndoGlyph(skin.ink, true) }
            ScGlyph(size = 28.dp, onClick = {
                Exporter.copy(state.context, Calc.format(state.pendingValue()))
                state.toast("اتنسخ")
            }) { cCopyGlyph(skin.ink) }
        }

        if (state.mode == "K2") {
            ScKeyRow(
                skin = skin,
                height = rowH,
                fill = fill,
                modifier = if (fill) Modifier.weight(1f) else Modifier,
                keys = listOf(
                    CalcKey("sin", kind = KeyKind.Fold, labelSize = 15) { state.unary("sin") },
                    CalcKey("cos", kind = KeyKind.Fold, labelSize = 15) { state.unary("cos") },
                    CalcKey("tan", kind = KeyKind.Fold, labelSize = 15) { state.unary("tan") },
                    CalcKey(if (state.deg) "DEG" else "RAD", kind = KeyKind.Fold, labelSize = 14) {
                        state.tap()
                        state.deg = !state.deg
                    }
                )
            )
            ScKeyRow(
                skin = skin,
                height = rowH,
                fill = fill,
                modifier = if (fill) Modifier.weight(1f) else Modifier,
                keys = listOf(
                    CalcKey("log", kind = KeyKind.Fold, labelSize = 15) { state.unary("log") },
                    CalcKey("ln", kind = KeyKind.Fold, labelSize = 15) { state.unary("ln") },
                    CalcKey("√", kind = KeyKind.Fold, labelSize = 16) { state.unary("sqrt") },
                    CalcKey("x²", kind = KeyKind.Fold, labelSize = 15) { state.unary("sq") }
                )
            )
            ScKeyRow(
                skin = skin,
                height = rowH,
                fill = fill,
                modifier = if (fill) Modifier.weight(1f) else Modifier,
                keys = listOf(
                    CalcKey("1/x", kind = KeyKind.Fold, labelSize = 14) { state.unary("inv") },
                    CalcKey("±", kind = KeyKind.Fold, labelSize = 16) {
                        state.tap()
                        state.entry =
                            if (state.entry.startsWith("-")) state.entry.drop(1) else "-" + state.entry
                    },
                    CalcKey("π", kind = KeyKind.Fold, labelSize = 16) {
                        state.tap()
                        state.entry = Calc.format(Math.PI)
                    },
                    CalcKey("x!", kind = KeyKind.Fold, labelSize = 15) { state.unary("fact") }
                )
            )
        }

        val customLabel = C_CUSTOM_ACTIONS.firstOrNull { it.first == state.custom }?.third
            ?: "خصّص هذا الزر"

        ScKeyRow(
            skin = skin,
            height = rowH,
            fill = fill,
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            keys = listOf(
                CalcKey("AC", kind = KeyKind.Ac, labelSize = 20) { state.pressAc() },
                CalcKey("⌫", kind = KeyKind.Del, labelSize = 19) { state.pressBack() },
                CalcKey("MR", kind = KeyKind.Pale, labelSize = 14) { state.pressMemory("MR") },
                CalcKey(
                    customLabel,
                    kind = KeyKind.CustomKey,
                    labelSize = if (state.custom.isEmpty()) 10 else 11,
                    onLong = { state.settingsDlg = true }
                ) {
                    if (state.custom.isEmpty()) state.settingsDlg = true else ScCustomActions.run(state)
                }
            )
        )

        ScKeyRow(
            skin = skin,
            height = rowH,
            fill = fill,
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            keys = listOf(
                CalcKey(
                    "M+",
                    sub = scShort(state.doc.memory),
                    kind = KeyKind.Mem,
                    labelSize = 15,
                    onLong = { state.toast("الذاكرة: " + scPlain(state.doc.memory)) }
                ) { state.pressMemory("M+") },
                CalcKey(
                    "M−",
                    sub = scShort(-state.doc.memory),
                    kind = KeyKind.Mem,
                    labelSize = 15,
                    onLong = { state.toast("الذاكرة: " + scPlain(-state.doc.memory)) }
                ) { state.pressMemory("M−") },
                CalcKey("MC", kind = KeyKind.Mem, labelSize = 14) { state.pressMemory("MC") },
                CalcKey("÷", kind = KeyKind.Op, labelSize = 21) { state.pressOp("÷") }
            )
        )

        ScKeyRow(
            skin = skin,
            height = rowH,
            fill = fill,
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            keys = listOf(
                CalcKey("7", labelSize = 20) { state.type("7") },
                CalcKey("8", labelSize = 20) { state.type("8") },
                CalcKey("9", labelSize = 20) { state.type("9") },
                CalcKey("×", kind = KeyKind.Op, labelSize = 21) { state.pressOp("×") }
            )
        )

        ScKeyRow(
            skin = skin,
            height = rowH,
            fill = fill,
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            keys = listOf(
                CalcKey("4", labelSize = 20) { state.type("4") },
                CalcKey("5", labelSize = 20) { state.type("5") },
                CalcKey("6", labelSize = 20) { state.type("6") },
                CalcKey("+", kind = KeyKind.Op, labelSize = 21) { state.pressOp("+") }
            )
        )

        ScKeyRow(
            skin = skin,
            height = rowH,
            fill = fill,
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            keys = listOf(
                CalcKey("1", labelSize = 20) { state.type("1") },
                CalcKey("2", labelSize = 20) { state.type("2") },
                CalcKey("3", labelSize = 20) { state.type("3") },
                CalcKey("−", kind = KeyKind.Op, labelSize = 21) { state.pressOp("−") }
            )
        )

        ScKeyRow(
            skin = skin,
            height = rowH,
            fill = fill,
            modifier = if (fill) Modifier.weight(1f) else Modifier,
            keys = listOf(
                CalcKey(".", labelSize = 21) { state.type(".") },
                CalcKey("0", labelSize = 20) { state.type("0") },
                CalcKey("%", kind = KeyKind.Op, labelSize = 18, weight = 0.9f) { state.type("%") },
                CalcKey(
                    "↵",
                    kind = KeyKind.Op,
                    labelSize = 18,
                    weight = 0.9f
                ) { state.newLine() },
                CalcKey(
                    "=",
                    kind = KeyKind.Op,
                    labelSize = 20,
                    weight = 1.3f,
                    onLong = { state.newLine() }
                ) { state.pressEquals() }
            )
        )
    }
}

/** اللي بيعمله زر التخصيص. */
internal object ScCustomActions {
    fun run(state: ScState) {
        when (state.custom) {
            "copy" -> {
                state.tap()
                Exporter.copy(state.context, Calc.format(state.total()))
                state.toast("اتنسخ الناتج")
            }
            "convert", "history" -> state.menu = true
            "sound" -> state.settingsDlg = true
            "mode" -> {
                state.tap()
                val next = if (state.mode == "K1") "K2" else "K1"
                state.mode = next
                CalcStore.setMode(state.context, next)
            }
            "clear" -> state.pressAc()
            "percent" -> state.entry = state.entry + "%"
            "paren" -> state.entry = state.entry + "("
            "power" -> state.entry = state.entry + "^"
            else -> state.settingsDlg = true
        }
    }
}

@Composable
internal fun ScKeyRow(
    skin: CalcSkin,
    height: Dp,
    keys: List<CalcKey>,
    fill: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (k in keys) {
            val box = if (fill) {
                Modifier.weight(k.weight).fillMaxHeight()
            } else {
                Modifier.weight(k.weight).height(height)
            }
            ScKeyBox(skin, k, box)
        }
    }
}

/** زر الحاسبة: لون وشكل وخط حسب المظهر (ورق/معدن/ريترو/فلات/ليلي). */
@Composable
internal fun ScKeyBox(skin: CalcSkin, key: CalcKey, modifier: Modifier) {
    val shape = RoundedCornerShape(skin.radius.dp)
    val base = when (key.kind) {
        KeyKind.Ac -> skin.keyAc
        KeyKind.Del -> skin.keyDel
        KeyKind.Op, KeyKind.Fold, KeyKind.Mem -> skin.keyOp
        KeyKind.Pale, KeyKind.CustomKey -> skin.keyPale
        else -> skin.keyNum
    }
    val fg = when (key.kind) {
        KeyKind.Ac, KeyKind.Del -> Color.White
        else -> skin.ink
    }
    var pressed by remember { mutableStateOf(false) }
    val sink by animateFloatAsState(if (pressed) 1f else 0f, label = "calcKey")

    val face = if (skin.mono) key.let { cLighten(base, 0.18f) } else base
    val shadowDp = when {
        skin.flat -> 0f
        skin.bevel -> 2.6f
        skin.metal -> 3f
        else -> 1.2f
    }

    Box(
        modifier
            .graphicsLayerCompat(if (skin.flat) 0f else sink)
            .shadow(shadowDp.dp, shape, clip = false)
            .clip(shape)
            .drawBehind {
                if (skin.flat) {
                    drawRect(color = face)
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to cLighten(face, if (skin.dark) 0.10f else 0.35f),
                            0.5f to face,
                            1.0f to cDarken(face, if (skin.dark) 0.25f else 0.18f)
                        )
                    )
                }
                if (skin.metal) {
                    drawLine(
                        color = Color(0xAAFFFFFF),
                        start = Offset(6.dp.toPx(), 1.6.dp.toPx()),
                        end = Offset(size.width - 6.dp.toPx(), 1.6.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0x44000000),
                        start = Offset(6.dp.toPx(), size.height - 1.8.dp.toPx()),
                        end = Offset(size.width - 6.dp.toPx(), size.height - 1.8.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                // 5.19: حافة بارزة (bevel) — حد فاتح فوق وحد غامق تحت
                if (skin.bevel) {
                    drawLine(
                        color = Color(0xCCFFFFFF),
                        start = Offset(5.dp.toPx(), 2.2.dp.toPx()),
                        end = Offset(size.width - 5.dp.toPx(), 2.2.dp.toPx()),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0x88000000),
                        start = Offset(5.dp.toPx(), size.height - 2.4.dp.toPx()),
                        end = Offset(size.width - 5.dp.toPx(), size.height - 2.4.dp.toPx()),
                        strokeWidth = 2.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = Color(0x55FFFFFF),
                        start = Offset(2.2.dp.toPx(), 6.dp.toPx()),
                        end = Offset(2.2.dp.toPx(), size.height - 7.dp.toPx()),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                if (sink > 0.01f) {
                    drawRect(color = Color.Black.copy(alpha = 0.10f * sink))
                }
            }
            .border(
                if (skin.mono) 1.5.dp else 1.dp,
                if (skin.mono) cDarken(skin.edge, 0.25f) else skin.edge.copy(alpha = if (skin.dark) 0.5f else 0.65f),
                shape
            )
            .pointerInput(key.label) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { pos ->
                        // لو الزر مقسوم (= / ↵): النص الشمال للناتج، اليمين لسطر جديد
                        val alt = key.onAlt
                        if (alt != null && pos.x > size.width / 2f) alt.invoke() else key.onClick()
                    },
                    onLongPress = {
                        pressed = false
                        key.onLong?.invoke()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val family = if (skin.mono) FontFamily.Monospace else FontFamily.Default
        if (key.onAlt != null) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "=",
                    fontSize = key.labelSize.sp,
                    color = fg,
                    fontFamily = family,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .width(1.dp)
                        .height(16.dp)
                        .background(fg.copy(alpha = 0.35f))
                )
                Text(
                    "↵",
                    fontSize = (key.labelSize - 1).sp,
                    color = fg,
                    fontFamily = family,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp)
            ) {
                Text(
                    key.label,
                    fontSize = (if (key.sub.isNotEmpty()) key.labelSize - 2 else key.labelSize).sp,
                    color = fg,
                    fontFamily = family,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (key.sub.isNotEmpty()) {
                    Text(
                        key.sub,
                        fontSize = 8.sp,
                        color = fg.copy(alpha = 0.78f),
                        fontFamily = family,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp)
                    )
                }
            }
        }
    }
}

internal fun Modifier.graphicsLayerCompat(sink: Float): Modifier = graphicsLayer {
    scaleX = 1f - 0.026f * sink
    scaleY = 1f - 0.026f * sink
    translationY = 1.6.dp.toPx() * sink
}
