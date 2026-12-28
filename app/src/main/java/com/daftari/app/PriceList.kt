package com.daftari.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** سطر في سجل تغيّر السعر. */
data class PriceHist(val old: Double, val new: Double, val at: Long)

/** صنف في قائمة الأسعار. */
data class PriceItem(
    val id: String,
    val name: String,
    val sell: Double,
    val buy: Double? = null,
    val unit: String = "",
    val category: String = "",
    val note: String = "",
    val updated: Long = 0L,
    val history: List<PriceHist> = emptyList(),
    val alertAbove: Double? = null
) {
    val hasProfit: Boolean get() = buy != null && buy > 0.0
    val margin: Double? get() = if (hasProfit) sell - (buy ?: 0.0) else null
    val marginPct: Double? get() = if (hasProfit) (sell - (buy ?: 0.0)) / (buy ?: 1.0) * 100.0 else null
}

/** قائمة أسعار باسمها. */
data class PriceListData(
    val id: String,
    val name: String,
    val items: List<PriceItem> = emptyList()
)

/** صنف مع اسم القائمة اللي هو فيها. */
data class PriceFlat(
    val listId: String,
    val listName: String,
    val item: PriceItem
)

/** تخزين قوائم الأسعار في JSON محلي في filesDir. */
object PriceStore {

    private const val FILE = "pricelists.json"

    private fun file(ctx: Context): File = File(ctx.applicationContext.filesDir, FILE)

    fun newId(prefix: String): String {
        val t = System.currentTimeMillis().toString(36)
        val r = (100 + (Math.random() * 900).toInt()).toString(36)
        return prefix + "_" + t + r
    }

    private fun parseItem(o: JSONObject): PriceItem {
        val hist = ArrayList<PriceHist>()
        val ha = o.optJSONArray("history")
        if (ha != null) {
            for (i in 0 until ha.length()) {
                val ho = ha.optJSONObject(i) ?: continue
                hist.add(PriceHist(ho.optDouble("old", 0.0), ho.optDouble("new", 0.0), ho.optLong("at", 0L)))
            }
        }
        return PriceItem(
            id = o.optString("id", newId("i")),
            name = o.optString("name", ""),
            sell = o.optDouble("sell", 0.0),
            buy = if (o.has("buy") && !o.isNull("buy")) o.optDouble("buy", 0.0) else null,
            unit = o.optString("unit", ""),
            category = o.optString("category", ""),
            note = o.optString("note", ""),
            updated = o.optLong("updated", 0L),
            history = hist,
            alertAbove = if (o.has("alert") && !o.isNull("alert")) o.optDouble("alert", 0.0) else null
        )
    }

    private fun itemJson(it: PriceItem): JSONObject {
        val o = JSONObject()
        o.put("id", it.id)
        o.put("name", it.name)
        o.put("sell", it.sell)
        if (it.buy != null) o.put("buy", it.buy) else o.put("buy", JSONObject.NULL)
        o.put("unit", it.unit)
        o.put("category", it.category)
        o.put("note", it.note)
        o.put("updated", it.updated)
        if (it.alertAbove != null) o.put("alert", it.alertAbove) else o.put("alert", JSONObject.NULL)
        val ha = JSONArray()
        for (h in it.history) {
            val ho = JSONObject()
            ho.put("old", h.old)
            ho.put("new", h.new)
            ho.put("at", h.at)
            ha.put(ho)
        }
        o.put("history", ha)
        return o
    }

    fun load(ctx: Context): List<PriceListData> {
        val f = file(ctx)
        if (!f.exists()) return listOf(PriceListData("default", "قائمتي", emptyList()))
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<PriceListData>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val items = ArrayList<PriceItem>()
                val ia = o.optJSONArray("items")
                if (ia != null) {
                    for (j in 0 until ia.length()) {
                        val io = ia.optJSONObject(j) ?: continue
                        items.add(parseItem(io))
                    }
                }
                out.add(
                    PriceListData(
                        id = o.optString("id", newId("l")),
                        name = o.optString("name", "قائمة"),
                        items = items
                    )
                )
            }
            if (out.isEmpty()) listOf(PriceListData("default", "قائمتي", emptyList())) else out
        } catch (e: Exception) {
            listOf(PriceListData("default", "قائمتي", emptyList()))
        }
    }

    fun save(ctx: Context, lists: List<PriceListData>) {
        try {
            val arr = JSONArray()
            for (l in lists) {
                val o = JSONObject()
                o.put("id", l.id)
                o.put("name", l.name)
                val ia = JSONArray()
                for (it in l.items) ia.put(itemJson(it))
                o.put("items", ia)
                arr.put(o)
            }
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
        runCatching { PriceListWidget.updateAll(ctx) }
    }

    fun allItems(ctx: Context): List<PriceFlat> {
        val out = ArrayList<PriceFlat>()
        for (l in load(ctx)) {
            for (it in l.items) out.add(PriceFlat(l.id, l.name, it))
        }
        return out
    }

    fun categories(lists: List<PriceListData>): List<String> {
        val set = LinkedHashSet<String>()
        for (l in lists) for (it in l.items) if (it.category.isNotBlank()) set.add(it.category.trim())
        return set.sortedBy { ArText.norm(it) }
    }

    fun addList(ctx: Context, name: String): List<PriceListData> {
        val lists = load(ctx).toMutableList()
        lists.add(PriceListData(newId("l"), name.trim().ifBlank { "قائمة جديدة" }, emptyList()))
        save(ctx, lists)
        return lists
    }

    fun renameList(ctx: Context, listId: String, name: String): List<PriceListData> {
        val lists = load(ctx).map {
            if (it.id == listId) it.copy(name = name.trim().ifBlank { it.name }) else it
        }
        save(ctx, lists)
        return lists
    }

    fun deleteList(ctx: Context, listId: String): List<PriceListData> {
        val cur = load(ctx)
        if (cur.size <= 1) return cur
        val lists = cur.filter { it.id != listId }
        save(ctx, lists)
        return lists
    }

    fun duplicateList(ctx: Context, listId: String): List<PriceListData> {
        val lists = load(ctx).toMutableList()
        val src = lists.firstOrNull { it.id == listId } ?: return lists
        val copy = src.copy(
            id = newId("l"),
            name = src.name + " (نسخة)",
            items = src.items.map { it.copy(id = newId("i")) }
        )
        lists.add(copy)
        save(ctx, lists)
        return lists
    }

    fun addItem(ctx: Context, listId: String, item: PriceItem): List<PriceListData> {
        return addItems(ctx, listId, listOf(item))
    }

    fun addItems(ctx: Context, listId: String, items: List<PriceItem>): List<PriceListData> {
        val lists = load(ctx).toMutableList()
        val idx = lists.indexOfFirst { it.id == listId }.let { if (it < 0) 0 else it }
        val target = lists[idx]
        lists[idx] = target.copy(items = target.items + items)
        save(ctx, lists)
        return lists
    }

    fun updateItem(ctx: Context, listId: String, item: PriceItem): List<PriceListData> {
        val lists = load(ctx).map { l ->
            if (l.id != listId) l
            else l.copy(items = l.items.map { if (it.id == item.id) item else it })
        }
        save(ctx, lists)
        return lists
    }

    fun deleteItem(ctx: Context, listId: String, itemId: String): List<PriceListData> {
        val lists = load(ctx).map { l ->
            if (l.id != listId) l
            else l.copy(items = l.items.filter { it.id != itemId })
        }
        save(ctx, lists)
        return lists
    }

    /** يغيّر سعر البيع ويسجّل التغيّر في السجل، ولو عدّى حد التنبيه يبعت إشعار. */
    fun changePrice(ctx: Context, listId: String, item: PriceItem, newSell: Double): PriceItem {
        val at = System.currentTimeMillis()
        val hist = if (newSell != item.sell) {
            item.history + PriceHist(item.sell, newSell, at)
        } else item.history
        val updated = item.copy(sell = newSell, updated = at, history = hist)
        updateItem(ctx, listId, updated)
        val limit = updated.alertAbove
        if (limit != null && newSell > limit && item.sell <= limit) {
            PriceAlerts.notifyPrice(ctx, updated)
        }
        return updated
    }

    fun findList(lists: List<PriceListData>, id: String): PriceListData? =
        lists.firstOrNull { it.id == id }
}

/** إعدادات قائمة الأسعار — محفوظة في SharedPreferences مستقلة. */
object PricePrefs {

    val COLOR_NAMES = listOf("أخضر", "أزرق", "برتقالي", "بنفسجي", "وردي", "فيروزي", "مرجاني", "لافندر")
    val COLOR_VALUES = listOf(
        0xFF4FD39A, 0xFF64B5F6, 0xFFFFB74D, 0xFFBA68C8,
        0xFFF06292, 0xFF4DB6AC, 0xFFFF8A65, 0xFF9575CD
    ).map { it.toInt() }

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_pricelist", Context.MODE_PRIVATE)

    fun showUnit(ctx: Context): Boolean = sp(ctx).getBoolean("show_unit", true)
    fun setShowUnit(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_unit", v).apply()

    fun showCategory(ctx: Context): Boolean = sp(ctx).getBoolean("show_cat", true)
    fun setShowCategory(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_cat", v).apply()

    fun showNote(ctx: Context): Boolean = sp(ctx).getBoolean("show_note", true)
    fun setShowNote(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_note", v).apply()

    fun showBuy(ctx: Context): Boolean = sp(ctx).getBoolean("show_buy", true)
    fun setShowBuy(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_buy", v).apply()

    fun currency(ctx: Context): String = sp(ctx).getString("currency", "ج.م") ?: "ج.م"
    fun setCurrency(ctx: Context, v: String) = sp(ctx).edit().putString("currency", v.trim().take(8)).apply()

    fun defaultUnit(ctx: Context): String = sp(ctx).getString("default_unit", "قطعة") ?: "قطعة"
    fun setDefaultUnit(ctx: Context, v: String) = sp(ctx).edit().putString("default_unit", v.trim().take(16)).apply()

    fun defaultSort(ctx: Context): String = sp(ctx).getString("default_sort", "recent") ?: "recent"
    fun setDefaultSort(ctx: Context, v: String) = sp(ctx).edit().putString("default_sort", v).apply()

    fun cardView(ctx: Context): Boolean = sp(ctx).getBoolean("card_view", true)
    fun setCardView(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("card_view", v).apply()

    fun fontSize(ctx: Context): Float = sp(ctx).getFloat("font_size", 15f).coerceIn(11f, 24f)
    fun setFontSize(ctx: Context, v: Float) = sp(ctx).edit().putFloat("font_size", v.coerceIn(11f, 24f)).apply()

    fun stepA(ctx: Context): Double = sp(ctx).getFloat("step_a", 2f).toDouble().let { if (it <= 0.0) 2.0 else it }
    fun setStepA(ctx: Context, v: Double) = sp(ctx).edit().putFloat("step_a", v.toFloat()).apply()

    fun stepB(ctx: Context): Double = sp(ctx).getFloat("step_b", 5f).toDouble().let { if (it <= 0.0) 5.0 else it }
    fun setStepB(ctx: Context, v: Double) = sp(ctx).edit().putFloat("step_b", v.toFloat()).apply()

    private fun colors(ctx: Context): JSONObject = try {
        JSONObject(sp(ctx).getString("cat_colors", "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    fun defaultColorIndex(ctx: Context): Int = colors(ctx).optInt("__default", 0).coerceIn(0, COLOR_VALUES.size - 1)

    fun cycleDefaultColor(ctx: Context) {
        val c = colors(ctx)
        val next = (c.optInt("__default", 0) + 1) % COLOR_VALUES.size
        c.put("__default", next)
        sp(ctx).edit().putString("cat_colors", c.toString()).apply()
    }

    fun categoryColorIndex(ctx: Context, category: String): Int {
        val c = colors(ctx)
        val key = "c_" + ArText.norm(category.trim())
        return c.optInt(key, defaultColorIndex(ctx)).coerceIn(0, COLOR_VALUES.size - 1)
    }

    fun cycleCategoryColor(ctx: Context, category: String) {
        val c = colors(ctx)
        val key = "c_" + ArText.norm(category.trim())
        val next = (c.optInt(key, defaultColorIndex(ctx)) + 1) % COLOR_VALUES.size
        c.put(key, next)
        sp(ctx).edit().putString("cat_colors", c.toString()).apply()
    }

    fun colorOf(ctx: Context, category: String): Int =
        COLOR_VALUES[categoryColorIndex(ctx, category)]
}

/** بحث قائمة الأسعار: بالاسم أو بالسعر، ومدى زي «20-40» أو «من 20 إلى 40». */
object PriceSearch {

    data class Q(
        val text: String = "",
        val exact: Double? = null,
        val min: Double? = null,
        val max: Double? = null
    )

    private fun normalizeDigits(s: String): String {
        // ٥٫١٩: نفس تطبيع ArText (أرقام عربية/فارسية لاتينية + الهمزة المستقلة)
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val c = when (ch) {
                in '٠'..'٩' -> '0' + (ch - '٠')
                in '۰'..'۹' -> '0' + (ch - '۰')
                '٫' -> '.'
                else -> ch
            }
            if (c == 'ء') continue
            sb.append(c)
        }
        return sb.toString()
    }

    fun parse(raw: String): Q {
        var s = normalizeDigits(raw).trim()
        if (s.isEmpty()) return Q()
        var min: Double? = null
        var max: Double? = null
        var exact: Double? = null

        val range1 = Regex("(-?\\d+(?:\\.\\d+)?)\\s*[-–—]\\s*(-?\\d+(?:\\.\\d+)?)").find(s)
        val range2 = Regex("(?:من|بين)\\s*(-?\\d+(?:\\.\\d+)?)\\s*(?:إلى|الى|لحد|ل|و)\\s*(-?\\d+(?:\\.\\d+)?)").find(s)
        val range = range1 ?: range2
        if (range != null) {
            val a = range.groupValues[1].toDoubleOrNull()
            val b = range.groupValues[2].toDoubleOrNull()
            if (a != null && b != null) {
                min = kotlin.math.min(a, b)
                max = kotlin.math.max(a, b)
                s = s.removeRange(range.range).trim()
            }
        }
        if (min == null) {
            val single = Regex("(?<![\\d.])(-?\\d+(?:\\.\\d+)?)(?![\\d.])").find(s)
            if (single != null) {
                exact = single.groupValues[1].toDoubleOrNull()
                s = s.removeRange(single.range).trim()
            }
        }
        return Q(text = s, exact = exact, min = min, max = max)
    }

    fun matchesPrice(q: Q, price: Double): Boolean {
        if (q.min != null && q.max != null) {
            return price >= (q.min - 0.0001) && price <= (q.max + 0.0001)
        }
        if (q.exact != null) {
            return kotlin.math.abs(price - q.exact) < 0.005
        }
        return true
    }

    fun matches(q: Q, item: PriceItem, listName: String): Boolean {
        if (!matchesPrice(q, item.sell)) return false
        val t = q.text.trim()
        if (t.isEmpty()) return true
        val hay = item.name + " " + item.category + " " + item.note + " " + listName + " " + item.unit
        val nHay = ArText.norm(hay)
        return ArText.norm(t).split(" ").filter { it.isNotBlank() }.all { nHay.contains(it) }
    }
}

/** تنبيه السعر: زرار «نبيهني لو السعر زاد عن X» — إشعار لما السعر يعدّي الحد. */
object PriceAlerts {

    const val CHANNEL = "price_alerts_v518"

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(
            CHANNEL,
            "تنبيهات قائمة الأسعار",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "إشعار لما سعر صنف يزيد عن الحد اللي حددته"
        }
        nm.createNotificationChannel(ch)
    }

    fun notifyPrice(ctx: Context, item: PriceItem) {
        try {
            ensureChannel(ctx)
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val intent = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                putExtra(MainActivity.EXTRA_SUBTAB, "pricelist")
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getActivity(ctx, 6040, intent, flags)
            val cur = PricePrefs.currency(ctx)
            val limit = item.alertAbove ?: 0.0
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("السعر زاد عن الحد")
                .setContentText(item.name + ": " + num(item.sell, 2) + " " + cur + " (الحد " + num(limit, 2) + " " + cur + ")")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(6060 + (item.id.hashCode() and 0xFF), n)
        } catch (e: Exception) {
        }
    }
}

/** تصدير قائمة الأسعار: نص، صورة PNG، وملف Excel حقيقي (OOXML)، واستيراد CSV/نص. */
object PriceShare {

    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private fun safe(name: String): String {
        val s = name.trim().replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").take(40)
        return if (s.isBlank()) "قائمة-أسعار" else s
    }

    fun asText(ctx: Context, title: String, items: List<PriceItem>): String {
        val cur = PricePrefs.currency(ctx)
        val sb = StringBuilder()
        sb.append("قائمة أسعار — ").append(title).append('\n')
        sb.append(Tools.stamp(System.currentTimeMillis())).append('\n')
        sb.append("────────────────\n")
        for (it in items) {
            sb.append("• ").append(it.name).append(": ").append(num(it.sell, 2)).append(' ').append(cur)
            if (it.unit.isNotBlank()) sb.append(" / ").append(it.unit)
            if (it.category.isNotBlank()) sb.append(" [").append(it.category).append(']')
            if (it.hasProfit) {
                sb.append(" — ربح ").append(num(it.margin ?: 0.0, 2)).append(" (")
                sb.append(num(it.marginPct ?: 0.0, 1)).append("٪)")
            }
            if (it.note.isNotBlank()) sb.append(" • ").append(it.note)
            sb.append('\n')
        }
        if (items.isEmpty()) sb.append("مفيش أصناف في القائمة\n")
        return sb.toString()
    }

    private fun chooser(ctx: Context, intent: Intent, title: String) {
        try {
            val c = Intent.createChooser(intent, title)
            c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(c)
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أشارك الملف", true)
        }
    }

    fun shareText(ctx: Context, title: String, items: List<PriceItem>) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "قائمة أسعار — " + title)
            putExtra(Intent.EXTRA_TEXT, asText(ctx, title, items))
        }
        chooser(ctx, send, "مشاركة القائمة كنص")
    }

    fun shareImage(ctx: Context, title: String, items: List<PriceItem>) {
        try {
            val cur = PricePrefs.currency(ctx)
            val width = 1080
            val lines = ArrayList<Pair<String, Boolean>>()
            lines.add(("قائمة أسعار — " + title) to true)
            lines.add(Tools.stamp(System.currentTimeMillis()) to false)
            for (it in items.take(80)) {
                val sb = StringBuilder()
                sb.append(it.name).append(": ").append(num(it.sell, 2)).append(' ').append(cur)
                if (it.unit.isNotBlank()) sb.append(" / ").append(it.unit)
                if (it.hasProfit) {
                    sb.append("  (ربح ").append(num(it.margin ?: 0.0, 2)).append(" • ").append(num(it.marginPct ?: 0.0, 1)).append("٪)")
                }
                lines.add(sb.toString() to false)
            }
            if (items.size > 80) lines.add(("وغيرهم " + (items.size - 80) + " صنف") to false)
            if (items.isEmpty()) lines.add("مفيش أصناف في القائمة" to false)

            val rowH = 56
            val height = 60 + lines.size * rowH + 40
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(Color.parseColor("#0F1A16"))
            val titlePaint = Paint().apply {
                isAntiAlias = true
                color = Color.parseColor("#B9F0D8")
                textSize = 44f
                typeface = Typeface.DEFAULT_BOLD
            }
            val bodyPaint = Paint().apply {
                isAntiAlias = true
                color = Color.parseColor("#E9F2EE")
                textSize = 32f
            }
            var y = 72f
            for ((text, isTitle) in lines) {
                val p = if (isTitle) titlePaint else bodyPaint
                var t = text
                val maxW = width - 80f
                if (p.measureText(t) > maxW) {
                    while (t.length > 4 && p.measureText(t + "…") > maxW) t = t.dropLast(1)
                    t += "…"
                }
                val x = width - 40f - p.measureText(t)
                c.drawText(t, x, y, p)
                y += if (isTitle) rowH + 16 else rowH
            }
            val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
            val f = File(dir, safe(title) + ".png")
            java.io.FileOutputStream(f).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bmp.recycle()
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            chooser(ctx, send, "مشاركة القائمة كصورة")
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أطلع الصورة", true)
        }
    }

    private data class SheetCell(val text: String, val number: Boolean = false)

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun colName(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
            if (n < 0) break
        }
        return sb.toString()
    }

    private fun sheetXml(rows: List<List<SheetCell>>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        rows.forEachIndexed { r, cells ->
            val rn = r + 1
            sb.append("<row r=\"").append(rn).append("\">")
            cells.forEachIndexed { c, cell ->
                val ref = colName(c) + rn
                if (cell.number) {
                    sb.append("<c r=\"").append(ref).append("\"><v>").append(cell.text).append("</v></c>")
                } else {
                    sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(esc(cell.text)).append("</t></is></c>")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    fun shareXlsx(ctx: Context, title: String, items: List<PriceItem>) {
        try {
            val cur = PricePrefs.currency(ctx)
            val rows = ArrayList<List<SheetCell>>()
            rows.add(
                listOf(
                    SheetCell("الاسم"), SheetCell("سعر البيع"), SheetCell("سعر الشراء"),
                    SheetCell("الربح"), SheetCell("نسبة الربح %"), SheetCell("الوحدة"),
                    SheetCell("التصنيف"), SheetCell("ملاحظة"), SheetCell("آخر تحديث"),
                    SheetCell("تنبيه فوق")
                )
            )
            for (it in items) {
                val cells = ArrayList<SheetCell>()
                cells.add(SheetCell(it.name))
                cells.add(SheetCell(num(it.sell, 4), true))
                if (it.buy != null) cells.add(SheetCell(num(it.buy, 4), true)) else cells.add(SheetCell(""))
                if (it.hasProfit) {
                    cells.add(SheetCell(num(it.margin ?: 0.0, 4), true))
                    cells.add(SheetCell(num(it.marginPct ?: 0.0, 2), true))
                } else {
                    cells.add(SheetCell(""))
                    cells.add(SheetCell(""))
                }
                cells.add(SheetCell(it.unit))
                cells.add(SheetCell(it.category))
                cells.add(SheetCell(it.note))
                cells.add(SheetCell(Tools.stamp(it.updated)))
                if (it.alertAbove != null) cells.add(SheetCell(num(it.alertAbove, 4), true))
                else cells.add(SheetCell(""))
                rows.add(cells)
            }

            val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
                "</Types>"
            val rootRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                "</Relationships>"
            val workbook = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                "<sheets><sheet name=\"قائمة الأسعار\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"
            val wbRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                "</Relationships>"

            val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
            val f = File(dir, safe(title) + ".xlsx")
            ZipOutputStream(f.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("[Content_Types].xml"))
                zip.write(contentTypes.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("_rels/.rels"))
                zip.write(rootRels.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/workbook.xml"))
                zip.write(workbook.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
                zip.write(wbRels.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zip.write(sheetXml(rows).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = XLSX_MIME
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "قائمة أسعار — " + title + " (" + cur + ")")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            chooser(ctx, send, "مشاركة القائمة Excel")
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أطلع ملف Excel", true)
        }
    }

    private fun parseNum(raw: String): Double? {
        var s = raw.trim()
        val sb = StringBuilder()
        for (ch in s) {
            val c = when (ch) {
                in '٠'..'٩' -> '0' + (ch - '٠')
                in '۰'..'۹' -> '0' + (ch - '۰')
                '٫', ',' -> '.'
                else -> ch
            }
            sb.append(c)
        }
        s = sb.toString().trim()
        if (s.isEmpty()) return null
        return s.toDoubleOrNull()
    }

    /** استيراد أصناف من ملف نص/CSV: الاسم، السعر، وبعدهم اختياري سعر الشراء والوحدة والتصنيف والملاحظة. */
    fun importCsv(ctx: Context, uri: Uri, listId: String): Int {
        val raw = try {
            ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: Exception) {
            null
        } ?: return 0
        val now = System.currentTimeMillis()
        val items = ArrayList<PriceItem>()
        for (line in raw.lines()) {
            val t = line.trim()
            if (t.isEmpty()) continue
            val parts = t.split('\t', ',', ';', '|').map { it.trim() }
            if (parts.size < 2) continue
            val first = ArText.norm(parts[0])
            if (first == "الاسم" || first == "name" || first == "الصنف") continue
            val name = parts[0].trim()
            if (name.isEmpty()) continue
            val sell = parseNum(parts.getOrNull(1).orEmpty()) ?: continue
            items.add(
                PriceItem(
                    id = PriceStore.newId("i"),
                    name = name,
                    sell = sell,
                    buy = parseNum(parts.getOrNull(2).orEmpty()),
                    unit = parts.getOrNull(3).orEmpty(),
                    category = parts.getOrNull(4).orEmpty(),
                    note = parts.getOrNull(5).orEmpty(),
                    updated = now
                )
            )
        }
        if (items.isNotEmpty()) PriceStore.addItems(ctx, listId, items)
        return items.size
    }
}
