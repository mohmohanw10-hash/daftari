package com.daftari.app

import android.app.AlertDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ٥٫١٥: صورة من الكاميرا أو من المعرض → ملاحظة جديدة فيها الصورة على طول،
 * من غير ما تفتح المحرر. بيتنادى من الويدجت وإشعار الأدوات.
 * ٥٫١٧: لو جاله EXTRA_NOTE_ID (من ويدجت الملاحظة) الصورة بتتضاف للملاحظة دي
 * بدل ما يعمل ملاحظة جديدة، ووضع «اختيار» بيسأل: كاميرا ولا معرض؟
 * ٥٫٥٤: لو مفيش EXTRA_NOTE_ID (من شريط الإشعارات أو ويدجت الكاميرا/المعرض) بعد التصوير
 * بيطلع شيت من تحت بيفضل لحد ما المستخدم يتصرف عليه (من غير ما يفتح شاشات التطبيق):
 * يضيف الصورة لملاحظة موجودة (بحث) أو ملاحظة جديدة باسم، مع وصف للصورة، وزرار «أضف».
 * ولو قفل الشيت (الرجوع) من غير اختيار → الصورة تتحفظ في ملاحظة جديدة على طول.
 * ٥٫٥٥: بنفس الشيت: زر «✏️ الكتابة على الصورة» (محرر الصورة) وزر «➕ إضافة صورة أخرى»
 * (صور متعددة — ٢، ٣، ٤… كل واحدة بوصفها)، وكل وصف يتحفظ فوق صورته برقمها وخط فاصل.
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
        private const val KEY_SHOT_PATHS = "v555_shot_paths"
        private const val KEY_SHOT_NAMES = "v555_shot_names"
        private const val KEY_SHOT_CAPS = "v555_shot_caps"
    }

    private var cameraFile: File? = null
    private var noteId: String = ""
    private var pendingShot: File? = null
    private var pendingName: String = ""
    private var sheetOpen = false
    private var addingMore = false
    private val shots = mutableStateListOf<V555PhotoItem>()

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val shot = cameraFile
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            afterCapture(shot, shot.name)
        } else {
            addingMore = false
            if (!sheetOpen) finish()
        }
    }

    private val gallery = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            addingMore = false
            if (!sheetOpen) finish()
            return@registerForActivityResult
        }
        val file = runCatching { Images.import(this, uri) }.getOrNull()
        if (file == null) {
            addingMore = false
            ToastCompat.show(this, "مش قادر أضيف الصورة")
            if (!sheetOpen) finish()
        } else {
            afterCapture(file, file.name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // رجوع من دوران الشاشة: لو الشيت مفتوح نرجّعه زي ما هو (بصوره وأوصافها)، وإلا ما نبدأش التصوير من الأول
        if (savedInstanceState != null) {
            val p = savedInstanceState.getString(KEY_PENDING) ?: ""
            val f = if (p.isNotBlank()) File(p) else null
            if (savedInstanceState.getBoolean(KEY_SHEET, false) && f != null && f.exists()) {
                pendingShot = f
                pendingName = savedInstanceState.getString(KEY_PENDING_NAME) ?: f.name
                shots.clear()
                val paths = savedInstanceState.getStringArrayList(KEY_SHOT_PATHS) ?: arrayListOf()
                val names = savedInstanceState.getStringArrayList(KEY_SHOT_NAMES) ?: arrayListOf()
                val caps = savedInstanceState.getStringArrayList(KEY_SHOT_CAPS) ?: arrayListOf()
                for (i in paths.indices) {
                    val path = paths[i]
                    if (path.isNotBlank() && File(path).exists()) {
                        shots.add(
                            V555PhotoItem(
                                path = path,
                                name = names.getOrNull(i) ?: File(path).name,
                                caption = caps.getOrNull(i) ?: ""
                            )
                        )
                    }
                }
                if (shots.isEmpty()) shots.add(V555PhotoItem(f.absolutePath, pendingName))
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
                    AlertDialog.Builder(this)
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
        outState.putStringArrayList(KEY_SHOT_PATHS, ArrayList(shots.map { it.path }))
        outState.putStringArrayList(KEY_SHOT_NAMES, ArrayList(shots.map { it.name }))
        outState.putStringArrayList(KEY_SHOT_CAPS, ArrayList(shots.map { it.caption }))
    }

    private fun startCamera() {
        try {
            val file = CameraShots.newFile(this)
            cameraFile = file
            camera.launch(CameraShots.uri(this, file))
        } catch (e: Exception) {
            addingMore = false
            ToastCompat.show(this, "مش قادر أفتح الكاميرا")
            if (!sheetOpen) finish()
        }
    }

    private fun startGallery() {
        try {
            gallery.launch(arrayOf("image/*"))
        } catch (e: Exception) {
            addingMore = false
            ToastCompat.show(this, "مش قادر أفتح المعرض")
            if (!sheetOpen) finish()
        }
    }

    private fun afterCapture(file: File, name: String) {
        addingMore = false
        if (sheetOpen) {
            // ٥٫٥٥: صورة إضافية لنفس الشيت (صور متعددة)
            shots.add(V555PhotoItem(file.absolutePath, name))
            pendingShot = file
            return
        }
        if (noteId.isNotBlank()) {
            saveDirect(file, name)
        } else if (!Settings(this).photoAskPlace) {
            saveQuickNew(file, name)
        } else {
            pendingShot = file
            pendingName = name
            shots.clear()
            shots.add(V555PhotoItem(file.absolutePath, name))
            showSheet()
        }
    }

    /** لو الشيت مقفول من الإعدادات: ملاحظة جديدة فيها الصورة على طول (السلوك القديم). */
    private fun saveQuickNew(file: File, name: String) {
        val ok = runCatching {
            V555PhotoAttach.newNote(this, listOf(V555PhotoItem(file.absolutePath, name)), "")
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

    private fun showAddMore() {
        try {
            AlertDialog.Builder(this)
                .setTitle("إضافة صورة أخرى")
                .setItems(arrayOf("كاميرا", "معرض الصور")) { _, which ->
                    addingMore = true
                    if (which == 0) startCamera() else startGallery()
                }
                .setNegativeButton("إلغاء", null)
                .setOnCancelListener { addingMore = false }
                .show()
        } catch (e: Exception) {
            ToastCompat.show(this, "مش قادر أفتح الاختيار")
        }
    }

    private fun showSheet() {
        val file = pendingShot
        if (file == null || !file.exists() || shots.isEmpty()) {
            finish()
            return
        }
        sheetOpen = true
        setContent {
            MaterialTheme {
                Surface(color = Color.Transparent) {
                    V555PhotoAttachSheet(
                        photos = shots,
                        onItemsChange = { list ->
                            shots.clear()
                            shots.addAll(list)
                        },
                        onAddMore = { showAddMore() },
                        onNewNote = { title -> commitNew(title) },
                        onExistingNote = { docId -> commitExisting(docId) },
                        onDefault = { commitDefault() }
                    )
                }
            }
        }
    }

    private fun commitNew(title: String) {
        val items = shots.toList()
        if (items.isEmpty()) {
            finish()
            return
        }
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    V555PhotoAttach.newNote(applicationContext, items, title)
                }.isSuccess
            }
            ToastCompat.show(
                applicationContext,
                if (ok) {
                    if (items.size > 1) "اتحفظت ملاحظة جديدة فيها ${v555Digits(items.size)} صور"
                    else "اتحفظت ملاحظة جديدة فيها الصورة"
                } else "مش قادر أحفظ الملاحظة"
            )
            finish()
        }
    }

    private fun commitExisting(docId: String) {
        val items = shots.toList()
        if (items.isEmpty()) {
            finish()
            return
        }
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    V555PhotoAttach.addToNote(applicationContext, docId, items)
                }.getOrElse { false }
            }
            ToastCompat.show(
                applicationContext,
                if (ok) {
                    if (items.size > 1) "اتضافت ${v555Digits(items.size)} صور للملاحظة"
                    else "اتضافت الصورة للملاحظة"
                } else "مش قادر أضيف الصور للملاحظة"
            )
            finish()
        }
    }

    /** لو قفل الشيت من غير اختيار: كل الصور (ووصفها) تتحفظ في ملاحظة جديدة على طول. */
    private fun commitDefault() {
        val items = shots.toList()
        if (items.isEmpty()) {
            finish()
            return
        }
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    V555PhotoAttach.newNote(applicationContext, items, "")
                }.isSuccess
            }
            ToastCompat.show(
                applicationContext,
                if (ok) "اتحفظت ملاحظة فيها الصور" else "مش قادر أحفظ الملاحظة"
            )
            finish()
        }
    }
}
