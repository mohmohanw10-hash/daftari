package com.daftari.app

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * نسخة احتياطية شاملة: كل الملاحظات + الصور + التسجيلات + ملفات PDF + الإعدادات
 * في ملف ZIP واحد، والاسترجاع منها من نفس الملف.
 */
object Backup {

    private const val PREFS = "daftari_settings"

    fun suggestedName(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date())
        return "daftari-backup-$stamp.zip"
    }

    private fun folders(ctx: Context): List<Pair<String, File>> = listOf(
        "documents" to Documents.dir(ctx),
        "images" to Images.dir(ctx),
        "audio" to AudioFiles.dir(ctx),
        "pdfs" to PdfFiles.dir(ctx),
        "recordings" to Recordings.dir(ctx),
        "links" to Links.dir(ctx),
        "accounts" to AccountsStore.dir(ctx),
        "mine" to MyFilesStore.dir(ctx),
        "clipboard" to ClipStore.dir(ctx)
    )

    /** بيكتب الـ ZIP في المسار اللي المستخدم اختاره، ويرجّع عدد الملاحظات. */
    fun export(ctx: Context, uri: Uri): Int {
        var notes = 0
        try {
            val out = ctx.contentResolver.openOutputStream(uri) ?: return 0
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("settings.json"))
                zip.write(settingsJson(ctx).toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("readme.txt"))
                zip.write(
                    ("نسخة احتياطية من دفتري — " + Tools.stamp(System.currentTimeMillis()))
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                for ((folder, dir) in folders(ctx)) {
                    val files = dir.listFiles() ?: continue
                    for (f in files) {
                        if (!f.isFile || f.length() == 0L) continue
                        zip.putNextEntry(ZipEntry("$folder/${f.name}"))
                        FileInputStream(f).use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                        if (folder == "documents" && f.name.endsWith(".json")) notes++
                    }
                }
            }
            return notes
        } catch (e: Exception) {
            return 0
        }
    }

    /** بيقرا الـ ZIP ويرجّع عدد الملاحظات اللي رجعت. */
    fun restore(ctx: Context, uri: Uri): Int {
        var notes = 0
        try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return 0
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (!entry.isDirectory) {
                        val slash = name.indexOf('/')
                        if (slash > 0 && slash < name.length - 1) {
                            val folder = name.substring(0, slash)
                            val fileName = name.substring(slash + 1)
                            if (!fileName.contains('/')) {
                                val target = when (folder) {
                                    "documents" -> File(Documents.dir(ctx), fileName)
                                    "images" -> File(Images.dir(ctx), fileName)
                                    "audio" -> File(AudioFiles.dir(ctx), fileName)
                                    "pdfs" -> File(PdfFiles.dir(ctx), fileName)
                                    "recordings" -> File(Recordings.dir(ctx), fileName)
                                    "links" -> File(Links.dir(ctx), fileName)
                                    "accounts" -> File(AccountsStore.dir(ctx), fileName)
                                    "mine" -> File(MyFilesStore.dir(ctx), fileName)
                                    "clipboard" -> File(ClipStore.dir(ctx), fileName)
                                    else -> null
                                }
                                if (target != null) {
                                    FileOutputStream(target).use { out -> zip.copyTo(out) }
                                    if (folder == "documents" && fileName.endsWith(".json")) notes++
                                }
                            }
                        } else if (name == "settings.json") {
                            val text = readEntry(zip)
                            applySettings(ctx, text)
                        }
                    }
                    zip.closeEntry()
                }
            }
            return notes
        } catch (e: Exception) {
            return notes
        }
    }

    private fun readEntry(zip: ZipInputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = zip.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        return out.toString("UTF-8")
    }

    private fun settingsJson(ctx: Context): JSONObject {
        val o = JSONObject()
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        for ((k, v) in sp.all) {
            val e = JSONObject()
            when (v) {
                is Boolean -> {
                    e.put("t", "b")
                    e.put("v", v)
                }
                is Int -> {
                    e.put("t", "i")
                    e.put("v", v)
                }
                is Long -> {
                    e.put("t", "l")
                    e.put("v", v)
                }
                is Float -> {
                    e.put("t", "f")
                    e.put("v", v.toDouble())
                }
                is String -> {
                    e.put("t", "s")
                    e.put("v", v)
                }
                else -> continue
            }
            o.put(k, e)
        }
        return o
    }

    private fun applySettings(ctx: Context, raw: String) {
        try {
            if (raw.isBlank()) return
            val o = JSONObject(raw)
            val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ed = sp.edit()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val e = o.optJSONObject(k) ?: continue
                when (e.optString("t", "s")) {
                    "b" -> ed.putBoolean(k, e.optBoolean("v", false))
                    "i" -> ed.putInt(k, e.optInt("v", 0))
                    "l" -> ed.putLong(k, e.optLong("v", 0L))
                    "f" -> ed.putFloat(k, e.optDouble("v", 0.0).toFloat())
                    else -> ed.putString(k, e.optString("v", ""))
                }
            }
            ed.apply()
        } catch (e: Exception) {
        }
    }

    /** ملف مؤقت للنسخة لو المستخدم عايز يشاركها بدل ما يحفظها. */
    fun exportToCache(ctx: Context): File? {
        val dir = File(ctx.cacheDir, "backup").apply { mkdirs() }
        val out = File(dir, suggestedName())
        return try {
            ZipOutputStream(FileOutputStream(out)).use { zip ->
                zip.putNextEntry(ZipEntry("settings.json"))
                zip.write(settingsJson(ctx).toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                for ((folder, dir2) in folders(ctx)) {
                    val files = dir2.listFiles() ?: continue
                    for (f in files) {
                        if (!f.isFile || f.length() == 0L) continue
                        zip.putNextEntry(ZipEntry("$folder/${f.name}"))
                        FileInputStream(f).use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            out
        } catch (e: Exception) {
            out.delete()
            null
        }
    }
}
