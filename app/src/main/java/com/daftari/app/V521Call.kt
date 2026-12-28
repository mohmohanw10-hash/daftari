package com.daftari.app

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * ٥٫٢١: اتصال بضغطة واحدة من الويدجتس.
 * لو إذن CALL_PHONE ممنوح بتبدأ المكالمة على طول، ولو لأ بتشرح بإختصار وتطلبه،
 * ولو المستخدم رفض بتفتح لوحة الاتصال والرقم جاهز.
 */
class QuickCallActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PHONE = "phone"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val phone = intent.getStringExtra(EXTRA_PHONE) ?: ""
        if (phone.isBlank()) {
            finish()
            return
        }
        if (QContactActions.hasCallPermission(this)) {
            QContactActions.startCall(this, phone)
            finish()
            return
        }
        runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.35f)
        }
        setContent {
            MaterialTheme {
                Surface(color = Color.Transparent) {
                    QCallPermissionCard(
                        phone = phone,
                        onFinish = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun QCallPermissionCard(phone: String, onFinish: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            QContactActions.startCall(context, phone)
        } else {
            ToastCompat.show(context, "من غير إذن الاتصال — فتحت لوحة الاتصال والرقم جاهز", true)
            QContactActions.dial(context, phone)
        }
        onFinish()
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("📞 اتصال سريع", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "عشان المكالمة تبدأ على طول من غير ما تفتح لوحة الاتصال، دفتري محتاج إذن «الاتصال». " +
                        "لو رفضت هيفتح لوحة الاتصال والرقم جاهز تدوس اتصال.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(4.dp))
                Text(phone, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        launcher.launch(Manifest.permission.CALL_PHONE)
                    }) { Text("سماح") }
                    Spacer(Modifier.height(2.dp))
                    TextButton(onClick = {
                        QContactActions.dial(context, phone)
                        onFinish()
                    }) { Text("فتح لوحة الاتصال") }
                    TextButton(onClick = onFinish) { Text("إلغاء") }
                }
            }
        }
    }
}
