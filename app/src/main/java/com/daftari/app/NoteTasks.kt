package com.daftari.app

import android.content.Context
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** مهام مربوطة بالملاحظات: ملاحظة + موعد + إشعار. */
object NoteTasks {

    data class Item(
        val noteId: String,
        val title: String,
        val at: Long,
        /** ٥٫٢٣: ملاحظة قصيرة على المهمة نفسها (تتعدّل في مكانها). */
        val note: String = ""
    )

    /** ٥٫٢٣: مهمة خلصت — بتفضل في قسم «خلصت» تحت مع إمكانية الاسترجاع. */
    data class DoneItem(
        val noteId: String,
        val title: String,
        val at: Long,
        val doneAt: Long,
        val note: String = ""
    )

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_note_tasks", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<Item> {
        val raw = prefs(ctx).getString("items", "[]") ?: "[]"
        val out = ArrayList<Item>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("noteId", "")
                if (id.isBlank()) continue
                out.add(
                    Item(
                        noteId = id,
                        title = o.optString("title", ""),
                        at = o.optLong("at", 0L),
                        note = o.optString("note", "")
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out.sortedBy { it.at }
    }

    fun doneList(ctx: Context): List<DoneItem> {
        val raw = prefs(ctx).getString("done", "[]") ?: "[]"
        val out = ArrayList<DoneItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("noteId", "")
                if (id.isBlank()) continue
                out.add(
                    DoneItem(
                        noteId = id,
                        title = o.optString("title", ""),
                        at = o.optLong("at", 0L),
                        doneAt = o.optLong("doneAt", 0L),
                        note = o.optString("note", "")
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out.sortedByDescending { it.doneAt }
    }

    private fun saveAll(ctx: Context, items: List<Item>) {
        val arr = JSONArray()
        for (i in items) {
            val o = JSONObject()
            o.put("noteId", i.noteId)
            o.put("title", i.title)
            o.put("at", i.at)
            o.put("note", i.note)
            arr.put(o)
        }
        prefs(ctx).edit().putString("items", arr.toString()).apply()
    }

    private fun saveDone(ctx: Context, items: List<DoneItem>) {
        val arr = JSONArray()
        for (i in items) {
            val o = JSONObject()
            o.put("noteId", i.noteId)
            o.put("title", i.title)
            o.put("at", i.at)
            o.put("doneAt", i.doneAt)
            o.put("note", i.note)
            arr.put(o)
        }
        prefs(ctx).edit().putString("done", arr.toString()).apply()
    }

    fun forNote(ctx: Context, noteId: String): Item? = list(ctx).firstOrNull { it.noteId == noteId }

    /** بيحوّل الملاحظة لمهمة: بيتسجل في القايمة وبيتجدول له إشعار. */
    fun save(ctx: Context, noteId: String, title: String, at: Long) {
        val prev = list(ctx).firstOrNull { it.noteId == noteId }
        val items = list(ctx).filterNot { it.noteId == noteId } +
            Item(noteId, title, at, prev?.note ?: "")
        saveAll(ctx, items)
        // لو كانت في «خلصت» وبقت مهمة تاني تشيلها من هناك
        saveDone(ctx, doneList(ctx).filterNot { it.noteId == noteId })
        NoteReminders.save(ctx, noteId, title, at)
    }

    /** ٥٫٢٣: ملاحظة قصيرة على المهمة. */
    fun setNote(ctx: Context, noteId: String, note: String) {
        val clean = note.trim()
        saveAll(
            ctx,
            list(ctx).map { if (it.noteId == noteId) it.copy(note = clean) else it }
        )
        saveDone(
            ctx,
            doneList(ctx).map { if (it.noteId == noteId) it.copy(note = clean) else it }
        )
    }

    /** ٥٫٢٣: تعلّم تم ✓ — المهمة تنتقل لقسم «خلصت» تحت بدل ما تختفي. */
    fun done(ctx: Context, noteId: String) {
        val item = list(ctx).firstOrNull { it.noteId == noteId }
        val title = item?.title ?: NoteReminders.forNote(ctx, noteId)?.title ?: "مهمة"
        val at = item?.at ?: NoteReminders.forNote(ctx, noteId)?.at ?: 0L
        val note = item?.note ?: ""
        saveAll(ctx, list(ctx).filterNot { it.noteId == noteId })
        val doneList = doneList(ctx).filterNot { it.noteId == noteId } + DoneItem(
            noteId = noteId,
            title = title,
            at = at,
            doneAt = System.currentTimeMillis(),
            note = note
        )
        saveDone(ctx, doneList)
        NoteReminders.cancel(ctx, noteId)
        runCatching {
            Documents.load(ctx, noteId)?.let { Documents.save(ctx, it.copy(taskAt = 0L)) }
        }
        runCatching { V522Widgets.refreshAll(ctx) }
    }

    /** ٥٫٢٣: تراجع عن «خلصت» — المهمة ترجع مكانها، ولو موعدها لسه جاي يتجدول إشعارها تاني. */
    fun restore(ctx: Context, noteId: String) {
        val d = doneList(ctx).firstOrNull { it.noteId == noteId } ?: return
        saveDone(ctx, doneList(ctx).filterNot { it.noteId == noteId })
        val restored = Item(d.noteId, d.title, d.at, d.note)
        saveAll(ctx, list(ctx).filterNot { it.noteId == noteId } + restored)
        if (d.at > System.currentTimeMillis() + 5000) {
            NoteReminders.save(ctx, d.noteId, d.title, d.at)
        }
        runCatching {
            Documents.load(ctx, noteId)?.let { Documents.save(ctx, it.copy(taskAt = d.at)) }
        }
        runCatching { V522Widgets.refreshAll(ctx) }
    }

    /** ٥٫٢٣: مسح المهمة نهائيًا من القايمتين. */
    fun delete(ctx: Context, noteId: String) {
        saveAll(ctx, list(ctx).filterNot { it.noteId == noteId })
        saveDone(ctx, doneList(ctx).filterNot { it.noteId == noteId })
        NoteReminders.cancel(ctx, noteId)
        runCatching {
            Documents.load(ctx, noteId)?.let { Documents.save(ctx, it.copy(taskAt = 0L)) }
        }
        runCatching { V522Widgets.refreshAll(ctx) }
    }

    /** ٥٫٢٣: تأجيل مهمة من إشعار التذكير (ساعة/بكرة ٩ص) — الموعد يتغيّر ويتجدول تاني. */
    fun rescheduleIfTask(ctx: Context, noteId: String, newAt: Long) {
        val items = list(ctx)
        val item = items.firstOrNull { it.noteId == noteId } ?: return
        saveAll(ctx, items.map { if (it.noteId == noteId) it.copy(at = newAt) else it })
        runCatching {
            Documents.load(ctx, noteId)?.let { Documents.save(ctx, it.copy(taskAt = newAt)) }
        }
    }
}

/** ٥٫٢٣: قايمة المهام بشكل checklist: مربع ✓، «خلصت» تحت بالاسترجاع، 🗑 بمسح بتأكيد، و«ملاحظة» لكل مهمة. */
@Composable
fun NoteTasksScreen(onClose: () -> Unit, onOpenNote: (String) -> Unit) {

    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val items = remember(tick) { NoteTasks.list(context) }
    val doneItems = remember(tick) { NoteTasks.doneList(context) }

    var deleteOpen by remember { mutableStateOf<NoteTasks.Item?>(null) }
    var deleteDone by remember { mutableStateOf<NoteTasks.DoneItem?>(null) }
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var noteDraft by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹ رجوع") }
            Text(
                "مهامي من الملاحظات",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            Text("${items.size}", style = MaterialTheme.typography.labelMedium)
        }

        if (items.isEmpty() && doneItems.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "مفيش مهام لسه — من أي ملاحظة: «ملف» ثم «حوّلها لمهمة».",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { "open_" + it.noteId }) { item ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = false,
                                    onCheckedChange = { _ ->
                                        NoteTasks.done(context, item.noteId)
                                        tick++
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.title.ifBlank { "ملاحظة" },
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "🎯 " + Tools.stamp(item.at),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    if (item.note.isNotBlank() && editingNoteId != item.noteId) {
                                        Text(
                                            "📝 " + item.note,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                TextButton(onClick = { deleteOpen = item }) { Text("🗑") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = { onOpenNote(item.noteId) }) { Text("افتح الملاحظة") }
                                TextButton(onClick = {
                                    editingNoteId = item.noteId
                                    noteDraft = item.note
                                }) { Text("📝 ملاحظة") }
                            }
                            if (editingNoteId == item.noteId) {
                                OutlinedTextField(
                                    value = noteDraft,
                                    onValueChange = { noteDraft = it },
                                    label = { Text("ملاحظة قصيرة على المهمة") },
                                    singleLine = false,
                                    maxLines = 4,
                                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                                )
                                Row {
                                    TextButton(onClick = {
                                        NoteTasks.setNote(context, item.noteId, noteDraft)
                                        editingNoteId = null
                                        tick++
                                        ToastCompat.show(context, "الملاحظة اتحفظت")
                                    }) { Text("حفظ") }
                                    TextButton(onClick = {
                                        editingNoteId = null
                                        noteDraft = ""
                                    }) { Text("إلغاء") }
                                }
                            }
                        }
                    }
                }

                if (doneItems.isNotEmpty()) {
                    item(key = "done_header") {
                        Text(
                            "خلصت (${doneItems.size})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(doneItems, key = { "done_" + it.noteId }) { d ->
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("✓", style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(0.dp))
                                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                                        Text(
                                            d.title.ifBlank { "ملاحظة" },
                                            style = MaterialTheme.typography.bodyLarge,
                                            textDecoration = TextDecoration.LineThrough
                                        )
                                        if (d.note.isNotBlank()) {
                                            Text(
                                                "📝 " + d.note,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                    TextButton(onClick = { deleteDone = d }) { Text("🗑") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = {
                                        NoteTasks.restore(context, d.noteId)
                                        tick++
                                        ToastCompat.show(context, "المهمة رجعت")
                                    }) { Text("استرجاع") }
                                    TextButton(onClick = { onOpenNote(d.noteId) }) { Text("افتح الملاحظة") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val delOpen = deleteOpen
    if (delOpen != null) {
        AlertDialog(
            onDismissRequest = { deleteOpen = null },
            title = { Text("امسح «${delOpen.title.ifBlank { "المهمة" }}»؟") },
            text = { Text("هتتشال من قايمة المهام ومن إشعاراتها. متأكد؟") },
            confirmButton = {
                TextButton(onClick = {
                    NoteTasks.delete(context, delOpen.noteId)
                    deleteOpen = null
                    tick++
                    ToastCompat.show(context, "المهمة اتمسحت")
                }) { Text("امسح", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = null }) { Text("إلغاء") }
            }
        )
    }

    val delDone = deleteDone
    if (delDone != null) {
        AlertDialog(
            onDismissRequest = { deleteDone = null },
            title = { Text("امسح «${delDone.title.ifBlank { "المهمة" }}»؟") },
            text = { Text("الحذف نهائي ومش بيرجع. متأكد؟") },
            confirmButton = {
                TextButton(onClick = {
                    NoteTasks.delete(context, delDone.noteId)
                    deleteDone = null
                    tick++
                    ToastCompat.show(context, "المهمة اتمسحت")
                }) { Text("امسح", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteDone = null }) { Text("إلغاء") }
            }
        )
    }
}
