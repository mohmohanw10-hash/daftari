package com.daftari.app

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ------------------------------------------------------------------ أزرار الحاسبة ٥٫١٦
// لوحة واحدة بس، عمود واحد، صف واحد لكل مجموعة، وارتفاع ثابت متساوي لكل صف.
// مفيش أي قياس جوّه القياس (مش BoxWithConstraints) عشان مايتعملهوش رسم مرتين في K2.

@Composable
internal fun ScKeys516(
    state: ScState,
    compact: Boolean,
    modifier: Modifier = Modifier,
    fill: Boolean = true
) {
    val skin = state.skin
    // ارتفاع واحد متساوي لكل الصفوف، بيتحدد مرة واحدة من الوضع (K1 / K2) — من غير weight ومن غير قياس
    val rowH = if (compact) 34.dp else if (state.mode == "K2") 36.dp else 44.dp
    val toolH = if (compact) 36.dp else 44.dp
    val gap = if (compact) 3.dp else 4.dp
    // قايمة واحدة بس: ٣ صفوف علمية (K2) + ٦ صفوف أساسية — مفيش أي صف بيتضاف مرتين
    val rows = scKeyRows516(state)

    Column(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 4.dp, end = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        ScKeyToolbar516(state = state, height = toolH)
        rows.forEach { keys ->
            ScKeyRow(skin = skin, height = rowH, keys = keys)
        }
    }
}

/** شريط أدوات اللوحة: K1/K2 و ABC ولوحة الكتابة وتراجع/إعادة/نسخ. */
@Composable
private fun ScKeyToolbar516(state: ScState, height: Dp) {
    val skin = state.skin
    Row(
        Modifier.fillMaxWidth().height(height),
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
}

/** صفوف الأزرار بالترتيب — K2 بيضيف تلات صفوف فوق، والباقي واحد في الوضعين. */
private fun scKeyRows516(state: ScState): List<List<CalcKey>> {
    val out = ArrayList<List<CalcKey>>(9)
    if (state.mode == "K2") {
        out.add(
            listOf(
                CalcKey("sin", kind = KeyKind.Fold, labelSize = 15) { state.unary("sin") },
                CalcKey("cos", kind = KeyKind.Fold, labelSize = 15) { state.unary("cos") },
                CalcKey("tan", kind = KeyKind.Fold, labelSize = 15) { state.unary("tan") },
                CalcKey(if (state.deg) "DEG" else "RAD", kind = KeyKind.Fold, labelSize = 14) {
                    state.tap()
                    state.deg = !state.deg
                }
            )
        )
        out.add(
            listOf(
                CalcKey("log", kind = KeyKind.Fold, labelSize = 15) { state.unary("log") },
                CalcKey("ln", kind = KeyKind.Fold, labelSize = 15) { state.unary("ln") },
                CalcKey("√", kind = KeyKind.Fold, labelSize = 16) { state.unary("sqrt") },
                CalcKey("x²", kind = KeyKind.Fold, labelSize = 15) { state.unary("sq") }
            )
        )
        out.add(
            listOf(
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

    out.add(
        listOf(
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
    out.add(
        listOf(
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
    out.add(
        listOf(
            CalcKey("7", labelSize = 20) { state.type("7") },
            CalcKey("8", labelSize = 20) { state.type("8") },
            CalcKey("9", labelSize = 20) { state.type("9") },
            CalcKey("×", kind = KeyKind.Op, labelSize = 21) { state.pressOp("×") }
        )
    )
    out.add(
        listOf(
            CalcKey("4", labelSize = 20) { state.type("4") },
            CalcKey("5", labelSize = 20) { state.type("5") },
            CalcKey("6", labelSize = 20) { state.type("6") },
            CalcKey("+", kind = KeyKind.Op, labelSize = 21) { state.pressOp("+") }
        )
    )
    out.add(
        listOf(
            CalcKey("1", labelSize = 20) { state.type("1") },
            CalcKey("2", labelSize = 20) { state.type("2") },
            CalcKey("3", labelSize = 20) { state.type("3") },
            CalcKey("−", kind = KeyKind.Op, labelSize = 21) { state.pressOp("−") }
        )
    )
    // 5.19: الصف الأخير [ . ] [ 0 ] [ % ] [ ↵ ] [ = ]
    out.add(
        listOf(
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
    return out
}
