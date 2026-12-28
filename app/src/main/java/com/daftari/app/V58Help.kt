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

/** كل اللي جديد في ٥٫٨: قارئ PDF، التحديد والتظليل، الترتيب، وأدوات المستند، والبحث بالاسم في الصلاة. */
val v58GuideCards: List<V56GuideCard> = listOf(
    V56GuideCard(
        "قارئ PDF قراءة ملف صفحات تكبير سحب وضع ليلي شاشة",
        "قارئ PDF: اقرا أي ملف جوه دفتري",
        "من «كل الأدوات» دوس «قارئ PDF»، أو من فقاعة النظام اختار «قارئ PDF»، " +
            "أو دوس على ملف PDF في واتساب أو مدير الملفات واختار «فتح بـ دفتري» — الملف بيفتح على طول.\n\n" +
            "فوق: «＋ ملف» لفتح ملف، «اذهب لصفحة» تكتب رقم الصفحة، والأسهم للتنقل. " +
            "«تكبير ＋/−» بيكبّر الصفحة، والسحب بإصبعك بيحرّكها. «🌙 ليلي» بيخفّض الإضاءة، " +
            "و«🔒 الشاشة شغّالة» بيمنع الشاشة تقفل وانت بتقرا.\n\n" +
            "تحت فيه شريط صوّر الصفحات: دوس على أي صورة تروح للصفحة دي."
    ),
    V56GuideCard(
        "تحديد نص كلمة جملة تحديد تظليل اصفر اخضر ازرق وردي",
        "تحديد الكلام والتظليل بألوان",
        "دوس «🖍 تحديد» الأول عشان تدخل وضع التحديد. بعدين دوس على أي كلمة تتحدد لوحدها، " +
            "أو اسحب على الكلام عشان تحدد جملة — والمقابض الزرقا في الآخر تقدر تسحبها تمدّد التحديد " +
            "أو تقصّره.\n\n" +
            "لما تحدد، بيظهر شريط فيه: نسخ، مشاركة، ترجمة، بحث في الملاحظات، " +
            "وأربع خانات ألوان (أصفر، أخضر، أزرق، وردي). دوس لون يتسجل التظليل على الصفحة " +
            "وبيتحفظ للملف ده.\n\n" +
            "«📑 التظليل» بيفتح قايمة كل اللي ظللته: تدوس «اذهب» تروح للصفحة، أو «حذف» تشيله."
    ),
    V56GuideCard(
        "ترجمة جوجل ترانسليت PROCESS_TEXT مشاركة نسخ نص",
        "ترجمة الكلام المحدد",
        "وانت محدد كلام في PDF، دوس «ترجمة»: دفتري بيبعت النص لتطبيق الترجمة اللي على جهازك " +
            "(جوجل ترانسليت أو أي تطبيق بيقبل «معالجة النص»)، ولو مفيش تطبيق، بيفتح صفحة " +
            "ترجمة جوجل في المتصفح بالنص جاهز.\n\n" +
            "«نسخ» بينسخ النص، و«مشاركة» بيبعته لأي تطبيق تاني، " +
            "و«بحث في الملاحظات» بيدوّر بالنص في البحث الشامل بتاع ملاحظاتك وتفريغاتك."
    ),
    V56GuideCard(
        "أدوات PDF دمج حذف ترتيب صفحة استخراج ضغط تصدير نسخة",
        "أدوات المستند: دمج، ترتيب، استخراج، ضغط",
        "من جوه قارئ PDF دوس «🛠 أدوات»:\n\n" +
            "• دمج مع PDF تاني: تختار ملف، وبيضاف في آخر الملف الحالي.\n" +
            "• امسح الصفحة الحالية: بتشيلها من ملف جديد.\n" +
            "• حرّك الصفحة لقدّام / لورا: بترتّب الصفحات.\n" +
            "• استخرج الصفحة دي: بتطلع الصفحة لوحدها في ملف PDF.\n" +
            "• اضغط الملف: بيصوّر الصفحات بجودة أقل فالملف يصغر (النسخة المضغوطة مالهاش نص، " +
            "فالتحديد مش هيشتغل عليها).\n" +
            "• صدّر نسخة: نسخة من الملف تشاركها زي ما هي.\n\n" +
            "كل أداة بتطلع ملف جديد جوه ملفات التطبيق، والأصل مابيتغيرش."
    ),
    V56GuideCard(
        "الموقع الصلاة مدينة بلد بحث Geocoder موقعي الحالي منطقة",
        "الصلاة: اختيار المدينة بالاسم",
        "في شاشة الصلاة، تحت «الموقع»، فيه خانة «دوّر على مدينة أو بلد»: اكتب اسم المدينة " +
            "أو البلد بالعربي أو بالإنجليزي (مثلًا القاهرة أو Cairo) وهتلاقي لحد ١٠ نتايج، " +
            "وكل نتيجة مكتوب جنبها البلد. دوس على أي نتيجة والمواقيت بتتحسب على المكان ده.\n\n" +
            "البحث بيشتغل من غير إنترنت كمان: فيه قايمة مدن أساسية متحزّمة جوه التطبيق " +
            "(عربي وإنجليزي).\n\n" +
            "ولما تدوس «📍 موقعي الحالي»، دفتري بيجيب اسم المنطقة والبلد تحت الإحداثيات، " +
            "ولو مقدرش يطلعه بيوريك الإحداثيات بس مع ملاحظة."
    )
)

/** شاشة دليل ٥٫٨: بحث في الأقسام بكلمة، وكل قسم في كارت. */
@Composable
fun V58HelpPane(onClose: () -> Unit) {

    var q by remember { mutableStateOf("") }
    val shown = if (q.isBlank()) {
        v58GuideCards
    } else {
        v58GuideCards.filter {
            ArText.matches(it.title, q) || ArText.matches(it.keywords, q) ||
                ArText.matches(it.body, q)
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
                "دليل ٥٫٨",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            label = { Text("دور في الدليل: قارئ PDF، تظليل، ترجمة، أدوات، موقع") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus()
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )

        if (shown.isEmpty()) {
            Text(
                "مفيش قسم بالكلمة دي. جرب: PDF، تظليل، ترجمة، دمج، موقع",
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
                        Text(
                            "كلمات البحث: " + card.keywords,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = 5.dp)
                        )
                    }
                }
            }
        }
    }
}
