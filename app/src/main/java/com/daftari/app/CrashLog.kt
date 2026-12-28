package com.daftari.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * سجل الانهيارات: يمسك أي استثناء غير متوقع، يكتبه في ملف crash-log.txt جو ملفات
 * التطبيق (آخر ٥ انهيارات بس)، وبعدين يعرض آخر انهيار أول ما التطبيق يفتح تاني،
 * مع زرار «نسخ التقرير» وزرار «إرسال على واتساب». مفيش أي رسالة لو مفيش انهيار.
 *
 * كل حاجة هنا ملفوفة بـ runCatching عشان السجل نفسه ما يبقاش سبب انهيار.
 */
object CrashLog {

    private const val FILE = "crash-log.txt"
    private const val MAX_CRASHES = 5
    private const val PREFS = "daftari_crash"
    private const val KEY_SHOWN = "shown"
    private const val MARK = "===== انهيار ====="

    @Volatile
    private var installed = false

    /** اسم الشاشة اللي بتترسم دلوقتي — بيدخل في التقرير عشان نعرف فين الانهيار. */
    @Volatile
    var currentScreen: String? = null

    /**
     * بيتنده من DaftariApp بعد ما يركّب المعالج بنفسه بمكالمة مباشرة
     * (Thread.setDefaultUncaughtExceptionHandler) — بيقفل الباب على تركيب نسخة تانية
     * من الشاشات، فما يتكتبش نفس الانهيار مرتين.
     */
    fun markInstalled() {
        installed = true
    }

    /** يثبّت معالج الاستثناءات الافتراضي. بيتنده مرة واحدة، وتكراره مش بيعمل حاجة. */
    fun install(ctx: Context?) {
        if (installed) return
        installed = true
        val app = ctx?.applicationContext ?: return
        try {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                val screen = currentScreen
                val where = if (screen == null) "انهيار غير متوقع" else "انهيار في شاشة: " + screen
                runCatching { record(app, error, where) }
                if (previous != null) {
                    runCatching { previous.uncaughtException(thread, error) }
                }
            }
        } catch (e: Throwable) {
        }
    }

    /** يكتب انهيار في السجل، ويسيب آخر MAX_CRASHES بس. */
    fun record(ctx: Context?, error: Throwable?, where: String) {
        if (error == null) return
        val base = ctx?.applicationContext ?: return
        val text = build(error, where)
        runCatching {
            val file = File(base.filesDir, FILE)
            val old = if (file.exists()) file.readText() else ""
            val blocks = ArrayList<String>()
            if (old.isNotBlank()) {
                old.split(MARK).forEach { part ->
                    val clean = part.trim()
                    if (clean.isNotEmpty()) blocks.add(clean)
                }
            }
            blocks.add(text.trim())
            while (blocks.size > MAX_CRASHES) blocks.removeAt(0)
            file.writeText(MARK + "\n" + blocks.joinToString("\n" + MARK + "\n"))
        }
    }

    /** آخر انهيار لسه ما اتعرضش للمستخدم، أو null لو مفيش. */
    fun takePending(ctx: Context?): String? {
        val base = ctx?.applicationContext ?: return null
        return runCatching {
            val file = File(base.filesDir, FILE)
            if (!file.exists()) return@runCatching null
            val blocks = ArrayList<String>()
            file.readText().split(MARK).forEach { part ->
                val clean = part.trim()
                if (clean.isNotEmpty()) blocks.add(clean)
            }
            val last = blocks.lastOrNull() ?: return@runCatching null
            if (tag(last) == shownTag(base)) return@runCatching null
            last
        }.getOrNull()
    }

    /** يتعلّم إن الانهيار ده اتشاف، فما يتعرضش تاني (انهيار جديد بيتعرض عادي). */
    fun markShown(ctx: Context?, text: String?) {
        val base = ctx?.applicationContext ?: return
        if (text == null) return
        runCatching {
            base.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_SHOWN, tag(text)).apply()
        }
    }

    fun clear(ctx: Context?) {
        val base = ctx?.applicationContext ?: return
        runCatching { File(base.filesDir, FILE).delete() }
    }

    fun copy(ctx: Context?, text: String?) {
        val base = ctx?.applicationContext ?: return
        if (text == null) return
        runCatching {
            val cm = base.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("تقرير انهيار دفتري", text))
        }
    }

    /** إرسال التقرير على واتساب بنفسه (المستخدم هو اللي يدوس إرسال). */
    fun shareWhatsapp(ctx: Context?, text: String?) {
        val base = ctx?.applicationContext ?: return
        if (text == null) return
        runCatching {
            val body = "تقرير انهيار تطبيق دفتري:\n\n" + text
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val wa = Intent(send).setPackage("com.whatsapp")
            val waBiz = Intent(send).setPackage("com.whatsapp.w4b")
            val target = when {
                wa.resolveActivity(base.packageManager) != null -> wa
                waBiz.resolveActivity(base.packageManager) != null -> waBiz
                else -> Intent.createChooser(send, "إرسال التقرير").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            base.startActivity(target)
        }
    }

    private fun build(error: Throwable, where: String): String {
        val sw = StringWriter()
        runCatching { error.printStackTrace(PrintWriter(sw)) }
        val now = runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        }.getOrDefault("")
        val device = runCatching {
            Build.MANUFACTURER + " " + Build.MODEL + " · أندرويد " + Build.VERSION.RELEASE
        }.getOrDefault("")
        val head = error.javaClass.name + ": " + (error.message ?: "")
        return now + "\n" + where + "\n" + device + "\n" + head + "\n\n" + sw.toString()
    }

    private fun tag(text: String): String = text.trim().hashCode().toString()

    private fun shownTag(ctx: Context): String = runCatching {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SHOWN, "") ?: ""
    }.getOrDefault("")
}

/**
 * كل وجهة تنقل بتتلف بيها عشان تعرف نفسها للسجل: لو حصل انهيار وإحنا جواها،
 * التقرير اللي بيظهر في المرة الجاية بيقول اسم الشاشة اللي وقعت،
 * والوجهة نفسها بتفضل محمية من ناحية المدخل (أي تبويب غير معروف بيرجع للمحرر).
 *
 * هنا كمان شاشة تحميل الموديلات بتتركّب فوق أي وجهة.
 * مفيش try/catch حوالين الـcontent لأن مترجم Compose بيرفضه.
 */
@Composable
fun SafeScreen(name: String, content: @Composable () -> Unit) {
    CrashLog.currentScreen = name
    ModelDownloadHost()
    content()
}

/** ديالوج يظهر مرة واحدة بعد فتح التطبيق لو كان قفل في المرة اللي فاتت. */
@Composable
fun CrashReportDialog(text: String, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("التطبيق كان قفل قبل كده") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(text, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                CrashLog.shareWhatsapp(context, text)
                onClose()
            }) { Text("إرسال على واتساب") }
        },
        dismissButton = {
            TextButton(onClick = {
                CrashLog.copy(context, text)
                ToastCompat.show(context, "اتنسخ التقرير")
                onClose()
            }) { Text("نسخ التقرير") }
        }
    )
}
