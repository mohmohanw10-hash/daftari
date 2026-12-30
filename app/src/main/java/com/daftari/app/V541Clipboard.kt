package com.daftari.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * ٥٫٤١: «حافظة النصوص» — فولدر واحد «النصوص المنسوخة» جواه ملف واحد،
 * كل نص بينسخ يتضاف في آخره بالترتيب (الأحدث تحت) وقبله التاريخ والوقت بخط صغير.
 * التخزين append-only (سطر JSON لكل نص) عشان الملف يفتح على طول مهما كترت النصوص.
 */

/** إعدادات حافظة النصوص — كلها محفوظة في إعدادات التطبيق وبتبان في الإعدادات وقابلة للبحث. */
object ClipPrefs {

    private fun sp(ctx: Context) = ctx.applicationContext
        .getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    /** حفظ تلقائي أول ما دفتري أو الأداة تتفتح (افتراضي: مفعّل). */
    fun autoSave(ctx: Context): Boolean = sp(ctx).getBoolean("clip_auto", true)

    fun setAutoSave(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("clip_auto", v).apply()
    }

    /** تجاهل كلمات المرور وأكواد التحقق (افتراضي: مقفول — كل حاجة تتسجّل). */
    fun ignoreSecrets(ctx: Context): Boolean = sp(ctx).getBoolean("clip_ignore_secrets", false)

    fun setIgnoreSecrets(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("clip_ignore_secrets", v).apply()
    }

    /** النسخ بضغطة واحدة على النص (افتراضي: مفعّل). لو مقفول الضغطة تفتح النص. */
    fun tapCopy(ctx: Context): Boolean = sp(ctx).getBoolean("clip_tap_copy", true)

    fun setTapCopy(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("clip_tap_copy", v).apply()
    }

    /** عدد السطور المعروضة: "1" / "2" / "3" / "4" / "all" (افتراضي ٢). */
    fun lines(ctx: Context): String {
        val v = sp(ctx).getString("clip_lines", "2") ?: "2"
        return if (v == "1" || v == "2" || v == "3" || v == "4" || v == "all") v else "2"
    }

    fun setLines(ctx: Context, v: String) {
        val m = if (v == "1" || v == "2" || v == "3" || v == "4" || v == "all") v else "2"
        sp(ctx).edit().putString("clip_lines", m).apply()
    }

    /** ٥٫٤٢: الترتيب — "new" = الأحدث فوق (افتراضي) / "old" = الأقدم فوق. */
    fun sortOrder(ctx: Context): String =
        if (sp(ctx).getString("clip_sort", "new") == "old") "old" else "new"

    fun setSortOrder(ctx: Context, v: String) {
        sp(ctx).edit().putString("clip_sort", if (v == "old") "old" else "new").apply()
    }

    /** حفظ تلقائي فوري بإمكانية الوصول (اختياري — مقفول افتراضيًا). */
    fun instantAccess(ctx: Context): Boolean = sp(ctx).getBoolean("clip_access", false)

    fun setInstantAccess(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("clip_access", v).apply()
    }

    /** ٥٫٤٣: فقاعة عائمة صغيرة ونصف شفافة خاصة بحافظة النصوص على الشاشة الرئيسية (اختيارية — مقفولة افتراضيًا). */
    fun clipBubble(ctx: Context): Boolean = sp(ctx).getBoolean("clip_bubble", false)

    fun setClipBubble(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("clip_bubble", v).apply()
    }
}

/** نص واحد محفوظ في «النصوص المنسوخة». */
data class ClipEntry(
    val id: String,
    val text: String,
    val time: Long,
    val pinned: Boolean = false
)

/**
 * تخزين النصوص المنسوخة — ٥٫٤٤: كل نص محفوظ في ملف JSON مستقل جوه files/clipboard/entries/
 * باسم المعرّف بتاعه. كل نسخة بتكتب ملف جديد لوحدها، فمستحيل حفظ نص يمسح أو يستبدل اللي قبله،
 * والقراءة بتجمّع كل الملفات وترتّبها بالوقت. الملف القديم clips.jsonl (٥٫٤١–٥٫٤٣) بيتنقل تلقائيًا.
 */
object ClipStore {

    const val MAX_LEN = 50_000
    private const val TRUNC_NOTE = "\n… (اتقصّ النص — كان أطول من ٥٠ ألف حرف)"

    /** نتيجة محاولة الحفظ — بتفرّق بين المحفوظ والمكرر والمتجاهل. */
    data class AddResult(val entry: ClipEntry?, val duplicate: Boolean = false, val secret: Boolean = false)

    private fun sp(ctx: Context) = ctx.applicationContext
        .getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, "clipboard").apply { mkdirs() }

    /** الملف القديم (٥٫٤١–٥٫٤٣) — للترحيل والنسخ الاحتياطي بس. */
    fun file(ctx: Context): File = File(dir(ctx), "clips.jsonl")

    /** ٥٫٤٤: مجلد ملفات النصوص — ملف لكل نص باسم معرّفه. */
    private fun entriesDir(ctx: Context): File = File(dir(ctx), "entries").apply { mkdirs() }

    private fun entryFile(ctx: Context, id: String): File = File(entriesDir(ctx), "$id.json")

    private fun pinsFile(ctx: Context): File = File(dir(ctx), "pins.txt")

    /** كلمات المرور وأكواد التحقق — بتتجاهل بس لو المستخدم شغّل «تجاهل كلمات المرور وأكواد التحقق». */
    fun looksLikeSecret(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        // كود أرقام قصير زي 123456 (OTP)
        if (s.length in 4..8 && s.all { it.isDigit() }) return true
        if (s.length <= 120) {
            val lower = s.lowercase()
            val keys = listOf(
                "رمز التحقق", "كود التحقق", "رمز التأكيد", "رمز الدخول", "كلمة المرور", "كلمة السر",
                "password", "passcode", "verification code", "one-time code", "otp"
            )
            if (keys.any { lower.contains(it) }) return true
        }
        return false
    }

    private fun readPins(ctx: Context): Set<String> {
        val f = pinsFile(ctx)
        if (!f.exists()) return emptySet()
        return runCatching {
            f.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }.getOrDefault(emptySet())
    }

    private fun writePins(ctx: Context, pins: Set<String>) {
        runCatching { pinsFile(ctx).writeText(pins.joinToString("\n")) }
    }

    /** ٥٫٤٤: ترحيل الملف القديم clips.jsonl لملف لكل نص — مرة واحدة، والقديم يفضل نسخة احتياطية. */
    @Synchronized
    private fun migrateLegacy(ctx: Context) {
        val legacy = file(ctx)
        if (!legacy.exists()) return
        runCatching {
            val ed = entriesDir(ctx)
            legacy.forEachLine { line ->
                val l = line.trim()
                if (l.isNotEmpty()) {
                    runCatching {
                        val o = JSONObject(l)
                        val id = o.optString("id", "")
                        val text = o.optString("x", "")
                        if (id.isNotEmpty() && text.isNotEmpty()) {
                            val f = File(ed, "$id.json")
                            if (!f.exists()) f.writeText(l)
                        }
                    }
                }
            }
            val done = File(dir(ctx), "clips-old.jsonl")
            runCatching { if (done.exists()) done.delete() }
            legacy.renameTo(done)
        }
    }

    /** كل النصوص بالترتيب (الأقدم فوق والأحدث تحت) + علامة التثبيت. */
    fun load(ctx: Context): List<ClipEntry> {
        migrateLegacy(ctx)
        val pins = readPins(ctx)
        val out = ArrayList<ClipEntry>()
        runCatching {
            entriesDir(ctx).listFiles()?.forEach { f ->
                if (!f.isFile || !f.name.endsWith(".json")) return@forEach
                runCatching {
                    val raw = f.readText().trim()
                    if (raw.isNotEmpty()) {
                        val o = JSONObject(raw)
                        val text = o.optString("x", "")
                        if (text.isNotEmpty()) {
                            val id = o.optString("id", f.name.removeSuffix(".json"))
                            out.add(
                                ClipEntry(
                                    id = id,
                                    text = text,
                                    time = o.optLong("t", f.lastModified()),
                                    pinned = pins.contains(id)
                                )
                            )
                        }
                    }
                }
            }
        }
        out.sortBy { it.time }
        return out
    }

    private fun lineOf(e: ClipEntry): String {
        val o = JSONObject()
        o.put("id", e.id)
        o.put("t", e.time)
        o.put("x", e.text)
        return o.toString()
    }

    /** ٥٫٤٤: هل النص ده محفوظ قبل كده خالص (أي وقت — مش آخر دقيقة بس)؟ */
    fun isStoredText(ctx: Context, text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        return load(ctx).any { it.text == t }
    }

    /** كتابة ملف نص واحد: كتابة لملف مؤقت وبعدين إعادة تسمية — عشان الملف ما يتقصّش لو التطبيق اتقفل في النص. */
    private fun writeEntry(ctx: Context, e: ClipEntry) {
        runCatching {
            val ed = entriesDir(ctx)
            val f = entryFile(ctx, e.id)
            val tmp = File(ed, e.id + ".tmp")
            tmp.writeText(lineOf(e))
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        }
    }

    /**
     * ٥٫٤٤: إضافة نص — ملف جديد لوحده، مستحيل يمسح اللي قبله.
     * منع المكرر خالص: لو نفس النص محفوظ قبل كده (مهما كان الوقت) يرجع duplicate = true من غير ما يتضاف تاني.
     */
    @Synchronized
    fun addChecked(ctx: Context, raw: String, time: Long = System.currentTimeMillis()): AddResult {
        var text = raw.trim()
        if (text.isEmpty()) return AddResult(null)
        if (ClipPrefs.ignoreSecrets(ctx) && looksLikeSecret(text)) return AddResult(null, secret = true)
        if (text.length > MAX_LEN) text = text.substring(0, MAX_LEN) + TRUNC_NOTE
        val all = load(ctx)
        if (all.any { it.text == text }) return AddResult(null, duplicate = true)
        val lastT = all.maxOfOrNull { it.time } ?: 0L
        val t = if (time <= lastT) lastT + 1 else time
        val e = ClipEntry(id = UUID.randomUUID().toString(), text = text, time = t)
        writeEntry(ctx, e)
        return if (entryFile(ctx, e.id).exists()) AddResult(e) else AddResult(null)
    }

    /** إضافة نص (يرجع النص المحفوظ أو null لو مكرر/متجاهل/فاضي). */
    fun add(ctx: Context, raw: String, time: Long = System.currentTimeMillis()): ClipEntry? =
        addChecked(ctx, raw, time).entry

    private fun rewrite(ctx: Context, list: List<ClipEntry>) {
        runCatching {
            val ed = entriesDir(ctx)
            val keep = list.map { it.id + ".json" }.toSet()
            ed.listFiles()?.forEach { f ->
                if (f.isFile && (f.name.endsWith(".json") || f.name.endsWith(".tmp")) && f.name !in keep) {
                    runCatching { f.delete() }
                }
            }
            list.forEach { writeEntry(ctx, it) }
        }
    }

    @Synchronized
    fun setPinned(ctx: Context, id: String, pin: Boolean) {
        val pins = readPins(ctx).toMutableSet()
        if (pin) pins.add(id) else pins.remove(id)
        writePins(ctx, pins)
    }

    @Synchronized
    fun updateText(ctx: Context, id: String, newTextRaw: String): ClipEntry? {
        var text = newTextRaw.trim()
        if (text.isEmpty()) return null
        if (text.length > MAX_LEN) text = text.substring(0, MAX_LEN) + TRUNC_NOTE
        val list = load(ctx).map { if (it.id == id) it.copy(text = text) else it }
        rewrite(ctx, list)
        return list.firstOrNull { it.id == id }
    }

    @Synchronized
    fun delete(ctx: Context, id: String) {
        runCatching { entryFile(ctx, id).delete() }
        val pins = readPins(ctx).toMutableSet()
        if (pins.remove(id)) writePins(ctx, pins)
    }

    /** ٥٫٤٤: حذف أكتر من نص مرة واحدة (التحديد المتعدد). */
    @Synchronized
    fun deleteAll(ctx: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        ids.forEach { id -> runCatching { entryFile(ctx, id).delete() } }
        val pins = readPins(ctx).toMutableSet()
        var changed = false
        ids.forEach { if (pins.remove(it)) changed = true }
        if (changed) writePins(ctx, pins)
    }

    @Synchronized
    fun clear(ctx: Context) {
        runCatching {
            entriesDir(ctx).listFiles()?.forEach { f -> runCatching { f.delete() } }
        }
        runCatching { file(ctx).delete() }
        runCatching { File(dir(ctx), "clips-old.jsonl").delete() }
        runCatching { pinsFile(ctx).delete() }
    }

    /**
     * ٥٫٤٤: استرجاع نسخة سابقة (للتراجع بعد الحذف/المسح) — بيدمج مع اللي موجود حاليًا
     * بدل ما يستبدل الملف كله، عشان نسخة قديمة في الرام ما تمسحش نصوص اتسجلت بعدها.
     */
    @Synchronized
    fun restore(ctx: Context, entries: List<ClipEntry>) {
        val current = load(ctx)
        val curIds = current.map { it.id }.toSet()
        val merged = current + entries.filter { it.id !in curIds }
        rewrite(ctx, merged)
        writePins(ctx, merged.filter { it.pinned }.map { it.id }.toSet())
    }

    /** قراءة نص الحافظة الحالي (لازم التطبيق يكون في المقدمة — قيد أندرويد ١٠+). */
    fun readClipboard(ctx: Context): String? {
        return runCatching {
            val cm = ctx.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            clip.getItemAt(0).coerceToText(ctx.applicationContext)?.toString()?.trim()
        }.getOrNull()
    }

    /**
     * الحفظ التلقائي: بيقرا الحافظة (أو النص اللي اتمرر) ويضيفه لو جديد.
     * نفس نص آخر حفظ تلقائي ما يتضافش تاني لو الحافظة ما اتغيرتش.
     */
    @Synchronized
    fun autoCapture(ctx: Context, textFromClipboard: String? = null): ClipEntry? {
        if (!ClipPrefs.autoSave(ctx)) return null
        val text = (textFromClipboard ?: readClipboard(ctx))?.trim().orEmpty()
        if (text.isEmpty()) return null
        val sp = sp(ctx)
        if (sp.getString("clip_last_auto", "") == text) return null
        val e = add(ctx, text) ?: return null
        sp.edit().putString("clip_last_auto", text).apply()
        return e
    }

    /** نسخ نص للحافظة. */
    fun copyToClipboard(ctx: Context, text: String) {
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("دفتري", text))
            // نسخة من جوه دفتري نفسها ما تتسجّلش تاني بالحفظ الفوري
            sp(ctx).edit()
                .putString("clip_self_copy", text.trim())
                .putLong("clip_self_copy_at", System.currentTimeMillis())
                .apply()
        }
    }

    /** ٥٫٤٣: نسخ نص تجريبي للحافظة من غير علامة النسخ الذاتي — عشان خدمة الحفظ الفوري تمسكه في «تشخيص الحافظة». */
    fun copyForTest(ctx: Context, text: String) {
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("دفتري تجريبي", text))
        }
    }

    /** مشاركة نص من أي تطبيق. */
    fun shareText(ctx: Context, text: String) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            ctx.startActivity(Intent.createChooser(send, "شارك النص").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}

/** ٥٫٤١: «حفظ في حافظة النصوص» — استقبال نص مشترك من أي تطبيق. */
class ClipSaveActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            val raw = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            if (raw.isBlank()) {
                ToastCompat.show(this, "مفيش نص في المشاركة", true)
            } else {
                val res = ClipStore.addChecked(applicationContext, raw)
                if (res.entry != null) {
                    ToastCompat.show(this, "اتحفظ في حافظة النصوص ✓")
                } else if (res.duplicate) {
                    ToastCompat.show(this, "النص ده محفوظ قبل كده ✓")
                } else if (res.secret) {
                    ToastCompat.show(this, "اتجاهل: شكله كلمة مرور أو كود تحقق", true)
                } else {
                    ToastCompat.show(this, "مفيش نص يتحفظ")
                }
            }
        }
        finish()
    }
}

/** ٥٫٤١: ويدجت «حافظة النصوص» الصغير — ضغطة تفتح الأداة وتُسجّل اللي في الحافظة. */
class ClipboardWidgetProvider : android.appwidget.AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: android.appwidget.AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {
        fun render(ctx: Context, manager: android.appwidget.AppWidgetManager, id: Int) {
            val views = android.widget.RemoteViews(ctx.packageName, R.layout.widget_clipboard)
            val i = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
            }
            val pi = android.app.PendingIntent.getActivity(
                ctx,
                id * 100 + 11,
                i,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.wclipb_root, pi)
            manager.updateAppWidget(id, views)
        }
    }
}

/** ٥٫٤١: أداة «حافظة النصوص» — شاشة الفولدر «النصوص المنسوخة» اللي جواه ملف واحد. */
@Composable
fun ClipboardPane(onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var entries by remember { mutableStateOf<List<ClipEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var appliedQuery by remember { mutableStateOf("") }
    var lineMode by remember { mutableStateOf(ClipPrefs.lines(context)) }
    var sortMode by remember { mutableStateOf(ClipPrefs.sortOrder(context)) }
    var tapCopy by remember { mutableStateOf(ClipPrefs.tapCopy(context)) }
    var editing by remember { mutableStateOf<ClipEntry?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showAccess by remember { mutableStateOf(false) }
    var showDiag by remember { mutableStateOf(false) }
    var accessOn by remember { mutableStateOf(ClipAccess.enabled(context)) }
    var accessLive by remember { mutableStateOf(ClipAccess.serviceConnected(context)) }
    var clipBubbleOn by remember { mutableStateOf(ClipPrefs.clipBubble(context)) }

    // ٥٫٤٣: تحديث حالة الخدمة وزرار الفقاعة باستمرار
    LaunchedEffect(Unit) {
        while (true) {
            accessOn = ClipAccess.enabled(context)
            accessLive = ClipAccess.serviceConnected(context)
            clipBubbleOn = ClipPrefs.clipBubble(context)
            delay(1200)
        }
    }

    fun reload() {
        scope.launch {
            entries = withContext(Dispatchers.IO) { ClipStore.load(context) }
            loading = false
        }
    }

    // أول ما الأداة تفتح: نسجّل اللي في الحافظة (لو الحفظ التلقائي شغال) وبعدين نقرأ الملف
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { ClipStore.autoCapture(context) }
        }
        accessOn = ClipAccess.enabled(context)
        accessLive = ClipAccess.serviceConnected(context)
        reload()
    }

    // بحث بعد مهلة قصيرة (debounce) عشان يبقى سريع مع نصوص كتير
    LaunchedEffect(query) {
        delay(220)
        appliedQuery = query.trim()
    }

    suspend fun undoDelete(before: List<ClipEntry>, msg: String) {
        val res = snackbar.showSnackbar(
            message = msg,
            actionLabel = "تراجع",
            withDismissAction = true,
            duration = SnackbarDuration.Long
        )
        if (res == SnackbarResult.ActionPerformed) {
            withContext(Dispatchers.IO) { ClipStore.restore(context, before) }
            reload()
        }
    }

    fun copyEntry(e: ClipEntry) {
        ClipStore.copyToClipboard(context, e.text)
        ToastCompat.show(context, "اتنسخ")
    }

    fun ordered(list: List<ClipEntry>): List<ClipEntry> =
        if (sortMode == "new") list.sortedByDescending { it.time } else list.sortedBy { it.time }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ---------- ٥٫٤٧: رأس مضغوط — سطر واحد: العنوان + العدّاد + تحديد + ⓘ
            var menuOpen by remember { mutableStateOf(false) }
            var showSearchBar by remember { mutableStateOf(false) }
            var lineMenu by remember { mutableStateOf(false) }
            var sortMenu by remember { mutableStateOf(false) }
            fun restartService() {
                val ok = ClipAccess.restart(context)
                accessOn = ClipAccess.enabled(context)
                accessLive = ClipAccess.serviceConnected(context)
                if (!ok) ToastCompat.show(context, "شغّل الخدمة من إعدادات إمكانية الوصول", true)
                else ToastCompat.show(context, "الخدمة اتعاد تشغيلها ✓")
            }
            fun toggleClipBubble() {
                val on = !clipBubbleOn
                clipBubbleOn = on
                ClipPrefs.setClipBubble(context, on)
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
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val alive = accessOn && accessLive
                Text(
                    "⚡",
                    fontSize = 13.sp,
                    color = if (alive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    "النصوص المنسوخة",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (loading) "…" else "${entries.size} نص",
                    style = MaterialTheme.typography.labelSmall
                )
                TextButton(
                    onClick = {
                        selecting = !selecting
                        selectedIds = emptySet()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) { Text(if (selecting) "إلغاء" else "تحديد") }
                Box {
                    TextButton(
                        onClick = { menuOpen = true },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) { Text("ⓘ") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when {
                                        alive -> "⚡ الخدمة مفعّلة ✓"
                                        accessOn -> "⚡ الخدمة مفعّلة بس مش متصلة"
                                        else -> "⚡ الخدمة غير مفعّلة"
                                    },
                                    color = if (alive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp
                                )
                            },
                            onClick = { menuOpen = false }
                        )
                        DropdownMenuItem(
                            text = { Text("🔄 إعادة تشغيل الخدمة") },
                            onClick = { menuOpen = false; restartService() }
                        )
                        DropdownMenuItem(
                            text = { Text("إعدادات إمكانية الوصول") },
                            onClick = {
                                menuOpen = false
                                accessOn = ClipAccess.enabled(context)
                                accessLive = ClipAccess.serviceConnected(context)
                                showAccess = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("ⓘ تشخيص الحافظة") },
                            onClick = { menuOpen = false; showDiag = true }
                        )
                        DropdownMenuItem(
                            text = { Text(if (clipBubbleOn) "📋 إخفاء الفقاعة العائمة" else "📋 إظهار الفقاعة العائمة") },
                            onClick = { menuOpen = false; toggleClipBubble() }
                        )
                    }
                }
            }

            // ٥٫٤٧: «حفظ من الحافظة» و«مسح الكل» — زرين صغيرين جنب بعض
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(
                    onClick = {
                        val raw = ClipStore.readClipboard(context)
                        if (raw.isNullOrBlank()) {
                            ToastCompat.show(context, "الحافظة فاضية", true)
                        } else {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { ClipStore.addChecked(context, raw) }
                                if (res.entry != null) {
                                    ToastCompat.show(context, "اتحفظ ✓")
                                    reload()
                                } else if (res.duplicate) {
                                    ToastCompat.show(context, "النص ده محفوظ قبل كده ✓")
                                } else if (res.secret) {
                                    ToastCompat.show(context, "اتجاهل: شكله كلمة مرور أو كود تحقق", true)
                                } else {
                                    ToastCompat.show(context, "مفيش نص يتحفظ")
                                }
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(34.dp)
                ) { Text("📋 حفظ من الحافظة", fontSize = 12.sp, maxLines = 1) }
                TextButton(
                    onClick = {
                        if (entries.isEmpty()) {
                            ToastCompat.show(context, "مفيش نصوص تتمسح")
                            return@TextButton
                        }
                        val before = entries
                        scope.launch {
                            withContext(Dispatchers.IO) { ClipStore.clear(context) }
                            reload()
                            undoDelete(before, "اتمسح كل النصوص")
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(34.dp)
                ) { Text("🗑 مسح الكل", color = MaterialTheme.colorScheme.error, fontSize = 12.sp, maxLines = 1) }
            }

            // ٥٫٤٧: البحث + عدد السطور + الترتيب — ٣ أزرار صغيرة في سطر واحد، كل واحد يفتح قائمة صغيرة
            val linesLabel = when (lineMode) {
                "1" -> "١"
                "2" -> "٢"
                "3" -> "٣"
                "4" -> "٤"
                else -> "كامل"
            }
            val sortLabel = if (sortMode == "new") "الأحدث" else "الأقدم"
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = {
                        showSearchBar = !showSearchBar
                        if (!showSearchBar) query = ""
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(32.dp)
                ) { Text(if (showSearchBar) "🔍 إخفاء" else "🔍 بحث", fontSize = 11.5.sp, maxLines = 1) }
                Box(Modifier.weight(1f)) {
                    TextButton(
                        onClick = { lineMenu = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.fillMaxWidth().height(32.dp)
                    ) { Text("☰ سطور: $linesLabel", fontSize = 11.5.sp, maxLines = 1) }
                    DropdownMenu(expanded = lineMenu, onDismissRequest = { lineMenu = false }) {
                        for ((id, label) in listOf(
                            "1" to "سطر واحد", "2" to "سطرين", "3" to "٣ سطور", "4" to "٤ سطور", "all" to "النص كامل"
                        )) {
                            DropdownMenuItem(
                                text = { Text((if (lineMode == id) "✓ " else "   ") + label) },
                                onClick = {
                                    lineMode = id
                                    ClipPrefs.setLines(context, id)
                                    lineMenu = false
                                }
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    TextButton(
                        onClick = { sortMenu = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.fillMaxWidth().height(32.dp)
                    ) { Text("⇅ $sortLabel", fontSize = 11.5.sp, maxLines = 1) }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        for ((id, label) in listOf("new" to "الأحدث فوق", "old" to "الأقدم فوق")) {
                            DropdownMenuItem(
                                text = { Text((if (sortMode == id) "✓ " else "   ") + label) },
                                onClick = {
                                    sortMode = id
                                    ClipPrefs.setSortOrder(context, id)
                                    sortMenu = false
                                }
                            )
                        }
                    }
                }
            }
            if (showSearchBar) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("ابحث في النصوص المنسوخة", fontSize = 12.sp) },
                    singleLine = true,
                    textStyle = dirTextStyle(query),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
            }

            // ٥٫٤٤: شريط التحديد المتعدد — تختار أكتر من نص وتعمل عليهم إجراء جماعي
            if (selecting) {
                val selCount = selectedIds.size
                val chosenList = entries.filter { selectedIds.contains(it.id) }.sortedWith(compareBy({ it.time }))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "المختار: $selCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = {
                        selectedIds = if (entries.isNotEmpty() && selectedIds.size == entries.size) emptySet()
                        else entries.map { it.id }.toSet()
                    }) { Text(if (entries.isNotEmpty() && selectedIds.size == entries.size) "إلغاء الكل" else "تحديد الكل") }
                    TextButton(enabled = selCount > 0, onClick = {
                        if (chosenList.isEmpty()) return@TextButton
                        ClipStore.copyToClipboard(context, chosenList.joinToString("\n") { it.text })
                        ToastCompat.show(context, "اتنسخ $selCount نص")
                        selecting = false
                        selectedIds = emptySet()
                    }) { Text("📋 نسخ الكل") }
                    TextButton(enabled = selCount > 0, onClick = {
                        val ids = selectedIds.toSet()
                        if (ids.isEmpty()) return@TextButton
                        scope.launch {
                            withContext(Dispatchers.IO) { ids.forEach { ClipStore.setPinned(context, it, true) } }
                            reload()
                            ToastCompat.show(context, "اتثبت ${ids.size} نص ✓")
                        }
                    }) { Text("📌 تثبيت") }
                    TextButton(enabled = selCount > 0, onClick = {
                        if (chosenList.isEmpty()) return@TextButton
                        ClipStore.shareText(context, chosenList.joinToString("\n") { it.text })
                    }) { Text("📤 مشاركة") }
                    TextButton(enabled = selCount > 0, onClick = {
                        val ids = selectedIds.toSet()
                        if (ids.isEmpty()) return@TextButton
                        val before = entries
                        scope.launch {
                            withContext(Dispatchers.IO) { ClipStore.deleteAll(context, ids) }
                            selectedIds = emptySet()
                            selecting = false
                            reload()
                            undoDelete(before, "اتحذف ${ids.size} نص")
                        }
                    }) { Text("🗑 حذف", color = MaterialTheme.colorScheme.error) }
                }
            }

            val orderedAll = ordered(entries)
            val pinnedList = orderedAll.filter { it.pinned }
            val shown = if (appliedQuery.isEmpty()) {
                orderedAll
            } else {
                orderedAll.filter { ArText.matches(it.text, appliedQuery) }
            }
            val orderLabel = if (sortMode == "new") "الأحدث فوق" else "الأقدم فوق"

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (appliedQuery.isEmpty() && pinnedList.isNotEmpty()) {
                    item(key = "hdr_pin") {
                        Text(
                            "المثبتة",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    items(pinnedList, key = { "pin_" + it.id }) { e ->
                        ClipCard(
                            e = e,
                            selectMode = selecting,
                            selected = selectedIds.contains(e.id),
                            onToggleSelect = {
                                selectedIds = if (selectedIds.contains(e.id)) selectedIds - e.id else selectedIds + e.id
                            },
                            linesMode = lineMode,
                            query = appliedQuery,
                            tapCopy = tapCopy,
                            onCopy = { copyEntry(e) },
                            onEdit = { editing = e },
                            onShare = { ClipStore.shareText(context, e.text) },
                            onPin = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { ClipStore.setPinned(context, e.id, !e.pinned) }
                                    reload()
                                }
                            },
                            onDelete = {
                                val before = entries
                                scope.launch {
                                    withContext(Dispatchers.IO) { ClipStore.delete(context, e.id) }
                                    reload()
                                    undoDelete(before, "اتحذف النص")
                                }
                            }
                        )
                    }
                    item(key = "hdr_all") {
                        Text(
                            "كل النصوص ($orderLabel)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
                if (shown.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            if (appliedQuery.isEmpty())
                                "لسه مفيش نصوص محفوظة — انسخ أي نص وارجع هنا أو دوس «حفظ من الحافظة»."
                            else "مفيش نص فيه «$appliedQuery»",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                items(shown, key = { it.id }) { e ->
                    ClipCard(
                        e = e,
                        selectMode = selecting,
                        selected = selectedIds.contains(e.id),
                        onToggleSelect = {
                            selectedIds = if (selectedIds.contains(e.id)) selectedIds - e.id else selectedIds + e.id
                        },
                        linesMode = lineMode,
                        query = appliedQuery,
                        tapCopy = tapCopy,
                        onCopy = { copyEntry(e) },
                        onEdit = { editing = e },
                        onShare = { ClipStore.shareText(context, e.text) },
                        onPin = {
                            scope.launch {
                                withContext(Dispatchers.IO) { ClipStore.setPinned(context, e.id, !e.pinned) }
                                reload()
                            }
                        },
                        onDelete = {
                            val before = entries
                            scope.launch {
                                withContext(Dispatchers.IO) { ClipStore.delete(context, e.id) }
                                reload()
                                undoDelete(before, "اتحذف النص")
                            }
                        }
                    )
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (showAccess) {
        ClipAccessHelpDialog(
            onDismiss = {
                showAccess = false
                accessOn = ClipAccess.enabled(context)
                accessLive = ClipAccess.serviceConnected(context)
            }
        )
    }

    if (showDiag) {
        ClipDiagDialog(onDismiss = { showDiag = false })
    }

    val edit = editing
    if (edit != null) {
        ClipEditDialog(
            entry = edit,
            onDismiss = { editing = null },
            onCopyAll = { text ->
                ClipStore.copyToClipboard(context, text)
                ToastCompat.show(context, "اتنسخ")
            },
            onSave = { text ->
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) { ClipStore.updateText(context, edit.id, text) }
                    reload()
                    ToastCompat.show(context, "اتحفظ التعديل ✓")
                }
            }
        )
    }
}

/** كارت نص واحد (٥٫٤٢): ضغطة = نسخ فوري، ضغطة مطولة = الاختيارات، ضغطتين = تعديل. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipCard(
    e: ClipEntry,
    linesMode: String,
    query: String,
    tapCopy: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
    selectMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {}
) {
    var menu by remember { mutableStateOf(false) }
    val maxLines = when (linesMode) {
        "1" -> 1
        "2" -> 2
        "3" -> 3
        "4" -> 4
        else -> Int.MAX_VALUE
    }
    Box(Modifier.fillMaxWidth()) {
        Card(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (selectMode) onToggleSelect() else if (tapCopy) onCopy() else onEdit() },
                    onLongClick = { if (!selectMode) menu = true },
                    onDoubleClick = { if (!selectMode) onEdit() }
                ),
            colors = CardDefaults.cardColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                Text(
                    (if (selectMode) (if (selected) "☑️ " else "⬜ ") else if (e.pinned) "📌 " else "") +
                        Tools.stamp(e.time),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                AutoDir(e.text) {
                    Text(
                        highlight(e.text, query),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("📋 نسخ") },
                onClick = { menu = false; onCopy() }
            )
            DropdownMenuItem(
                text = { Text("✏️ تعديل") },
                onClick = { menu = false; onEdit() }
            )
            DropdownMenuItem(
                text = { Text("📤 مشاركة") },
                onClick = { menu = false; onShare() }
            )
            DropdownMenuItem(
                text = { Text(if (e.pinned) "📌 إلغاء التثبيت" else "📌 تثبيت") },
                onClick = { menu = false; onPin() }
            )
            DropdownMenuItem(
                text = { Text("🗑 حذف", color = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; onDelete() }
            )
        }
    }
}

/** تمييز كلمة البحث جوه النص. */
private fun highlight(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        var i = 0
        val q = query
        while (i < text.length) {
            val at = text.indexOf(q, i, ignoreCase = true)
            if (at < 0) {
                append(text.substring(i))
                break
            }
            if (at > i) append(text.substring(i, at))
            pushStyle(SpanStyle(background = Color(0x66FFD54F)))
            append(text.substring(at, at + q.length))
            pop()
            i = at + q.length
        }
    }
}

/** نافذة تعديل نص واحد: تحديد جزء ونسخه، أو «نسخ الكل»، والحفظ. */
@Composable
private fun ClipEditDialog(
    entry: ClipEntry,
    onDismiss: () -> Unit,
    onCopyAll: (String) -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember(entry.id) { mutableStateOf(entry.text) }
    // ٥٫٤٧: النافذة بقت أكبر (~مرة ونص — قرابة ملء الشاشة) عشان تقلل التمرير
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        androidx.compose.material3.Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.94f)
                .padding(8.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "تعديل النص",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("إلغاء") }
                    TextButton(
                        enabled = text.isNotBlank(),
                        onClick = { onSave(text) }
                    ) { Text("حفظ") }
                }
                Text(
                    Tools.stamp(entry.time),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = dirTextStyle(text),
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onCopyAll(text) }) { Text("📋 نسخ الكل") }
                    Text(
                        "تقدر تحدّد أي جزء من النص وتنسخه (اضغط مطوّل على الكلمة).",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}


/**
 * ٥٫٤١: «حفظ تلقائي فوري» بإمكانية الوصول (اختياري — مقفول افتراضيًا).
 * خدمة Accessibility بتسمع أحداث النسخ/التحديد وبتقرا الحافظة أول ما تتغير وتحفظ النص على طول،
 * وبتطلع إشعار «📋 اتسجل في حافظة النصوص» فيه «تراجع» و«حفظ».
 * من غيرها كل حاجة شغالة عادي: الحفظ بيحصل أول ما تفتح دفتري أو الفقاعة أو الأداة.
 */
object ClipAccess {

    private fun sp(ctx: Context) = ctx.applicationContext
        .getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    /** الخدمة وصّلت فعليًا (النظام شبّكها). */
    fun markService(on: Boolean, ctx: Context) {
        runCatching { sp(ctx).edit().putBoolean("clip_access_connected", on).apply() }
    }

    fun serviceConnected(ctx: Context): Boolean =
        runCatching { sp(ctx).getBoolean("clip_access_connected", false) }.getOrDefault(false)

    /** ٥٫٤٣: هل خدمة إمكانية الوصول مفعّلة في النظام؟ المصدر قايمة النظام نفسها مش ذاكرة قديمة. */
    fun enabled(ctx: Context): Boolean {
        val list = runCatching {
            val am = ctx.applicationContext
                .getSystemService(Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        }.getOrNull() ?: return false
        return list.any { info ->
            val si = info.resolveInfo?.serviceInfo
            si != null && si.packageName == ctx.packageName &&
                si.name == ClipAccessibilityService::class.java.name
        }
    }

    /** الخدمة مفعّلة في النظام وموصّلة فعليًا (أخضر). */
    fun isAlive(ctx: Context): Boolean = enabled(ctx) && serviceConnected(ctx)

    /** فتح Settings → Accessibility. */
    fun openSettings(ctx: Context) {
        runCatching {
            ctx.applicationContext.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }

    /**
     * ٥٫٤٣: «إعادة تشغيل الخدمة» — تقفل وتفتح الخدمة من إعدادات النظام لو مسموح،
     * وإلا (وهو العادي) بتفتح شاشة إمكانية الوصول عشان المستخدم يشغّلها من جديد.
     */
    fun restart(ctx: Context): Boolean {
        return try {
            val cr = ctx.applicationContext.contentResolver
            val comp = android.content.ComponentName(
                ctx.applicationContext,
                ClipAccessibilityService::class.java
            ).flattenToString()
            val suffix = "/" + ClipAccessibilityService::class.java.name
            val cur = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val parts = cur.split(':').filter { it.isNotBlank() }.toMutableSet()
            val matches = parts.filter { it.equals(comp, ignoreCase = true) || it.endsWith(suffix) }
            if (matches.isEmpty()) {
                openSettings(ctx)
                false
            } else {
                parts.removeAll(matches.toSet())
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, parts.joinToString(":"))
                parts.add(comp)
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, parts.joinToString(":"))
                true
            }
        } catch (t: Throwable) {
            openSettings(ctx)
            false
        }
    }

    // ---------- ٥٫٤٣: تشخيص الحافظة (آخر ١٠ أحداث + آخر نص اتسجل)

    private const val DIAG_KEY = "clip_diag_v543"
    private const val LAST_KEY = "clip_last_captured_v543"
    private val diagLock = Any()

    fun recordDiag(ctx: Context, type: String, pkg: String, read: String) {
        runCatching {
            synchronized(diagLock) {
                val arr = org.json.JSONArray()
                arr.put(
                    JSONObject()
                        .put("type", type)
                        .put("pkg", pkg)
                        .put("time", System.currentTimeMillis())
                        .put("read", read)
                )
                val old = runCatching {
                    org.json.JSONArray(sp(ctx).getString(DIAG_KEY, "[]"))
                }.getOrDefault(org.json.JSONArray())
                var i = 0
                while (i < old.length() && arr.length() < 10) {
                    arr.put(old.get(i))
                    i++
                }
                sp(ctx).edit().putString(DIAG_KEY, arr.toString()).apply()
            }
        }
    }

    fun diag(ctx: Context): List<ClipDiagEvent> {
        val out = ArrayList<ClipDiagEvent>()
        runCatching {
            val arr = org.json.JSONArray(sp(ctx).getString(DIAG_KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    ClipDiagEvent(
                        type = o.optString("type", ""),
                        pkg = o.optString("pkg", ""),
                        time = o.optLong("time", 0L),
                        read = o.optString("read", "")
                    )
                )
            }
        }
        return out
    }

    fun clearDiag(ctx: Context) {
        runCatching { sp(ctx).edit().remove(DIAG_KEY).apply() }
    }

    fun setLastCaptured(ctx: Context, text: String) {
        runCatching { sp(ctx).edit().putString(LAST_KEY, text).apply() }
    }

    fun lastCaptured(ctx: Context): String =
        runCatching { sp(ctx).getString(LAST_KEY, "").orEmpty() }.getOrDefault("")
}

data class ClipDiagEvent(val type: String, val pkg: String, val time: Long, val read: String)

/**
 * ٥٫٤٣: خدمة Accessibility الاختيارية — بتمسك النسخ فورًا من تغيّر الحافظة ومن أحداث إمكانية الوصول.
 * بالترتيب:
 * ١) مستمع ClipboardManager.addPrimaryClipChangedListener + قراءة الحافظة مباشرة وتحفظ النص فورًا.
 * ٢) لو القراءة اترمت SecurityException: فحص الحافظة مع كل حدث إمكانية وصول (كل ٣٠٠ مللي تقريبًا).
 * ٣) احتياطي: النص المحدد وقت ما التحديد يتقفل، أو دوس «نسخ / نسخ الكل / Copy / نسخ النص».
 */
class ClipAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var clipManager: ClipboardManager? = null
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastSeen = ""
    private var lastPollAt = 0L
    private var lastPkg = ""
    private var lastFocusedText = ""
    private var lastCaptureText = ""
    private var lastCaptureAt = 0L
    private var lastChangeAt = 0L

    private data class ReadResult(val text: String?, val allowed: Boolean, val msg: String)

    override fun onServiceConnected() {
        super.onServiceConnected()
        ClipAccess.markService(true, this)
        runCatching {
            serviceInfo = serviceInfo?.apply {
                eventTypes = AccessibilityEvent.TYPES_ALL_MASK
                flags = flags or
                    AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                notificationTimeout = 100
            }
        }
        ensureClipboardListener()
        lastSeen = readClip("بداية الخدمة", log = false).text?.trim().orEmpty()
        ClipAccess.recordDiag(this, "SERVICE_CONNECTED", lastPkg, "الخدمة اتوصلت ✓")
    }

    private fun ensureClipboardListener() {
        try {
            val cm = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager) ?: return
            clipManager = cm
            if (clipListener == null) {
                val l = ClipboardManager.OnPrimaryClipChangedListener { onClipChanged() }
                clipListener = l
                cm.addPrimaryClipChangedListener(l)
            }
        } catch (t: Throwable) {
            ClipAccess.recordDiag(this, "LISTENER_ERROR", lastPkg, "تعذر مستمع الحافظة: " + t.javaClass.simpleName)
        }
    }

    /** ٥٫٤٣: تغيّر الحافظة من النظام — أول طريق: نقرا اللي اتنسخ ونحفظه فورًا. */
    private fun onClipChanged() {
        if (!ClipPrefs.instantAccess(this)) return
        lastChangeAt = System.currentTimeMillis()
        val r = readClip("تغيّر الحافظة (نظام)", log = true)
        val t = r.text?.trim().orEmpty()
        if (t.isNotEmpty()) {
            if (t != lastSeen) capture(t)
            else ClipAccess.recordDiag(this, "تغيّر الحافظة", lastPkg, "قراءة ✓ — نفس النص المحفوظ")
        }
    }

    private fun readClip(tag: String, log: Boolean): ReadResult {
        return try {
            val cm = clipManager
                ?: (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager).also { clipManager = it }
            val clip = cm?.primaryClip
            if (clip == null || clip.itemCount <= 0) {
                if (log) ClipAccess.recordDiag(this, tag, lastPkg, "قراءة ✓ — الحافظة فاضية")
                ReadResult(null, true, "فاضية")
            } else {
                val t = clip.getItemAt(0).coerceToText(this)?.toString()?.trim().orEmpty()
                if (log) {
                    ClipAccess.recordDiag(
                        this, tag, lastPkg,
                        if (t.isEmpty()) "قراءة ✓ — مفيش نص"
                        else "قراءة ✓: " + t.take(48).replace("\n", " ")
                    )
                }
                ReadResult(if (t.isEmpty()) null else t, true, "تمام")
            }
        } catch (se: SecurityException) {
            if (log) ClipAccess.recordDiag(this, tag, lastPkg, "خطأ: SecurityException — القراءة ممنوعة")
            ReadResult(null, false, "SecurityException")
        } catch (t: Throwable) {
            if (log) ClipAccess.recordDiag(this, tag, lastPkg, "خطأ: " + t.javaClass.simpleName)
            ReadResult(null, false, t.javaClass.simpleName)
        }
    }

    private fun eventName(type: Int): String = when (type) {
        AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> "TEXT_SELECTION_CHANGED"
        AccessibilityEvent.TYPE_VIEW_CLICKED -> "VIEW_CLICKED"
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "TEXT_CHANGED"
        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "WINDOW_STATE_CHANGED"
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> "WINDOW_CONTENT_CHANGED"
        AccessibilityEvent.TYPE_VIEW_FOCUSED -> "VIEW_FOCUSED"
        else -> "EVENT_" + type
    }

    private fun eventText(e: AccessibilityEvent): String {
        return runCatching {
            val list = e.text
            if (list != null && list.isNotEmpty()) {
                list.joinToString("\n") { it?.toString().orEmpty() }.trim()
            } else ""
        }.getOrDefault("")
    }

    /** ٥٫٤٤: النص الكامل من الحدث وإلا من الـnode المصدر (لو الحدث نصه فاضي). */
    private fun eventFullText(e: AccessibilityEvent): String {
        val t = eventText(e)
        if (t.isNotEmpty()) return t
        return runCatching { e.source?.text?.toString().orEmpty().trim() }.getOrDefault("")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        try {
            if (!ClipPrefs.instantAccess(this)) return
            val now = System.currentTimeMillis()
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty()) lastPkg = pkg
            when (event.eventType) {
                AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> handleSelection(event, now)
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> handleTextChanged(event, now)
                AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                    val t = eventFullText(event)
                    if (t.isNotEmpty()) {
                        lastFocusedText = t
                        ClipAccess.recordDiag(this, "تركيز", pkg, "نص: " + t.take(40).replace("\n", " "))
                    }
                }
                AccessibilityEvent.TYPE_VIEW_CLICKED -> handleClick(event)
            }
            // ٥٫٤٤: قراءة الحافظة من غير أي شرط تركيز/فلتر تطبيق — طريق إضافي بس (مش الأساس) لأن أندرويد ١٠+ ممكن يمنعها في الخلفية
            if (now - lastPollAt >= 300L) {
                lastPollAt = now
                val r = readClip("فحص حافظة", log = false)
                val t = r.text?.trim().orEmpty()
                if (t.isNotEmpty() && t != lastSeen) {
                    ClipAccess.recordDiag(
                        this, "فحص بعد " + eventName(event.eventType), pkg,
                        "قراءة ✓: " + t.take(48).replace("\n", " ")
                    )
                    capture(t)
                } else if (!r.allowed && now - lastChangeAt > 800L) {
                    ClipAccess.recordDiag(this, "فحص بعد " + eventName(event.eventType), pkg, r.msg)
                }
            }
        } catch (t: Throwable) {
        }
    }

    /**
     * ٥٫٤٧: شيلنا الحفظ من التحديد خلاص — المستخدم كان بيحدد نص أو «تحديد الكل» أو يحذف
     * فيتسجل في الحافظة من غير ما يعمل نسخ. دلوقتي الحفظ بس من تغيّر الحافظة الحقيقي
     * (المستمع فوق + فحص الحافظة)، والتحديد بيتسجّل في التشخيص للعلم بس.
     */
    private fun handleSelection(e: AccessibilityEvent, now: Long) {
        if (e.isPassword) return
        val full = eventFullText(e)
        if (full.isNotEmpty()) lastFocusedText = full
        val from = e.fromIndex
        val to = e.toIndex
        if (from >= 0 && to >= 0 && from != to && full.isNotEmpty()) {
            ClipAccess.recordDiag(this, "تحديد نص (بدون حفظ)", lastPkg, "التحديد لوحده مش بيتسجل ✓")
        }
    }

    /** ٥٫٤٤: نص اتغير — نسجّله في التشخيص بالـpackage والنص؛ لو فيه تحديد بنمسكه زي التحديد العادي. */
    private fun handleTextChanged(e: AccessibilityEvent, now: Long) {
        if (e.isPassword) return
        val full = eventFullText(e)
        if (full.isNotEmpty()) {
            lastFocusedText = full
            ClipAccess.recordDiag(this, "نص اتغير", lastPkg, "نص: " + full.take(40).replace("\n", " "))
        }
    }

    /** دوس «نسخ / نسخ الكل / Copy / نسخ النص»: نقرا الحافظة الحقيقية بعد لحظة ونحفظ اللي اتغير بس. */
    private fun handleClick(e: AccessibilityEvent) {
        val label = (eventText(e) + " " + (e.contentDescription?.toString().orEmpty())).lowercase()
        if (!label.contains("نسخ") && !label.contains("copy")) return
        ClipAccess.recordDiag(this, "دوس نسخ", lastPkg, "نص الزرار: " + label.take(30))
        handler.postDelayed({
            try {
                if (!ClipPrefs.instantAccess(this)) return@postDelayed
                val r = readClip("بعد دوس نسخ", log = true)
                val c = r.text?.trim().orEmpty()
                if (c.isNotEmpty() && c != lastSeen) capture(c)
            } catch (_: Throwable) {
            }
        }, 250L)
    }

    /** تسجيل النص فورًا + إشعار «📋 اتسجل» (مع «حفظ» و«تراجع»). */
    private fun capture(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val now = System.currentTimeMillis()
        val sp = getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        val selfCopy = sp.getString("clip_self_copy", "") ?: ""
        val selfAt = sp.getLong("clip_self_copy_at", 0L)
        if (text == selfCopy && now - selfAt in 0L..5000L) {
            lastSeen = text
            return
        }
        if (text == lastCaptureText && now - lastCaptureAt in 0L..60_000L) return
        lastCaptureText = text
        lastCaptureAt = now
        lastSeen = text
        val res = ClipStore.addChecked(this, text)
        val e = res.entry
        if (e == null) {
            if (res.duplicate) {
                ClipAccess.recordDiag(this, "مكرر", lastPkg, "النص ده محفوظ قبل كده ✓")
                runCatching { ToastCompat.show(this, "النص ده محفوظ قبل كده ✓") }
            }
            return
        }
        ClipAccess.setLastCaptured(this, text)
        ClipAccess.recordDiag(this, "اتسجل نص", lastPkg, "✓ " + text.take(48).replace("\n", " "))
        ClipNotif.showSaved(this, e)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        runCatching {
            clipListener?.let { owner -> clipManager?.removePrimaryClipChangedListener(owner) }
        }
        clipListener = null
        handler.removeCallbacksAndMessages(null)
        ClipAccess.markService(false, this)
        super.onDestroy()
    }
}

/** ٥٫٤١: إشعار «📋 اتسجل في حافظة النصوص» مع «تراجع» و«حفظ». */
object ClipNotif {

    const val CHANNEL = "clip_saved_v541"
    const val ID = 9184
    const val ACTION_UNDO = "com.daftari.app.CLIP_UNDO"
    const val ACTION_KEEP = "com.daftari.app.CLIP_KEEP"
    const val EXTRA_ID = "clip_id"

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun ensureChannel(ctx: Context) {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL) != null) return
            val ch = NotificationChannel(
                CHANNEL,
                "حافظة النصوص — حفظ فوري",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "إشعار لما نص يتسجل تلقائيًا في حافظة النصوص (حفظ تلقائي فوري)"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    fun showSaved(ctx: Context, e: ClipEntry) {
        runCatching {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val open = PendingIntent.getActivity(
                ctx,
                9184,
                Intent(ctx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                    putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
                },
                flags()
            )
            val undo = PendingIntent.getBroadcast(
                ctx,
                9185,
                Intent(ctx, ClipNotifReceiver::class.java)
                    .setAction(ACTION_UNDO)
                    .putExtra(EXTRA_ID, e.id),
                flags()
            )
            val keep = PendingIntent.getBroadcast(
                ctx,
                9186,
                Intent(ctx, ClipNotifReceiver::class.java).setAction(ACTION_KEEP),
                flags()
            )
            val preview = e.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty().take(80)
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("📋 اتسجل في حافظة النصوص")
                .setContentText(preview)
                .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(open)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "تراجع", undo)
                .addAction(android.R.drawable.ic_menu_save, "حفظ", keep)
                .build()
            nm.notify(ID, n)
        }
    }

    fun cancel(ctx: Context) {
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(ID)
        }
    }
}

/** ٥٫٤١: أزرار إشعار «اتسجل في حافظة النصوص» — «تراجع» بيشيل النص، و«حفظ» بيقفله ويسيبه. */
class ClipNotifReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action == ClipNotif.ACTION_UNDO) {
                val id = intent.getStringExtra(ClipNotif.EXTRA_ID)
                if (!id.isNullOrBlank()) ClipStore.delete(context, id)
            }
            ClipNotif.cancel(context)
        } catch (e: Exception) {
        }
    }
}

/** ٥٫٤١: شاشة تعليمات تفعيل «الحفظ التلقائي الفوري (إمكانية الوصول)». */
@Composable
fun ClipAccessHelpDialog(onDismiss: () -> Unit) {

    val context = LocalContext.current
    val running = ClipPrefs.instantAccess(context) && ClipAccess.enabled(context)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚡ الحفظ التلقائي الفوري (إمكانية الوصول)") },
        text = {
            Column {
                Text(
                    if (running) "الحالة: الخدمة مفعّلة ✓ — أي نص تنسخه في أي تطبيق بيتسجل على طول."
                    else "الحالة: الخدمة غير مفعّلة (اختياري). من غيرها كل حاجة شغالة عادي — الحفظ بيحصل أول ما تفتح دفتري أو الفقاعة.",
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "خطوات التفعيل:\n" +
                        "1. دوس «Open accessibility settings» تحت — بتفتح Settings → Accessibility.\n" +
                        "2. دوّر على «دفتري» → «حفظ تلقائي فوري — حافظة النصوص» ودوس عليه.\n" +
                        "3. شغّل المفتاح (On) ووافق على الرسالة.\n" +
                        "4. ارجع لدفتري — وشغّل كمان «حفظ تلقائي فوري (إمكانية الوصول)» من الإعدادات ← حافظة النصوص.\n\n" +
                        "بعد كده: أي نص تنسخه في أي تطبيق يتسجّل فورًا من تغيّر الحافظة الحقيقي، ويجيلك إشعار «📋 اتسجل في حافظة النصوص» فيه زرّين: «حفظ» و«تراجع» (يشيل الحفظ). تحديد النص لوحده أو تحديد الكل أو الحذف مش بيتسجّلوا — الحفظ للنسخ الحقيقي بس.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                ClipAccess.openSettings(context)
            }) { Text("Open accessibility settings") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        }
    )
}


/** ٥٫٤٣: شاشة «تشخيص الحافظة» — آخر ١٠ أحداث + حالة الخدمة + آخر نص اتسجل + «نسخ تجريبي». */
@Composable
fun ClipDiagDialog(onDismiss: () -> Unit) {

    val context = LocalContext.current
    var events by remember { mutableStateOf(ClipAccess.diag(context)) }
    var lastCaptured by remember { mutableStateOf(ClipAccess.lastCaptured(context)) }
    var enabled by remember { mutableStateOf(ClipAccess.enabled(context)) }
    var connected by remember { mutableStateOf(ClipAccess.serviceConnected(context)) }
    var lastTest by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            events = ClipAccess.diag(context)
            lastCaptured = ClipAccess.lastCaptured(context)
            enabled = ClipAccess.enabled(context)
            connected = ClipAccess.serviceConnected(context)
            delay(600)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ⓘ تشخيص الحافظة") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val alive = enabled && connected
                Text(
                    when {
                        alive -> "🟢 الخدمة مفعّلة ومتصلة ✓"
                        enabled -> "🟠 الخدمة مفعّلة بس مش متصلة — جرّب «إعادة تشغيل الخدمة»"
                        else -> "🔴 الخدمة غير مفعّلة — شغّلها من إعدادات إمكانية الوصول"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (alive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "آخر نص اتسجل: " + (if (lastCaptured.isBlank()) "— لسه مفيش" else lastCaptured.take(80)),
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(4.dp))
                val storedCount = remember { ClipStore.load(context).size }
                Text(
                    "عدد النصوص المحفوظة: $storedCount",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val rnd = "اختبار الحافظة " + (100000 + (Math.random() * 899999).toInt())
                        ClipStore.copyForTest(context, rnd)
                        lastTest = rnd
                        ToastCompat.show(context, "اتنسخ: $rnd — شوف لو اتسجل تحت")
                    }) { Text("📋 نسخ تجريبي") }
                    TextButton(onClick = {
                        ClipAccess.clearDiag(context)
                        events = emptyList()
                        lastCaptured = ""
                    }) { Text("🗑 مسح السجل") }
                }
                if (lastTest.isNotEmpty()) {
                    Text(
                        "آخر اختبار: «$lastTest» — لو ظهر في «آخر نص اتسجل» فوق تبقى الخدمة شغالة.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("آخر ${events.size} أحداث (الأحدث فوق):", style = MaterialTheme.typography.labelMedium)
                if (events.isEmpty()) {
                    Text(
                        "لسه مفيش أحداث — شغّل الخدمة من إعدادات إمكانية الوصول وارجع هنا.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                for (ev in events) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "• ${Tools.stamp(ev.time)} • ${ev.type}" +
                            (if (ev.pkg.isNotBlank()) " • ${ev.pkg}" else "") +
                            "\n   ${ev.read}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "«نسخ تجريبي» بينسخ نص عشوائي للحافظة — لو الخدمة مفعّلة ومتصلة المفروض يظهر في آخر نص اتسجل خلال ثانية، ولو منفعش يبان في الأحداث فوق إن القراءة رمت خطأ.",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        }
    )
}
