package com.daftari.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** ٥٫٣٥: مساعدات شاشة التسجيلات — السرعات، خطوات القفز، وزرار التشغيل الصغير. */
object V535Rec {

    val speeds: List<Float> = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

    fun speedLabel(s: Float): String {
        if (s == s.toInt().toFloat()) return s.toInt().toString() + "×"
        return s.toString() + "×"
    }

    val skipOptions: List<Int> = listOf(3, 5, 7, 10, 15, 30)
}

/** ٥٫٣٥: زرار المثلث الصغير جنب كل تسجيل — تشغيل/وقف مؤقت/استئناف. */
@Composable
fun V535PlayButton(isCurrent: Boolean, isPaused: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (isCurrent) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .size(38.dp)
            .clickable { onClick() }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                when {
                    isCurrent && isPaused -> "▶"
                    isCurrent -> "⏸"
                    else -> "▶"
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
