package com.daftari.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * قفل الملاحظات والتطبيق: بصمة أو وش (BiometricPrompt) مع خطة بديلة
 * بقفل الجهاز (PIN/نمط/باسورد) على الأجهزة اللي من غير بصمة.
 */
object NoteLock {

    fun activityOf(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    fun deviceSecure(ctx: Context): Boolean {
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return try {
            km.isDeviceSecure
        } catch (e: Exception) {
            false
        }
    }

    fun biometricReady(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val bm = ctx.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager ?: return false
            bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } catch (e: Exception) {
            false
        }
    }

    /** ينفع نقفل لو الجهاز عليه قفل شاشة أو بصمة. */
    fun canLock(ctx: Context): Boolean = deviceSecure(ctx) || biometricReady(ctx)

    fun confirmIntent(ctx: Context, title: String): Intent? {
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        return try {
            km.createConfirmDeviceCredentialIntent(title, "افتح القفل عشان تكمّل")
        } catch (e: Exception) {
            null
        }
    }

    /**
     * بيطلب بصمة أو وش، ولو الجهاز مفيهوش بصمة بيطلب قفل الجهاز نفسه.
     * بيرجّع false لو مفيش أي وسيلة متاحة.
     */
    fun prompt(
        ctx: Context,
        title: String,
        onUnlocked: () -> Unit,
        onFailed: (String) -> Unit
    ): Boolean {
        val activity = activityOf(ctx) ?: return false
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle("افتح بالبصمة أو بقفل الجهاز")
                .setNegativeButton("إلغاء", activity.mainExecutor) { _, _ ->
                    onFailed("المحاولة اتلغت")
                }
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }
            builder.build().authenticate(
                CancellationSignal(),
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onUnlocked()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onFailed(errString?.toString() ?: "القفل ما اتفتحش")
                    }
                }
            )
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** نافذة فتح القفل — بتظهر للملاحظة المقفولة أو للتطبيق كله. */
@Composable
fun LockPrompt(
    title: String,
    auto: Boolean = false,
    onCancel: () -> Unit,
    onUnlocked: () -> Unit
) {

    val context = LocalContext.current
    var message by remember { mutableStateOf("") }

    val keyguard = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) onUnlocked() else message = "المحاولة اتلغت"
    }

    fun openKeyguard() {
        val intent = NoteLock.confirmIntent(context, title)
        if (intent == null) {
            message = "مفيش قفل شاشة أو بصمة مضبوطة على الموبايل"
        } else {
            keyguard.launch(intent)
        }
    }

    fun open() {
        val started = NoteLock.prompt(
            ctx = context,
            title = title,
            onUnlocked = onUnlocked,
            onFailed = { message = it }
        )
        if (!started) openKeyguard()
    }

    LaunchedEffect(Unit) {
        if (auto) open()
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("🔒 " + title) },
        text = {
            Column {
                Text(
                    "الملاحظة مقفولة. افتحها بالبصمة أو بقفل الجهاز.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { open() }) { Text("افتح") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("إلغاء") } }
    )
}

/** شاشة قفل التطبيق وقت الفتح. */
@Composable
fun AppLockScreen(onUnlocked: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("🔒", fontSize = 46.sp)
            Spacer(Modifier.height(10.dp))
            Text("دفتري مقفول", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "افتح بالبصمة أو بقفل الجهاز عشان تكمّل.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
        }
    }
    LockPrompt(
        title = "فتح دفتري",
        auto = true,
        onCancel = {},
        onUnlocked = onUnlocked
    )
}
