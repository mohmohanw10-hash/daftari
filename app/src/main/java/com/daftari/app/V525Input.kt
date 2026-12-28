package com.daftari.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay

/** ٥٫٢٥: مفتاح «سكرول يتبع مكان الكتابة» — بيتظبط من الإعدادات. */
object V525Scroll {
    var follow: Boolean = true
}

/**
 * ٥٫٢٥: أي خانة كتابة تفضل ظاهرة فوق الكيبورد أول ما تتركّز عليها،
 * وبعد ما الكيبورد يفتح أو الشاشة تتظبط.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.keepInViewOnFocus(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused && V525Scroll.follow) {
            delay(120)
            runCatching { requester.bringIntoView() }
            delay(260)
            runCatching { requester.bringIntoView() }
        }
    }
    this
        .bringIntoViewRequester(requester)
        .onFocusChanged { focused = it.isFocused }
}
