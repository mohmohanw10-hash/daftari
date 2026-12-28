package com.daftari.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.io.File

/**
 * علامة موضع جوه تسجيل: بتفتح التسجيل من اللحظة اللي اتحدّدت.
 * في التفريغ (٥٫٦) العلامة بتحمل نص الجملة، ودوسة على الكارت نفسه بتشغّل من اللحظة دي.
 */
@Composable
fun AnchorBlockView(block: Block, onRemove: () -> Unit) {

    val context = LocalContext.current
    val player = remember(block.id) { AudioPlayer() }
    var playing by remember(block.id) { mutableStateOf(false) }
    var position by remember(block.id) { mutableLongStateOf(block.anchorOffsetMs) }

    DisposableEffect(block.id) {
        onDispose { player.stop() }
    }

    LaunchedEffect(playing) {
        while (playing) {
            position = block.anchorOffsetMs + player.positionMs()
            if (!player.isPlaying()) playing = false
            delay(250)
        }
    }

    fun toggle() {
        val f = File(block.audioPath)
        if (block.audioPath.isBlank() || !f.exists()) {
            ToastCompat.show(context, "التسجيل مش موجود")
            return
        }
        if (playing) {
            player.stop()
            playing = false
        } else {
            playing = player.play(f, 1f, block.anchorOffsetMs)
        }
    }

    Card(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable { toggle() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { toggle() }) { Text(if (playing) "⏸" else "▶") }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                if (block.text.isNotBlank()) {
                    Text(
                        block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "⏱ " + Tools.duration(block.anchorOffsetMs) + " — من أول الجملة",
                        style = MaterialTheme.typography.labelSmall
                    )
                } else {
                    Text(
                        "⏱ علامة عند " + Tools.duration(block.anchorOffsetMs) +
                            (if (block.audioName.isBlank()) "" else " — " + block.audioName),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (playing) {
                    Text(
                        "بيشغّل من " + Tools.duration(position),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            TextButton(onClick = onRemove) { Text("حذف") }
        }
    }
}

/**
 * شريط تسجيل مع علامات: بتسجّل صوت وإنت بتكتب، وكل ما تدوس «علامة»
 * بتتحفظ نقطة في التسجيل مربوطة بموضع المؤشر في الملاحظة.
 */
@Composable
fun AnchorRecorderBar(
    onAnchor: (path: String, name: String, offsetMs: Long) -> Unit,
    onEnd: (path: String, name: String) -> Unit,
    onClose: () -> Unit
) {

    val context = LocalContext.current
    val engine = remember { RecorderEngine(context) }

    var recording by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var anchors by remember { mutableStateOf(0) }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            ToastCompat.show(context, "محتاج إذن المايك عشان أسجّل", true)
            onClose()
        } else {
            ToastCompat.show(context, "اتفضل دوس «ابدأ» تاني")
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            elapsed = System.currentTimeMillis() - startedAt
            delay(200)
        }
    }

    DisposableEffect(Unit) {
        onDispose { engine.stop() }
    }

    fun begin() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val f = engine.start()
        if (f == null) {
            ToastCompat.show(context, "مش قادر أبدأ التسجيل")
            return
        }
        recording = true
        startedAt = System.currentTimeMillis()
        elapsed = 0
        anchors = 0
    }

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (!recording) {
                TextButton(onClick = { begin() }) { Text("⏺ ابدأ التسجيل") }
            } else {
                Text("⏱ " + Tools.duration(elapsed), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = {
                    val f = engine.file
                    if (f == null) {
                        ToastCompat.show(context, "مفيش تسجيل شغال")
                        return@TextButton
                    }
                    val at = System.currentTimeMillis() - startedAt
                    onAnchor(f.absolutePath, f.nameWithoutExtension, at)
                    anchors++
                    ToastCompat.show(context, "علامة عند " + Tools.duration(at))
                }) { Text("➕ علامة") }
                TextButton(onClick = {
                    val f = engine.file
                    engine.stop()
                    recording = false
                    if (f != null && f.exists()) {
                        onEnd(f.absolutePath, f.nameWithoutExtension)
                        ToastCompat.show(context, "اتحفظ التسجيل بـ $anchors علامة")
                    }
                    onClose()
                }) { Text("⏹ إنهاء") }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                engine.stop()
                recording = false
                onClose()
            }) { Text("إغلاق") }
        }
    }
}
