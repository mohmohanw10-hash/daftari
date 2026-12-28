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

// ------------------------------------------------------------------ قايمة المستندات

@Composable
internal fun ScDrawer(
    state: ScState,
    onImport: () -> Unit,
    onRestore: () -> Unit,
    onBack: (() -> Unit)?
) {
    val skin = state.skin

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            Modifier
                .width(300.dp)
                .fillMaxHeight()
                .background(if (skin.dark) skin.keyPale else Color(0xFFF7F7FA))
                .padding(horizontal = 12.dp)
        ) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "المستندات",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Medium,
                    color = skin.ink,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .border(1.dp, skin.edge, CircleShape)
                        .clickable {
                            state.tap()
                            state.addDoc()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    ScPlusGlyph(skin.ink)
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = skin.rule, thickness = 1.dp)

            if (onBack != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            state.tap()
                            state.drawer = false
                            onBack()
                        }
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("◀", fontSize = 14.sp, color = skin.accent)
                    Spacer(Modifier.width(8.dp))
                    Text("كل الأدوات", fontSize = 15.sp, color = skin.accent)
                }
                HorizontalDivider(color = skin.rule, thickness = 1.dp)
            }

            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(state.docs) { _, d ->
                    val active = d.id == state.doc.id
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (active) {
                                    if (skin.dark) skin.keyOp else Color(0xFFE3E9F2)
                                } else {
                                    Color.Transparent
                                }
                            )
                            .pointerInput(d.id, d.name) {
                                detectTapGestures(
                                    onTap = {
                                        state.tap()
                                        state.switchTo(d.id)
                                        state.drawer = false
                                    },
                                    onLongPress = {
                                        state.renameId = d.id
                                        state.renameText = d.name
                                    }
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                d.name,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Medium,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                color = skin.ink,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            ScDocGlyph(skin.soft)
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            CalcDocs.stamp(d.at),
                            fontSize = 13.sp,
                            color = skin.soft,
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(color = skin.rule, thickness = 1.dp)
            ScDrawerItem(skin, "استيراد مستندات", onImport) { ScImportGlyph(skin.soft) }
            HorizontalDivider(color = skin.rule, thickness = 1.dp)
            ScDrawerItem(skin, "نسخ واسترجاع", {
                state.backupDlg = true
            }, trailing = true) { ScSwapGlyph(skin.soft) }
            HorizontalDivider(color = skin.rule, thickness = 1.dp)
            ScDrawerItem(skin, "الإعدادات", { state.settingsDlg = true }) { ScGearGlyph(skin.soft) }
            HorizontalDivider(color = skin.rule, thickness = 1.dp)
            ScDrawerItem(skin, "حول", { state.aboutDlg = true }) { ScInfoGlyph(skin.soft) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun ScDrawerItem(
    skin: CalcSkin,
    label: String,
    onClick: () -> Unit,
    trailing: Boolean = false,
    icon: @Composable () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(14.dp))
        Text(
            label,
            fontSize = 17.sp,
            color = skin.ink,
            modifier = Modifier.weight(1f)
        )
        if (trailing) {
            Text("⌄", fontSize = 16.sp, color = skin.soft, modifier = Modifier.padding(end = 4.dp))
        }
    }
}

// ------------------------------------------------------------------ أيقونات صغيرة

@Composable
internal fun ScGlyph(size: Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
internal fun ScMini(
    skin: CalcSkin,
    text: String,
    onClick: () -> Unit,
    onLong: (() -> Unit)? = null
) {
    val modifier = Modifier
        .height(24.dp)
        .clip(CircleShape)
        .background(skin.keyNum)
        .border(1.dp, skin.edge, CircleShape)
        .pointerInput(text) {
            detectTapGestures(onTap = { onClick() }, onLongPress = { onLong?.invoke() })
        }
        .padding(horizontal = 8.dp)
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(text, fontSize = 11.sp, color = skin.ink, maxLines = 1)
    }
}

@Composable
internal fun ScMenuItem(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 14.sp, color = C_SKIN_PAPER.ink)
    }
}

/** معاينة صغيرة للمظهر في قايمة الاختيار: الشريط والأزرار وأشكالها. */
@Composable
internal fun ScSkinPreview(
    skin: CalcSkin,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val keyShape = RoundedCornerShape(skin.radius.coerceAtMost(8f).dp)
    Column(
        modifier
            .clip(shape)
            .background(skin.paper)
            .border(if (selected) 2.dp else 1.dp, if (selected) skin.accent else skin.edge, shape)
            .clickable { onClick() }
            .padding(6.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(skin.keyNum, skin.keyOp, skin.keyAc).forEach { c ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(15.dp)
                        .clip(keyShape)
                        .background(c)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf(skin.keyPale, skin.keyDel, skin.keyOp).forEach { c ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(15.dp)
                        .clip(keyShape)
                        .background(c)
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                skin.title,
                fontSize = 10.sp,
                color = skin.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) Text("✓", fontSize = 11.sp, color = skin.accent)
        }
    }
}

@Composable
internal fun ScHamburgerGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val sw = size.width * 0.09f
        for (i in 0..2) {
            val y = size.height * (0.26f + i * 0.24f)
            drawLine(tint, Offset(size.width * 0.12f, y), Offset(size.width * 0.88f, y), sw, StrokeCap.Round)
        }
    }
}

@Composable
internal fun ScDotsGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        for (i in 0..2) {
            drawCircle(tint, size.width * 0.08f, Offset(size.width * 0.5f, size.height * (0.25f + i * 0.25f)))
        }
    }
}

@Composable
internal fun ScPlusGlyph(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val sw = size.width * 0.12f
        drawLine(
            tint,
            Offset(size.width * 0.5f, size.height * 0.15f),
            Offset(size.width * 0.5f, size.height * 0.85f),
            sw,
            StrokeCap.Round
        )
        drawLine(
            tint,
            Offset(size.width * 0.15f, size.height * 0.5f),
            Offset(size.width * 0.85f, size.height * 0.5f),
            sw,
            StrokeCap.Round
        )
    }
}

@Composable
internal fun ScCardGlyph(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.12f, size.height * 0.2f),
            size = Size(size.width * 0.76f, size.height * 0.6f),
            cornerRadius = CornerRadius(size.width * 0.14f, size.width * 0.14f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.1f)
        )
        drawLine(
            tint,
            Offset(size.width * 0.22f, size.height * 0.74f),
            Offset(size.width * 0.78f, size.height * 0.74f),
            size.width * 0.09f,
            StrokeCap.Round
        )
    }
}

@Composable
internal fun ScDocGlyph(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.18f, size.height * 0.12f),
            size = Size(size.width * 0.64f, size.height * 0.76f),
            cornerRadius = CornerRadius(size.width * 0.08f, size.width * 0.08f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.09f)
        )
        for (i in 0..2) {
            val y = size.height * (0.36f + i * 0.16f)
            drawLine(tint, Offset(size.width * 0.3f, y), Offset(size.width * 0.7f, y), size.width * 0.07f)
        }
    }
}

@Composable
internal fun ScImportGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val sw = size.width * 0.1f
        drawLine(tint, Offset(size.width * 0.5f, size.height * 0.12f), Offset(size.width * 0.5f, size.height * 0.62f), sw, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.3f, size.height * 0.44f), Offset(size.width * 0.5f, size.height * 0.64f), sw, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.7f, size.height * 0.44f), Offset(size.width * 0.5f, size.height * 0.64f), sw, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.2f, size.height * 0.84f), Offset(size.width * 0.8f, size.height * 0.84f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun ScSwapGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val sw = size.width * 0.1f
        drawLine(tint, Offset(size.width * 0.16f, size.height * 0.36f), Offset(size.width * 0.84f, size.height * 0.36f), sw, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.68f, size.height * 0.2f), Offset(size.width * 0.86f, size.height * 0.36f), sw, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.16f, size.height * 0.66f), Offset(size.width * 0.84f, size.height * 0.66f), sw, StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.32f, size.height * 0.82f), Offset(size.width * 0.14f, size.height * 0.66f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun ScGearGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        drawCircle(
            tint,
            size.width * 0.24f,
            Offset(size.width * 0.5f, size.height * 0.5f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.11f)
        )
        for (i in 0..5) {
            val a = Math.toRadians(60.0 * i)
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val r1 = size.width * 0.34f
            val r2 = size.width * 0.46f
            drawLine(
                tint,
                Offset((cx + r1 * Math.cos(a)).toFloat(), (cy + r1 * Math.sin(a)).toFloat()),
                Offset((cx + r2 * Math.cos(a)).toFloat(), (cy + r2 * Math.sin(a)).toFloat()),
                size.width * 0.1f,
                StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun ScInfoGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        drawCircle(
            tint,
            size.width * 0.44f,
            Offset(size.width * 0.5f, size.height * 0.5f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.width * 0.09f)
        )
        drawCircle(tint, size.width * 0.055f, Offset(size.width * 0.5f, size.height * 0.34f))
        drawLine(
            tint,
            Offset(size.width * 0.5f, size.height * 0.48f),
            Offset(size.width * 0.5f, size.height * 0.68f),
            size.width * 0.1f,
            StrokeCap.Round
        )
    }
}
