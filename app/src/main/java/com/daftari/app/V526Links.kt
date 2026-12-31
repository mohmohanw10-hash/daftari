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
import java.util.zip.InflaterInputStream
import java.nio.charset.CodingErrorAction
import java.nio.ByteBuffer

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
    private const val UA_MOBILE =
        "Mozilla/5.0 (Linux; Android 14; SM-A165F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    private const val UA_GOOGLEBOT =
        "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)"

    fun fetch(url: String): Page? = fetchResult(url).page

    /**
     * ٥٫٥١: جلب أقوى للروابط — متصفح كامل للهيدر + متابعة redirects بالكوكيز + meta refresh،
     * كشف صحيح للترميز (هيدر/BOM/meta/كشف تلقائي عربي)، gzip/deflate، بدائل (Googlebot/موبايل/AMP)،
     * ثم وسطاء قراءة مجانيين بدون مفتاح (r.jina.ai ونسخ نصية و Wayback) — مع سقف زمني إجمالي.
     */
    fun fetchResult(rawUrl: String): Result {
        val url = rawUrl.trim()
        if (url.isEmpty()) return Result(null, 0, "empty")
        val deadline = System.currentTimeMillis() + 75_000L
        fun timeLeft(): Boolean = System.currentTimeMillis() < deadline

        val first = attempt(url, UA_CHROME, deadline)
        if (first.page != null && first.page.text.isNotBlank()) return first
        if (first.reason == "network") {
            if (timeLeft()) {
                val jina = attemptReaderProxy(url)
                if (jina.page != null && jina.page.text.isNotBlank()) return jina
            }
            if (timeLeft()) {
                val chain = attemptProxyChain(url, deadline)
                if (chain.page != null && chain.page.text.isNotBlank()) return chain
            }
            return first
        }
        var best = first
        if (timeLeft()) {
            val second = attempt(url, UA_GOOGLEBOT, deadline)
            if (second.page != null && second.page.text.isNotBlank()) return second
            if (second.code != 0 && best.code == 0) best = second
        }
        if (timeLeft()) {
            val mob = attempt(url, UA_MOBILE, deadline)
            if (mob.page != null && mob.page.text.isNotBlank()) return mob
            if (mob.code != 0 && best.code == 0) best = mob
        }
        for (alt in altUrls(url)) {
            if (!timeLeft()) break
            val r3 = attempt(alt, UA_CHROME, deadline)
            if (r3.page != null && r3.page.text.isNotBlank()) return r3
            if (timeLeft()) {
                val r4 = attempt(alt, UA_GOOGLEBOT, deadline)
                if (r4.page != null && r4.page.text.isNotBlank()) return r4
                if (r3.code != 0 && best.code == 0) best = r3
            }
        }
        // ٥٫٢٦٫٢ + ٥٫٥١: آخر حل: وسطاء قراءة مجانيين بدون مفتاح (r.jina.ai أولاً ثم نسخ HTML و Wayback).
        if (timeLeft()) {
            val jina = attemptReaderProxy(url)
            if (jina.page != null && jina.page.text.isNotBlank()) return jina
            if (best.code == 0 && jina.code != 0) best = jina
        }
        if (timeLeft()) {
            val chain = attemptProxyChain(url, deadline)
            if (chain.page != null && chain.page.text.isNotBlank()) return chain
            if (best.code == 0 && chain.code != 0) best = chain
        }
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
            if (host.contains("wikipedia.org") && !url.contains("?")) {
                out.add("https://" + host + "/w/index.php?title=" +
                    Uri.encode(url.substringAfter("/wiki/", "")) + "&action=raw")
            }
        }
        return out.distinct().filter { it != url }
    }

    private fun attempt(rawUrl: String, ua: String, deadline: Long = Long.MAX_VALUE): Result {
        var current = rawUrl
        var prevUrl = rawUrl
        val cookies = ArrayList<String>()
        val seen = HashSet<String>()
        var hops = 0
        var lastCode = 0
        while (hops < 8) {
            if (System.currentTimeMillis() >= deadline) return Result(null, lastCode, "network")
            if (!seen.add(current)) return Result(null, lastCode, "http")
            var conn: HttpURLConnection? = null
            try {
                val u = URL(current)
                val mobile = ua == UA_MOBILE
                conn = (u.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 12000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty(
                        "Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,application/json;q=0.8,image/avif,image/webp,*/*;q=0.7"
                    )
                    setRequestProperty("Accept-Language", "ar,en-US;q=0.9,en;q=0.8,fr;q=0.5")
                    setRequestProperty("Accept-Encoding", "gzip, deflate")
                    setRequestProperty("Upgrade-Insecure-Requests", "1")
                    setRequestProperty("Sec-Fetch-Dest", "document")
                    setRequestProperty("Sec-Fetch-Mode", "navigate")
                    setRequestProperty("Sec-Fetch-Site", if (hops == 0) "none" else "same-origin")
                    setRequestProperty("Sec-Fetch-User", "?1")
                    setRequestProperty("Sec-GPC", "1")
                    setRequestProperty("sec-ch-ua", "\"Chromium\";v=\"124\", \"Google Chrome\";v=\"124\", \"Not-A.Brand\";v=\"99\"")
                    setRequestProperty("sec-ch-ua-mobile", if (mobile) "?1" else "?0")
                    setRequestProperty("sec-ch-ua-platform", if (mobile) "\"Android\"" else "\"Windows\"")
                    setRequestProperty("Cache-Control", "no-cache")
                    setRequestProperty("Pragma", "no-cache")
                    if (hops > 0 && prevUrl.isNotBlank()) setRequestProperty("Referer", prevUrl)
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
                    prevUrl = current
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
                val bytes = readBody(conn, 2500000)
                if (bytes.isEmpty()) return Result(null, code, "empty")
                val type = conn.contentType ?: ""
                val raw = decodeBody(bytes, type)
                if (raw.isBlank()) return Result(null, code, "empty")
                val trimmed = raw.trimStart()
                if (type.contains("text/plain", true)) {
                    val page = Page("", cleanText(raw).take(60000))
                    if (page.text.isBlank()) return Result(null, code, "empty")
                    return Result(page, code, "ok")
                }
                if (type.contains("json", true) || trimmed.startsWith("{") || trimmed.startsWith("])}")) {
                    val mj = parseMediumJson(raw)
                    if (mj != null && mj.text.isNotBlank()) return Result(mj, code, "ok")
                    if (type.contains("json", true)) return Result(null, code, "empty")
                }
                // meta refresh redirect (صفحات كتير بتعمل تحويل بـ HTML مش 30x)
                if (hops < 6) {
                    val refresh = metaRefreshUrl(raw)
                    if (!refresh.isNullOrBlank() && !refresh.startsWith("javascript:", true)) {
                        val probe = parse(raw)
                        if (probe.text.length < 250) {
                            val next = runCatching { URL(URL(current), refresh).toString() }.getOrNull()
                            if (next != null && !seen.contains(next)) {
                                prevUrl = current
                                current = if (next.startsWith("http://")) "https://" + next.removePrefix("http://") else next
                                hops++
                                continue
                            }
                        }
                    }
                }
                if (looksBlocked(raw)) return Result(null, code, "blocked")
                val page = parse(raw)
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

    /** ٥٫٢٦٫٢ + ٥٫٥١: قارئ نص مجاني بالوكالة (r.jina.ai) — بيرجّع الصفحة نص نضيف، ومن غير مفتاح ولا حساب. */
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
            val raw = conn.inputStream.use { readLimited(it, 2000000) }.toString(Charsets.UTF_8)
            val page = parseReaderProxy(raw, rawUrl)
            if (page != null && page.text.isNotBlank()) Result(page, code, "ok") else Result(null, code, "empty")
        } catch (e: Throwable) {
            Result(null, 0, "network")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** ٥٫٥١: وسطاء مجانيين بدون مفتاح كآخر حل — نسخ HTML كنص/بروكسي ثم أرشيف Wayback. */
    private fun attemptProxyChain(rawUrl: String, deadline: Long): Result {
        var best = Result(null, 0, "empty")
        val enc = Uri.encode(rawUrl)
        val proxies = listOf(
            "https://api.allorigins.win/raw?url=" + enc,
            "https://api.codetabs.com/v1/proxy?quest=" + enc,
            "https://www.textise.net/showText.aspx?strURL=" + enc
        )
        for (p in proxies) {
            if (System.currentTimeMillis() >= deadline) break
            val r = attempt(p, UA_CHROME, deadline)
            if (r.page != null && r.page.text.isNotBlank()) return r
            if (best.code == 0 && r.code != 0) best = r
        }
        if (System.currentTimeMillis() < deadline) {
            val wb = attemptWayback(rawUrl, deadline)
            if (wb.page != null && wb.page.text.isNotBlank()) return wb
            if (best.code == 0 && wb.code != 0) best = wb
        }
        return best
    }

    private fun attemptWayback(rawUrl: String, deadline: Long): Result {
        var conn: HttpURLConnection? = null
        return try {
            val api = URL("https://archive.org/wayback/available?url=" + Uri.encode(rawUrl))
            conn = (api.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 10000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA_CHROME)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) return Result(null, code, "http")
            val raw = conn.inputStream.use { readLimited(it, 200000) }.toString(Charsets.UTF_8)
            val snap = runCatching {
                JSONObject(raw).optJSONObject("archived_snapshots")
                    ?.optJSONObject("closest")?.optString("url", "")
            }.getOrNull().orEmpty()
            if (snap.isBlank()) return Result(null, 0, "empty")
            runCatching { conn?.disconnect() }
            conn = null
            val target = snap.replaceFirst(Regex("(/web/\\d+)(/http)"), "\$1id_\$2")
            return attempt(target, UA_CHROME, deadline)
        } catch (e: Throwable) {
            Result(null, 0, "network")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun readBody(conn: HttpURLConnection, max: Int): ByteArray {
        val enc = (conn.contentEncoding ?: "").lowercase()
        val rawIn = conn.inputStream
        val stream: InputStream = when {
            enc.contains("gzip") -> GZIPInputStream(rawIn)
            enc.contains("deflate") -> InflaterInputStream(rawIn)
            else -> rawIn
        }
        return stream.use { readLimited(it, max) }
    }

    private fun decodeBody(bytes: ByteArray, headerType: String): String {
        val head = String(bytes, 0, minOf(bytes.size, 8192), Charsets.ISO_8859_1)
        val name = charsetFromHeader(headerType) ?: charsetFromBom(bytes) ?: charsetFromMeta(head)
        if (name != null) {
            val cs = runCatching { Charset.forName(normalizeCharset(name)) }.getOrNull()
            if (cs != null) {
                strictDecode(bytes, cs)?.let { return it }
            }
        }
        strictDecode(bytes, Charsets.UTF_8)?.let { return it }
        val ar = if (looksArabicBytes(bytes)) runCatching { Charset.forName("windows-1256") }.getOrNull() else null
        return try {
            String(bytes, ar ?: Charsets.ISO_8859_1)
        } catch (e: Throwable) {
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun strictDecode(bytes: ByteArray, cs: Charset): String? {
        return try {
            val dec = cs.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Throwable) {
            null
        }
    }

    private fun charsetFromBom(bytes: ByteArray): String? {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) return "utf-8"
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return "utf-16be"
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return "utf-16le"
        return null
    }

    private fun normalizeCharset(name: String): String {
        val n = name.trim().lowercase()
        return when (n) {
            "utf8" -> "utf-8"
            "iso-8859-6", "iso8859-6", "arabic" -> "ISO-8859-6"
            "cp1256" -> "windows-1256"
            "latin1" -> "ISO-8859-1"
            else -> n
        }
    }

    private fun looksArabicBytes(bytes: ByteArray): Boolean {
        var ar = 0
        var total = 0
        for (i in 0 until minOf(bytes.size, 8192)) {
            val b = bytes[i].toInt() and 0xFF
            if (b >= 0x80) {
                total++
                if (b in 0xC7..0xFE) ar++
            }
        }
        return total > 8 && ar > total * 0.5
    }

    private fun metaRefreshUrl(html: String): String? {
        val tag = Regex("(?is)<meta[^>]+http-equiv\\s*=\\s*[\"']?refresh[\"']?[^>]*>").find(html)?.value ?: return null
        val content = Regex("(?is)content\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").find(tag)
        val c = content?.groupValues?.get(2).orEmpty().ifBlank { content?.groupValues?.get(3).orEmpty() }
        if (c.isBlank()) return null
        return Regex("(?i)url\\s*=\\s*['\"]?([^'\"\\s>]+)").find(c)?.groupValues?.get(1)?.trim()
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
            h.contains("cf-browser-verification") ||
            h.contains("attention required! | cloudflare") ||
            h.contains("enable javascript and cookies to continue") ||
            h.contains("please enable javascript and cookies") ||
            h.contains("checking your browser before accessing") ||
            h.contains("verify you are human") ||
            h.contains("ddos-guard") ||
            h.contains("px-captcha") ||
            (h.contains("<title>access denied") || h.contains("<title>403 forbidden"))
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

    private fun metaDescription(html: String): String? {
        val m = Regex("(?is)<meta[^>]+(?:name|property)\\s*=\\s*[\"'](?:description|og:description|twitter:description)[\"'][^>]*>").find(html)
            ?: Regex("(?is)<meta[^>]+content\\s*=\\s*[\"'][^\"']+[\"'][^>]*(?:name|property)\\s*=\\s*[\"'](?:description|og:description)[\"'][^>]*>").find(html)
            ?: return null
        val content = Regex("(?is)content\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").find(m.value)
        val c = content?.groupValues?.get(2).orEmpty().ifBlank { content?.groupValues?.get(3).orEmpty() }
        return cleanText(c).takeIf { it.isNotBlank() }
    }

    private fun jsonLdBody(html: String): String? {
        if (!html.contains("ld+json")) return null
        var best = ""
        val re = Regex("(?is)<script[^>]+type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script\\s*>")
        for (m in re.findAll(html)) {
            val txt = m.groupValues[1].trim()
            if (txt.isEmpty()) continue
            val json = runCatching { if (txt.startsWith("[")) JSONArray(txt) else JSONObject(txt) }.getOrNull() ?: continue
            val body = findLongField(json, "articleBody") ?: findLongField(json, "description") ?: continue
            if (body.length > best.length) best = body
        }
        return best.takeIf { it.isNotBlank() }
    }

    private fun findLongField(o: Any?, key: String): String? {
        when (o) {
            is JSONObject -> {
                val v = o.optString(key, "")
                if (v.length >= 120) return v
                val ks = o.keys()
                while (ks.hasNext()) {
                    val k = ks.next()
                    if (k == key) continue
                    val r = findLongField(o.opt(k), key)
                    if (r != null) return r
                }
            }
            is JSONArray -> {
                for (i in 0 until o.length()) {
                    val r = findLongField(o.opt(i), key)
                    if (r != null) return r
                }
            }
        }
        return null
    }

    fun parse(html: String): Page {
        val title = runCatching { titleOf(html) }.getOrDefault("")
        var s = html
        s = s.replace(Regex("(?is)<!--.*?-->"), " ")
        s = s.replace(Regex("(?is)<head\\b[^>]*>.*?</head\\s*>"), " ")
        s = s.replace(
            Regex("(?is)<(script|style|noscript|svg|template|iframe|canvas|object|embed|form|button|select|textarea|dialog)\\b[^>]*>.*?</\\1\\s*>"),
            " "
        )
        s = s.replace(Regex("(?is)<(nav|aside|footer)\\b[^>]*>.*?</\\1\\s*>"), " ")
        val articles = Regex("(?is)<article\\b[^>]*>(.*?)</article\\s*>")
            .findAll(s).map { it.groupValues[1] }.toList()
        val artText = articles.maxByOrNull { it.length }?.let { blocksOf(it) }.orEmpty()
        val mainEl = Regex("(?is)<main\\b[^>]*>(.*?)</main\\s*>")
            .findAll(s).maxByOrNull { it.value.length }?.groupValues?.get(1)
        val mainElText = mainEl?.let { blocksOf(it) }.orEmpty()
        val body = Regex("(?is)<body\\b[^>]*>(.*?)</body\\s*>").find(s)?.groupValues?.get(1) ?: s
        val mainText = blocksOf(body)
        var text = when {
            artText.length >= 250 -> artText
            mainElText.length >= 200 -> mainElText
            mainText.length >= 80 -> mainText
            artText.isNotBlank() -> artText
            mainElText.isNotBlank() -> mainElText
            else -> fallbackText(body)
        }
        if (text.length < 400) {
            val ld = jsonLdBody(html)?.let { cleanText(it) }
            if (!ld.isNullOrBlank() && ld.length > text.length) text = ld
        }
        if (text.length < 80) {
            val desc = metaDescription(html)
            if (!desc.isNullOrBlank()) {
                text = if (text.isBlank()) desc else text + "\n\n" + desc
            }
        }
        return Page(title, text.trim().take(60000))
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
        val re = Regex("(?is)<(p|h[1-6]|li|blockquote|pre)\\b[^>]*>(.*?)</\\1\\s*>")
        for (m in re.findAll(fragment)) {
            val tag = m.groupValues[1].lowercase()
            val t = cleanInline(m.groupValues[2])
            val minLen = if (tag.startsWith("h") || tag == "li") 3 else 15
            if (t.length >= minLen) out.add(t)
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
            if (t.length >= 8) lines.add(t)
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
            .replace("&rlm;", "")
            .replace("&lrm;", "")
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
