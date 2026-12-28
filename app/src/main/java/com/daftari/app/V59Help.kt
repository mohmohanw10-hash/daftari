package com.daftari.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** كل اللي جديد في ٥٫٩: القراءة بصوت، الخزنة السرية، النسخة الأسبوعية، الحاسبة. */
val v59GuideCards: List<V56GuideCard> = listOf(
    V56GuideCard(
        "اقرا صوت قراءة تي تي اس TTS بصوت عالي سرعة صوت شبكة جوجل مسموع ملاحظة",
        "القراءة بصوت: اسمع الملاحظة أو صفحة PDF",
        "من الملاحظة وأنت في وضع القراءة دوس 🔊 — أو من قارئ PDF دوس «🔊 اقرأ» وهيقرا الصفحة اللي انت فيها.\n\n" +
            "النافذة فيها: تشغيل/وقف مؤقت/إيقاف، اختيار الصوت (العربي الأول، وأصوات «شبكة» أوضح)، " +
            "وزرار سرعة من ٠٫٥× لـ ٢× — الصوت والسرعة بيتحفظوا وتفضل زي ما اخترتهم.\n\n" +
            "الكلمة اللي بتتنطق بتتظلّل وهي شغالة، ولو المحرك مش بيرجّع نطاق الكلمة بتتظلّل الجملة كلها. " +
            "الجودة بتعتمد على محرك الكلام اللي على الموبايل — أصوات Google الشبكية محتاجة إنترنت، " +
            "والباقي بيشتغل أوفلاين."
    ),
    V56GuideCard(
        "خزنة سرية مخفية قفل بصمة ملاحظات خاصة سر",
        "الخزنة السرية: ملاحظات مخفية",
        "من «كل الأدوات» ← «🔒 الخزنة السرية»، أو من قايمة الملاحظات ← «⋮» ← «🔒 الخزنة السرية».\n\n" +
            "الملاحظات اللي في الخزنة بتختفي تمامًا من قايمة الملاحظات والبحث والتقويم لحد ما الخزنة تتفتح " +
            "بالبصمة أو بقفل الجهاز. جوه الخزنة: «＋ ضيف ملاحظة للخزنة» تجيب أي ملاحظة عندك وتنقلها للخزنة، " +
            "و«شيل من الخزنة» ترجّعها للقايمة.\n\n" +
            "الفتح بيفضل شغّال طول ما انت جوه التطبيق، وأول ما تروح لتطبيق تاني الخزنة بتقفل لوحدها."
    ),
    V56GuideCard(
        "نسخة احتياطية اسبوعية اوتوماتيك تلقائي ZIP مجلد backups اربع نسخ مشاركة",
        "النسخة الأسبوعية الأوتوماتيكية",
        "الإعدادات ← «النسخة الأسبوعية»: شغّل «نسخة أوتوماتيك كل أسبوع». التطبيق بيعمل نفس ملف ZIP " +
            "بتاع «نسخة كاملة» ويحفظه في مجلد Daftari/backups جوه ذاكرة التطبيق، وبيسيب آخر ٤ نسخ بس " +
            "وبيشيل الأقدم لوحده. مفيش أي رفع على درايف — كله على الجهاز.\n\n" +
            "تحت الإعداد بتلاقي تاريخ آخر نسخة، وزر «📤 شارك أحدث نسخة» يبعتها على واتساب أو درايف أو إيميل. " +
            "ولو عايز نسخة على طول دوس «اعمل نسخة دلوقتي»."
    ),
    V56GuideCard(
        "حاسبة شاشة كاملة صوت ازرار معدني معدن مظهر صوت عالي ليستة",
        "الحاسبة: شاشة كاملة وأزرار معدنية وصوت أعلى",
        "في شريط أدوات الحاسبة فيه زرار ⛶ جديد: بيفتحها على الشاشة كلها (بيخفي شرايط النظام). " +
            "لما تكون مكبّرة بيبقى فيه زرار «تصغير» يرجّعك. الشاشة بتلف مع الموبايل عادي.\n\n" +
            "الأزرار بقت معدنية: تدرّج رمادي، لمعة فوق، حواف غامقة تحت، ولما تدوس الزر بينزل ويتغمق " +
            "شوية كأنه مفتاح حقيقي.\n\n" +
            "صوت الأزرار بقى أعلى بكتير لأنه بيطلع على مسار الموسيقى مش مسار النغمات، وشكله نقرة تقيلة " +
            "فيها طرقة واطية وصوت معدن. القوة بتتظبط من إعدادات الصوت (ضغطة مطوّلة على زرار الصوت " +
            "أو من الإعدادات ← «الحاسبة»)، ولسه فيه التلات مجموعات زي ما هي."
    )
)

/** شاشة دليل ٥٫٩: بحث في الأقسام بكلمة، وكل قسم في كارت. */
@Composable
fun V59HelpPane(onClose: () -> Unit) {

    var q by remember { mutableStateOf("") }
    val shown = if (q.isBlank()) {
        v59GuideCards
    } else {
        v59GuideCards.filter {
            ArText.matches(it.title, q) || ArText.matches(it.keywords, q) || ArText.matches(it.body, q)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("◀ رجوع") }
            Text(
                "دليل ٥٫٩",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            label = { Text("دور في الدليل: اقرا بصوت، خزنة، نسخة، حاسبة") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus()
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )

        if (shown.isEmpty()) {
            Text(
                "مفيش قسم بالكلمة دي. جرب: بصوت، خزنة، نسخة، حاسبة",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(shown) { card ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(card.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            card.body,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
