package com.daftari.app

import android.accounts.AccountManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * ٥٫٣٧: مكان حفظ الجهات السريعة — الهاتف أو حساب جوجل مسجّل على الجهاز،
 * مع نقل الجهات بين الاتنين (نسخ للحساب الجديد وشيل النسخة القديمة اللي التطبيق عملها).
 */
data class QNumDraft(val phone: String = "", val primary: Boolean = false)

object QSave537 {

    const val TARGET_PHONE = "phone"

    fun hasAccountsPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.GET_ACCOUNTS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun googleAccounts(ctx: Context): List<String> {
        if (!hasAccountsPermission(ctx)) return emptyList()
        return runCatching {
            val am = ctx.getSystemService(Context.ACCOUNT_SERVICE) as AccountManager
            am.getAccountsByType("com.google").map { it.name }.filter { it.isNotBlank() }.distinct()
        }.getOrDefault(emptyList())
    }

    fun targetLabel(target: String): String =
        if (target.startsWith("google:")) "Google: " + target.removePrefix("google:") else "الهاتف"

    private fun accountOf(target: String): Pair<String?, String?> =
        if (target.startsWith("google:")) "com.google" to target.removePrefix("google:")
        else null to null

    fun insertContact(ctx: Context, name: String, numbers: List<QPhoneNum>, target: String): Long? {
        if (!QPhoneAuto.canWrite(ctx)) return null
        val clean = numbers.filter { it.phone.isNotBlank() }.take(4)
        if (clean.isEmpty()) return null
        val (atype, aname) = accountOf(target)
        return try {
            val cr = ctx.contentResolver
            val values = ContentValues().apply {
                put(ContactsContract.RawContacts.ACCOUNT_TYPE, atype)
                put(ContactsContract.RawContacts.ACCOUNT_NAME, aname)
            }
            val rawUri = cr.insert(ContactsContract.RawContacts.CONTENT_URI, values) ?: return null
            val rawId = ContentUris.parseId(rawUri)
            val nameValues = ContentValues().apply {
                put(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                put(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name.ifBlank { clean[0].phone })
            }
            cr.insert(ContactsContract.Data.CONTENT_URI, nameValues)
            clean.forEachIndexed { i, n ->
                val pv = ContentValues().apply {
                    put(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                    put(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    put(ContactsContract.CommonDataKinds.Phone.NUMBER, n.phone)
                    put(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                    put(ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY, if (n.primary || i == 0) 1 else 0)
                }
                cr.insert(ContactsContract.Data.CONTENT_URI, pv)
            }
            rawId
        } catch (e: Exception) {
            null
        }
    }

    fun deleteRaw(ctx: Context, rawId: Long): Boolean {
        if (rawId <= 0L) return false
        return try {
            ctx.contentResolver.delete(
                ContactsContract.RawContacts.CONTENT_URI,
                ContactsContract.RawContacts._ID + "=?",
                arrayOf(rawId.toString())
            ) > 0
        } catch (e: Exception) {
            false
        }
    }

    fun saveIfPossible(ctx: Context, c: QContact): Boolean {
        if (!QContactPrefs.autoSavePhone(ctx)) return false
        if (!QPhoneAuto.canWrite(ctx)) return false
        val target = QContactPrefs.saveTarget(ctx)
        if (target.startsWith("google:") && !hasAccountsPermission(ctx)) return false
        val rawId = insertContact(ctx, c.name, c.qNums(), target) ?: return false
        QContactStore.updateRaw(ctx, c.id, rawId, target)
        return true
    }

    fun saveAsync(ctx: Context, c: QContact) {
        val app = ctx.applicationContext
        Thread {
            runCatching { saveIfPossible(app, c) }
        }.start()
    }

    /** ٥٫٣٧: نقل كل الجهات السريعة لمكان الحفظ الجديد: نسخ للجديد وبعدها شيل النسخة القديمة اللي التطبيق عملها. */
    fun moveAll(ctx: Context, toTarget: String): Pair<Int, Int> {
        if (!QPhoneAuto.canWrite(ctx)) return 0 to 0
        val list = QContactStore.load(ctx)
        var moved = 0
        var failed = 0
        val updated = ArrayList<QContact>()
        for (c in list) {
            val rawId = insertContact(ctx, c.name, c.qNums(), toTarget)
            if (rawId == null) {
                updated.add(c)
                failed++
                continue
            }
            if (c.rawId > 0L && c.rawId != rawId) deleteRaw(ctx, c.rawId)
            updated.add(c.copy(rawId = rawId, rawTarget = toTarget))
            moved++
        }
        QContactStore.save(ctx, updated)
        return moved to failed
    }
}
