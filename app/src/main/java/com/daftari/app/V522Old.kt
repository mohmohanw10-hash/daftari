package com.daftari.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** ٥٫٢٢: «حاجات قديمة» — عناصر قديمة مع احتفظ / أرشف / امسح. مفيش أي حذف تلقائي. */
object OldStuff {

    data class NoteOld(val doc: Doc, val last: Long)
    data class RecOld(val item: RecItem, val last: Long)

    private const val DAY = 24L * 3600L * 1000L

    fun lastTouch(ctx: Context, d: Doc): Long =
        maxOf(d.updatedAt, d.createdAt, DocTouch.lastOpened(ctx, d.id))

    fun lastTouch(ctx: Context, r: RecItem): Long =
        maxOf(r.created, r.lastPlayed, DocTouch.lastPlayed(ctx, r.file.name))

    fun oldNotes(ctx: Context, days: Int): List<NoteOld> {
        val now = System.currentTimeMillis()
        val cutoff = now - days.toLong() * DAY
        return runCatching {
            Documents.list(ctx)
                .filter { it.keptUntil < now && lastTouch(ctx, it) < cutoff }
                .map { NoteOld(it, lastTouch(ctx, it)) }
                .sortedBy { it.last }
        }.getOrDefault(emptyList())
    }

    fun oldRecs(ctx: Context, days: Int): List<RecOld> {
        val now = System.currentTimeMillis()
        val cutoff = now - days.toLong() * DAY
        return runCatching {
            Recordings.list(ctx)
                .filter { it.keptUntil < now && lastTouch(ctx, it) < cutoff }
                .map { RecOld(it, lastTouch(ctx, it)) }
                .sortedBy { it.last }
        }.getOrDefault(emptyList())
    }

    fun totalSize(list: List<RecOld>): Long {
        var sum = 0L
        for (r in list) sum += r.item.sizeBytes
        return sum
    }

    fun archivedNotes(ctx: Context): List<Doc> =
        runCatching { Documents.listArchived(ctx) }.getOrDefault(emptyList())

    fun archivedRecs(ctx: Context): List<RecItem> =
        runCatching { Recordings.listArchived(ctx) }.getOrDefault(emptyList())

    fun keepNote(ctx: Context, id: String, months: Int) {
        Documents.setKeptUntil(ctx, id, System.currentTimeMillis() + months.toLong() * 30L * DAY)
    }

    fun keepRec(ctx: Context, fileName: String, months: Int) {
        Recordings.setArchiveKept(
            ctx,
            fileName,
            keptUntil = System.currentTimeMillis() + months.toLong() * 30L * DAY
        )
    }

    fun archiveNote(ctx: Context, id: String) = Documents.setArchived(ctx, id, true)
    fun restoreNote(ctx: Context, id: String) = Documents.setArchived(ctx, id, false)
    fun deleteNote(ctx: Context, id: String) = Documents.deleteForeverDoc(ctx, id)

    fun archiveRec(ctx: Context, fileName: String) =
        Recordings.setArchiveKept(ctx, fileName, archivedAt = System.currentTimeMillis())

    fun restoreRec(ctx: Context, fileName: String) =
        Recordings.setArchiveKept(ctx, fileName, archivedAt = 0L)

    fun deleteRec(ctx: Context, item: RecItem) = Recordings.deleteForever(ctx, item)
}

/** تنبيه اختياري لفتح «حاجات قديمة» (كل شهر / كل ٣ شهور / مقفول). */
object OldStuffReminder {

    const val WORK = "v522_old_stuff_reminder"
    const val CHANNEL = "old_stuff_v522"
    const val NOTIF_ID = 9455

    private fun period(ctx: Context): String =
        runCatching { Settings(ctx).oldReminderPeriod }.getOrDefault("off")

    private fun nextDelayMs(period: String): Long =
        (if (period == "3months") 90L else 30L) * 24L * 3600L * 1000L

    fun sync(ctx: Context) {
        runCatching {
            val p = period(ctx)
            val wm = WorkManager.getInstance(ctx.applicationContext)
            if (p == "off") {
                wm.cancelUniqueWork(WORK)
                return
            }
            val req = OneTimeWorkRequestBuilder<OldStuffWorker>()
                .setInitialDelay(nextDelayMs(p), TimeUnit.MILLISECONDS)
                .build()
            wm.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
        }
    }

    fun show(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(
                    CHANNEL,
                    "حاجات قديمة",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "تنبيه اختياري لفتح شاشة حاجات قديمة"
                }
                nm.createNotificationChannel(ch)
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val pi = android.app.PendingIntent.getActivity(
                ctx,
                9456,
                android.content.Intent(ctx, MainActivity::class.java).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                    putExtra(MainActivity.EXTRA_SUBTAB, "oldstuff")
                },
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentTitle("حاجات قديمة")
                .setContentText("عندك حاجات قديمة — افتحها وشوف تحتفظ بيها أو تأرشفها أو تمسحها")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
            nm.notify(NOTIF_ID, n)
        } catch (e: Exception) {
        }
    }
}

class OldStuffWorker(app: Context, params: WorkerParameters) : Worker(app, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        try {
            if (Settings(ctx).oldReminderPeriod != "off") OldStuffReminder.show(ctx)
        } catch (e: Exception) {
        }
        OldStuffReminder.sync(ctx)
        return Result.success()
    }
}

private data class OldLoad(
    val notes: List<OldStuff.NoteOld>,
    val recs: List<OldStuff.RecOld>,
    val archNotes: List<Doc>,
    val archRecs: List<RecItem>
)

/** ٥٫٢٢: شاشة «حاجات قديمة». */
@Composable
fun OldStuffPane(onClose: () -> Unit, onOpenNote: (String) -> Unit) {
    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var showArchived by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf<List<OldStuff.NoteOld>>(emptyList()) }
    var recs by remember { mutableStateOf<List<OldStuff.RecOld>>(emptyList()) }
    var archNotes by remember { mutableStateOf<List<Doc>>(emptyList()) }
    var archRecs by remember { mutableStateOf<List<RecItem>>(emptyList()) }

    var keepNoteTarget by remember { mutableStateOf<Doc?>(null) }
    var keepRecTarget by remember { mutableStateOf<RecItem?>(null) }
    var deleteNoteTarget by remember { mutableStateOf<Doc?>(null) }
    var deleteRecTarget by remember { mutableStateOf<RecItem?>(null) }
    var confirmBatch by remember { mutableStateOf(false) }

    LaunchedEffect(tick, settings.oldDays) {
        val days = settings.oldDays
        val r = withContext(Dispatchers.IO) {
            runCatching {
                OldLoad(
                    OldStuff.oldNotes(context, days),
                    OldStuff.oldRecs(context, days),
                    OldStuff.archivedNotes(context),
                    OldStuff.archivedRecs(context)
                )
            }.getOrNull()
        }
        if (r != null) {
            notes = r.notes
            recs = r.recs
            archNotes = r.archNotes
            archRecs = r.archRecs
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("◀ رجوع") }
            Text(
                "حاجات قديمة",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                showArchived = !showArchived
                tick++
            }) { Text(if (showArchived) "القديمة" else "المؤرشف") }
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                "قديم = ملاحظة أو تسجيل مش اتفتح ولا اتغير من ${settings.oldDays} يوم. " +
                    "«احتفظ» يخبيها من القايمة دي للمدة اللي تختارها، «أرشف» يشيلها من القوايم الأساسية ويحتفظ بيها، " +
                    "و«امسح» بيحتاج تأكيد منك. مفيش أي حذف تلقائي.",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.height(8.dp))

            if (showArchived) {
                Text("الملاحظات المؤرشفة (${archNotes.size})", style = MaterialTheme.typography.titleSmall)
                if (archNotes.isEmpty()) {
                    Text("مفيش ملاحظات مؤرشفة", style = MaterialTheme.typography.labelSmall)
                }
                for (d in archNotes) {
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(d.displayTitle, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "مؤرشفة • " + Tools.stamp(d.updatedAt),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { OldStuff.restoreNote(context, d.id) }
                                    tick++
                                }
                            }) { Text("استرجاع") }
                            TextButton(onClick = { deleteNoteTarget = d }) {
                                Text("امسح", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("التسجيلات المؤرشفة (${archRecs.size})", style = MaterialTheme.typography.titleSmall)
                if (archRecs.isEmpty()) {
                    Text("مفيش تسجيلات مؤرشفة", style = MaterialTheme.typography.labelSmall)
                }
                for (r in archRecs) {
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Tools.size(r.sizeBytes) + " • " + Tools.stamp(r.created),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { OldStuff.restoreRec(context, r.file.name) }
                                    tick++
                                }
                            }) { Text("استرجاع") }
                            TextButton(onClick = { deleteRecTarget = r }) {
                                Text("امسح", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(30.dp))
            } else {
                Text(
                    "الملاحظات القديمة (${notes.size}) والتسجيلات القديمة (${recs.size}) — حجم التسجيلات: " +
                        Tools.size(OldStuff.totalSize(recs)),
                    style = MaterialTheme.typography.labelMedium
                )
                if (notes.isNotEmpty() || recs.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { confirmBatch = true }) {
                            Text("امسح كل القديم (${notes.size + recs.size})", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))

                if (notes.isEmpty() && recs.isEmpty()) {
                    Text(
                        "مفيش حاجات قديمة دلوقتي — كل حاجة حديثة.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                for (n in notes) {
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                n.doc.displayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.clickable { onOpenNote(n.doc.id) }
                            )
                            Text(
                                "آخر فتح/تعديل: " + Tools.stamp(n.last),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { keepNoteTarget = n.doc }) { Text("احتفظ") }
                                TextButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { OldStuff.archiveNote(context, n.doc.id) }
                                        toastArchived(context)
                                        tick++
                                    }
                                }) { Text("أرشف") }
                                TextButton(onClick = { deleteNoteTarget = n.doc }) {
                                    Text("امسح", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                for (r in recs) {
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(r.item.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                Tools.size(r.item.sizeBytes) + " • آخر فتح/تعديل: " + Tools.stamp(r.last),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { keepRecTarget = r.item }) { Text("احتفظ") }
                                TextButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { OldStuff.archiveRec(context, r.item.file.name) }
                                        toastArchived(context)
                                        tick++
                                    }
                                }) { Text("أرشف") }
                                TextButton(onClick = { deleteRecTarget = r.item }) {
                                    Text("امسح", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }

    // --------------------------------------------------- حوارات
    val keepNote = keepNoteTarget
    if (keepNote != null) {
        KeepDialog(
            title = "احتفظ بـ«${keepNote.displayTitle}» للمدة دي",
            defaultMonths = settings.oldKeepMonths,
            onDismiss = { keepNoteTarget = null },
            onPick = { months ->
                keepNoteTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) { OldStuff.keepNote(context, keepNote.id, months) }
                    ToastCompat.show(context, "اتحفظت بعيد عن القايمة للمدة المختارة")
                    tick++
                }
            }
        )
    }

    val keepRec = keepRecTarget
    if (keepRec != null) {
        KeepDialog(
            title = "احتفظ بـ«${keepRec.name}» للمدة دي",
            defaultMonths = settings.oldKeepMonths,
            onDismiss = { keepRecTarget = null },
            onPick = { months ->
                keepRecTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) { OldStuff.keepRec(context, keepRec.file.name, months) }
                    ToastCompat.show(context, "اتحفظ بعيد عن القايمة للمدة المختارة")
                    tick++
                }
            }
        )
    }

    val delNote = deleteNoteTarget
    if (delNote != null) {
        AlertDialog(
            onDismissRequest = { deleteNoteTarget = null },
            title = { Text("امسح «${delNote.displayTitle}» نهائيًا؟") },
            text = { Text("الحذف نهائي ومش بيرجع. متأكد؟") },
            confirmButton = {
                TextButton(onClick = {
                    deleteNoteTarget = null
                    scope.launch {
                        withContext(Dispatchers.IO) { OldStuff.deleteNote(context, delNote.id) }
                        ToastCompat.show(context, "اتمسحت")
                        tick++
                    }
                }) { Text("امسح", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteNoteTarget = null }) { Text("إلغاء") }
            }
        )
    }

    val delRec = deleteRecTarget
    if (delRec != null) {
        AlertDialog(
            onDismissRequest = { deleteRecTarget = null },
            title = { Text("امسح «${delRec.name}» نهائيًا؟") },
            text = { Text("حجمه " + Tools.size(delRec.sizeBytes) + " — الحذف نهائي ومش بيرجع. متأكد؟") },
            confirmButton = {
                TextButton(onClick = {
                    deleteRecTarget = null
                    scope.launch {
                        withContext(Dispatchers.IO) { OldStuff.deleteRec(context, delRec) }
                        ToastCompat.show(context, "اتمسح")
                        tick++
                    }
                }) { Text("امسح", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteRecTarget = null }) { Text("إلغاء") }
            }
        )
    }

    if (confirmBatch) {
        val count = notes.size + recs.size
        AlertDialog(
            onDismissRequest = { confirmBatch = false },
            title = { Text("امسح $count حاجة قديمة نهائيًا؟") },
            text = {
                Text(
                    "هيتمسح ${notes.size} ملاحظة و${recs.size} تسجيل نهائيًا ومش بيرجعوا. متأكد؟"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBatch = false
                    val nList = notes
                    val rList = recs
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                for (n in nList) OldStuff.deleteNote(context, n.doc.id)
                                for (r in rList) OldStuff.deleteRec(context, r.item)
                            }
                        }
                        ToastCompat.show(context, "اتمسح $count عنصر")
                        tick++
                    }
                }) { Text("امسح الكل", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatch = false }) { Text("إلغاء") }
            }
        )
    }
}

private fun toastArchived(ctx: Context) {
    ToastCompat.show(ctx, "اتأرشف — موجود في «المؤرشف» وتقدر ترجّعه")
}

@Composable
private fun KeepDialog(
    title: String,
    defaultMonths: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("تختار مدة الاحتفاظ:", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1 to "شهر", 3 to "٣ شهور", 6 to "٦ شهور", 12 to "سنة").forEach { pair ->
                        TextButton(onClick = { onPick(pair.first) }) {
                            Text(if (pair.first == defaultMonths) "✓ " + pair.second else pair.second)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
