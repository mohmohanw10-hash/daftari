package com.daftari.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** عنصر في منيو الفقاعة. */
data class TabEntry(val key: String, val label: String, val emoji: String)

const val TAB_SETTINGS = "settings"

/**
 * ترتيب المنيو بالأهمية: الأهم فوق وأقرب للإصبع،
 * والإعدادات والقسم الباقي تحت الخط الفاصل.
 */
val appTabs: List<TabEntry> = listOf(
    TabEntry(MainActivity.TAB_TODAY, "لوحة اليوم", "📋"),
    TabEntry(MainActivity.TAB_QUICK, "ملاحظة جديدة", "✍"),
    TabEntry(MainActivity.TAB_RECORDER, "تسجيل صوتي", "🎙"),
    TabEntry(MainActivity.TAB_SCANNER, "ماسح المستندات", "📸"),
    TabEntry(MainActivity.TAB_PRAYER, "الصلاة", "🕌"),
    TabEntry(MainActivity.TAB_TASBIH, "المسبحة", "📿"),
    TabEntry(MainActivity.TAB_TOOLS, "الأدوات", "🧮"),
    TabEntry(MainActivity.TAB_EDITOR, "المحرر والملاحطات", "📝"),
    TabEntry(TAB_SETTINGS, "الإعدادات", "⚙")
)

/** عدد العناصر الأولية اللي بتجي قبل الخط الفاصل. */
const val TAB_PRIMARY_COUNT = 7

/**
 * فقاعة التنقّل جوه التطبيق: دايرة صغيرة شبه شفافة، تتسحب وتفضل في مكانها
 * (المكان بيتحفظ في الإعدادات)، والضغط عليها بيفتح منيو التبويبات.
 */
@Composable
fun FloatingTabBubble(
    settings: Settings,
    currentTab: String,
    settingsOpen: Boolean,
    onPick: (String) -> Unit
) {

    val context = LocalContext.current
    val currentKey = if (settingsOpen) TAB_SETTINGS else currentTab
    val currentEmoji = appTabs.firstOrNull { it.key == currentKey }?.emoji ?: "✦"
    var menuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(currentKey) { menuOpen = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {

        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val maxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val bubbleDensitySize = settings.bubbleSize.dp
        val sizePx = with(density) { bubbleDensitySize.toPx() }
        val maxX = (maxW - sizePx).coerceAtLeast(0f)
        val maxY = (maxH - sizePx).coerceAtLeast(0f)
        val alpha = (settings.bubbleAlpha.coerceIn(20, 100)) / 100f

        // ٥٫٢٠: المكان بيتقرأ مرة واحدة من المحفوظ، وبيتغير بالسحب بس.
        // مفيش أي مفتاح remember بيربطه بحجم الشاشة أو بالإعدادات، فإعادة الرسم أو
        // فتح التطبيق تاني مش بترجّع الفقاعة للحافة.
        var x by remember {
            mutableFloatStateOf((settings.bubbleSpotX * maxX).coerceIn(0f, maxX))
        }
        var y by remember {
            mutableFloatStateOf((settings.bubbleSpotY * maxY).coerceIn(0f, maxY))
        }

        // ٥٫٢٠: الفقاعة بتتحسب بإحداثيات الشاشة المطلقة (من فوق الشمال) مش باتجاه
        // الواجهة العربي، عشان السحب يمين يودّي يمين فعلاً ومفيش ألف أو قص على الحافة الشمال.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                x.coerceIn(0f, maxX).roundToInt(),
                                y.coerceIn(0f, maxY).roundToInt()
                            )
                        }
                        .size(bubbleDensitySize)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.45f), CircleShape)
                        .pointerInput(sizePx, maxX, maxY) {
                            detectDragGestures(
                                onDragEnd = {
                                    val sx = if (maxX > 0f) (x.coerceIn(0f, maxX) / maxX) else 0f
                                    val sy = if (maxY > 0f) (y.coerceIn(0f, maxY) / maxY) else 0f
                                    settings.setBubbleSpot(sx, sy)
                                }
                            ) { change, drag ->
                                change.consume()
                                x = (x.coerceIn(0f, maxX) + drag.x).coerceIn(0f, maxX)
                                y = (y.coerceIn(0f, maxY) + drag.y).coerceIn(0f, maxY)
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    settings.click()
                                    menuOpen = !menuOpen
                                },
                                onLongPress = {
                                    settings.click()
                                    LinkActions.saveFromClipboard(context)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        currentEmoji,
                        fontSize = (settings.bubbleSize * 0.45f).sp
                    )
                }
            }
        }

        if (menuOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
                    .clickable {
                        menuOpen = false
                    }
            )

            Card(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 40.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text(
                        "دفتري",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                    )
                    appTabs.forEachIndexed { index, entry ->
                        val selected = entry.key == currentKey
                        if (index == TAB_PRIMARY_COUNT) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 6.dp)
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (index < TAB_PRIMARY_COUNT) 54.dp else 44.dp)
                                .clickable {
                                    settings.click()
                                    menuOpen = false
                                    onPick(entry.key)
                                }
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent
                                )
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                entry.emoji,
                                fontSize = if (index < TAB_PRIMARY_COUNT) 22.sp else 18.sp
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                entry.label,
                                style = if (index < TAB_PRIMARY_COUNT) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Text("✓", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    BubbleLinkRow("🔗", "روابطي") {
                        settings.click()
                        menuOpen = false
                        openBubbleTool(context, "links")
                    }
                    BubbleLinkRow("📖", "وضع القراءة") {
                        settings.click()
                        menuOpen = false
                        openBubbleTool(context, "reader")
                    }
                    BubbleLinkRow("📋", "احفظ من الحافظة") {
                        settings.click()
                        LinkActions.saveFromClipboard(context)
                        menuOpen = false
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleLinkRow(emoji: String, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(emoji, fontSize = 18.sp)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun openBubbleTool(context: android.content.Context, sub: String) {
    runCatching {
        context.startActivity(Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, sub)
        })
    }
}
