package com.daftari.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

/**
 * ٥٫٣٢: أداة «الحسابات / المسحوبات» — حسابات متعددة، وكل حساب فيه عدّادات بأي أسماء يكتبها
 * المستخدم. نوع العدّاد:
 *  - count: عدّاد أرقام (يزيد/ينقص أو تتكتب قيمته بالظبط زي 31.5).
 *  - sum: مبالغ بتتجمع لوحدها، كل مبلغ بإضافته (تاريخ ووقت) وملاحظة اختيارية.
 * مفيش أسماء مفروضة — كل حاجة تتسمى وتتعدّل وتتمسح.
 */
data class AcctEntry(
    val id: String,
    val amount: Double,
    val at: Long,
    val note: String = ""
)

data class AcctCounter(
    val id: String,
    val name: String,
    val type: String = "count",
    val count: Double = 0.0,
    val entries: List<AcctEntry> = emptyList()
)

data class AcctAccount(
    val id: String,
    val name: String,
    val counters: List<AcctCounter> = emptyList()
)

object AccountsStore {

    private const val DIR = "accounts"
    private const val FILE = "accounts.json"

    private val undoStack = ArrayDeque<String>()

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, DIR).apply { mkdirs() }

    private fun file(ctx: Context): File = File(dir(ctx), FILE)

    fun newId(prefix: String): String {
        val t = System.currentTimeMillis().toString(36)
        val r = (100 + (Math.random() * 900).toInt()).toString(36)
        return prefix + "_" + t + r
    }

    private fun parseEntry(o: JSONObject): AcctEntry = AcctEntry(
        id = o.optString("id", "").ifBlank { newId("e") },
        amount = o.optDouble("amount", 0.0),
        at = o.optLong("at", 0L),
        note = o.optString("note", "")
    )

    private fun parseCounter(o: JSONObject): AcctCounter {
        val entries = ArrayList<AcctEntry>()
        val ea = o.optJSONArray("entries")
        if (ea != null) {
            for (i in 0 until ea.length()) {
                val eo = ea.optJSONObject(i) ?: continue
                entries.add(parseEntry(eo))
            }
        }
        val type = if (o.optString("type", "count") == "sum") "sum" else "count"
        return AcctCounter(
            id = o.optString("id", "").ifBlank { newId("c") },
            name = o.optString("name", ""),
            type = type,
            count = o.optDouble("count", 0.0),
            entries = entries
        )
    }

    fun load(ctx: Context): List<AcctAccount> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<AcctAccount>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val cs = ArrayList<AcctCounter>()
                val ca = o.optJSONArray("counters")
                if (ca != null) {
                    for (j in 0 until ca.length()) {
                        val co = ca.optJSONObject(j) ?: continue
                        cs.add(parseCounter(co))
                    }
                }
                out.add(
                    AcctAccount(
                        id = o.optString("id", "").ifBlank { newId("a") },
                        name = o.optString("name", ""),
                        counters = cs
                    )
                )
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, list: List<AcctAccount>) {
        try {
            val arr = JSONArray()
            for (a in list) {
                val ao = JSONObject()
                ao.put("id", a.id)
                ao.put("name", a.name)
                val ca = JSONArray()
                for (c in a.counters) {
                    val co = JSONObject()
                    co.put("id", c.id)
                    co.put("name", c.name)
                    co.put("type", c.type)
                    co.put("count", c.count)
                    val ea = JSONArray()
                    for (e in c.entries) {
                        val eo = JSONObject()
                        eo.put("id", e.id)
                        eo.put("amount", e.amount)
                        eo.put("at", e.at)
                        eo.put("note", e.note)
                        ea.put(eo)
                    }
                    co.put("entries", ea)
                    ca.put(co)
                }
                ao.put("counters", ca)
                arr.put(ao)
            }
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
    }

    // ---------------------------------------------------------- تراجع

    private fun pushUndo(ctx: Context) {
        try {
            val f = file(ctx)
            val raw = if (f.exists()) f.readText() else "[]"
            undoStack.addLast(raw)
            while (undoStack.size > 20) undoStack.removeFirst()
        } catch (e: Exception) {
        }
    }

    fun canUndo(ctx: Context): Boolean = undoStack.isNotEmpty()

    fun undo(ctx: Context): Boolean {
        if (undoStack.isEmpty()) return false
        val raw = undoStack.removeLast()
        return try {
            file(ctx).writeText(raw)
            true
        } catch (e: Exception) {
            false
        }
    }

    // ---------------------------------------------------------- حسابات وقيم

    fun valueOf(c: AcctCounter): Double =
        if (c.type == "sum") c.entries.sumOf { it.amount } else c.count

    fun monthTotal(c: AcctCounter, now: Long = System.currentTimeMillis()): Double {
        if (c.type != "sum") return 0.0
        val nowCal = Calendar.getInstance()
        nowCal.timeInMillis = now
        val y = nowCal.get(Calendar.YEAR)
        val m = nowCal.get(Calendar.MONTH)
        var total = 0.0
        for (e in c.entries) {
            val cc = Calendar.getInstance()
            cc.timeInMillis = e.at
            if (cc.get(Calendar.YEAR) == y && cc.get(Calendar.MONTH) == m) total += e.amount
        }
        return total
    }

    /** تنسيق مبلغ بفواصل: 1803 → "1,803" و 12.5 → "12.5". */
    fun money(v: Double): String {
        val neg = v < 0.0
        val rounded = Math.round(kotlin.math.abs(v) * 100.0) / 100.0
        val whole = Math.floor(rounded).toLong()
        val frac = Math.round((rounded - whole) * 100.0).toInt()
        val w = whole.toString()
        val sb = StringBuilder()
        for (i in w.indices) {
            if (i > 0 && (w.length - i) % 3 == 0) sb.append(',')
            sb.append(w[i])
        }
        val out = if (frac == 0) {
            sb.toString()
        } else {
            sb.toString() + "." + String.format(Locale.US, "%02d", frac).trimEnd('0')
        }
        return if (neg) "-$out" else out
    }

    fun countText(v: Double): String {
        val r = Math.round(v * 100.0) / 100.0
        if (r == Math.floor(r)) return r.toLong().toString()
        return r.toString().trimEnd('0').trimEnd('.')
    }

    private fun mutate(ctx: Context, block: (MutableList<AcctAccount>) -> Unit): List<AcctAccount> {
        val list = load(ctx).toMutableList()
        pushUndo(ctx)
        block(list)
        save(ctx, list)
        return list
    }

    private fun updateCounter(
        list: MutableList<AcctAccount>,
        accountId: String,
        counterId: String,
        change: (AcctCounter) -> AcctCounter
    ) {
        val ai = list.indexOfFirst { it.id == accountId }
        if (ai < 0) return
        val a = list[ai]
        val cs = a.counters.map { if (it.id == counterId) change(it) else it }
        list[ai] = a.copy(counters = cs)
    }

    fun addAccount(ctx: Context, name: String, counters: List<Pair<String, String>>): String {
        val id = newId("a")
        val acc = AcctAccount(
            id = id,
            name = name.trim(),
            counters = counters.map { (n, t) ->
                AcctCounter(newId("c"), n.trim(), if (t == "sum") "sum" else "count")
            }
        )
        mutate(ctx) { it.add(acc) }
        return id
    }

    fun updateAccount(ctx: Context, account: AcctAccount) {
        mutate(ctx) { list ->
            val i = list.indexOfFirst { it.id == account.id }
            if (i >= 0) list[i] = account
        }
    }

    fun deleteAccount(ctx: Context, accountId: String) {
        mutate(ctx) { list -> list.removeAll { it.id == accountId } }
    }

    fun addCounter(ctx: Context, accountId: String, name: String, type: String) {
        mutate(ctx) { list ->
            val i = list.indexOfFirst { it.id == accountId }
            if (i >= 0) {
                val a = list[i]
                val c = AcctCounter(newId("c"), name.trim(), if (type == "sum") "sum" else "count")
                list[i] = a.copy(counters = a.counters + c)
            }
        }
    }

    fun renameCounter(ctx: Context, accountId: String, counterId: String, name: String) {
        mutate(ctx) { list ->
            updateCounter(list, accountId, counterId) { it.copy(name = name.trim()) }
        }
    }

    fun removeCounter(ctx: Context, accountId: String, counterId: String) {
        mutate(ctx) { list ->
            val i = list.indexOfFirst { it.id == accountId }
            if (i >= 0) {
                val a = list[i]
                list[i] = a.copy(counters = a.counters.filter { it.id != counterId })
            }
        }
    }

    fun bumpCount(ctx: Context, accountId: String, counterId: String, delta: Double = 1.0) {
        mutate(ctx) { list ->
            updateCounter(list, accountId, counterId) {
                it.copy(count = (it.count + delta).coerceAtLeast(0.0))
            }
        }
    }

    fun setCount(ctx: Context, accountId: String, counterId: String, value: Double) {
        mutate(ctx) { list ->
            updateCounter(list, accountId, counterId) { it.copy(count = value.coerceAtLeast(0.0)) }
        }
    }

    fun addEntry(
        ctx: Context,
        accountId: String,
        counterId: String,
        amount: Double,
        note: String,
        at: Long = System.currentTimeMillis()
    ) {
        mutate(ctx) { list ->
            updateCounter(list, accountId, counterId) {
                it.copy(entries = it.entries + AcctEntry(newId("e"), amount, at, note.trim()))
            }
        }
    }

    fun updateEntry(ctx: Context, accountId: String, counterId: String, entry: AcctEntry) {
        mutate(ctx) { list ->
            updateCounter(list, accountId, counterId) { c ->
                c.copy(entries = c.entries.map { if (it.id == entry.id) entry else it })
            }
        }
    }

    fun deleteEntry(ctx: Context, accountId: String, counterId: String, entryId: String) {
        mutate(ctx) { list ->
            updateCounter(list, accountId, counterId) { c ->
                c.copy(entries = c.entries.filter { it.id != entryId })
            }
        }
    }

    /** تحويل أي رقم مكتوب (عربي/إنجليزي، بفاصلة أو نقطة) لمبلغ. */
    fun parseAmount(raw: String): Double? {
        val sb = StringBuilder()
        for (ch in raw.trim()) {
            when {
                ch in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                ch in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                ch == '٬' -> Unit
                ch == '٫' || ch == ',' -> sb.append('.')
                ch.isDigit() || ch == '.' || ch == '-' -> sb.append(ch)
            }
        }
        return sb.toString().toDoubleOrNull()
    }
}

/** جسر فتح شاشة الحسابات على حساب معيّن (ومن الويدجت: فتح إضافة مبلغ على طول). */
object AccountsBridge {
    var pendingAccount: String? = null
    var pendingAddCounter: String? = null

    fun clear() {
        pendingAccount = null
        pendingAddCounter = null
    }
}
