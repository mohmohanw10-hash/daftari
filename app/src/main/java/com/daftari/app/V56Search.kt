package com.daftari.app

import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * نتيجة واحدة في البحث الشامل.
 * kind: note | shop | rec | image | file
 */
data class V56Hit(
    val kind: String,
    val title: String,
    val snippet: String,
    val at: Long,
    val docId: String = "",
    val fileName: String = "",
    val extra: String = ""
)

/**
 * فهرس البحث الشامل — بيتخزن في ملف JSON ويترمم جزئيًا:
 * الملاحظة اللي ما اتغيرتش من آخر مرة بتاخد نصها من الكاش على طول.
 * بيجمع: عنوان الملاحظة ونصها، بنود قوائم التسوق، أسماء الصور وملفات PDF
 * والتسجيلات المرفقة، ونصوص التفريغ والأسماء بتاعة التسجيلات.
 */
object V56Index {

    private const val CACHE_FILE = "search_index_v56.json"

    private fun cacheFile(ctx: Context): File =
        File(ctx.applicationContext.filesDir, CACHE_FILE)

    private fun readCache(ctx: Context): JSONObject {
        val f = cacheFile(ctx)
        if (!f.exists()) return JSONObject()
        return try {
            JSONObject(f.readText())
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun textOfDoc(d: Doc): String {
        val sb = StringBuilder(512)
        sb.append(d.title).append('\n')
        if (d.folder.isNotBlank()) sb.append("مجلد ").append(d.folder).append('\n')
        for (b in d.blocks) {
            if (b.text.isNotBlank()) sb.append(b.text).append('\n')
            if (b.ocrText.isNotBlank()) sb.append(b.ocrText).append('\n')
            if (b.rows.isNotEmpty()) {
                for (row in b.rows) sb.append(row.joinToString(" ")).append('\n')
            }
        }
        return sb.toString()
    }

    private fun arraysOfDoc(d: Doc): Triple<JSONArray, JSONArray, JSONArray> {
        val images = JSONArray()
        val files = JSONArray()
        val shop = JSONArray()
        for (b in d.blocks) {
            if (b.imageName.isNotBlank()) images.put(b.imageName)
            if (b.pdfName.isNotBlank()) files.put(b.pdfName)
            if (b.audioName.isNotBlank()) files.put(b.audioName)
            if (b.type == BlockType.CHECK && b.text.isNotBlank()) shop.put(b.text.trim())
        }
        return Triple(images, files, shop)
    }

    /** يبني/يحدث الفهرس ويرجعه. */
    fun build(ctx: Context): JSONObject {
        val old = readCache(ctx)
        val oldDocs = old.optJSONObject("docs") ?: JSONObject()
        val docs = JSONObject()
        val all = try {
            Documents.visible(ctx)
        } catch (e: Exception) {
            emptyList<Doc>()
        }
        for (d in all) {
            val prev = oldDocs.optJSONObject(d.id)
            if (prev != null && prev.optLong("u", -1L) == d.updatedAt &&
                prev.has("c") && prev.has("d")
            ) {
                docs.put(d.id, prev)
                continue
            }
            val o = JSONObject()
            o.put("u", d.updatedAt)
            o.put("c", d.createdAt)
            o.put("d", d.noteDate)
            o.put("t", d.displayTitle)
            o.put("x", textOfDoc(d))
            val (im, fl, sh) = arraysOfDoc(d)
            o.put("im", im)
            o.put("fl", fl)
            o.put("sh", sh)
            val tg = JSONArray()
            for (t in d.tags) tg.put(t)
            o.put("tg", tg)
            docs.put(d.id, o)
        }

        val recs = JSONObject()
        val list = try {
            Recordings.list(ctx)
        } catch (e: Exception) {
            emptyList<RecItem>()
        }
        for (r in list) {
            val o = JSONObject()
            o.put("c", r.created)
            o.put("n", r.name)
            o.put("x", r.name + "\n" + r.notes + "\n" + r.transcript)
            recs.put(r.file.name, o)
        }

        // ٥٫١٨: أصناف قائمة الأسعار (بالاسم وبالسعر)
        val prices = JSONArray()
        val flat = try {
            PriceStore.allItems(ctx)
        } catch (e: Exception) {
            emptyList<PriceFlat>()
        }
        for (f in flat) {
            val o = JSONObject()
            o.put("n", f.item.name)
            o.put("p", f.item.sell)
            o.put("u", f.item.unit)
            o.put("c", f.item.category)
            o.put("l", f.listName)
            o.put("lid", f.listId)
            o.put("id", f.item.id)
            o.put("at", f.item.updated)
            prices.put(o)
        }

        // ٥٫٢٠: جهات الاتصال السريعة (بالاسم أو بالرقم)
        val contacts = JSONArray()
        val qcs = try {
            QContactStore.load(ctx)
        } catch (e: Exception) {
            emptyList<QContact>()
        }
        for (c in qcs) {
            val o = JSONObject()
            o.put("id", c.id)
            o.put("n", c.name)
            o.put("p", c.phone)
            o.put("at", c.updated)
            contacts.put(o)
        }

        val out = JSONObject()
        out.put("docs", docs)
        out.put("recs", recs)
        out.put("prices", prices)
        out.put("contacts", contacts)
        out.put("at", System.currentTimeMillis())
        try {
            cacheFile(ctx).writeText(out.toString())
        } catch (e: Exception) {
            // الكاش مش ضروري — البحث يشتغل من غير ما يتخزن
        }
        return out
    }

    private fun stringsOf(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i, "")
            if (v.isNotBlank()) out.add(v)
        }
        return out
    }

    private fun dayKeyOf(ms: Long): String {
        if (ms <= 0L) return ""
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = ms
        return NoteDates.keyOf(cal)
    }

    /** البحث في كل حاجة. dateKey = YYYY-MM-DD يفلتر بالتاريخ، وtag = وسم الملاحظة. */
    fun search(
        ctx: Context,
        query: String,
        dateKey: String? = null,
        tag: String? = null
    ): List<V56Hit> {
        val q = query.trim()
        if (q.isEmpty() && dateKey == null && tag == null) return emptyList()
        val cache = build(ctx)
        val hits = ArrayList<V56Hit>()

        val docs = cache.optJSONObject("docs") ?: JSONObject()
        val ids = docs.keys()
        while (ids.hasNext()) {
            val id = ids.next()
            val o = docs.optJSONObject(id) ?: continue
            val title = o.optString("t", "").ifBlank { "بدون عنوان" }
            val at = o.optLong("u", 0L)
            val body = o.optString("x", "")
            if (tag != null) {
                val noteTags = stringsOf(o.optJSONArray("tg"))
                if (noteTags.none { ArText.norm(it) == ArText.norm(tag) }) continue
            }
            if (dateKey != null) {
                val createdKey = dayKeyOf(o.optLong("c", 0L))
                val noteKey = o.optString("d", "")
                if (createdKey != dateKey && noteKey != dateKey) continue
            }
            if (q.isEmpty()) {
                hits.add(
                    V56Hit(
                        "note",
                        title,
                        "ملاحظة" + (if (dateKey != null) " بتاريخ " + NoteDates.display(dateKey) else ""),
                        at,
                        id
                    )
                )
                continue
            }
            if (ArText.matches(title, q)) {
                hits.add(V56Hit("note", title, "العنوان فيه «$q»", at, id))
            } else if (ArText.matches(body, q)) {
                hits.add(V56Hit("note", title, ArText.snippet(body, q, 110), at, id))
            }
            for (item in stringsOf(o.optJSONArray("sh"))) {
                if (ArText.matches(item, q)) {
                    hits.add(V56Hit("shop", item, "بند في «$title»", at, id))
                }
            }
            for (name in stringsOf(o.optJSONArray("im"))) {
                if (ArText.matches(name, q)) {
                    hits.add(V56Hit("image", name, "صورة في «$title»", at, id))
                }
            }
            for (name in stringsOf(o.optJSONArray("fl"))) {
                if (ArText.matches(name, q)) {
                    hits.add(V56Hit("file", name, "مرفق في «$title»", at, id))
                }
            }
        }

        val recs = if (tag == null) cache.optJSONObject("recs") ?: JSONObject() else JSONObject()
        val names = recs.keys()
        while (names.hasNext()) {
            val fileName = names.next()
            val o = recs.optJSONObject(fileName) ?: continue
            val title = o.optString("n", fileName)
            val at = o.optLong("c", 0L)
            val body = o.optString("x", "")
            if (dateKey != null && dayKeyOf(at) != dateKey) continue
            if (q.isEmpty()) {
                hits.add(V56Hit("rec", title, "تسجيل بتاريخ " + NoteDates.display(dateKey ?: ""), at, fileName = fileName))
                continue
            }
            if (ArText.matches(title, q)) {
                hits.add(V56Hit("rec", title, "تسجيل صوتي", at, fileName = fileName))
            } else if (ArText.matches(body, q)) {
                hits.add(V56Hit("rec", title, ArText.snippet(body, q, 110), at, fileName = fileName))
            }
        }

        // ٥٫١٨: قائمة الأسعار — بالاسم أو بالسعر (رقم واحد أو مدى زي 20-40)
        val priceArr = cache.optJSONArray("prices")
        if (priceArr != null && q.isNotEmpty() && dateKey == null && tag == null) {
            val pq = PriceSearch.parse(q)
            val cur = try {
                PricePrefs.currency(ctx)
            } catch (e: Exception) {
                ""
            }
            for (i in 0 until priceArr.length()) {
                val o = priceArr.optJSONObject(i) ?: continue
                val name = o.optString("n", "")
                val price = o.optDouble("p", 0.0)
                val unit = o.optString("u", "")
                val cat = o.optString("c", "")
                val lname = o.optString("l", "")
                val hay = name + " " + cat + " " + lname + " " + unit
                val nameHit = ArText.matches(hay, q)
                val priceHit = (pq.exact != null || pq.min != null) && PriceSearch.matchesPrice(pq, price)
                if (nameHit || priceHit) {
                    val snippet = "🏷 " + lname + " — " + num(price, 2) + " " + cur +
                        (if (unit.isNotBlank()) " / " + unit else "")
                    hits.add(
                        V56Hit(
                            kind = "price",
                            title = name,
                            snippet = snippet,
                            at = o.optLong("at", 0L),
                            docId = o.optString("lid", ""),
                            extra = o.optString("id", "")
                        )
                    )
                }
            }
        }

        // ٥٫٢٠: جهات الاتصال السريعة — بالاسم أو بالرقم (بيتجاهل المسافات والشرطات)
        val contactArr = cache.optJSONArray("contacts")
        if (contactArr != null && q.isNotEmpty() && dateKey == null && tag == null) {
            val qdig = QPhone.digitsOnly(q)
            for (i in 0 until contactArr.length()) {
                val o = contactArr.optJSONObject(i) ?: continue
                val name = o.optString("n", "")
                val phone = o.optString("p", "")
                val nameHit = ArText.matches(name, q)
                val phoneHit = qdig.length >= 2 && QPhone.digitsOnly(phone).contains(qdig)
                if (nameHit || phoneHit) {
                    hits.add(
                        V56Hit(
                            kind = "contact",
                            title = name.ifBlank { phone },
                            snippet = "📞 " + phone,
                            at = o.optLong("at", 0L),
                            docId = o.optString("id", "")
                        )
                    )
                }
            }
        }

        // ٥٫٢٦: روابطي — بالعنوان أو اسم الموقع أو نص الصفحة
        if (q.isNotEmpty() && dateKey == null && tag == null) {
            for (l in runCatching { Links.all(ctx) }.getOrDefault(emptyList())) {
                val hit = ArText.matches(l.title, q) || ArText.matches(l.domain, q) ||
                    ArText.matches(l.url, q) || ArText.matches(l.text, q)
                if (hit) {
                    hits.add(
                        V56Hit(
                            kind = "link",
                            title = if (l.title.isBlank() || l.title == l.url) l.domain else l.title,
                            snippet = "🔗 " + l.domain,
                            at = l.date,
                            docId = l.id,
                            extra = l.url
                        )
                    )
                }
            }
        }

        // ٥٫٤١: حافظة النصوص — البحث في النصوص المنسوخة المحفوظة
        if (q.isNotEmpty() && dateKey == null && tag == null) {
            for (e in runCatching { ClipStore.load(ctx) }.getOrDefault(emptyList())) {
                if (ArText.matches(e.text, q)) {
                    val firstLine = e.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    hits.add(
                        V56Hit(
                            kind = "clip",
                            title = firstLine.take(40).ifBlank { "نص منسوخ" },
                            snippet = "📋 " + ArText.snippet(e.text, q, 110),
                            at = e.time,
                            docId = e.id
                        )
                    )
                }
            }
        }

        return hits.sortedWith(compareBy<V56Hit>({ kindRank(it.kind) }, { -it.at }))
    }

    fun kindRank(kind: String): Int = when (kind) {
        "note" -> 0
        "shop" -> 1
        "price" -> 2
        "contact" -> 3
        "clip" -> 4
        "link" -> 4
        "rec" -> 5
        "image" -> 5
        else -> 6
    }

    fun kindLabel(kind: String): String = when (kind) {
        "note" -> "ملاحظات"
        "shop" -> "بنود تسوق"
        "price" -> "قائمة أسعار"
        "clip" -> "حافظة النصوص"
        "link" -> "روابطي"
        "contact" -> "جهات اتصال"
        "rec" -> "تسجيلات وتفريغات"
        "image" -> "صور"
        else -> "ملفات"
    }

    fun kindEmoji(kind: String): String = when (kind) {
        "note" -> "📝"
        "shop" -> "🛒"
        "price" -> "🏷"
        "clip" -> "📋"
        "link" -> "🔗"
        "contact" -> "📞"
        "rec" -> "🎙"
        "image" -> "🖼"
        else -> "📎"
    }
}

/** فتح نتيجة في مكانها: الملاحظة في المحرر، والتسجيل في المسجل. */
fun v56OpenHit(ctx: Context, hit: V56Hit) {
    try {
        val intent = Intent(ctx, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (hit.kind == "rec") {
            intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_RECORDER)
        } else if (hit.kind == "price") {
            intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            intent.putExtra(MainActivity.EXTRA_SUBTAB, "pricelist")
        } else if (hit.kind == "contact") {
            intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            intent.putExtra(MainActivity.EXTRA_SUBTAB, "quickcontacts")
        } else if (hit.kind == "clip") {
            intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            intent.putExtra(MainActivity.EXTRA_SUBTAB, "clipboard")
        } else if (hit.kind == "link") {
            intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            intent.putExtra(MainActivity.EXTRA_SUBTAB, "links")
            intent.putExtra(MainActivity.EXTRA_OPEN_LINK, hit.extra)
        } else {
            intent.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
            intent.putExtra(MainActivity.EXTRA_OPEN_DOC, hit.docId)
        }
        ctx.startActivity(intent)
    } catch (e: Exception) {
        ToastCompat.show(ctx, "مش قادر أفتح العنصر ده")
    }
}

/** شاشة البحث الشامل: خانة بحث جاهزة للكتابة، والنتايج مجمعة بالنوع. */
@Composable
fun V56SearchPane(initialQuery: String = "", onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val view = LocalView.current

    var query by remember { mutableStateOf(initialQuery) }
    var hits by remember { mutableStateOf<List<V56Hit>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var ran by remember { mutableStateOf(false) }
    var dateFilter by remember { mutableStateOf<String?>(null) }
    var showDateDialog by remember { mutableStateOf(false) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    val allTags = remember {
        runCatching { Documents.list(context).flatMap { it.tags } }
            .getOrDefault(emptyList())
            .distinct()
    }

    // ٥٫٢١: نتايج فورية وإنت بتكتب — البحث بيبدأ لوحده بعد وقفة قصيرة (بدون زرار)
    LaunchedEffect(query, dateFilter, tagFilter) {
        val q = query.trim()
        if (q.isEmpty() && dateFilter == null && tagFilter == null) {
            hits = emptyList()
            ran = false
            busy = false
            return@LaunchedEffect
        }
        if (q.isNotEmpty()) delay(200)
        busy = true
        val found = withContext(Dispatchers.IO) {
            runCatching { V56Index.search(context, q, dateFilter, tagFilter) }
                .getOrDefault(emptyList())
        }
        hits = found
        busy = false
        ran = true
    }

    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focus.requestFocus() }
        delay(250)
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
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
                "بحث في كل حاجة",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                textStyle = dirTextStyle(query),
                onValueChange = { query = it },
                label = { Text("اكتب كلمة: ملاحظة، تفريغ، اسم ملف، بند تسوق، صنف أو سعر") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.keepInViewOnFocus()
                    .weight(1f)
                    .focusRequester(focus)
            )
            TextButton(onClick = { showDateDialog = true }) {
                Text(if (dateFilter == null) "📅 التاريخ" else "📅 " + NoteDates.display(dateFilter ?: ""))
            }
        }
        if (dateFilter != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "كل اللي في يوم " + NoteDates.display(dateFilter ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { dateFilter = null }) { Text("✕ مسح التاريخ") }
            }
        }
        if (allTags.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("وسم:", style = MaterialTheme.typography.labelSmall)
                for (t in allTags) {
                    val tf = tagFilter
                    val on = tf != null && ArText.norm(tf) == ArText.norm(t)
                    FilterChip(
                        selected = on,
                        onClick = { tagFilter = if (on) null else t },
                        label = { Text("#" + t, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
        if (showDateDialog) {
            var pickCal by remember(showDateDialog) {
                mutableStateOf(
                    NoteDates.calOf(dateFilter ?: NoteDates.todayKey())
                )
            }
            AlertDialog(
                onDismissRequest = { showDateDialog = false },
                title = { Text("بحث بتاريخ يوم") },
                text = {
                    Column {
                        Text(
                            "اختار اليوم اللي تدور فيه — هيرجع الملاحظات اللي تاريخها أو إنشاؤها في اليوم ده والتسجيلات اللي فيه.",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Spacer(Modifier.height(6.dp))
                        V56DateDropdown(
                            label = "اليوم",
                            value = pickCal.get(java.util.Calendar.DAY_OF_MONTH).toString(),
                            options = (1..pickCal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)).map { it.toString() to it.toString() }
                        ) { key ->
                            val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                            c.set(java.util.Calendar.DAY_OF_MONTH, key.toIntOrNull() ?: 1)
                            pickCal = c
                        }
                        V56DateDropdown(
                            label = "الشهر",
                            value = NoteDates.monthName(pickCal),
                            options = NoteDates.monthNames.mapIndexed { idx, n -> idx.toString() to n }
                        ) { key ->
                            val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                            c.set(java.util.Calendar.MONTH, key.toIntOrNull() ?: 0)
                            val max = c.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
                            if (c.get(java.util.Calendar.DAY_OF_MONTH) > max) c.set(java.util.Calendar.DAY_OF_MONTH, max)
                            pickCal = c
                        }
                        V56DateDropdown(
                            label = "السنة",
                            value = pickCal.get(java.util.Calendar.YEAR).toString(),
                            options = ((pickCal.get(java.util.Calendar.YEAR) - 3)..(pickCal.get(java.util.Calendar.YEAR) + 5)).map { it.toString() to it.toString() }
                        ) { key ->
                            val c = java.util.Calendar.getInstance().apply { timeInMillis = pickCal.timeInMillis }
                            c.set(java.util.Calendar.YEAR, key.toIntOrNull() ?: pickCal.get(java.util.Calendar.YEAR))
                            pickCal = c
                        }
                        Text(
                            "اليوم المختار: " + NoteDates.weekdayName(pickCal) + " " +
                                String.format(
                                    java.util.Locale.US, "%02d-%02d-%04d",
                                    pickCal.get(java.util.Calendar.DAY_OF_MONTH),
                                    pickCal.get(java.util.Calendar.MONTH) + 1,
                                    pickCal.get(java.util.Calendar.YEAR)
                                ),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                },
                confirmButton = {
                    Row {
                        if (dateFilter != null) {
                            TextButton(onClick = {
                                dateFilter = null
                                showDateDialog = false
                            }) { Text("مسح") }
                        }
                        TextButton(onClick = {
                            dateFilter = NoteDates.keyOf(pickCal)
                            showDateDialog = false
                        }) { Text("دوّر") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDateDialog = false }) { Text("إلغاء") }
                }
            )
        }

        if (busy) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.width(18.dp).height(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("بدور…", style = MaterialTheme.typography.labelMedium)
            }
        }

        val grouped = hits.groupBy { it.kind }
        val order = listOf("note", "shop", "price", "contact", "clip", "rec", "image", "file")

        if (ran && hits.isEmpty() && !busy) {
            Text(
                "مفيش نتايج للكلمة دي",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(14.dp)
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (hits.isEmpty() && !ran && !busy) {
                item {
                    Text(
                        "بيدور في: عناوين الملاحظات ونصوصها، بنود قوائم التسوق، أصناف قائمة الأسعار " +
                            "(بالاسم أو بالسعر)، جهات الاتصال السريعة (بالاسم أو الرقم)، أسماء الصور وملفات PDF، وأسماء التسجيلات ونصوص تفريغها. " +
                            "وزرار «📅 التاريخ» اللي جنب الخانة بيجيب كل الملاحظات والتسجيلات اللي في يوم معين (ويشتغل مع الكلام المكتوب). " +
                            "وبيدور كمان في النصوص المنسوخة (حافظة النصوص). " +
                            "لو الصورة اتقرأ منها نص (OCR) النص ده جوه الملاحظة وبيتلاقى هنا كمان.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
            for (kind in order) {
                val list = grouped[kind] ?: continue
                item(key = "h_" + kind) {
                    Text(
                        V56Index.kindEmoji(kind) + "  " + V56Index.kindLabel(kind) + " (" + list.size + ")",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                }
                items(list, key = { it.kind + "_" + it.docId + "_" + it.title + "_" + it.at }) { hit ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .clickable { v56OpenHit(context, hit) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(
                                hit.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (hit.snippet.isNotBlank()) {
                                Text(
                                    hit.snippet,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (hit.at > 0L) {
                                Text(
                                    Tools.date(hit.at) + " • " + Tools.clock(hit.at),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun V56DateDropdown(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.7f))
        Box(Modifier.weight(1.3f)) {
            OutlinedButton(onClick = { open = true }) { Text(value + " ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((k, lab) in options) {
                    DropdownMenuItem(
                        text = { Text(lab) },
                        onClick = {
                            open = false
                            onPick(k)
                        }
                    )
                }
            }
        }
    }
}

/** بطاقة الدليل الخاصة بالبحث الشامل — بتستخدمها شاشة دليل ٥٫٦. */
object V56HelpSearch {
    const val TITLE = "البحث الشامل"
    const val KEYWORDS = "بحث شامل تفريغ OCR صور ملفات تسوق"
    const val BODY = "خانة بحث واحدة بتدور في كل حاجة: عناوين الملاحظات ونصوصها، " +
        "بنود قوائم التسوق، جهات الاتصال السريعة (بالاسم أو الرقم)، أسماء الصور وملفات PDF المرفقة، وأسماء التسجيلات ونصوص " +
        "تفريغها (والنص اللي اتقرأ من الصور OCR بيتحفظ جوه الملاحظة فبيتلاقى هنا). " +
        "النتايج مجمعة بالنوع والأحدث الأول، ودوسة واحدة بتفتح العنصر. " +
        "من فقاعة النظام: «بحث في كل حاجة». وفي تبويب الأدوات: أداة «بحث في كل حاجة». وفيه زر «📅 التاريخ» جنب الخانة يجيب كل الملاحظات والتسجيلات اللي في يوم معين."
}

/** Surface مساعدة عشان الشاشة تبان لو اتفتحت لوحدها. */
@Composable
fun V56Standalone(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}
