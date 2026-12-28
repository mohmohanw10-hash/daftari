package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.provider.ContactsContract
import android.view.View
import android.widget.RemoteViews

/** ٥٫٣٦: فتح فولدر «الهام جدًا» من الويدجت. */
object QContactsNav {
    var pendingVip: Boolean = false
}

/** ٥٫٣٦ / ٥٫٣٧: قراءة جهات اتصال الهاتف من كل الحسابات (جوجل، الهاتف، الشريحة…) لاختيار أي عدد منها. */
object QPhoneContacts {

    data class PhoneContact(
        val key: String,
        val name: String,
        val phone: String,
        val account: String = "الهاتف"
    )

    fun canRead(ctx: Context): Boolean =
        android.content.pm.PackageManager.PERMISSION_GRANTED ==
            androidx.core.content.ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.READ_CONTACTS
            )

    fun accountLabel(type: String?, name: String?): String {
        val t = (type ?: "").lowercase()
        val n = (name ?: "").trim()
        return when {
            t.isEmpty() -> "الهاتف"
            t.contains("sim") -> "الشريحة"
            t == "com.google" || t.contains("google") -> if (n.isNotBlank()) "Google: $n" else "Google"
            n.isNotBlank() -> n
            else -> type ?: "الهاتف"
        }
    }

    fun load(ctx: Context): List<PhoneContact> {
        val out = ArrayList<PhoneContact>()
        if (!canRead(ctx)) return out
        val seen = HashSet<String>()
        try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val withAccount = runCatching {
                val proj = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.RawContacts.ACCOUNT_TYPE,
                    ContactsContract.RawContacts.ACCOUNT_NAME
                )
                ctx.contentResolver.query(
                    uri, proj, null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
                )?.use { c ->
                    val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val typeIdx = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                    val accIdx = c.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                    while (c.moveToNext()) {
                        val name = if (nameIdx >= 0) (c.getString(nameIdx) ?: "").trim() else ""
                        val num = if (numIdx >= 0) (c.getString(numIdx) ?: "").trim() else ""
                        if (num.isBlank()) continue
                        val digits = QPhone.digitsOnly(num)
                        if (digits.length < 5) continue
                        if (!seen.add(name + "|" + digits)) continue
                        val acc = accountLabel(
                            if (typeIdx >= 0) c.getString(typeIdx) else null,
                            if (accIdx >= 0) c.getString(accIdx) else null
                        )
                        out.add(PhoneContact(name + "|" + digits, name.ifBlank { num }, num, acc))
                    }
                }
                true
            }.getOrDefault(false)
            if (!withAccount) {
                val proj = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                )
                ctx.contentResolver.query(
                    uri, proj, null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
                )?.use { c ->
                    val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (c.moveToNext()) {
                        val name = if (nameIdx >= 0) (c.getString(nameIdx) ?: "").trim() else ""
                        val num = if (numIdx >= 0) (c.getString(numIdx) ?: "").trim() else ""
                        if (num.isBlank()) continue
                        val digits = QPhone.digitsOnly(num)
                        if (digits.length < 5) continue
                        if (!seen.add(name + "|" + digits)) continue
                        out.add(PhoneContact(name + "|" + digits, name.ifBlank { num }, num, "جهات الاتصال"))
                    }
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    /** ٥٫٣٧: عدد جهات الاتصال في كل حساب (للعرض في المنتقي). */
    fun accountCounts(list: List<PhoneContact>): List<Pair<String, Int>> =
        list.groupBy { it.account }.map { (k, v) -> k to v.size }.sortedByDescending { it.second }
}

/** ٥٫٣٦: ويدجت «جهات الاتصال الهامة جدًا» — أول ٤ جهات مختارة يدويًا بأزرار اتصال وواتساب. */
class VipContactsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) QVipWidget.render(context, manager, id)
    }
}

object QVipWidget {

    fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_vip_contacts)
        views.setOnClickPendingIntent(R.id.vip_root, QContactsWidgets.vipOpenPending(ctx, id * 100 + 95))
        val vips = QContactStore.load(ctx).filter { it.vip }.take(4)
        val rowIds = intArrayOf(R.id.vip_row0, R.id.vip_row1, R.id.vip_row2, R.id.vip_row3)
        val nameIds = intArrayOf(R.id.vip_name0, R.id.vip_name1, R.id.vip_name2, R.id.vip_name3)
        val callIds = intArrayOf(R.id.vip_call0, R.id.vip_call1, R.id.vip_call2, R.id.vip_call3)
        val waIds = intArrayOf(R.id.vip_wa0, R.id.vip_wa1, R.id.vip_wa2, R.id.vip_wa3)
        for (slot in 0..3) {
            val c = vips.getOrNull(slot)
            if (c == null) {
                views.setViewVisibility(rowIds[slot], View.GONE)
            } else {
                views.setViewVisibility(rowIds[slot], View.VISIBLE)
                views.setTextViewText(nameIds[slot], if (c.vip) "⭐ " + c.name else c.name)
                views.setOnClickPendingIntent(callIds[slot], QContactsWidgets.dialPending(ctx, id * 100 + 10 + slot, c.qMainPhone()))
                views.setOnClickPendingIntent(waIds[slot], QContactsWidgets.waDirectPending(ctx, id * 100 + 20 + slot, c.qMainPhone()))
            }
        }
        manager.updateAppWidget(id, views)
    }
}
