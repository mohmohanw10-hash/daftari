package com.daftari.app

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.io.File

/** إنشاء الـ intents بتاعة الاختصارات — مستخدمة في الاختصارات السريعة وفي الإشعار. */
object V56Shortcuts {

    fun newNoteIntent(ctx: Context): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_NEW_NOTE, true)
        }

    fun quickRecordIntent(ctx: Context): Intent =
        Intent(ctx, LockRecordActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }

    fun quickRecordPending(ctx: Context, code: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx,
            code,
            quickRecordIntent(ctx),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun hasMic(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
}

/**
 * بلاطة في «الإعدادات السريعة» بتشغل التسجيل أو توقفه من أي شاشة.
 * لو أندرويد رفض بدء التسجيل من الخلفية، بتفتح شاشة التسجيل السريع بدل ما تفشل.
 */
class RecordTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    private fun refresh() {
        try {
            val tile = qsTile ?: return
            val on = RecorderHub.recording
            tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = "دفتري"
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = if (on) "بيسجل — دوس توقف" else "دوس تسجل"
            }
            tile.icon = Icon.createWithResource(this, android.R.drawable.ic_btn_speak_now)
            tile.updateTile()
        } catch (e: Throwable) {
            // بلاطة مش متاحة على الجهاز ده
        }
    }

    override fun onClick() {
        super.onClick()
        try {
            if (RecorderHub.recording) {
                val file = RecorderHub.stop(this, stopService = true)
                if (file != null && file.exists()) {
                    ToastCompat.show(this, "التسجيل اتحفظ: " + file.nameWithoutExtension)
                } else {
                    ToastCompat.show(this, "وقف التسجيل")
                }
            } else if (!V56Shortcuts.hasMic(this)) {
                openMain()
                ToastCompat.show(this, "دوس «مسموح» للمايك وبعدها البلاطة هتسجل")
            } else {
                val file = RecorderHub.start(this)
                if (file == null) {
                    openLockRecord()
                } else {
                    ToastCompat.show(this, "بيسجل… دوس البلاطة تاني توقف")
                }
            }
        } catch (e: Throwable) {
            // أندرويد مانع بدء المايك من الخلفية — شاشة التسجيل السريع بديل مضمون
            openLockRecord()
        }
        refresh()
    }

    private fun openMain() {
        try {
            startActivityAndCollapse(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (e: Exception) {
        }
    }

    private fun openLockRecord() {
        try {
            startActivityAndCollapse(V56Shortcuts.quickRecordIntent(this))
        } catch (e: Exception) {
            openMain()
        }
    }
}

/**
 * شاشة التسجيل السريع: بتفتح من شاشة القفل (showWhenLocked) ومن الاختصار
 * «تسجيل سريع» ومن إشعار التسجيل، وتبدأ التسجيل على طول.
 */
class LockRecordActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(
                    android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        } catch (e: Exception) {
        }
        CrashLog.install(this)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    LockRecordScreen(onDone = { finish() })
                }
            }
        }
    }
}

/** واجهة التسجيل السريع: عدّاد كبير وزرار إيقاف وحفظ وزرار إلغاء. */
@Composable
private fun LockRecordScreen(onDone: () -> Unit) {

    val context = LocalContext.current
    var recording by remember { mutableStateOf(RecorderHub.recording) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val f = RecorderHub.start(context)
            recording = f != null
            if (f == null) message = "مش قادر أبدأ التسجيل"
        } else {
            message = "التسجيل محتاج إذن المايك"
            onDone()
        }
    }

    fun begin() {
        if (!V56Shortcuts.hasMic(context)) {
            if (!asked) {
                asked = true
                permission.launch(Manifest.permission.RECORD_AUDIO)
            }
            return
        }
        if (!RecorderHub.recording) {
            val f = RecorderHub.start(context)
            if (f == null) message = "مش قادر أبدأ التسجيل" else message = ""
        }
        recording = RecorderHub.recording
    }

    LaunchedEffect(Unit) {
        begin()
    }

    LaunchedEffect(recording) {
        while (recording) {
            elapsed = RecorderHub.elapsedMs()
            delay(300)
        }
    }

    fun finishAndSave(): File? {
        val f = RecorderHub.stop(context, stopService = true)
        recording = false
        return f
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            if (recording) "بيسجل من شاشة القفل" else "تسجيل سريع",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            Tools.duration(elapsed),
            fontSize = 44.sp,
            style = MaterialTheme.typography.displaySmall
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "التسجيل بيتحفظ مع باقي تسجيلات دفتري",
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center
        )
        if (message.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                val f = finishAndSave()
                if (f != null && f.exists()) {
                    ToastCompat.show(context, "اتحفظ: " + f.nameWithoutExtension)
                }
                onDone()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("إيقاف وحفظ") }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(onClick = {
                RecorderHub.cancel(context)
                onDone()
            }) { Text("إلغاء التسجيل") }
            TextButton(onClick = {
                val f = finishAndSave()
                if (f != null && f.exists()) {
                    ToastCompat.show(context, "اتحفظ: " + f.nameWithoutExtension)
                }
                onDone()
            }) { Text("إغلاق") }
        }
        if (!recording && message.isBlank()) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { begin() }) { Text("ابدأ من جديد") }
        }
    }
}

/** بطاقة الدليل الخاصة بالاختصارات وشاشة القفل. */
object V56HelpShortcuts {
    const val TITLE = "اختصارات من بره التطبيق وشاشة القفل"
    const val KEYWORDS = "اختصارات بلاطة إعدادات سريعة شاشة القفل تسجيل سريع ملاحظة جديدة"
    const val BODY = "١) بلاطة «دفتري» في الإعدادات السريعة (اسحب من فوق الشاشة ← زرار القلم): " +
        "دوسة تبدأ التسجيل في الخلفية ودوسة توقفه وتحفظه. " +
        "٢) اضغط مطول على أيقونة دفتري في الشاشة الرئيسية: «ملاحظة جديدة» أو «تسجيل سريع». " +
        "٣) «تسجيل سريع» بتفتح على شاشة القفل نفسها (showWhenLocked) وتبدأ التسجيل على طول، " +
        "ومنها كمان زرار في إشعار التسجيل الشغال. " +
        "لو أندرويد منع بدء المايك من البلاطة، بتروح لشاشة التسجيل السريع بدل ما تفشل."
}
