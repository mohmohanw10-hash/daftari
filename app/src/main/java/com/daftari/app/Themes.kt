package com.daftari.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** ثيمات ألوان التطبيق (٦ على الأقل) — كل واحد ليه نسخة فاتحة وداكنة. */
object Themes {

    data class Item(
        val id: String,
        val name: String,
        val primaryDark: Long,
        val primaryLight: Long,
        val containerDark: Long,
        val containerLight: Long,
        val bgDark: Long,
        val surfaceDark: Long,
        val bgLight: Long,
        val surfaceLight: Long
    )

    val items: List<Item> = listOf(
        Item("green", "أخضر", 0xFF4FD39A, 0xFF17754F, 0xFF11452F, 0xFFBFEBD6, 0xFF0E1512, 0xFF121C18, 0xFFF4F6F3, 0xFFFBFDFA),
        Item("teal", "بحري", 0xFF57D3D0, 0xFF10706E, 0xFF0F3E3D, 0xFFBFEDEC, 0xFF0C1416, 0xFF111D1F, 0xFFF2F6F6, 0xFFFAFCFC),
        Item("blue", "أزرق", 0xFF7EB6FF, 0xFF1D5BA8, 0xFF12304F, 0xFFCBE0FF, 0xFF0D1218, 0xFF131A22, 0xFFF3F6FA, 0xFFFBFCFE),
        Item("violet", "بنفسجي", 0xFFBE9BFF, 0xFF5B3AA8, 0xFF2A2050, 0xFFE2D6FF, 0xFF120F1A, 0xFF1A1724, 0xFFF6F4FB, 0xFFFCFBFE),
        Item("amber", "عسلي", 0xFFF3C063, 0xFF8F6100, 0xFF3F2E0B, 0xFFFFE3AC, 0xFF16130C, 0xFF211C13, 0xFFF8F5EE, 0xFFFDFBF6),
        Item("rose", "وردي", 0xFFF09AB0, 0xFF9E2F4A, 0xFF4A1B27, 0xFFFFD6DF, 0xFF171013, 0xFF221A1D, 0xFFFAF3F4, 0xFFFEFBFC)
    )

    fun of(id: String): Item = items.firstOrNull { it.id == id } ?: items[0]

    fun label(id: String): String = of(id).name

    fun scheme(id: String, dark: Boolean): ColorScheme {
        val t = of(id)
        return if (dark) {
            darkColorScheme(
                primary = Color(t.primaryDark),
                onPrimary = Color(0xFF06281C),
                primaryContainer = Color(t.containerDark),
                onPrimaryContainer = Color(0xFFEAF6F0),
                secondary = Color(t.primaryDark),
                onSecondary = Color(0xFF06281C),
                secondaryContainer = Color(t.containerDark),
                onSecondaryContainer = Color(0xFFDFEFE7),
                background = Color(t.bgDark),
                onBackground = Color(0xFFE6EFEA),
                surface = Color(t.surfaceDark),
                onSurface = Color(0xFFE6EFEA),
                surfaceVariant = Color(0xFF1A2621),
                onSurfaceVariant = Color(0xFFC6D6CE),
                outline = Color(0xFF82988E),
                outlineVariant = Color(0xFF2C3B35),
                error = Color(0xFFFF8A80)
            )
        } else {
            lightColorScheme(
                primary = Color(t.primaryLight),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(t.containerLight),
                onPrimaryContainer = Color(0xFF04291B),
                secondary = Color(t.primaryLight),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(t.containerLight),
                onSecondaryContainer = Color(0xFF12291F),
                background = Color(t.bgLight),
                onBackground = Color(0xFF141C18),
                surface = Color(t.surfaceLight),
                onSurface = Color(0xFF141C18),
                surfaceVariant = Color(0xFFE3EAE4),
                onSurfaceVariant = Color(0xFF2C3A33),
                outlineVariant = Color(0xFFC3D0C8),
                error = Color(0xFFB3261E)
            )
        }
    }
}

/** خلفيات ورقة المحرر (٦ على الأقل): سادة، كريمي، مربعات، نقاط، مسطّر، داكن. */
object PageStyles {

    /** pattern: plain / grid / dots / lines — paper = 0 يعني لون التطبيق الافتراضي. */
    data class Item(
        val id: String,
        val name: String,
        val paper: Long,
        val ink: Long,
        val line: Long,
        val pattern: String,
        val dark: Boolean
    )

    val items: List<Item> = listOf(
        Item("plain", "سادة", 0L, 0L, 0L, "plain", false),
        Item("cream", "كريمي", 0xFFF7EFDD, 0xFF2A2318, 0L, "plain", false),
        Item("grid", "مربعات", 0xFFFBF8F1, 0xFF2A2318, 0xFFD9D0BC, "grid", false),
        Item("dotted", "نقاط", 0xFFFBF8F1, 0xFF2A2318, 0xFFC7BDA6, "dots", false),
        Item("ruled", "مسطّر", 0xFFFDFBF6, 0xFF242019, 0xFFCFC3AC, "lines", false),
        Item("dark", "داكن", 0xFF101713, 0xFFE6EFEA, 0xFF25403A, "lines", true)
    )

    fun of(id: String): Item = items.firstOrNull { it.id == id } ?: items[0]

    fun label(id: String): String = of(id).name
}

/** خلفية الورقة مرسومة ورا المحرر. */
@Composable
fun PageBackdrop(
    styleId: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val style = PageStyles.of(styleId)
    Box(
        modifier
            .fillMaxSize()
            .background(if (style.paper != 0L) Color(style.paper) else Color.Transparent)
    ) {
        if (style.pattern != "plain" && style.line != 0L) {
            Canvas(Modifier.fillMaxSize()) {
                val step = 26.dp.toPx()
                val color = Color(style.line)
                when (style.pattern) {
                    "grid" -> {
                        var x = 0f
                        while (x < size.width) {
                            drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                            x += step
                        }
                        var y = 0f
                        while (y < size.height) {
                            drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                            y += step
                        }
                    }
                    "dots" -> {
                        var y = step / 2f
                        while (y < size.height) {
                            var x = step / 2f
                            while (x < size.width) {
                                drawCircle(color, radius = 1.6f, center = Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                    else -> {
                        var y = step
                        while (y < size.height) {
                            drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                            y += step
                        }
                    }
                }
            }
        }
        content()
    }
}

/** منطقة كتابة الملاحظة بخلفية الورقة المختارة (لون + نقش). */
@Composable
fun EditorPage(
    themeId: String,
    styleId: String,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val style = PageStyles.of(styleId)
    val paper = if (style.paper != 0L) {
        Modifier.background(Color(style.paper))
    } else {
        Modifier
    }
    val pattern = if (style.pattern != "plain" && style.line != 0L) {
        Modifier.drawBehind { drawPaperPattern(style) }
    } else {
        Modifier
    }
    val body: @Composable () -> Unit = {
        Box(modifier.then(paper).then(pattern)) {
            androidx.compose.foundation.layout.Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                content = content
            )
        }
    }
    if (style.paper != 0L) {
        androidx.compose.material3.MaterialTheme(
            colorScheme = Themes.scheme(themeId, style.dark)
        ) {
            body()
        }
    } else {
        body()
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPaperPattern(
    style: PageStyles.Item
) {
    val step = 26.dp.toPx()
    val color = Color(style.line)
    when (style.pattern) {
        "grid" -> {
            var x = 0f
            while (x < size.width) {
                drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }
        "dots" -> {
            var y = step / 2f
            while (y < size.height) {
                var x = step / 2f
                while (x < size.width) {
                    drawCircle(color, radius = 1.6f, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        else -> {
            var y = step
            while (y < size.height) {
                drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }
    }
}
