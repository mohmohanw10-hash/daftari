package com.daftari.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * حاسبة الزكاة: نقد + ذهب + فضة + استثمارات − ديون، ومقارنتها بالنصاب.
 * سعر الجرام بيدخّله المستخدم وبيتحفظ.
 */
@Composable
fun ZakatPane() {

    val context = LocalContext.current

    var cash by remember { mutableStateOf(ExtraPrefs.str(context, "zk_cash", "")) }
    var goldG by remember { mutableStateOf(ExtraPrefs.str(context, "zk_gold_g", "")) }
    var silverG by remember { mutableStateOf(ExtraPrefs.str(context, "zk_silver_g", "")) }
    var invest by remember { mutableStateOf(ExtraPrefs.str(context, "zk_invest", "")) }
    var debts by remember { mutableStateOf(ExtraPrefs.str(context, "zk_debts", "")) }
    var goldPrice by remember { mutableStateOf(ExtraPrefs.str(context, "zk_gold_price", "")) }
    var silverPrice by remember { mutableStateOf(ExtraPrefs.str(context, "zk_silver_price", "")) }
    var basis by remember { mutableStateOf(ExtraPrefs.str(context, "zk_basis", "silver")) }

    fun save(key: String, v: String) = ExtraPrefs.putStr(context, key, v)

    val cashV = cash.toDoubleOrNull() ?: 0.0
    val goldV = goldG.toDoubleOrNull() ?: 0.0
    val silverV = silverG.toDoubleOrNull() ?: 0.0
    val investV = invest.toDoubleOrNull() ?: 0.0
    val debtsV = debts.toDoubleOrNull() ?: 0.0
    val goldP = goldPrice.toDoubleOrNull() ?: 0.0
    val silverP = silverPrice.toDoubleOrNull() ?: 0.0

    val goldValue = goldV * goldP
    val silverValue = silverV * silverP
    val total = (cashV + goldValue + silverValue + investV - debtsV).coerceAtLeast(0.0)

    // النصاب: ٨٥ جرام ذهب أو ٥٩٥ جرام فضة — بيحسب بقيمة اللي اختاره المستخدم
    val nisab = when (basis) {
        "gold" -> 85.0 * goldP
        else -> 595.0 * silverP
    }
    val reached = nisab > 0 && total >= nisab
    val zakat = if (reached) total * 0.025 else 0.0

    ExtraScroll {
        ExtraTitle(
            "حاسبة الزكاة",
            "النقد والذهب والفضة والاستثمارات ناقص الديون، والمقارنة بالنصاب، والزكاة ٢٫٥٪"
        )

        ExtraSection("المال") {
            ExtraField("نقد وحسابات بنكية", cash) { cash = it; save("zk_cash", it) }
            Spacer(Modifier.height(8.dp))
            ExtraField("استثمارات وأسهم", invest) { invest = it; save("zk_invest", it) }
            Spacer(Modifier.height(8.dp))
            ExtraField("ديون عليك", debts) { debts = it; save("zk_debts", it) }
        }

        ExtraSection("الذهب والفضة") {
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraField("ذهب (جرام)", goldG) { goldG = it; save("zk_gold_g", it) }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    ExtraField("سعر الجرام", goldPrice) { goldPrice = it; save("zk_gold_price", it) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraField("فضة (جرام)", silverG) { silverG = it; save("zk_silver_g", it) }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    ExtraField("سعر الجرام", silverPrice) { silverPrice = it; save("zk_silver_price", it) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("قيمة الذهب: ${num(goldValue)} • قيمة الفضة: ${num(silverValue)}", style = MaterialTheme.typography.labelSmall)
        }

        ExtraSection("النصاب") {
            ExtraChips(
                listOf("silver" to "٥٩٥ جرام فضة", "gold" to "٨٥ جرام ذهب"),
                basis
            ) { basis = it; save("zk_basis", it) }
            Spacer(Modifier.height(8.dp))
            ExtraResult(
                "قيمة النصاب",
                if (nisab > 0) num(nisab) else "اكتب سعر الجرام",
                if (basis == "gold") "٨٥ جرام × سعر جرام الذهب" else "٥٩٥ جرام × سعر جرام الفضة"
            )
        }

        ExtraSection("النتيجة") {
            ExtraResult("إجمالي المال الزكوي", num(total))
            Spacer(Modifier.height(6.dp))
            ExtraResult(
                "الزكاة المستحقة",
                if (reached) num(zakat) else "صفر",
                if (nisab <= 0) {
                    "اكتب سعر جرام الذهب أو الفضة عشان نعرف النصاب"
                } else if (reached) {
                    "المال بلغ النصاب — ٢٫٥٪ من ${num(total)}"
                } else {
                    "المال أقل من النصاب (${num(nisab)}) — مفيش زكاة"
                }
            )
        }

        ExtraNote(
            "ده حساب تقديري للمساعدة. سعر الجرام بيتغير كل يوم وبيتحفظ من كتابتك. " +
                "لو عندك أصول أو ديون معقّدة، اسأل أهل العلم."
        )
    }
}
