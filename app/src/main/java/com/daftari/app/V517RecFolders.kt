package com.daftari.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * ٥٫١٧: فولدرات التسجيلات — الفولدر الافتراضي من الإعدادات، آخر ٣ فولدرات
 * استخدمتها كأزرار سريعة، ونقل أي تسجيل لفولدر أو لـ«بدون فولدر».
 * نفس أسماء مجلدات الملاحظات.
 */
object RecFolders {

    private fun settingsSp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    private fun recSp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_recordings", Context.MODE_PRIVATE)

    /** الفولدر الافتراضي للتسجيل (فاضي = بدون فولدر). */
    fun defaultFolder(ctx: Context): String =
        settingsSp(ctx).getString("rec_folder_default", "") ?: ""

    /** آخر ٣ فولدرات استخدمتها للتسجيل (الأحدث الأول). */
    fun recent(ctx: Context): List<String> {
        val raw = recSp(ctx).getString("folder_recent", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(3)
    }

    fun pushRecent(ctx: Context, folder: String) {
        val f = folder.trim()
        if (f.isEmpty()) return
        val cur = recent(ctx).toMutableList()
        cur.remove(f)
        cur.add(0, f)
        recSp(ctx).edit().putString("folder_recent", cur.take(3).joinToString("|")).apply()
    }

    private fun readMeta(ctx: Context): JSONObject {
        val raw = recSp(ctx).getString("meta", "{}") ?: "{}"
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            JSONObject()
        }
    }

    fun folderOf(ctx: Context, fileName: String): String =
        readMeta(ctx).optJSONObject(fileName)?.optString("folder", "") ?: ""

    /** نقل تسجيل لفولدر (فاضي = من غير فولدر). */
    fun setFolder(ctx: Context, file: File, folder: String) {
        val name = folder.trim()
        val meta = readMeta(ctx)
        val rec = meta.optJSONObject(file.name) ?: JSONObject()
        rec.put("name", rec.optString("name", ""))
        rec.put("notes", rec.optString("notes", ""))
        rec.put("trashed", rec.optLong("trashed", 0L))
        rec.put("text", rec.optString("text", ""))
        rec.put("folder", name)
        meta.put(file.name, rec)
        recSp(ctx).edit().putString("meta", meta.toString()).apply()
        if (name.isNotEmpty()) {
            pushRecent(ctx, name)
            runCatching { SmartSuggest.recordRec(ctx, name) }
        }
    }

    /** ٥٫٣٣: فولدرات جديدة فاضية اتضافت من شاشة المسجّل (اسمها محفوظ لوحده). */
    fun extraFolders(ctx: Context): List<String> =
        (recSp(ctx).getString("folder_extra", "") ?: "")
            .split("|").map { it.trim() }.filter { it.isNotEmpty() }

    fun createFolder(ctx: Context, folder: String) {
        val f = folder.trim()
        if (f.isEmpty()) return
        val list = extraFolders(ctx).toMutableList()
        if (!list.contains(f)) list.add(f)
        recSp(ctx).edit().putString("folder_extra", list.joinToString("|")).apply()
    }

    /** كل الفولدرات المتاحة: مجلدات الملاحظات + فولدرات التسجيلات. */
    fun allFolders(ctx: Context): List<String> {
        val set = LinkedHashSet<String>()
        runCatching { Documents.folders(Documents.list(ctx)) }.getOrNull()?.let { set.addAll(it) }
        val meta = readMeta(ctx)
        val keys = meta.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val f = meta.optJSONObject(k)?.optString("folder", "")?.trim() ?: ""
            if (f.isNotEmpty()) set.add(f)
        }
        set.addAll(recent(ctx))
        set.addAll(extraFolders(ctx))
        val d = defaultFolder(ctx)
        if (d.isNotEmpty()) set.add(d)
        return set.sortedBy { ArText.norm(it) }
    }

    /** بعد ما التسجيل يخلص: يحطّه في الفولدر المطلوب أو الافتراضي. */
    fun finish(ctx: Context, file: File, folderOverride: String?) {
        val folder = (folderOverride ?: defaultFolder(ctx)).trim()
        setFolder(ctx, file, folder)
    }
}

/** شاشة صغيرة لاختيار فولدر التسجيل الجاي (من الضغطة المطوّلة على فقاعة المايك). */
class RecFolderPickActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                RecFolderPickDialog(onClose = { finish() })
            }
        }
    }
}

@Composable
private fun RecFolderPickDialog(onClose: () -> Unit) {

    val context = LocalContext.current
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(Unit) {
        folders = withContext(Dispatchers.IO) { RecFolders.allFolders(context) }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("فولدر التسجيل الجاي") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "التسجيل الجاي بس هيروح الفولدر اللي تختاره، وبعدها يرجع للافتراضي.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        RecorderHub.pendingFolder = ""
                        ToastCompat.show(context, "التسجيل الجاي: بدون فولدر")
                        onClose()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("بدون فولدر") }
                for (f in folders) {
                    TextButton(
                        onClick = {
                            RecorderHub.pendingFolder = f
                            ToastCompat.show(context, "التسجيل الجاي في فولدر: $f")
                            onClose()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("📁 $f") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text("إغلاق") }
        }
    )
}

/** ٥٫٣٤: نقل تسجيل محفوظ لفولدر (اختيار موجود أو إنشاء جديد) — من شريط «أضف لفولدر» بعد التسجيل. */
class RecFolderMoveActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent?.getStringExtra(EXTRA_FILE) ?: ""
        val file = File(path)
        if (path.isBlank() || !file.exists()) {
            finish()
            return
        }
        setContent {
            MaterialTheme {
                RecFolderMoveDialog(file = file, onClose = { finish() })
            }
        }
    }

    companion object {
        const val EXTRA_FILE = "file"
    }
}

@Composable
private fun RecFolderMoveDialog(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var newName by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        folders = withContext(Dispatchers.IO) { RecFolders.allFolders(context) }
    }
    fun move(f: String) {
        RecFolders.setFolder(context, file, f)
        ToastCompat.show(context, if (f.isBlank()) "بقى من غير فولدر" else "اتنقل لفولدر: $f")
        onClose()
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("أضف «${file.nameWithoutExtension}» لفولدر") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                TextButton(onClick = { move("") }, modifier = Modifier.fillMaxWidth()) { Text("بدون فولدر") }
                for (f in folders) {
                    TextButton(onClick = { move(f) }, modifier = Modifier.fillMaxWidth()) { Text("📁 $f") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(40) },
                    label = { Text("فولدر جديد") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = {
                        val n = newName.trim()
                        if (n.isEmpty()) {
                            ToastCompat.show(context, "اكتب اسم الفولدر الأول", true)
                        } else {
                            RecFolders.createFolder(context, n)
                            move(n)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("➕ إنشاء فولدر ونقل") }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text("إغلاق") }
        }
    )
}
