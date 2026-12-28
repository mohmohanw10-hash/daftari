package com.daftari.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

/**
 * ٥٫١٥: صورة من الكاميرا أو من المعرض → ملاحظة جديدة فيها الصورة على طول،
 * من غير ما تفتح المحرر. بيتنادى من الويدجتس وإشعار الأدوات.
 * ٥٫١٧: لو جاله EXTRA_NOTE_ID (من ويدجت الملاحظة) الصورة بتتضاف للملاحظة دي
 * بدل ما يعمل ملاحظة جديدة، ووضع «اختيار» بيسأل: كاميرا ولا معرض؟
 */
class QuickImageCaptureActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_NOTE_ID = "note_id"
        const val MODE_CAMERA = "camera"
        const val MODE_GALLERY = "gallery"
        const val MODE_CHOOSE = "choose"
    }

    private var cameraFile: File? = null
    private var noteId: String = ""

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val shot = cameraFile
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            save(shot, shot.name)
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
            save(file, file.name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // رجوع من دوران الشاشة: ما نبدأش التصوير من الأول
        if (savedInstanceState != null) {
            finish()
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

    private fun save(file: File, name: String) {
        try {
            if (noteId.isNotBlank()) {
                val ok = NoteAttach.appendImage(this, noteId, file, name)
                ToastCompat.show(
                    this,
                    if (ok) "اتضافت الصورة للملاحظة" else "مش قادر أضيف الصورة للملاحظة"
                )
            } else {
                val doc = Doc(
                    title = "",
                    blocks = listOf(
                        Block(type = BlockType.IMAGE, imagePath = file.absolutePath, imageName = name)
                    )
                )
                val saved = Documents.save(this, doc)
                for (b in saved.blocks) {
                    if (b.type == BlockType.IMAGE) {
                        runCatching { AutoOcr.start(this, saved.id, b.id, b.imagePath) }
                    }
                }
                ToastCompat.show(this, "اتحفظت ملاحظة فيها الصورة")
            }
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أحفظ الملاحظة")
        }
        finish()
    }
}
