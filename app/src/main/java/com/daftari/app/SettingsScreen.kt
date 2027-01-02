package com.daftari.app

import android.Manifest
import android.content.Intent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import android.speech.tts.Voice
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsTab(onClose: () -> Unit, onOpenTab: (String) -> Unit = {}) {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var view by remember { mutableStateOf("settings") }
    var q by remember { mutableStateOf("") }
    var showFullBackup by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }
    var showMyFiles by remember { mutableStateOf(false) }
    var acctTick by remember { mutableStateOf(0) }
    var autoBackupOn by remember { mutableStateOf(AutoBackup.enabled(context)) }
    var backupTick by remember { mutableStateOf(0) }
    var toolsNotifyOn by remember { mutableStateOf(ToolsNotify.isOn(context)) }

    if (view == "guide") {
        GuideScreen(onClose = { view = "settings" })
        return
    }

    var bubbleOn by remember { mutableStateOf(settings.bubble) }
    var overlayGranted by remember { mutableStateOf(BubbleService.canDraw(context)) }
    var locationMessage by remember { mutableStateOf("") }
    var calcSoundSet by remember { mutableStateOf(CalcStore.sound(context)) }
    var calcSkinSet by remember { mutableStateOf(CalcStore.skin(context)) }
    var calcGainSet by remember { mutableStateOf(CalcStore.gain(context)) }
    var calcFontSet by remember { mutableStateOf(CalcStore.fontSize(context)) }
    var calcTextSet by remember { mutableStateOf(CalcStore.textSize(context)) }
    var noteFolders by remember { mutableStateOf<List<String>>(emptyList()) }
    var bubbleTools by remember { mutableStateOf(BubbleTools.orderedAll(context)) }
    var bubbleHidden by remember { mutableStateOf(BubbleTools.hidden(context)) }
    var stripTools by remember { mutableStateOf(ToolsNotify.ordered(context)) }
    var stripHidden by remember { mutableStateOf(ToolsNotify.hidden(context)) }
    var stripMax by remember { mutableStateOf(ToolsNotify.maxOption(context)) }
    var stripPerRow by remember { mutableStateOf(ToolsNotify.perRow(context)) }
    var stripIconsOnly by remember { mutableStateOf(ToolsNotify.iconsOnly(context)) }
    var plShowUnit by remember { mutableStateOf(PricePrefs.showUnit(context)) }
    var plShowCat by remember { mutableStateOf(PricePrefs.showCategory(context)) }
    var plShowNote by remember { mutableStateOf(PricePrefs.showNote(context)) }
    var plShowBuy by remember { mutableStateOf(PricePrefs.showBuy(context)) }
    var plCurrency by remember { mutableStateOf(PricePrefs.currency(context)) }
    var plUnit by remember { mutableStateOf(PricePrefs.defaultUnit(context)) }
    var plSort by remember { mutableStateOf(PricePrefs.defaultSort(context)) }
    var plCard by remember { mutableStateOf(PricePrefs.cardView(context)) }
    var plFont by remember { mutableStateOf(PricePrefs.fontSize(context)) }
    var plStepA by remember { mutableStateOf(num(PricePrefs.stepA(context), 2)) }
    var plStepB by remember { mutableStateOf(num(PricePrefs.stepB(context), 2)) }
    var qcCountry by remember { mutableStateOf(QContactPrefs.defaultCountry(context)) }
    var qcWaApp by remember { mutableStateOf(QContactPrefs.whatsappApp(context)) }
    var qcAutoPhone by remember { mutableStateOf(QContactPrefs.autoSavePhone(context)) }
    var iconChoice by remember { mutableStateOf(IconShortcuts.chosen(context)) }
    var remindTick by remember { mutableStateOf(0) }
    var shareFolder by remember { mutableStateOf(SharePrefs.savedFolder(context)) }
    var shareOpen by remember { mutableStateOf(SharePrefs.openAfterShare(context)) }
    var plCatsVersion by remember { mutableStateOf(0) }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        remindTick++
        ToastCompat.show(
            context,
            if (granted) "الإشعارات اتفعّلت" else "الإشعارات مقفولة من النظام",
            !granted
        )
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) {
            LocationHelper.requestOnce(context) { loc ->
                if (loc == null) {
                    locationMessage = "مش قادر أقرأ موقعك — جرّب برّا أو اكتب الإحداثيات"
                } else {
                    settings.setGpsLocation(loc.latitude, loc.longitude, LocationHelper.deviceTzHours())
                    val result = PrayerTimes.compute(
                        loc.latitude,
                        loc.longitude,
                        LocationHelper.deviceTzHours().toDouble(),
                        PrayerTimes.method(settings.prayerMethod)
                    )
                    PrayerAlarms.syncFromTimes(context, settings, result)
                    locationMessage = "اتحدّد موقعك وحُسبت المواقيت عليه"
                }
            }
        } else {
            locationMessage = "إذن الموقع مرفوض من النظام"
        }
    }

    var adhanTarget by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        noteFolders = withContext(Dispatchers.IO) { RecFolders.allFolders(context) }
    }

    val adhanPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val file = AudioFiles.import(context, uri, "adhan")
            if (file == null) {
                ToastCompat.show(context, "مش قادر أقرأ الملف ده", true)
            } else {
                val key = adhanTarget
                if (key == null) {
                    settings.setAdhan(file.absolutePath, file.nameWithoutExtension)
                    ToastCompat.show(context, "ملف الأذان اتغيّر")
                } else {
                    settings.setAdhanFor(key, file.absolutePath, file.nameWithoutExtension)
                    ToastCompat.show(context, "أذان " + PrayerAlarms.labelOf(key) + " اتغيّر")
                }
            }
        }
        adhanTarget = null
    }

    val backupCreate = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) { Backup.export(context, uri) }
                ToastCompat.show(
                    context,
                    if (n > 0) "اتحفظت نسخة فيها $n ملاحظة" else "مش قادر أكتب النسخة",
                    n == 0
                )
            }
        }
    }

    val backupOpen = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val n = withContext(Dispatchers.IO) { Backup.restore(context, uri) }
                ToastCompat.show(
                    context,
                    if (n > 0) "رجعت $n ملاحظة — افتح قايمة الملاحظات" else "مفيش ملاحظات في الملف",
                    n == 0
                )
            }
        }
    }

    fun reschedulePrayer() {
        val result = PrayerTimes.compute(
            settings.lat.toDouble(),
            settings.lng.toDouble(),
            settings.tzHours.toDouble(),
            PrayerTimes.method(settings.prayerMethod)
        )
        PrayerAlarms.syncFromTimes(context, settings, result)
    }

    fun toggleBubble(on: Boolean) {
        settings.click()
        if (on && !BubbleService.canDraw(context)) {
            ToastCompat.show(context, "لازم تسمح «الظهور فوق التطبيقات» الأول", true)
            try {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + context.packageName)
                    )
                )
            } catch (e: Exception) {
                ToastCompat.show(context, "افتح إعدادات النظام وسمح الظهور فوق التطبيقات", true)
            }
            return
        }
        settings.setBubble(on)
        bubbleOn = on
        if (on) {
            BubbleService.start(context)
        } else {
            BubbleService.stop(context)
        }
    }

    fun restartBubbleIfOn() {
        if (settings.bubble) BubbleService.restart(context)
    }

    fun moveIcon(id: String, up: Boolean) {
        val list = iconChoice.toMutableList()
        val i = list.indexOf(id)
        if (i < 0) return
        val j = if (up) i - 1 else i + 1
        if (j !in list.indices) return
        val t = list[i]
        list[i] = list[j]
        list[j] = t
        iconChoice = list
        IconShortcuts.setChosen(context, list)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الإعدادات", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("قفل") }
        }

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = q,
            textStyle = dirTextStyle(q),
            onValueChange = { q = it },
            label = { Text("ابحث في الإعدادات") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
        )
        if (q.isNotBlank() && !settingsKeywords.any { (k, v) -> SettingsSearch.hit(q, k + " " + v, "") }) {
            Text(
                "مفيش إعداد بالاسم ده — جرّب كلمة تانية",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )
        }
        Spacer(Modifier.height(4.dp))

        // ------------------------------------------------ الوصول السريع
        // ------------------------------------------------ ٥٫٢٢: الذكاء والتنظيم
        SettingsCard(query = q, title = "٥٫٢٢: الذكاء والتنظيم") {
            Text("التفريغ والملخص واللوحة:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("فرّغ التسجيلات الجديدة تلقائيًا", settings.autoTranscribe) { on ->
                settings.click()
                settings.setAutoTranscribe(on)
                if (on && !Transcribe.isReady(context)) {
                    ToastCompat.show(context, "محتاج تنزّل موديل التفريغ من شاشة المسجل", true)
                }
            }
            Text(
                "بعد أي تسجيل جديد (٣ ثواني أو أكتر) ولو موديل التفريغ نازل: يتفرّغ في الخلفية بهدوء وواحد ورا التاني، والتسجيل اللي ليه تفريغ بيتخطى.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("ملخص تلقائي للملاحظات الطويلة والتفريغات", settings.autoSummary) { on ->
                settings.click()
                settings.setAutoSummary(on)
            }
            Text("شريط «ملخص» فوق الملاحظات اللي أطول من ١٠٠٠ حرف وفوق التفريغات — تدوس عليه يفتح النقاط.", style = MaterialTheme.typography.labelSmall)
            SwitchRow("افتح على لوحة اليوم", settings.openOnToday) { on ->
                settings.click()
                settings.setOpenOnToday(on)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { settings.click(); onOpenTab(MainActivity.TAB_TODAY) }) { Text("📋 افتح لوحة اليوم") }
                TextButton(onClick = { settings.click(); onOpenTab(MainActivity.TAB_TOOLS) }) { Text("🗄 حاجات قديمة") }
            }
            Text("«حاجات قديمة»: مدة القدم", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(30 to "٣٠ يوم", 60 to "٦٠ يوم", 90 to "٩٠ يوم", 180 to "١٨٠ يوم").forEach { pair ->
                    FilterChip(
                        selected = settings.oldDays == pair.first,
                        onClick = { settings.click(); settings.setOldDays(pair.first) },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("مدة «احتفظ» الافتراضية", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1 to "شهر", 3 to "٣ شهور", 6 to "٦ شهور", 12 to "سنة").forEach { pair ->
                    FilterChip(
                        selected = settings.oldKeepMonths == pair.first,
                        onClick = { settings.click(); settings.setOldKeepMonths(pair.first) },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("تنبيه لفتح «حاجات قديمة»", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("off" to "مقفول", "month" to "كل شهر", "3months" to "كل ٣ شهور").forEach { pair ->
                    FilterChip(
                        selected = settings.oldReminderPeriod == pair.first,
                        onClick = {
                            settings.click()
                            settings.setOldReminderPeriod(pair.first)
                            runCatching { OldStuffReminder.sync(context) }
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("مفيش أي حذف تلقائي خالص — الحذف لازم موافقتك وتأكيدك.", style = MaterialTheme.typography.labelSmall)
        }

        // ------------------------------------------------ ٥٫٢٣: المهام وقراءة الصور والتفريغ والاقتراحات
        SettingsCard(query = q, title = "٥٫٢٣: المهام وقراءة الصور والتفريغ") {
            Text("قراءة الصور (OCR):", style = MaterialTheme.typography.labelMedium)
            SwitchRow("قراءة الصور تلقائيًا عند إضافتها", settings.autoOcr) { on ->
                settings.click()
                settings.setAutoOcr(on)
                if (on) {
                    val q2 = settings.ocrQuality
                    val langs = Ocr.langsOf(settings.ocrLang)
                    if (!Ocr.isReady(context, langs, q2)) {
                        ToastCompat.show(
                            context,
                            "أول صورة: هينزّل موديل القراءة (" + (if (q2 == "best") "أعلى دقة" else "عادي") + ") مرة واحدة",
                            true
                        )
                    }
                }
            }
            Text(
                "لما تشغّله: أي صورة تتضاف لملاحظة تتقرأ في الخلفية (من غير ما توقف الواجهة)، والنص بيتحفظ في خانة «نص الصورة» تحت الصورة — يتعدّل ويتنسخ، ويدخل في البحث الشامل. أول مرة بينزّل موديل Tesseract مرة واحدة وبعدها أوفلاين.",
                style = MaterialTheme.typography.labelSmall
            )
            Text("لغة قراءة الصور:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("both" to "عربي + إنجليزي", "ara" to "عربي", "eng" to "إنجليزي").forEach { pair ->
                    FilterChip(
                        selected = settings.ocrLang == pair.first,
                        onClick = { settings.click(); settings.setOcrLang(pair.first) },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("دقة قراءة الصور:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("fast" to "عادي", "best" to "أعلى دقة").forEach { pair ->
                    FilterChip(
                        selected = settings.ocrQuality == pair.first,
                        onClick = { settings.click(); settings.setOcrQuality(pair.first) },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text(
                "«أعلى دقة» بيستخدم موديل tessdata_best (أدق ومحتاج تحميل أكبر، بيتحمّل مرة واحدة). " +
                    "«عادي» بيستخدم tessdata_fast الأخف.",
                style = MaterialTheme.typography.labelSmall
            )

            Text("التفريغ:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("مراجعة النص بعد التفريغ", settings.transcribeReview) { on ->
                settings.click()
                settings.setTranscribeReview(on)
            }
            Text(
                "بعد أي تفريغ يفتح «مراجعة النص»: تعدّل النص في مكانه وتحفظه. " +
                    "الجمل بقت بتوقيتات حقيقية من Vosk، وكل سطر تدوس عليه يشتغل التسجيل من لحظته (في المراجعة وفي ملاحظة التفريغ).",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("توقيت الجمل في التفريغ", settings.transcriptTimings) { on ->
                settings.click()
                settings.setTranscriptTimings(on)
            }
            Text(
                "مفتوح: كل سطر في التفريغ بيشتغل من وقته الحقيقي. مقفول: التوقيت تقريبي بالتساوي زي النسخ القديمة.",
                style = MaterialTheme.typography.labelSmall
            )

            Text("الاقتراحات الذكية:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("اقتراحات ذكية للفولدر والوسم", settings.smartSuggest) { on ->
                settings.click()
                settings.setSmartSuggest(on)
            }
            Text(
                "بتتعلّم من آخر ٣ استخدامات: لو كررت نفس الفولدر/الوسم ٣ مرات، بيظهر بعد الحفظ شريط اختياري بضغطة واحدة (✓ يطبّق / ✕ يرفض). " +
                    "ما بتظهرش خالص وقت التسجيل السريع أو الملاحظة السريعة، وما بتغيّرش فولدر أو وسم اخترتهم بنفسك، ومش بتزوّد أي خطوة على الحفظ.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٥: القراءة بصوت والكتابة وقراءة الصور
        SettingsCard(query = q, title = "٥٫٢٥: القراءة بصوت والكتابة وقراءة الصور") {
            Text("قراءة الصور (OCR):", style = MaterialTheme.typography.labelMedium)
            Text(
                "«أعلى دقة» هي الافتراضي في كل القراءات — المحرر والماسح والقراءة التلقائية والويدجت — " +
                    "إلا لو غيّرتها بنفسك من «دقة قراءة الصور» فوق. الموديل لازم يكون فيه العربي والإنجليزي الاتنين " +
                    "بنفس الدقة (tessdata_best)، والتحميل بياخد مرة واحدة بس.",
                style = MaterialTheme.typography.labelSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    settings.click()
                    scope.launch {
                        val ok = Ocr.ensureAll(context, settings.ocrQuality)
                        backupTick++
                        ToastCompat.show(
                            context,
                            if (ok) "موديل OCR جاهز (عربي + إنجليزي)" else "التحميل ما كملش — جرّب تاني",
                            !ok
                        )
                    }
                }) { Text("⬇ نزّل/أكمل موديل OCR (عربي + إنجليزي)") }
            }

            Text("سكرول يتبع الكتابة:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("سكرول يتبع مكان الكتابة", settings.followTyping) { on ->
                settings.click()
                settings.setFollowTyping(on)
            }
            Text(
                "في المحرر وأي خانة كتابة في التطبيق: السطر اللي بتكتبه أو تعدّله بيفضل ظاهر فوق الكيبورد — " +
                    "بيتسحب لوحده مع المؤشر ومع السطر الجديد ومع فتح الكيبورد. مقفول: السكرول القديم.",
                style = MaterialTheme.typography.labelSmall
            )

            var ttsVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
            var ttsEngine by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                TtsInventory.load(context) { list, label ->
                    ttsVoices = list
                    ttsEngine = label
                }
            }
            Text("القراءة بصوت (TTS):", style = MaterialTheme.typography.labelMedium)
            TtsSettingsPanel(
                voices = ttsVoices,
                engineLabel = ttsEngine
            )
            Text(
                "نفس الإعدادات موجودة كمان في نافذة «🔊 اقرأ» في وضع القراءة وقارئ PDF: العربي بصوت عربي " +
                    "والإنجليزي بصوت إنجليزي، واختيار لغة القراءة (عربي / إنجليزي / حسب لغة النص).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٤: الشكل والقايمة والصوتيات والفقاعة
        SettingsCard(query = q, title = "٥٫٢٤: الشكل والقايمة والصوتيات والفقاعة") {
            Text("المسبحة:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("الانتقال التلقائي للذكر التالي", settings.autoAdvanceTasbih) { on ->
                settings.click()
                settings.setAutoAdvanceTasbih(on)
            }
            Text(
                "لما العدد المطلوب للذكر يكمل، الضغطة الجاية على الدايرة تنقل للذكر اللي بعده على طول " +
                    "مع اهتزاز ورسالة تنبيه بدل زرار «التالي». الدايرة اتكبرت شوية. مقفول: السلوك القديم زي ما هو.",
                style = MaterialTheme.typography.labelSmall
            )

            Text("الملفات الصوتية من برّه:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("تفريغ الملفات الصوتية تلقائيًا عند إضافتها", settings.autoTranscribeAudio) { on ->
                settings.click()
                settings.setAutoTranscribeAudio(on)
                if (on && !Transcribe.isReady(context)) {
                    ToastCompat.show(
                        context,
                        "أول تفريغ هينزّل موديل Vosk (٣١٨ م.ب) مرة واحدة — نزّله من زر التفريغ في المسجل",
                        true
                    )
                }
            }
            Text(
                "أي ملف صوتي تشاركه من تطبيق تاني (واتساب/الملفات/المعرض) أو تستورده بزرار 📥 في المحرر " +
                    "بيتحفظ في مجلد audio جوه التطبيق وبيتحط كمقطع صوتي في الملاحظة. على المقطع زر «تفريغ» " +
                    "بيشتغل في الخلفية بشرط تقدّم، والنص بيتحفظ تحت المقطع مع زر نسخ. " +
                    "المفتاح ده بيخلي التفريغ يبدأ لوحده أول ما الملف يتضاف (لو الموديل نازل).",
                style = MaterialTheme.typography.labelSmall
            )

            Text("تغييرات الشكل والقايمة:", style = MaterialTheme.typography.labelMedium)
            Text(
                "• الهامش السفلي السميك اتشال — المحتوى بيمتد لشريط تنقّل النظام في كل الصفحات، والقوايم بتسكر لآخرها.\n" +
                    "• الضغطة المطوّلة على أي ملاحظة في القايمة تفتح منيو صغير: مشاركة النص، نسخ النص، " +
                    "تثبيت/إلغاء التثبيت، حذف — من غير زرار مشاركة ظاهر على الكارت.\n" +
                    "• زر ⏺ تسجيل مقطع في المحرر يبدأ التسجيل على طول من غير خطوة «ابدأ التسجيل».\n" +
                    "• الفقاعة العائمة فوق التطبيقات: جوّه منيو الفقاعة زرار «📌 تثبيت» تثبّت بيه حتى ٧ أدوات فوق " +
                    "(▲▼ للترتيب)، والافتراضي الأكثر استخدامًا؛ وفيها أدوات زيادة: المهام، OCR من الصور، استخراج نص ملف صوتي.\n" +
                    "• ويدجتس جديدة على الشاشة الرئيسية: «استخراج نص ملف صوتي» و«OCR من الصور».",
                style = MaterialTheme.typography.bodySmall
            )
        }

        SettingsCard(query = q, title = "الوصول السريع لكل حاجة") {
            Text(
                "من هنا توصل لأي حاجة في التطبيق — وكل ده كمان موجود في منيو الفقاعة العائمة (ملاحظة جديدة، تسجيل صوتي، ماسح، صلاة، مسبحة، أدوات).",
                style = MaterialTheme.typography.labelSmall
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = { onOpenTab(MainActivity.TAB_EDITOR) }) { Text("📝 الملاحظات") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_RECORDER) }) { Text("🎙 المسجل") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_SCANNER) }) { Text("📸 الماسح") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_PRAYER) }) { Text("🕌 الصلاة") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_TASBIH) }) { Text("📿 المسبحة") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_TOOLS) }) { Text("🧮 الأدوات") }
            }
        }

        // ------------------------------------------------ ٥٫١٧: التخصيص
        SettingsCard(query = q, title = "تخصيص") {
            Text("سلوك فقاعة المايك:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = settings.micPressMode == "short_record",
                    onClick = {
                        settings.click()
                        settings.setMicPressMode("short_record")
                    },
                    label = { Text("دوسة قصيرة = تسجيل", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = settings.micPressMode == "long_record",
                    onClick = {
                        settings.click()
                        settings.setMicPressMode("long_record")
                    },
                    label = { Text("ضغطة مطوّلة = تسجيل", style = MaterialTheme.typography.labelSmall) }
                )
            }
            SwitchRow("إظهار فقاعة المايك العائمة", settings.micBubble) {
                settings.setMicBubble(it)
                restartBubbleIfOn()
            }
            SwitchRow("شريط «أضف لفولدر» بعد التسجيل", settings.recChip) {
                settings.setRecChip(it)
            }
            SwitchRow("فرّغ التسجيلات الجديدة تلقائيًا", settings.autoTranscribe) {
                settings.setAutoTranscribe(it)
            }
            SwitchRow("إشعار الأدوات في شريط الإشعارات", toolsNotifyOn) { on ->
                toolsNotifyOn = on
                settings.click()
                ToolsNotify.setOn(context, on)
            }
            SwitchRow("نسخة احتياطية أسبوعية تلقائية", autoBackupOn) { on ->
                autoBackupOn = on
                AutoBackup.setEnabled(context, on)
            }
            Text("يوم النسخة الأسبوعية:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val days = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
                days.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = settings.weeklyBackupDay == idx,
                        onClick = {
                            settings.click()
                            settings.setWeeklyBackupDay(idx)
                            AutoBackup.schedule(context, AutoBackup.enabled(context))
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("الفولدر الافتراضي للتسجيل:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = settings.recFolderDefault.isBlank(),
                    onClick = {
                        settings.click()
                        settings.setRecFolderDefault("")
                    },
                    label = { Text("بدون فولدر", style = MaterialTheme.typography.labelSmall) }
                )
                for (f in noteFolders) {
                    FilterChip(
                        selected = settings.recFolderDefault == f,
                        onClick = {
                            settings.click()
                            settings.setRecFolderDefault(f)
                        },
                        label = { Text("📁 $f", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            if (noteFolders.isEmpty()) {
                Text(
                    "مفيش مجلدات لسه — اعمل مجلدات من قايمة الملاحظات ← «📁 مجلدات».",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("ترتيب الملاحظات:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SortMode.notes.forEach { pair ->
                    FilterChip(
                        selected = settings.noteSort == pair.first,
                        onClick = {
                            settings.click()
                            settings.setNoteSort(pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("شكل قايمة الملاحظات:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = settings.noteListMode == "lines",
                    onClick = {
                        settings.click()
                        settings.setNoteListMode("lines")
                    },
                    label = { Text("أسطر (كروت)", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = settings.noteListMode == "dots",
                    onClick = {
                        settings.click()
                        settings.setNoteListMode("dots")
                    },
                    label = { Text("نقاط مضغوطة", style = MaterialTheme.typography.labelSmall) }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "وضع القراءة — حجم الخط: ${settings.readerFont.roundToInt()}",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = settings.readerFont,
                onValueChange = { settings.setReaderFont(it) },
                valueRange = 14f..46f,
                steps = 15
            )
            Text(
                "ارتفاع السطر: " + String.format(java.util.Locale.US, "%.1f", settings.readerLine),
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = settings.readerLine,
                onValueChange = { settings.setReaderLine(it) },
                valueRange = 1.3f..2.6f,
                steps = 12
            )
            SwitchRow("وضع ليلي للقراءة", settings.readerNight) {
                settings.setReaderNight(it)
            }
            Text("فلتر الماسح الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScanFilter.values().forEachIndexed { idx, f ->
                    FilterChip(
                        selected = settings.scanFilterDefault == idx,
                        onClick = {
                            settings.click()
                            settings.setScanFilterDefault(idx)
                        },
                        label = { Text(f.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("مظهر الحاسبة الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (s in C_SKINS) {
                    FilterChip(
                        selected = calcSkinSet == s.id,
                        onClick = {
                            settings.click()
                            calcSkinSet = s.id
                            CalcStore.setSkin(context, s.id)
                        },
                        label = { Text(s.title, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("نغمة أزرار الحاسبة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (i in CalcSound.names.indices) {
                    FilterChip(
                        selected = calcSoundSet == i,
                        onClick = {
                            calcSoundSet = i
                            CalcStore.setSound(context, i)
                            if (settings.buttonSound) CalcSound.preview(i)
                        },
                        label = { Text(CalcSound.names[i], style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text(
                "قوة صوت الحاسبة: ${(calcGainSet.coerceIn(0f, 1.5f) * 100).toInt()}٪",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = calcGainSet.coerceIn(0f, 1.5f),
                onValueChange = {
                    calcGainSet = it
                    CalcStore.setGain(context, it)
                },
                valueRange = 0f..1.5f
            )
        }

        // ------------------------------------------------ ٥٫١٨: تاريخ الملاحظة
        SettingsCard(query = q, title = "تاريخ الملاحظة") {
            Text(
                "كل ملاحظة ليها تاريخ (افتراضيًا تاريخ اليوم) بيظهر على كارت الملاحظة. من المحرر ← زر «📅 التاريخ» تحدده بأي يوم — قوائم منسدلة: اسم اليوم، رقم اليوم ١–٣١، الشهر، السنة — واليوم يظبط لوحده لو غيّرت الرقم.",
                style = MaterialTheme.typography.bodySmall
            )
            SwitchRow("إشعار أول اليوم ٠٠:٠١ بعدد ملاحظات النهاردة", settings.noteDateNotify) {
                settings.click()
                settings.setNoteDateNotify(it)
            }
            SwitchRow("شريط «النهاردة» جوه التطبيق", settings.noteDateBanner) {
                settings.click()
                settings.setNoteDateBanner(it)
            }
            Text(
                "في قايمة الملاحظات: قسم «النهاردة» ثابت فوق طول اليوم، والأيام الجاية مرتبة تحت بالأقرب. لو حددت تاريخ فيه ملاحظة تانية بيطلع تنبيه فيه «افتحها» أو «كمّل».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫١٨: قائمة أسعار
        SettingsCard(query = q, title = "قائمة أسعار") {
            Text("حقول الصنف الظاهرة في الأداة:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("إظهار الوحدة", plShowUnit) {
                plShowUnit = it
                PricePrefs.setShowUnit(context, it)
            }
            SwitchRow("إظهار التصنيف", plShowCat) {
                plShowCat = it
                PricePrefs.setShowCategory(context, it)
            }
            SwitchRow("إظهار الملاحظة", plShowNote) {
                plShowNote = it
                PricePrefs.setShowNote(context, it)
            }
            SwitchRow("إظهار سعر الشراء والربح", plShowBuy) {
                plShowBuy = it
                PricePrefs.setShowBuy(context, it)
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = plCurrency,
                    textStyle = dirTextStyle(plCurrency),
                    onValueChange = {
                        plCurrency = it.take(8)
                        PricePrefs.setCurrency(context, it)
                    },
                    label = { Text("رمز العملة") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().weight(1f)
                )
                OutlinedTextField(
                    value = plUnit,
                    textStyle = dirTextStyle(plUnit),
                    onValueChange = {
                        plUnit = it.take(16)
                        PricePrefs.setDefaultUnit(context, it)
                    },
                    label = { Text("الوحدة الافتراضية") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().weight(1f)
                )
            }
            Text("طريقة العرض:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = plCard,
                    onClick = {
                        plCard = true
                        PricePrefs.setCardView(context, true)
                    },
                    label = { Text("كروت", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = !plCard,
                    onClick = {
                        plCard = false
                        PricePrefs.setCardView(context, false)
                    },
                    label = { Text("جدول", style = MaterialTheme.typography.labelSmall) }
                )
            }
            Text(
                "حجم الخط: " + plFont.roundToInt(),
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = plFont,
                onValueChange = {
                    plFont = it
                    PricePrefs.setFontSize(context, it)
                },
                valueRange = 11f..24f
            )
            Text("الترتيب الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val sorts = listOf(
                    "cheap" to "الأرخص",
                    "expensive" to "الأغلى",
                    "alpha" to "أبجدي",
                    "recent" to "الأحدث",
                    "profit" to "أعلى ربح"
                )
                for ((key, label) in sorts) {
                    FilterChip(
                        selected = plSort == key,
                        onClick = {
                            plSort = key
                            PricePrefs.setDefaultSort(context, key)
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("قيم أزرار الزيادة السريعة (+ و+):", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = plStepA,
                    textStyle = dirTextStyle(plStepA),
                    onValueChange = { v ->
                        plStepA = v.filter { c -> c.isDigit() || c == '.' }.take(8)
                        plStepA.toDoubleOrNull()?.let { PricePrefs.setStepA(context, it) }
                    },
                    label = { Text("الزيادة الأولى") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().weight(1f)
                )
                OutlinedTextField(
                    value = plStepB,
                    textStyle = dirTextStyle(plStepB),
                    onValueChange = { v ->
                        plStepB = v.filter { c -> c.isDigit() || c == '.' }.take(8)
                        plStepB.toDoubleOrNull()?.let { PricePrefs.setStepB(context, it) }
                    },
                    label = { Text("الزيادة الثانية") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().weight(1f)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("ألوان التصنيفات:", style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = {
                PricePrefs.cycleDefaultColor(context)
                plCatsVersion++
            }) {
                Text("🎨 لون التصنيف الجديد: " + PricePrefs.COLOR_NAMES[PricePrefs.defaultColorIndex(context)])
            }
            val plCats = remember(plCatsVersion) { PriceStore.categories(PriceStore.load(context)) }
            if (plCats.isEmpty()) {
                Text(
                    "لسه مفيش تصنيفات — أي تصنيف تكتبه في صنف هياخد اللون الافتراضي فوق.",
                    style = MaterialTheme.typography.labelSmall
                )
            } else {
                for (cat in plCats) {
                    TextButton(onClick = {
                        PricePrefs.cycleCategoryColor(context, cat)
                        plCatsVersion++
                    }) {
                        Text("🎨 " + cat + ": " + PricePrefs.COLOR_NAMES[PricePrefs.categoryColorIndex(context, cat)])
                    }
                }
            }
            Text(
                "الإعدادات دي بتتطبّق على الأداة فورًا، والأداة نفسها في «كل الأدوات» ← «قائمة أسعار».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٠: جهات اتصال سريعة
        SettingsCard(query = q, title = "جهات اتصال سريعة") {
            Text("البلد الافتراضي ومفتاح الاتصال الدولي:", style = MaterialTheme.typography.labelMedium)
            QCountryPicker(selectedCode = qcCountry) { code ->
                qcCountry = code
                QContactPrefs.setDefaultCountry(context, code)
            }
            Text(
                "الرقم المحلي اللي بتكتبه بيتحوّل تلقائي للصيغة الدولية بمفتاح البلد ده قبل ما يتحفظ — مثال: 01012345678 مع مصر +20 يبقى +201012345678. وكل جهة تقدر تختار لها بلد تاني وقت الإضافة أو التعديل.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("فتح واتساب في التطبيق مباشرة (wa.me)", qcWaApp) { on ->
                qcWaApp = on
                QContactPrefs.setWhatsappApp(context, on)
            }
            Text(
                if (qcWaApp) "واتساب بيفتح على رابط wa.me (بيروح لتطبيق واتساب لو متثبت)."
                else "واتساب بيفتح على رابط الويب api.whatsapp.com.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("حفظ جهة الاتصال الجديدة تلقائيًا في جهات اتصال الهاتف", qcAutoPhone) { on ->
                qcAutoPhone = on
                QContactPrefs.setAutoSavePhone(context, on)
            }
            Text(
                "لما تضيف جهة اتصال سريعة من الأداة أو الويدجت أو النافذة الصغيرة، بتتحفظ كمان في جهات اتصال الموبايل على طول من غير ما تدوس زر — أول مرة بيطلب إذن جهات الاتصال. زر «📱 حفظ على الهاتف» فاضل موجود لو حبيت تحفظ جهة قديمة.",
                style = MaterialTheme.typography.labelSmall
            )
            // ٥٫٣٧: مكان الحفظ — الهاتف أو حساب جوجل
            var qcTarget537 by remember { mutableStateOf(QContactPrefs.saveTarget(context)) }
            var qcAccPerm537 by remember { mutableStateOf(QSave537.hasAccountsPermission(context)) }
            var qcGoogle537 by remember { mutableStateOf(QSave537.googleAccounts(context)) }
            var qcMoving537 by remember { mutableStateOf(false) }
            val qcAccLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                qcAccPerm537 = granted
                qcGoogle537 = if (granted) QSave537.googleAccounts(context) else emptyList()
            }
            Text("مكان الحفظ (للجهات الجديدة + النقل):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.FilterChip(
                    selected = qcTarget537 == "phone",
                    onClick = {
                        qcTarget537 = "phone"
                        QContactPrefs.setSaveTarget(context, "phone")
                        settings.setQcSaveTarget("phone")
                    },
                    label = { Text("📱 الهاتف") }
                )
                for (acc in qcGoogle537) {
                    val t = "google:" + acc
                    androidx.compose.material3.FilterChip(
                        selected = qcTarget537 == t,
                        onClick = {
                            qcTarget537 = t
                            QContactPrefs.setSaveTarget(context, t)
                            settings.setQcSaveTarget(t)
                        },
                        label = { Text("Google: " + acc) }
                    )
                }
                if (!qcAccPerm537) {
                    TextButton(onClick = { qcAccLauncher.launch(android.Manifest.permission.GET_ACCOUNTS) }) {
                        Text("اسمح بقراءة حسابات جوجل")
                    }
                }
            }
            if (qcAccPerm537 && qcGoogle537.isEmpty()) {
                Text("مفيش حساب جوجل مسجّل على الموبايل — الحفظ هيفضل على الهاتف.", style = MaterialTheme.typography.labelSmall)
            }
            Text(
                "لو مكان الحفظ حساب جوجل، الجهة الجديدة بتتسجل تحت الحساب ده وبتتزامن مع جهات اتصال جوجل. زر النقل بينسخ كل الجهات السريعة للمكان المختار وبعدين يشيل النسخة القديمة اللي التطبيق عملها في المكان التاني.",
                style = MaterialTheme.typography.labelSmall
            )
            OutlinedButton(
                enabled = !qcMoving537,
                onClick = {
                    qcMoving537 = true
                    scope.launch {
                        val pair = withContext(Dispatchers.IO) {
                            QSave537.moveAll(context, QContactPrefs.saveTarget(context))
                        }
                        qcMoving537 = false
                        ToastCompat.show(
                            context,
                            "اتنقلت ${pair.first} جهة" + (if (pair.second > 0) " وفشلت ${pair.second}" else "") + " ✓",
                            pair.first == 0
                        )
                    }
                }
            ) { Text("↔ انقل كل الجهات السريعة لـ " + QSave537.targetLabel(QContactPrefs.saveTarget(context))) }
            Text(
                "الحفظ على جوجل محتاج إذن قراءة الحسابات + إذن جهات الاتصال، والصفحة محتاجة نت أول مرة عشان تتزامن.",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "الأداة نفسها: «كل الأدوات» ← «📞 جهات اتصال سريعة»، وفي منيو الفقاعة، وفي البحث الشامل بالاسم أو الرقم. " +
                    "والويدجتس من الشاشة الرئيسية ← ويدجتس ← دفتري: «جهة اتصال سريعة» (اسم ورقم وزر اتصال)، و«٤ جهات اتصال» (٢×٢)، و«واتساب سريع» (بلد ورقم يفتح واتساب من غير حفظ).",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "٥٫٢٨ — ويدجت «واتساب سريع»: الضغط على الويدجت يفتح خانة الرقم فاضية والكيبورد ظاهر على طول عشان تكتب رقم جديد، " +
                    "وزرار القلم ✎ بيفتحها بالرقم القديم جاهز للتعديل أو الفتح.",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "٥٫٣٤ — ويدجت «إضافة جهة اتصال جديدة» تفضل فاضية دايمًا «+ جهة اتصال / دوس للكتابة» وكل دوسة تفتح نافذة إضافة جديدة (بعد الحفظ «تم الحفظ ✓» والرقم يروح للقايمة والويدجت تفضل فاضية). أداة «جهات اتصال سريعة» فيها زر «➕ ضيف جهة اتصال»، ودوسة على الجهة تفتح واتساب، ولكل جهة «📞 اتصال» و«💬 واتساب» و«✏️» تعديل و«🗑» حذف و«حط ويدجت» — يثبّت ويدجت على الشاشة الرئيسية باسم الجهة ورقمها وفيها زرا اتصال وواتساب.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢١: اختصارات الأيقونة
        SettingsCard(query = q, title = "اختصارات الأيقونة") {
            Text(
                "الاختصارات اللي بتظهر لما تضغط مطوّل على أيقونة دفتري في الشاشة الرئيسية: " +
                    "اختار حتى ٤ أدوات ورتّبهم بالأسهم — الاختيار والترتيب بيتطبقوا على المشغّل على طول.",
                style = MaterialTheme.typography.labelSmall
            )
            val allDefs = IconShortcuts.defs()
            val picked = iconChoice.mapNotNull { id -> allDefs.firstOrNull { it.id == id } }
            Text(
                "المختار: " + picked.size + " من " + IconShortcuts.MAX,
                style = MaterialTheme.typography.labelMedium
            )
            for (d in picked) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        d.emoji + "  " + d.label,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { moveIcon(d.id, true) }) { Text("▲") }
                    TextButton(onClick = { moveIcon(d.id, false) }) { Text("▼") }
                    TextButton(onClick = {
                        val next = iconChoice.filterNot { it == d.id }
                        iconChoice = next
                        IconShortcuts.setChosen(context, next)
                    }) { Text("✕") }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("أضف اختصار:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (d in allDefs.filter { it.id !in iconChoice }) {
                    TextButton(onClick = {
                        if (iconChoice.size >= IconShortcuts.MAX) {
                            ToastCompat.show(context, "الأقصى " + IconShortcuts.MAX + " اختصارات — شيل واحد الأول")
                        } else {
                            val next = iconChoice + d.id
                            iconChoice = next
                            IconShortcuts.setChosen(context, next)
                            ToastCompat.show(context, "اتضاف: " + d.label)
                        }
                    }) { Text("＋ " + d.emoji + " " + d.label) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    IconShortcuts.reset(context)
                    iconChoice = IconShortcuts.defaultIds
                    ToastCompat.show(context, "رجع للاختصارات الافتراضية")
                }) { Text("رجّع الافتراضي") }
            }
            Text(
                "الافتراضي: ملاحظة جديدة + تسجيل سريع (اللي في قايمة الاختصارات الثابتة كخطة بديلة).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫١٨: أدوات الفقاعة
        SettingsCard(query = q, title = "أدوات الفقاعة") {
            Text(
                "ترتيب الأدوات في منيو الفقاعة وفي المشغّل السريع: الأسهم بتقدّم وتأخّر، والمفتاح يخفي الأداة (والمخفي بيتشال من الاتنين، ويرجع لما تشغّله تاني). وفوق في المنيو فيه «📌 تثبيت»: تثبّت أهم ٧ أدوات فوق بترتيبها (▲▼) — والافتراضي لو مفيش تثبيت الأكثر استخدامًا.",
                style = MaterialTheme.typography.labelSmall
            )
            for (d in bubbleTools) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        d.emoji + "  " + d.label,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        BubbleTools.move(context, d.action, true)
                        bubbleTools = BubbleTools.orderedAll(context)
                        restartBubbleIfOn()
                    }) { Text("▲") }
                    TextButton(onClick = {
                        BubbleTools.move(context, d.action, false)
                        bubbleTools = BubbleTools.orderedAll(context)
                        restartBubbleIfOn()
                    }) { Text("▼") }
                    Switch(
                        checked = !bubbleHidden.contains(d.action),
                        onCheckedChange = { show ->
                            BubbleTools.setHidden(context, d.action, !show)
                            bubbleHidden = BubbleTools.hidden(context)
                            bubbleTools = BubbleTools.orderedAll(context)
                            restartBubbleIfOn()
                        }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    BubbleTools.reset(context)
                    bubbleTools = BubbleTools.orderedAll(context)
                    bubbleHidden = BubbleTools.hidden(context)
                    restartBubbleIfOn()
                    ToastCompat.show(context, "رجع الترتيب الافتراضي")
                }) { Text("رجّع الافتراضي") }
            }
        }

        // ------------------------------------------------ ٥٫٢٦: روابطي ووضع القراءة
        SettingsCard(query = q, title = "روابطي ووضع القراءة") {
            Text(
                "روابطي: الروابط المحفوظة في مكان واحد — شارك رابط ← دفتري، أو استخدم ويدجت «حفظ رابط»، أو الفقاعة، أو «＋ رابط». " +
                    "وضع القراءة بيفتح الرابط من غير إعلانات ولا صور، وفيه «اقرأ بصوت» و«احفظ النص كملاحظة» وتظليل بالألوان.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow(
                label = "اقترح «تحفظ الرابط ده؟» لما أفتح روابطي والحافظة فيها رابط",
                checked = settings.linkSuggest,
                onChange = { settings.setLinkSuggest(it) }
            )
            SwitchRow(
                label = "وضع القراءة ليلي",
                checked = settings.linkDark,
                onChange = { settings.setLinkDark(it) }
            )
            SwitchRow(
                label = "افتح الروابط في وضع القراءة (لو مقفول تفتح في المتصفح)",
                checked = settings.linkOpenInReader,
                onChange = { settings.setLinkOpenInReader(it) }
            )
            Text(
                "حجم خط وضع القراءة: ${settings.linkFont.roundToInt()}",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 6.dp)
            )
            Slider(
                value = settings.linkFont,
                onValueChange = { settings.setLinkFont(it) },
                valueRange = 14f..34f,
                steps = 19
            )
            Text(
                "ويدجتس روابطي: «حفظ رابط» ٢×١ بيحفظ رابط الحافظة بضغطة، و«روابطي» ٤×٢ بيعرض آخر ٤ روابط والدوس يفتح القارئ.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // -------------------------------------------------------- المظهر
        SettingsCard(query = q, title = "الوضع") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    ThemeMode.DARK to "داكن",
                    ThemeMode.LIGHT to "فاتح",
                    ThemeMode.AUTO to "تلقائي"
                ).forEach { pair ->
                    FilterChip(
                        selected = settings.theme == pair.first,
                        onClick = {
                            settings.click()
                            settings.setTheme(pair.first)
                        },
                        label = { Text(pair.second) }
                    )
                }
            }
        }

        SettingsCard(query = q, title = "ثيم الألوان") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Themes.items.forEach { item ->
                    FilterChip(
                        selected = settings.themeId == item.id,
                        onClick = {
                            settings.click()
                            settings.setThemeId(item.id)
                        },
                        label = { Text(item.name) }
                    )
                }
            }
        }

        SettingsCard(query = q, title = "خلفية ورقة المحرر") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PageStyles.items.forEach { item ->
                    FilterChip(
                        selected = settings.pageStyle == item.id,
                        onClick = {
                            settings.click()
                            settings.setPageStyle(item.id)
                        },
                        label = { Text(item.name) }
                    )
                }
            }
        }

        SettingsCard(query = q, title = "ويدجتس الشاشة الرئيسية") {
            Text(
                "اضغط مطوّل على مكان فاضي في الشاشة الرئيسية ← «ويدجتس» ← دفتري: " +
                    "الصلاة القادمة مع العدّاد، المسبحة بزر عدّ، ملاحظة سريعة، التسجيل السريع، ماسح المستندات، " +
                    "ويدجتس الرموز ٤×١ و٤×٢، ويدجت الملاحظة ١×١ و٤×١، قائمة أسعار، جهة اتصال سريعة و٤ جهات وواتساب سريع، " +
                    "لوحة اليوم وتذكيرات النهاردة وآخر الملاحظات وبحث سريع، وفي ٥٫٢٤: «استخراج نص ملف صوتي» و«OCR من الصور»، " +
                    "وفي ٥٫٣١: «قائمة التسجيلات» (٢×١)، وفي ٥٫٣٢: «الحسابات» (٣×٢) لكل حساب و«قصاصة» (٢×١).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        SettingsCard(query = q, title = "حجم خط المحرر: ${settings.editorFontSize.roundToInt()}") {
            Slider(
                value = settings.editorFontSize,
                onValueChange = { settings.setEditorFontSize(it) },
                valueRange = 12f..30f,
                steps = 17
            )
        }

        SettingsCard(query = q, title = "التبويب الافتراضي") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MainActivity.tabOptions.forEach { (key, label) ->
                    FilterChip(
                        selected = settings.defaultTab == key,
                        onClick = {
                            settings.click()
                            settings.setDefaultTab(key)
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        // ------------------------------------------------------- الفقاعة
        SettingsCard(query = q, title = "الفقاعة العائمة") {
            SwitchRow("تشغيل الفقاعة", bubbleOn) { toggleBubble(it) }
            Text("الحجم: ${settings.bubbleSize} نقطة")
            Slider(
                value = settings.bubbleSize.toFloat(),
                onValueChange = { settings.setBubbleSize(it.roundToInt()) },
                onValueChangeFinished = { restartBubbleIfOn() },
                valueRange = 24f..64f,
                steps = 39
            )
            Text("الشفافية: ${settings.bubbleAlpha}%")
            Slider(
                value = settings.bubbleAlpha.toFloat(),
                onValueChange = { settings.setBubbleAlpha(it.roundToInt()) },
                onValueChangeFinished = { restartBubbleIfOn() },
                valueRange = 20f..100f,
                steps = 15
            )
            SwitchRow("تخفيت أكتر وهي مش مستخدمة", settings.bubbleFade) {
                settings.setBubbleFade(it)
                restartBubbleIfOn()
            }
            SwitchRow("الفقاعة دايمة دايمًا (ترجع لوحدها بعد الريستارت والتحديث)", settings.bubbleAlive) { on ->
                settings.click()
                settings.setBubbleAlive(on)
                if (on && settings.bubble) BubbleService.start(context)
            }
            SwitchRow("تظهر عند لمس شريط الأدوات (الإشعار)", settings.bubbleOnStrip) { on ->
                settings.click()
                settings.setBubbleOnStrip(on)
            }
            SwitchRow("تظهر عند فتح التطبيق", settings.bubbleOnAppOpen) { on ->
                settings.click()
                settings.setBubbleOnAppOpen(on)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    settings.click()
                    if (!BubbleService.canDraw(context)) {
                        ToastCompat.show(context, "لازم تسمح «الظهور فوق التطبيقات» الأول", true)
                    } else {
                        if (!settings.bubble) {
                            settings.setBubble(true)
                            bubbleOn = true
                        }
                        BubbleService.restart(context)
                        ToastCompat.show(context, "الفقاعة اتعاد تشغيلها")
                    }
                }) { Text("إعادة تشغيل الفقاعة") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    settings.click()
                    settings.setBubbleSize(32)
                    settings.setBubbleAlpha(68)
                    restartBubbleIfOn()
                }) { Text("الحجم الافتراضي (٣٢/٦٨٪)") }
                TextButton(onClick = {
                    settings.click()
                    settings.setBubbleSize(28)
                    settings.setBubbleAlpha(60)
                    restartBubbleIfOn()
                }) { Text("أصغر وأخف") }
            }
            Text(
                "الفقاعة الداخلية (دايرة التنقّل جوه التطبيق) تفضل في المكان اللي بتسيبها فيه — تتسحب في أي اتجاه لأي مكان على الشاشة، ومكانها محفوظ ويرجع زي ما هو بعد إعادة الفتح. " +
                    "والفقاعة بتظهر فوق كل التطبيقات. «دايمة دايمًا»: الخدمة تفضل شغّالة في المقدمة وترجع لوحدها بعد إعادة تشغيل الموبايل وبعد تحديث التطبيق ولو النظام شال التطبيق من قايمة الأخيرة، " +
                    "وأي لمس لشريط الأدوات أو فتح للتطبيق يتأكد إنها ظاهرة. لو لسه بتتقفل (One UI): شيل تقييد البطارية عن دفتري (Battery → Unrestricted).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٩: شريط الأدوات (الإشعار)
        SettingsCard(query = q, title = "شريط الأدوات (الإشعار)") {
            SwitchRow("إشعار الأدوات في شريط الإشعارات", toolsNotifyOn) { on ->
                toolsNotifyOn = on
                settings.click()
                ToolsNotify.setOn(context, on)
            }
            Text(
                "اختر الأدوات اللي تظهر في الشريط ورتّبها: لكل أداة مفتاح تشغيل/إخفاء وزرارين ▲▼ للترتيب. " +
                    "«قارئ PDF» بيفتح آخر ملف PDF فتحته (أو يفتح اختيار ملف لو مفيش)، و«ملاحظة سريعة» نافذة كتابة سريعة فوق أي تطبيق. " +
                    "إشعار صغير ثابت من غير صوت، واختيارك محفوظ وبيتعاد بعد إعادة التشغيل وبعد تحديث التطبيق.",
                style = MaterialTheme.typography.labelSmall
            )
            Text("عدد الأزرار في الصف:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val perRowOpts = listOf("6" to "٦ (٦+٦)", "7" to "٧ (٧+٧)", "8" to "٨ (٨+٨)")
                for ((id, label) in perRowOpts) {
                    FilterChip(
                        selected = stripPerRow == id.toInt(),
                        onClick = {
                            settings.click()
                            stripPerRow = id.toInt()
                            ToolsNotify.setPerRow(context, id)
                            ToolsNotify.applyIfOn(context)
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("الحد الأقصى للرموز الظاهرة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val maxOpts = listOf("5" to "٥", "7" to "٧", "8" to "٨ (صف)", "10" to "١٠", "all" to "الكل ١٦")
                for ((id, label) in maxOpts) {
                    FilterChip(
                        selected = stripMax == id,
                        onClick = {
                            settings.click()
                            stripMax = id
                            ToolsNotify.setMaxOption(context, id)
                            ToolsNotify.applyIfOn(context)
                        },
                        label = { Text(label) }
                    )
                }
            }
            SwitchRow("رموز بس (من غير أسماء)", stripIconsOnly) { on ->
                settings.click()
                stripIconsOnly = on
                ToolsNotify.setIconsOnly(context, on)
                ToolsNotify.applyIfOn(context)
            }
            for (t in stripTools) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(t.label, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        settings.click()
                        ToolsNotify.move(context, t.id, true)
                        stripTools = ToolsNotify.ordered(context)
                        ToolsNotify.applyIfOn(context)
                    }) { Text("▲") }
                    TextButton(onClick = {
                        settings.click()
                        ToolsNotify.move(context, t.id, false)
                        stripTools = ToolsNotify.ordered(context)
                        ToolsNotify.applyIfOn(context)
                    }) { Text("▼") }
                    Switch(
                        checked = !stripHidden.contains(t.id),
                        onCheckedChange = { show ->
                            settings.click()
                            ToolsNotify.setHidden(context, t.id, !show)
                            stripHidden = ToolsNotify.hidden(context)
                            stripTools = ToolsNotify.ordered(context)
                            ToolsNotify.applyIfOn(context)
                        }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    settings.click()
                    ToolsNotify.reset(context)
                    stripTools = ToolsNotify.ordered(context)
                    stripHidden = ToolsNotify.hidden(context)
                    stripMax = ToolsNotify.maxOption(context)
                    stripPerRow = ToolsNotify.perRow(context)
                    stripIconsOnly = ToolsNotify.iconsOnly(context)
                    ToolsNotify.applyIfOn(context)
                    ToastCompat.show(context, "رجع الافتراضي")
                }) { Text("رجّع الافتراضي") }
            }
            Text(
                "الافتراضي: كل الأدوات بالترتيب في صفين (٨ فوق + ٨ تحت = ١٦): ملاحظة، تسجيل، قائمة التسجيلات، تذكيرات، كاميرا، معرض، بحث، مفكرة | روابطي، قارئ PDF، ملاحظة سريعة، الحسابات، حافظة النصوص، المسبحة، الحاسبة، الماسح — برموز بس، وأي تغيير (ترتيب/إخفاء/حد أقصى) بيتطبق على الشريط في الحال.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٩: الجديد
        SettingsCard(query = q, title = "٥٫٢٩: قارئ PDF والفقاعة وشريط الأدوات") {
            Text(
                "• قارئ PDF: «ملاءمة العرض» بعرض الشاشة ١٠٠٪ من غير هوامش، «ملاءمة الصفحة»، و«ملء الشاشة (قص الهوامش)» اللي بيقصّ الفراغ الأبيض " +
                    "ويكبّر المحتوى يغطي عرض وطول الشاشة — ورسالة طبقة النص بقت أيقونة ⓘ صغيرة في الشريط.\n" +
                    "• الفقاعة العائمة: «دايمة دايمًا» (افتراضيًا مفتوح) + «تظهر عند لمس شريط الأدوات» + «تظهر عند فتح التطبيق» + زرار «إعادة تشغيل الفقاعة».\n" +
                    "• شريط الأدوات (الإشعار): اختيار الأدوات وترتيبها (▲▼) وحد أقصى ٥/٧/١٠/الكل و«رموز بس»، وأداتين جديدتين: «قارئ PDF» و«ملاحظة سريعة» — ونفس الأدوات في الفقاعة واختصارات الويدجت.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣٠: الجديد
        SettingsCard(query = q, title = "٥٫٣٠: قارئ PDF والماسح") {
            Text(
                "• قارئ PDF: «ملء الشاشة تلقائيًا» (قص الهوامش) بقى الافتراضي — القارئ بيقصّ الفراغ الأبيض حوالين المحتوى " +
                    "ويكبّره يملأ عرض وطول الشاشة من غير فراغ رمادي أو أبيض كبير فوق أو تحت، في الوضع العادي وملء الشاشة وكل أوضاع العرض. " +
                    "ومفتاح «قص الهوامش (ملء الشاشة تلقائيًا)» في إعدادات قارئ PDF، و«ملاءمة الصفحة» و«ملاءمة العرض» زيهم زي الأول، والشريط العلوي بقى أرفع.\n" +
                    "• ماسح المستندات: كشف حدود الورقة تلقائيًا (أكبر شكل رباعي) + قص منظور + تحسين تلقائي (توازن أبيض وتباين وتنقية وتحويل لمستند أبيض وأسود) " +
                    "في الخلفية، فلتر «تلقائي» أول القايمة وعلى طول مع «مستند / أبيض وأسود / ملون / إضاءة»، «إعادة قص» بسحب الأركان الأربعة، «تدوير»، " +
                    "«حذف»، ترتيب الصفحات، «إضافة صفحة»، مقاس PDF «على قد الصورة» افتراضيًا أو A4، وأزرار «مشاركة» و«مشاركة إلى واتساب» و«حفظ على الهاتف» و«فتح». " +
                    "الماسح لسه فيه «أدرجها في ملاحظة» و«نص الصفحات» و«مسح الصفحات» زي ما هم.\n" +
                    "• كل إعدادات الماسح الجديدة في كارت «ماسح المستندات»، وبحث الإعدادات بيلاقيها بكلمة «ماسح المستندات».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣١: الجديد
        SettingsCard(query = q, title = "٥٫٣١: التسجيلات وأذكار الصلاة") {
            Text(
                "• «أذكار بعد الصلاة»: صفحة كروت — كل ذكر في كارت بعدّاد المتبقي، أي ضغطة على الكارت تنقص واحد، " +
                    "ولما يخلص ينتقل للذكر اللي بعده تلقائيًا، و«إعادة» ترجّع العدّادات وترجع لأول الشاشة، و«رجوع» للمسبحة الحرة.\n" +
                    "• «قائمة التسجيلات»: زرار جديد في الفقاعة العائمة وفي شريط الأدوات (الإشعار) وويدجت جديد على الشاشة الرئيسية — " +
                    "بيفتحوا قائمة التسجيلات على طول من غير ما يبدأوا تسجيل جديد.\n" +
                    "• كل تسجيل بقى له زر واحد «☰ أدوات التسجيل» بيفتح قايمة عمودية فيها كل أدواته (تشغيل، السرعة، اسم، ملاحظات، تحويل لنص، " +
                    "تفريغ تلقائي، اقتطاع، تقليم الصمت، إشارة، مشاركة/واتساب، دمج، استكمال، اربط بملاحظة، نقل لفولدر، تنزيل، حذف).\n" +
                    "• الأدوات الجديدة: «✂️ اقتطاع» بمقبضين بداية/نهاية مع «استرجاع»، «🧹 تقليم الصمت» من الأول والوسط والآخر، " +
                    "«📤 مشاركة/واتساب» للملف الصوتي أو نص التفريغ، و«🔖 إشارة» بتحفظ لحظة وترجع لها بضغطة.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("القايمة العمودية للتسجيل تفتح ناحية اليمين (قريبة من إيدك اليمين)", settings.recMenuRight) { on ->
                settings.click()
                settings.setRecMenuRight(on)
            }
            SwitchRow("أذكار بعد الصلاة: الانتقال تلقائيًا للذكر اللي بعده", settings.adhkarAutoNext) { on ->
                settings.click()
                settings.setAdhkarAutoNext(on)
            }
            Text("قوة تقليم الصمت:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("light" to "خفيف", "mid" to "متوسط", "strong" to "قوي").forEach { (id, label) ->
                    FilterChip(
                        selected = settings.recSilenceLevel == id,
                        onClick = {
                            settings.click()
                            settings.setRecSilenceLevel(id)
                        },
                        label = { Text(label) }
                    )
                }
            }
            SwitchRow("زر «استرجاع» بعد الاقتطاع أو تقليم الصمت", settings.recCutUndo) { on ->
                settings.click()
                settings.setRecCutUndo(on)
            }
            SwitchRow("إرفاق نص التفريغ مع الملف الصوتي عند المشاركة", settings.recShareText) { on ->
                settings.click()
                settings.setRecShareText(on)
            }
            SwitchRow("أسماء الإشارات تتكتب تلقائيًا بوقتها", settings.recMarkAutoLabel) { on ->
                settings.click()
                settings.setRecMarkAutoLabel(on)
            }
        }

        // ------------------------------------------------ ٥٫٣٢: الجديد
        SettingsCard(query = q, title = "الحسابات") {
            val acctList = remember(acctTick) { AccountsStore.load(context) }
            if (acctList.isEmpty()) {
                Text("لسه مفيش حسابات — اعمل حساب وسمّي عدّاداته زي ما تحب.", style = MaterialTheme.typography.labelSmall)
            } else {
                for (a in acctList) {
                    Text(
                        "• " + a.name + " — " + a.counters.joinToString("، ") { c ->
                            c.name + ": " + (if (c.type == "sum") AccountsStore.money(AccountsStore.valueOf(c)) else AccountsStore.countText(c.count))
                        }.ifBlank { "بدون عدّادات" },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    settings.click()
                    showAccounts = true
                }) { Text("افتح الحسابات") }
                TextButton(onClick = {
                    settings.click()
                    val mgr = AppWidgetManager.getInstance(context)
                    val ok = runCatching { mgr.isRequestPinAppWidgetSupported }.getOrDefault(false)
                    if (ok) {
                        val comp = ComponentName(context, AccountsWidgetProvider::class.java)
                        runCatching { mgr.requestPinAppWidget(comp, null, null) }
                        ToastCompat.show(context, "اختار الحساب اللي الويدجت هيعرضه")
                    } else {
                        ToastCompat.show(context, "من الشاشة الرئيسية: مطوّل ← ويدجتس ← دفتري: الحسابات", true)
                    }
                }) { Text("ثبّت ويدجت الحسابات") }
            }
            SwitchRow("إظهار إجمالي الشهر", settings.accountsShowMonth) { on ->
                settings.click()
                settings.setAccountsShowMonth(on)
                runCatching { AccountsWidgets.updateAll(context) }
            }
            Text(
                "الويدجت: لكل حساب ويدجت لوحدها — وقت الإضافة تختار الحساب (أو ✎ على الويدجت يغيّره)، " +
                    "وبتعرض العدّادين وزرار ＋ لكل واحد.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        SettingsCard(query = q, title = "ملفاتي") {
            val mineCount = remember(acctTick) { MyFilesStore.load(context).size }
            Text(
                "«ملفاتي»: كل ملف اتحفظ من واتساب أو أي تطبيق بزر «احفظ في دفتري» — $mineCount ملف. " +
                    "بحث بالاسم أو بالكلام جوه الملف، فتح، مشاركة، وقراءة بصوت.",
                style = MaterialTheme.typography.labelSmall
            )
            TextButton(onClick = {
                settings.click()
                showMyFiles = true
            }) { Text("افتح ملفاتي") }
        }

        SettingsCard(query = q, title = "٥٫٣٢: الجديد") {
            Text(
                "• «الحسابات»: حسابات وعدّادات بأي أسماء — عدّاد أرقام (＋/− أو تكتب 31.5) وعدّاد مبالغ " +
                    "بتتجمع بتاريخ ووقت وملاحظة، «↩ تراجع»، و«إظهار إجمالي الشهر» اختياري.\n" +
                    "• ويدجت «الحسابات» لكل حساب (تختار الحساب وقت الإضافة) + ويدجت «قصاصة».\n" +
                    "• «ملفاتي»: احفظ أي ملف من واتساب بزر «احفظ في دفتري» وبحث وفتح ومشاركة وقراءة بصوت.\n" +
                    "• «قصاصة سريعة» من الفقاعة أو ويدجت «قصاصة» بتتحفظ في قسم «قصاصات» جوه الملاحظات.\n" +
                    "• أدوات جديدة في كل الأدوات والفقاعة وشريط الأدوات (الحسابات).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // --------------------------------------------- الصوت والاهتزاز
        SettingsCard(query = q, title = "الصوت والاهتزاز") {
            SwitchRow("صوت أزرار التطبيق", settings.buttonSound) { settings.setButtonSound(it) }
            Text("نغمة أزرار الحاسبة (دوس على النغمة تسمعها):", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0..2) {
                    FilterChip(
                        selected = calcSoundSet == i,
                        onClick = {
                            calcSoundSet = i
                            CalcStore.setSound(context, i)
                            if (settings.buttonSound) CalcSound.preview(i)
                        },
                        label = { Text(CalcSound.names[i], style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            SwitchRow("اهتزاز الأزرار", settings.vibration) { settings.setVibration(it) }
            SwitchRow("اهتزاز المنبه والأذان", settings.alarmVibration) { settings.setAlarmVibration(it) }
            SwitchRow("تجاوز الصامت (الأذان يبان في وضع عدم الإزعاج)", settings.bypassSilent) {
                settings.setBypassSilent(it)
                Notify.tryBypassDnd(context, it)
            }
            Text(
                "الأذان بيشتغل على مسار صوت المنبه (Alarm)، فبيرنّ حتى لو الميديا واطية. عشان يبان في وضع «عدم الإزعاج»، اسمح لدفتري بـ«الوصول لوضع عدم الإزعاج» من إعدادات النظام.",
                style = MaterialTheme.typography.labelSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    } catch (e: Exception) {
                        ToastCompat.show(context, "افتح إعدادات النظام: الصوت → عدم الإزعاج", true)
                    }
                }) { Text("السماح بتجاوز عدم الإزعاج") }
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS))
                    } catch (e: Exception) {
                    }
                }) { Text("إعدادات الصوت") }
            }
        }

        // -------------------------------------------------------- الأذان
        SettingsCard(query = q, title = "الأذان") {
            Text(
                "الملف الحالي: " + (settings.adhanName.ifBlank { "نغمة المنبه الافتراضية" }),
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { adhanPicker.launch(arrayOf("audio/*")) }) {
                    Text("اختار ملف الأذان")
                }
                TextButton(onClick = {
                    settings.setAdhan("", "")
                    ToastCompat.show(context, "رجعت للنغمة الافتراضية")
                }) { Text("رجّع الافتراضي") }
            }
            Text(
                "تقدر تختار أي ملف صوت من الجهاز (mp3 / m4a / wav / ogg) — بيتنسخ جوه التطبيق وبيشتغل من غير إنترنت.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(8.dp))
            Text("أذان مخصوص لكل صلاة (اختياري):", style = MaterialTheme.typography.labelMedium)
            val adhanStamp = settings.adhanVersion
            for (key in PrayerAlarms.keys) {
                val name = settings.adhanNameFor(key)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        PrayerAlarms.labelOf(key) + ": " + (name.ifBlank { "الأذان العام" }),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        adhanTarget = key
                        adhanPicker.launch(arrayOf("audio/*"))
                    }) { Text(if (name.isBlank()) "اختار" else "غيّر") }
                    if (name.isNotBlank()) {
                        TextButton(onClick = { settings.clearAdhanFor(key) }) { Text("✕") }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("تنبيه قبل الأذان:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0, 5, 10, 15, 30).forEach { minutes ->
                    FilterChip(
                        selected = settings.reminderMinutes == minutes,
                        onClick = {
                            settings.click()
                            settings.setReminderMinutes(minutes)
                            reschedulePrayer()
                        },
                        label = { Text(if (minutes == 0) "بدون" else "$minutes د", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            SwitchRow("إشعار التنبيه المسبق", settings.preAlert) {
                settings.setPreAlert(it)
                reschedulePrayer()
            }
            Spacer(Modifier.height(6.dp))
            var btAdhanOn by remember { mutableStateOf(AdhanExtras.bluetoothOn(context)) }
            var autoSilentOn by remember { mutableStateOf(AdhanExtras.autoSilentOn(context)) }
            SwitchRow("الأذان على البلوتوث/السماعة المتصلة", btAdhanOn) { on ->
                settings.click()
                btAdhanOn = on
                AdhanExtras.setBluetoothOn(context, on)
            }
            SwitchRow("صامت تلقائي وقت الأذان (يرجع بعده)", autoSilentOn) { on ->
                settings.click()
                if (on && !AdhanExtras.canSilence(context)) {
                    autoSilentOn = false
                    AdhanExtras.setAutoSilentOn(context, false)
                    ToastCompat.show(context, "لازم تسمح لدفتري بـ«الوصول لوضع عدم الإزعاج» الأول", true)
                } else {
                    autoSilentOn = on
                    AdhanExtras.setAutoSilentOn(context, on)
                    ToastCompat.show(
                        context,
                        if (on) "هيتحوّل صامت وقت الأذان ويرجع بعده" else "الصامت التلقائي اتقفل"
                    )
                }
            }
            if (!AdhanExtras.canSilence(context)) {
                Text(
                    "إذن «الوصول لوضع عدم الإزعاج» مش مسموح، فالصامت التلقائي مش هيشتغل. بتسمحه من زرار «السماح بتجاوز عدم الإزعاج» فوق.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Text("مدة التأجيل من إشعار المنبه:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 15).forEach { m ->
                    FilterChip(
                        selected = settings.snoozeMinutes == m,
                        onClick = {
                            settings.click()
                            settings.setSnoozeMinutes(m)
                        },
                        label = { Text("$m د", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        // -------------------------------------------------------- الصلاة
        SettingsCard(query = q, title = "الصلاة والموقع") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PrayerTimes.methods.forEach { m ->
                    FilterChip(
                        selected = settings.prayerMethod == m.id,
                        onClick = {
                            settings.click()
                            settings.setPrayerMethod(m.id)
                            reschedulePrayer()
                        },
                        label = { Text(m.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "مصدر الموقع: " + when (settings.locationSource) {
                    "gps" -> "موقعي الحالي (GPS)"
                    "city" -> "مدينة جاهزة"
                    else -> "إحداثيات مكتوبة"
                } + " • " + settings.cityName,
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    if (LocationHelper.hasPermission(context)) {
                        LocationHelper.requestOnce(context) { loc ->
                            if (loc == null) {
                                locationMessage = "مش قادر أحدد موقعك دلوقتي"
                            } else {
                                settings.setGpsLocation(loc.latitude, loc.longitude, LocationHelper.deviceTzHours())
                                reschedulePrayer()
                                locationMessage = "اتحدّد موقعك"
                            }
                        }
                    } else {
                        locationPermission.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }) { Text("📍 حدد موقعي") }
            }
            if (locationMessage.isNotBlank()) {
                Text(locationMessage, style = MaterialTheme.typography.labelSmall)
            }
            Text(
                "تقدر تختار مدينتك وطريقة الحساب من تبويب «الصلاة».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------------ الملاحظات
        SettingsCard(query = q, title = "الملاحظات") {
            Text("طريقة عرض القائمة:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = settings.noteListMode == "lines",
                    onClick = {
                        settings.click()
                        settings.setNoteListMode("lines")
                    },
                    label = { Text("أسطر") }
                )
                FilterChip(
                    selected = settings.noteListMode == "dots",
                    onClick = {
                        settings.click()
                        settings.setNoteListMode("dots")
                    },
                    label = { Text("نقاط") }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("الترتيب الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SortMode.notes.forEach { pair ->
                    FilterChip(
                        selected = settings.noteSort == pair.first,
                        onClick = {
                            settings.click()
                            settings.setNoteSort(pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            SwitchRow("الحفظ التلقائي", settings.autosave) { settings.setAutosave(it) }
            SwitchRow("عدّاد الكلمات", settings.wordCount) { settings.setWordCount(it) }
            SwitchRow("اقتراح عنوان من أول سطر", settings.autoTitle) { settings.setAutoTitle(it) }
            SwitchRow("تحويل الملاحظات لمهام", settings.noteTasks) { settings.setNoteTasks(it) }
            SwitchRow("شريحة «ذكّرني؟» من نص الملاحظة", settings.smartReminder) { settings.setSmartReminder(it) }
            SwitchRow("قفل التطبيق عند الفتح", settings.appLock) { on ->
                if (on && !NoteLock.canLock(context)) {
                    settings.setAppLock(false)
                    ToastCompat.show(context, "لازم يكون على الموبايل قفل شاشة أو بصمة", true)
                } else {
                    settings.setAppLock(on)
                }
            }
        }

        // ----------------------------------------------------- التسجيلات
        SettingsCard(query = q, title = "التسجيلات") {
            Text("الترتيب الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SortMode.recordings.forEach { pair ->
                    FilterChip(
                        selected = settings.recSort == pair.first,
                        onClick = {
                            settings.click()
                            settings.setRecSort(pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        // -------------------------------------------------------- ضغط الصور
        SettingsCard(query = q, title = "ضغط الصور") {
            var imgQuality by remember { mutableStateOf(ExtraPrefs.int(context, "img_quality", 72)) }
            var imgMaxPx by remember { mutableStateOf(ExtraPrefs.int(context, "img_max_px", 1600)) }
            var shrinkBusy by remember { mutableStateOf(false) }
            var shrinkReport by remember { mutableStateOf("") }
            Text("جودة الصورة بعد الضغط:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(60 to "أصغر", 72 to "متوازن", 85 to "أعلى").forEach { pair ->
                    FilterChip(
                        selected = imgQuality == pair.first,
                        onClick = {
                            settings.click()
                            imgQuality = pair.first
                            ExtraPrefs.putInt(context, "img_quality", pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text("أقصى مقاس للصورة:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1280, 1600, 2048).forEach { px ->
                    FilterChip(
                        selected = imgMaxPx == px,
                        onClick = {
                            settings.click()
                            imgMaxPx = px
                            ExtraPrefs.putInt(context, "img_max_px", px)
                        },
                        label = { Text("$px بكسل", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            TextButton(
                enabled = !shrinkBusy,
                onClick = {
                    settings.click()
                    shrinkBusy = true
                    shrinkReport = ""
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            ImageShrink.shrink(context, imgQuality, imgMaxPx)
                        }
                        val savedMb = (r.before - r.after) / (1024.0 * 1024.0)
                        shrinkReport = if (r.files == 0) {
                            "مفيش صور كبيرة محتاجة ضغط"
                        } else {
                            "اتضغطت " + r.files + " صورة واتوفّر " + "%.1f".format(savedMb) + " ميجا"
                        }
                        shrinkBusy = false
                    }
                }
            ) { Text(if (shrinkBusy) "بيضغط..." else "اضغط كل الصور دلوقتي") }
            if (shrinkReport.isNotBlank()) {
                Text(shrinkReport, style = MaterialTheme.typography.labelSmall)
            }
            Text(
                "بيأثر على صور الملاحظات (JPEG) — الصور الكبيرة بس، والصغيرة بتتسيب زي ما هي. نفس الإعداد بيتستخدم في «إحصائيات» جوه الأدوات.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ تشفير الملاحظات
        SettingsCard(query = q, title = "تشفير الملاحظات") {
            var encOn by remember { mutableStateOf(NoteCrypto.isOn(context)) }
            var showSet by remember { mutableStateOf(false) }
            var showOff by remember { mutableStateOf(false) }
            var p1 by remember { mutableStateOf("") }
            var p2 by remember { mutableStateOf("") }
            var msg by remember { mutableStateOf("") }
            Text(
                if (encOn) {
                    "التشفير مفعّل: كل ملفات الملاحظات والنسخ القديمة مشفّرة على الجهاز (AES-256)، ومحتاج كلمة السر كل مرة تفتح التطبيق."
                } else {
                    "التشفير مقفول: الملاحظات محفوظة نص عادي جوه ملفات التطبيق."
                },
                style = MaterialTheme.typography.labelSmall
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    settings.click()
                    p1 = ""
                    p2 = ""
                    msg = ""
                    showSet = true
                }) { Text(if (encOn) "غيّر كلمة السر" else "شغّل التشفير") }
                if (encOn) {
                    TextButton(onClick = {
                        settings.click()
                        NoteCrypto.lock()
                        msg = "اتقفل — هيطلب كلمة السر تاني"
                    }) { Text("اقفل دلوقتي") }
                    TextButton(onClick = {
                        settings.click()
                        p1 = ""
                        msg = ""
                        showOff = true
                    }) { Text("اقفل التشفير") }
                }
            }
            Text(
                "⚠️ لو نسيت كلمة السر مفيش طريقة ترجّع بيها الملاحظات: مفيش كلمة سر بديلة ولا استرجاع، والنسخة الاحتياطية بتتفتح بنفس الكلمة — خزّنها في مكان آمن.",
                style = MaterialTheme.typography.labelSmall
            )
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(msg, style = MaterialTheme.typography.labelSmall)
            }
            if (showSet) {
                AlertDialog(
                    onDismissRequest = { showSet = false },
                    title = { Text(if (encOn) "كلمة سر جديدة" else "تشفير الملاحظات") },
                    text = {
                        Column {
                            Text(
                                "اختار كلمة سر (٤ حروف على الأقل) واحفظها في مكان آمن.",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = p1,
                                textStyle = dirTextStyle(p1),
                                onValueChange = { p1 = it },
                                label = { Text("كلمة السر") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = p2,
                                textStyle = dirTextStyle(p2),
                                onValueChange = { p2 = it },
                                label = { Text("تأكيد كلمة السر") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                            )
                            if (msg.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            when {
                                p1.length < 4 -> msg = "كلمة السر قصيرة — ٤ حروف على الأقل"
                                p1 != p2 -> msg = "الكلمتين مش زي بعض"
                                else -> {
                                    val ok = NoteCrypto.enable(context, p1)
                                    encOn = NoteCrypto.isOn(context)
                                    showSet = false
                                    msg = if (ok) {
                                        "التشفير اتفعّل وكل الملاحظات اتشفّرت"
                                    } else {
                                        "مش قادر أشفّر الملفات — اتأكد إن فيه مساحة"
                                    }
                                    p1 = ""
                                    p2 = ""
                                }
                            }
                        }) { Text(if (encOn) "غيّر" else "شغّل") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showSet = false }) { Text("إلغاء") }
                    }
                )
            }
            if (showOff) {
                AlertDialog(
                    onDismissRequest = { showOff = false },
                    title = { Text("اقفل التشفير") },
                    text = {
                        Column {
                            Text(
                                "اكتب كلمة السر عشان نفك تشفير الملاحظات (ترجع نص عادي).",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = p1,
                                textStyle = dirTextStyle(p1),
                                onValueChange = { p1 = it },
                                label = { Text("كلمة السر") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                            )
                            if (msg.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    msg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            if (p1.isBlank()) {
                                msg = "اكتب كلمة السر"
                            } else {
                                val ok = NoteCrypto.disable(context, p1)
                                if (ok) {
                                    encOn = false
                                    showOff = false
                                    msg = "التشفير اتقفل والملاحظات رجعت نص عادي"
                                    p1 = ""
                                } else {
                                    msg = "كلمة السر غلط"
                                }
                            }
                        }) { Text("اقفل") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showOff = false }) { Text("إلغاء") }
                    }
                )
            }
        }

        // -------------------------------------------------------- الحاسبة
        SettingsCard(query = q, title = "الحاسبة") {
            Text("وضع البداية:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("K1" to "بسيطة (K1)", "K2" to "متقدمة (K2)").forEach { pair ->
                    FilterChip(
                        selected = CalcStore.mode(context) == pair.first,
                        onClick = {
                            settings.click()
                            CalcStore.setMode(context, pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onOpenTab(MainActivity.TAB_TOOLS) }) { Text("افتح الحاسبة") }
                TextButton(onClick = {
                    CalcStore.setTape(context, emptyList())
                    ToastCompat.show(context, "شريط العمليات اتفضّى")
                }) { Text("افضي شريط العمليات") }
            }
            Text(
                "صوت أزرار الحاسبة واختيار النغمة في كارت «الصوت والاهتزاز» فوق.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // --------------------------------------------------------- الماسح
        SettingsCard(query = q, title = "ماسح المستندات") {
            SwitchRow("قص وتحسين تلقائي (يكشف حدود الورقة ويظبّط الصورة)", settings.scanAuto) { on ->
                settings.click()
                settings.setScanAuto(on)
            }
            Text("مقاس صفحة الـPDF:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = settings.scanPdfSize == "image",
                    onClick = {
                        settings.click()
                        settings.setScanPdfSize("image")
                    },
                    label = { Text("على قد الصورة") }
                )
                FilterChip(
                    selected = settings.scanPdfSize == "a4",
                    onClick = {
                        settings.click()
                        settings.setScanPdfSize("a4")
                    },
                    label = { Text("A4") }
                )
            }
            Text("جودة حفظ الصفحة الممسوحة:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(75 to "أصغر", 85 to "متوازن", 92 to "أعلى جودة").forEach { pair ->
                    FilterChip(
                        selected = ExtraPrefs.int(context, "scan_quality", 92) == pair.first,
                        onClick = {
                            settings.click()
                            ExtraPrefs.putInt(context, "scan_quality", pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onOpenTab(MainActivity.TAB_SCANNER) }) { Text("افتح الماسح") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_TOOLS) }) { Text("صور ← PDF") }
            }
            Text(
                "الماسح بيصور أو يستورد الورقة، بيلاقي حدودها لوحده ويقصّها ويحسّنها في الخلفية: " +
                    "فلاتر «تلقائي / مستند / أبيض وأسود / ملون / إضاءة»، «إعادة قص» بسحب الأركان الأربعة، «تدوير»، «حذف»، " +
                    "ترتيب الصفحات، و«إضافة صفحة». " +
                    "الـPDF بيطلع بمقاس «على قد الصورة» (من غير هوامش — الصورة بتملأ الصفحة وعرض الشاشة) افتراضيًا أو A4 (نفس الاختيار في «صور ← PDF»)، " +
                    "وبيتعمل «مشاركة» و«مشاركة إلى واتساب» و«حفظ على الهاتف» (Downloads/Pictures) و«فتح». " +
                    "الصفحات بتتحفظ في files/images والملف في cache/exports.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------------- المسجل
        SettingsCard(query = q, title = "المسجل") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onOpenTab(MainActivity.TAB_RECORDER) }) { Text("افتح المسجل") }
                TextButton(onClick = { onOpenTab(MainActivity.TAB_TOOLS) }) { Text("تحويل لـ WAV") }
            }
            // ٥٫٣٣: نفس إعدادات المسجّل اللي بتفتح من زر ⚙ في شاشة التسجيلات
            RecSettingsPanel(settings)
            // ٥٫٣٥: خطوة القفز + إظهار/إخفاء عناصر في قايمة التسجيلات
            Text("خطوة القفز في مشغّل التسجيلات:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (sec in V535Rec.skipOptions) {
                    FilterChip(
                        selected = settings.recSkipSec == sec,
                        onClick = { settings.click(); settings.setRecSkipSec(sec) },
                        label = { Text("$sec ثانية", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            SwitchRow("إظهار نص التفريغ في قايمة التسجيلات", settings.recShowTranscript) { on ->
                settings.click()
                settings.setRecShowTranscript(on)
            }
            SwitchRow("إظهار تفاصيل التسجيل (المدة/الحجم/التاريخ)", settings.recShowMeta) { on ->
                settings.click()
                settings.setRecShowMeta(on)
            }
            Text(
                "التسجيلات بتتخزن في files/recordings. أدوات القص والعلامات والتفريغ للنص جوه شاشة المسجل، وتحويل الصيغة من «تحويل التسجيلات» في الأدوات.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣٥: PDF من صور — مكان الحفظ
        SettingsCard(query = q, title = "PDF من صور: مكان الحفظ") {
            Text(
                "المكان اللي «إنشاء وحفظ» بيحفظ فيه الـPDF. الافتراضي Download/Daftari.",
                style = MaterialTheme.typography.labelSmall
            )
            TextButton(onClick = {
                settings.click()
                val mgr = AppWidgetManager.getInstance(context)
                val ok = runCatching { mgr.isRequestPinAppWidgetSupported }.getOrDefault(false)
                if (ok) {
                    val comp = ComponentName(context, ImagesPdfWidgetProvider::class.java)
                    runCatching { mgr.requestPinAppWidget(comp, null, null) }
                } else {
                    ToastCompat.show(context, "من الشاشة الرئيسية: مطوّل ← ويدجتس ← دفتري: PDF من صور", true)
                }
            }) { Text("ثبّت ويدجت PDF من صور") }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (f in V535.folderOptions()) {
                    FilterChip(
                        selected = settings.pdfSaveFolder == f,
                        onClick = { settings.click(); settings.setPdfSaveFolder(f) },
                        label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            var pdfFolderText by remember { mutableStateOf(settings.pdfSaveFolder) }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = pdfFolderText,
                    textStyle = dirTextStyle(pdfFolderText),
                    onValueChange = { pdfFolderText = it },
                    label = { Text("أو اكتب مجلد جوه Download (مثلاً Download/فواتير)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    settings.click()
                    settings.setPdfSaveFolder(pdfFolderText)
                    pdfFolderText = settings.pdfSaveFolder
                    ToastCompat.show(context, "مكان الحفظ: " + settings.pdfSaveFolder)
                }) { Text("حفظ") }
            }
        }

        // ----------------------------------------------------- الاختصارات
        SettingsCard(query = q, title = "الاختصارات") {
            Text(
                "• الفقاعة العائمة في التطبيق: منيو مختصر بالأهم فوق (ملاحظة جديدة ← تسجيل صوتي ← ماسح ← صلاة ← مسبحة ← أدوات)، والإعدادات والبقية تحت الخط الفاصل.\n" +
                    "• الفقاعة فوق كل التطبيقات: دوسة واحدة تفتح النافذة السريعة من أي تطبيق، والضغطة المطوّلة تفتح كل الأدوات.\n" +
                    "• الويدجتس: ٥ ويجتس على الشاشة الرئيسية (الصلاة القادمة، المسبحة، ملاحظة سريعة، تسجيل سريع، ماسح).\n" +
                    "• مشاركة من أي تطبيق: ابعت نص أو صورة لدفتري فبتتحول ملاحظة جديدة على طول.\n" +
                    "• في الأدوات والملاحظات في السلة: دوسة مطوّلة بتثبّت أو تفتح خيارات إضافية.",
                style = MaterialTheme.typography.labelSmall
            )
            TextButton(onClick = {
                settings.click()
                view = "guide"
            }) { Text("افتح دليل الاستخدام") }
        }

        // ------------------------------------------------ ٥٫٢١: فحص الاعتماد
        SettingsCard(query = q, title = "فحص الاعتماد") {
            val tick = remindTick
            val notifOk = remember(tick) { ReminderCheck.notificationsOn(context) }
            val exactOk = remember(tick) { ReminderCheck.exactAlarmsOk(context) }
            val batteryOk = remember(tick) { ReminderCheck.batteryOk(context) }
            Text(
                "المنبهات والتذكيرات والأذان محتاجة الصلاحيات دي عشان تشتغل في وقتها حتى لو الموبايل نايم أو مقفول.",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                (if (notifOk) "✅" else "⚠️") + " الإشعارات: " + (if (notifOk) "مفعّلة" else "ناقصة"),
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    if (!notifOk) {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            ReminderCheck.notificationSettings(context)
                        }
                    } else {
                        ReminderCheck.notificationSettings(context)
                    }
                    remindTick++
                }) { Text(if (notifOk) "إعدادات الإشعارات" else "اسمح بالإشعارات") }
            }
            Text(
                (if (exactOk) "✅" else "⚠️") + " المنبهات الدقيقة: " + (if (exactOk) "مفعّلة" else "ناقصة"),
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    ReminderCheck.exactAlarmSettings(context)
                    remindTick++
                }) { Text(if (exactOk) "إعدادات المنبهات الدقيقة" else "اسمح بالمنبهات الدقيقة") }
            }
            Text(
                (if (batteryOk) "✅" else "⚠️") + " استثناء البطارية: " + (if (batteryOk) "مفعّل" else "ناقص"),
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    ReminderCheck.batterySettings(context)
                    remindTick++
                }) { Text(if (batteryOk) "إعدادات البطارية" else "اسمح بالعمل في الخلفية") }
                TextButton(onClick = { remindTick++ }) { Text("🔄 افحص تاني") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    ReminderCheck.rescheduleAll(context)
                    ToastCompat.show(context, "اتعادت جدولة كل التنبيهات")
                }) { Text("إعادة الجدولة الآن") }
                TextButton(onClick = {
                    val at = ReminderCheck.scheduleTestAlarm(context)
                    ToastCompat.show(context, "هيرنّ بعد دقيقة — " + Tools.clock(at))
                }) { Text("⏰ جرّب منبه بعد دقيقة") }
            }
            Text(
                "إعادة التشغيل أو تحديث التطبيق بيعيدوا جدولة المنبهات والتذكيرات والأذان وتنبيهات الأماكن وتاريخ الملاحظات تلقائيًا.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢١: شارك إلى دفتري
        SettingsCard(query = q, title = "شارك إلى دفتري") {
            Text(
                "من أي تطبيق (واتساب، المتصفح، المعرض) اضغط «مشاركة» واختار «دفتري»: " +
                    "النص أو الصورة أو ملف PDF بيتحفظ ملاحظة جديدة على طول — وعنصر أو أكثر في نفس الوقت.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("افتح الملاحظة بعد المشاركة", shareOpen) { on ->
                shareOpen = on
                SharePrefs.setOpenAfterShare(context, on)
            }
            Text("فولدر الملاحظات المشتركة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = shareFolder.isBlank(),
                    onClick = {
                        shareFolder = ""
                        SharePrefs.setFolder(context, "")
                    },
                    label = { Text("الافتراضي", style = MaterialTheme.typography.labelSmall) }
                )
                for (f in noteFolders) {
                    FilterChip(
                        selected = shareFolder == f,
                        onClick = {
                            shareFolder = f
                            SharePrefs.setFolder(context, f)
                        },
                        label = { Text(f, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text(
                "«الافتراضي» = نفس «الفولدر الافتراضي للتسجيل» من قسم «تخصيص» " +
                    (if (shareFolder.isBlank()) " (دلوقتي: " + SharePrefs.folder(context).ifBlank { "بدون فولدر" } + ")." else " — لكن إنت اخترت فولدر مخصوص للمشاركة."),
                style = MaterialTheme.typography.labelSmall
            )
        }

        // --------------------------------------------------- سلة المهملات
        SettingsCard(query = q, title = "سلة المهملات") {
            Text("مدة الاحتفاظ بالمحذوف:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "للأبد", 7 to "٧ أيام", 30 to "٣٠ يوم", 90 to "٩٠ يوم").forEach { pair ->
                    FilterChip(
                        selected = settings.trashDays == pair.first,
                        onClick = {
                            settings.click()
                            settings.setTrashDays(pair.first)
                        },
                        label = { Text(pair.second, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Text(
                "الحذف بينقل الملاحظة أو التسجيل للسلة الأول، ومفيش حذف نهائي غير لما تفضّي السلة أو تخلص المدة.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // -------------------------------------------------------- الأذونات
        SettingsCard(query = q, title = "الأذونات") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        ToastCompat.show(context, "الإشعارات مفعّلة تلقائيًا")
                    }
                }) { Text("الإشعارات") }

                TextButton(onClick = {
                    try {
                        if (Build.VERSION.SDK_INT >= 31) {
                            context.startActivity(
                                Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            )
                        } else {
                            ToastCompat.show(context, "المنبهات الدقيقة مفعّلة")
                        }
                    } catch (e: Exception) {
                        ToastCompat.show(context, "افتح إعدادات النظام: المنبهات والتذكيرات", true)
                    }
                }) { Text("المنبهات الدقيقة") }

                TextButton(onClick = {
                    if (LocationHelper.hasPermission(context)) {
                        ToastCompat.show(context, "إذن الموقع مفعّل")
                    } else {
                        locationPermission.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }) { Text("الموقع") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    try {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                        )
                    } catch (e: Exception) {
                        ToastCompat.show(context, "اتفضل من إعدادات النظام", true)
                    }
                    overlayGranted = BubbleService.canDraw(context)
                }) { Text("فوق التطبيقات") }

                TextButton(onClick = {
                    try {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        )
                    } catch (e: Exception) {
                        ToastCompat.show(context, "اتفضل من إعدادات النظام", true)
                    }
                }) { Text("إلغاء تقييد البطارية") }

                TextButton(onClick = {
                    try {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                .setData(Uri.parse("package:" + context.packageName))
                        )
                    } catch (e: Exception) {
                        ToastCompat.show(context, "اتفضل من إعدادات النظام", true)
                    }
                }) { Text("إعدادات التطبيق") }
            }

            Text(
                if (overlayGranted) "صلاحية الظهور فوق التطبيقات: مسموحة" else "صلاحية الظهور فوق التطبيقات: مش مسموحة",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ نسخة كاملة
        SettingsCard(query = q, title = "نسخة كاملة") {
            Text(
                "النسخة الكاملة هي الشاشة اللي بتجمع كل حاجة في ملف ZIP واحد: الملاحظات بصورها وتسجيلاتها، قوائم التسوق، الإعدادات. بتحفظها في درايف أو ذاكرة الموبايل، وبترجّع منها على نفس التليفون أو تليفون جديد.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    settings.click()
                    showFullBackup = true
                }) { Text("🗂 افتح شاشة النسخة الكاملة") }
            }
            Text(
                "نفس الشاشة موجودة كمان في «كل الأدوات» ← «نسخة كاملة»، وفي قايمة الملاحظات ← «⋮» ← «نسخة كاملة».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ نسخة احتياطية
        SettingsCard(query = q, title = "نسخة احتياطية") {
            Text(
                "بتجمع كل الملاحظات والصور والتسجيلات وملفات PDF والإعدادات في ملف ZIP واحد تحفظه في أي مكان (الملفات أو Drive)، وتقدر ترجّع منه في أي وقت.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { backupCreate.launch(Backup.suggestedName()) }) {
                    Text("⬇️ صدّر نسخة")
                }
                TextButton(onClick = {
                    backupOpen.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                }) { Text("⬆️ استرجع من ملف") }
            }
            Text(
                "الاسترجاع بيكتب الملاحظات اللي في الملف فوق اللي بنفس المعرّف، والباقي بيفضل زي ما هو.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // --------------------------------------------------- دليل الاستخدام
        SettingsCard(query = q, title = "دليل الاستخدام") {
            Text(
                "شرح كامل لكل حاجة في دفتري: المحرر والتنسيق والجداول والصور والتسجيلات والحاسبة والمواقيت والفقاعة والمشاركة والسلة والتذكيرات.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = {
                settings.click()
                view = "guide"
            }) { Text("افتح دليل الاستخدام") }
        }

        // ------------------------------------------------ ٥٫٢٦٫١: المحرر والقراءة
        SettingsCard(query = q, title = "٥٫٢٦٫١: المحرر والقراءة") {
            Text("المحرر:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("شريط «حفظ/كلمات» عائم شفاف فوق الكتابة", settings.saveBarFloat) { on ->
                settings.click()
                settings.setSaveBarFloat(on)
            }
            SwitchRow("ابدأ أي ملاحظة في وضع الكتابة الكامل", settings.writeFullDefault) { on ->
                settings.click()
                settings.setWriteFullDefault(on)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    settings.click()
                    EditorToolsStore.clearOrder(context)
                    ToastCompat.show(context, "رجع ترتيب أدوات التنسيق الافتراضي")
                }) { Text("رجّع ترتيب الأدوات الافتراضي") }
            }
            Text(
                "أدوات التنسيق بقت زر واحد «✎ تنسيق ▾» جواه كل الأدوات بترتيبك — من القايمة «☰ ترتيب الأدوات…» تسحب الأداة بعلامة ☰ فوق أو تحت أو تستخدم ▲▼، والترتيب بيتحفظ. " +
                    "ووضع الكتابة الكامل = شاشة كتابة بدون شرائط: النص والكيبورد وزرار «✕ خروج» صغير، وتدخله من زر «⛶ وضع الكتابة الكامل» جنب «✎ تنسيق ▾».",
                style = MaterialTheme.typography.labelSmall
            )
            Text("قارئ الروابط:", style = MaterialTheme.typography.labelMedium)
            SwitchRow("زر «تعديل النص» في قارئ الروابط", settings.linkEditText) { on ->
                settings.click()
                settings.setLinkEditText(on)
            }
            SwitchRow("قارئ الروابط يبدأ بالأدوات مطوية (تظهر بضغطة ▾)", settings.linkReaderSlim) { on ->
                settings.click()
                settings.setLinkReaderSlim(on)
            }
            Text(
                "في وضع القراءة الشرائط فوق والنص بيبدأ تحتها في عمود عادي من غير تداخل، والنص بعرض الصفحة بهوامش صغيرة متساوية يمين وشمال للعربي والإنجليزي. " +
                    "زرار ▴/▾ جنب ↻ بيطوي ويفتح صف الأزرار وقت القراءة. " +
                    "«✏️ تعديل النص» بيخليك تكتب ترجمة عربية جنب الإنجليزي، والتعديل بيتحفظ كنسختك الشخصية للرابط وتلاقيه لما تفتحه تاني، والأصل في المتصفح يفضل زي ما هو.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٦٫٢: القارئ والقراءة بصوت
        SettingsCard(query = q, title = "٥٫٢٦٫٢: القارئ والقراءة بصوت") {
            Text("خلفية وضع القراءة (مريحة للعين خصوصًا بالليل):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (t in ReaderThemes.all) {
                    FilterChip(
                        selected = settings.linkReaderTheme == t.id,
                        onClick = {
                            settings.click()
                            settings.setLinkReaderTheme(t.id)
                        },
                        label = { Text(t.label) }
                    )
                }
            }
            Text(
                "الخلفية بتتحفظ وتتطبق على كل الروابط: أبيض، ورقي بيج، أصفر دافي، أخضر باهت، رمادي غامق، أسود — والنص واللون الباهت بيتغيّروا معاها عشان يبانوا واضحين.",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "وزرار 🎨 فوق في قارئ الروابط بيفتح نفس الاختيارات بسرعة.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("إعدادات القراءة بصوت تبدأ مطوية ورا زر «⚙ الإعدادات ▾»", settings.ttsSettingsCollapsed) { on ->
                settings.click()
                settings.setTtsSettingsCollapsed(on)
            }
            SwitchRow("تمرير تلقائي للقراءة (النص ينزل لوحده لما يقرب من آخر الشاشة بسطر)", settings.readerAutoScroll) { on ->
                settings.click()
                settings.setReaderAutoScroll(on)
            }
            Text(
                "في القراءة بصوت (قارئ الروابط والملاحظات و PDF): النص بياخد أغلب الشاشة، والتظليل على الجملة كاملة مش كلمة كلمة، " +
                    "والجملة الجاية بتتظلل كلها أول ما تبدأ، والنص بينزل لوحده عشان الجملة تفضل ظاهرة.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٧: الترجمة وقايمة الملاحظة
        SettingsCard(query = q, title = "٥٫٢٧: الترجمة وقايمة الملاحظة") {
            SwitchRow("ترجمة النصوص داخل التطبيق (قارئ PDF والملاحظات)", settings.translateEnabled) { on ->
                settings.click()
                settings.setTranslateEnabled(on)
            }
            Text(
                "ترجمة عربي ↔ إنجليزي على الجهاز (ML Kit) من غير مفتاح ولا حساب. أول مرة لكل لغة بينزّل نموذج اللغة (~٣٠ ميجا) ومحتاج نت المرة دي بس، وبعدها بيشتغل أوفلاين. لو قفلت المفتاح، زرار «ترجمة» في قارئ PDF يرجع يفتح تطبيق الترجمة الخارجي.",
                style = MaterialTheme.typography.labelSmall
            )
            // ٥٫٣٣: طريقة الترجمة — أوفلاين بس أو أوفلاين + أونلاين لما النت موجود
            Text("طريقة الترجمة (٥٫٣٣):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = !settings.translateOnline,
                    onClick = {
                        settings.click()
                        settings.setTranslateOnline(false)
                    },
                    label = { Text("أوفلاين فقط") }
                )
                FilterChip(
                    selected = settings.translateOnline,
                    onClick = {
                        settings.click()
                        settings.setTranslateOnline(true)
                    },
                    label = { Text("أوفلاين وأونلاين لما النت موجود") }
                )
            }
            Text(
                "«أوفلاين فقط»: الترجمة على الجهاز بـML Kit بعد ما ينزّل نموذج اللغة مرة واحدة. " +
                    "«أوفلاين وأونلاين لما النت موجود»: لو النت شغال بيترجم بجوجل ترجمة أونلاين، " +
                    "ولو مفيش نت أو الأونلاين فشل بيرجع لترجمة الجهاز أوفلاين لوحده.",
                style = MaterialTheme.typography.labelSmall
            )
            SwitchRow("تحديد اللغة تلقائيًا (عربي ↔ إنجليزي)", settings.translateAutoDetect) { on ->
                settings.click()
                settings.setTranslateAutoDetect(on)
            }
            if (!settings.translateAutoDetect) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = settings.translateFrom == "ar",
                        onClick = {
                            settings.click()
                            settings.setTranslateFrom("ar")
                        },
                        label = { Text("عربي ← إنجليزي") }
                    )
                    FilterChip(
                        selected = settings.translateFrom == "en",
                        onClick = {
                            settings.click()
                            settings.setTranslateFrom("en")
                        },
                        label = { Text("إنجليزي ← عربي") }
                    )
                }
            }
            Text(
                "طريقة الاستخدام: في قارئ PDF شغّل «🖍 تحديد» وعلّم على الكلمات ← «🌐 ترجم» ← لوحة الترجمة تحت التحديد فيها النص المترجم و«📋 نسخ الترجمة» و«⇄ عكس الاتجاه». " +
                    "في وضع القراءة للملاحظة: اضغط مطولاً على أي جملة ← نافذة الترجمة. في المحرر: علّم على النص ← «🌐 ترجم» فوق (أو من قايمة «✎ تنسيق ▾» ← «🌐 ترجمة النص المحدد»).",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "قايمة الضغطة المطولة على الملاحظة: من غير أي زرار زيادة على الكارت — اضغط مطولاً على الملاحظة في القايمة (أسطر أو نقاط) يفتح منيو صغير: «📤 مشاركة النص» (ACTION_SEND نص عادي)، «📋 نسخ النص»، «📌 تثبيت / 📍 إلغاء التثبيت»، «🗑 حذف».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣٣: الجديد
        SettingsCard(query = q, title = "٥٫٣٣: الجديد") {
            Text(
                "• قايمة تحديد عربية في المحرر وقارئ الملاحظة وقارئ الروابط بدل قايمة أندرويد الإنجليزية: «نسخ الكل»، «نسخ»، «قص»، «لصق»، «ترجم»، «اقرأ بصوت»، «بحث».\n" +
                    "• «نسخ الكل»: زرار في شريط قارئ الروابط وفي قايمة «ملف» في المحرر — ينسخ النص كله ويقول «تم النسخ ✓».\n" +
                    "• «ترجم» للنص المحدد: أوفلاين بـML Kit، وأونلاين بجوجل ترجمة لو النت موجود (تختار الطريقة من كارت «٥٫٢٧: الترجمة وقايمة الملاحظة»).\n" +
                    "• قارئ الروابط: «بحث» في قايمة التحديد بيدور على الكلام المحدد جوه المقال وينقلك لأول نتيجة، و«اقرأ بصوت» بتسمعه النص المحدد بس.\n" +
                    "• المسجّل: زر ⚙ إعدادات المسجّل فوق في شاشة التسجيلات (ونفس الإعدادات في الإعدادات ← «المسجل»): شاشة مضاءة أثناء التسجيل، إيقاف مؤقت وقت المكالمات، تقليل الضوضاء، مكان حفظ التسجيلات.\n" +
                    "• جنب كل تسجيل زر ▶ — ضغطة واحدة تشغّل الصوت والتانية توقف.\n" +
                    "• الضغطة الطويلة على تسجيل بتدخل وضع التحديد (☑ على كل تسجيل): تختار أكتر من تسجيل وتشارك/تنقل لفولدر/تحذفهم/تحدد الكل.\n" +
                    "• التسجيلات بقت بالفولدرات: شرايط فلترة فوق + قايمة ⋮ فيها «فولدر جديد»، «تحديد الكل»، «استيراد ملف صوتي»، وشاشة موجة بعد التسجيل (تشغيل/إيقاف، استبدال، حفظ، إلغاء).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣٧: الآلة الحاسبة — حجم الخط
        SettingsCard(query = q, title = "الآلة الحاسبة: حجم الخط") {
            Text("حجم خط الآلة الحاسبة العادية (سطور الشريط والنتيجة):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (pct in listOf(100, 115, 130, 145)) {
                    val lbl = when (pct) { 100 -> "عادي"; 115 -> "كبير"; 130 -> "أكبر"; else -> "ضخم" }
                    FilterChip(
                        selected = calcFontSet == pct,
                        onClick = {
                            calcFontSet = pct
                            CalcStore.setFontSize(context, pct)
                        },
                        label = { Text("$lbl $pct٪") }
                    )
                }
            }
            Text(
                "الافتراضي «كبير ١١٥٪» — أكبر شوية من القديم. الخط بيكبر في سطور الشريط والنتيجة وكتابة لوحة المفاتيح، والاختيار بيتحفظ.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(8.dp))
            Text("حجم خط الكتابة العربية في الشريط (أي كلام بتكتبه جنب الرقم):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (pct in listOf(100, 140, 170, 200)) {
                    val lbl = when (pct) { 100 -> "عادي"; 140 -> "كبير"; 170 -> "أكبر"; else -> "ضخم" }
                    FilterChip(
                        selected = calcTextSet == pct,
                        onClick = {
                            calcTextSet = pct
                            CalcStore.setTextSize(context, pct)
                        },
                        label = { Text("$lbl $pct٪") }
                    )
                }
            }
            Text(
                "الافتراضي «كبير ١٤٠٪» — الكتابة العربية بقت أوضح وأكبر من الأول، وليها تحكم لوحدها غير الأرقام، والاختيار بيتحفظ.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣٤: الجديد
        SettingsCard(query = q, title = "٥٫٣٤: الجديد") {
            Text(
                "• ويدجت «إضافة جهة اتصال جديدة»: تفضل فاضية دايمًا «+ جهة اتصال / دوس للكتابة» — كل ضغطة تفتح نافذة إضافة فاضية والكيبورد ظاهر، وبعد الحفظ «تم الحفظ ✓» الرقم يتضاف للقايمة والويدجت تفضل فاضية.\n" +
                    "• ويدجت «واتساب سريع»: تفتح «رقم جديد» فاضي كل ضغطة، والقلم ✎ يفتح آخر رقم اتكتب.\n" +
                    "• أداة «جهات اتصال سريعة»: زر «➕ ضيف جهة اتصال»، والدوسة على الجهة تفتح واتساب، ولكل جهة أزرار «📞 اتصال» و«💬 واتساب» و«✏️» تعديل و«🗑» حذف و«حط ويدجت».\n" +
                    "• ويدجت لكل جهة: «حط ويدجت» يطلب تثبيت ويدجت مربوطة بالجهة — الاسم والرقم وزر اتصال وزر واتساب، والضغط على الويدجت يفتح واتساب على الرقم على طول.\n" +
                    "• أداة جديدة «🧾 حاسبة الملاحظات» (كل الأدوات + منيو الفقاعة): سطور عمليات حسابية ونتايجها وملاحظة جنب كل عملية (زي «لحوم»)، زر «➕ سطر جديد»، خاتمة «المجموع» تحت، شريط مفاتيح + − × ÷ ( ) وزرار ⌨️ للكيبورد، وكل حاجة بتتحفظ.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٣٥: الجديد
        // ٥٫٣٨: الجديد + إعدادات شاشة الملاحظة
        SettingsCard(query = q, title = "٥٫٣٨: الجديد") {
            var s38Font by remember { mutableStateOf(V538Prefs.fontScale(context)) }
            var s38Line by remember { mutableStateOf(V538Prefs.lineFactor(context)) }
            var s38Bg by remember { mutableStateOf(V538Prefs.bgId(context)) }
            var s38Ruled by remember { mutableStateOf(V538Prefs.ruled(context)) }
            var s38Align by remember { mutableStateOf(V538Prefs.alignId(context)) }
            Text(
                "• شاشة الملاحظة اتبنت من جديد كمحرر نص حقيقي: نص الملاحظة كله حقل واحد متواصل، التحديد حر من أي كلمة لأي كلمة بمقابض، والضغط المطول على أي كلمة يحددها على طول في وضع القراءة والتعديل من غير ما تفتح لوحة المفاتيح الأول.\n" +
                    "• فقاعة عائمة قابلة للسحب عند التحديد: نسخ / قص / لصق / تحديد الكل / B / I / U / 🎨 لون النص / 🖍 هايلايت — تسحبها بإصبعك لأي مكان وتسيبها هناك.\n" +
                    "• شريط تنسيق واضح فوق النص: عريض، مائل، تحته خط، لون النص، هايلايت، تكبير/تصغير الخط، و«تحديد الكل» (بيحدد الملاحظة كلها).\n" +
                    "• المسافات بين الفقرات بقت من الكتابة نفسها: Enter ينزل سطر ويزود المسافة، وBackspace يشيل السطر لحد ما يدمج الفقرتين — مفيش فراغ ثابت بين الفقرات.\n" +
                    "• شريط علوي نحيف سطر واحد: رجوع + اسم الملاحظة + ⋮ (بحث، تثبيت، مشاركة، حذف، ترجمة، اقرأ بصوت، وضع القراءة/التعديل، ورقة مسطرة، لون الخلفية، الأدوات…).\n" +
                    "• وضع القراءة افتراضيًا (الملاحظة مش دايمًا للتعديل): دوس مرتين على النص أو ✏️ تدخل وضع التعديل، و«✓ تم» ترجع للقراءة — والاختيار بيتحفظ لكل ملاحظة.\n" +
                    "• «ورقة مسطرة» اختيارية خطوطها بتمشي مع أسطر النص وتتحرك مع الكتابة، ولون خلفية للملاحظة (أبيض/كريمي/أزرق فاتح/أخضر فاتح/رمادي).\n" +
                    "• شكل الملاحظة من الإعدادات: حجم الخط (صغير/متوسط/كبير)، تباعد الأسطر (ضيق/عادي/واسع)، المحاذاة (يمين/وسط/يسار)، الثيم الفاتح/الليلي من ثيم التطبيق.\n" +
                    "• كل المميزات القديمة موجودة: البحث، التظليل، الصور، السكتش، الجداول، شريط التسجيل وربطه بالملاحظة، الترجمة، القراءة بصوت، المشاركة، التصدير، التذكير، المجلدات، السلة.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(6.dp))
            Text("حجم خط الملاحظة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label, v) in listOf(Triple("small", "صغير", 0.85f), Triple("medium", "متوسط", 1f), Triple("large", "كبير", 1.2f))) {
                    FilterChip(
                        selected = kotlin.math.abs(s38Font - v) < 0.03f,
                        onClick = {
                            s38Font = v
                            V538Prefs.setFontScale(context, v)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("تباعد الأسطر:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label, v) in listOf(Triple("tight", "ضيق", 1.4f), Triple("normal", "عادي", 1.5f), Triple("wide", "واسع", 1.8f))) {
                    FilterChip(
                        selected = kotlin.math.abs(s38Line - v) < 0.03f,
                        onClick = {
                            s38Line = v
                            V538Prefs.setLineFactor(context, v)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("لون خلفية الملاحظة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (p in v538Papers) {
                    FilterChip(
                        selected = s38Bg == p.id,
                        onClick = {
                            s38Bg = p.id
                            V538Prefs.setBgId(context, p.id)
                            settings.click()
                        },
                        label = { Text(p.label) }
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = s38Ruled,
                    onClick = {
                        s38Ruled = !s38Ruled
                        V538Prefs.setRuled(context, s38Ruled)
                        settings.click()
                    },
                    label = { Text("ورقة مسطرة") }
                )
            }
            Text("محاذاة النص:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf("start" to "يمين", "center" to "وسط", "end" to "يسار")) {
                    FilterChip(
                        selected = s38Align == id,
                        onClick = {
                            s38Align = id
                            V538Prefs.setAlignId(context, id)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        // ------------------------------------------------ ٥٫٤٤: الجديد
        SettingsCard(query = q, title = "٥٫٤٤: الجديد") {
            Text(
                "• إصلاح جذري لتخزين «حافظة النصوص»: بقى لكل نص ملف مستقل جوه files/clipboard/entries/ — كل نسخة بتتحفظ لوحدها ومستحيل تمسح اللي قبلها، وكل النصوص بتفضل محفوظة وتظهر بالترتيب (الأحدث فوق). والنصوص القديمة في clips.jsonl بتتنقل تلقائيًا.\n" +
                    "• الحفظ الفوري بقى من حدث إمكانية الوصول نفسه (النص المحدد وnode.text وحدث تغيّر النص) مش من قراءة الحافظة اللي أندرويد ١٠+ بيمنعها في الخلفية — فأي نص بتنسخه من أي تطبيق يتسجل حتى لو دفتري مقفولة، والتشخيص بيعرض اسم التطبيق والنص لكل حدث.\n" +
                    "• منع المكرر: لو النص نفسه محفوظ قبل كده (أي وقت — مش آخر دقيقة بس) ما يتضافش تاني، وتظهر رسالة صغيرة «النص ده محفوظ قبل كده ✓».\n" +
                    "• تحديد متعدد: زرار «تحديد» في شاشة حافظة النصوص — تختار أكتر من نص (مربعات ⬜/☑️) وتعمل عليهم إجراء جماعي: «📋 نسخ الكل»، «📌 تثبيت»، «📤 مشاركة»، «🗑 حذف» — مع عدّاد «المختار: N» و«تحديد الكل».\n" +
                    "• فقاعة حافظة النصوص العائمة بقت نُص حجمها (~٢٠dp بدل ٤٠dp) — لسه شبه شفافة وتتسحب.\n" +
                    "• «ⓘ تشخيص الحافظة» بيعرض كمان «عدد النصوص المحفوظة» عشان تتأكد إن كل النسخ اتسجلت.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٩: الجديد
        SettingsCard(query = q, title = "٥٫٥٩: الجديد") {
            Text(
                "• وضع «سطور» بقى على الصورة مباشرة زي المعاينة المعتمدة: تكتب الكلمة كبيرة بإصبعك على الصورة، وبعد ما ترفع إصبعك وتسكت مدة التأخير تتصغّر لحجم سطر (~٥٫٥٪ من ارتفاع الصورة) وتترصّ في سطر متدفق من اليمين للشمال — والسطر الجديد ينزل تحت بمسافة ١٫٧٥× حجم الكلمة، وأول سطر قريب من فوق (٢٫٥٪).\n" +
                "• الكلمة الطويلة بتصغّر للمساحة المتاحة في السطر (أقصى عرض ٩٢٪)، والمكتوبة بالطول من تحت لفوق (أطول من عرضها ١٫٦×) تتلف ٩٠° وتنزل مفرودة في السطر.\n" +
                "• السمك بعد الانتقال بيتناسب مع حجم الكلمة (رفيع وواضح مش مكلبش)، والكتابة وقت الرسم بتبان أرفع (نص السمك) عشان الكلام ياخد مكان أكبر.\n" +
                "• ↶ بيرجّع المؤشر لمكان الكلمة الممسوحة — الكلمة الجديدة تحل مكانها مش تسيب فراغ.\n" +
                "• زر «⏱» في شريط محرر الصورة يعدّل التأخير مباشرة (٠٫٢–٤ ثواني بخطوة ٠٫١، افتراضي ١٫٥ ثانية) — وزر «✍ سطور» بيفتح/يقفل الوضع، والقلم الحر (سطور مقفول) زي ما هو.\n" +
                "• الحفظ بقى JPG جودة ٩٠ (~١–٢ ميجا بدل PNG ١٢ ميجا) مع الحفاظ على جودة الصورة الأساسية.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(6.dp))
            Text("مدة التأخير قبل التثبيت: " + V559HandLines.delayLabel(settings.photoLineDelay) + " ثانية", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = settings.photoLineDelay,
                onValueChange = { v ->
                    val snapped = (kotlin.math.round(v * 10f) / 10f).coerceIn(0.2f, 4f)
                    if (snapped != settings.photoLineDelay) settings.setPhotoLineDelay(snapped)
                },
                valueRange = 0.2f..4f,
                steps = 37,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "اسحب من ٠٫٢ لـ ٤ ثواني بخطوة ٠٫١ — افتراضي ١٫٥ ثانية. كل ما التأخير أقصر الكلمة تثبت أسرع، وكل ما أطول تلحق ترفع إصبعك وتحطّه تكمّل الكلمة والنقط.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("فتح محرر الصورة على وضع «سطور»", settings.photoLinesDefault) { on ->
                settings.click()
                settings.setPhotoLinesDefault(on)
            }
            Text(
                "مفتوح (الافتراضي): أول ما تفتح محرر الصورة يكون وضع «سطور» شغال — تكتب والكلمة تتصغّر وتترصّ في السطر. مقفول: يفتح على القلم الحر، وتضغط «✍ سطور» لما تحتاجه.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٨: الجديد
        SettingsCard(query = q, title = "٥٫٥٨: الجديد") {
            Text(
                    "• محرك TinyASR الأوفلاين (مفتوح المصدر، ~٣٥ ميجا للغة) اتضاف جنب Vosk من غير ما Vosk يتشال: تفريغ أدق مع ترقيم وحروف كبيرة تلقائي وتوقيت لكل كلمة، وتحويل مباشر أثناء الكلام. تختار المحرك من هنا أو من قايمة ☰ في الكيبورد: «محرك الأوفلاين: TinyASR / فوسك Vosk» — والاتنين متاحين دائمًا، والنت شغال = أونلاين جوجل زي ما هو.\n" +
                    "• أداة «ملف صوتي → نص» بقت وضعين: 🎤 تسجيل مباشر يحوّل الكلام نص وهو بيتكلم (وبعد الإيقاف تمريرة تانية أدق على نفس التسجيل)، و📁 اختيار ملف صوتي يتفرّغ بالكامل (بكشف اللغة تلقائيًا). الاتنين ليهم ويدجتس على الشاشة، وداخلين في أدوات الفقاعة العائمة وشريط أدوات الإشعار.\n" +
                    "• قلم الصور: سنان الحروف (س ش ص) بقت طبيعية زي الكتابة بالإيد — التنعيم خفيف جدًا (١٨٪) ومفيش أي فرد أو تسوية للحروف.\n" +
                    "• وضع «سطور» المرن: تختار «شريط الكتابة» (شريط نصف شفاف تحت الصورة تكتب فيه حر والكلمة تتثبت لوحدها بعد سكوت ٢–٣ ثواني أو بـ ↵، مع معاينة مصغّرة لمكانها النهائي) أو «التثبيت المباشر» بتأخير من ١ لـ ٤ ثواني تعدّله من هنا.\n" +
                    "• نوعين قلم جداد: ✏️ قلم رصاص (أرفع وشبه شفاف) و🖌 فرشاة (أسمك بأطراف رفيعة وانتفاخ في النص) جنب 🖊 قلم الحبر.\n" +
                    "• سلايدر زوم في محرر الصورة على الجنب اليمين: اسحب بإصبعك لفوق/لتحت تكبّر وتصغّر.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(6.dp))
            Text("محرك التفريغ الأوفلاين:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = settings.offlineEngine == "tinyasr",
                    onClick = { settings.click(); settings.setOfflineEngine("tinyasr") },
                    label = { Text("TinyASR (الجديد)") }
                )
                FilterChip(
                    selected = settings.offlineEngine == "vosk",
                    onClick = { settings.click(); settings.setOfflineEngine("vosk") },
                    label = { Text("فوسك Vosk") }
                )
            }
            Text(
                "TinyASR: أدق مع ترقيم وحروف كبيرة توقيت كلمات وموديل ~٣٥ ميجا لكل لغة. Vosk: الموديلات القديمة (~١٠٠–٣١٨ ميجا) لسه شغالة زي ما هي. لو المختار مش محمّل بنستخدم التاني تلقائيًا.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            for (lg in TinyAsr.LANGS) {
                val ttl = TinyAsr.langLabel(lg)
                val rdy = TinyAsr.isReady(context, lg)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "موديل TinyASR $ttl: " + if (rdy) "محمّل ✓" else "مش محمّل (~٣٥ ميجا)",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = {
                        if (rdy) {
                            TinyAsr.delete(context, lg)
                            ToastCompat.show(context, "اتمسح موديل TinyASR $ttl")
                        } else {
                            TinyAsr.startDownload(context, lg)
                        }
                    }) { Text(if (rdy) "حذف" else "تنزيل") }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "وضع «سطور» اتوحّد في ٥٫٥٩: الكتابة مباشرة على الصورة والكلمة تتصغّر وتترصّ في السطر بعد التأخير — شوف «٥٫٥٩: الجديد» (التأخير والإعدادات هناك).",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(6.dp))
            Text("شكل القلم في محرر الصورة:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = settings.photoPenStyle == "pen",
                    onClick = { settings.click(); settings.setPhotoPenStyle("pen") },
                    label = { Text("🖊 حبر") }
                )
                FilterChip(
                    selected = settings.photoPenStyle == "pencil",
                    onClick = { settings.click(); settings.setPhotoPenStyle("pencil") },
                    label = { Text("✏️ رصاص") }
                )
                FilterChip(
                    selected = settings.photoPenStyle == "brush",
                    onClick = { settings.click(); settings.setPhotoPenStyle("brush") },
                    label = { Text("🖌 فرشاة") }
                )
            }
        }

        // ------------------------------------------------ ٥٫٥٧: الجديد
        SettingsCard(query = q, title = "٥٫٥٧: الجديد") {
            Text(
                    "• إصلاح وصف الصور في الملاحظات: وصف كل صورة بقى يظهر ويتحفظ فوق صورته بالظبط — «١) وصف الصورة» ← صورتها ← «٢) وصف الصورة» ← صورتها — نص عادي ملزوق بالصورة تقدر تعدّله بالضغط عليه فوق الصورة مباشرة (أو تمسحه)، والإضافة لملاحظة موجودة بتضيف وصف الصورة الجديدة فوق صورتها بعد الصورة اللي قبلها.\n" +
                    "• اتشال الخط الفاصل بين الصور عشان الترتيب يبقى: وصف الصورة ← صورتها ← وصف اللي بعدها ← صورتها.\n" +
                    "• «تحسين الخط تلقائيًا» بقى أخف بكتير: اتشالت تسوية/فرد الخطوط المستقيمة (اللي كانت بتفرد سنان الحروف زي السين والشين والصاد)، وفضل تنعيم خفيف وسماكة موحدة وأطراف مستدقة بخفة — الحروف بتحافظ على شكلها.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٦: الجديد
        SettingsCard(query = q, title = "٥٫٥٦: الجديد") {
            Text(
                    "• إصلاح ترتيب وصف الصور في الملاحظة: كل وصف بقى فوق صورته بالظبط — «١) الوصف» ← الصورة ← «٢) الوصف» ← الصورة — بدل ما الأوصاف كانت تتجمّع فوق بعضها. الوصف بقى ملزوق بالصورة نفسها (نص عادي) وتقدر تعدّله أو تمسحه من محرر الملاحظة من خانة الوصف اللي فوق الصورة مباشرة.\n" +
                    "• أطراف القلم بقت أقل استدباقًا (مش زي الشعر): الطرف يفضل ٦٥٪ من السمك على الأقل — مستدب خفيف بس واضح.\n" +
                    "• ضغطة خفيفة على الصورة بالقلم تعمل نقطة دايرة على طول من غير ما تشد شرطة.\n" +
                    "• «تحسين الخط تلقائيًا»: القلم بينعّم المنحنيات ويسوّي الخطوط القريبة من الاستقامة (ولو قريبة من الأفقي/الرأسي يتميلها صح) ويوحّد سماكة الخط — «كأن خطاط كتبها». مفعّل افتراضيًا ويتقفل من هنا أو من قايمة «%» في محرر الصورة.\n" +
                    "• «وضع تلقائي (ملاءمة كاملة)» في محرر الصورة: الصورة تفتح كلها ظاهرة من غير تكبير زيادة (بدل ما كانت تتفصّل على المساحة وتكبر لوحدها). مفعّل افتراضيًا، وتقدر تقفله من هنا أو من قايمة «%» في المحرر فيرجع التكبير لتغطية المساحة زي ٥٫٥٥.\n" +
                    "• وضع «✍ سطور» (كتابة باليد في سطور) في محرر الصورة: تكتب كبير بإصبعك في أي مكان، وأول ما ترفع إصبعك كل ضربة/كلمة تتصغّر تلقائيًا لحجم سطر صغير وتترصّ جنب اللي قبلها في سطر متدفق من اليمين للشمال، ومع امتلاء السطر تنزل تلقائيًا لسطر جديد — وفيه زرار «↵ سطر جديد». القلم الحر (✏️ رسم) زي ما هو.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("تحسين الخط تلقائيًا (تنعيم خفيف وسماكة موحدة)", settings.photoInkBeautify) { on ->
                settings.click()
                settings.setPhotoInkBeautify(on)
            }
            Text(
                "مفتوح (الافتراضي): قلم الكتابة على الصورة ينعّم الخط بخفة ويوحّد سماكته من غير ما يفرد أو يسوّي الحروف (سنان السين والشين والصاد تفضل زي ما هي). مقفول: خط عادي بأطراف مستدبقة خفيفة.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("وضع تلقائي: الصورة كلها ظاهرة (ملاءمة كاملة) في محررها", settings.photoAutoFit) { on ->
                settings.click()
                settings.setPhotoAutoFit(on)
            }
            Text(
                "مفتوح (الافتراضي): أول ما تفتح محرر الصورة تظهر الصورة كلها بملاءمة كاملة من غير تكبير زيادة. مقفول: الصورة تملأ المساحة (تغطية) زي ٥٫٥٥، وتكبر/تصغّر بالزوم بنفسك.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٥: الجديد
        SettingsCard(query = q, title = "٥٫٥٥: الجديد") {
            Text(
                    "• شيت الصورة بعد التصوير: زر «✏️ الكتابة على الصورة» يفتح محرر الصورة (رسم/كتابة وقص وتدوير) قبل الإضافة — والنسخة اللي عليها الكتابة هي اللي تتحفظ في الملاحظة، والأصل زي ما هو.\n" +
                    "• «➕ إضافة صورة أخرى» في نفس الشيت: تضيف صورة ورا صورة (كاميرا أو معرض) — ٢، ٣، ٤، ٥… زي ما تحب، وكل صورة ليها صورتها المصغّرة وخانة وصفها، وزر ✕ يشيل أي صورة قبل الإضافة.\n" +
                    "• كل وصف/تعليق بيتحفظ نص عادي فوق صورته مباشرة برقم الصورة (١، ٢، ٣…) حسب ترتيبها في الملاحظة، تقدر تعدّل الوصف أو تمسحه من محرر الملاحظة زي أي نص.\n" +
                    "• خانة وصف الصورة بقت أكبر وأوضح (٤ سطور بخط أكبر) عشان آخر ٥–٦ كلمات تفضل ظاهرة وانت بتكتب.\n" +
                    "• خط القلم في محرر الصورة بقى أملس وأنقى من غير تقطيع/تعرّجات، وأطرافه (بداية الكتابة ونهايتها) رفيعة ومستدبقة زي قلم الحبر.\n" +
                    "• في قايمة الملاحظات: الضغط المطوّل على أي ملاحظة ظهر فيه «☑️ تحديد» — تدخل وضع التحديد وتعلّم أكتر من ملاحظة (مع «تحديد الكل») وتنفّذ عليهم إجراء جماعي: تثبيت/إلغاء التثبيت، تصنيف (مجلد/لون/وسوم)، نسخ النصوص، مشاركة النصوص، أو حذف للسلة مع تراجع.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("ترقيم الصور ووصف فوق كل صورة", settings.photoNumbering) { on ->
                settings.click()
                settings.setPhotoNumbering(on)
            }
            Text(
                "مفتوح (الافتراضي): وصف كل صورة يتحفظ فوقها برقمها (١، ٢، ٣…). مقفول: الوصف يتحفظ فوق الصورة من غير ترقيم.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٤: الجديد
        SettingsCard(query = q, title = "٥٫٥٤: الجديد") {
            Text(
                    "• صورة الملاحظة بقت بعرض الملاحظة كامل: الهامش الجانبي الكبير اتشال وبقى ١dp بس، فالصورة بقت أكبر وأطول (~٣٣٪) — والضغط عليها لسه يفتحها بملء الشاشة.\n" +
                    "• شاشة تعديل الصورة: الصورة بقت تاخد المساحة كلها بين الشريط العلوي وشريط الأدوات تحت — الفراغ الأسود اللي كان فوقها وتحت شالته. الشريط العلوي بقى رفيع جدًا وفيه ٣ أزرار أيقونات بس من غير كلام: ← رجوع، ↻ تدوير، 💾 حفظ. وفي شريط الأدوات: «✂️ قص» بقى زرار لوحده (تدوس عليه تسحب وتدوس «✓ قص» تطبّق)، وزرار واحد للرسم/التحريك بيبدّل بينهم بالضغط، وزرار السمك بيعرض القيمة بس («رفيع/وسط/سميك»)، وزرار الحجم بيعرض النسبة بس («100%»). ومن قايمة النسبة فيه «ملاءمة كاملة (كل الصورة)» لو عايز تشوف الصورة كلها.\n" +
                    "• صورة من برّه التطبيق (شريط الإشعارات / ويدجت الكاميرا أو المعرض): بعد التصوير يظهر شيت من تحت بيفضل لحد ما تتصرف: «📝 ملاحظة جديدة» باسم اختياري، أو «📒 ملاحظة موجودة» بالبحث والاختيار من قايمة ملاحظاتك، مع خانة «وصف/تعليق للصورة (اختياري)» وزرار «أضف» — كله من غير ما تفتح شاشات التطبيق. ولو قفلت الشيت من غير اختيار الصورة تتحفظ في ملاحظة جديدة لوحدها زي الأول. وفيه إعداد «شيت الصورة بعد التصوير من برّه التطبيق» (مفعّل افتراضيًا) — لو قفلته ترجع للحفظ السريع على طول.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("شيت الصورة بعد التصوير من برّه التطبيق", settings.photoAskPlace) { on ->
                settings.click()
                settings.setPhotoAskPlace(on)
            }
            Text(
                "مفتوح (الافتراضي): بعد أخذ صورة من شريط الإشعارات أو الويدجت يظهر شيت من تحت تختار فيه ملاحظة موجودة أو جديدة وتكتب وصف للصورة. مقفول: الصورة تتحفظ فورًا في ملاحظة جديدة.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٣: الجديد
        SettingsCard(query = q, title = "٥٫٥٣: الجديد") {
            Text(
                    "• الكيبورد: خانة المكتوب الوسطى بقت خلفية سودا عادية من غير إطار وكتابتها بيضا واضحة، وأول ما تكتب تكبر (خط أكبر) وتاخد مكان التلات أزرار اللي تحتها (لصق / 📋 الحافظة / 🕘 آخر المنسوخات) — والمايك 🎤 (مكانه الجديد) يفضل ظاهر دايمًا. فيها إعداد «خانة المكتوب تكبر وقت الكتابة».\n" +
                    "• زرا 🎤 (المايك) و🕘 (شريط آخر المنسوخات) اتبادلوا: 🎤 بقى في مكان 🕘 (بعيد عن الخانة وظاهر دايمًا)، و🕘 راح مكان 🎤 القديم.\n" +
                    "• «نسخ» و«لصق» بقوا أيقونتين أصغر (٣/٤ الحجم): ❐ نسخ و📥 لصق — من غير كلام.\n" +
                    "• في شكل الكيبورد الجديد (الكبسول الداكن) المسافات بين الأزرار بقت أوسع: الزر يرسم أصغر شوية (~١٠٪) ومساحة اللمس زي ما هي، وحجم خط الحرف زي ما هو. إعداد «مسافات أوسع بين الأزرار» يرجع القديم.\n" +
                    "• قايمة بدائل الحرف المطوّل (ا ← أ إ آ ٱ …) بقت واضحة: خلفية رمادية غامقة وإطار وحروف بيضا كبيرة وتظليل أزرق واضح للاختيار.\n" +
                    "• تعديل الصورة: إصلاح اتجاه صور الكاميرا (EXIF) فمفيش صورة تفتح مدوّرة؛ شريط الأدوات العلوي مش بيتغطى؛ الرسم يتحفظ بنفس الاتجاه اللي شفته؛ زر تدوير واحد ↻ لف بأربع زوايا ٩٠° مع «‹ رجوع» و«💾 حفظ» في الشريط العلوي؛ كل أدوات الرسم (رسم/تحريك/قص + سمك + لون + حجم + ↶ 🗑 ↺) في صف واحد تحت؛ حساسية الرسم أعلى والخط متصل مش متقطع.\n" +
                    "• صورة الملاحظة: تتعرض بعرض حوالي ٣ أرباع (وتكبر لو كانت أصغر)، والضغط عليها يفتحها بملء الشاشة — في الملاحظة والقارئ.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٢: الجديد
        SettingsCard(query = q, title = "٥٫٥٢: الجديد") {
            Text(
                    "• شكل الكيبورد الجديد (كبسول داكن): أزرار كبسولة بحواف دائرية (مستديرة بالكامل) رمادية داكنة (#3A3F46) حولها إطار رمادي فاتح رفيع وحروف بيضا عريضة، والأرقام الصغيرة فوق الحروف بنفس الستايل، وخلفية شريط الأدوات غامقة — نفس الأبعاد والمسافات بالظبط. وفي إعداد «شكل الكيبورد»: «الجديد (كبسول داكن)» (الافتراضي) أو «الكلاسيكي» للرجوع للستايل القديم — في كل اللغات وصفحات الرموز والإيموجي والإعدادات.\n" +
                    "• شريط الاقتراحات: الخانة الوسطى بقت تعرض بالظبط اللي بتكتبه كلمة بكلمة كتأكيد حي، بشكل مختلف ومظلّل بإطار أزرق — ومش بتتضغط كمقترح. الخانتين الجانبيتين اقتراحات عادي زي الأول (يسار أول اقتراح/تصحيح، يمين الاقتراح اللي بعده).\n" +
                    "• إعداد «فقاعة الحرف فوق الزر»: تشغيل/إطفاء الفقاعة الصغيرة اللي بتظهر فيها الحرف وقت الضغط (مفعّلة افتراضيًا) — في إعدادات كيبورد دفتري وفي إعدادات دفتري.\n" +
                    "• أصوات الأزرار بقت أقوى (أعلى مستوى صوت) وفيها اختيار من ٤ أصوات: «نقرة حادة» و«طقطقة» و«مفتاح ميكانيكي» و«خفيف» — من إعدادات الكيبورد (وفي إعدادات دفتري)، والضغط على الاختيار في إعدادات الكيبورد بيشغّل عيّنة فورًا.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥١: الجديد
        SettingsCard(query = q, title = "٥٫٥١: الجديد") {
            Text(
                    "• السكتش: صفوف الإعدادات اللي تحت (الورقة/القلم/السمك/الألوان) اتلمّت في صف واحد فيه ٤ أزرار — الورقة، القلم، السمك، اللون — كل زر يفتح قايمة صغيرة بنفس الاختيارات، وكل المساحة الباقية للرسم (ملء الشاشة تقريبًا). ومعاينة السكتش في الملاحظة بقت على حدود الرسم نفسه (crop بهامش صغير) فالكتابة تبان كبيرة ومقروءة.\n" +
                    "• الكيبورد: «?» اتضاف مع «؟» في قايمة الضغط المطوّل على زر النقطة، وفي صفحة الرموز اتشالوا «Δ» و«§» وحلّ محلهم «؟» و«?». والضغط المطوّل على حرف من الصف العلوي بيعرض الرقم في فقاعة المعاينة (تأكيد بصري للرقم اللي بيتكتب).\n" +
                    "• قارئ الروابط: جلب أقوى — هيدر متصفح كامل، redirects بالكوكيز و meta refresh، gzip/deflate، كشف ترميز أقوى (هيدر/BOM/meta/كشف UTF-8 وعربي windows-1256)، بدائل Googlebot/موبايل/AMP، ثم وسطاء قراءة مجانيين بدون مفتاح (r.jina.ai، نسخ HTML، Wayback) بسقف زمني، واستخراج نص أنضف (article/main + JSON-LD + وصف الصفحة).\n" +
                    "• أذكار بعد الصلاة: بقت ١١ ذكر — اتضاف «لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير» بعد «اللهم أنت السلام» وقبل سبحان الله، و«قل هو الله أحد» و«قل أعوذ برب الفلق» و«قل أعوذ برب الناس» بعد آية الكرسي (مرة، وثلاثًا بعد الفجر والمغرب).\n" +
                    "• شريط أدوات دفتري في الإشعارات بقى صفين: الصف الأول ٨ أيقونات والصف التاني ٨ أيقونات كمان (١٦ أداة) — اتضافوا المسبحة والحاسبة والماسح، وفيه إعداد جديد «عدد الأزرار في الصف» (٦ / ٧ / ٨ — افتراضي ٨): ٨ = ٨+٨ (١٦ أداة)، ٧ = ٧+٧ (١٤)، ٦ = ٦+٦ (١٢)، مع تغيير الأدوات المعروضة وترتيبها والحد الأقصى زي ما هم من الإعدادات (شريط الأدوات في الإشعارات).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٥٠: الجديد
        SettingsCard(query = q, title = "٥٫٥٠: الجديد") {
            Text(
                    "• محرر الملاحظة: اتصلح انهيار الشاشة في الملاحظات الطويلة أول ما الكيبورد يفتح (خطأ عرض التنسيق OffsetMapping).\n" +
                    "• الكتابة بالصوت جوه محرر الملاحظة بقت تكتب الجملة مرة واحدة — التكرار اللي كان في ٥٫٤٩ اتصلح.\n" +
                    "• فتح ملفات Word (.docx) كملاحظة جديدة: من صفحة الملاحظات ⋮ → «📥 فتح ملف Word (.docx)» أو من «مشاركة/فتح بـ» دفتري. بييجي: العناوين، العريض/المائل/الخط تحت، القوائم النقطية والمرقّمة، الجداول كسطور نص (خلايا مفصولة بـ |)، والصور. الألوان والخطوط والأعمدة والتنسيقات المعقدة بتضيع، وتصدير PDF نسخة بسيطة مرتبة.\n" +
                    "• زر المسح ⌫: الافتراضي حرف حرف في الكتابة العادية، وكلمة كلمة وقت الكتابة بالصوت بس (ضغطتين = حرف، المطوّل = حروف بسرعة)، و↶ ↷ زي ما هم وقت المايك. الإعداد «سلوك زر المسح ⌫» فضل موجود بـ٣ اختيارات: تلقائي / كلمة كلمة دايماً / حرف حرف دايماً.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٩: الجديد
        SettingsCard(query = q, title = "٥٫٤٩: الجديد") {
            Text(
                    "• الكيبورد: فقاعة الحرف وقايمة البدائل بقت تطلع فوق المفتاح اللي بتدوس عليه (مش تحت عند المسافة)، والبدائل تتسحب بالإصبع: اضغط مطوّل وحرّك صباعك يمين/شمال والاختيار اللي تحت صباعك بيتظلل وتسيبه يكتبه. أرقام الصف العلوي بقت ظاهرة (رقم رمادي صغير فوق الحرف، ١–٠ و 1–0). صوت الأزرار شغال مضمون. صفحة الرموز: + − × ÷ = √ ( ) ^ في صف واحد فوق وأكبر شوية. زرارين ↶ ↷ وقت المايك بس لتراجع/إعادة آخر جزء اتكتب بالصوت. تكبير/تصغير الكيبورد بالسحب لفوق/تحت على شريط الأدوات (٧٥٪–١٣٠٪) ودوسة مزدوجة على المقبض ↕ للرجوع للمتوسط.\n" +
                    "• صفحة الملاحظات: شريط البحث الكبير بقى زر عدسة 🔍 صغير، وشرايح الترتيب واللون والوسم والفئة اتلمّوا في زر واحد ⚙ يفتح نافذة «ترتيب وفلترة» فيها كل الاختيارات زي ما هي — وصف الأدوات زي ما هو (PDF من صور / مهام / مفكرة اليوم / السلة / ⋮).\n" +
                    "• السكتش بقى ملء الشاشة كامل (من فوق لتحت) مع زر ✕ صغير للخروج.\n" +
                    "• الكتابة بالصوت الأوفلاين: مراجعة كاملة لتجميع المقاطع والتصحيح (بقى آمن — في العربي إملائي بس، ومش بيبدّل كلمة صحيحة)، والمايك بيرجع للعادي لو اللازم، والقاعدة الصارمة زي ما هي: أونلاين طول ما فيه نت، وأوفلاين بس لما النت يقطع.\n" +
                    "• ويدجت جديد «أدوات دفتري ٦×٢» بـ١٢ رمز (٦ فوق × ٢ تحت) — والقديم ٤×٢ زي ما هو.\n" +
                    "• اختصارات الضغط المطوّل على أيقونة التطبيق: اتضاف البحث الموحد والمهام ومفكرة اليوم والتذكيرات (ومعاهم شاشة «تذكيراتي»).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٨: الجديد
        SettingsCard(query = q, title = "٥٫٤٨: الجديد") {
            Text(
                    "• الكتابة بالصوت: قاعدة صارمة — طول ما فيه نت بيستخدم التعرف الأونلاين (جوجل) دايماً ومستحيل ينزل لموديل أوفلاين حتى لو حصل خطأ، بيعيد المحاولة أونلاين. الموديل الأوفلاين (Vosk أو أوفلاين الجهاز) بيشتغل بس لما النت يكون مقطوع فعلاً، والنت بيتفحص تاني مع كل إعادة تشغيل. وأول ما تدوس 🎤 بتطلع رسالة صغيرة ~١٫٥ ثانية: «أونلاين (جوجل)» أو «أوفلاين (Vosk — الموديل الكبير/الصغير)» أو «أوفلاين (الجهاز)».\n" +
                    "• موديلات الصوت الأوفلاين: اتضاف موديلين اختياريين أكبر — العربي «vosk-model-ar-mgb2-0.4» (~٣١٨ ميجا) والإنجليزي «vosk-model-en-us-0.22-lgraph» (~١٢٨ ميجا) — تنزيل/حذف زي الصغار، والقديم الصغير لسه موجود. الأولوية للموديل الكبير لو محمّل (الصغير مش بيشتغل وهو موجود)، وموديل Vosk مش بيشتغل طول ما النت موجود.\n" +
                    "• تحسين جودة الأوفلاين: جمل بتتفصل بمقاطع قصيرة (~١٠٠ مللي) مع نهاية الجملة بتاعة Vosk، اختيار أفضل نتيجة (n-best) لو متاحة، وتصحيح خفيف ومؤكد بس للكلمات الغلط من قاموس كيبوردك المتعلّم والكلمات الشائعة.\n" +
                    "• زر المسح ⌫: الافتراضي ضغطة = مسح آخر كلمة، ضغطتين = مسح حرف واحد، والضغط المطوّل = مسح حروف بسرعة وهي مستمرة. وفي الإعدادات «سلوك زر المسح ⌫»: كلمة (الافتراضي) أو حرف عادي (القديم).\n" +
                    "• الكيبورد: الحروف بقت أعرض/أوضح شوية، صوت الأزرار بقى مفعّل افتراضيًا (وفيه اختيار «نقرة/طقطقة»)، وفوق كل مفتاح فقاعة صغيرة بتظهر فيه الحرف وقت الضغط، والأرقام بقت واضحة فوق الحرف في نص المفتاح (الرقم فوق والحرف تحته — ١–٠ عربي و1–0 إنجليزي/فرنسي).\n" +
                    "• المسافة: سحب يمين أو شمال على المسافة بيبدّل اللغة (عربي → إنجليزي → فرنسي → عربي) — كل سحبة لغة، وزر 🌐 لسه شغال. و⇧: الضغط المطوّل = Caps Lock (حروف كبيرة مستمرة لحد ما تدوس ⇧ تاني)، والضغطة العادية حرف كبير واحد زي ما هو.\n" +
                    "• قايمة أشكال الحروف والضغط المطوّل بقت تظهر فوق المفتاح المضغوط مش تحته عشان الصباع ما يغطيهاش.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٧: الجديد
        SettingsCard(query = q, title = "٥٫٤٧: الجديد") {
            Text(
                    "• حافظة النصوص: الصفحة بقت مضغوطة — سطر عنوان واحد فيه العنوان والعدّاد و«تحديد» وⓘ (حالة الخدمة وإعادة التشغيل وإعدادات إمكانية الوصول والتشخيص والفقاعة جواها)، «حفظ من الحافظة» و«مسح الكل» جنب بعض، والبحث وعدد السطور والترتيب ٣ أزرار صغيرة في سطر واحد كل واحد يفتح قائمة صغيرة. ونافذة «تعديل النص» بقت أكبر (~مرة ونص).\n" +
                    "• الحفظ التلقائي بإمكانية الوصول بقى يحفظ النسخ الحقيقي بس (تغيّر الحافظة) — مش هيحفظ تاني لما تحدد نص أو تعمل تحديد الكل أو تحذف، ومفيش مؤقت ٩٠٠ مللي للتحديد.\n" +
                    "• فقاعة «حافظة النصوص» بقت تبديل: ضغطة تفتح، وضغطة تانية تقفل وترجّعك لنفس الصفحة اللي كنت عليها بضغطة واحدة.\n" +
                    "• اتجاه النص يتبع لغته في كل مكان (عربي RTL / إنجليزي وفرنسي LTR) — بطاقات النصوص، نافذة التعديل، الملاحظات، الحاسبة، وخانات البحث — فعلامات الترقيم بقت في مكانها الصح.\n" +
                    "• كيبورد دفتري: صف الأرقام الثابت اتشال وبقت أرقام صغيرة في ركن الصف العلوي للحروف (١–٠ / 1–0) والضغط المطوّل على الحرف يكتب الرقم؛ الضغط المطوّل على الحروف بيعرض أشكالها (ا → أ إ آ ٱ، و → ؤ، ي → ى ئ، ه → ة)؛ الفاصلة ، و , اتضافت لصفحة الرموز؛ زر 😊 ضغطة = فاصلة حسب اللغة والضغط المطوّل = صفحة الإيموجي؛ وزر 🕘 مكان «اختيار الكيبورد» في شريط الأدوات بيظهر/يخفي شريط آخر ٣ منسوخات (واختيار الكيبورد لسه في ☰).\n" +
                    "• الكتابة بالصوت بقت بتلحق النص الجديد بعد القديم (مش بتستبدله) من غير هزة أو قفز مؤشر، مع مسافة بين الجمل، وتحسين التعرف الأونلاين (Partial results) والأوفلاين (Vosk أو الجهاز) في العربي والإنجليزي والفرنسي.\n" +
                    "• فقاعة دفتري: الأدوات المثبتة تظهر في «المثبتة» فوق بس ومش بتتكرر في شبكة «كل الأدوات» — ولو شلت التثبيت ترجع للشبكة.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٦: الجديد
        SettingsCard(query = q, title = "٥٫٤٦: الجديد") {
            Text(
                "• الكيبورد بقى أطول ~١ سم عن الافتراضي، وصف المسافة السفلي بقى ٣/٤ سمكه والفراغ رايح لباقي صفوف الحروف.\n" +
                    "• الحروف بقت ٤ صفوف (عربي/إنجليزي/فرنسي) بدل ٣ — وحروف العربي كلها موجودة ومعاهم «ذ» (الـ٢٨ حرف + ة ى ء ئ ؤ لا). وفي الإعدادات مفتاح «الوضع السابق» يرجّع ٣ صفوف بشريط أزرار أطول شوية.\n" +
                    "• «تحديد الكل» و«مسح الكل» بقوا أيقونات صغيرة (☑ و 🗑)، وزر «اختيار الكيبورد» ⌨ بقى على شريط الأدوات على طول.\n" +
                    "• إعدادات الكيبورد بقت تفتح من جوه الكيبورد: ☰ ← «إعدادات كيبورد دفتري» — الحجم، شريط الاقتراحات، الوضع السابق، شريط المنسوخات، الصوت والاهتزاز، تصحيح الإملاء، تنزيل موديلات الصوت، ومسح تعلّم الاقتراحات.\n" +
                    "• ٨ مزايا جديدة جوه الكيبورد: شريط آخر ٣ نصوص منسوخة (ضغطة تلصق)، صفحة إيموجي (😊)، أسهم حركة المؤشر ◀ ▶ وفوق/تحت، سحب ⌫ لليسار يمسح كلمة والضغط المطوّل يمسح أسرع، ضغطتين على المسافة = «. » والضغط المطوّل على المسافة تحريك المؤشر، الضغط المطوّل على «.» يطلع ؟ ! ، ؛ … والضغط المطوّل على الأرقام يطلع رموزها، حرف أول الجملة capital تلقائي + مسافة بعد النقطة، وصوت/اهتزاز للأزرار (مقفول افتراضيًا).\n" +
                    "• تصحيح الإملاء: لو الكلمة فيها غلط أول خانة في شريط الاقتراحات تعرض الكلمة الصح (مظللة) — ضغطة تبدّلها، والباقي اقتراحات الكلمة التالية (من قاموس كلماتك المتعلمة + كلمات شائعة مزروعة، بدون تنزيل ولا نت).\n" +
                    "• الكتابة بالصوت بالعربي أسرع: لو فيه نت بيستخدم التعرف الأونلاين (جوجل) دايماً ويبدأ فورًا والكلام يظهر بأول (Partial results)؛ لو النت مقطوع بيستخدم الموديل الأوفلاين (Vosk لو محمّل) أو الأوفلاين بتاع الجهاز. الاقتراحات والتعلّم بيشتغلوا في الخلفية من غير تعليق.\n• ٥٫٤٦٫١: الكتابة بالصوت بقت مستمرة (المايك يفضل شغال لحد ما تدوس ⏹، وإعادة سماع تلقائي، ومهلة سكوت ١٠ ثواني تتظبط ٥/١٠/١٥ من إعدادات الكيبورد، وإذن المايك من جوه الكيبورد). والشريط السفلي بقى نصف سمكه وشريط الأدوات كبر شوية. وتوقّع الكلمة التالية اتحسّن في العربي والإنجليزي والفرنسي (قاموس أكبر + سياق آخر كلمتين + تنعيم احتمالات).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٥: الجديد
        SettingsCard(query = q, title = "٥٫٤٥: الجديد") {
            Text(
                "• كيبورد دفتري: كيبورد خفيف جوه التطبيق بيشتغل بس وهو ظاهر — عربي بترتيب كيبورد سامسونج + إنجليزي + فرنسي بزر 🌐، وزر ⇧ في العربي بيفتح التشكيل، صف أرقام ثابت، ولوحة رموز كاملة.\n" +
                    "• شريط أدوات فوق: ☰ قايمة، «تحديد الكل»، «نسخ»، «لصق»، 📋 (تفتح حافظة النصوص)، 🎤 (كتابة بالصوت)، و«✖ مسح الكل».\n" +
                    "• الكتابة بالصوت باللغات التلاتة: من خدمة الصوت في الموبايل (أوفلاين لو متاح وأونلاين لو محتاج)، أو بموديل Vosk أوفلاين — موديل العربية الصغير (~٩٩٫٥ ميجا) تنزيل اختياري من الإعدادات، والإنجليزي (~٤٠ ميجا) والفرنسي (~٤١ ميجا) اختياريين برضه.\n" +
                    "• مزامنة الحافظة: طول ما «كيبورد دفتري» هو الكيبورد الافتراضي، أي نص بتنسخه في أي تطبيق بيتسجّل تلقائي في «حافظة النصوص» — من غير خدمة إمكانية الوصول.\n" +
                    "• شريط اقتراحات فوق الكيبورد: ٣ كلمات تالية مرتبة بالتكرار + إكمال الكلمة الحالية، بيتعلّم من كتاباتك في سجل n-gram محلي (عربي/إنجليزي/فرنسي) — وله مفتاح إظهار/إخفاء في الإعدادات (افتراضيًا ظاهر) وزرار «مسح تعلّم الاقتراحات».\n" +
                    "• الطول ~تلتين كيبورد سامسونج، وفيه إعداد للحجم (صغير/متوسط/كبير) وللغة البداية في كارت «كيبورد دفتري».",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ كيبورد دفتري
        SettingsCard(query = q, title = "كيبورد دفتري") {
            var kbEnabled by remember { mutableStateOf(KbPrefs.enabled(context)) }
            var kbCurrent by remember { mutableStateOf(KbPrefs.isCurrent(context)) }
            var kbSize by remember { mutableStateOf(KbPrefs.height(context)) }
            var kbLang by remember { mutableStateOf(KbPrefs.lang(context)) }
            var kbSuggest by remember { mutableStateOf(KbPrefs.suggestOn(context)) }
            var kbOldLayout by remember { mutableStateOf(KbPrefs.oldLayout(context)) }
            var kbClipStrip by remember { mutableStateOf(KbPrefs.clipStrip(context)) }
            var kbSound by remember { mutableStateOf(KbPrefs.sound(context)) }
            var kbSoundStyle by remember { mutableStateOf(KbPrefs.soundStyle(context)) }
            var kbKeyTheme by remember { mutableStateOf(KbPrefs.keyTheme(context)) }
            var kbKeyPreview by remember { mutableStateOf(KbPrefs.keyPreview(context)) }
            var kbEchoExpand by remember { mutableStateOf(KbPrefs.echoExpand(context)) }
            var kbWideGaps by remember { mutableStateOf(KbPrefs.wideGaps(context)) }
            var kbBackMode by remember { mutableStateOf(KbPrefs.backMode(context)) }
            var kbHaptic by remember { mutableStateOf(KbPrefs.haptic(context)) }
            var kbAutoCorrect by remember { mutableStateOf(KbPrefs.autoCorrect(context)) }
            var kbAutoCap by remember { mutableStateOf(KbPrefs.autoCap(context)) }
            var kbAutoSpace by remember { mutableStateOf(KbPrefs.autoSpace(context)) }
            var kbTick by remember { mutableStateOf(0) }
            var micOk by remember {
                mutableStateOf(
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        context, android.Manifest.permission.RECORD_AUDIO
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                )
            }
            val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { g ->
                micOk = g
                ToastCompat.show(
                    context,
                    if (g) "المايك مسموح ✓" else "المايك لسه مش مسموح — اسمحه من إعدادات الموبايل",
                    !g
                )
            }
            val modelReady: Map<String, Boolean> = remember(kbTick) {
                KbModel.ALL.associate { it.id to KbModel.isReady(context, it.id) }
            }
            Text(
                "كيبورد خفيف جوه دفتري بيشتغل بس وهو ظاهر على الشاشة — لو رجعت لكيبورد سامسونج كل حاجة زي ما كانت. " +
                    "لو خليته الكيبورد الافتراضي، بيقرا أي نص تنسخه في أي تطبيق ويسجّله تلقائي في «حافظة النصوص».",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    kbCurrent -> "🟢 كيبورد دفتري هو الكيبورد الحالي ✓"
                    kbEnabled -> "🟠 الكيبورد مفعّل بس مش مختار كافتراضي — اختاره من «اختيار الكيبورد»"
                    else -> "🔴 الكيبورد لسه مش مفعّل — دوس «تفعيل الكيبورد» وعلّم على «كيبورد دفتري»"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (kbCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = {
                    KbPrefs.openImeSettings(context)
                    kbEnabled = KbPrefs.enabled(context)
                    kbCurrent = KbPrefs.isCurrent(context)
                }) { Text("تفعيل الكيبورد") }
                TextButton(onClick = {
                    KbPrefs.showPicker(context)
                    kbEnabled = KbPrefs.enabled(context)
                    kbCurrent = KbPrefs.isCurrent(context)
                }) { Text("اختيار الكيبورد") }
                TextButton(onClick = {
                    kbEnabled = KbPrefs.enabled(context)
                    kbCurrent = KbPrefs.isCurrent(context)
                    kbTick = kbTick + 1
                }) { Text("تحديث الحالة") }
            }
            Text("حجم الكيبورد (الافتراضي ~تلتين كيبورد سامسونج):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf("small" to "صغير", "med" to "متوسط", "large" to "كبير")) {
                    FilterChip(
                        selected = kbSize == id,
                        onClick = {
                            kbSize = id
                            KbPrefs.setHeight(context, id)
                            settings.click()
                            ToastCompat.show(context, "حجم الكيبورد اتغيّر — اقفل الكيبورد وافتحه تاني")
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("لغة الكيبورد لما يفتح:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf("ar" to "العربية", "en" to "English", "fr" to "Français")) {
                    FilterChip(
                        selected = kbLang == id,
                        onClick = {
                            kbLang = id
                            KbPrefs.setLang(context, id)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("شكل الكيبورد:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf("capsule" to "الجديد (كبسول داكن)", "classic" to "الكلاسيكي")) {
                    FilterChip(
                        selected = kbKeyTheme == id,
                        onClick = {
                            kbKeyTheme = id
                            KbPrefs.setKeyTheme(context, id)
                            settings.click()
                            ToastCompat.show(context, "شكل الكيبورد اتغيّر — اقفل الكيبورد وافتحه تاني")
                        },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            SwitchRow("المايك مسموح للكتابة بالصوت", micOk) { on ->
                if (on && !micOk) {
                    micAsk.launch(android.Manifest.permission.RECORD_AUDIO)
                } else if (!on) {
                    ToastCompat.show(context, "للإلغاء: إعدادات الموبايل ← التطبيقات ← دفتري ← الأذونات", true)
                }
            }
            SwitchRow("شريط الاقتراحات (الكلمة التالية)", kbSuggest) { on ->
                kbSuggest = on
                KbPrefs.setSuggestOn(context, on)
                settings.click()
                ToastCompat.show(context, if (on) "شريط الاقتراحات اتفتح — اقفل الكيبورد وافتحه تاني" else "شريط الاقتراحات اتقفل — اقفل الكيبورد وافتحه تاني")
            }
            SwitchRow("فقاعة الحرف فوق الزر وقت الضغط", kbKeyPreview) { on ->
                kbKeyPreview = on
                KbPrefs.setKeyPreview(context, on)
                settings.click()
            }
            SwitchRow("خانة المكتوب تكبر وقت الكتابة (فوق التلات أزرار)", kbEchoExpand) { on ->
                kbEchoExpand = on
                KbPrefs.setEchoExpand(context, on)
                settings.click()
                ToastCompat.show(context, if (on) "الخانة هتكبر وقت الكتابة — اقفل الكيبورد وافتحه تاني" else "الخانة هتفضل بنفس الحجم — اقفل الكيبورد وافتحه تاني")
            }
            SwitchRow("مسافات أوسع بين الأزرار (شكل الكبسول)", kbWideGaps) { on ->
                kbWideGaps = on
                KbPrefs.setWideGaps(context, on)
                settings.click()
                ToastCompat.show(context, if (on) "المسافات بقت أوسع — اقفل الكيبورد وافتحه تاني" else "المسافات رجعت زي الأول — اقفل الكيبورد وافتحه تاني")
            }
            Spacer(Modifier.height(4.dp))
            Text("إعدادات الكيبورد الجديدة (٥٫٤٦) — كلها موجودة من جوه الكيبورد كمان (☰ ← إعدادات كيبورد دفتري):", style = MaterialTheme.typography.labelMedium)
            SwitchRow("الوضع السابق (٣ صفوف حروف بدل ٤)", kbOldLayout) { on ->
                kbOldLayout = on
                KbPrefs.setOldLayout(context, on)
                settings.click()
                ToastCompat.show(context, if (on) "رجع لـ٣ صفوف حروف — شريط الأزرار أطول شوية" else "٤ صفوف حروف — الوضع الجديد")
            }
            SwitchRow("شريط آخر المنسوخات جوه الكيبورد (آخر ٣ نصوص، ضغطة تلصق)", kbClipStrip) { on ->
                kbClipStrip = on
                KbPrefs.setClipStrip(context, on)
                settings.click()
            }
            SwitchRow("صوت الأزرار (مفعّل افتراضيًا)", kbSound) { on ->
                kbSound = on
                KbPrefs.setSound(context, on)
                settings.click()
            }
            Text("نوع صوت الأزرار:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf(
                    "click" to "نقرة حادة",
                    "tick" to "طقطقة",
                    "mech" to "مفتاح ميكانيكي",
                    "soft" to "خفيف"
                )) {
                    FilterChip(
                        selected = kbSoundStyle == id,
                        onClick = {
                            kbSoundStyle = id
                            KbPrefs.setSoundStyle(context, id)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("سلوك زر المسح ⌫:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf(
                    "auto" to "تلقائي: حرف عادي، وكلمة وقت الصوت",
                    "word" to "كلمة كلمة دايماً",
                    "char" to "حرف حرف دايماً"
                )) {
                    FilterChip(
                        selected = kbBackMode == id,
                        onClick = {
                            kbBackMode = id
                            KbPrefs.setBackMode(context, id)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            SwitchRow("اهتزاز الأزرار", kbHaptic) { on ->
                kbHaptic = on
                KbPrefs.setHaptic(context, on)
                settings.click()
            }
            SwitchRow("تصحيح الإملاء في شريط الاقتراحات", kbAutoCorrect) { on ->
                kbAutoCorrect = on
                KbPrefs.setAutoCorrect(context, on)
                settings.click()
            }
            SwitchRow("حرف كبير أول الجملة (إنجليزي/فرنسي)", kbAutoCap) { on ->
                kbAutoCap = on
                KbPrefs.setAutoCap(context, on)
                settings.click()
            }
            SwitchRow("مسافة تلقائية بعد النقطة", kbAutoSpace) { on ->
                kbAutoSpace = on
                KbPrefs.setAutoSpace(context, on)
                settings.click()
            }
            Text(
                "• صفوف الحروف بقت ٤ (عربي/إنجليزي/فرنسي) وكل حروف العربي موجودة ومعاهم «ذ» — والوضع السابق يرجّع ٣ صفوف.\n" +
                    "• ٨ مزايا جوه الكيبورد: شريط آخر المنسوخات، صفحة إيموجي 😊، أسهم المؤشر ◀ ▶ (وفوق/تحت في صفحة الرموز)، سحب ⌫ لليسار يمسح كلمة والضغط المطوّل أسرع، ضغطتين على المسافة = «. » والضغط المطوّل على المسافة تحريك المؤشر، الضغط المطوّل على «.» يطلع ؟ ! ، ؛ … وعلى الأرقام يطلع رموزها، حرف أول الجملة capital تلقائي + مسافة بعد النقطة، وصوت/اهتزاز للأزرار (مقفول افتراضيًا).\n" +
                    "• تصحيح الإملاء: أول خانة في شريط الاقتراحات بتعرض الكلمة الصح مظللة (ضغطة تبدّلها)، والباقي اقتراحات الكلمة التالية — من قاموس كلماتك + كلمات شائعة مزروعة، بدون تنزيل ولا نت.\n" +
                    "• الكتابة بالصوت بالعربي أسرع: فيه نت → تعرف أونلاين (جوجل) فورًا وبـPartial results؛ مفيش نت → الموديل الأوفلاين (Vosk) أو أوفلاين الجهاز.",
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                "الاقتراحات بتتعلم من كتاباتك على الكيبورد (سجل كلمات وثنائي وثلاثي محلي جوه الجهاز — بدون نت) وبتعرض ٣ كلمات تالية بالتكرار + إكمال الكلمة الحالية، بالعربي والإنجليزي والفرنسي.",
                style = MaterialTheme.typography.labelSmall
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = {
                    KbLearn.clearAll(context)
                    kbTick = kbTick + 1
                    ToastCompat.show(context, "تعلّم الاقتراحات اتمسح ✓")
                }) { Text("مسح تعلّم الاقتراحات") }
            }
            Text(
                "موديلات الكتابة بالصوت أوفلاين (اختيارية — تنزيل مرة واحدة وبعدها شغل بدون نت):",
                style = MaterialTheme.typography.labelMedium
            )
            for (inf in KbModel.ALL) {
                val ready = modelReady[inf.id] == true
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${inf.title} — ${inf.mb} ميجا" + if (ready) " ✓ محمّل" else "",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (ready) {
                        TextButton(onClick = {
                            KbModel.delete(context, inf.id)
                            kbTick = kbTick + 1
                            ToastCompat.show(context, "اتمسح موديل ${inf.title}")
                        }) { Text("حذف") }
                    } else {
                        TextButton(onClick = {
                            KbModel.startDownload(context, inf.id)
                            kbTick = kbTick + 1
                        }) { Text("تنزيل") }
                    }
                }
            }
            Text(
                "ملاحظات: الكيبورد ما بيستهلكش حاجة وهو مقفول، وبيشتغل بس وهو ظاهر. " +
                    "الصوت العربي أوفلاين محتاج موديل العربية (~٩٩٫٥ ميجا Zip، وبعد الفك ~١٥٠–٢٠٠ ميجا على الجهاز)؛ الإنجليزي والفرنسي ~٤٠ ميجا لكل واحد. " +
                    "من غير موديل، الكتابة بالصوت بتستخدم خدمة الصوت في الموبايل (ممكن تحتاج نت). " +
                    "زر 📋 في الكيبورد بيفتح «حافظة النصوص». شريط الاقتراحات فوق الكيبورد بيتعلّم من كتاباتك محليًا — تقدر تخفيه من المفتاح فوق أو تمسح تعلّمه. ولتعطيل الكيبورد: إعدادات الموبايل ← إدارة الكيبوردات ← شيل «كيبورد دفتري». " +
                    "موديلات أكبر اختيارية (٥٫٤٨): العربي ~٣١٨ ميجا والإنجليزي ~١٢٨ ميجا — لو محمّلة بتشتغل بدل الصغير أوتوماتيك في الأوفلاين.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٣: الجديد
        SettingsCard(query = q, title = "٥٫٤٣: الجديد") {
            Text(
                "• الحفظ الفوري للحافظة اتعمل من جذوره: الخدمة بتسمع تغيّر الحافظة من النظام مباشرة (PrimaryClipChangedListener) وتقرا النص وتحفظه فورًا، ولو القراءة اترفضت بتفحص الحافظة مع أحداث إمكانية الوصول كل ٣٠٠ مللي، وفضل احتياطي النص المحدد وزر «نسخ». ومعاها حالة أخضر/أحمر وزرار «إعادة تشغيل الخدمة» عشان سامسونج ساعات بتقفل الخدمة بعد التحديث.\n" +
                    "• شاشة «ⓘ تشخيص الحافظة»: آخر ١٠ أحداث (النوع والتطبيق والوقت ونتيجة قراءة الحافظة) + آخر نص اتسجل + زرار «📋 نسخ تجريبي» بنص عشوائي تتأكد بيه إن الخدمة بتمسك.\n" +
                    "• فقاعة عائمة صغيرة ونصف شفافة خاصة بحافظة النصوص فوق كل التطبيقات: تتسحب وتفضل مكانها، وضغطة تفتح النصوص المنسوخة على طول — اختيارية تتفتح/تتقفل من إعدادات حافظة النصوص وهي مستقلة عن فقاعة دفتري.\n" +
                    "• الفقاعة العامة: العرض زي ما هو ٢٦٠dp والطول زاد شوية (منطقة عرض الأدوات بقت أطول)، والأزرار بتتقسم على المساحة الكلية وتصغر تدريجياً لو الأدوات زادت عشان تستوعب الكل.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤٢: الجديد
        SettingsCard(query = q, title = "٥٫٤٢: الجديد") {
            Text(
                "• الحفظ التلقائي الفوري شغال صح: خدمة إمكانية الوصول بقت تاخد النص المحدد من الشاشة نفسها (من أحداث إمكانية الوصول) بدل ما تعتمد على الحافظة اللي أندرويد ١٠+ بيمنع قراءتها في الخلفية — فالنسخ ورا بعضهم بيتحفظوا كلهم مش آخر واحد بس. ولسه معاه إشعار «📋 اتسجل في حافظة النصوص» بزرّي «حفظ» و«تراجع»، والحالة بتظهر «الخدمة مفعّلة/غير مفعّلة».\n" +
                    "• «حافظة النصوص» بقت تفتح على النصوص المحفوظة على طول — شاشة الفولدر الوسطانية اتشالت (ضغطة واحدة → النصوص).\n" +
                    "• «الترتيب»: الأحدث فوق (الافتراضي) أو الأقدم فوق — والاختيار بيتحفظ، وقسم «المثبتة» لسه فوق.\n" +
                    "• شيلنا ⋮ من جنب كل نص: ضغطة = نسخ، ضغطة مطولة = الاختيارات (نسخ/تعديل/مشاركة/تثبيت/حذف)، ضغطتين = تعديل.\n" +
                    "• الفقاعة العائمة: «كل الأدوات» و«ابحث في الأدوات» زرارين صغيرين جنب بعض فوق، و«إخفاء فقاعة المايك» و«إخفاء الفقاعة» زرارين صغيرين تحت خالص، ومسافات أقل وأزرار كلها بنفس الحجم تستغل المساحة لعرض أكبر عدد من الأدوات.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤١: الجديد
        SettingsCard(query = q, title = "٥٫٤١: الجديد") {
            Text(
                "• أداة جديدة «حافظة النصوص» 📋: فولدر واحد اسمه «النصوص المنسوخة» جواه ملف واحد — كل نص بتنسخه بيتضاف في آخر الملف بالترتيب وقبله التاريخ والوقت بخط صغير.\n" +
                    "• ضغطة على النص = نسخ فوري («اتنسخ»)، ضغطتين = فتح للتعديل، و⋮ فيه: نسخ، تعديل، مشاركة، 📌 تثبيت/إلغاء التثبيت، 🗑 حذف. التثبيت بلا حد والمثبتة ليها قسم فوق (ويفضل في مكانه في الملف).\n" +
                    "• بحث داخلي بيميّز الكلمة، وعدد السطور المعروضة (١/٢/٣/٤/النص كامل)، وتحديد أي جزء من النص ونسخه أو «نسخ الكل»، وتراجع بعد الحذف/المسح.\n" +
                    "• الحفظ: تلقائي أول ما دفتري أو الأداة تتفتح (الافتراضي شغال)، وزرار «حفظ من الحافظة» جوه الملف، و«شارك ← حفظ في حافظة النصوص» من أي تطبيق. المكرر خلال دقيقة بيتجاهل، وأي نص أطول من ٥٠ ألف حرف بيتقص مع ملاحظة — والعدد بلا حد.\n" +
                    "• واختياري في إعدادات حافظة النصوص: «حفظ تلقائي فوري (إمكانية الوصول)» — خدمة Accessibility مقفولة افتراضيًا تراقب النسخ وتحفظ النص فورًا من أي تطبيق، مع إشعار «📋 اتسجل في حافظة النصوص» فيه «حفظ» و«تراجع»، وشاشة تعليمات توصّلك لـ Settings → Accessibility. من غير تفعيلها كل حاجة شغالة عادي.\n" +
                    "• طرق الوصول: أيقونة 📋 في الفقاعة العائمة، شريط أدوات الإشعار، ويدجت «حافظة النصوص» الصغير، البحث الموحد، والمشاركة من أي تطبيق. الملف داخل النسخة الاحتياطية الأسبوعية.\n" +
                    "• الفقاعة العائمة: ٥ أزرار في الصف (كانت ٤) — الفقاعة اتوسّعت أفقيًا بنفس حجم الأزرار (مش تصغير)، والطول زاد ~سم؛ والمثبتة صفوف ٥×N والسحب والتثبيت زي ما هم.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٤١: حافظة النصوص
        SettingsCard(query = q, title = "حافظة النصوص") {
            var c41Auto by remember { mutableStateOf(ClipPrefs.autoSave(context)) }
            var c41Secrets by remember { mutableStateOf(ClipPrefs.ignoreSecrets(context)) }
            var c41Tap by remember { mutableStateOf(ClipPrefs.tapCopy(context)) }
            var c41Lines by remember { mutableStateOf(ClipPrefs.lines(context)) }
            var c41Sort by remember { mutableStateOf(ClipPrefs.sortOrder(context)) }
            var c41Access by remember { mutableStateOf(ClipPrefs.instantAccess(context)) }
            var c41AccessOn by remember { mutableStateOf(ClipAccess.enabled(context)) }
            var c41Live by remember { mutableStateOf(ClipAccess.serviceConnected(context)) }
            var c41Help by remember { mutableStateOf(false) }
            var c41Diag by remember { mutableStateOf(false) }
            var c41Bubble by remember { mutableStateOf(ClipPrefs.clipBubble(context)) }
            Text(
                "فولدر «النصوص المنسوخة» جواه ملف واحد، كل نص بتنسخه بيتحفظ فيه بالترتيب — من غير حد لعدد النصوص.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("حفظ تلقائي عند فتح دفتري", c41Auto) { on ->
                c41Auto = on
                ClipPrefs.setAutoSave(context, on)
                settings.click()
            }
            SwitchRow("تجاهل كلمات المرور وأكواد التحقق", c41Secrets) { on ->
                c41Secrets = on
                ClipPrefs.setIgnoreSecrets(context, on)
                settings.click()
            }
            SwitchRow("النسخ بضغطة", c41Tap) { on ->
                c41Tap = on
                ClipPrefs.setTapCopy(context, on)
                settings.click()
            }
            Text("عدد السطور المعروضة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf("1" to "١", "2" to "٢", "3" to "٣", "4" to "٤", "all" to "النص كامل")) {
                    FilterChip(
                        selected = c41Lines == id,
                        onClick = {
                            c41Lines = id
                            ClipPrefs.setLines(context, id)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("الترتيب:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label) in listOf("new" to "الأحدث فوق", "old" to "الأقدم فوق")) {
                    FilterChip(
                        selected = c41Sort == id,
                        onClick = {
                            c41Sort = id
                            ClipPrefs.setSortOrder(context, id)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            SwitchRow("حفظ تلقائي فوري (إمكانية الوصول)", c41Access) { on ->
                c41Access = on
                ClipPrefs.setInstantAccess(context, on)
                settings.click()
                c41AccessOn = ClipAccess.enabled(context)
                if (on && !c41AccessOn) c41Help = true
            }
            Text(
                if (c41AccessOn)
                    "الحالة: الخدمة مفعّلة ✓ — أي نص تنسخه في أي تطبيق يتسجل فورًا ويجيلك إشعار فيه «حفظ» و«تراجع»."
                else
                    "الحالة: الخدمة غير مفعّلة — اختياري ومقفول افتراضيًا، ومن غيرها كل حاجة شغالة عادي. التفعيل من «تعليمات التفعيل».",
                style = MaterialTheme.typography.labelSmall
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = {
                    c41AccessOn = ClipAccess.enabled(context)
                    c41Live = ClipAccess.serviceConnected(context)
                    c41Help = true
                }) { Text("تعليمات التفعيل") }
                TextButton(onClick = {
                    ClipAccess.openSettings(context)
                }) { Text("إعدادات إمكانية الوصول") }
                TextButton(onClick = {
                    val ok = ClipAccess.restart(context)
                    c41AccessOn = ClipAccess.enabled(context)
                    c41Live = ClipAccess.serviceConnected(context)
                    ToastCompat.show(context, if (ok) "الخدمة اتعاد تشغيلها ✓" else "شغّل الخدمة من إعدادات إمكانية الوصول", !ok)
                }) { Text("🔄 إعادة تشغيل الخدمة") }
                TextButton(onClick = { c41Diag = true }) { Text("ⓘ تشخيص الحافظة") }
            }
            Text(
                when {
                    c41AccessOn && c41Live -> "🟢 الخدمة مفعّلة ومتصلة ✓"
                    c41AccessOn -> "🟠 الخدمة مفعّلة بس مش متصلة — جرّب «إعادة تشغيل الخدمة»"
                    else -> "🔴 الخدمة غير مفعّلة"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (c41AccessOn && c41Live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow("فقاعة حافظة النصوص العائمة (فوق كل التطبيقات)", c41Bubble) { on ->
                c41Bubble = on
                ClipPrefs.setClipBubble(context, on)
                settings.click()
                if (on) {
                    if (ClipBubbleService.canDraw(context)) {
                        ClipBubbleService.ensure(context)
                        ToastCompat.show(context, "فقاعة حافظة النصوص ظهرت ✓")
                    } else {
                        ClipBubbleService.openOverlaySettings(context)
                        ToastCompat.show(context, "اسمح بالظهور فوق التطبيقات", true)
                    }
                } else {
                    ClipBubbleService.stop(context)
                }
            }
            if (c41Diag) {
                ClipDiagDialog(onDismiss = {
                    c41Diag = false
                    c41AccessOn = ClipAccess.enabled(context)
                    c41Live = ClipAccess.serviceConnected(context)
                })
            }
            if (c41Help) {
                ClipAccessHelpDialog(onDismiss = {
                    c41Help = false
                    c41AccessOn = ClipAccess.enabled(context)
                })
            }
            TextButton(onClick = {
                settings.click()
                onClose()
                runCatching {
                    context.startActivity(
                        android.content.Intent(context, MainActivity::class.java).apply {
                            addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                            putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
                        }
                    )
                }
            }) { Text("📋 افتح حافظة النصوص") }
        }

        // ------------------------------------------------ ٥٫٤٠: الجديد
        SettingsCard(query = q, title = "٥٫٤٠: الجديد") {
            var s40Bubble by remember { mutableStateOf(V538Prefs.bubbleOn(context)) }
            Text(
                "• الآلة الحاسبة العادية: لصق عملية طويلة من ملاحظة أو واتساب شغّال — أي سطور جديدة بتتحول «+»، والأرقام العربية وعلامات الاتجاه الخفية بتتنضف، والناتج يظهر على طول مهما طالت السلسلة.\n" +
                    "• ٥ مظاهر/ألوان جديدة للآلة الحاسبة: «ذهبي فاخر»، «أزرق المحيط»، «وردي ناعم»، «أخضر الغابة»، «رملي دافي» — من إعدادات الحاسبة أو من «مظهر الحاسبة الافتراضي» هنا.\n" +
                    "• السكتش: التكبير بقى شغال صح ويكبّر على النقطة اللي تحت صباعك، والتحريك بالإصبع شغال (زر ✋ تحريك أو بإصبعين) وإنت مكبّر — لحد ٥٠٠٪.\n" +
                    "• صفحة السكتش بقت واسعة تقريبًا ملء الشاشة — المكان كله للرسم وزر ✕ صغير فوق للخروج.\n" +
                    "• شاشة الملاحظة: فقاعة 🧰 صغيرة عائمة تتسحب لأي مكان — ضغطة تفتح كل أدوات الملاحظة (التنسيق، تحديد الكل، تراجع/إعادة، بحث، ترجمة، اقرأ بصوت، مشاركة، سكتش، وباقي الأدوات) والشريط العلوي زي ما هو.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(6.dp))
            SwitchRow("فقاعة أدوات الملاحظة العائمة", s40Bubble) { on ->
                s40Bubble = on
                V538Prefs.setBubbleOn(context, on)
                settings.click()
            }
        }

        // ------------------------------------------------ ٥٫٣٩: الجديد
        SettingsCard(query = q, title = "٥٫٣٩: الجديد") {
            var s39Font by remember { mutableStateOf(V538Prefs.fontScale(context)) }
            var s39Line by remember { mutableStateOf(V538Prefs.lineFactor(context)) }
            Text(
                "• شاشة الملاحظة (وضع التعديل): سهمين صغيرين «↶» و«↷» فوق — تراجع وإعادة لأي كتابة أو تنسيق، وبيتفتحوا لما يكون في حاجة تترجع، وباهتين لما مفيش.\n" +
                    "• تباعد الأسطر في الملاحظة بقى بيكبر مع حجم الخط: لو كبّرت الكلام (A+) أو خلّيت عنوان، المسافة بين الأسطر بتزيد معاه — مش ثابتة ومزنوقة.\n" +
                    "• الآلة الحاسبة العادية: الكلام العربي المكتوب جنب الرقم (زي «عاش يا عبقري لا تتوقف») خطه أكبر بكتير، وله إعداد لوحده «حجم خط الكتابة العربية» (عادي/كبير/أكبر/ضخم) في الإعدادات وفي إعدادات الحاسبة.\n" +
                    "• الكتابة العربية في سطر الآلة مفتوحة بلا حد — شيلنا حد الـ٢٤ حرف.\n" +
                    "• خطوط الخلفية الثابتة في شريط الحاسبة اتشالت — بدلها خط رفيع تحت كل سطر بيمشي مع السطر نفسه زي ورقة مسطرة حقيقية.\n" +
                    "• مشاركة الحاسبة: الكلام العربي بيطلع مع الأرقام في مشاركة النص والصورة مع بعض (مش الأرقام والعمليات بس).",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(6.dp))
            Text("حجم خط الملاحظة:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label, v) in listOf(Triple("small", "صغير", 0.85f), Triple("medium", "متوسط", 1f), Triple("large", "كبير", 1.2f))) {
                    FilterChip(
                        selected = kotlin.math.abs(s39Font - v) < 0.03f,
                        onClick = {
                            s39Font = v
                            V538Prefs.setFontScale(context, v)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("تباعد الأسطر (بيزيد تلقائيًا مع حجم الخط):", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((id, label, v) in listOf(Triple("tight", "ضيق", 1.4f), Triple("normal", "عادي", 1.5f), Triple("wide", "واسع", 1.8f))) {
                    FilterChip(
                        selected = kotlin.math.abs(s39Line - v) < 0.03f,
                        onClick = {
                            s39Line = v
                            V538Prefs.setLineFactor(context, v)
                            settings.click()
                        },
                        label = { Text(label) }
                    )
                }
            }
        }

        // ٥٫٣٧: الجديد
        SettingsCard(query = q, title = "٥٫٣٧: الجديد") {
            Text(
                "• قارئ الملاحظة: نص الملاحظة كله بقى حقل واحد متواصل — تقدر تحدد من أي كلمة لأي كلمة بمقبضين زي قارئ الروابط، وقايمة تحديد عربية فيها نسخ الكل/نسخ/ترجم/اقرأ بصوت/بحث.\n" +
                    "• الآلة الحاسبة العادية: خط أكبر (الافتراضي ١١٥٪) وإعداد «الآلة الحاسبة: حجم الخط» (عادي/كبير/أكبر/ضخم) في الإعدادات وفي إعدادات الحاسبة، والكتابة من غير أي حد لعدد الحروف.\n" +
                    "• المسجّل: «دمج» و«استكمال» بقوا يشتغلوا حتى لو التسجيلين بصيغ مختلفة (تحويل تلقائي لـ 44.1kHz mono وإعادة ترميز).\n" +
                    "• السكتش: ملء الشاشة، تكبير لحد ٥٠٠٪ (زرار أو بإصبعين) وتحرّك، خطوط أنعم، والنقرة الواحدة ترسم نقطة.\n" +
                    "• جهات الاتصال السريعة: «📥 من جهات الهاتف» بيقرأ كل الحسابات (جوجل/الهاتف/الشريحة) مع عدد كل حساب؛ لحد ٤ أرقام لنفس الاسم مع «⭐ مميز»؛ زر «＋ رقم تاني» في الإضافة والتعديل؛ الضغطة المطوّلة على الاسم تفتح «✏️ تعديل / ＋ ضيف رقم»؛ ولكل رقم 📞 و💬.\n" +
                    "• ويدجت جهات الاتصال: زر ✏️ يفتح شاشة الجهات السريعة على طول.\n" +
                    "• «مكان الحفظ» في إعدادات جهات الاتصال: الهاتف أو حساب جوجل مسجّل على الجهاز + زر نقل كل الجهات بين الاتنين.\n" +
                    "• ويدجت ⭐ الهام جدًا: أصغر (٢×٢ مصغّرة) من غير تداخل أزرار.\n" +
                    "• حاسبة الملاحظات: في «دمج الورقات» تدوس على اسم الورقة تدخّلها أو تشيلها من الدمج، والمجموع للورقات المختارة بس. (حاسبة الملاحظات نفسها زي ٥٫٣٦.)\n" +
                    "• الإعدادات الجديدة كلها قابلة للبحث من خانة البحث.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ٥٫٣٦: الجديد
        SettingsCard(query = q, title = "٥٫٣٦: الجديد") {
            Text(
                "• ويدجت «PDF من صور» تفتح الأداة على طول + الأداة في الفقاعة العائمة وفي كل الأدوات.\n" +
                    "• الفقاعة: ٤ أدوات في السطر، والأدوات المثبّتة (حتى ١٥) تحت بعضها في صفوف من غير تمرير أفقي، والطول يزيد مع عددها.\n" +
                    "• جهات الاتصال السريعة: «📥 من جهات الهاتف» لاختيار أي عدد من جهات اتصال الموبايل (بحث + تحديد متعدد)، وفولدر «⭐ الهام جدًا» اختيار يدوي بفلتر وويدجت واختصار جوه ويدجت الجهات.\n" +
                    "• حاسبة الملاحظات: ترتيب العملية مظبوط من الشمال لليمين والنتيجة يمين، وزر ⛶ لتوسعة السطر.\n" +
                    "• ربط التسجيل بالملاحظة: زر 📝 في التسجيل يفتح الملاحظة، وزر 🎯 في الملاحظة يفتح التسجيل، وزر 📼 يفتح قايمة التسجيلات، وشريط التسجيل في الملاحظة بقى أصغر.\n" +
                    "• الآلة الحاسبة: خط ملون تحت نهاية العملية وبداية عملية جديدة، وخط أكبر، ومن غير حد لطول الرقم.\n" +
                    "• السكتش في الملاحظات: ورقة فاضية أو مسطرة، قلم/ماركر/هايلايت، سمك وألوان، والرسمة تتحفظ جوه الملاحظة.\n" +
                    "• الإعدادات الجديدة كلها قابلة للبحث من خانة البحث.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        SettingsCard(query = q, title = "٥٫٣٥: الجديد") {
            Text(
                "• قايمة التسجيلات أسرع في الفتح والحذف (المدة بتتخزن وتتقرأ من الكاش).\n" +
                    "• التسجيل جوه فولدر مفتوح بيروح تلقائيًا لنفس الفولدر.\n" +
                    "• بعد «💾 حفظ» في شاشة الموجة: شاشة صغيرة لتغيير الاسم على طول والاسم محدّد والكيبورد مفتوح.\n" +
                    "• المشغّل المصغّر (دوسة على المثلث جنب التسجيل): شريط سحب لأي مكان، وقف مؤقت واستئناف، قفز ⏪ ⏩ بخطوة تحددها (٣/٥/٧/١٠/١٥/٣٠ ثانية)، وسرعات 0.75×–2×.\n" +
                    "• شريط علوي مصغّر في سطر واحد: ⚙ إعدادات، 🔍 بحث، ⇅ ترتيب، 📁 فولدرات، 👁 إظهار/إخفاء (نص التفريغ وتفاصيل التسجيل)، و⋮ (فولدر جديد/تحديد الكل/استيراد).\n" +
                    "• الفقاعة: شبكة أدوات ٣ في السطر + بحث جوه الفقاعة + «حاسبة: ورقة جديدة»؛ الملاحظة السريعة والقصاصة السريعة بيقفلوا والكيبورد مفتوح.\n" +
                    "• صور الملاحظات: تكبير وتحريك، قص، تدوير ٩٠°، ورسم بألوان وأقلام مختلفة السمك؛ والتحديد في قارئ الملاحظة بقى متواصل بين الفقرات بمقبضين.\n" +
                    "• حاسبة الملاحظات: ورقات متعددة بأسماء + تبديل + دمج الورقات بمجموع كل ورقة والمجموع الكلي.\n" +
                    "• الآلة الحاسبة: نتيجة حيّة أثناء الكتابة وتكمّل على اللي فات (5+6 ← 11، +3 ← 14).\n" +
                    "• PDF من صور: زر «💾 إنشاء وحفظ» في «PDF من صور» وفي الماسح، ومكان الحفظ يتغير من كارت «PDF من صور: مكان الحفظ».\n" +
                    "• ويدجت الصلاة: شيلنا «الصلاة القادمة» — اسم الصلاة ووقتها، وتحته باقي الوقت، وتحته الوقت الحالي بالساعة:الدقيقة:الثانية بيتحرك لوحده.\n" +
                    "• جهات الاتصال السريعة: زر «📱 حفظ على الهاتف» يحفظ الجهة في جهات اتصال الموبايل.\n" +
                    "• الإعدادات الجديدة كلها قابلة للبحث من خانة البحث.",
                style = MaterialTheme.typography.labelSmall
            )
        }

        // ------------------------------------------------ ٥٫٢٨: قارئ PDF
        SettingsCard(query = q, title = "قارئ PDF") {
            Text("وضع العرض الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val modes = listOf(
                    "single" to "صفحة-صفحة",
                    "hpage" to "أفقي",
                    "vcont" to "عمودي متصل",
                    "hcont" to "أفقي متصل"
                )
                for ((id, label) in modes) {
                    FilterChip(
                        selected = settings.pdfViewMode == id,
                        onClick = {
                            settings.click()
                            settings.setPdfViewMode(id)
                        },
                        label = { Text(label) }
                    )
                }
            }
            Text("الملاءمة الافتراضية:", style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = settings.pdfFit == "crop",
                    onClick = {
                        settings.click()
                        settings.setPdfFit("crop")
                    },
                    label = { Text("ملء الشاشة تلقائيًا") }
                )
                FilterChip(
                    selected = settings.pdfFit == "page",
                    onClick = {
                        settings.click()
                        settings.setPdfFit("page")
                    },
                    label = { Text("ملاءمة الصفحة") }
                )
                FilterChip(
                    selected = settings.pdfFit == "width",
                    onClick = {
                        settings.click()
                        settings.setPdfFit("width")
                    },
                    label = { Text("ملاءمة العرض") }
                )
            }
            SwitchRow("قص الهوامش (ملء الشاشة تلقائيًا)", settings.pdfFit == "crop") { on ->
                settings.click()
                settings.setPdfFit(if (on) "crop" else "page")
            }
            Text(
                "«ملء الشاشة تلقائيًا» (الافتراضي): القارئ بيكشف حدود المحتوى على الصفحة ويقصّ الفراغ الأبيض " +
                    "حواليه، والمحتوى المقصوص يملأ عرض وطول الشاشة — في الوضع العادي وملء الشاشة، وكل أوضاع العرض، " +
                    "من غير فراغ رمادي أو أبيض كبير فوق أو تحت. " +
                    "«ملاءمة الصفحة»: الصفحة كاملة جوه الشاشة. " +
                    "«ملاءمة العرض»: الصفحة بعرض الشاشة ١٠٠٪ من غير قص.",
                style = MaterialTheme.typography.labelSmall
            )
            Text("ثيم القراءة الافتراضي:", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val themes = listOf("day" to "نهاري", "night" to "ليلي", "sepia" to "سيبيا")
                for ((id, label) in themes) {
                    FilterChip(
                        selected = settings.pdfTheme == id,
                        onClick = {
                            settings.click()
                            settings.setPdfTheme(id)
                        },
                        label = { Text(label) }
                    )
                }
            }
            SwitchRow("يبدأ بملء الشاشة", settings.pdfFullDefault) { on ->
                settings.click()
                settings.setPdfFullDefault(on)
            }
            SwitchRow("يكمّل من آخر صفحة وقفت عندها", settings.pdfResume) { on ->
                settings.click()
                settings.setPdfResume(on)
            }
            SwitchRow("الشاشة تفضل شغّالة وقت القراءة", settings.pdfKeepOn) { on ->
                settings.click()
                settings.setPdfKeepOn(on)
            }
            Text(
                "كل الإعدادات دي تتغيّر كمان من جوه القارئ نفسه: الشريط العلوي فيه اسم الملف ورقم الصفحة (دوس عليه تكتب رقم صفحة وتروح)، " +
                    "وزرار ⛶ لملء الشاشة، وزرار ☰ فيه كل الأدوات — أوضاع العرض، الملاءمة، الثيمات، التكبير، المصغرات، الفهرس، الإشارات، " +
                    "«كمّل من حيث وقفت»، البحث في النص، التحديد والترجمة والقراءة بصوت، التظليل، المشاركة والفتح برّه، وأدوات المستند. " +
                    "التكبير بإصبعين (pinch) أو دبل تاب، والصفحة بعرض الشاشة ١٠٠٪ من غير هوامش جانبية — " +
                    "وملاحظة «الملف ده مش فيه طبقة نص» بقت أيقونة ⓘ صغيرة في الشريط (دوس عليها تعرف التفاصيل).",
                style = MaterialTheme.typography.labelSmall
            )
        }

        SettingsCard(query = q, title = "عن دفتري") {
            Text(
                "دفتري ٥٫٥٩ — محرر ملاحظات ومسجل صوتي وأدوات ومسبحة ومواقيت صلاة وأذان وقبلة وماسح مستندات وكيبورد دفتري، كله على جهازك من غير إنترنت.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "الملاحظات في: files/documents • التسجيلات: files/recordings • الصور: files/images • الأذان: files/audio • النصوص المنسوخة: files/clipboard",
                style = MaterialTheme.typography.labelSmall
            )
        }

        SettingsCard(query = q, title = "النسخة الأسبوعية") {
            Text(
                "نسخة ZIP كاملة (ملاحظات وصور وتسجيلات وPDF وإعدادات) بتتحفظ لوحدها كل أسبوع " +
                    "في مجلد Daftari/backups جوه ذاكرة التطبيق، وبنسيب آخر ٤ نسخ بس ونشيل الأقدم. " +
                    "مفيش أي رفع على درايف — كله على جهازك.",
                style = MaterialTheme.typography.bodySmall
            )
            SwitchRow(
                label = "نسخة أوتوماتيك كل أسبوع",
                checked = autoBackupOn,
                onChange = {
                    autoBackupOn = it
                    AutoBackup.setEnabled(context, it)
                    ToastCompat.show(
                        context,
                        if (it) "النسخة الأسبوعية اتفعّلت" else "النسخة الأسبوعية اتقفلت"
                    )
                }
            )
            val lastAt = remember(backupTick) { AutoBackup.lastAt(context) }
            val total = remember(backupTick) { AutoBackup.count(context) }
            Text(
                if (lastAt > 0L) "آخر نسخة: " + Tools.stamp(lastAt) + " • " + total + " نسخة محفوظة"
                else "لسه مفيش نسخة محفوظة",
                style = MaterialTheme.typography.labelSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    settings.click()
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { AutoBackup.writeNow(context) }
                        backupTick++
                        ToastCompat.show(
                            context,
                            if (f != null) "اتعملت نسخة: " + f.name else "مقدرتش أعمل النسخة",
                            f == null
                        )
                    }
                }) { Text("اعمل نسخة دلوقتي") }
                TextButton(onClick = {
                    settings.click()
                    if (!AutoBackup.shareLatest(context)) {
                        ToastCompat.show(context, "مفيش نسخة تشاركها لسه")
                    }
                }) { Text("📤 شارك أحدث نسخة") }
            }
        }

        Spacer(Modifier.height(30.dp))
    }

    if (showFullBackup) {
        Surface(Modifier.fillMaxSize()) {
            BackupPane(onClose = { showFullBackup = false })
        }
    }
    if (showAccounts) {
        Surface(Modifier.fillMaxSize()) {
            AccountsPane(onClose = {
                showAccounts = false
                acctTick++
            })
        }
    }
    if (showMyFiles) {
        Surface(Modifier.fillMaxSize()) {
            MyFilesPane(onClose = {
                showMyFiles = false
                acctTick++
            })
        }
    }
}

/** كلمات البحث لكل كارت إعدادات — البحث في الإعدادات بيدوّر في العنوان والكلمات دي. */
private val settingsKeywords = mapOf(
    "٥٫٢٢: الذكاء والتنظيم" to "تلقائي تفريغ تسجيلات ملخص لوحة اليوم افتح على حاجات قديمة أرشيف احتفظ امسح مدة قدم تنبيه شهر ٣ شهور سنة",
    "٥٫٢٣: المهام وقراءة الصور والتفريغ" to "قراءة الصور تلقائي OCR نص الصورة عربي إنجليزي لغة دقة أعلى دقة عادي tessdata best fast مراجعة النص التفريغ توقيت الجمل اقتراحات ذكية فولدر وسم اقتراح تسجيل سريع ملاحظة سريعة",
    "٥٫٢٥: القراءة بصوت والكتابة وقراءة الصور" to "قراءة بصوت TTS صوت عربي إنجليزي لغة القراءة لغة النص تلقائي حسب لغة النص أونلاين شبكة إنترنت محلي أصوات سرعة OCR قراءة الصور أعلى دقة موديل تحميل عربي إنجليزي سكرول يتبع الكتابة كيبورد مؤشر محرر خانة كتابة",
    "٥٫٢٤: الشكل والقايمة والصوتيات والفقاعة" to "هامش سفلي شريط التنقل الضغطة المطولة قايمة الملاحظة مشاركة النص نسخ النص تثبيت حذف ملف صوتي خارجي تفريغ تلقائي زر تفريغ تسجيل مقطع فوري تسجيل المقطع الفقاعة تثبيت ٧ أدوات المثبتة OCR من الصور استخراج نص ملف صوتي ويدجت المسبحة الذكر التالي دائرة انتقال تلقائي",
    "الوصول السريع" to "اختصارات فتح ملاحظات مسجل ماسح صلاة مسبحة أدوات حاسبة دليل",
    "الوضع" to "ثيم داكن فاتح تلقائي مظهر مود",
    "ثيم الألوان" to "ألوان أخضر بحري أزرق بنفسجي عسلي وردي ثيم",
    "خلفية ورقة المحرر" to "ورق سادة كريمي مربعات نقاط مسطر داكن خلفية",
    "ويدجتس الشاشة الرئيسية" to "ويدجت ويجت شاشة رئيسية صلاة مسبحة ملاحظة تسجيل ماسح رموز قائمة أسعار جهات اتصال واتساب لوحة اليوم تذكيرات آخر الملاحظات بحث استخراج نص ملف صوتي OCR من الصور قائمة التسجيلات تسجيلات الحسابات حساب قصاصة ويدجت قصاصة حافظة النصوص النصوص المنسوخة",
    "حجم خط المحرر" to "خط حجم محرر قراءة كتابة",
    "التبويب الافتراضي" to "تبويب افتراضي فتح بداية",
    "الفقاعة العائمة" to "فقاعة عائمة داخلية حجم شفافية فوق التطبيقات منيو ترتيب سحب حر مكان حافة دايمة دايمًا إعادة تشغيل الفقاعة رجوع بعد الريستارت إعادة التشغيل تحديث التطبيق لمس شريط الإشعارات فتح التطبيق فوق كل التطبيقات ٥ في الصف توسيع عرض طول حافظة النصوص",
    "إشعار الأدوات" to "إشعار إشعارات شريط أدوات رمز رموز ملاحظة تسجيل تذكيرات مهام ثابت مستمر",
    "شريط الأدوات (الإشعار)" to "شريط أدوات الإشعار إشعار إشعارات رموز ملاحظة تسجيل قائمة التسجيلات تسجيلات تذكيرات مهام كاميرا معرض بحث مفكرة روابطي قارئ PDF ملاحظة سريعة ترتيب إخفاء إظهار حد أقصى ٥ ٧ ١٠ الكل رموز بس أسماء رجّع الافتراضي الحسابات حساب حافظة النصوص النصوص المنسوخة",
    "٥٫٢٩: قارئ PDF والفقاعة وشريط الأدوات" to "٥٫٢٩ جديد PDF قص الهوامش ملاءمة الفقاعة دايمة دايمًا شريط الأدوات",
    "٥٫٣٠: قارئ PDF والماسح" to "٥٫٣٠ جديد PDF ملء الشاشة تلقائيًا تلقائي قص الهوامش الماسح ماسح المستندات قص تلقائي إعادة قص تدوير ترتيب مشاركة واتساب حفظ على الهاتف فتح على قد الصورة A4 فلاتر تلقائي مستند أبيض وأسود ملون إضاءة",
    "٥٫٣١: التسجيلات وأذكار الصلاة" to "٥٫٣١ جديد أذكار بعد الصلاة أذكار الصلاة كروت بطاقات عداد عدادات المتبقي إعادة رجوع اضغط على الذكر انتقال تلقائي التالي قائمة التسجيلات الفقاعة شريط الأدوات الإشعار ويدجت أدوات التسجيل قايمة عمودية يمين اليمين الإبهام اقتطاع قص مقبضين مقبض استرجاع تقليم الصمت صمت مشاركة واتساب مشاركة النص إشارة علامة العلامات marker مشاركة الملف تسجيل",
    "الصوت والاهتزاز" to "صوت أزرار نغمة اهتزاز صامت عدم الإزعاج تجاوز بلوتوث",
    "الأذان" to "أذان ملف صوت بلوتوث سماعة تنبيه مسبق تأجيل مدة",
    "الصلاة والموقع" to "صلاة مواقيت موقع مدينة طريقة حساب قبلة",
    "الملاحظات" to "ملاحظات ترتيب عرض أسطر نقاط حفظ تلقائي عدّاد كلمات عنوان مهام قفل تذكير ذكي ذكّرني تاريخ وقت شريحة",
    "التسجيلات" to "تسجيل ترتيب مسجل صوت مدة تلقائي تفريغ",
    "الحاسبة" to "حاسبة كاشير ذاكرة عمليات شريط ازرار صوت",
    "ماسح المستندات" to "الماسح ماسح المستندات مسح مستندات صور كاميرا معرض قص تلقائي إعادة قص تدوير حذف ترتيب صفحات إضافة صفحة فلاتر تلقائي مستند أبيض وأسود ملون إضاءة جودة PDF ضغط على قد الصورة A4 مشاركة واتساب حفظ على الهاتف Downloads Pictures فتح",
    "المسجل" to "مسجل تسجيل صوت جودة حفظ تحويل إعدادات المسجل إبقاء الشاشة مضاءة وقت المكالمات تقليل الضوضاء مكان حفظ التسجيلات مجلد الحفظ",
    "الاختصارات" to "اختصار ضغطة مطوّلة مشاركة ويجت فقاعة",
    "اختصارات الأيقونة" to "اختصار أيقونة ضغطة مطوّلة مشغّل ديناميكي ملاحظة جديدة تسجيل سريع ترتيب اختيار",
    "فحص الاعتماد" to "اعتماد منبهات تذكيرات أذان صلاحيات إشعارات منبهات دقيقة بطارية استثناء اختبار تجربة منبه",
    "شارك إلى دفتري" to "مشاركة شارك واتساب معرض PDF صورة نص فولدر افتراضي فتح الملاحظة",
    "سلة المهملات" to "سلة حذف استرجاع مدة محذوف",
    "الأذونات" to "أذونات إشعارات موقع منبهات دقيقة بطارية فوق التطبيقات",
    "نسخة كاملة" to "نسخة كاملة نسخة احتياطية استرجاع استعادة ZIP باك اب backup تصدير كل الملاحظات دفتر نقل تليفون جديد",
    "نسخة احتياطية" to "نسخة احتياطية تصدير استرجاع ملف ZIP باك اب",
    "تخصيص" to "تخصيص سلوك فقاعة المايك ضغطة مطوّلة دوسة قصيرة شريط أضف لفولدر بعد التسجيل تفريغ تلقائي إظهار فقاعة المايك إشعار الأدوات نسخة احتياطية أسبوعية يوم النسخة الفولدر الافتراضي للتسجيل ترتيب الملاحظات شكل القايمة أسطر نقاط وضع القراءة حجم الخط ارتفاع السطر وضع ليلي فلتر الماسح مظهر الحاسبة نغمة صوت قوة",
    "دليل الاستخدام" to "دليل شرح مساعدة تعليم",
    "تاريخ الملاحظة" to "تاريخ الملاحظة ملاحظة النهاردة يوم جاي إشعار 00:01 شريط قائمة",
    "قائمة أسعار" to "قائمة أسعار أسعار عملة وحدة تصنيف ملاحظة شراء ربح كروت جدول خط ترتيب زيادة خطوة ألوان",
    "جهات اتصال سريعة" to "جهات اتصال جهة اتصال أرقام هاتف تليفون اتصال مكالمة مباشر واتساب whatsapp بلد دول كل الدول الكاميرون مفتاح دولي رمز ويدجت سريع ٤ أرقام رقم تاني مميز مكان الحفظ جوجل حساب نقل مزامنة",
    "أدوات الفقاعة" to "أدوات الفقاعة منيو ترتيب إخفاء إظهار رجع الافتراضي",
    "روابطي ووضع القراءة" to "روابطي روابط حفظ رابط رابط من الحافظة قارئ وضع القراءة قراءة الروابط تظليل ألوان أصفر أخضر أزرق وردي خط القارئ ليلي متصفح فتح باستخدام ويدجت حفظ رابط قارئ الروابط تحديد نسخ الكل ترجم اقرأ بصوت بحث",
    "٥٫٢٦٫٢: القارئ والقراءة بصوت" to "قارئ روابط خلفية ابيض ورقي بيج اصفر دافي اخضر باهت رمادي غامق اسود ليلي مريح للعين قراءة بصوت جملة كاملة تظليل جملة اعدادات مطوية تمرير تلقائي تلقائي للقراءة",
    "٥٫٢٧: الترجمة وقايمة الملاحظة" to "ترجمة ترجم عربي انجليزي PDF ملاحظات قراءة قارئ ML Kit أوفلاين تحميل نموذج لغة اتجاه عكس تلقائي تحديد الضغطة المطولة قايمة ملاحظة مشاركة النص نسخ النص تثبيت الغاء التثبيت حذف أونلاين جوجل ترجمة قارئ الروابط نسخ الكل",
    "٥٫٢٦٫١: المحرر والقراءة" to "محرر تنسيق قايمة أدوات ترتيب أدوات سحب سكرول الكتابة الكامل شريط الحفظ العائم شفاف كلمات حفظ قارئ الروابط تعديل النص ترجمة نسخة شخصية الشرائط طي جلب رفض medium",
    "قارئ PDF" to "قارئ PDF pdf صفحة صفحة-صفحة أفقي عمودي متصل أفقي متصل ملء الشاشة شاشة كاملة تكبير pinch دبل تاب ثيم نهاري ليلي سيبيا سيبا فهرس bookmarks إشارات إشارة مصغرات thumbnails بحث في النص كمّل من حيث وقفت آخر صفحة الشاشة شغالة تمبلت قارئ الكتب ملاءمة العرض ملاءمة الصفحة قص الهوامش هوامش بيضاء تلقائي ملء الشاشة تلقائيًا تلقائي المحتوى يغطي عرض طول الورقة ١٠٠٪ أيقونة ملاحظة طبقة نص",
    "الحسابات" to "الحسابات حساب حسابات مسحوبات المسحوبات سحب أيام عدّاد عدادات عداد إجمالي الشهر شهر ويدجت المحل مصروفات إضافة حساب جديد تعديل مسح تراجع",
    "ملفاتي" to "ملفاتي ملفات الملفات المشتركة ملف احفظ في دفتري واتساب مشاركة بحث فتح قراءة بصوت PDF Word مسح",
    "٥٫٣٢: الجديد" to "٥٫٣٢ جديد الحسابات حساب مسحوبات ملفاتي قصاصة قصاصات ويدجت",
    "٥٫٣٣: الجديد" to "٥٫٣٣ جديد قارئ الروابط وضع القراءة تحديد عربي نسخ الكل ترجم أونلاين جوجل ترجمة اقرأ بصوت بحث المسجل إعدادات المسجل المسجل وقت المكالمات تقليل الضوضاء مكان حفظ التسجيلات الشاشة مضاءة موجة تحديد متعدد فولدر فولدر جديد استيراد تسجيل",
    "٥٫٣٤: الجديد" to "٥٫٣٤ جديد جهات اتصال سريعة ويدجت إضافة جهة اتصال جديدة واتساب سريع حط ويدجت قائمة الجهات اتصال واتساب تعديل حذف حاسبة الملاحظات حاسبة سطور عمليات مجموع ملاحظة لحوم",
    "٥٫٣٥: الجديد" to "٥٫٣٥ جديد تسجيلات مشغل مصغر قفز سرعة فولدر اسم سريع فقاعة شبكة بحث صور قص تدوير اقلام تحديد حاسبة ورقات دمج نتيجة حية PDF انشاء وحفظ مكان الحفظ ويدجت الصلاة جهات اتصال الهاتف",
    "PDF من صور: مكان الحفظ" to "PDF من صور انشاء وحفظ مكان الحفظ مجلد الحفظ Download Daftari",
    "٥٫٣٦: الجديد" to "٥٫٣٦ جديد PDF من صور ويدجت فقاعة جهات الاتصال الهامة جدا الهام جدًا من جهات الهاتف سكتش رسم ورقة مسطرة ماركر هايلايت حاسبة الملاحظات توسعة الآلة الحاسبة خط ملون خط أكبر تسجيل ملاحظة ربط",
    "٥٫٣٧: الجديد" to "٥٫٣٧ جديد قارئ الملاحظة تحديد متواصل مقبضين ترجمة بحث نسخ الكل الآلة الحاسبة حجم الخط كبير أكبر ضخم بدون حد دمج استكمال صيغة سكتش ملء الشاشة تكبير 500 نقطة جهات الاتصال كل الحسابات جوجل الشريحة ٤ أرقام مميز رقم تاني ضغطة مطولة تعديل ضيف رقم ويدجت مكان الحفظ نقل ويدجت الهام جدًا أصغر دمج الورقات اختيار",
    "الآلة الحاسبة: حجم الخط" to "آلة حاسبة خط حجم اكبر اصغر تكبير تصغير شريط نتيجة سطور كتابة عربية حروف نص",
    "٥٫٣٩: الجديد" to "٥٫٣٩ جديد تراجع إعادة سهمين ملاحظة تباعد الأسطر حجم الخط الآلة الحاسبة الكتابة العربية بلا حد خطوط الخلفية مشاركة الصورة الحاسبة",
    "٥٫٣٨: الجديد" to "٥٫٣٨ جديد شاشة الملاحظة محرر نص حقل واحد تحديد حر مقابض ضغط مطول فقاعة عائمة نسخ قص لصق تحديد الكل تنسيق عريض مائل تحته خط لون النص هايلايت تكبير تصغير حجم الخط ورقة مسطرة خلفية الملاحظة وضع القراءة وضع التعديل دوس مرتين Enter Backspace مسافات الفقرات",
    "حجم خط الملاحظة" to "حجم خط الملاحظة صغير متوسط كبير حجم الخط",
    "تباعد الأسطر" to "تباعد الأسطر مسافات الفقرات ضيق عادي واسع",
    "لون خلفية الملاحظة" to "لون خلفية الملاحظة أبيض كريمي أزرق أخضر رمادي خلفية",
    "ورقة مسطرة" to "ورقة مسطرة خطوط مسطرة سطور الملاحظة",
    "محاذاة النص" to "محاذاة النص يمين وسط يسار",
    "٥٫٤٠: الجديد" to "٥٫٤٠ جديد حاسبة لصق عملية سطور جديدة أرقام عربية مظاهر ألوان ذهبي أزرق وردي أخضر رملي مظهر الحاسبة سكتش تكبير تحريك صفحة كاملة ملء الشاشة فقاعة عائمة أدوات الملاحظة تنسيق تحديد الكل تراجع إعادة بحث ترجمة مشاركة فقاعة",
    "٥٫٤٤: الجديد" to "٥٫٤٤ جديد حافظة النصوص كل النصوص تتحفظ آخر نص بس تخزين ملف لكل نص منع المكرر النص ده محفوظ قبل كده نص الحدث إمكانية الوصول المحدد node.text تحديد متعدد نسخ الكل حذف جماعي تثبيت جماعي مشاركة جماعية المختار عدّاد فقاعة حافظة النصوص ٢٠dp أصغر نص الحجم تشخيص الحافظة عدد النصوص المحفوظة",
    "٥٫٤٣: الجديد" to "٥٫٤٣ جديد حافظة النصوص الحفظ الفوري مستمع الحافظة PrimaryClipChangedListener إعادة تشغيل الخدمة أخضر أحمر تشخيص الحافظة نسخ تجريبي آخر ١٠ أحداث فقاعة حافظة النصوص العائمة نصف شفافة فوق التطبيقات الفقاعة العامة طول عرض ٢٦٠ أزرار تتناسب تصغر تدريجيا أدوات أكتر استيعاب",
    "٥٫٤٢: الجديد" to "٥٫٤٢ جديد حافظة النصوص النصوص المنسوخة الترتيب الأحدث فوق الأقدم فوق الضغط المطول ضغطتين إخفاء فقاعة المايك إخفاء الفقاعة كل الأدوات ابحث في الأدوات مسافات ضيقة الحفظ الفوري إمكانية الوصول الخدمة مفعّلة غير مفعّلة إشعار حفظ تراجع",
    "٥٫٤١: الجديد" to "٥٫٤١ جديد حافظة النصوص النصوص المنسوخة الحافظة نسخ نسخ تلقائي النسخ بضغطة عدد السطور المثبتة تثبيت الفقاعة ٥ في الصف توسيع أفقي ويدجت شريط الأدوات الإشعار مشاركة حفظ من الحافظة تراجع بحث حفظ فوري إمكانية الوصول Accessibility إشعار اتسجل",
    "حافظة النصوص" to "حافظة النصوص النصوص المنسوخة الحافظة حفظ تلقائي عند فتح دفتري تجاهل كلمات المرور أكواد التحقق كود تحقق OTP النسخ بضغطة عدد السطور المعروضة سطر نص كامل بحث تثبيت حذف تراجع مشاركة فولدر ملف حفظ تلقائي فوري إمكانية الوصول Accessibility تعليمات التفعيل إشعار اتسجل تشخيص الحافظة نسخ تجريبي إعادة تشغيل الخدمة فقاعة حافظة النصوص العائمة فقاعة عائمة نصف شفافة فوق التطبيقات تحديد متعدد تحديد الكل نسخ الكل حذف جماعي تثبيت جماعي مشاركة جماعية المختار عدّاد منع المكرر النص ده محفوظ قبل كده ٢٠dp",
    "فقاعة أدوات الملاحظة" to "فقاعة عائمة أدوات الملاحظة ملاحظة سحب تحريك أدوات تنسيق",
    "كيبورد دفتري" to "كيبورد لوحة مفاتيح مفاتيح keyboard IME افتراضي مزامنة الحافظة عربي انجليزي فرنسي رموز صوت كتابة بالصوت أوفلاين تحميل موديل حجم صغير متوسط كبير تحديد الكل نسخ لصق مسح الكل حافظة النصوص تفعيل اختيار الكيبورد مايك تشكيل سامسونج تلتين اقتراح الكلمة التالية شريط الاقتراحات اقتراحات تعلم الكلمات n-gram إكمال الكلمة مسح تعلم الاقتراحات ٤ صفوف ذ إيموجي أسهم مؤشر منسوخات تصحيح الإملاء صوت اهتزاز الوضع السابق مسافة تلقائية حرف كبير شكل الكيبورد ثيم الكيبورد كبسول كبسول داكن الكلاسيكي الخانة الوسطى المكتوب كلمة بكلمة فقاعة الحرف فقاعة فوق الزر أصوات الأزرار نقرة حادة طقطقة مفتاح ميكانيكي خفيف خانة المكتوب تكبر وقت الكتابة مسافات أوسع بين الأزرار قايمة البدائل غامقة تبادل المايك والساعة نسخ لصق أيقونات ٣ أرباع",
    "٥٫٤٥: الجديد" to "٥٫٤٥ جديد كيبورد لوحة مفاتيح حافظة النصوص مزامنة صوت موديل عربي أوفلاين اقتراح الكلمة التالية شريط الاقتراحات تعلم",
    "٥٫٤٦: الجديد" to "٥٫٤٦ جديد كيبورد لوحة مفاتيح ٤ صفوف حروف ذ إيموجي أسهم مؤشر منسوخات تصحيح إملاء صوت اهتزاز مسافة الوضع السابق اختيار الكيبورد",
    "٥٫٤٧: الجديد" to "٥٫٤٧ جديد حافظة النصوص صفحة مضغوطة نافذة التعديل أكبر اتجاه النص فقاعة تبديل أشكال الحروف أرقام خلف الصف العلوي الفاصلة زر الإيموجي الكتابة بالصوت إلحاق مسافة المثبتة كيبورد دفتري",
    "٥٫٤٨: الجديد" to "٥٫٤٨ جديد كيبورد دفتري كتابة بالصوت أونلاين جوجل أوفلاين فوسك Vosk موديل كبير صغير موديلات الصوت سلوك زر المسح زر المسح ⌫ مسح كلمة ضغطتين حرف صوت الأزرار نقرة طقطقة فقاعة الحرف أرقام فوق الحرف المسافة سحب تبديل اللغة Caps Lock ⇧ قايمة الأشكال فوق المفتاح دقة",
    "٥٫٥٩: الجديد" to "٥٫٥٩ جديد سطور الكتابة على الصورة مباشرة تتصغّر تترصّ في السطر سطر متدفق من اليمين للشمال التفاف سطر جديد أول سطر من فوق مسافة السطور الكلمة الطويلة تصغير المساحة ٩٢٪ الكتابة بالطول تتلف ٩٠ درجة عمودي سمك رفيع نص السمك وقت الرسم ↶ تراجع يرجّع المؤشر مكان الكلمة الممسوحة تأخير ٠٫٢ ٠٫١ ١٫٥ ثانية سلايدر JPG جودة ٩٠ حفظ خفيف ١٢ ميجا PNG",
    "٥٫٥٨: الجديد" to "٥٫٥٨ جديد TinyASR فوسك Vosk محرك أوفلاين ترقيم حروف كبيرة توقيت كلمات تحويل مباشر ملف صوتي نص ويدجت فقاعة شريط الأدوات سطور شريط الكتابة التثبيت المباشر تأخير ١ ٢ ٣ ٤ ثواني قلم رصاص فرشاة حبر سلايدر زوم سنان الحروف طبيعية تنعيم خفيف",
    "٥٫٥٧: الجديد" to "٥٫٥٧ جديد وصف الصورة فوق صورتها نص عادي يتعدل يظهر ترتيب الأوصاف وصف ٢ بعد صورة ١ تحسين الخط تلقائيًا سنان الحروف السين الشين الصاد فرد تسوية تنعيم خفيف سماكة موحدة أطراف مستدقة",
    "٥٫٥٦: الجديد" to "٥٫٥٦ جديد وصف الصورة فوق صورتها ترتيب الأوصاف رقم الصورة خط فاصل أطراف القلم أقل استدباق مش زي الشعر ضغطة خفيفة نقطة تحسين الخط تلقائيًا تنعيم تسوية سماكة موحدة خطاط وضع تلقائي ملاءمة كاملة محرر الصورة زوم تكبير كتابة باليد في سطور سطور سطر جديد RTL التفاف كلام كتير",
    "٥٫٥٥: الجديد" to "٥٫٥٥ جديد الكتابة على الصورة إضافة صورة أخرى صور متعددة صور كتير وصف الصورة رقم الصورة خط فاصل فاصل وصف فوق الصورة خانة الوصف أكبر وأوضح خط القلم أملس مستدبقة tapered محرر الصورة شيت الصورة تحديد متعدد قايمة الملاحظات ضغطة مطوّلة تحديد الكل تصنيف نسخ النصوص مشاركة النصوص حذف جماعي",
    "٥٫٥٤: الجديد" to "٥٫٥٤ جديد صورة الملاحظة عرض كامل هامش أطول أكبر تعديل الصورة فراغ أسود مساحة الصورة شريط علوي رفيع ٣ أيقونات رجوع تدوير حفظ قص لوحده رسم تحريك زرار واحد السمك وسط الحجم ١٠٠٪ ملاءمة كاملة صورة من برّه التطبيق شريط الإشعارات ويدجت الكاميرا المعرض شيت من تحت أضف لملاحظة موجودة ملاحظة جديدة اسم الملاحظة وصف تعليق للصورة أضف بحث في الملاحظات",
        "٥٫٥٣: الجديد" to "٥٫٥٣ جديد كيبورد خانة الكتابة الوسطى سودا سوداء المكتوب تكبر فوق التلات أزرار لصق الحافظة آخر المنسوخات مايك مايكروفون ساعة تبادل نسخ لصق أيقونة أصغر ثلاثة أرباع مسافات أوسع أزرار أصغر خط الحرف قايمة البدائل رمادي غامق حروف بيضا تظليل واضح تعديل الصورة تدوير دوران اتجاه EXIF حفظ شريط الأدوات زر تدوير واحد رجوع حفظ فوق أدوات الرسم صف واحد حساسية الرسم نقط متقطعة تراجع مسح رجّع الأصل صورة الملاحظة ٣ أرباع ملء الشاشة شاشة كاملة الضغط على الصورة",
"٥٫٥٢: الجديد" to "٥٫٥٢ جديد كيبورد شكل الكيبورد ثيم الكيبورد كبسول كبسول داكن أزرار مدورة حواف دائرية إطار رمادي حروف بيضا شريط الأدوات غامق الكلاسيكي الثيم القديم شريط الاقتراحات الخانة الوسطى المكتوب كلمة بكلمة تأكيد فقاعة الحرف فوق الزر إظهار إخفاء أصوات الأزرار أقوى نقرة حادة طقطقة مفتاح ميكانيكي خفيف عينة الصوت",
    "٥٫٥١: الجديد" to "٥٫٥١ جديد شريط الأدوات الإشعار صفين ١٦ أداة ٨+٨ ٧+٧ ٦+٦ عدد الأزرار في الصف مسبحة حاسبة ماسح تخصيص سكتش رسم ٤ أزرار ورقة قلم سمك لون معاينة الملاحظة مقصوصة حدود الرسم كيبورد علامة استفهام ؟ ? صفحة الرموز Δ § الضغط المطوّل فقاعة الرقم قارئ الروابط جلب صفحات الويب ترميز charset redirect r.jina.ai wayback أذكار بعد الصلاة قل هو الله أحد الفلق الناس ثلاث مرات الفجر المغرب لا إله إلا الله وحده",
    "٥٫٥٠: الجديد" to "٥٫٥٠ جديد انهيار المحرر OffsetMapping تكرار الكتابة بالصوت محرر الملاحظة فتح ملف Word docx وورد عناوين عريض مائل قائمة جدول صفوف صور استيراد ملاحظة جديدة زر المسح ⌫ حرف حرف كلمة كلمة وقت الصوت تلقائي سلوك زر المسح",
    "٥٫٤٩: الجديد" to "٥٫٤٩ جديد كيبورد دفتري قايمة البدائل فوق المفتاح سحب البدائل أرقام الصف العلوي صوت الأزرار تراجع إعادة صوت مايك ↶ ↷ تكبير الكيبورد سحب شريط الأدوات مقبض صفحة الرموز العمليات الحسابية ملاحظات مضغوطة بحث عدسة ترتيب فلترة فئات مجلدات ألوان وسوم السكتش ملء الشاشة ويدجت ٦×٢ اثنا عشر رمز اختصارات الأيقونة البحث الموحد المهام مفكرة اليوم التذكيرات تذكرياتي تذكيري أوفلاين Vosk تصحيح آمن",
    "عن دفتري" to "إصدار نسخة عن معلومات عن"
)

private object SettingsSearch {

    fun norm(s: String): String = s.trim()
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي')
        .replace('ً', ' ').replace('ٌ', ' ').replace('ٍ', ' ')
        .replace('َ', ' ').replace('ُ', ' ').replace('ِ', ' ')
        .replace('ّ', ' ').replace('ْ', ' ')
        .lowercase()

    fun hit(query: String, title: String, keywords: String): Boolean {
        val nq = norm(query)
        if (nq.isBlank()) return true
        val hay = norm(title + " " + keywords)
        return nq.split(" ").filter { it.isNotBlank() }.all { hay.contains(it) }
    }

    fun hitsCard(query: String, title: String): Boolean {
        val kw = settingsKeywords.entries.firstOrNull { title.startsWith(it.key) }?.value ?: ""
        return hit(query, title, kw)
    }
}

@Composable
private fun SettingsCard(title: String, query: String = "", content: @Composable () -> Unit) {
    if (!SettingsSearch.hitsCard(query, title)) return
    Card(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
