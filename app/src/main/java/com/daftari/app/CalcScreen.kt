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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

// ------------------------------------------------------------------ الشاشة

/**
 * الحاسبة (٥٫١٢): من غير شريط التطبيق العلوي، فالشريط والأزرار واخدين المساحة كلها،
 * وعنوان الورقة فوقه شريطه الخاص، والرجوع لكل الأدوات من ☰ والمنيو.
 */
@Composable
fun CalcPanel(onExitFull: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val st = remember {
        ScState(context, settings, CalcDocs.load(context), CalcDocs.currentId(context))
    }
    val land = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var fontPct by remember { mutableStateOf(CalcStore.fontSize(context)) }
    var textPct by remember { mutableStateOf(CalcStore.textSize(context)) }

    // ٥٫١٥: طول ما الحاسبة مفتوحة، الشاشة بتاخد كل ارتفاعها (الشريط الأسود اللي كان تحت الأزرار)
    DisposableEffect(Unit) {
        UiChrome.calcFullBleed = true
        onDispose { UiChrome.calcFullBleed = false }
    }
    val skin = st.skin
    val focus = LocalFocusManager.current

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "مستند"
                st.importText(name, text)
            }.onFailure { st.toast("مش قادر أقرا الملف") }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val added = ScShare.restore(context, uri)
            if (added > 0) {
                st.docs = CalcDocs.load(context)
                st.curId = CalcDocs.currentId(context).let { id ->
                    if (st.docs.any { it.id == id }) id else (st.docs.firstOrNull()?.id ?: "d1")
                }
                st.toast("اتضاف $added مستند")
            } else {
                st.toast("الملف مفيهوش مستندات")
            }
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.fillMaxSize().background(skin.paper)) {

            Column(Modifier.fillMaxSize()) {

                ScTitleBar(state = st, onBack = onBack)
                if (land) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        ScTape(
                            state = st,
                            modifier = Modifier.weight(1.3f).fillMaxHeight()
                        )
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            ScResult(state = st)
                            ScKeys516(
                                state = st,
                                compact = true,
                                fill = true
                            )
                        }
                    }
                } else {
                    // ٥٫١٩: وضع واحد دايمًا — الشريط من فوق على طول بياخد المساحة الباقية
                    ScTape(state = st, modifier = Modifier.fillMaxWidth().weight(1f))
                    ScResult(state = st)
                    // ٥٫١٦: اللوحة بتاخد المساحة اللي محتاجاها (صفوف متساوية) والشريط بياخد الباقي
                    ScKeys516(
                        state = st,
                        compact = false,
                        fill = true
                    )
                }
            }

            if (st.drawer) {
                Row(Modifier.fillMaxSize()) {
                    ScDrawer(
                        state = st,
                        onImport = { importLauncher.launch(arrayOf("text/*")) },
                        onRestore = { restoreLauncher.launch(arrayOf("*/*")) },
                        onBack = onBack
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Color(0x55000000))
                            .clickable { st.drawer = false }
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------- حوارات

    if (st.renameId.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { st.renameId = "" },
            title = { Text("اسم الورقة") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = st.renameText,
                        textStyle = dirTextStyle(st.renameText),
                        onValueChange = { st.renameText = it.take(30) },
                        label = { Text("اسم قصير") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "دوس مطوّل على اسم الورقة في القايمة يفتح الشاشة دي تاني.",
                        fontSize = 11.sp,
                        color = st.skin.soft
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = st.renameId
                    val name = st.renameText.trim()
                    if (name.isNotBlank()) st.renameDoc(id, name)
                    st.renameId = ""
                }) { Text("حفظ") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val id = st.renameId
                        st.renameId = ""
                        st.deleteDoc(id)
                    }) { Text("امسح الورقة") }
                    TextButton(onClick = { st.renameId = "" }) { Text("إلغاء") }
                }
            }
        )
    }

    if (st.labelFor >= 0 && st.labelFor < st.doc.lines.size) {
        val line = st.doc.lines[st.labelFor]
        AlertDialog(
            onDismissRequest = { st.labelFor = -1 },
            title = { Text("نص السطر") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(line.op + " " + cPrettyText(line.text), fontSize = 18.sp, color = st.skin.ink)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = st.labelText,
                        textStyle = dirTextStyle(st.labelText),
                        onValueChange = { st.labelText = it },
                        label = { Text("أي كلام يظهر جنب الرقم — مفتوح بلا حد") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val i = st.labelFor
                    val lines = st.doc.lines
                    if (i in lines.indices) {
                        val next = ArrayList(lines)
                        next[i] = next[i].copy(label = st.labelText.trim())
                        st.save(next)
                    }
                    st.labelFor = -1
                }) { Text("حفظ") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val i = st.labelFor
                        val lines = st.doc.lines
                        if (i in lines.indices) st.save(lines.filterIndexed { idx, _ -> idx != i })
                        st.labelFor = -1
                    }) { Text("حذف السطر") }
                    TextButton(onClick = { st.labelFor = -1 }) { Text("إلغاء") }
                }
            }
        )
    }

    if (st.menu) {
        // ٥٫١٥: قايمة ⋮ بقت كارت ملوّن بمظهر الحاسبة نفسها (مش لوحة غامقة بنص غامق)
        val skin = st.skin
        Dialog(
            onDismissRequest = { st.menu = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .shadow(14.dp, RoundedCornerShape(18.dp), clip = false)
                        .clip(RoundedCornerShape(18.dp))
                        .background(skin.keyNum)
                        .border(1.dp, skin.edge, RoundedCornerShape(18.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp)
                ) {
                    Text(
                        st.doc.name,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    HorizontalDivider(color = skin.rule, thickness = 1.dp)
                    ScMenuRow(st, "نسخ الناتج") {
                        Exporter.copy(context, Calc.format(st.total()))
                        st.menu = false
                        st.toast("اتنسخ الناتج")
                    }
                    ScMenuRow(st, "نسخ الشريط كله") {
                        Exporter.copy(context, ScShare.asText(st.doc, st.view()))
                        st.menu = false
                        st.toast("اتنسخ الشريط")
                    }
                    ScMenuRow(st, "مشاركة كنص (.txt)") {
                        st.menu = false
                        ScShare.text(context, st.doc, st.view())
                    }
                    ScMenuRow(st, "مشاركة كصورة") {
                        st.menu = false
                        ScShare.image(context, st.doc, st.view(), st.skin)
                    }
                    ScMenuRow(st, "المستندات") {
                        st.menu = false
                        st.drawer = true
                    }
                    ScMenuRow(st, "المظهر وإعدادات الحاسبة") {
                        st.menu = false
                        st.settingsDlg = true
                    }
                    ScMenuRow(st, "امسح الشريط") {
                        st.menu = false
                        st.pressAc()
                    }
                    if (onBack != null) {
                        ScMenuRow(st, "◀ رجوع لكل الأدوات") {
                            st.menu = false
                            onBack()
                        }
                    }
                }
            }
        }
    }

    if (st.settingsDlg) {
        AlertDialog(
            onDismissRequest = { st.settingsDlg = false },
            title = { Text("إعدادات الحاسبة") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("المظهر", fontSize = 12.sp, color = st.skin.soft)
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val rows = C_SKINS.chunked(2)
                        for (row in rows) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (s in row) {
                                    ScSkinPreview(
                                        skin = s,
                                        selected = st.skinId == s.id,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        st.tap()
                                        st.skinId = s.id
                                        CalcStore.setSkin(context, s.id)
                                    }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("وضع اللوحة", fontSize = 12.sp, color = st.skin.soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = st.mode == "K1",
                            onClick = {
                                st.mode = "K1"
                                CalcStore.setMode(context, "K1")
                            },
                            label = { Text("بسيطة K1", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = st.mode == "K2",
                            onClick = {
                                st.mode = "K2"
                                CalcStore.setMode(context, "K2")
                            },
                            label = { Text("متقدمة K2", fontSize = 11.sp) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("حجم خط الحاسبة", fontSize = 12.sp, color = st.skin.soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((pct, lbl) in listOf(100 to "عادي", 115 to "كبير", 130 to "أكبر", 145 to "ضخم")) {
                            FilterChip(
                                selected = fontPct == pct,
                                onClick = {
                                    fontPct = pct
                                    CalcStore.setFontSize(context, pct)
                                },
                                label = { Text(lbl, fontSize = 11.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("حجم خط الكتابة العربية (الكلام جنب الأرقام)", fontSize = 12.sp, color = st.skin.soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((pct, lbl) in listOf(100 to "عادي", 140 to "كبير", 170 to "أكبر", 200 to "ضخم")) {
                            FilterChip(
                                selected = textPct == pct,
                                onClick = {
                                    textPct = pct
                                    CalcStore.setTextSize(context, pct)
                                },
                                label = { Text(lbl, fontSize = 11.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("قوة صوت الأزرار", fontSize = 12.sp, color = st.skin.soft)
                    Slider(
                        value = st.gain,
                        onValueChange = {
                            st.gain = it
                            CalcStore.setGain(context, it)
                        },
                        valueRange = 0f..1.5f
                    )
                    Text(
                        if (st.gain < 0.04f) "مقفول" else ((st.gain * 100).toInt()).toString() + "٪",
                        fontSize = 11.sp,
                        color = st.skin.ink
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("نغمة الأزرار — دوس على أي واحدة تسمعها", fontSize = 12.sp, color = st.skin.soft)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CalcSound.names.forEachIndexed { i, name ->
                            val on = st.soundSet == i
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (on) st.skin.keyOp else Color.Transparent)
                                    .clickable {
                                        st.soundSet = i
                                        CalcStore.setSound(context, i)
                                        CalcSound.play(i, st.gain)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("▶", fontSize = 11.sp, color = st.skin.accent)
                                Spacer(Modifier.width(8.dp))
                                Text(name, fontSize = 12.sp, color = st.skin.ink, modifier = Modifier.weight(1f))
                                if (on) Text("✓", fontSize = 13.sp, color = st.skin.accent)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { st.settingsDlg = false }) { Text("تم") } }
        )
    }

    if (st.aboutDlg) {
        AlertDialog(
            onDismissRequest = { st.aboutDlg = false },
            title = { Text("عن الحاسبة") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "دفتري — الحاسبة ٥٫٢٠",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = st.skin.ink
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "زرار = بعمليتين: أول دوسة بتحسب وتثبّت الناتج، والدوسة التانية بعد الناتج بتنزل سطر " +
                            "جديد بعملية مستقلة. أي عملية (+ × − ÷) بعد الناتج بتكمل عليه. النص التاني من الزرار (↵) " +
                            "أو الضغط المطوّل عليه بينزل سطر جديد على طول. المجموع الجزئي بيتكتب لما العملية تخلص بس، " +
                            "مش بعد كل سطر.",
                        fontSize = 12.sp,
                        color = st.skin.soft
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "المستندات: كل ورقة ليها شريطها وذاكرتها. زرار ☰ أو اسم الورقة فوق بيفتح القايمة " +
                            "(وفيها الرجوع لكل الأدوات)، والضغط المطوّل على الاسم يعيد التسمية. «+» بيعمل ورقة جديدة.",
                        fontSize = 12.sp,
                        color = st.skin.soft
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "الشريط بيبدأ من فوق خالص، والأرقام على الشمال بعد علامة العملية. " +
                            "النتيجة الحية في سطر ثابت فوق الأزرار. زرار الكارت تحت الشريط بيطويه.",
                        fontSize = 12.sp,
                        color = st.skin.soft
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "المشاركة: من ⋮ ← مشاركة كنص أو كصورة، وبتروح لواتساب وغيره.",
                        fontSize = 12.sp,
                        color = st.skin.soft
                    )
                }
            },
            confirmButton = { TextButton(onClick = { st.aboutDlg = false }) { Text("تم") } }
        )
    }

    if (st.backupDlg) {
        val skin = st.skin
        Dialog(
            onDismissRequest = { st.backupDlg = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .shadow(14.dp, RoundedCornerShape(18.dp), clip = false)
                        .clip(RoundedCornerShape(18.dp))
                        .background(skin.keyNum)
                        .border(1.dp, skin.edge, RoundedCornerShape(18.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp)
                ) {
                    Text(
                        "نسخ واسترجاع",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.soft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    HorizontalDivider(color = skin.rule, thickness = 1.dp)
                    ScMenuRow(st, "انسخ كل المستندات (ملف)") {
                        st.backupDlg = false
                        ScShare.backup(context, st.docs)
                    }
                    ScMenuRow(st, "استرجع من ملف") {
                        st.backupDlg = false
                        restoreLauncher.launch(arrayOf("*/*"))
                    }
                    Text(
                        "الاسترجاع بيقرا الملف اللي اتصدّر من هنا وبيضيف المستندات اللي جواه، " +
                            "من غير ما يمسح اللي عندك.",
                        fontSize = 11.sp,
                        color = skin.soft,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    LaunchedEffect(st.kbMode) {
        if (!st.kbMode) runCatching { focus.clearFocus() }
    }
}

/** سطر واحد في قايمة ⋮ — بلون المظهر الحالي عشان يبان في كل المظاهر. */
@Composable
internal fun ScMenuRow(state: ScState, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = state.skin.ink)
    }
}

// ------------------------------------------------------------------ عنوان الورقة

@Composable
internal fun ScTitleBar(state: ScState, onBack: (() -> Unit)?) {
    val skin = state.skin
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(skin.paper)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ScGlyph(size = 34.dp, onClick = {
            state.tap()
            state.drawer = true
        }) { ScHamburgerGlyph(skin.ink) }

        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(state.doc.name) {
                    detectTapGestures(
                        onTap = {
                            state.tap()
                            state.drawer = true
                        },
                        onLongPress = {
                            state.renameId = state.doc.id
                            state.renameText = state.doc.name
                        }
                    )
                },
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                state.doc.name,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = skin.ink,
                maxLines = 1,
                modifier = Modifier.padding(end = 8.dp)
            )
        }

        ScGlyph(size = 34.dp, onClick = {
            state.tap()
            state.menu = true
        }) { ScDotsGlyph(skin.ink) }
    }
    HorizontalDivider(color = skin.rule, thickness = 1.dp)
}
