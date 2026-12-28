package com.daftari.app

import android.content.Context

/**
 * ٥٫١٨: أدوات الفقاعة — ترتيب وإخفاء وإظهار محفوظين، وبيتطبّقوا على
 * منيو الفقاعة وعلى المشغّل السريع (نفس القايمة).
 */
object BubbleTools {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)

    fun savedOrder(ctx: Context): List<String> {
        val raw = sp(ctx).getString("bubble_order", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun hidden(ctx: Context): Set<String> {
        val raw = sp(ctx).getString("bubble_hidden", "") ?: ""
        if (raw.isBlank()) return emptySet()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    /** كل الأدوات بترتيب المستخدم (والمخفية كمان) — للإعدادات. */
    fun orderedAll(ctx: Context): List<BubbleDest> {
        val order = savedOrder(ctx)
        return allDests.sortedBy { d ->
            val i = order.indexOf(d.action)
            if (i < 0) Int.MAX_VALUE else i
        }
    }

    /** الأدوات الظاهرة بس بترتيب المستخدم — للمنيو والمشغّل السريع. */
    fun visible(ctx: Context): List<BubbleDest> {
        val h = hidden(ctx)
        return orderedAll(ctx).filter { it.action !in h }
    }

    fun move(ctx: Context, action: String, up: Boolean) {
        val list = orderedAll(ctx).map { it.action }.toMutableList()
        val idx = list.indexOf(action)
        if (idx < 0) return
        val to = if (up) idx - 1 else idx + 1
        if (to < 0 || to >= list.size) return
        val tmp = list[idx]
        list[idx] = list[to]
        list[to] = tmp
        sp(ctx).edit().putString("bubble_order", list.joinToString("|")).apply()
    }

    fun setHidden(ctx: Context, action: String, hide: Boolean) {
        val cur = hidden(ctx).toMutableSet()
        if (hide) cur.add(action) else cur.remove(action)
        // ثبت الترتيب الحالي قبل التغيير عشان ما يتلخبطش
        val orderNow = orderedAll(ctx).map { it.action }.joinToString("|")
        sp(ctx).edit()
            .putString("bubble_order", orderNow)
            .putString("bubble_hidden", cur.joinToString("|"))
            .apply()
    }

    /** ٥٫٢٤: الأدوات المثبّتة فوق في منيو الفقاعة (حتى ١٥) بترتيبها المحفوظ. */
    fun pinned(ctx: Context): List<String> {
        val raw = sp(ctx).getString("bubble_pinned", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }.take(15)
    }

    /** لو المستخدم ثبّت حاجة قبل كده؛ لو لأ نرجع «الأكثر استخدامًا». */
    fun hasPins(ctx: Context): Boolean = pinned(ctx).isNotEmpty()

    /** يثبّت أداة أو يشيل تثبيتها. بيرجّع false لو العدد وصل ١٥. */
    fun setPinned(ctx: Context, action: String, pin: Boolean): Boolean {
        val cur = pinned(ctx).toMutableList()
        if (pin) {
            if (cur.contains(action)) return true
            if (cur.size >= 15) return false
            cur.add(action)
        } else {
            cur.remove(action)
        }
        sp(ctx).edit().putString("bubble_pinned", cur.joinToString("|")).apply()
        return true
    }

    /** ترتيب أداة مثبّتة فوق أو تحت جوه قائمة المثبّتة. */
    fun movePin(ctx: Context, action: String, up: Boolean) {
        val list = pinned(ctx).toMutableList()
        val idx = list.indexOf(action)
        if (idx < 0) return
        val to = if (up) idx - 1 else idx + 1
        if (to < 0 || to >= list.size) return
        val tmp = list[idx]
        list[idx] = list[to]
        list[to] = tmp
        sp(ctx).edit().putString("bubble_pinned", list.joinToString("|")).apply()
    }

    fun reset(ctx: Context) {
        sp(ctx).edit()
            .remove("bubble_order").remove("bubble_hidden").remove("bubble_pinned")
            .apply()
    }
}
