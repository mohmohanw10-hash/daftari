package com.daftari.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class ThemeMode { DARK, LIGHT, AUTO }

/** إعدادات التطبيق — محفوظة في SharedPreferences وبتتطبّق فعليًا. */
class Settings(ctx: Context) {

    private val app: Context = ctx.applicationContext
    private val sp = app.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    private fun str(key: String, def: String): String = sp.getString(key, def) ?: def
    private fun bool(key: String, def: Boolean): Boolean = sp.getBoolean(key, def)
    private fun flt(key: String, def: Float): Float = sp.getFloat(key, def)
    private fun integer(key: String, def: Int): Int = sp.getInt(key, def)

    var theme by mutableStateOf(
        runCatching { ThemeMode.valueOf(str("theme", ThemeMode.DARK.name)) }
            .getOrDefault(ThemeMode.DARK)
    )
        private set

    /** ثيم ألوان التطبيق (Themes) — فاضي يعني الأخضر الافتراضي. */
    var themeId by mutableStateOf(str("theme_id", "green"))
        private set

    /** خلفية ورقة المحرر (PageStyles). */
    var pageStyle by mutableStateOf(str("page_style", "plain"))
        private set

    var buttonSound by mutableStateOf(bool("button_sound", true))
        private set

    var vibration by mutableStateOf(bool("vibration", true))
        private set

    /** اهتزاز المنبهات والأذان (منفصل عن اهتزاز الأزرار). */
    var alarmVibration by mutableStateOf(bool("alarm_vibration", true))
        private set

    var editorFontSize by mutableStateOf(flt("editor_font", 18f))
        private set

    var defaultTab by mutableStateOf(str("default_tab", "editor"))
        private set

    var prayerMethod by mutableStateOf(str("prayer_method", "mwl"))
        private set

    var bubble by mutableStateOf(bool("bubble", false))
        private set

    var autosave by mutableStateOf(bool("autosave", true))
        private set

    var wordCount by mutableStateOf(bool("word_count", true))
        private set

    /** اقتراح عنوان من أول سطر في المحرر. */
    var autoTitle by mutableStateOf(bool("auto_title", true))
        private set

    /** إظهار «حوّلها لمهمة» في منيو الملاحظة. */
    var noteTasks by mutableStateOf(bool("note_tasks", true))
        private set

    /** قفل التطبيق كله عند الفتح. */
    var appLock by mutableStateOf(bool("app_lock", false))
        private set

    /** بيرتفع لما ملف الأذان يتغيّر عشان الواجهة تتحدّث. */
    var adhanVersion by mutableStateOf(0)
        private set

    var cityName by mutableStateOf(str("city", "دوالا"))
        private set

    var lat by mutableStateOf(flt("lat", 4.05f))
        private set

    var lng by mutableStateOf(flt("lng", 9.70f))
        private set

    var tzHours by mutableStateOf(flt("tz", 1f))
        private set

    // ------------------------------------------------------------- الصلاة
    /** gps = موقعي الحالي، manual = إحداثيات مكتوبة، city = مدينة من القائمة. */
    var locationSource by mutableStateOf(str("loc_source", "manual"))
        private set

    /** دقايق التنبيه قبل الأذان (٠ = من غيره). */
    var reminderMinutes by mutableStateOf(integer("reminder_minutes", 10))
        private set

    var preAlert by mutableStateOf(bool("pre_alert", true))
        private set

    /** مدة التأجيل بالدقايق من إشعار المنبه. */
    var snoozeMinutes by mutableStateOf(integer("snooze_minutes", 10))
        private set

    /** تجاوز الصامت: بيخلّي الأذان يشتغل على مسار المنبه (مع إرشاد المستخدم). */
    var bypassSilent by mutableStateOf(bool("bypass_silent", false))
        private set

    /** ملف الأذان اللي اختاره المستخدم (مسار جوه التطبيق)، فاضي = الافتراضي. */
    var adhanPath by mutableStateOf(str("adhan_path", ""))
        private set

    var adhanName by mutableStateOf(str("adhan_name", ""))
        private set

    // ------------------------------------------------------- الملاحظات
    /** lines = أسطر بكروت فيها معاينة، dots = نقاط مضغوطة. */
    var noteListMode by mutableStateOf(str("note_list_mode", "lines"))
        private set

    var noteSort by mutableStateOf(str("note_sort", "newest"))
        private set

    var recSort by mutableStateOf(str("rec_sort", "newest"))
        private set

    /** مدة الاحتفاظ بالمحذوف في السلة بالايام (٠ = للأبد لحد ما المستخدم يفضّيها). */
    var trashDays by mutableStateOf(integer("trash_days", 30))
        private set

    // --------------------------------------------------------- الفقاعة
    var bubbleSize by mutableStateOf(integer("bubble_size", 32))
        private set

    /** شفافية الفقاعة بالنسبة المئوية. */
    var bubbleAlpha by mutableStateOf(integer("bubble_alpha", 68))
        private set

    /** تخفيت الفقاعة أكتر وهي مش مستخدمة. */
    var bubbleFade by mutableStateOf(bool("bubble_fade", true))
        private set

    /** 5.29: الفقاعة دايمة — ترجع لوحدها بعد الريستارت والتحديث ومن غير ما تفتح الإعدادات. */
    var bubbleAlive by mutableStateOf(bool("bubble_alive", true))
        private set

    /** 5.29: الفقاعة تظهر لما تلمس شريط الأدوات (الإشعار). */
    var bubbleOnStrip by mutableStateOf(bool("bubble_on_strip", true))
        private set

    /** 5.29: الفقاعة تظهر أول ما تفتح التطبيق. */
    var bubbleOnAppOpen by mutableStateOf(bool("bubble_on_app_open", true))
        private set

    /** مكان الفقاعة الداخلية ككسر من عرض/طول الشاشة (0..1). */
    var bubbleSpotX by mutableStateOf(flt("bubble_spot_x", 0.08f))
        private set

    var bubbleSpotY by mutableStateOf(flt("bubble_spot_y", 0.88f))
        private set

    // ---------------------------------------------- ٥٫١٧: التخصيص
    /** إظهار فقاعة المايك العائمة. */
    var micBubble by mutableStateOf(bool("mic_bubble", true))
        private set

    /** short_record = الدوسة القصيرة تسجّل، long_record = الضغطة المطوّلة تسجّل. */
    var micPressMode by mutableStateOf(str("mic_press_mode", "short_record"))
        private set

    /** الفولدر الافتراضي للتسجيل (فاضي = بدون فولدر). */
    var recFolderDefault by mutableStateOf(str("rec_folder_default", ""))
        private set

    /** شريط «أضف لفولدر» بعد ما التسجيل يخلص. */
    var recChip by mutableStateOf(bool("rec_chip", true))
        private set

    /** تفريغ التسجيل لنص تلقائي بعد ما يخلص (لو الموديل نزل). */
    var autoTranscribe by mutableStateOf(bool("auto_transcribe", false))
        private set

    var readerFont by mutableStateOf(flt("reader_font", 20f))
        private set

    var readerLine by mutableStateOf(flt("reader_line", 1.9f))
        private set

    var readerNight by mutableStateOf(str("reader_bg", "white") == "dark")
        private set

    var scanFilterDefault by mutableStateOf(integer("scan_filter", 0))
        private set

    /** يوم النسخة الأسبوعية: ٠ الأحد .. ٦ السبت. */
    var weeklyBackupDay by mutableStateOf(integer("weekly_backup_day", 1))
        private set

    /** ٥٫١٨: إشعار تاريخ الملاحظات عند بداية اليوم. */
    var noteDateNotify by mutableStateOf(bool("note_date_notify", true))
        private set

    /** ٥٫١٨: شريط «النهاردة» جوه التطبيق. */
    var noteDateBanner by mutableStateOf(bool("note_date_banner", true))
        private set

    /** ٥٫٢١: شريحة «ذكّرني؟» اللي بتفهم التاريخ والوقت من نص الملاحظة. */
    var smartReminder by mutableStateOf(bool("smart_reminder", true))
        private set

    /** ٥٫٢٢: ملخص تلقائي للملاحظات الطويلة والتفريغات. */
    var autoSummary by mutableStateOf(bool("auto_summary", true))
        private set

    /** ٥٫٢٢: فتح التطبيق على لوحة اليوم. */
    var openOnToday by mutableStateOf(bool("open_on_today", false))
        private set

    /** ٥٫٢٢: «حاجات قديمة» — عدد الأيام اللي بعدها الحاجة تبقى قديمة. */
    var oldDays by mutableStateOf(integer("old_days", 90))
        private set

    /** ٥٫٢٢: مدة «احتفظ» الافتراضية بالشهور. */
    var oldKeepMonths by mutableStateOf(integer("old_keep_months", 3))
        private set

    /** ٥٫٢٢: تنبيه فتح حاجات قديمة — off / month / 3months. */
    var oldReminderPeriod by mutableStateOf(str("old_reminder_period", "off"))
        private set

    /** ٥٫٢٣: قراءة الصور تلقائيًا (OCR) أول ما الصورة تتضاف لملاحظة — افتراضيًا مقفول. */
    var autoOcr by mutableStateOf(bool("auto_ocr", false))
        private set

    /** ٥٫٢٣: لغة قراءة الصور: both = عربي + إنجليزي / ara / eng. */
    var ocrLang by mutableStateOf(str("ocr_lang", "both"))
        private set

    /** ٥٫٢٣: دقة قراءة الصور: fast = عادي / best = أعلى دقة (tessdata_best). */
    var ocrQuality by mutableStateOf(str("ocr_quality", "best"))
        private set

    /** ٥٫٢٣: اقتراحات ذكية للفولدر والوسم بعد الحفظ — شريط اختياري بضغطة، مش وقت التسجيل/الملاحظة السريعة. */
    var smartSuggest by mutableStateOf(bool("smart_suggest", true))
        private set

    /** ٥٫٢٣: مراجعة النص بعد التفريغ (تعديل النص وحفظه). */
    var transcribeReview by mutableStateOf(bool("transcribe_review", true))
        private set

    /** ٥٫٥٤: بعد التصوير من برّه التطبيق (شريط الإشعارات/الويدجت) يظهر شيت يختار منه الملاحظة والوصف — افتراضيًا مفعّل. */
    var photoAskPlace by mutableStateOf(bool("photo_ask_place", true))
        private set

    /** ٥٫٥٥: وصف الصورة فوق صورته برقمها (١، ٢، ٣…) وخط فاصل بين الصور — افتراضيًا مفعّل. */
    var photoNumbering by mutableStateOf(bool("photo_numbering", true))
        private set

    /** ٥٫٥٦: تحسين خط القلم تلقائيًا (تنعيم + تسوية الخطوط القريبة من الاستقامة + سماكة منتظمة) — افتراضيًا مفعّل. */
    var photoInkBeautify by mutableStateOf(bool("photo_ink_beautify", true))
        private set

    /** ٥٫٥٦: وضع تلقائي في محرر الصورة — الصورة كلها ظاهرة (ملاءمة كاملة) من غير تكبير زيادة — افتراضيًا مفعّل. */
    var photoAutoFit by mutableStateOf(bool("photo_auto_fit", true))
        private set

    /** ٥٫٥٨: محرك التفريغ الأوفلاين — tinyasr (الجديد) أو vosk (القديم، لسه موجود). */
    var offlineEngine by mutableStateOf(str("offline_engine", "tinyasr"))
        private set

    /** ٥٫٥٨: طريقة «سطور» في محرر الصورة — (٥٫٥٩ وحّد الوضع: الكتابة مباشرة على الصورة زي المعاينة). */
    var photoLineMode by mutableStateOf(str("photo_line_mode", "direct"))
        private set

    /** ٥٫٥٩: تأخير تثبيت الكتابة في «سطور» بالثواني (٠٫٢–٤٫٠ بخطوة ٠٫١، افتراضي ١٫٥) — مخزّن بعشرات الثواني. */
    var photoLineDelay by mutableStateOf(run {
        val stored = sp.getInt("photo_line_delay_t", -1)
        when {
            stored >= 0 -> stored.coerceIn(2, 40) / 10f
            sp.contains("photo_line_delay") -> {
                // ترحيل من إعداد ٥٫٥٨ القديم (ثواني صحيحة ١–٤)
                val tenths = sp.getInt("photo_line_delay", 2).coerceIn(1, 4) * 10
                sp.edit().putInt("photo_line_delay_t", tenths).apply()
                tenths / 10f
            }
            else -> 15 / 10f
        }
    })
        private set

    /** ٥٫٥٩: فتح محرر الصورة على وضع «سطور» افتراضيًا (زي المعاينة المعتمدة) — افتراضيًا مفعّل. */
    var photoLinesDefault by mutableStateOf(bool("photo_lines_default", true))
        private set

    /** ٥٫٥٨: شكل القلم في محرر الصورة — pen (حبر) / pencil (رصاص) / brush (فرشاة). */
    var photoPenStyle by mutableStateOf(str("photo_pen_style", "pen"))
        private set

    /** ٥٫٢٣: توقيت الجمل في التفريغ (كل سطر يدوس يشتغل من وقته). */
    var transcriptTimings by mutableStateOf(bool("transcript_timings", true))
        private set

    /** ٥٫٢٤: المسبحة — بعد اكتمال الذكر، الضغطة الجاية على الدايرة تنقل للذكر اللي بعده. */
    var autoAdvanceTasbih by mutableStateOf(bool("auto_advance_tasbih", true))
        private set

    /** ٥٫٢٤: الملفات الصوتية المستوردة — تتفّرغ تلقائيًا في الخلفية لو الموديل نازل. */
    var autoTranscribeAudio by mutableStateOf(bool("auto_transcribe_audio", false))
        private set

    /** ٥٫٢٥: سكرول يتبع مكان الكتابة في المحرر وكل خانة كتابة (افتراضيًا مفتوح). */
    var followTyping by mutableStateOf(bool("follow_typing", true))
        private set

    /** ٥٫٢٦: «روابطي» — شريط «تحفظ الرابط ده؟» من الحافظة، وحجم خط القارئ، والوضع الليلي، وفتح الروابط في القارئ. */
    var linkSuggest by mutableStateOf(bool("link_suggest", true))
        private set

    var linkFont by mutableStateOf(flt("link_font", 20f))
        private set

    /** ٥٫٣٧: مكان حفظ جهات الاتصال السريعة: phone أو google:<email>. */
    var qcSaveTarget by mutableStateOf(
        run { val v = sp.getString("qc_save_target", "phone"); if (v.isNullOrBlank()) "phone" else v }
    )
        private set

    var linkDark by mutableStateOf(bool("link_dark", false))
        private set

    /** 5.26.2: خلفية وضع القراءة المريحة للعين: white / paper / yellow / green / darkgray / black. */
    var linkReaderTheme by mutableStateOf(
        run {
            val saved = sp.getString("link_reader_theme", null)
            if (saved != null) saved else if (bool("link_dark", false)) "darkgray" else "paper"
        }
    )
        private set

    var linkOpenInReader by mutableStateOf(bool("link_open_reader", true))
        private set

    /** 5.26.1: وضع الكتابة الكامل — يبدأ أي ملاحظة بشاشة كتابة بدون شرائط (النص + الكيبورد + زر خروج صغير). */
    var writeFullDefault by mutableStateOf(bool("write_full_default", false))
        private set

    /** 5.26.1: شريط «حفظ/كلمات» عائم شفاف فوق الكتابة بدل شريط واخد مساحة (افتراضيًا مفتوح). */
    var saveBarFloat by mutableStateOf(bool("save_bar_float", true))
        private set

    /** 5.26.1: قارئ الروابط يبدأ بالأدوات مطوية وتظهر بضغطة (افتراضيًا مقفول). */
    var linkReaderSlim by mutableStateOf(bool("link_reader_slim", false))
        private set

    /** 5.26.1: زر «تعديل النص» في قارئ الروابط — تعديلك يتحفظ كنسخة شخصية للرابط (افتراضيًا مفتوح). */
    var linkEditText by mutableStateOf(bool("link_edit_text", true))
        private set

    /** 5.26.2: إعدادات القراءة بصوت تبدأ مطوية ورا زر «⚙ الإعدادات ▾» (افتراضيًا مفتوح). */
    var ttsSettingsCollapsed by mutableStateOf(bool("tts_settings_collapsed", true))
        private set

    /** 5.26.2: تمرير تلقائي للقراءة — النص ينزل لوحده لما يقرب من آخر الشاشة بسطر والجملة الجاية تبقى جاهزة (افتراضيًا مفتوح). */
    var readerAutoScroll by mutableStateOf(bool("reader_auto_scroll", true))
        private set

    /** 5.27: ترجمة النصوص داخل التطبيق (ML Kit على الجهاز) — مفتاح التشغيل. */
    var translateEnabled by mutableStateOf(bool("translate_enabled", true))
        private set

    /** 5.27: تحديد لغة النص تلقائيًا (عربي ↔ إنجليزي). */
    var translateAutoDetect by mutableStateOf(bool("translate_auto_detect", true))
        private set

    /** 5.27: اتجاه الترجمة اليدوي لما التحديد التلقائي مقفول (ar أو en). */
    var translateFrom by mutableStateOf(str("translate_from", "ar"))
        private set

    /** 5.28: قارئ PDF — وضع العرض الافتراضي: single / hpage / vcont / hcont. */
    var pdfViewMode by mutableStateOf(str("pdf_view_mode", "single"))
        private set

    /**
     * 5.30: قارئ PDF — الملاءمة الافتراضية: crop (ملء الشاشة تلقائيًا — قص الهوامش) /
     * page (ملاءمة الصفحة) / width (ملاءمة العرض). المنطق: قص الهوامش بقى الافتراضي،
     * وأي حد كان على «ملاءمة العرض» الافتراضية القديمة بيتحوّل تلقائيًا مرة واحدة.
     */
    var pdfFit by mutableStateOf(
        run {
            val migrated = sp.getBoolean("pdf_auto_crop_530", false)
            if (!migrated) {
                val prev = sp.getString("pdf_fit", null)
                val next = if (prev == null || prev == "width" || prev == "crop") "crop" else prev
                sp.edit().putBoolean("pdf_auto_crop_530", true).putString("pdf_fit", next).apply()
                next
            } else {
                str("pdf_fit", "crop")
            }
        }
    )
        private set

    /** 5.28: قارئ PDF — ثيم القراءة: day / night / sepia. */
    var pdfTheme by mutableStateOf(str("pdf_theme", "day"))
        private set

    /** 5.28: قارئ PDF — يبدأ بملء الشاشة. */
    var pdfFullDefault by mutableStateOf(bool("pdf_full_default", false))
        private set

    /** 5.28: قارئ PDF — يكمل من آخر صفحة وقفت عندها لكل ملف (افتراضيًا مفتوح). */
    var pdfResume by mutableStateOf(bool("pdf_resume", true))
        private set

    /** 5.28: قارئ PDF — الشاشة تفضل شغالة وقت القراءة (افتراضيًا مفتوح). */
    var pdfKeepOn by mutableStateOf(bool("pdf_keep_on", true))
        private set

    /** 5.30: ماسح المستندات — القص والتحسين التلقائي (افتراضيًا مفتوح). */
    var scanAuto by mutableStateOf(bool("scan_auto", true))
        private set

    /** 5.30: ماسح المستندات — مقاس صفحة الـPDF: image (على قد الصورة) / a4. */
    var scanPdfSize by mutableStateOf(str("scan_pdf_size", "image"))
        private set

    /** 5.31: أذكار بعد الصلاة — كروت بعدّاد والانتقال تلقائيًا للذكر اللي بعده لما يخلص. */
    var adhkarAutoNext by mutableStateOf(bool("adhkar_auto_next", true))
        private set

    /** 5.31: قايمة أدوات التسجيل العمودية تفتح ناحية اليمين (قريبة من الإبهام اليمين). */
    var recMenuRight by mutableStateOf(bool("rec_menu_right", true))
        private set

    /** 5.31: قوة تقليم الصمت: light / mid / strong. */
    var recSilenceLevel by mutableStateOf(str("rec_silence_level", "mid"))
        private set

    /** 5.31: زر «استرجاع» بعد الاقتطاع/تقليم الصمت. */
    var recCutUndo by mutableStateOf(bool("rec_cut_undo", true))
        private set

    /** 5.31: إرفاق نص التفريغ مع الملف الصوتي عند المشاركة. */
    var recShareText by mutableStateOf(bool("rec_share_text", false))
        private set

    /** 5.31: أسماء الإشارات على التسجيل تتكتب تلقائيًا بوقتها. */
    var recMarkAutoLabel by mutableStateOf(bool("rec_mark_auto_label", true))
        private set

    /** 5.32: الحسابات — إظهار «إجمالي الشهر» تحت عدّادات المبالغ (افتراضيًا مقفول). */
    var accountsShowMonth by mutableStateOf(bool("accounts_show_month", false))
        private set

    /** 5.33: إبقاء الشاشة مضاءة أثناء التسجيل. */
    var recKeepScreen by mutableStateOf(bool("rec_keep_screen", false))
        private set

    /** 5.33: إيقاف التسجيل مؤقتًا أثناء المكالمات والاستكمال بعدها. */
    var recPauseCall by mutableStateOf(bool("rec_pause_call", true))
        private set

    /** 5.33: تقليل الضوضاء (معالجة الصوت من النظام). */
    var recNoise by mutableStateOf(bool("rec_noise_suppress", false))
        private set

    /** 5.33: مجلد حفظ/تصدير التسجيلات (SAF) — فاضي = مجلد التطبيق. */
    var recTreeUri by mutableStateOf(str("rec_tree_uri", ""))
        private set

    /** 5.33: اسم مجلد الحفظ اللي بيظهر للمستخدم. */
    var recTreeName by mutableStateOf(str("rec_tree_name", ""))
        private set

    /** 5.33: مراجعة التسجيل بالموجة بعد ما يخلص (Replace/Pause/Save/Discard). */
    var recWave by mutableStateOf(bool("rec_wave_review", true))
        private set

    /** 5.33: الترجمة — أوفلاين بس أو أوفلاين + جوجل أونلاين لما النت موجود. */
    var translateOnline by mutableStateOf(bool("translate_online", true))
        private set

    /** ٥٫٣٥: خطوة القفز في مشغّل التسجيلات (ثواني). */
    var recSkipSec by mutableStateOf(integer("rec_skip_sec", 5))
        private set

    /** ٥٫٣٥: إظهار نص التفريغ في قايمة التسجيلات. */
    var recShowTranscript by mutableStateOf(bool("rec_show_transcript", true))
        private set

    /** ٥٫٣٥: إظهار سطر تفاصيل التسجيل (المدة/الحجم/التاريخ). */
    var recShowMeta by mutableStateOf(bool("rec_show_meta", true))
        private set

    /** ٥٫٣٥: مجلد حفظ الـPDF الافتراضي. */
    var pdfSaveFolder by mutableStateOf(str("pdf_save_folder", "Download/Daftari"))
        private set

    @JvmName("updateRecSkipSec")
    fun setRecSkipSec(v: Int) {
        recSkipSec = v.coerceIn(1, 60)
        sp.edit().putInt("rec_skip_sec", recSkipSec).apply()
    }

    @JvmName("updateRecShowTranscript")
    fun setRecShowTranscript(v: Boolean) {
        recShowTranscript = v
        sp.edit().putBoolean("rec_show_transcript", v).apply()
    }

    @JvmName("updateRecShowMeta")
    fun setRecShowMeta(v: Boolean) {
        recShowMeta = v
        sp.edit().putBoolean("rec_show_meta", v).apply()
    }

    @JvmName("updatePdfSaveFolder")
    fun setPdfSaveFolder(v: String) {
        val f = V535.normalizeFolder(v)
        pdfSaveFolder = f
        sp.edit().putString("pdf_save_folder", f).apply()
    }

    init {
        V525Scroll.follow = followTyping
    }

    @JvmName("updateTheme")
    fun setTheme(v: ThemeMode) {
        theme = v
        sp.edit().putString("theme", v.name).apply()
    }

    @JvmName("updateThemeId")
    fun setThemeId(v: String) {
        themeId = v
        sp.edit().putString("theme_id", v).apply()
    }

    @JvmName("updatePageStyle")
    fun setPageStyle(v: String) {
        pageStyle = v
        sp.edit().putString("page_style", v).apply()
    }

    @JvmName("updateButtonSound")
    fun setButtonSound(v: Boolean) {
        buttonSound = v
        sp.edit().putBoolean("button_sound", v).apply()
    }

    @JvmName("updateVibration")
    fun setVibration(v: Boolean) {
        vibration = v
        sp.edit().putBoolean("vibration", v).apply()
    }

    @JvmName("updateAlarmVibration")
    fun setAlarmVibration(v: Boolean) {
        alarmVibration = v
        sp.edit().putBoolean("alarm_vibration", v).apply()
    }

    @JvmName("updateEditorFontSize")
    fun setEditorFontSize(v: Float) {
        editorFontSize = v.coerceIn(12f, 30f)
        sp.edit().putFloat("editor_font", editorFontSize).apply()
    }

    @JvmName("updateDefaultTab")
    fun setDefaultTab(v: String) {
        defaultTab = v
        sp.edit().putString("default_tab", v).apply()
    }

    @JvmName("updatePrayerMethod")
    fun setPrayerMethod(v: String) {
        prayerMethod = v
        sp.edit().putString("prayer_method", v).apply()
    }

    @JvmName("updateBubble")
    fun setBubble(v: Boolean) {
        bubble = v
        sp.edit().putBoolean("bubble", v).apply()
    }

    @JvmName("updateAutosave")
    fun setAutosave(v: Boolean) {
        autosave = v
        sp.edit().putBoolean("autosave", v).apply()
    }

    @JvmName("updateWordCount")
    fun setWordCount(v: Boolean) {
        wordCount = v
        sp.edit().putBoolean("word_count", v).apply()
    }

    @JvmName("updateAutoTitle")
    fun setAutoTitle(v: Boolean) {
        autoTitle = v
        sp.edit().putBoolean("auto_title", v).apply()
    }

    @JvmName("updateNoteTasks")
    fun setNoteTasks(v: Boolean) {
        noteTasks = v
        sp.edit().putBoolean("note_tasks", v).apply()
    }

    @JvmName("updateAppLock")
    fun setAppLock(v: Boolean) {
        appLock = v
        sp.edit().putBoolean("app_lock", v).apply()
    }

    /** ملف أذان خاص لكل صلاة (فاضي = يرجع للأذان العام). */
    fun adhanPathFor(key: String): String = str("adhan_path_$key", "")

    fun adhanNameFor(key: String): String = str("adhan_name_$key", "")

    fun setAdhanFor(key: String, path: String, name: String) {
        sp.edit().putString("adhan_path_$key", path).putString("adhan_name_$key", name).apply()
        adhanVersion++
    }

    fun clearAdhanFor(key: String) {
        sp.edit().remove("adhan_path_$key").remove("adhan_name_$key").apply()
        adhanVersion++
    }

    @JvmName("updateLocationSource")
    fun setLocationSource(v: String) {
        locationSource = v
        sp.edit().putString("loc_source", v).apply()
    }

    @JvmName("updateReminderMinutes")
    fun setReminderMinutes(v: Int) {
        reminderMinutes = v.coerceIn(0, 120)
        sp.edit().putInt("reminder_minutes", reminderMinutes).apply()
    }

    @JvmName("updatePreAlert")
    fun setPreAlert(v: Boolean) {
        preAlert = v
        sp.edit().putBoolean("pre_alert", v).apply()
    }

    @JvmName("updateSnoozeMinutes")
    fun setSnoozeMinutes(v: Int) {
        snoozeMinutes = v.coerceIn(1, 60)
        sp.edit().putInt("snooze_minutes", snoozeMinutes).apply()
    }

    @JvmName("updateBypassSilent")
    fun setBypassSilent(v: Boolean) {
        bypassSilent = v
        sp.edit().putBoolean("bypass_silent", v).apply()
    }

    fun setAdhan(path: String, name: String) {
        adhanPath = path
        adhanName = name
        sp.edit().putString("adhan_path", path).putString("adhan_name", name).apply()
        adhanVersion++
    }

    @JvmName("updateNoteListMode")
    fun setNoteListMode(v: String) {
        noteListMode = v
        sp.edit().putString("note_list_mode", v).apply()
    }

    @JvmName("updateNoteSort")
    fun setNoteSort(v: String) {
        noteSort = v
        sp.edit().putString("note_sort", v).apply()
    }

    @JvmName("updateRecSort")
    fun setRecSort(v: String) {
        recSort = v
        sp.edit().putString("rec_sort", v).apply()
    }

    @JvmName("updateTrashDays")
    fun setTrashDays(v: Int) {
        trashDays = v
        sp.edit().putInt("trash_days", v).apply()
    }

    @JvmName("updateBubbleSize")
    fun setBubbleSize(v: Int) {
        bubbleSize = v.coerceIn(24, 64)
        sp.edit().putInt("bubble_size", bubbleSize).apply()
    }

    @JvmName("updateBubbleAlpha")
    fun setBubbleAlpha(v: Int) {
        bubbleAlpha = v.coerceIn(20, 100)
        sp.edit().putInt("bubble_alpha", bubbleAlpha).apply()
    }

    @JvmName("updateBubbleFade")
    fun setBubbleFade(v: Boolean) {
        bubbleFade = v
        sp.edit().putBoolean("bubble_fade", v).apply()
    }

    @JvmName("updateBubbleAlive")
    fun setBubbleAlive(v: Boolean) {
        bubbleAlive = v
        sp.edit().putBoolean("bubble_alive", v).apply()
    }

    @JvmName("updateBubbleOnStrip")
    fun setBubbleOnStrip(v: Boolean) {
        bubbleOnStrip = v
        sp.edit().putBoolean("bubble_on_strip", v).apply()
    }

    @JvmName("updateBubbleOnAppOpen")
    fun setBubbleOnAppOpen(v: Boolean) {
        bubbleOnAppOpen = v
        sp.edit().putBoolean("bubble_on_app_open", v).apply()
    }

    /** حفظ مكان الفقاعة الداخلية (كسر من مساحة الشاشة). */
    fun setBubbleSpot(x: Float, y: Float) {
        bubbleSpotX = x.coerceIn(0f, 1f)
        bubbleSpotY = y.coerceIn(0f, 1f)
        sp.edit().putFloat("bubble_spot_x", bubbleSpotX).putFloat("bubble_spot_y", bubbleSpotY).apply()
    }

    @JvmName("updateMicBubble")
    fun setMicBubble(v: Boolean) {
        micBubble = v
        sp.edit().putBoolean("mic_bubble", v).apply()
    }

    @JvmName("updateMicPressMode")
    fun setMicPressMode(v: String) {
        micPressMode = if (v == "long_record") "long_record" else "short_record"
        sp.edit().putString("mic_press_mode", micPressMode).apply()
    }

    @JvmName("updateRecFolderDefault")
    fun setRecFolderDefault(v: String) {
        recFolderDefault = v.trim()
        sp.edit().putString("rec_folder_default", recFolderDefault).apply()
    }

    @JvmName("updateRecChip")
    fun setRecChip(v: Boolean) {
        recChip = v
        sp.edit().putBoolean("rec_chip", v).apply()
    }

    @JvmName("updateAutoTranscribe")
    fun setAutoTranscribe(v: Boolean) {
        autoTranscribe = v
        sp.edit().putBoolean("auto_transcribe", v).apply()
    }

    @JvmName("updateReaderFont")
    fun setReaderFont(v: Float) {
        readerFont = v.coerceIn(14f, 46f)
        sp.edit().putFloat("reader_font", readerFont).apply()
    }

    @JvmName("updateReaderLine")
    fun setReaderLine(v: Float) {
        readerLine = v.coerceIn(1.3f, 2.6f)
        sp.edit().putFloat("reader_line", readerLine).apply()
    }

    @JvmName("updateReaderNight")
    fun setReaderNight(v: Boolean) {
        readerNight = v
        sp.edit().putString("reader_bg", if (v) "dark" else "white").apply()
    }

    @JvmName("updateScanFilterDefault")
    fun setScanFilterDefault(v: Int) {
        scanFilterDefault = v.coerceIn(0, 4)
        sp.edit().putInt("scan_filter", scanFilterDefault).apply()
    }

    @JvmName("updateWeeklyBackupDay")
    fun setWeeklyBackupDay(v: Int) {
        weeklyBackupDay = v.coerceIn(0, 6)
        sp.edit().putInt("weekly_backup_day", weeklyBackupDay).apply()
    }


    @JvmName("updateNoteDateNotify")
    fun setNoteDateNotify(v: Boolean) {
        noteDateNotify = v
        sp.edit().putBoolean("note_date_notify", v).apply()
        if (v) NoteDateAlarms.schedule(app) else NoteDateAlarms.cancel(app)
    }

    @JvmName("updateNoteDateBanner")
    fun setNoteDateBanner(v: Boolean) {
        noteDateBanner = v
        sp.edit().putBoolean("note_date_banner", v).apply()
    }

    @JvmName("updateSmartReminder")
    fun setSmartReminder(v: Boolean) {
        smartReminder = v
        sp.edit().putBoolean("smart_reminder", v).apply()
    }

    @JvmName("updateAutoSummary")
    fun setAutoSummary(v: Boolean) {
        autoSummary = v
        sp.edit().putBoolean("auto_summary", v).apply()
    }

    @JvmName("updateOpenOnToday")
    fun setOpenOnToday(v: Boolean) {
        openOnToday = v
        sp.edit().putBoolean("open_on_today", v).apply()
    }

    @JvmName("updateOldDays")
    fun setOldDays(v: Int) {
        oldDays = v.coerceIn(7, 730)
        sp.edit().putInt("old_days", oldDays).apply()
    }

    @JvmName("updateOldKeepMonths")
    fun setOldKeepMonths(v: Int) {
        oldKeepMonths = v.coerceIn(1, 24)
        sp.edit().putInt("old_keep_months", oldKeepMonths).apply()
    }

    @JvmName("updateOldReminderPeriod")
    fun setOldReminderPeriod(v: String) {
        oldReminderPeriod = if (v == "month" || v == "3months") v else "off"
        sp.edit().putString("old_reminder_period", oldReminderPeriod).apply()
    }

    @JvmName("updateAutoOcr")
    fun setAutoOcr(v: Boolean) {
        autoOcr = v
        sp.edit().putBoolean("auto_ocr", v).apply()
    }

    @JvmName("updateOcrLang")
    fun setOcrLang(v: String) {
        ocrLang = if (v == "ara" || v == "eng") v else "both"
        sp.edit().putString("ocr_lang", ocrLang).apply()
    }

    @JvmName("updateOcrQuality")
    fun setOcrQuality(v: String) {
        ocrQuality = if (v == "fast") "fast" else "best"
        sp.edit().putString("ocr_quality", ocrQuality).apply()
    }

    @JvmName("updateSmartSuggest")
    fun setSmartSuggest(v: Boolean) {
        smartSuggest = v
        sp.edit().putBoolean("smart_suggest", v).apply()
    }

    @JvmName("updateTranscribeReview")
    fun setTranscribeReview(v: Boolean) {
        transcribeReview = v
        sp.edit().putBoolean("transcribe_review", v).apply()
    }

    @JvmName("updatePhotoAskPlace")
    fun setPhotoAskPlace(v: Boolean) {
        photoAskPlace = v
        sp.edit().putBoolean("photo_ask_place", v).apply()
    }

    @JvmName("updatePhotoNumbering")
    fun setPhotoNumbering(v: Boolean) {
        photoNumbering = v
        sp.edit().putBoolean("photo_numbering", v).apply()
    }

    @JvmName("updatePhotoInkBeautify")
    fun setPhotoInkBeautify(v: Boolean) {
        photoInkBeautify = v
        sp.edit().putBoolean("photo_ink_beautify", v).apply()
    }

    @JvmName("updatePhotoAutoFit")
    fun setPhotoAutoFit(v: Boolean) {
        photoAutoFit = v
        sp.edit().putBoolean("photo_auto_fit", v).apply()
    }

    @JvmName("updateOfflineEngine")
    fun setOfflineEngine(v: String) {
        val m = if (v == "vosk") "vosk" else "tinyasr"
        offlineEngine = m
        sp.edit().putString("offline_engine", m).apply()
    }

    @JvmName("updatePhotoLineMode")
    fun setPhotoLineMode(v: String) {
        val m = if (v == "direct") "direct" else "strip"
        photoLineMode = m
        sp.edit().putString("photo_line_mode", m).apply()
    }

    @JvmName("updatePhotoLineDelay")
    fun setPhotoLineDelay(v: Float) {
        val t = (v * 10f).roundToInt().coerceIn(2, 40)
        photoLineDelay = t / 10f
        sp.edit().putInt("photo_line_delay_t", t).apply()
    }

    @JvmName("updatePhotoLinesDefault")
    fun setPhotoLinesDefault(v: Boolean) {
        photoLinesDefault = v
        sp.edit().putBoolean("photo_lines_default", v).apply()
    }

    @JvmName("updatePhotoPenStyle")
    fun setPhotoPenStyle(v: String) {
        val m = if (v == "pencil" || v == "brush") v else "pen"
        photoPenStyle = m
        sp.edit().putString("photo_pen_style", m).apply()
    }

    @JvmName("updateTranscriptTimings")
    fun setTranscriptTimings(v: Boolean) {
        transcriptTimings = v
        sp.edit().putBoolean("transcript_timings", v).apply()
    }

    @JvmName("updateAutoAdvanceTasbih")
    fun setAutoAdvanceTasbih(v: Boolean) {
        autoAdvanceTasbih = v
        sp.edit().putBoolean("auto_advance_tasbih", v).apply()
    }

    @JvmName("updateAutoTranscribeAudio")
    fun setAutoTranscribeAudio(v: Boolean) {
        autoTranscribeAudio = v
        sp.edit().putBoolean("auto_transcribe_audio", v).apply()
    }

    @JvmName("updateFollowTyping")
    fun setFollowTyping(v: Boolean) {
        followTyping = v
        V525Scroll.follow = v
        sp.edit().putBoolean("follow_typing", v).apply()
    }

    @JvmName("updateLinkSuggest")
    fun setLinkSuggest(v: Boolean) {
        linkSuggest = v
        sp.edit().putBoolean("link_suggest", v).apply()
    }

    @JvmName("updateLinkFont")
    fun setLinkFont(v: Float) {
        linkFont = v.coerceIn(14f, 34f)
        sp.edit().putFloat("link_font", linkFont).apply()
    }

    @JvmName("updateQcSaveTarget")
    fun setQcSaveTarget(v: String) {
        qcSaveTarget = v.ifBlank { "phone" }
        sp.edit().putString("qc_save_target", qcSaveTarget).apply()
    }

    @JvmName("updateLinkDark")
    fun setLinkDark(v: Boolean) {
        linkDark = v
        sp.edit().putBoolean("link_dark", v).apply()
        setLinkReaderTheme(if (v) "darkgray" else "paper")
    }

    @JvmName("updateLinkReaderTheme")
    fun setLinkReaderTheme(id: String) {
        val ok = id == "white" || id == "paper" || id == "yellow" || id == "green" || id == "darkgray" || id == "black"
        val use = if (ok) id else "paper"
        linkReaderTheme = use
        linkDark = use == "darkgray" || use == "black"
        sp.edit().putString("link_reader_theme", use).putBoolean("link_dark", linkDark).apply()
    }

    @JvmName("updateLinkOpenInReader")
    fun setLinkOpenInReader(v: Boolean) {
        linkOpenInReader = v
        sp.edit().putBoolean("link_open_reader", v).apply()
    }

    @JvmName("updateWriteFullDefault")
    fun setWriteFullDefault(v: Boolean) {
        writeFullDefault = v
        sp.edit().putBoolean("write_full_default", v).apply()
    }

    @JvmName("updateSaveBarFloat")
    fun setSaveBarFloat(v: Boolean) {
        saveBarFloat = v
        sp.edit().putBoolean("save_bar_float", v).apply()
    }

    @JvmName("updateLinkReaderSlim")
    fun setLinkReaderSlim(v: Boolean) {
        linkReaderSlim = v
        sp.edit().putBoolean("link_reader_slim", v).apply()
    }

    @JvmName("updateLinkEditText")
    fun setLinkEditText(v: Boolean) {
        linkEditText = v
        sp.edit().putBoolean("link_edit_text", v).apply()
    }

    @JvmName("updateTtsSettingsCollapsed")
    fun setTtsSettingsCollapsed(v: Boolean) {
        ttsSettingsCollapsed = v
        sp.edit().putBoolean("tts_settings_collapsed", v).apply()
    }

    @JvmName("updateReaderAutoScroll")
    fun setReaderAutoScroll(v: Boolean) {
        readerAutoScroll = v
        sp.edit().putBoolean("reader_auto_scroll", v).apply()
    }

    @JvmName("updateTranslateEnabled")
    fun setTranslateEnabled(v: Boolean) {
        translateEnabled = v
        sp.edit().putBoolean("translate_enabled", v).apply()
    }

    @JvmName("updateTranslateAutoDetect")
    fun setTranslateAutoDetect(v: Boolean) {
        translateAutoDetect = v
        sp.edit().putBoolean("translate_auto_detect", v).apply()
    }

    @JvmName("updateTranslateFrom")
    fun setTranslateFrom(lang: String) {
        val l = if (lang == "en") "en" else "ar"
        translateFrom = l
        sp.edit().putString("translate_from", l).apply()
    }

    @JvmName("updatePdfViewMode")
    fun setPdfViewMode(mode: String) {
        val m = if (mode == "single" || mode == "hpage" || mode == "vcont" || mode == "hcont") mode else "single"
        pdfViewMode = m
        sp.edit().putString("pdf_view_mode", m).apply()
    }

    @JvmName("updatePdfFit")
    fun setPdfFit(fit: String) {
        val f = if (fit == "page" || fit == "crop") fit else "width"
        pdfFit = f
        sp.edit().putString("pdf_fit", f).apply()
    }

    @JvmName("updatePdfTheme")
    fun setPdfTheme(theme: String) {
        val t = if (theme == "night" || theme == "sepia") theme else "day"
        pdfTheme = t
        sp.edit().putString("pdf_theme", t).apply()
    }

    @JvmName("updatePdfFullDefault")
    fun setPdfFullDefault(v: Boolean) {
        pdfFullDefault = v
        sp.edit().putBoolean("pdf_full_default", v).apply()
    }

    @JvmName("updatePdfResume")
    fun setPdfResume(v: Boolean) {
        pdfResume = v
        sp.edit().putBoolean("pdf_resume", v).apply()
    }

    @JvmName("updatePdfKeepOn")
    fun setPdfKeepOn(v: Boolean) {
        pdfKeepOn = v
        sp.edit().putBoolean("pdf_keep_on", v).apply()
    }

    @JvmName("updateScanAuto")
    fun setScanAuto(v: Boolean) {
        scanAuto = v
        sp.edit().putBoolean("scan_auto", v).apply()
    }

    @JvmName("updateScanPdfSize")
    fun setScanPdfSize(v: String) {
        val m = if (v == "a4") "a4" else "image"
        scanPdfSize = m
        sp.edit().putString("scan_pdf_size", m).apply()
    }

    @JvmName("updateAdhkarAutoNext")
    fun setAdhkarAutoNext(v: Boolean) {
        adhkarAutoNext = v
        sp.edit().putBoolean("adhkar_auto_next", v).apply()
    }

    @JvmName("updateRecMenuRight")
    fun setRecMenuRight(v: Boolean) {
        recMenuRight = v
        sp.edit().putBoolean("rec_menu_right", v).apply()
    }

    @JvmName("updateRecSilenceLevel")
    fun setRecSilenceLevel(v: String) {
        val m = if (v == "light" || v == "strong") v else "mid"
        recSilenceLevel = m
        sp.edit().putString("rec_silence_level", m).apply()
    }

    @JvmName("updateRecCutUndo")
    fun setRecCutUndo(v: Boolean) {
        recCutUndo = v
        sp.edit().putBoolean("rec_cut_undo", v).apply()
    }

    @JvmName("updateRecShareText")
    fun setRecShareText(v: Boolean) {
        recShareText = v
        sp.edit().putBoolean("rec_share_text", v).apply()
    }

    @JvmName("updateRecMarkAutoLabel")
    fun setRecMarkAutoLabel(v: Boolean) {
        recMarkAutoLabel = v
        sp.edit().putBoolean("rec_mark_auto_label", v).apply()
    }

    @JvmName("updateAccountsShowMonth")
    fun setAccountsShowMonth(v: Boolean) {
        accountsShowMonth = v
        sp.edit().putBoolean("accounts_show_month", v).apply()
    }

    @JvmName("updateRecKeepScreen")
    fun setRecKeepScreen(v: Boolean) {
        recKeepScreen = v
        sp.edit().putBoolean("rec_keep_screen", v).apply()
    }

    @JvmName("updateRecPauseCall")
    fun setRecPauseCall(v: Boolean) {
        recPauseCall = v
        sp.edit().putBoolean("rec_pause_call", v).apply()
    }

    @JvmName("updateRecNoise")
    fun setRecNoise(v: Boolean) {
        recNoise = v
        sp.edit().putBoolean("rec_noise_suppress", v).apply()
    }

    fun setRecTree(uri: String, name: String) {
        recTreeUri = uri
        recTreeName = name
        sp.edit().putString("rec_tree_uri", uri).putString("rec_tree_name", name).apply()
    }

    @JvmName("updateRecWave")
    fun setRecWave(v: Boolean) {
        recWave = v
        sp.edit().putBoolean("rec_wave_review", v).apply()
    }

    @JvmName("updateTranslateOnline")
    fun setTranslateOnline(v: Boolean) {
        translateOnline = v
        sp.edit().putBoolean("translate_online", v).apply()
    }

    fun setLocation(city: String, latitude: Float, longitude: Float, tz: Float) {
        cityName = city
        lat = latitude
        lng = longitude
        tzHours = tz
        sp.edit()
            .putString("city", city)
            .putFloat("lat", latitude)
            .putFloat("lng", longitude)
            .putFloat("tz", tz)
            .apply()
    }

    fun setGpsLocation(latitude: Double, longitude: Double, tz: Float) {
        setLocation("موقعي الحالي", latitude.toFloat(), longitude.toFloat(), tz)
        setLocationSource("gps")
    }

    /** صوت ضغطة الزر لو الصوت مفعّل. */
    fun click() {
        if (!buttonSound) return
        Sound.beep()
    }

    /** اهتزاز قصير لو الاهتزاز مفعّل. */
    fun buzz(ms: Long = 25L) {
        if (!vibration) return
        Tools.vibrate(app, ms)
    }
}

/** ٥٫١٨: تاريخ الملاحظة — لكل ملاحظة تاريخ (افتراضيًا تاريخ اليوم)، ويتحدد من المحرر. */
object NoteDates {

    private val weekdays = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
    val monthNames = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    val weekdayNames: List<String> = weekdays

    fun keyOf(cal: java.util.Calendar): String = String.format(
        Locale.US, "%04d-%02d-%02d",
        cal.get(java.util.Calendar.YEAR),
        cal.get(java.util.Calendar.MONTH) + 1,
        cal.get(java.util.Calendar.DAY_OF_MONTH)
    )

    fun todayKey(): String = keyOf(java.util.Calendar.getInstance())

    fun calOf(key: String): java.util.Calendar {
        val cal = java.util.Calendar.getInstance()
        val parts = key.trim().split("-")
        if (parts.size == 3) {
            val y = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            val d = parts[2].toIntOrNull()
            if (y != null && m != null && d != null) {
                cal.set(java.util.Calendar.YEAR, y)
                cal.set(java.util.Calendar.MONTH, (m - 1).coerceIn(0, 11))
                cal.set(java.util.Calendar.DAY_OF_MONTH, d.coerceIn(1, 31))
                cal.set(java.util.Calendar.HOUR_OF_DAY, 12)
                cal.set(java.util.Calendar.MINUTE, 0)
                cal.set(java.util.Calendar.SECOND, 0)
                cal.set(java.util.Calendar.MILLISECOND, 0)
            }
        }
        return cal
    }

    fun weekdayName(cal: java.util.Calendar): String =
        weekdays[(cal.get(java.util.Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]

    fun monthName(cal: java.util.Calendar): String =
        monthNames[cal.get(java.util.Calendar.MONTH).coerceIn(0, 11)]

    fun display(key: String): String {
        val c = calOf(key)
        return weekdayName(c) + " " + String.format(
            Locale.US, "%02d-%02d-%04d",
            c.get(java.util.Calendar.DAY_OF_MONTH),
            c.get(java.util.Calendar.MONTH) + 1,
            c.get(java.util.Calendar.YEAR)
        )
    }

    /** تاريخ الملاحظة الفعلي: المخزّن، أو تاريخ آخر تعديل للملاحظات القديمة. */
    fun docKey(d: Doc): String {
        if (d.noteDate.isNotBlank()) return d.noteDate
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = if (d.updatedAt > 0) d.updatedAt else System.currentTimeMillis()
        return keyOf(cal)
    }

    fun withToday(d: Doc): Doc = if (d.noteDate.isBlank()) d.copy(noteDate = todayKey()) else d

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun notifyEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("note_date_notify", true)
    fun bannerEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("note_date_banner", true)
    fun bannerShownDay(ctx: Context): String = sp(ctx).getString("note_date_banner_day", "") ?: ""
    fun setBannerShownDay(ctx: Context, day: String) {
        sp(ctx).edit().putString("note_date_banner_day", day).apply()
    }
}

/** ٥٫١٨: إشعار «عندك N ملاحظات بتاريخ النهاردة» عند بداية اليوم ٠٠:٠١ + جدولة اليوم التالي. */
object NoteDateAlarms {

    const val WORK = "note_date_midnight"
    const val CHANNEL = "note_dates_v518"
    const val NOTIF_ID = 6070

    private fun nextDelayMs(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 1)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return (cal.timeInMillis - System.currentTimeMillis()).coerceAtLeast(60_000L)
    }

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(
            CHANNEL,
            "تاريخ الملاحظات",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "إشعار عند بداية اليوم بعدد الملاحظات اللي تاريخها النهاردة"
        }
        nm.createNotificationChannel(ch)
    }

    fun countToday(ctx: Context): Int {
        val today = NoteDates.todayKey()
        return try {
            Documents.list(ctx).count { NoteDates.docKey(it) == today }
        } catch (e: Exception) {
            0
        }
    }

    fun showNow(ctx: Context, count: Int) {
        try {
            ensureChannel(ctx)
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val intent = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
            }
            val pi = PendingIntent.getActivity(
                ctx, 6071, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("تاريخ الملاحظات")
                .setContentText("عندك " + count + " ملاحظات بتاريخ النهاردة")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(NOTIF_ID, n)
        } catch (e: Exception) {
        }
    }

    fun schedule(ctx: Context) {
        try {
            if (!NoteDates.notifyEnabled(ctx)) {
                cancel(ctx)
                return
            }
            val req = OneTimeWorkRequestBuilder<NoteDateWorker>()
                .setInitialDelay(nextDelayMs(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(ctx.applicationContext)
                .enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
        } catch (e: Exception) {
        }
    }

    fun cancel(ctx: Context) {
        try {
            WorkManager.getInstance(ctx.applicationContext).cancelUniqueWork(WORK)
        } catch (e: Exception) {
        }
    }
}

class NoteDateWorker(app: Context, params: WorkerParameters) : Worker(app, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        try {
            val n = NoteDateAlarms.countToday(ctx)
            if (n > 0 && NoteDates.notifyEnabled(ctx)) NoteDateAlarms.showNow(ctx, n)
        } catch (e: Exception) {
        }
        NoteDateAlarms.schedule(ctx)
        return Result.success()
    }
}

val LocalSettings = staticCompositionLocalOf<Settings> { error("Settings not provided") }

/** أصوات وتنبيهات الجهاز. */
object Sound {

    private var tone: ToneGenerator? = null
    private var ring: Ringtone? = null

    fun beep() {
        try {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 45).also { tone = it }
            t.startTone(ToneGenerator.TONE_PROP_BEEP, 35)
        } catch (e: Exception) {
            // بعض الأجهزة بترفض إنشاء ToneGenerator — نتجاهل
        }
    }

    fun startRing(ctx: Context) {
        stopRing()
        try {
            val uri: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: return
            ring = RingtoneManager.getRingtone(ctx.applicationContext, uri)
            if (Build.VERSION.SDK_INT >= 28) ring?.isLooping = true
            ring?.play()
        } catch (e: Exception) {
            // مفيش نغمة متاحة
        }
    }

    fun stopRing() {
        try {
            ring?.stop()
        } catch (e: Exception) {
        }
        ring = null
    }
}

/** أدوات صغيرة مشتركة. */
object Tools {

    @Suppress("DEPRECATION")
    fun vibrate(ctx: Context, ms: Long) {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator ?: return
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            }
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
            // جهاز من غير هزاز
        }
    }

    @Suppress("DEPRECATION")
    fun vibratePattern(ctx: Context) {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator ?: return
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            }
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500, 700, 500, 700), 0))
        } catch (e: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    fun stopVibration(ctx: Context) {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator ?: return
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            }
            v.cancel()
        } catch (e: Exception) {
        }
    }

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
    private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale("ar"))
    private val stampFmt = SimpleDateFormat("d MMM yyyy — HH:mm", Locale("ar"))

    fun clock(ms: Long): String = timeFmt.format(Date(ms))
    fun date(ms: Long): String = dateFmt.format(Date(ms))
    fun stamp(ms: Long): String = stampFmt.format(Date(ms))

    /** ١٢٣ ثانية → "02:03" */
    fun duration(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun minutesOfDay(hour: Int, minute: Int): Int = hour * 60 + minute

    fun hhmm(hour: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour, minute)

    fun hhmm(minutes: Int): String {
        val m = ((minutes % 1440) + 1440) % 1440
        return hhmm(m / 60, m % 60)
    }

    fun size(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f م.ب", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.0f ك.ب", bytes / 1024.0)
        else -> "$bytes بايت"
    }

    fun hasArabic(s: String): Boolean {
        for (c in s) {
            if (c.code in 0x0600..0x06FF || c.code in 0x0750..0x077F || c.code in 0xFB50..0xFDFF || c.code in 0xFE70..0xFEFF) {
                return true
            }
        }
        return false
    }

    fun toast(ctx: Context, text: String, long: Boolean = false) {
        try {
            android.widget.Toast.makeText(
                ctx,
                text,
                if (long) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
        }
    }
}

/**
 * تطبيع النص العربي للبحث: توحيد الألف والهمزات والتاء المربوطة والياء،
 * وشيل التشكيل والتطويل، وتصغير الحروف اللاتينية.
 */
object ArText {

    fun norm(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            var c = ch
            // ٥٫١٩: الهمزة المستقلة «ء» بتتشال زي التشكيل عشان «شيء» تلاقي «شئ»
            if (c == 'ء') continue
            c = when (c) {
                'أ', 'إ', 'آ', 'ٱ', 'ٲ', 'ٳ', 'ٵ' -> 'ا'
                'ة' -> 'ه'
                'ى' -> 'ي'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                'ک' -> 'ك'
                'ی' -> 'ي'
                in '٠'..'٩' -> '0' + (c - '٠')
                in '۰'..'۹' -> '0' + (c - '۰')
                '٫' -> '.'
                else -> c
            }
            // تشكيل + تطويل + مسافات غريبة
            if (c.code in 0x064B..0x065F) continue
            if (c.code == 0x0670 || c.code == 0x0640) continue
            if (c == '\u00A0') c = ' '
            sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    fun matches(haystack: String, needle: String): Boolean {
        if (needle.isBlank()) return true
        return norm(haystack).contains(norm(needle))
    }

    /** مقتطف قصير حوالين أول تطابق. */
    fun snippet(text: String, needle: String, max: Int = 120): String {
        val q = needle.trim()
        if (q.isEmpty()) return text.take(max)
        val direct = text.indexOf(q, ignoreCase = true)
        if (direct >= 0) {
            val from = (direct - 30).coerceAtLeast(0)
            val to = (direct + q.length + 60).coerceAtMost(text.length)
            return "…" + text.substring(from, to).replace('\n', ' ').trim() + "…"
        }
        for (line in text.split('\n')) {
            if (matches(line, q)) {
                val t = line.trim()
                return if (t.length > max) "…" + t.take(max) + "…" else t
            }
        }
        return text.take(max)
    }
}
