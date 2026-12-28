package com.daftari.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.UUID
import java.util.zip.GZIPInputStream

/** ٥٫٢٦: تظليل جوه وضع القراءة. */
data class LinkHighlight(val start: Int, val end: Int, val color: String)

/** ٥٫٢٦: رابط محفوظ في «روابطي» مع نص الصفحة المخزّن وتظليلاته. */
data class SavedLink(
    val id: String,
    val url: String,
    val title: String,
    val domain: String,
    val date: Long,
    val folder: String = "",
    val text: String = "",
    val pageTitle: String = "",
    /** 5.26.1: نسخة المستخدم الشخصية من النص (تعديل/ترجمة) — بتظهر في وضع القراءة لو موجودة، والأصل بيفضل زي ما هو. */
    val editedText: String = "",
    val highlights: List<LinkHighlight> = emptyList()
)

object LinkHighlights {
    val ids = listOf("yellow", "green", "blue", "pink")
    val labels = mapOf(
        "yellow" to "أصفر",
        "green" to "أخضر",
        "blue" to "أزرق",
        "pink" to "وردي"
    )

    fun color(id: String): Int = when (id) {
        "green" -> 0x9966E08A.toInt()
        "blue" -> 0x9966B8FF.toInt()
        "pink" -> 0x99FF8FC7.toInt()
        else -> 0x99FFE066.toInt()
    }

    fun label(id: String): String = labels[id] ?: "أصفر"
}

/** ٥٫٢٦: تخزين «روابطي» — ملف JSON واحد جوه فولدر links (يدخل في النسخة الاحتياطية). */
object Links {

    @Volatile
    private var cache: List<SavedLink>? = null

    fun dir(ctx: Context): File = File(ctx.filesDir, "links").apply { runCatching { mkdirs() } }

    private fun file(ctx: Context): File = File(dir(ctx), "links.json")

    @Synchronized
    fun all(ctx: Context): List<SavedLink> {
        val c = cache
        if (c != null) return c
        val loaded = runCatching {
            val f = file(ctx)
            if (!f.exists()) emptyList()
            else parse(f.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
        cache = loaded
        return loaded
    }

    @Synchronized
    fun replace(ctx: Context, list: List<SavedLink>) {
        cache = list
        runCatching {
            val arr = JSONArray()
            for (l in list) {
                val o = JSONObject()
                o.put("id", l.id)
                o.put("url", l.url)
                o.put("title", l.title)
                o.put("domain", l.domain)
                o.put("date", l.date)
                o.put("folder", l.folder)
                o.put("text", l.text)
                o.put("pageTitle", l.pageTitle)
                o.put("edited", l.editedText)
                val hs = JSONArray()
                for (h in l.highlights) {
                    val ho = JSONObject()
                    ho.put("s", h.start)
                    ho.put("e", h.end)
                    ho.put("c", h.color)
                    hs.put(ho)
                }
                o.put("highlights", hs)
                arr.put(o)
            }
            val root = JSONObject()
            root.put("links", arr)
            val f = file(ctx)
            val tmp = File(dir(ctx), "links.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(f)) {
                f.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun parse(raw: String): List<SavedLink> {
        val out = ArrayList<SavedLink>()
        if (raw.isBlank()) return out
        val root = JSONObject(raw)
        val arr = root.optJSONArray("links") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val hs = ArrayList<LinkHighlight>()
            val harr = o.optJSONArray("highlights")
            if (harr != null) {
                for (j in 0 until harr.length()) {
                    val ho = harr.optJSONObject(j) ?: continue
                    hs.add(LinkHighlight(ho.optInt("s", 0), ho.optInt("e", 0), ho.optString("c", "yellow")))
                }
            }
            val url = o.optString("url", "")
            if (url.isBlank()) continue
            out.add(
                SavedLink(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    url = url,
                    title = o.optString("title", url),
                    domain = o.optString("domain", LinkUtil.domainOf(url)),
                    date = o.optLong("date", 0L),
                    folder = o.optString("folder", ""),
                    text = o.optString("text", ""),
                    pageTitle = o.optString("pageTitle", ""),
                    editedText = o.optString("edited", ""),
                    highlights = hs
                )
            )
        }
        return out
    }

    @Synchronized
    fun addUrl(ctx: Context, rawUrl: String, folder: String = ""): SavedLink {
        val url = LinkUtil.normUrl(rawUrl) ?: rawUrl.trim()
        val key = LinkUtil.normKey(url)
        val list = all(ctx).toMutableList()
        val existing = list.firstOrNull { LinkUtil.normKey(it.url) == key }
        if (existing != null) {
            if (folder.isNotBlank() && existing.folder != folder) {
                val upd = existing.copy(folder = folder)
                list[list.indexOf(existing)] = upd
                replace(ctx, list)
                return upd
            }
            return existing
        }
        val item = SavedLink(
            id = UUID.randomUUID().toString(),
            url = url,
            title = url,
            domain = LinkUtil.domainOf(url),
            date = System.currentTimeMillis(),
            folder = folder
        )
        list.add(0, item)
        replace(ctx, list)
        return item
    }

    @Synchronized
    fun updateMeta(ctx: Context, id: String, newTitle: String, newText: String, forceText: Boolean = false) {
        val list = all(ctx).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val cur = list[idx]
        val title = if (newTitle.isNotBlank() && (cur.title.isBlank() || cur.title == cur.url || cur.title == cur.domain || cur.title == cur.pageTitle)) newTitle.trim() else cur.title
        val text = if (newText.isNotBlank() && (cur.text.isBlank() || forceText)) newText else cur.text
        if (title == cur.title && text == cur.text) return
        val hs = if (text != cur.text) emptyList() else cur.highlights
        list[idx] = cur.copy(title = title, text = text, pageTitle = newTitle.ifBlank { cur.pageTitle }, highlights = hs)
        replace(ctx, list)
    }

    @Synchronized
    fun setFolder(ctx: Context, id: String, folder: String) {
        val list = all(ctx).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        list[idx] = list[idx].copy(folder = folder.trim())
        replace(ctx, list)
    }

    @Synchronized
    fun setHighlights(ctx: Context, id: String, highlights: List<LinkHighlight>) {
        val list = all(ctx).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        list[idx] = list[idx].copy(highlights = highlights)
        replace(ctx, list)
    }

    @Synchronized
    fun setEditedText(ctx: Context, id: String, text: String) {
        val list = all(ctx).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val cur = list[idx]
        val edited = text.trim()
        list[idx] = cur.copy(
            editedText = edited,
            highlights = if (edited != cur.editedText) emptyList() else cur.highlights
        )
        replace(ctx, list)
    }

    @Synchronized
    fun clearEditedText(ctx: Context, id: String) {
        val list = all(ctx).toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val cur = list[idx]
        if (cur.editedText.isBlank()) return
        list[idx] = cur.copy(editedText = "", highlights = emptyList())
        replace(ctx, list)
    }

    @Synchronized
    fun delete(ctx: Context, id: String) {
        val list = all(ctx).filter { it.id != id }
        replace(ctx, list)
    }

    fun find(ctx: Context, id: String): SavedLink? = all(ctx).firstOrNull { it.id == id }

    fun byUrl(ctx: Context, rawUrl: String): SavedLink? {
        val key = LinkUtil.normKey(LinkUtil.normUrl(rawUrl) ?: rawUrl)
        return all(ctx).firstOrNull { LinkUtil.normKey(it.url) == key }
    }

    fun search(ctx: Context, q: String): List<SavedLink> {
        val query = q.trim()
        if (query.isEmpty()) return all(ctx).sortedByDescending { it.date }
        return all(ctx).filter {
            ArText.matches(it.title, query) || ArText.matches(it.domain, query) ||
                ArText.matches(it.url, query) || ArText.matches(it.text, query)
        }.sortedByDescending { it.date }
    }

    fun folders(ctx: Context): List<String> =
        all(ctx).map { it.folder.trim() }.filter { it.isNotEmpty() }.distinct().sortedBy { ArText.norm(it) }
}

/** ٥٫٢٦: أدوات الروابط: كشف الروابط وتنظيفها وقراءة الحافظة. */
object LinkUtil {

    private val urlRegex =
        Regex("""(?i)\b((?:https?://|www\.)[^\s<>"'\[\]{}]+)""")

    private val trailing = ".,;:!?)]}،؛؟»”'\""

    fun firstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = urlRegex.find(text) ?: return null
        var u = m.groupValues[1]
        while (u.isNotEmpty() && u.last() in trailing) u = u.dropLast(1)
        if (u.startsWith("www.", true)) u = "https://" + u
        if (u.length < 8) return null
        return u
    }

    fun urlRanges(text: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (m in urlRegex.findAll(text)) {
            val g = m.groups[1] ?: continue
            var s = g.range.first
            var e = g.range.last
            while (e > s && text[e] in trailing) e--
            if (e - s >= 7) out.add(s..e)
        }
        return out
    }

    fun normUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var candidate = raw.trim()
        if (!candidate.startsWith("http://", true) && !candidate.startsWith("https://", true) &&
            !candidate.startsWith("www.", true)
        ) {
            candidate = firstUrl(candidate) ?: candidate
        }
        if (candidate.contains(' ') || candidate.contains('\n') || candidate.contains('\t')) {
            candidate = firstUrl(candidate) ?: return null
        }
        if (!candidate.startsWith("http://", true) && !candidate.startsWith("https://", true)) {
            candidate = "https://" + candidate.trimStart('/')
        }
        while (candidate.isNotEmpty() && candidate.last() in ".,;:!?)]}،؛؟»”'\"") candidate = candidate.dropLast(1)
        val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        val scheme = (uri.scheme ?: "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host ?: return null
        if (host.isBlank() || !host.contains('.') && host != "localhost") return null
        return candidate
    }

    fun normKey(url: String): String {
        var s = url.trim().lowercase()
        if (s.startsWith("www.")) s = "https://$s"
        if (s.startsWith("http://")) s = "https://" + s.removePrefix("http://")
        while (s.endsWith("/")) s = s.dropLast(1)
        return s
    }

    fun domainOf(url: String): String {
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: ""
        if (host.isBlank()) return url.take(40)
        return host.removePrefix("www.")
    }

    fun clipboardText(ctx: Context): String? {
        return runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
            val clip = cm.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            clip.getItemAt(0).coerceToText(ctx)?.toString()
        }.getOrNull()
    }

    fun clipboardUrl(ctx: Context): String? = normUrl(clipboardText(ctx))

    fun copy(ctx: Context, text: String) {
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("رابط", text))
        }
    }
}

/** ٥٫٢٦: جلب صفحة الرابط واستخراج عنوانها ونصها المقروء (بدون سكربتات ولا صور ولا إعلانات). */
object LinkFetcher {

    data class Page(val title: String, val text: String)

    /** نتيجة الجلب مع السبب: ok / refused / blocked / empty / http / network. */
    data class Result(val page: Page?, val code: Int, val reason: String)

    private const val UA_CHROME =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val UA_GOOGLEBOT =
        "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)"

    fun fetch(url: String): Page? = fetchResult(url).page

    /** 5.26.1: جلب أقوى: UA متصفح كامل + متابعة redirects بالكوكيز + بدائل لو الصفحة رفضت (جوجل بوت / AMP / medium JSON). */
    fun fetchResult(rawUrl: String): Result {
        val first = attempt(rawUrl, UA_CHROME)
        if (first.page != null && first.page.text.isNotBlank()) return first
        if (first.reason == "network") {
            val jinaEarly = attemptReaderProxy(rawUrl)
            if (jinaEarly.page != null && jinaEarly.page.text.isNotBlank()) return jinaEarly
            return first
        }
        var best = first
        val second = attempt(rawUrl, UA_GOOGLEBOT)
        if (second.page != null && second.page.text.isNotBlank()) return second
        if (second.code != 0 && best.code == 0) best = second
        for (alt in altUrls(rawUrl)) {
            val r3 = attempt(alt, UA_CHROME)
            if (r3.page != null && r3.page.text.isNotBlank()) return r3
            val r4 = attempt(alt, UA_GOOGLEBOT)
            if (r4.page != null && r4.page.text.isNotBlank()) return r4
            if (r3.code != 0 && best.code == 0) best = r3
        }
        // 5.26.2: آخر حل: قارئ نص مجاني (r.jina.ai) بيرجّع الصفحة كنص مقروء من غير مفتاح.
        val jina = attemptReaderProxy(rawUrl)
        if (jina.page != null && jina.page.text.isNotBlank()) return jina
        if (best.code == 0 && jina.code != 0) best = jina
        return best
    }

    private fun altUrls(url: String): List<String> {
        val out = ArrayList<String>()
        val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
        val noQuery = url.substringBefore('?').trimEnd('/')
        val sep = if (url.contains('?')) "&" else "?"
        if (host.contains("medium.com")) {
            out.add(noQuery + "?format=json")
            out.add(url + sep + "outputType=amp")
            out.add("https://medium.com/m/global-identity?redirectUrl=" + Uri.encode(url))
            out.add(noQuery + "/amp")
        } else {
            if (!noQuery.lowercase().endsWith("/amp")) out.add(noQuery + "/amp")
        }
        return out.distinct().filter { it != url }
    }

    private fun attempt(rawUrl: String, ua: String): Result {
        var current = rawUrl
        val cookies = ArrayList<String>()
        var hops = 0
        var lastCode = 0
        while (hops < 6) {
            var conn: HttpURLConnection? = null
            try {
                val u = URL(current)
                conn = (u.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 9000
                    readTimeout = 12000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty(
                        "Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,application/json;q=0.8,*/*;q=0.7"
                    )
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9,ar;q=0.8")
                    setRequestProperty("Accept-Encoding", "gzip")
                    setRequestProperty("Upgrade-Insecure-Requests", "1")
                    setRequestProperty("Sec-Fetch-Dest", "document")
                    setRequestProperty("Sec-Fetch-Mode", "navigate")
                    setRequestProperty("Sec-Fetch-Site", "none")
                    setRequestProperty("Sec-Fetch-User", "?1")
                    setRequestProperty("Sec-GPC", "1")
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("Pragma", "no-cache")
                    if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies.joinToString("; "))
                }
                val code = conn.responseCode
                lastCode = code
                runCatching {
                    conn.headerFields?.entries?.forEach { (k, v) ->
                        if (k != null && k.equals("Set-Cookie", true)) {
                            v?.forEach { c ->
                                val one = c.substringBefore(';').trim()
                                if (one.isNotEmpty() && !cookies.contains(one)) cookies.add(one)
                            }
                        }
                    }
                }
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                    if (loc.isNullOrBlank()) return Result(null, code, "http")
                    val next = runCatching { URL(URL(current), loc).toString() }.getOrNull()
                        ?: return Result(null, code, "http")
                    current = if (next.startsWith("http://")) "https://" + next.removePrefix("http://") else next
                    hops++
                    continue
                }
                if (code == 401 || code == 403 || code == 429 || code == 451) {
                    return Result(null, code, "refused")
                }
                if (code < 200 || code > 299) {
                    return Result(null, code, "http")
                }
                val enc = (conn.contentEncoding ?: "").lowercase()
                val stream = conn.inputStream
                val bytes = (if (enc.contains("gzip")) GZIPInputStream(stream) else stream)
                    .use { readLimited(it, 2500000) }
                if (bytes.isEmpty()) return Result(null, code, "empty")
                val type = conn.contentType ?: ""
                val charsetName = charsetFromHeader(type) ?: charsetFromMeta(String(bytes, Charsets.ISO_8859_1)) ?: "utf-8"
                val cs = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
                val raw = runCatching { String(bytes, cs) }.getOrElse { String(bytes, Charsets.UTF_8) }
                if (raw.isBlank()) return Result(null, code, "empty")
                val trimmed = raw.trimStart()
                val page = if (type.contains("text/plain", true)) {
                    Page("", cleanText(raw).take(60000))
                } else if (trimmed.startsWith("{") || trimmed.startsWith("])}")) {
                    parseMediumJson(raw) ?: parse(raw)
                } else {
                    if (looksBlocked(raw)) return Result(null, code, "blocked")
                    parse(raw)
                }
                if (page.text.isBlank()) return Result(null, code, "empty")
                return Result(page, code, "ok")
            } catch (e: Throwable) {
                return Result(null, lastCode, "network")
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return Result(null, lastCode, "http")
    }

    /** 5.26.2: قارئ نص مجاني بالوكالة (r.jina.ai) — بيرجّع الصفحة نص نضيف، ومن غير مفتاح ولا حساب. */
    private fun attemptReaderProxy(rawUrl: String): Result {
        var conn: HttpURLConnection? = null
        return try {
            val u = URL("https://r.jina.ai/" + rawUrl)
            conn = (u.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 25000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA_CHROME)
                setRequestProperty("Accept", "text/plain,text/markdown,*/*;q=0.8")
                setRequestProperty("X-Return-Format", "markdown")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val reason = if (code == 401 || code == 403 || code == 429 || code == 451) "refused" else "http"
                return Result(null, code, reason)
            }
            val raw = conn.inputStream.use { readLimited(it, 1500000) }.toString(Charsets.UTF_8)
            val page = parseReaderProxy(raw, rawUrl)
            if (page != null && page.text.isNotBlank()) Result(page, code, "ok") else Result(null, code, "empty")
        } catch (e: Throwable) {
            Result(null, 0, "network")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun parseReaderProxy(raw: String, sourceUrl: String): Page? {
        if (raw.isBlank()) return null
        var title = ""
        var inBody = false
        val out = ArrayList<String>()
        for (lineRaw in raw.split('\n')) {
            val line = lineRaw.trimEnd()
            if (!inBody) {
                when {
                    line.startsWith("Title:", true) -> title = line.substringAfter(':').trim()
                    line.startsWith("Markdown Content:", true) -> inBody = true
                }
                continue
            }
            if (line.trim().startsWith("```")) continue
            var l = line
            l = l.replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
            l = l.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
            l = l.replace(Regex("^\\s{0,3}#{1,6}\\s*"), "")
            l = l.replace(Regex("(\\*\\*|__)"), "")
            l = cleanText(l)
            out.add(l)
        }
        val text = out.joinToString("\n").replace(Regex("\\n{3,}"), "\n\n").trim()
        var finalText = text
        if (finalText.isBlank()) finalText = cleanText(raw).take(60000)
        if (finalText.isBlank()) return null
        val finalTitle = title.ifBlank { runCatching { LinkUtil.domainOf(sourceUrl) }.getOrDefault("") }
        return Page(finalTitle, finalText.take(60000))
    }

    private fun looksBlocked(html: String): Boolean {
        if (html.length > 150000) return false
        val h = html.lowercase()
        return h.contains("just a moment") ||
            h.contains("cf-chl") ||
            h.contains("attention required! | cloudflare") ||
            h.contains("enable javascript and cookies to continue") ||
            h.contains("checking your browser before accessing")
    }

    private fun parseMediumJson(raw: String): Page? {
        val start = raw.indexOf('{')
        if (start < 0) return null
        val json = runCatching { JSONObject(raw.substring(start)) }.getOrNull() ?: return null
        val value = json.optJSONObject("payload")?.optJSONObject("value")
        val title = value?.optString("title", "")?.trim().orEmpty()
        val paras = ArrayList<String>()
        collectParagraphs(value, paras)
        if (paras.isEmpty()) collectParagraphs(json, paras)
        if (paras.isEmpty()) return null
        return Page(title, paras.joinToString("\n\n").take(60000))
    }

    private fun collectParagraphs(o: Any?, out: MutableList<String>) {
        when (o) {
            is JSONObject -> {
                val arr = o.optJSONArray("paragraphs")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optJSONObject(i) ?: continue
                        val t = cleanText(p.optString("text", ""))
                        if (t.length >= 12) out.add(t)
                    }
                }
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "paragraphs") continue
                    collectParagraphs(o.opt(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until o.length()) collectParagraphs(o.opt(i), out)
            }
        }
    }

    private fun readLimited(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            val take = minOf(n, max - total)
            if (take > 0) out.write(buf, 0, take)
            total += n
            if (total >= max) break
        }
        return out.toByteArray()
    }

    private fun charsetFromHeader(type: String): String? {
        val m = Regex("(?i)charset\\s*=\\s*[\"']?([\\w\\-]+)").find(type) ?: return null
        return m.groupValues[1]
    }

    private fun charsetFromMeta(head: String): String? {
        val m = Regex("(?i)<meta[^>]+charset\\s*=\\s*[\"']?([\\w\\-]+)").find(head) ?: return null
        return m.groupValues[1]
    }

    fun parse(html: String): Page {
        val title = runCatching { titleOf(html) }.getOrDefault("")
        var s = html
        s = s.replace(Regex("(?is)<!--.*?-->"), " ")
        s = s.replace(
            Regex("(?is)<(script|style|noscript|svg|template|iframe|canvas|object|embed|form|button|select|textarea)\\b[^>]*>.*?</\\1\\s*>"),
            " "
        )
        s = s.replace(Regex("(?is)<(nav|aside|footer)\\b[^>]*>.*?</\\1\\s*>"), " ")
        val articles = Regex("(?is)<article\\b[^>]*>(.*?)</article\\s*>")
            .findAll(s).map { it.groupValues[1] }.toList()
        val artText = articles.maxByOrNull { it.length }?.let { blocksOf(it) }.orEmpty()
        val body = Regex("(?is)<body\\b[^>]*>(.*?)</body\\s*>").find(s)?.groupValues?.get(1) ?: s
        val mainText = blocksOf(body)
        val text = when {
            artText.length >= 250 -> artText
            mainText.length >= 80 -> mainText
            artText.isNotBlank() -> artText
            else -> fallbackText(body)
        }
        return Page(title, text.take(60000))
    }

    private fun titleOf(html: String): String {
        Regex("(?is)<title[^>]*>(.*?)</title\\s*>").find(html)?.let { m ->
            val t = cleanText(m.groupValues[1])
            if (t.isNotBlank()) return t
        }
        val meta1 = Regex("(?is)<meta[^>]+(?:property|name)\\s*=\\s*[\"']og:title[\"'][^>]*>").find(html)
        meta1?.let { m ->
            val content = Regex("(?is)content\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").find(m.value)
            val t = cleanText(content?.groupValues?.get(2).orEmpty().ifBlank { content?.groupValues?.get(3).orEmpty() })
            if (t.isNotBlank()) return t
        }
        val meta2 = Regex("(?is)<meta[^>]+content\\s*=\\s*[\"']([^\"']+)[\"'][^>]*(?:property|name)\\s*=\\s*[\"']og:title[\"'][^>]*>").find(html)
        meta2?.let { m ->
            val t = cleanText(m.groupValues[1])
            if (t.isNotBlank()) return t
        }
        return ""
    }

    private fun blocksOf(fragment: String): String {
        val out = ArrayList<String>()
        val re = Regex("(?is)<(p|h[1-4]|li|blockquote)\\b[^>]*>(.*?)</\\1\\s*>")
        for (m in re.findAll(fragment)) {
            val t = cleanInline(m.groupValues[2])
            if (t.length >= 20) out.add(t)
        }
        var joined = out.joinToString("\n\n")
        if (joined.length < 80) {
            val more = fallbackText(fragment)
            if (more.length > joined.length) joined = more
        }
        return joined.trim()
    }

    private fun fallbackText(fragment: String): String {
        val broken = Regex("(?is)<br\\s*/?>|</p\\s*>|</div\\s*>|</li\\s*>|</h[1-6]\\s*>|</tr\\s*>")
            .replace(fragment, "\n")
        val lines = ArrayList<String>()
        for (raw in broken.split('\n')) {
            val t = cleanInline(raw)
            if (t.length >= 20) lines.add(t)
        }
        return lines.joinToString("\n\n").trim()
    }

    private fun cleanText(s: String): String =
        decodeEntities(s.replace(Regex("(?s)<[^>]*>"), " "))
            .replace(Regex("[\\u200b-\\u200f\\u202a-\\u202e\\ufeff]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun cleanInline(s: String): String = cleanText(s)

    private fun decodeEntities(input: String): String {
        if (!input.contains('&')) return input
        var r = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&zwnj;", "")
            .replace("&zwj;", "")
            .replace("&copy;", "©")
            .replace("&reg;", "®")
            .replace("&times;", "×")
            .replace("&middot;", "·")
            .replace("&bull;", "•")
        r = Regex("&#x([0-9a-fA-F]+);").replace(r) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else " "
        }
        r = Regex("&#(\\d+);").replace(r) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else " "
        }
        return r
    }
}

/** ٥٫٢٦: جسر رابط جاي من برّه (فتح بـ / مشاركة / ملاحظة / ويدجت) يتفتح في وضع القراءة. */
object LinkBridge {
    var pending: String? = null

    fun take(): String? {
        val v = pending
        pending = null
        return v
    }
}

/** ٥٫٢٦: الحفظ من الحافظة أو من رابط، وفتح القارئ أو المتصفح. */
object LinkActions {

    fun saveUrl(ctx: Context, rawUrl: String, folder: String = "", toast: Boolean = false): SavedLink? {
        val url = LinkUtil.normUrl(rawUrl) ?: return null
        val existing = Links.byUrl(ctx, url)
        val link = Links.addUrl(ctx, url, folder)
        runCatching { V526Widgets.refreshAll(ctx) }
        val needsFetch = existing == null || existing.text.isBlank() ||
            existing.title.isBlank() || existing.title == existing.url || existing.title == existing.domain
        if (needsFetch) {
            Thread {
                val page = runCatching { LinkFetcher.fetch(link.url) }.getOrNull()
                if (page != null) {
                    Links.updateMeta(ctx, link.id, page.title, page.text)
                    runCatching {
                        Handler(Looper.getMainLooper()).post { V526Widgets.refreshAll(ctx) }
                    }
                }
            }.start()
        }
        if (toast) ToastCompat.show(ctx, "اتحفظ ✓")
        return link
    }

    fun saveFromClipboard(ctx: Context, toast: Boolean = true): Boolean {
        val url = LinkUtil.clipboardUrl(ctx)
        if (url == null) {
            if (toast) ToastCompat.show(ctx, "مفيش رابط في الحافظة")
            return false
        }
        saveUrl(ctx, url, toast = false)
        if (toast) ToastCompat.show(ctx, "اتحفظ ✓")
        return true
    }

    fun openInBrowser(ctx: Context, url: String) {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { ToastCompat.show(ctx, "مش قادر أفتح المتصفح") }
    }

    fun openReader(ctx: Context, url: String) {
        runCatching {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                    putExtra(MainActivity.EXTRA_SUBTAB, "links")
                    putExtra(MainActivity.EXTRA_OPEN_LINK, url)
                }
            )
        }.onFailure { ToastCompat.show(ctx, "مش قادر أفتح القارئ") }
    }

    fun openFromNote(ctx: Context, url: String) {
        val on = runCatching { Settings(ctx).linkOpenInReader }.getOrDefault(true)
        if (on) openReader(ctx, url) else openInBrowser(ctx, url)
    }
}

/** ٥٫٢٦: شاشة شفافة سريعة تقرا رابط من الحافظة وتحفظه — للويدجت والفقاعة (الحافظة تحتاج تطبيق في المقدمة). */
class QuickSaveLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            val url = LinkUtil.clipboardUrl(this)
            if (url != null) {
                LinkActions.saveUrl(this, url)
                ToastCompat.show(this, "اتحفظ ✓")
            } else {
                ToastCompat.show(this, "مفيش رابط في الحافظة")
            }
        }
        finish()
    }
}
