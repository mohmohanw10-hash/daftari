package com.daftari.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** ٥٫٣١: قراءة عدّادات «أذكار بعد الصلاة» من التخزين بأمان (عدد المتبقي لكل ذكر). */
internal fun v531ParsePostCounts(raw: String, list: List<Dhikr>): List<Int> {
    val base = list.map { it.target.coerceAtLeast(1) }
    val parts = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
    if (parts.size != list.size) return base
    return parts.mapIndexed { i, v -> v.coerceIn(0, base[i]) }
}

/** ٥٫٣١: تلميح عدد المرات تحت الذكر زي «ثلاثًا» و«مرة». */
internal fun v531TargetHint(n: Int): String = when (n) {
    1 -> "مرة"
    2 -> "مرتين"
    3 -> "ثلاثًا"
    else -> "$n مرة"
}

/**
 * ٥٫٣١: صفحة «أذكار بعد الصلاة» بشكل الكروت — كل ذكر في كارت لوحده بعدّاد المتبقي،
 * أي ضغطة في أي مكان على الكارت تنقص واحد، ولما يخلص ينتقل تلقائيًا للذكر اللي بعده،
 * و«إعادة» ترجّع كل العدّادات وترجع لأول الشاشة.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PostPrayerCardsPage(
    counts: List<Int>,
    list: List<Dhikr> = postPrayerList,
    cycles: Int,
    autoNext: Boolean,
    onTap: (Int) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val total = list.size
    val doneCount = list.indices.count { i -> counts.getOrElse(i) { 1 } <= 0 }
    val allDone = total > 0 && doneCount >= total

    Column(Modifier.fillMaxSize()) {
        Card(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.padding(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onBack) { Text("رجوع ›") }
                    Text(
                        "أذكار بعد الصلاة",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        onReset()
                        scope.launch { listState.animateScrollToItem(0) }
                    }) { Text("إعادة") }
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = if (total == 0) 0f else doneCount.toFloat() / total.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "$doneCount من $total",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "اضغط في أي مكان على الذكر ينقص العدّاد، ولما يخلص ينتقل للذكر اللي بعده تلقائيًا. " +
                        "اضغط مطوّل على الكارت تعدّيه للذكر اللي بعده.",
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (cycles > 0) {
                    Text(
                        "خلصتها كاملة: $cycles مرة",
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(list) { i, item ->
                val goal = item.target.coerceAtLeast(1)
                val rem = counts.getOrElse(i) { goal }.coerceIn(0, goal)
                val done = rem <= 0
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (!done) {
                                    onTap(i)
                                    if (rem == 1 && autoNext && i + 1 < list.size) {
                                        scope.launch { listState.animateScrollToItem(i + 1) }
                                    }
                                }
                            },
                            onLongClick = {
                                if (i + 1 < list.size) {
                                    ToastCompat.show(context, "تعدّيت للذكر اللي بعده")
                                    scope.launch { listState.animateScrollToItem(i + 1) }
                                }
                            }
                        ),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (done) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            item.text,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        if (i >= list.size - 3) {
                            Text(
                                "تُقرأ ثلاث مرات بعد صلاة الفجر والمغرب",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(2.dp))
                        }
                        Text(
                            v531TargetHint(goal),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (done) "خلص ✓" else "المتبقي من $goal",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (done) "✓" else rem.toString(),
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                if (allDone) {
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Text(
                            "تمت أذكار ما بعد الصلاة — تقبّل الله ✓",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "الترتيب: استغفار ٣، «اللهم أنت السلام» مرة، «لا إله إلا الله وحده لا شريك له» مرة، " +
                        "سبحان الله ٣٣، الحمد لله ٣٣، الله أكبر ٣٤، «لا إله إلا الله وحده لا شريك له» مرة، " +
                        "وآية الكرسي مرة، ثم «قل هو الله أحد» و«قل أعوذ برب الفلق» و«قل أعوذ برب الناس» " +
                        "(مرة، وثلاثًا بعد الفجر والمغرب).",
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
