package com.daftari.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** إشارات من خارج الشاشة: ملاحظة جديدة، فتح ملاحظة، تسجيل فوري. */
class UiSignals {
    var note by mutableIntStateOf(0)
    var openDoc by mutableStateOf<String?>(null)
    var openDocSignal by mutableIntStateOf(0)
    var record by mutableIntStateOf(0)
    var quick by mutableIntStateOf(0)
    var tasks by mutableIntStateOf(0)
    /** ٥٫١٧: معرّف ملاحظة يتعلّق بيها التسجيل الجاي (ويدجت الملاحظة). */
    var attachNote by mutableStateOf<String?>(null)
    /** ٥٫١٨: فتح المفكرة اليومية من إشعار الأدوات. */
    var journal by mutableIntStateOf(0)
    /** ٥٫٤٩: فتح شاشة تذكيرات الملاحظات (اختصار الضغط المطوّل على أيقونة التطبيق). */
    var reminders by mutableIntStateOf(0)
    /** ٥٫٢٦: رابط جديد اتفتح في وضع القراءة (من مشاركة/فتح بـ/ملاحظة). */
    var linkTick by mutableIntStateOf(0)
    /** ٥٫٣٦: فتح تسجيل معيّن في المسجّل (من زر صغير في الملاحظة). */
    var openRecording by mutableStateOf<String?>(null)
    var openRecordingSignal by mutableIntStateOf(0)

    fun requestOpenRecording(path: String) {
        openRecording = path
        openRecordingSignal++
    }

    fun requestJournal() {
        journal++
    }

    fun requestQuickCapture() {
        quick++
    }

    fun requestNewNote() {
        note++
    }

    fun requestTasks() {
        tasks++
    }

    fun requestReminders() {
        reminders++
    }

    fun requestOpenDoc(id: String) {
        openDoc = id
        openDocSignal++
    }
}

/** وضع ملء الشاشة (بيستخدمه وضع القارئ) — بيخفّي شرايط التطبيق. */
object UiChrome {
    var immersive by mutableStateOf(false)
    /** ٥٫١٥: شاشة الحاسبة بتملأ الشاشة لآخرها — من غير الهامش اللي بيتساب للفقاعة العائمة. */
    var calcFullBleed by mutableStateOf(false)
}

class MainActivity : ComponentActivity() {

    private lateinit var settings: Settings

    private var tab by mutableStateOf(TAB_EDITOR)
    private var sub by mutableStateOf<String?>(null)
    private var settingsOpen by mutableStateOf(false)
    private val signals = UiSignals()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // سجل الانهيارات: أي استثناء غير متوقع يتكتب في ملف، ويظهر أول ما نفتح تاني
        CrashLog.install(this)
        settings = Settings(this)
        askNotifications()
        // ٥٫٢١: إعادة جدولة كل المنبهات والتذكيرات والأذان وتنبيهات الأماكن وتاريخ الملاحظة بعد أي فتح للتطبيق
        ReminderCheck.rescheduleAll(this)
        runCatching { IconShortcuts.publish(this) }
        if (savedInstanceState == null) {
            tab = if (settings.openOnToday) TAB_TODAY else settings.defaultTab
        }
        // أي تبويب مش معروف (قيمة قديمة في الإعدادات مثلًا) يرجع للمحرر بدل ما يفتح شاشة غلط
        if (tabOptions.none { it.first == tab }) tab = TAB_EDITOR
        applyIntent(intent)
        setContent {
            DaftariRoot(
                settings = settings,
                tab = tab,
                sub = sub,
                signals = signals,
                settingsOpen = settingsOpen,
                onTab = {
                    tab = it
                    sub = null
                    settingsOpen = false
                    ClipBubbleNav.fromBubble = false
                },
                onOpenSettings = { settingsOpen = true },
                onCloseSettings = { settingsOpen = false }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    /** 5.29: أول ما التطبيق يظهر (أول مرة أو رجوع من الخلفية) الفقاعة تتأكد إنها ظاهرة. */
    override fun onResume() {
        super.onResume()
        visibleNow = true
        runCatching { BubbleService.onAppOpened(this) }
        // ٥٫٤١: الحفظ التلقائي من الحافظة أول ما دفتري تتفتح (أندرويد ١٠+ بيمنع القراءة في الخلفية)
        runCatching {
            if (ClipPrefs.autoSave(this)) {
                val clipText = ClipStore.readClipboard(this)
                if (!clipText.isNullOrBlank()) {
                    Thread { runCatching { ClipStore.autoCapture(applicationContext, clipText) } }.start()
                }
            }
        }
    }

    override fun onPause() {
        visibleNow = false
        super.onPause()
    }

    /** ٥٫٩: الخزنة السرية بتقفل أول ما التطبيق يروح ورا. */
    override fun onStop() {
        super.onStop()
        Vault.lock()
        runCatching { V522Widgets.refreshAll(this) }
        runCatching { V526Widgets.refreshAll(this) }
        runCatching { AccountsWidgets.updateAll(this) }
    }

    /** أي رسالة من بره (الفقاعة، ويدجت، مشاركة) ما تكسرش التطبيق لو فيها حاجة غلط. */
    private fun applyIntent(intent: Intent?) {
        try {
            applyIntentInner(intent)
        } catch (e: Throwable) {
            CrashLog.record(this, e, "فتح تبويب من بره")
        }
    }

    /** ٥٫٤٩: بعض الاختصارات بتوصل الإضافة كنص "true" — نقبل الاتنين. */
    private fun extraFlag(intent: Intent, key: String): Boolean {
        val b = runCatching { intent.getBooleanExtra(key, false) }.getOrDefault(false)
        if (b) return true
        val raw = runCatching { intent.extras?.get(key) }.getOrNull()
        return raw == true || raw?.toString() == "true"
    }

    private fun applyIntentInner(intent: Intent?) {
        if (intent == null) return

        // 5.29: لمس شريط الأدوات (الإشعار) يرجّع الفقاعة لو كانت اختفت
        if (intent.getBooleanExtra(EXTRA_FROM_STRIP, false)) {
            BubbleService.onStripTouched(this)
        }

        val requested = intent.getStringExtra(EXTRA_TAB)
        if (requested != null && MainActivity.tabOptions.any { it.first == requested }) {
            tab = requested
            settingsOpen = false
        }
        if (intent.hasExtra(EXTRA_SUBTAB)) {
            sub = intent.getStringExtra(EXTRA_SUBTAB)
            ClipBubbleNav.fromBubble = intent.getBooleanExtra(EXTRA_FROM_CLIP_BUBBLE, false) &&
                sub == "clipboard"
            if (sub == "clipboard") signals.linkTick++
        }
        // ٥٫٤٥: فتح الإعدادات من قايمة كيبورد دفتري
        if (intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            settingsOpen = true
        }
        // ٥٫٣٦: ويدجت «PDF من صور» — يفتح الأداة على طول
        if (intent.getBooleanExtra(EXTRA_IMAGES_PDF, false)) {
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "imagespdf"
            signals.linkTick++
        }
        // ٥٫٣٦: ويدجت «جهات الاتصال الهامة جدًا» — يفتح فولدر الهام جدًا
        if (intent.getBooleanExtra(EXTRA_QC_VIP, false)) {
            QContactsNav.pendingVip = true
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "quickcontacts"
            signals.linkTick++
        }
        // ٥٫٣٧: زرار ✏️ في ويدجت جهات الاتصال — يفتح شاشة الجهات السريعة على طول
        if (intent.getBooleanExtra(EXTRA_QC_EDIT, false)) {
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "quickcontacts"
            signals.linkTick++
        }
        if (extraFlag(intent, EXTRA_NEW_NOTE)) {
            tab = TAB_EDITOR
            settingsOpen = false
            signals.requestNewNote()
        }
        if (intent.getBooleanExtra(EXTRA_QUICK_CAPTURE, false)) {
            tab = TAB_EDITOR
            settingsOpen = false
            signals.requestQuickCapture()
        }
        if (extraFlag(intent, EXTRA_TASKS)) {
            tab = TAB_EDITOR
            settingsOpen = false
            signals.requestTasks()
        }
        if (extraFlag(intent, EXTRA_JOURNAL)) {
            tab = TAB_EDITOR
            settingsOpen = false
            signals.requestJournal()
        }
        // ٥٫٤٩: شاشة التذكيرات من اختصار الضغط المطوّل
        if (extraFlag(intent, EXTRA_REMINDERS)) {
            tab = TAB_EDITOR
            settingsOpen = false
            signals.requestReminders()
        }
        val attach = intent.getStringExtra(EXTRA_ATTACH_NOTE)
        if (attach != null) {
            signals.attachNote = attach
            tab = TAB_RECORDER
            settingsOpen = false
        }
        // ٥٫٣٦: فتح تسجيل معيّن في المسجّل (من الملاحظة)
        val openRec = intent.getStringExtra(EXTRA_OPEN_RECORDING)
        if (openRec != null) {
            tab = TAB_RECORDER
            settingsOpen = false
            signals.requestOpenRecording(openRec)
        }
        if (intent.getBooleanExtra(EXTRA_AUTO_RECORD, false)) {
            tab = TAB_RECORDER
            settingsOpen = false
            signals.record++
        }
        val openDoc = intent.getStringExtra(EXTRA_OPEN_DOC)
        if (openDoc != null) {
            tab = TAB_EDITOR
            settingsOpen = false
            signals.requestOpenDoc(openDoc)
        }

        // ٥٫٢٦: رابط http/https جاي بـ«فتح بـ» من أي تطبيق → قارئ الروابط مباشرة
        val httpLink = takeHttpLinkIntent(intent)
        if (httpLink != null) {
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "links"
            LinkBridge.pending = httpLink
            signals.linkTick++
        }
        val openLinkExtra = intent.getStringExtra(EXTRA_OPEN_LINK)
        if (openLinkExtra != null) {
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "links"
            LinkBridge.pending = openLinkExtra
            signals.linkTick++
        }

        // 5.29: «قارئ PDF» من شريط الأدوات — يفتح آخر ملف أو يختار ملف
        if (intent.getBooleanExtra(EXTRA_PDF_LAST, false)) {
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "pdfreader"
            PdfBridge.wantLast = true
        }

        // 5.32: ويدجت «الحسابات» — يفتح الحسابات على حساب معيّن (ويمكن نافذة «＋ مبلغ» على طول)
        val acctId = intent.getStringExtra(EXTRA_ACCOUNT_ID)
        if (acctId != null) {
            AccountsBridge.pendingAccount = acctId
            AccountsBridge.pendingAddCounter = intent.getStringExtra(EXTRA_ACCOUNT_ADD)
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "accounts"
            signals.linkTick++
        }

        // ملف PDF جاي من برّه التطبيق بـ«فتح بـ» — بيفتح في قارئ PDF
        val pdf = takePdfIntent(intent)
        if (pdf != null) {
            tab = TAB_TOOLS
            settingsOpen = false
            sub = "pdfreader"
            PdfBridge.pendingUri = pdf.toString()
        }

        // ٥٫٥٠: ملف Word (.docx) جاي بـ«فتح بـ» — يتفتح كملاحظة غنية جديدة
        val docxUri = takeDocxIntent(intent)
        if (docxUri != null) {
            val wName = runCatching { ImportDoc.displayName(this, docxUri) }.getOrDefault("")
            val wMime = runCatching { contentResolver.getType(docxUri) ?: "" }.getOrDefault("")
            val wRes = runCatching { ImportDoc.fromUriBlocking(this, docxUri, wName, wMime) }.getOrNull()
            val wDoc = wRes?.doc
            clearShare(intent)
            if (wRes?.ok == true && wDoc != null) {
                val folder = runCatching { SharePrefs.folder(this) }.getOrDefault("")
                var nd = Documents.newDoc().copy(title = wDoc.title, blocks = wDoc.blocks)
                if (folder.isNotBlank()) nd = nd.copy(folder = folder)
                nd = NoteDates.withToday(nd)
                nd = Documents.save(this, nd)
                tab = TAB_EDITOR
                settingsOpen = false
                signals.requestOpenDoc(nd.id)
                ToastCompat.show(this, "اتفتح ملف Word كملاحظة جديدة ✓")
                return
            } else {
                ToastCompat.show(this, wRes?.message?.ifBlank { "مش قادر أفتح الملف" } ?: "مش قادر أفتح الملف", true)
            }
        }

        // ٥٫٢١: «شارك إلى دفتري» — مشاركة من تطبيق تاني (نص أو صورة أو PDF، واحد أو أكتر) أو «معالجة نص»
        val isShare = intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE
        // ٥٫٢٦: مشاركة نص فيه رابط → روابطي مباشرة من غير ملاحظة
        if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.extras?.get(Intent.EXTRA_TEXT)?.toString().orEmpty()
            val hasStream = intent.extras?.get(Intent.EXTRA_STREAM) != null
            val sharedLink = LinkUtil.firstUrl(sharedText)
            if (sharedLink != null && !hasStream) {
                LinkActions.saveUrl(this, sharedLink)
                ToastCompat.show(this, "اتحفظ في روابطي ✓")
                clearShare(intent)
                tab = TAB_TOOLS
                settingsOpen = false
                sub = "links"
                return
            }
        }
        val shared = takeSharedContent(intent)
        if (shared != null) {
            tab = TAB_EDITOR
            settingsOpen = false
            if (isShare) {
                ToastCompat.show(this, "اتحفظت ملاحظة في دفتري")
                if (SharePrefs.openAfterShare(this)) signals.requestOpenDoc(shared)
            } else {
                signals.requestOpenDoc(shared)
            }
        }
    }

    /** ٥٫٢٦: رابط http/https جاي من تطبيق تاني بـ«فتح بـ»: بيفتح في وضع القراءة. */
    private fun takeHttpLinkIntent(intent: Intent): String? {
        if (intent.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val scheme = (uri.scheme ?: "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        return uri.toString()
    }

    /** ٥٫٥٠: ملف Word (.docx) جاي من تطبيق تاني بـ«فتح بـ». */
    private fun takeDocxIntent(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val type = (intent.type ?: "").lowercase()
        val name = runCatching { ImportDoc.displayName(this, uri) }.getOrDefault("")
        return if (type.contains("wordprocessingml") || name.endsWith(".docx", true)) uri else null
    }

    /** ملف PDF جاي من تطبيق تاني بـ«فتح بـ»: بيفتح في قارئ PDF. */
    @Suppress("DEPRECATION")
    private fun takePdfIntent(intent: Intent): Uri? {
        if (intent.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val type = (intent.type ?: "").lowercase()
        if (type.contains("pdf")) return uri
        val name = uri.lastPathSegment ?: ""
        return if (name.endsWith(".pdf", true)) uri else null
    }

    /**
     * ٥٫٢١: «شارك إلى دفتري» — يستقبل المحتوى المشترك (نص، صورة، PDF، أو أكتر من عنصر)
     * ويحوّله لملاحظة جديدة في الفولدر الافتراضي. بيرجّع معرّف الملاحظة، أو null لو مفيش محتوى.
     */
    @Suppress("DEPRECATION")
    private fun takeSharedContent(intent: Intent): String? {
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE &&
            action != Intent.ACTION_PROCESS_TEXT
        ) return null

        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val type = (intent.type ?: "").lowercase()

        // النصوص
        val texts = ArrayList<String>()
        if (action == Intent.ACTION_PROCESS_TEXT) {
            val t = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()
            if (!t.isNullOrBlank()) texts.add(t)
        } else {
            val rawText = intent.extras?.get(Intent.EXTRA_TEXT)
            if (rawText is CharSequence) {
                val t = rawText.toString().trim()
                if (t.isNotEmpty()) texts.add(t)
            } else if (rawText is ArrayList<*>) {
                for (v in rawText) {
                    val t = (v as? CharSequence)?.toString()?.trim()
                    if (!t.isNullOrBlank()) texts.add(t)
                }
            }
        }

        // المرفقات (صور/PDF)
        val uris = ArrayList<Uri>()
        if (action == Intent.ACTION_SEND_MULTIPLE) {
            val list: ArrayList<Uri>? = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            if (list != null) uris.addAll(list)
        } else if (action == Intent.ACTION_SEND) {
            val one: Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
            if (one != null) uris.add(one)
        }

        val blocks = ArrayList<Block>()
        var title = subject

        if (texts.isNotEmpty()) {
            val text = texts.joinToString("\n")
            val lines = text.split('\n').take(400)
            if (title.isBlank()) {
                val firstLine = lines.firstOrNull()?.trim().orEmpty()
                if (firstLine.isNotEmpty() && firstLine.length <= 60 && lines.size > 1) title = firstLine
            }
            val bodyLines = if (title.isNotEmpty() && lines.firstOrNull()?.trim() == title) lines.drop(1) else lines
            for (line in bodyLines) blocks.add(Block(spans = listOf(Span(line))))
        }

        for (u in uris) {
            val mime = runCatching { contentResolver.getType(u) ?: "" }.getOrDefault("").lowercase()
            val displayName = runCatching { ImportDoc.displayName(this, u) }.getOrDefault("")
            val name = displayName.ifBlank { u.lastPathSegment ?: "" }
            val isPdf = mime.contains("pdf") || type.contains("pdf") || name.endsWith(".pdf", true)
            val isAudio = AudioImport.isAudio(name, mime) || type.startsWith("audio/")
            // ٥٫٥٠: مشاركة/فتح ملف Word (.docx) من تطبيق تاني → ملاحظة غنية جديدة
            val isDocx = name.endsWith(".docx", true) || mime.contains("wordprocessingml") ||
                type.contains("wordprocessingml")
            if (isDocx && !isPdf && !isAudio) {
                val res = runCatching {
                    ImportDoc.fromUriBlocking(this, u, name, mime.ifBlank { type })
                }.getOrNull()
                val imported = res?.doc
                if (res?.ok == true && imported != null) {
                    if (title.isBlank()) title = imported.title
                    blocks.addAll(imported.blocks)
                }
            } else if (isAudio && !isPdf) {
                val f = runCatching { AudioImport.copy(this, u, name, mime) }.getOrNull()
                if (f != null) {
                    val audioTitle = name.substringBeforeLast('.').trim().ifBlank { "ملف صوتي" }
                    if (title.isBlank()) title = audioTitle
                    blocks.add(
                        Block(
                            type = BlockType.AUDIO,
                            audioName = audioTitle,
                            audioPath = f.absolutePath
                        )
                    )
                }
            } else if (isPdf) {
                val f = runCatching { PdfFiles.import(this, u) }.getOrNull()
                if (f != null) {
                    val display = runCatching { PdfFiles.displayName(this, u) }.getOrNull()?.takeIf { it.isNotBlank() } ?: f.name
                    blocks.add(Block(type = BlockType.PDF, pdfName = display, pdfPath = f.absolutePath))
                }
            } else if (mime.startsWith("image/") || type.startsWith("image/") ||
                name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) ||
                name.endsWith(".png", true) || name.endsWith(".webp", true)
            ) {
                val f = runCatching { Images.import(this, u) }.getOrNull()
                if (f != null) {
                    blocks.add(Block(type = BlockType.IMAGE, imagePath = f.absolutePath, imageName = f.name))
                }
            }
        }

        if (blocks.isEmpty()) return null

        val folder = runCatching { SharePrefs.folder(this) }.getOrDefault("")
        var doc = Doc(title = title, blocks = blocks)
        if (folder.isNotBlank()) doc = doc.copy(folder = folder)
        doc = NoteDates.withToday(doc)
        doc = Documents.save(this, doc)
        for (b in doc.blocks) {
            if (b.type == BlockType.IMAGE) {
                runCatching { AutoOcr.start(this, doc.id, b.id, b.imagePath) }
            }
            if (b.type == BlockType.AUDIO && settings.autoTranscribeAudio && Transcribe.isReady(this)) {
                runCatching { AudioBlockTranscribe.start(this, doc.id, b.id, b.audioPath) }
            }
        }
        clearShare(intent)
        return doc.id
    }

    private fun clearShare(intent: Intent) {
        intent.action = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(Intent.EXTRA_STREAM)
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            try {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1201)
            } catch (e: Exception) {
                // مفيش داعي نكسر التطبيق
            }
        }
    }

    companion object {
        const val TAB_EDITOR = "editor"
        const val TAB_RECORDER = "recorder"
        const val TAB_TOOLS = "tools"
        const val TAB_TASBIH = "tasbih"
        const val TAB_PRAYER = "prayer"
        const val TAB_SCANNER = "scanner"
        const val TAB_TODAY = "today"

        const val EXTRA_TAB = "tab"
        const val EXTRA_SUBTAB = "subtab"
        const val EXTRA_IMAGES_PDF = "images_pdf"
        const val EXTRA_QC_VIP = "qc_open_vip"
        const val EXTRA_QC_EDIT = "qc_open_edit"
        const val EXTRA_OPEN_RECORDING = "open_recording_path"
        const val EXTRA_NEW_NOTE = "new_note"
        const val EXTRA_OPEN_DOC = "open_doc"
        const val EXTRA_AUTO_RECORD = "auto_start_recording"
        const val EXTRA_QUICK_CAPTURE = "quick_capture"
        const val EXTRA_TASKS = "open_tasks"
        const val EXTRA_JOURNAL = "open_journal"
        const val EXTRA_REMINDERS = "open_reminders"
        const val EXTRA_ATTACH_NOTE = "attach_note_id"
        const val EXTRA_OPEN_LINK = "open_link_url"
        const val EXTRA_FROM_STRIP = "from_strip"
        const val EXTRA_PDF_LAST = "pdf_open_last"
        const val EXTRA_ACCOUNT_ID = "acct_open_id"
        const val EXTRA_ACCOUNT_ADD = "acct_add_counter"
        const val EXTRA_OPEN_SETTINGS = "open_settings"
        const val EXTRA_FROM_CLIP_BUBBLE = "from_clip_bubble"

        @Volatile
        var visibleNow: Boolean = false

        const val TAB_QUICK = "quick"

        val tabOptions = listOf(
            TAB_TODAY to "لوحة اليوم",
            TAB_EDITOR to "المحرر",
            TAB_RECORDER to "المسجل",
            TAB_TOOLS to "أدوات",
            TAB_TASBIH to "مسبحة",
            TAB_PRAYER to "الصلاة",
            TAB_SCANNER to "الماسح"
        )
    }
}

private val darkPalette = darkColorScheme(
    primary = Color(0xFF4FD39A),
    onPrimary = Color(0xFF06281C),
    primaryContainer = Color(0xFF11452F),
    onPrimaryContainer = Color(0xFFB8F5DA),
    secondary = Color(0xFF8FD6B4),
    onSecondary = Color(0xFF06281C),
    secondaryContainer = Color(0xFF17352A),
    onSecondaryContainer = Color(0xFFCFE9DC),
    background = Color(0xFF0E1512),
    onBackground = Color(0xFFE6EFEA),
    surface = Color(0xFF121C18),
    onSurface = Color(0xFFE6EFEA),
    surfaceVariant = Color(0xFF1A2621),
    onSurfaceVariant = Color(0xFFC6D6CE),
    outline = Color(0xFF82988E),
    outlineVariant = Color(0xFF2C3B35),
    error = Color(0xFFFF8A80)
)

private val lightPalette = lightColorScheme(
    primary = Color(0xFF17754F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBFEBD6),
    onPrimaryContainer = Color(0xFF04291B),
    secondaryContainer = Color(0xFFD7EDE2),
    onSecondaryContainer = Color(0xFF12291F),
    background = Color(0xFFF4F6F3),
    onBackground = Color(0xFF141C18),
    surface = Color(0xFFFBFDFA),
    onSurface = Color(0xFF141C18),
    surfaceVariant = Color(0xFFE3EAE4),
    onSurfaceVariant = Color(0xFF2C3A33),
    outlineVariant = Color(0xFFC3D0C8),
    error = Color(0xFFB3261E)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaftariRoot(
    settings: Settings,
    tab: String,
    sub: String?,
    signals: UiSignals,
    settingsOpen: Boolean,
    onTab: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit
) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var quickOpen by remember { mutableStateOf(false) }
    var crashReport by remember { mutableStateOf<String?>(null) }

    // لو التطبيق كان قفل في المرة اللي فاتت، بنعرض التقرير مرة واحدة بس
    LaunchedEffect(Unit) {
        crashReport = runCatching { CrashLog.takePending(context) }.getOrNull()
    }

    // وضع المسبحة: الشاشة تفضل مفتوحة طول ما إنت على تاب السبحة
    // ٥٫٣٣: وكمان لو «إبقاء الشاشة مضاءة أثناء التسجيل» مفعّل والتسجيل شغال
    LaunchedEffect(tab, RecorderHub.recording, settings.recKeepScreen) {
        try {
            val window = (context as? android.app.Activity)?.window
            if (window != null) {
                val keep = tab == MainActivity.TAB_TASBIH ||
                    (RecorderHub.recording && settings.recKeepScreen)
                if (keep) {
                    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        } catch (e: Throwable) {
        }
    }

    LaunchedEffect(signals.quick) {
        if (signals.quick > 0) {
            quickOpen = true
            signals.quick = 0
        }
    }

    val dark = when (settings.theme) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }

    // أي ثيم مش معروف أو قديم ما يمنعش فتح التطبيق — نرجع للثيم الأساسي
    val scheme: ColorScheme = remember(settings.themeId, dark) {
        runCatching { Themes.scheme(settings.themeId, dark) }
            .getOrElse { if (dark) darkPalette else lightPalette }
    }

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalSettings provides settings,
            // ٥٫٣٣: شريط التحديد العربي بدل قايمة أندرويد الإنجليزية
            LocalTextToolbar provides remember { V533TextToolbar() }
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                val lockContext = LocalContext.current
                var unlocked by remember {
                    mutableStateOf(!settings.appLock || !NoteLock.canLock(lockContext))
                }
                val lockTick = NoteCrypto.lockTick.intValue
                var cryptoOpen by remember(lockTick) {
                    mutableStateOf(!NoteCrypto.isOn(lockContext) || NoteCrypto.unlocked())
                }

                BackHandler(enabled = settingsOpen) { onCloseSettings() }

                if (!unlocked) {
                    SafeScreen("قفل التطبيق") {
                        AppLockScreen(onUnlocked = { unlocked = true })
                    }
                } else if (!cryptoOpen) {
                    SafeScreen("قفل الملاحظات") {
                        NotePasswordScreen(onUnlocked = { cryptoOpen = true })
                    }
                } else Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            // ٥٫٢٥: المحتوى يقف فوق الكيبورد (يمتد لشريط تنقّل النظام برضه)
                            .imePadding()
                            // ٥٫٢٤: شلنا الهامش السفلي السميك (٨٨dp) اللي كان بيضيّع مساحة في كل الشاشات —
                            // المحتوى بيمتد لشريط تنقّل النظام نفسه (نظام الحواف بيتعامل معاه مرة واحدة).
                            .padding(top = 6.dp)
                    ) {
                        when {
                            settingsOpen -> SafeScreen("الإعدادات") {
                                SettingsTab(
                                    onClose = onCloseSettings,
                                    onOpenTab = onTab
                                )
                            }
                            tab == MainActivity.TAB_TODAY -> SafeScreen("لوحة اليوم") {
                                TodayDashboardPane(
                                    onOpenNote = { id ->
                                        signals.requestOpenDoc(id)
                                        onTab(MainActivity.TAB_EDITOR)
                                    },
                                    onNewNote = {
                                        signals.requestNewNote()
                                        onTab(MainActivity.TAB_EDITOR)
                                    },
                                    onRecord = {
                                        signals.record++
                                        onTab(MainActivity.TAB_RECORDER)
                                    }
                                )
                            }
                            tab == MainActivity.TAB_EDITOR -> SafeScreen("المحرر") {
                                NotesTab(settings, signals)
                            }
                            tab == MainActivity.TAB_RECORDER -> SafeScreen("المسجل") {
                                RecorderTab(settings, signals)
                            }
                            tab == MainActivity.TAB_TOOLS -> SafeScreen("الأدوات") {
                                ToolsHomeTab(sub ?: "", signals.linkTick)
                            }
                            tab == MainActivity.TAB_SCANNER -> SafeScreen("الماسح") {
                                ScannerTab()
                            }
                            tab == MainActivity.TAB_TASBIH -> SafeScreen("المسبحة") {
                                TasbihTab()
                            }
                            else -> SafeScreen("الصلاة") {
                                PrayerTab()
                            }
                        }
                    }

                    FloatingTabBubble(
                        settings = settings,
                        currentTab = tab,
                        settingsOpen = settingsOpen,
                        onPick = { key ->
                            if (key == MainActivity.TAB_QUICK) {
                                quickOpen = true
                            } else if (key == TAB_SETTINGS) {
                                onOpenSettings()
                            } else {
                                onTab(key)
                            }
                        }
                    )

                    // ٥٫٣٣: شريط التحديد العربي (نسخ الكل/نسخ/قص/لصق/ترجم/اقرأ بصوت/بحث)
                    V533SelectionOverlay()
                }

                if (quickOpen) {
                    SafeScreen("الملاحظة السريعة") {
                        QuickCaptureDialog(
                            onDismiss = { quickOpen = false },
                            onSave = { text ->
                                quickOpen = false
                                scope.launch {
                                    val lines = text.split('\n')
                                    val blocks = if (lines.isEmpty()) {
                                        listOf(Block())
                                    } else {
                                        lines.map { Block(spans = listOf(Span(it))) }
                                    }
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            Documents.save(context, NoteDates.withToday(Doc(title = "", blocks = blocks)))
                                        }
                                    }
                                    ToastCompat.show(context, "اتحفظت ملاحظة سريعة")
                                }
                            }
                        )
                    }
                }

                val report = crashReport
                if (report != null) {
                    CrashReportDialog(
                        text = report,
                        onClose = {
                            crashReport = null
                            runCatching { CrashLog.markShown(context, report) }
                        }
                    )
                }
            }
        }
    }
}
