package com.daftari.app

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * ٥٫٤٧: اتجاه النص يتبع لغته — العربي RTL واللاتيني (إنجليزي/فرنسي) LTR
 * عشان علامات الترقيم تظهر في مكانها الصح في كل مكان بيكتب/يعرض فيه نص جوه دفتري.
 */
object TextDir {

    /** أول حرف قوي في النص هو اللي يحدد الاتجاه: عربي → RTL، لاتيني → LTR، مفيش حروف → null. */
    fun dirOfOrNull(s: String): LayoutDirection? {
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' ||
                    ch in '\u08A0'..'\u08FF' || ch in '\uFB50'..'\uFDFF' ||
                    ch in '\uFE70'..'\uFEFF' -> return LayoutDirection.Rtl
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F' -> return LayoutDirection.Ltr
            }
            i++
        }
        return null
    }

    fun textDirOf(s: String): TextDirection = when (dirOfOrNull(s)) {
        LayoutDirection.Rtl -> TextDirection.Rtl
        LayoutDirection.Ltr -> TextDirection.Ltr
        else -> TextDirection.Content
    }

    fun isRtl(s: String): Boolean = dirOfOrNull(s) != LayoutDirection.Ltr
}

/** ستايل حقل الكتابة باتجاه حسب محتواه (يرجع للاتجاه الافتراضي لو مفيش حروف). */
@Composable
fun dirTextStyle(s: String): TextStyle =
    LocalTextStyle.current.copy(textDirection = TextDir.textDirOf(s))

/** يلفّ أي محتوى باتجاه نص معيّن (للعرض: بطاقات، عناوين…). */
@Composable
fun AutoDir(s: String, content: @Composable () -> Unit) {
    val dir = TextDir.dirOfOrNull(s) ?: LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides dir, content = content)
}
