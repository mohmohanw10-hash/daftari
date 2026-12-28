package com.daftari.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * ٥٫٣٢: زر «احفظ في دفتري» في قايمة المشاركة — بيستقبل أي ملف من واتساب أو أي تطبيق
 * ويحفظه في «ملفاتي» على طول وبعدها يقفل.
 */
class SaveFileActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intentNow = intent
        Thread {
            var count = 0
            try {
                val uris = ArrayList<Uri>()
                val action = intentNow?.action
                if (action == Intent.ACTION_SEND_MULTIPLE) {
                    val list: ArrayList<Uri>? = intentNow?.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                    if (list != null) uris.addAll(list)
                } else {
                    val one: Uri? = intentNow?.getParcelableExtra(Intent.EXTRA_STREAM)
                    if (one != null) uris.add(one)
                }
                if (uris.isEmpty() && intentNow?.clipData != null) {
                    val cd = intentNow.clipData
                    if (cd != null) {
                        for (i in 0 until cd.itemCount) {
                            val u = cd.getItemAt(i)?.uri
                            if (u != null) uris.add(u)
                        }
                    }
                }
                val type = (intentNow?.type ?: "").takeIf { it.isNotBlank() && it != "*/*" }
                for (u in uris) {
                    val name = runCatching { ImportDoc.displayName(this, u) }.getOrNull()
                    val mime = runCatching { contentResolver.getType(u) }.getOrNull() ?: type
                    if (MyFilesStore.import(this, u, name, mime) != null) count++
                }
            } catch (e: Exception) {
            }
            runOnUiThread {
                try {
                    if (count > 0) {
                        ToastCompat.show(
                            this,
                            if (count == 1) "اتحفظ في ملفاتي ✓" else "اتحفظ $count ملفات في ملفاتي ✓",
                            true
                        )
                    } else {
                        ToastCompat.show(this, "مقدرتش أحفظ الملف", true)
                    }
                } catch (e: Exception) {
                }
                finish()
            }
        }.start()
    }
}
