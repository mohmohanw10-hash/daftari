package com.daftari.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** أداة في شبكة الأدوات. */
data class ToolEntry(val key: String, val label: String, val emoji: String, val hint: String)

/**
 * بيت الأدوات: شبكة واحدة مرتبة بالأهمية والاستخدام.
 * المثبّتة الأول (بترتيب تثبيت المستخدم)، وبعدين الأكثر استخدام، وبعدين ترتيب الأهمية الافتراضي.
 * دوس ☆ على أي أداة تثبّتها في المقدمة.
 */
@Composable
fun ToolsHomeTab(initialSub: String, linkTick: Int = 0) {

    val context = LocalContext.current
    val hostActivity = context as? android.app.Activity
    var open by remember { mutableStateOf(if (initialSub.isBlank()) "" else initialSub) }
    var pins by remember { mutableStateOf(ExtraPrefs.pinnedTools(context)) }
    var q by remember { mutableStateOf("") }
    var searchSeed by remember { mutableStateOf("") }
    var linksSeed by remember { mutableStateOf<String?>(null) }
    var linksNonce by remember { mutableIntStateOf(0) }

    // ٥٫٤٧: إغلاق «حافظة النصوص» — لو اتفتحت من فقاعة الحافظة نفسها نخرج للتطبيق اللي كان عليها بضغطة واحدة
    fun closeCurrent(): Boolean {
        if (open == "clipboard" && ClipBubbleNav.fromBubble) {
            ClipBubbleNav.fromBubble = false
            hostActivity?.finish()
            return true
        }
        return false
    }

    // ٥٫٤٧: الفقاعة تعرف إن الشاشة دي مفتوحة قدامها عشان الضغطة التانية تقفلها (تبديل)
    DisposableEffect(open) {
        if (open == "clipboard") {
            ClipBubbleService.onScreen = true
            ClipBubbleService.closeAction = {
                if (!closeCurrent()) open = ""
            }
        }
        onDispose {
            if (open == "clipboard") {
                ClipBubbleService.onScreen = false
                ClipBubbleService.closeAction = null
            }
        }
    }

    // ٥٫٢٠: لو التطبيق فتح على أداة معيّنة من برّه (فقاعة/بحث/ويدجت) والتبويب مفتوح على الأدوات، نفتحها
    LaunchedEffect(initialSub, linkTick) {
        if (initialSub.isNotBlank()) open = initialSub
        val pending = LinkBridge.pending
        if (!pending.isNullOrBlank()) {
            linksSeed = pending
            linksNonce++
            open = "links"
            LinkBridge.take()
        }
        if (!AccountsBridge.pendingAccount.isNullOrBlank()) {
            open = "accounts"
        }
    }

    val use = remember { ExtraPrefs.toolUse(context).toMap() }

    val groups: List<Pair<String, List<ToolEntry>>> = listOf(
        "جديد في ٥٫٤١" to listOf(
            ToolEntry("clipboard", "حافظة النصوص", "📋", "كل النصوص المنسوخة في ملف واحد بالترتيب — ضغطة نسخ وتثبيت وبحث")
        ),
        "جديد في ٥٫٣٦" to listOf(
            ToolEntry("imagespdf", "PDF من صور", "📄", "صور ← ملف PDF واحد: إنشاء وحفظ أو مشاركة")
        ),
        "جديد في ٥٫٣٤" to listOf(
            ToolEntry("calcnote", "حاسبة الملاحظات", "🧾", "ورقات متعددة بأسماء + دمج الورقات — سطور عمليات ونتايج ومجموع")
        ),
        "جديد في ٥٫٣٢" to listOf(
            ToolEntry("accounts", "الحسابات", "🧾", "حسابات وعدّادات بأي أسماء — المسحوبات والأيام"),
            ToolEntry("myfiles", "ملفاتي", "📁", "ملفات اتحفظت من واتساب: بحث وفتح ومشاركة وقراءة")
        ),
        "جديد في ٥٫٢٦" to listOf(
            ToolEntry("links", "روابطي", "🔗", "روابط محفوظة، بحث، وقارئ"),
            ToolEntry("reader", "وضع القراءة", "📖", "قارئ الروابط: تحديد وترجمة ونسخ الكل")
        ),
        "جديد في ٥٫٢٣" to listOf(
            ToolEntry("tasks", "مهامي", "☑", "قائمة تحقّق، ملاحظة لكل مهمة، واسترجاع اللي خلص")
        ),
        "جديد في ٥٫٢٢" to listOf(
            ToolEntry("today", "لوحة اليوم", "📋", "ملخص النهاردة وتذكيراتك"),
            ToolEntry("oldstuff", "حاجات قديمة", "🗄", "احتفظ أو أرشف أو امسح")
        ),
        "جديد في ٥٫٢٠" to listOf(
            ToolEntry("quickcontacts", "جهات اتصال سريعة", "📞", "اسم ورقم، اتصال وواتساب وويدجت")
        ),
        "جديد في ٥٫١٨" to listOf(
            ToolEntry("pricelist", "قائمة أسعار", "🏷", "أسعار وأرباح وبحث وتصدير")
        ),
        "جديد في ٥٫٩" to listOf(
            ToolEntry("vault", "الخزنة السرية", "🔒", "ملاحظات مخفية بالبصمة أو قفل الجهاز")
        ),
        "جديد في ٥٫٨" to listOf(
            ToolEntry("pdfreader", "قارئ PDF", "📕", "قراءة وتحديد وتظليل وأدوات")
        ),
        "جديد في ٥٫٦" to listOf(
            ToolEntry("searchall", "بحث في كل حاجة", "🔍", "ملاحظات وتفريغات وصور وملفات"),
            ToolEntry("calendar56", "تقويم الشهر", "🗓", "ملاحظات وتسجيلات وتذكيرات وصلوات")
        ),
        "جديد في ٥٫٢" to listOf(
            ToolEntry("backup", "نسخة كاملة", "🗂", "كل حاجة في ZIP واحد"),
            ToolEntry("exportmulti", "تصدير كذا ملاحظة", "📤", "Word أو PDF واحد"),
            ToolEntry("bubble", "إعدادات الفقاعة", "🫧", "فقاعة المايك والعائمة")
        ),
        "مساعدة" to listOf(
            ToolEntry("guide", "دليل الاستخدام", "📘", "شرح كل حاجة في دفتري في مكان واحد")
        ),
        "أساسيات" to listOf(
            ToolEntry("calc", "الحاسبة", "🧮", "كاشير، ذاكرة، عمليات"),
            ToolEntry("scan", "الماسح", "📷", "مستندات و PDF"),
            ToolEntry("timer", "مؤقت", "⏱", "عدّاد تنازلي"),
            ToolEntry("stopwatch", "ساعة إيقاف", "⏲", "لفات وتوقيت"),
            ToolEntry("alarms", "منبهات", "⏰", "منبهات يومية"),
            ToolEntry("pomodoro", "بومودورو", "🍅", "تركيز وراحات"),
            ToolEntry("qibla", "القبلة", "🧭", "اتجاه القبلة")
        ),
        "حسابات" to listOf(
            ToolEntry("convert", "تحويل وحدات وعملات", "🔁", "طول، وزن، حرارة، عملة"),
            ToolEntry("zakat", "حاسبة الزكاة", "🕌", "نصاب و٢٫٥٪"),
            ToolEntry("stats", "إحصائيات", "📊", "أرقامك وضغط الصور")
        ),
        "مواعيد" to listOf(
            ToolEntry("habits", "العادات اليومية", "✅", "سلسلة وأسبوع"),
            ToolEntry("adhkar", "أذكار الصباح والمساء", "📿", "عدّاد وتذكير"),
            ToolEntry("place", "تنبيه عند مكان", "📍", "إشعار لما توصل")
        ),
        "ملفات" to listOf(
            ToolEntry("pdfsign", "توقيع على PDF", "✍️", "امضي صفحة"),
            ToolEntry("audioexport", "تحويل التسجيلات", "🎧", "WAV من m4a")
        )
    )

    val allTools: List<ToolEntry> = groups.flatMap { it.second }

    val ordered: List<ToolEntry> = allTools.sortedWith(
        compareBy<ToolEntry>(
            { e -> pins.indexOf(e.key).let { i -> if (i < 0) Int.MAX_VALUE else i } },
            { e -> -(use[e.key] ?: 0) },
            { e -> allTools.indexOf(e) }
        )
    )

    fun titleOf(key: String): String {
        for ((_, items) in groups) {
            items.firstOrNull { it.key == key }?.let { return it.label }
        }
        return toolLabel(key)
    }

    if (open.isBlank()) {
        val shown = if (q.isBlank()) ordered else ordered.filter { e ->
            e.label.contains(q.trim()) || e.hint.contains(q.trim())
        }
        val recents = ordered.filter { !pins.contains(it.key) && (use[it.key] ?: 0) > 0 }.take(4)
        val rows = shown.chunked(2)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                OutlinedTextField(
                    value = q,
                    textStyle = dirTextStyle(q),
                    onValueChange = { q = it },
                    label = { Text("دوّر على أداة") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
            }
            if (q.isBlank() && recents.isNotEmpty()) {
                item {
                    Text(
                        "آخر اللي فتحتهم",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (e in recents) {
                            Box(
                                Modifier
                                    .background(
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        RoundedCornerShape(20.dp)
                                    )
                                    .clickable {
                                        ExtraPrefs.bumpTool(context, e.key)
                                        open = e.key
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(e.emoji + " " + e.label, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    "مرتّبة بالأهم والأكثر استخدام • دوس ☆ تثبّت الأداة في المقدمة",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            items(rows.size) { ri ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (tool in rows[ri]) {
                        ToolTile(
                            tool = tool,
                            pinned = pins.contains(tool.key),
                            modifier = Modifier.weight(1f),
                            onOpen = {
                                ExtraPrefs.bumpTool(context, tool.key)
                                open = tool.key
                            },
                            onPin = { pins = ExtraPrefs.togglePinTool(context, tool.key) }
                        )
                    }
                    if (rows[ri].size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        return
    }

    BackHandler(enabled = open.isNotBlank()) { if (!closeCurrent()) open = "" }

    // الحاسبة (5.12): مفيش شريط علوي للتطبيق جوّها — الرجوع من ☰ جوّه الشاشة
    val bareCalc = open == "calc"
    Column(Modifier.fillMaxSize()) {
        if (!bareCalc) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { if (!closeCurrent()) open = "" }) { Text("◀ كل الأدوات") }
                Text(
                    titleOf(open),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    pins = ExtraPrefs.togglePinTool(context, open)
                }) { Text(if (pins.contains(open)) "📌" else "☆") }
            }
        }
        Box(Modifier.weight(1f)) {
            when (open) {
                "today" -> TodayDashboardPane(
                    onOpenNote = { id -> V522Nav.openDoc(context, id) },
                    onNewNote = { V522Nav.newNote(context) },
                    onRecord = { V522Nav.record(context) },
                    onClose = { open = "" }
                )
                "oldstuff" -> OldStuffPane(
                    onClose = { open = "" },
                    onOpenNote = { id -> V522Nav.openDoc(context, id) }
                )
                "tasks" -> NoteTasksScreen(
                    onClose = { open = "" },
                    onOpenNote = { id -> V522Nav.openDoc(context, id) }
                )
                "quickcontacts" -> key(linkTick) { QuickContactsPane(onClose = { open = "" }) }
                "calcnote" -> Cn535Pane(onClose = { open = "" })
                "imagespdf" -> ImagesToPdfScreen(onClose = { open = "" })
                "clipboard" -> ClipboardPane(onClose = { if (!closeCurrent()) open = "" })
                "pricelist" -> PriceListPane(onClose = { open = "" })
                "pomodoro" -> PomodoroPane()
                "convert" -> ConverterPane()
                "zakat" -> ZakatPane()
                "habits" -> HabitsPane()
                "stats" -> StatsPane()
                "adhkar" -> AdhkarPane()
                "pdfsign" -> PdfSignPane()
                "place" -> PlacePane()
                "audioexport" -> AudioExportPane()
                "backup" -> BackupPane(onClose = { open = "" })
                "exportmulti" -> MultiExportPane(onClose = { open = "" })
                "bubble" -> BubbleSettingsPane(onClose = { open = "" })
                "searchall" -> V56SearchPane(initialQuery = searchSeed, onClose = { open = "" })
                "calendar56" -> V56CalendarPane(onClose = { open = "" })
                "guide", "help52", "help56", "help58", "help59" -> GuideScreen(onClose = { open = "" })
                "vault" -> VaultPane(onClose = { open = "" })
                "pdfreader" -> PdfReaderPane(
                    initialUri = PdfBridge.take(),
                    onOpenSearch = { text ->
                        searchSeed = text
                        open = "searchall"
                    },
                    onClose = { open = "" }
                )
                "calc" -> CalcPanel(onBack = { open = "" })
                "links" -> key(linksNonce) {
                    LinksPane(
                        initialUrl = linksSeed,
                        onClose = { open = "" }
                    )
                }
                "reader" -> LinkReaderToolPane(onClose = { open = "" })
                "accounts" -> AccountsPane(onClose = { open = "" })
                "myfiles" -> MyFilesPane(onClose = { open = "" })
                else -> ToolsTab(open)
            }
        }
    }

    LaunchedEffect(open) {
        if (open == "adhkar") ExtraPrefs.bumpTool(context, "adhkar")
    }
}

@Composable
private fun ToolTile(
    tool: ToolEntry,
    pinned: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onPin: () -> Unit
) {
    Box(
        modifier
            .background(
                MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(14.dp)
            )
            .clickable { onOpen() }
            .padding(12.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tool.emoji, fontSize = 22.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    if (pinned) "📌" else "☆",
                    fontSize = 16.sp,
                    color = if (pinned) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable { onPin() }
                        .padding(4.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(tool.label, style = MaterialTheme.typography.bodyMedium)
            Text(
                tool.hint,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp
            )
        }
    }
}
