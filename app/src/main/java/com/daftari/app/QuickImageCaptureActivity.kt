package com.daftari.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ٥٫١٥: صورة من الكاميرا أو من المعرض → ملاحظة جديدة فيها الصورة على طول،
 * من غير ما تفتح المحرر. بيتنادى من الويدجتس وإشعار الأدوات.
 * ٥٫١٧: لو جاله EXTRA_NOTE_ID (من ويدجت الملاحظة) الصورة بتتضاف للملاحظة دي
 * بدل ما يعمل ملاحظة جديدة، ووضع «اختيار» بيسأل: كاميرا ولا معرض؟
 * ٥٫٥٤: لو مفيش EXTRA_NOTE_ID (من شريط الإشعارات أو ويدجت الكاميرا/المعرض) بعد التصوير
 * بيطلع شيت من تحت بيفضل لحد ما المستخدم يتصرف عليه (من غير ما يفتح شاشات التطبيق):
 * يضيف الصورة لملاحظة موجودة (بحث) أو ملاحظة جديدة باسم، مع وصف للصورة، وزرار «أضف».
 * ولو قفل الشيت (الرجوع) من غير اختيار → الصورة تتحفظ في ملاحظة جديدة على طول زي الأول.
 */
class QuickImageCaptureActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_NOTE_ID = "note_id"
        const val MODE_CAMERA = "camera"
        const val MODE_GALLERY = "gallery"
        const val MODE_CHOOSE = "choose"
        private const val KEY_SHEET = "v554_sheet"
        private const val KEY_PENDING = "v554_pending"
        private const val KEY_PENDING_NAME = "v554_pending_name"
    }

    private var cameraFile: File? = null
    private var noteId: String = ""
    private var pendingShot: File? = null
    private var pendingName: String = ""
    private var sheetOpen = false

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val shot = cameraFile
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            afterCapture(shot, shot.name)
        } else {
            finish()
        }
    }

    private val gallery = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            finish()
            return@registerForActivityResult
        }
        val file = runCatching { Images.import(this, uri) }.getOrNull()
        if (file == null) {
            ToastCompat.show(this, "مش قادر أضيف الصورة")
            finish()
        } else {
            afterCapture(file, file.name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // رجوع من دوران الشاشة: لو الشيت مفتوح نرجّعه زي ما هو، وإلا ما نبدأش التصوير من الأول
        if (savedInstanceState != null) {
            val p = savedInstanceState.getString(KEY_PENDING) ?: ""
            val f = if (p.isNotBlank()) File(p) else null
            if (savedInstanceState.getBoolean(KEY_SHEET, false) && f != null && f.exists()) {
                pendingShot = f
                pendingName = savedInstanceState.getString(KEY_PENDING_NAME) ?: f.name
                showSheet()
            } else {
                finish()
            }
            return
        }
        // 5.29: جه من شريط الأدوات — نرجّع الفقاعة لو كانت اختفت
        if (intent.getBooleanExtra(MainActivity.EXTRA_FROM_STRIP, false)) {
            runCatching { BubbleService.onStripTouched(this) }
        }
        noteId = intent.getStringExtra(EXTRA_NOTE_ID) ?: ""
        when (intent.getStringExtra(EXTRA_MODE)) {
            MODE_CAMERA -> startCamera()
            MODE_GALLERY -> startGallery()
            MODE_CHOOSE -> {
                try {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("أضف صورة للملاحظة")
                        .setItems(arrayOf("كاميرا", "معرض الصور")) { _, which ->
                            if (which == 0) startCamera() else startGallery()
                        }
                        .setOnCancelListener { finish() }
                        .show()
                } catch (e: Exception) {
                    finish()
                }
            }
            else -> startGallery()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_SHEET, sheetOpen)
        outState.putString(KEY_PENDING, pendingShot?.absolutePath ?: "")
        outState.putString(KEY_PENDING_NAME, pendingName)
    }

    private fun startCamera() {
        try {
            val file = CameraShots.newFile(this)
            cameraFile = file
            camera.launch(CameraShots.uri(this, file))
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أفتح الكاميرا")
            finish()
        }
    }

    private fun startGallery() {
        try {
            gallery.launch(arrayOf("image/*"))
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أفتح المعرض")
            finish()
        }
    }

    private fun afterCapture(file: File, name: String) {
        if (noteId.isNotBlank()) {
            saveDirect(file, name)
        } else if (!Settings(this).photoAskPlace) {
            saveQuickNew(file, name)
        } else {
            pendingShot = file
            pendingName = name
            showSheet()
        }
    }

    /** لما الشيت يكون مقفول من الإعدادات: ملاحظة جديدة فيها الصورة على طول (السلوك القديم). */
    private fun saveQuickNew(file: File, name: String) {
        val ok = runCatching {
            V554PhotoAttach.newNote(this, file, name, "", "")
        }.isSuccess
        ToastCompat.show(this, if (ok) "اتحفظت ملاحظة فيها الصورة" else "مش قادر أحفظ الملاحظة")
        finish()
    }

    /** الطريق القديم: الصورة تروح على طول لملاحظة معيّنة جاهزة (ويدجت الملاحظة). */
    private fun saveDirect(file: File, name: String) {
        try {
            val ok = NoteAttach.appendImage(this, noteId, file, name)
            ToastCompat.show(
                this,
                if (ok) "اتضافت الصورة للملاحظة" else "مش قادر أضيف الصورة للملاحظة"
            )
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أحفظ الملاحظة")
        }
        finish()
    }

    private fun showSheet() {
        val file = pendingShot
        if (file == null || !file.exists()) {
            finish()
            return
        }
        sheetOpen = true
        setContent {
            MaterialTheme {
                Surface(color = Color.Transparent) {
                    V554PhotoAttachSheet(
                        photo = file,
                        photoName = pendingName,
                        onNewNote = { title, caption -> commitNew(title, caption) },
                        onExistingNote = { docId, caption -> commitExisting(docId, caption) },
                        onDefault = { commitDefault() }
                    )
                }
            }
        }
    }

    private fun commitNew(title: String, caption: String) {
        val file = pendingShot
        if (file == null) {
            finish()
            return
        }
        val name = pendingName
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    V554PhotoAttach.newNote(applicationContext, file, name, title, caption)
                }.isSuccess
            }
            ToastCompat.show(
                applicationContext,
                if (ok) "اتحفظت ملاحظة جديدة فيها الصورة" else "مش قادر أحفظ الملاحظة"
            )
            finish()
        }
    }

    private fun commitExisting(docId: String, caption: String) {
        val file = pendingShot
        if (file == null) {
            finish()
            return
        }
        val name = pendingName
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    V554PhotoAttach.addToNote(applicationContext, file, name, docId, caption)
                }.getOrElse { false }
            }
            ToastCompat.show(
                applicationContext,
                if (ok) "اتضافت الصورة للملاحظة" else "مش قادر أضيف الصورة للملاحظة"
            )
            finish()
        }
    }

    /** لو قفل الشيت من غير اختيار: الصورة تتحفظ في ملاحظة جديدة على طول (زي السلوك القديم). */
    private fun commitDefault() {
        val file = pendingShot
        if (file == null) {
            finish()
            return
        }
        val name = pendingName
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    V554PhotoAttach.newNote(applicationContext, file, name, "", "")
                }.isSuccess
            }
            ToastCompat.show(
                applicationContext,
                if (ok) "اتحفظت ملاحظة فيها الصورة" else "مش قادر أحفظ الملاحظة"
            )
            finish()
        }
    }
}
