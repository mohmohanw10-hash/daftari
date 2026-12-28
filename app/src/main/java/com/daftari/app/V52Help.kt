package com.daftari.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

/**
 * دليل ٥٫٢: شرح خطوة بخطوة للنسخة الاحتياطية والاسترجاع والتصدير.
 * البحث بيلقط العنوان والكلمات المفتاحية والخطوات نفسها.
 */
data class HelpSection(
    val title: String,
    val keywords: String,
    val steps: List<String>
)

val v52HelpSections: List<HelpSection> = listOf(
    HelpSection(
        title = "اعمل نسخة احتياطية كاملة من كل الملاحظات",
        keywords = "نسخة احتياطية نسخة كاملة باك اب backup حفظ كل الملاحظات zip",
        steps = listOf(
            "افتخ «كل الأدوات» من فقاعة التنقل، واختار «نسخة كاملة».",
            "الشاشة بتوريك عدد الملاحظات والصور والتسجيلات اللي هتدخل في الملف قبل أي تأكيد.",
            "دوس «حفظ نسخة كاملة» واختار مكان الحفظ: درايف أو ذاكرة الموبايل.",
            "أو دوس «مشاركة الملف» وابعتها لنفسك على واتساب أو درايف.",
            "الملف اللي بيتحفظ اسمه بيبدأ بـ daftari-backup وفيه كل الملاحظات والصور والتسجيلات وقوائم التسوق والإعدادات.",
            "سيب الملف في مكان مضمون — ده اللي هترجع منه على أي تليفون."
        )
    ),
    HelpSection(
        title = "صدّر كذا ملاحظة في ملف واحد (PDF أو Word)",
        keywords = "تصدير تحديد ملاحظات كذا ملاحظة معينة word pdf ملف واحد مشاركة",
        steps = listOf(
            "من «كل الأدوات» افتح «تصدير كذا ملاحظة».",
            "دوس على الملاحظات اللي عايزها، أو دوس «تحديد الكل».",
            "الملف بيطلع بالترتيب اللي في القائمة، وكل ملاحظة بعنوانها.",
            "دوس «Word واحد» أو «PDF واحد»، وبعدها اختار تطبيق المشاركة (واتساب، درايف، إيميل).",
            "لو عايز الملاحظات المتحَدِّدة لوحدها كملفات منفصلة، اختار «نسخة كاملة» بعد ما تخلص: الملف بيفضل شامل كل حاجة.",
            "ملاحظة: الصور بترجع صور حقيقية جوه ملف Word كمان، مش سطر وصف."
        )
    ),
    HelpSection(
        title = "استرجع النسخة على نفس التليفون",
        keywords = "استرجاع رجوع استعادة restore نفس التليفون نسخة احتياطية",
        steps = listOf(
            "خد نسخة أولاً من «نسخة كاملة» عشان لو حصل حاجة ترجع لها.",
            "افتح «نسخة كاملة» ودوس «استرجاع من ملف نسخة».",
            "اختار ملف الـ ZIP اللي حفظته قبل كده.",
            "بعد ما يخلص هتقولك اترجعت كام ملاحظة — افتح قائمة الملاحظات من جديد.",
            "الاسترجاع بيكتب فوق الملفات اللي بنفس الاسم، فلو عندك نسخة أحدث خد نسخة قبل ما تسترجع."
        )
    ),
    HelpSection(
        title = "انقل كل حاجة على تليفون جديد",
        keywords = "تليفون جديد جهاز جديد نقل نسخة احتياطية استرجاع نغيير الموبايل",
        steps = listOf(
            "على التليفون القديم: «نسخة كاملة» ← «حفظ نسخة كاملة»، وابعت الملف لنفسك على درايف أو واتساب.",
            "نزّل دفتري على التليفون الجديد وافتحه مرة واحدة.",
            "حمّل ملف الـ ZIP على التليفون الجديد من درايف أو واتساب.",
            "افتخ «نسخة كاملة» ← «استرجاع من ملف نسخة» واختار الملف.",
            "كل حاجة بترجع: الملاحظات بكل صورها وتسجيلاتها، قوائم التسوق، والإعدادات.",
            "قسّم النسخة كل فترة على درايف — ده أضمن طريقة لو الموبايل ضاع أو اتغير."
        )
    ),
    HelpSection(
        title = "الصور جوه ملف Word",
        keywords = "صور word docx تصدير صورة مشاركة مستند",
        steps = listOf(
            "من المحرر: شارك ← Word، أو من «تصدير كذا ملاحظة» اختار Word واحد.",
            "أي صورة أو صورة معدّلة بالكتابة والرسم بتتحط جوه الملف صورة حقيقية.",
            "لو فيه صور بصيغة مش مدعومة (زي webp)، بتظهر كسطر نصي باسم الصورة."
        )
    ),
    HelpSection(
        title = "فقاعة المايك وإعدادات الفقاعة العائمة",
        keywords = "فقاعة المايك تسجيل سريع إعدادات الفقاعة فوق التطبيقات",
        steps = listOf(
            "من «كل الأدوات» ← «إعدادات الفقاعة».",
            "مفتاح «فقاعة المايك للتسجيل السريع» بيظهر أو يخفي الفقاعة الصغيرة.",
            "نفس المفتاح موجود في منيو الفقاعة نفسها.",
            "لو الفقاعة مش بتظهر، من نفس الشاشة افتح صلاحية «العرض فوق التطبيقات التانية»."
        )
    ),
    HelpSection(
        title = "الأذان على البلوتوث والصامت التلقائي",
        keywords = "أذان بلوتوث صامت تلقائي إشعارات عدم الإزعاج إعدادات الصلاة",
        steps = listOf(
            "من الإعدادات ← قسم الصلاة والأذان.",
            "«الأذان على البلوتوث»: الصوت بيروح للسماعة أو البلوتوث المتصل، والسماعة العادية لو مفيش.",
            "«الصامت التلقائي وقت الأذان»: الجهاز يبقى صامت طول الأذان ويرجع زي ما كان بعده.",
            "لو الخاصية مش شغالة، التطبيق بيقولك إن محتاج صلاحية عدم الإزعاج وبيوديك لصفحتها."
        )
    ),
    HelpSection(
        title = "الأكثر استخدامًا والوصول السريع من الفقاعة",
        keywords = "الأكثر استخدامًا مفضلة مفضلات وصول سريع فقاعة كل الأدوات مشغل سريع ضغطة مطولة",
        steps = listOf(
            "دوس على الفقاعة العائمة: أول حاجة في المنيو بقت «الأكثر استخدامًا» — آخر الوجهات اللي بتفتحها من الفقاعة.",
            "بعديها سطر «كل الأدوات» اللي بيفتح المشغّل السريع: كل الوجهات في شاشة واحدة بتتسحب.",
            "أو اضغط ضغطة مطوّلة على الفقاعة نفسها من غير ما تفتح المنيو — المشغّل السريع بيفتح على طول.",
            "دوس على أي وجهة وهو يفتحها ويسجّل الاستخدام، فاللي بتستخدمه أكتر بيطلع في أول سطر تاني مرة.",
            "العدّ بيتحفظ على جهازك بس، ومش بيغيّر ترتيب الأدوات في «كل الأدوات»."
        )
    ),
    HelpSection(
        title = "ملاحظة سريعة من فقاعة النظام",
        keywords = "ملاحظة سريعة فقاعة النظام فوق التطبيقات كتابة سريعة حفظ سريع",
        steps = listOf(
            "دوس على الفقاعة العائمة واختار «ملاحظة سريعة».",
            "نافذة صغيرة بتفتح فوق التطبيق اللي كنت فيه — اكتب اللي في دماغك.",
            "دوس «حفظ»: الملاحظة بتتحفظ على طول وترجع للتطبيق اللي كنت فيه من غير ما تفتح دفتري.",
            "لو غيّرت رأيك، «إلغاء» بيقفل النافذة من غير ما يحفظ حاجة.",
            "هتلاقي الملاحظة في قايمة الملاحظات بعنوان من أول سطر كتبته."
        )
    ),
    HelpSection(
        title = "النسخة الكاملة من مكانين جديدين",
        keywords = "نسخة كاملة نسخة احتياطية استرجاع إعدادات قائمة الملاحظات ثلاث نقاط backup",
        steps = listOf(
            "من الإعدادات: قسم «نسخة كاملة» ← «افتح شاشة النسخة الكاملة».",
            "من قايمة الملاحظات: دوس «⋮» في آخر سطر الأدوات واختار «نسخة كاملة».",
            "نفس الشاشة موجودة في «كل الأدوات» ← «نسخة كاملة» — التلاتة بيوصلوا لمكان واحد.",
            "وجوه البحث في الإعدادات: اكتب «نسخة احتياطية» أو «استرجاع» وهتلاقي القسم."
        )
    )
)

@Composable
fun V52HelpPane(onClose: () -> Unit = {}) {
    var q by remember { mutableStateOf("") }
    val query = q.trim()
    val shown = if (query.isBlank()) {
        v52HelpSections
    } else {
        v52HelpSections.filter { s ->
            s.title.contains(query) || s.keywords.contains(query) ||
                s.steps.any { it.contains(query) }
        }
    }
    BackHandler { onClose() }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 12.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("✕") }
            Text(
                "دليل ٥٫٢ — النسخ والتصدير",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            label = { Text("دوّر: نسخة احتياطية، استرجاع، تصدير") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        "مفيش قسم بالكلمة دي — جرّب «نسخة احتياطية» أو «استرجاع» أو «تصدير».",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            items(shown) { s ->
                ExtraSection(s.title) {
                    s.steps.forEachIndexed { i, step ->
                        Text(
                            (i + 1).toString() + ". " + step,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
