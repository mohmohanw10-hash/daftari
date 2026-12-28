package com.daftari.app

import android.content.Context

/** ٥٫٣٦: ربط التسجيل بالملاحظة في الاتجاهين (مسار التسجيل ← معرّف الملاحظة). */
object RecNoteLinks {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_rec_links", Context.MODE_PRIVATE)

    fun link(ctx: Context, audioPath: String, noteId: String) {
        if (audioPath.isBlank() || noteId.isBlank()) return
        sp(ctx).edit().putString("p_" + audioPath, noteId).apply()
    }

    fun noteFor(ctx: Context, audioPath: String): String {
        if (audioPath.isBlank()) return ""
        return sp(ctx).getString("p_" + audioPath, "") ?: ""
    }
}
