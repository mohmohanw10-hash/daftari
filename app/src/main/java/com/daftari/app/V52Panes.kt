package com.daftari.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * إضافات ٥٫٢:
 * - زر «نسخة كاملة» جوه الإعدادات.
 * - إعدادات الفقاعة العائمة (فقاعة المايك وغيرها).
 * - تصدير أكتر من ملاحظة في ملف Word أو PDF واحد.
 */
private fun bubblePrefs(ctx: Context) =
    ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

private fun toast(ctx: Context, msg: String) {
    runCatching { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
}

/** زر صغير مدوّر بشكل حبّة. */
@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(22.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimary
        )
    }
}

/** رأس صفحة بكارت زرار رجوع. */
@Composable
private fun PaneHeader(title: String, onClose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onClose) { Text("✕") }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

// ------------------------------------------------------------------ الإعدادات

/** الإعدادات زي ما هي، ومعاها زر «نسخة كاملة» ثابت تحت. */
@Composable
fun SettingsTabV52(onClose: () -> Unit, onOpenTab: (String) -> Unit = {}) {
    var showBackup by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        SettingsTab(onClose = onClose, onOpenTab = onOpenTab)
        if (!showBackup) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.Start
            ) {
                PillButton("🗂 نسخة كاملة") { showBackup = true }
            }
        }
    }
    if (showBackup) {
        Surface(Modifier.fillMaxSize()) {
            BackupPane(onClose = { showBackup = false })
        }
    }
}

// ------------------------------------------------------------ إعدادات الفقاعة

/** إعدادات الفقاعة العائمة وفقاعة المايك. */
@Composable
fun BubbleSettingsPane(onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { bubblePrefs(context) }
    var micOn by remember { mutableStateOf(prefs.getBoolean("mic_bubble", true)) }
    var bubbleOn by remember { mutableStateOf(prefs.getBoolean("bubble", false)) }
    var canDraw by remember { mutableStateOf(BubbleService.canDraw(context)) }

    fun applyMic(on: Boolean) {
        micOn = on
        runCatching { prefs.edit().putBoolean("mic_bubble", on).apply() }
        if (bubbleOn) runCatching { BubbleService.restart(context) }
    }

    fun applyBubble(on: Boolean) {
        bubbleOn = on
        runCatching { prefs.edit().putBoolean("bubble", on).apply() }
        runCatching {
            if (on) BubbleService.start(context) else BubbleService.stop(context)
        }
        canDraw = BubbleService.canDraw(context)
    }

    Column(Modifier.fillMaxSize()) {
        PaneHeader("الفقاعة العائمة", onClose)
        ExtraScroll {
            ExtraSection("فقاعة المايك") {
                ExtraToggle(
                    label = "فقاعة المايك للتسجيل السريع",
                    description = "فقاعة صغيرة جانب الفقاعة الأساسية: دوسة تبدأ التسجيل ودوسة توقّف وتحفظ في المسجل.",
                    checked = micOn,
                    onChange = { applyMic(it) }
                )
                ExtraToggle(
                    label = "الفقاعة الأساسية فوق التطبيقات",
                    description = "بتفضل عائمة وأنت بره دفتري.",
                    checked = bubbleOn,
                    onChange = { applyBubble(it) }
                )
                if (!canDraw) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "محتاج صلاحية «العرض فوق التطبيقات التانية» عشان الفقاعة تظهر.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + context.packageName)
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }) { Text("فتح صلاحية العرض فوق التطبيقات") }
                }
                ExtraNote("نفس مفتاح فقاعة المايك موجود كمان في منيو الفقاعة نفسها.")
            }
            ExtraSection("الأذان") {
                ExtraNote(
                    "توجيه الأذان على البلوتوث والصامت التلقائي وقت الأذان موجودين في الإعدادات ← قسم الصلاة والأذان."
                )
            }
        }
    }
}

// ------------------------------------------------------ تصدير أكتر من ملاحظة

/** تحديد أكتر من ملاحظة وتصديرهم في ملف Word أو PDF واحد بالترتيب. */
@Composable
fun MultiExportPane(onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        docs = withContext(Dispatchers.IO) { Documents.list(context) }
        loading = false
    }

    fun buildMerged(): Doc {
        val chosen = docs.filter { picked.contains(it.id) }
        val blocks = ArrayList<Block>()
        chosen.forEachIndexed { i, d ->
            val title = d.displayTitle.trim().ifBlank { "ملاحظة " + (i + 1) }
            blocks.add(Block(type = BlockType.HEADING, spans = listOf(Span(title))))
            for (b in d.blocks) blocks.add(b)
            if (i < chosen.lastIndex) {
                blocks.add(Block(spans = listOf(Span("ــــــــــــ"))))
            }
        }
        if (blocks.isEmpty()) blocks.add(Block())
        return Doc(title = "تصدير " + chosen.size + " ملاحظة", blocks = blocks)
    }

    fun export(kind: String) {
        if (picked.isEmpty()) {
            toast(context, "اختار ملاحظة واحدة على الأقل")
            return
        }
        scope.launch {
            val doc = buildMerged()
            val file: File? = withContext(Dispatchers.IO) {
                runCatching {
                    if (kind == "pdf") Exporter.pdf(context, doc) else Exporter.docx(context, doc)
                }.getOrNull()
            }
            if (file == null) {
                toast(context, "التصدير ما نجحش، جرّب تاني")
            } else {
                val mime = if (kind == "pdf") Exporter.PDF_MIME else Exporter.DOCX_MIME
                runCatching { Exporter.shareFile(context, file, mime, "مشاركة الملف") }
            }
        }
    }

    BackHandler { onClose() }

    Column(Modifier.fillMaxSize()) {
        PaneHeader("تصدير أكتر من ملاحظة", onClose)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "متحدد " + picked.size + " من " + docs.size,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                picked = if (picked.size == docs.size) emptySet() else docs.map { it.id }.toSet()
            }) { Text(if (picked.size == docs.size) "إلغاء التحديد" else "تحديد الكل") }
        }
        if (loading) {
            Text("بفتح الملاحظات…", Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(docs, key = { it.id }) { d ->
                val on = picked.contains(d.id)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            picked = if (on) picked - d.id else picked + d.id
                        }
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = on, onCheckedChange = { c ->
                        picked = if (c) picked + d.id else picked - d.id
                    })
                    Column(Modifier.weight(1f)) {
                        Text(
                            d.displayTitle.trim().ifBlank { "بدون عنوان" },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            Tools.stamp(d.updatedAt),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (d.pinned) Text("📌")
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { export("docx") }, modifier = Modifier.weight(1f)) { Text("Word واحد") }
            Button(onClick = { export("pdf") }, modifier = Modifier.weight(1f)) { Text("PDF واحد") }
        }
        ExtraNote("الملف بيطلع بالترتيب اللي في القائمة، وكل ملاحظة بعنوانها وبكل صورها.")
    }
}

// ------------------------------------------------------------- النسخة الكاملة

/** نسخة ZIP واحدة فيها كل حاجة، مع الاسترجاع على تليفون جديد. */
@Composable
fun BackupPane(onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf(0) }
    var photos by remember { mutableStateOf(0) }
    var audioCount by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val all = Documents.all(context)
            notes = all.size
        }
        photos = withContext(Dispatchers.IO) {
            runCatching { Images.dir(context).listFiles()?.count { it.isFile } ?: 0 }.getOrDefault(0)
        }
        audioCount = withContext(Dispatchers.IO) {
            runCatching { Recordings.dir(context).listFiles()?.count { it.isFile } ?: 0 }.getOrDefault(0)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { Backup.export(context, uri) }
            busy = false
            toast(
                context,
                if (n > 0) "اتحفظت النسخة — $n ملاحظة جوه الملف" else "الحفظ ما نجحش، جرّب مكان تاني"
            )
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { Backup.restore(context, uri) }
            busy = false
            toast(context, if (n > 0) "اترجعت $n ملاحظة — افتح القائمة من جديد" else "الملف مش مقروء")
        }
    }

    BackHandler { onClose() }

    Column(Modifier.fillMaxSize()) {
        PaneHeader("نسخة كاملة", onClose)
        ExtraScroll {
            ExtraSection("الملف فيه إيه") {
                ExtraResult("ملاحظات", "$notes")
                ExtraResult("صور", "$photos")
                ExtraResult("تسجيلات صوتية", "$audioCount")
                ExtraNote("ومعاهم ملفات PDF المرفقة، وقوائم التسوق، وكل الإعدادات.")
            }
            ExtraSection("حفظ النسخة") {
                Text(
                    "ملف ZIP واحد — احفظه في درايف أو على الموبايل أو ابعته لنفسك على واتساب.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { saveLauncher.launch(Backup.suggestedName()) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("حفظ نسخة كاملة") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        busy = true
                        scope.launch {
                            val f = withContext(Dispatchers.IO) { Backup.exportToCache(context) }
                            busy = false
                            if (f == null) {
                                toast(context, "ما قدرتش أعمل الملف")
                            } else {
                                runCatching { Exporter.shareFile(context, f, "application/zip", "مشاركة النسخة") }
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("مشاركة الملف (واتساب/درايف)") }
            }
            ExtraSection("الاسترجاع على تليفون جديد") {
                Text(
                    "نصّب دفتري على التليفون الجديد، افتح الشاشة دي، واختار الاسترجاع. every حاجة بترجع زي ما كانت: الملاحظات، الصور، التسجيلات، والقوائم والإعدادات.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("استرجاع من ملف نسخة") }
                ExtraNote("الاسترجاع بيكتب فوق الملفات اللي بنفس الاسم، فالأحسن تعمله على جهاز جديد أو بعد نسخة.")
            }
        }
    }
}
