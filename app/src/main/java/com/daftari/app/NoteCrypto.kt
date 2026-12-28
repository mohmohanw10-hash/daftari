package com.daftari.app

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * تشفير الملاحظات على الجهاز:
 * - كلمة سر المستخدم بتولّد مفتاح AES-256 بـPBKDF2 (١٢٠ ألف لفة + ملح عشوائي).
 * - كل ملف ملاحظة (والنسخ القديمة في السجل) بيتحوّل لـ JSON فيه IV و ciphertext بـAES-GCM.
 * - المفتاح بيفضل في الذاكرة بس طول ما التطبيق مفتوح؛ بعد القفل أو إعادة التشغيل لازم كلمة السر تاني.
 * - لو كلمة السر ضاعت، الملاحظات مش هتتقري — مفيش استرجاع.
 */
object NoteCrypto {

    private const val PREF_ON = "notes_enc_on"
    private const val PREF_SALT = "notes_enc_salt"
    private const val PREF_CHECK = "notes_enc_check"
    private const val ITERATIONS = 120_000
    private const val CHECK_TEXT = "daftari-check"

    private var sessionKey: ByteArray? = null

    /** بيتغيّر لما نقفل — الشاشة الرئيسية بتفتح شاشة كلمة السر تاني. */
    val lockTick = mutableIntStateOf(0)

    fun isOn(ctx: Context): Boolean = ExtraPrefs.bool(ctx, PREF_ON, false)

    fun unlocked(): Boolean = sessionKey != null

    fun lock() {
        sessionKey = null
        lockTick.intValue = lockTick.intValue + 1
    }

    private fun randomBytes(n: Int): ByteArray {
        val b = ByteArray(n)
        SecureRandom().nextBytes(b)
        return b
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val key = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return key
    }

    private fun sealWith(key: ByteArray, plain: String): String {
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val o = JSONObject()
        o.put("e", 1)
        o.put("i", Base64.encodeToString(iv, Base64.NO_WRAP))
        o.put("d", Base64.encodeToString(ct, Base64.NO_WRAP))
        return o.toString()
    }

    private fun openWith(key: ByteArray, text: String): String? = try {
        val o = JSONObject(text)
        if (o.optInt("e", 0) != 1) {
            text
        } else {
            val iv = Base64.decode(o.optString("i"), Base64.NO_WRAP)
            val ct = Base64.decode(o.optString("d"), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }

    fun isEncryptedText(text: String): Boolean {
        val t = text.trimStart()
        return t.startsWith("{\"e\":1")
    }

    /** يشفّر نص الملاحظة لو التشفير مفعّل ومفتوح، وإلا بيرجّعه زي ما هو. */
    fun seal(text: String): String {
        val key = sessionKey ?: return text
        return try {
            sealWith(key, text)
        } catch (e: Exception) {
            text
        }
    }

    /** يرجّع النص الصريح. null معناها: الملف مشفّر والتطبيق مقفول. */
    fun open(text: String): String? {
        val key = sessionKey
        if (key == null) {
            return if (isEncryptedText(text)) null else text
        }
        if (!isEncryptedText(text)) return text
        return openWith(key, text)
    }

    private fun saltOf(ctx: Context): ByteArray? = try {
        val s = ExtraPrefs.str(ctx, PREF_SALT, "")
        if (s.isBlank()) null else Base64.decode(s, Base64.NO_WRAP)
    } catch (e: Exception) {
        null
    }

    /** بيتأكد إن كلمة السر صح من غير ما يفتح الجلسة. */
    fun verify(ctx: Context, password: String): Boolean {
        val salt = saltOf(ctx) ?: return false
        val key = derive(password, salt)
        val plain = openWith(key, ExtraPrefs.str(ctx, PREF_CHECK, "")) ?: return false
        return plain == CHECK_TEXT
    }

    fun unlock(ctx: Context, password: String): Boolean {
        val salt = saltOf(ctx) ?: return false
        val key = derive(password, salt)
        val plain = openWith(key, ExtraPrefs.str(ctx, PREF_CHECK, "")) ?: return false
        if (plain != CHECK_TEXT) return false
        sessionKey = key
        lockTick.intValue = lockTick.intValue + 1
        return true
    }

    /** يشغّل التشفير (أو يغيّر كلمة السر) ويحوّل كل الملفات. */
    fun enable(ctx: Context, password: String): Boolean {
        if (password.length < 4) return false
        val salt = randomBytes(16)
        val newKey = try {
            derive(password, salt)
        } catch (e: Exception) {
            return false
        }
        val check = try {
            sealWith(newKey, CHECK_TEXT)
        } catch (e: Exception) {
            return false
        }
        val oldKey = sessionKey
        if (!transformAll(ctx, oldKey, newKey)) return false
        ExtraPrefs.putStr(ctx, PREF_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
        ExtraPrefs.putStr(ctx, PREF_CHECK, check)
        ExtraPrefs.putBool(ctx, PREF_ON, true)
        sessionKey = newKey
        lockTick.intValue = lockTick.intValue + 1
        return true
    }

    /** يقفل التشفير وفك كل الملفات (محتاج كلمة السر). */
    fun disable(ctx: Context, password: String): Boolean {
        if (!unlock(ctx, password)) return false
        val key = sessionKey ?: return false
        if (!transformAll(ctx, key, null)) return false
        ExtraPrefs.putBool(ctx, PREF_ON, false)
        ExtraPrefs.putStr(ctx, PREF_SALT, "")
        ExtraPrefs.putStr(ctx, PREF_CHECK, "")
        sessionKey = null
        lockTick.intValue = lockTick.intValue + 1
        return true
    }

    /** بيمشي على ملفات الملاحظات والنسخ القديمة: يفك بـoldKey ويشفّر بـnewKey (null = يفك بس). */
    private fun transformAll(ctx: Context, oldKey: ByteArray?, newKey: ByteArray?): Boolean {
        var ok = true
        val root = Documents.dir(ctx)
        val targets = ArrayList<File>()
        root.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.let { targets.addAll(it) }
        val hist = File(root, "history")
        hist.listFiles()?.forEach { sub ->
            if (sub.isDirectory) {
                sub.listFiles()?.filter { it.isFile && it.name.endsWith(".json") }?.let { targets.addAll(it) }
            }
        }
        for (f in targets) {
            try {
                val text = f.readText()
                val plain = if (isEncryptedText(text)) {
                    val k = oldKey ?: newKey ?: return false
                    openWith(k, text) ?: return false
                } else {
                    text
                }
                val out = if (newKey == null) plain else sealWith(newKey, plain)
                f.writeText(out)
            } catch (e: Exception) {
                ok = false
            }
        }
        return ok
    }
}

/** شاشة كلمة السر اللي بتظهر قبل الملاحظات لو التشفير مفعّل. */
@Composable
fun NotePasswordScreen(onUnlocked: () -> Unit) {

    val context = LocalContext.current
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🔒", fontSize = 40.sp)
        Spacer(Modifier.height(10.dp))
        Text("ملاحظاتك مشفّرة", style = MaterialTheme.typography.titleLarge)
        Text(
            "اكتب كلمة السر عشان تفتح ملاحظاتك",
            style = MaterialTheme.typography.labelSmall
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = pass,
            onValueChange = { pass = it },
            label = { Text("كلمة السر") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
        )
        if (error.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                error,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = {
            if (NoteCrypto.unlock(context, pass)) {
                error = ""
                onUnlocked()
            } else {
                error = "كلمة السر غلط"
            }
        }) { Text("فتح") }
        Spacer(Modifier.height(10.dp))
        Text(
            "مفيش استرجاع لو نسيت كلمة السر — النسخة الاحتياطية بتتفتح بنفس الكلمة.",
            style = MaterialTheme.typography.labelSmall
        )
    }
}
