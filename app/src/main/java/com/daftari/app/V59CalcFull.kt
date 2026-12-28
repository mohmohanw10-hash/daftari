package com.daftari.app

import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * الحاسبة على الشاشة كلها (٥٫٩): نفس اللوحة والشريط، بس في نافذة كاملة
 * من غير شرايط النظام — والزرار اللي جوه بيرجّعها.
 */
@Composable
fun V59CalcFullscreen(onExit: () -> Unit) {

    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val view = LocalView.current
        LaunchedEffect(Unit) {
            try {
                val window = (view.parent as? DialogWindowProvider)?.window
                if (window != null) {
                    // ٥٫١٤: النافذة تبقى على الشاشة كلها من (٠٫٠) — من غير أي هامش فوق
                    val attrs = window.attributes
                    attrs.width = ViewGroup.LayoutParams.MATCH_PARENT
                    attrs.height = ViewGroup.LayoutParams.MATCH_PARENT
                    attrs.gravity = Gravity.TOP or Gravity.START
                    attrs.dimAmount = 0f
                    attrs.flags = attrs.flags or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    window.attributes = attrs
                    window.setLayout(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    val controller = WindowCompat.getInsetsController(window, view)
                    val bars = WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout()
                    controller.hide(bars)
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    // إخفاء تاني بعد ما النافذة تتثبت، عشان ما يفضلش فراغ فوق
                    view.postDelayed({ runCatching { controller.hide(bars) } }, 200L)
                }
            } catch (e: Exception) {
                // نافذة مش متاحة — الحاسبة بتفضل شغالة عادي
            }
        }
        Box(Modifier.fillMaxSize().background(C_PAPER)) {
            CalcPanel(onExitFull = onExit)
        }
    }
}
