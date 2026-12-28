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

/** بطاقة واحدة في دليل ٥٫٦: كلمات بحث + عنوان + شرح. */
data class V56GuideCard(val keywords: String, val title: String, val body: String)

/** كل اللي جديد في ٥٫٦، بنفس أسلوب «دليل ٥٫٢» — أقسام وبحث بالكلمات. */
val v56GuideCards: List<V56GuideCard> = listOf(
    V56GuideCard(
        V56HelpSearch.KEYWORDS,
        V56HelpSearch.TITLE,
        V56HelpSearch.BODY
    ),
    V56GuideCard(
        V56HelpShortcuts.KEYWORDS,
        V56HelpShortcuts.TITLE,
        V56HelpShortcuts.BODY
    ),
    V56GuideCard(
        "شاشة القفل تسجيل سريع من غير فتح التطبيق",
        "شاشة القفل: تسجيل من غير ما تفتح التطبيق",
        "اختار «تسجيل سريع» من الاختصار أو من إشعار التسجيل الشغال، وهتلاقي شاشة " +
            "التسجيل فتحت فوق شاشة القفل على طول وبدأت تسجل، وفيها عدّاد كبير " +
            "وزرار «إيقاف وحفظ» وزرار إلغاء. التسجيل بيتحفظ في نفس مكان باقي تسجيلاتك."
    ),
    V56GuideCard(
        TranscriptNotes.helpKeywords,
        TranscriptNotes.helpTitle,
        TranscriptNotes.helpBody
    ),
    V56GuideCard(
        V56HelpCalendar.KEYWORDS,
        V56HelpCalendar.TITLE,
        V56HelpCalendar.BODY
    )
)

/** شاشة دليل ٥٫٦: بحث في الأقسام بكلمة، وكل قسم في كارت. */
@Composable
fun V56HelpPane(onClose: () -> Unit) {

    var q by remember { mutableStateOf("") }
    val shown = if (q.isBlank()) {
        v56GuideCards
    } else {
        v56GuideCards.filter {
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
                "دليل ٥٫٦",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            label = { Text("دور في الدليل: بحث، اختصارات، شاشة القفل، تفريغ، تقويم") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus()
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )

        if (shown.isEmpty()) {
            Text(
                "مفيش قسم بالكلمة دي. جرب: بحث، اختصارات، شاشة القفل، تفريغ، تقويم",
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
