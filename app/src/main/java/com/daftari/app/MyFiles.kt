package com.daftari.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * ٥٫٣٢: «ملفاتي» — كل ملف تشاركه مع دفتري («احفظ في دفتري» من واتساب أو أي تطبيق)
 * بيتحفظ هنا في مكان واحد: بحث بالاسم أو بالكلام اللي جوه الملف، فتح، مشاركة، وقراءة بصوت.
 */
data class MineFile(
    val id: String,
    val name: String,
    val fileName: String,
    val mime: String,
    val size: Long,
    val at: Long,
    val text: String = ""
)

object MyFilesStore {

    private const val DIR = "mine"
    private const val META = "files.json"
    private const val MAX_TEXT = 120000

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, DIR).apply { mkdirs() }

    private fun metaFile(ctx: Context): File = File(dir(ctx), META)

    private fun newId(): String {
        val t = System.currentTimeMillis().toString(36)
        val r = (100 + (Math.random() * 900).toInt()).toString(36)
        return "f_" + t + r
    }

    fun load(ctx: Context): List<MineFile> {
        val f = metaFile(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<MineFile>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    MineFile(
                        id = o.optString("id", ""),
                        name = o.optString("name", ""),
                        fileName = o.optString("file", ""),
                        mime = o.optString("mime", "application/octet-stream"),
                        size = o.optLong("size", 0L),
                        at = o.optLong("at", 0L),
                        text = o.optString("text", "")
                    )
                )
            }
            out.sortedByDescending { it.at }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, list: List<MineFile>) {
        try {
            val arr = JSONArray()
            for (m in list) {
                val o = JSONObject()
                o.put("id", m.id)
                o.put("name", m.name)
                o.put("file", m.fileName)
                o.put("mime", m.mime)
                o.put("size", m.size)
                o.put("at", m.at)
                o.put("text", m.text)
                arr.put(o)
            }
            metaFile(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    fun fileOf(ctx: Context, m: MineFile): File = File(dir(ctx), m.fileName)

    /** يستقبل ملف من برّه (مشاركة/فتح بـ) وينسخه في «ملفاتي» ويستخرج نصه للبحث. */
    fun import(ctx: Context, uri: Uri, givenName: String? = null, givenMime: String? = null): MineFile? {
        return try {
            val name = (givenName?.takeIf { it.isNotBlank() } ?: ImportDoc.displayName(ctx, uri))
                .substringAfterLast('/')
                .take(120)
                .ifBlank { "ملف" }
            val type = givenMime?.takeIf { it.isNotBlank() }
                ?: ctx.contentResolver.getType(uri)
                ?: guessMime(name)
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                .filter { it.isLetterOrDigit() }.take(8)
            val id = newId()
            val fileName = if (ext.isBlank()) id else "$id.$ext"
            val target = File(dir(ctx), fileName)
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: return null
            if (!target.exists() || target.length() == 0L) {
                target.delete()
                return null
            }
            val text = extractText(ctx, target, name, type).take(MAX_TEXT)
            val item = MineFile(id, name, fileName, type, target.length(), System.currentTimeMillis(), text)
            val list = load(ctx).toMutableList()
            list.add(0, item)
            save(ctx, list)
            item
        } catch (e: Exception) {
            null
        }
    }

    fun delete(ctx: Context, item: MineFile) {
        try {
            fileOf(ctx, item).delete()
        } catch (e: Exception) {
        }
        try {
            save(ctx, load(ctx).filter { it.id != item.id })
        } catch (e: Exception) {
        }
    }

    fun search(list: List<MineFile>, query: String): List<MineFile> {
        val parts = ArText.norm(query.trim()).split(" ").filter { it.isNotBlank() }
        if (parts.isEmpty()) return list
        return list.filter { m ->
            val hay = ArText.norm(m.name + " " + m.text)
            parts.all { hay.contains(it) }
        }
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun extractText(ctx: Context, file: File, name: String, mime: String): String {
        val lower = name.lowercase(Locale.US)
        val lowMime = mime.lowercase(Locale.US)
        return try {
            when {
                lower.endsWith(".pdf") || lowMime.contains("pdf") -> pdfText(ctx, file)
                lower.endsWith(".docx") -> docxText(file)
                lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") ||
                    lower.endsWith(".json") || lower.endsWith(".xml") || lower.endsWith(".log") ||
                    lowMime.startsWith("text/") -> readTextLimited(file)
                else -> ""
            }
        } catch (t: Throwable) {
            ""
        }
    }

    private fun readTextLimited(file: File): String {
        return try {
            file.inputStream().use { input ->
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (total < MAX_TEXT) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    val take = minOf(n, MAX_TEXT - total)
                    bos.write(buf, 0, take)
                    total += take
                }
                String(bos.toByteArray(), Charsets.UTF_8)
            }
        } catch (t: Throwable) {
            ""
        }
    }

    private fun pdfText(ctx: Context, file: File): String {
        var doc: PDDocument? = null
        return try {
            PdfEngine.init(ctx)
            val d = PDDocument.load(file)
            doc = d
            val text = PDFTextStripper().getText(d)
            text.take(MAX_TEXT)
        } catch (t: Throwable) {
            ""
        } finally {
            try {
                doc?.close()
            } catch (e: Exception) {
            }
        }
    }

    private fun docxText(file: File): String {
        var xml = ""
        try {
            ZipInputStream(file.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == "word/document.xml") {
                        val bos = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (bos.size() < MAX_TEXT * 2) {
                            val n = zip.read(buf)
                            if (n <= 0) break
                            bos.write(buf, 0, n)
                        }
                        xml = String(bos.toByteArray(), Charsets.UTF_8)
                        break
                    }
                }
            }
        } catch (t: Throwable) {
            return ""
        }
        if (xml.isEmpty()) return ""
        var s = xml.replace("</w:p>", "\n").replace("<w:tab/>", "\t").replace("<w:br/>", "\n")
        s = s.replace(Regex("<[^>]+>"), "")
        s = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'")
        s = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        return s.take(MAX_TEXT)
    }

    private fun uriOf(ctx: Context, m: MineFile): Uri? {
        val f = fileOf(ctx, m)
        if (!f.exists()) return null
        return try {
            FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        } catch (e: Exception) {
            null
        }
    }

    /** فتح الملف في التطبيق اللي بيفتح نوعه. */
    fun open(ctx: Context, m: MineFile): Boolean {
        val uri = uriOf(ctx, m) ?: return false
        return try {
            val i = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, m.mime.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** مشاركة الملف مع أي تطبيق (واتساب وغيره). */
    fun share(ctx: Context, m: MineFile): Boolean {
        val uri = uriOf(ctx, m) ?: return false
        return try {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = m.mime.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(i, "شارك الملف")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
            true
        } catch (e: Exception) {
            false
        }
    }
}
