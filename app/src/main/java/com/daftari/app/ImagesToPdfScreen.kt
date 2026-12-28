package com.daftari.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * PDF من صور: تختار صور من المعرض أو تصوّر بالكاميرا، ترتّبهم،
 * وبعدها بيطلع ملف PDF بصفحة A4 لكل صورة.
 */
@Composable
fun ImagesToPdfScreen(onClose: () -> Unit) {

    val context = LocalContext.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()

    var images by remember { mutableStateOf<List<File>>(emptyList()) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pageSize by remember { mutableStateOf(settings.scanPdfSize) }

    val gallery = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    uris.mapNotNull { Images.import(context, it) }
                }
                images = images + added
                ToastCompat.show(context, "اتضافت ${added.size} صورة")
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val shot = cameraFile
        cameraFile = null
        if (ok && shot != null && shot.exists() && shot.length() > 0) {
            images = images + shot
            ToastCompat.show(context, "اتضافت صورة الكاميرا")
        }
    }

    fun shoot() {
        try {
            val file = CameraShots.newFile(context)
            cameraFile = file
            cameraLauncher.launch(CameraShots.uri(context, file))
        } catch (e: Exception) {
            ToastCompat.show(context, "مش قادر أفتح الكاميرا")
        }
    }

    fun buildPdf() {
        if (images.isEmpty()) return
        scope.launch {
            busy = true
            val out = withContext(Dispatchers.IO) { PdfFromImages.build(context, images, pageSize) }
            busy = false
            if (out == null) {
                ToastCompat.show(context, "تعذّر بناء ملف الـPDF", true)
            } else {
                ToastCompat.show(context, "الـPDF جاهز: ${images.size} صفحة")
                Exporter.shareFile(context, out, Exporter.PDF_MIME, "مشاركة ملف PDF")
            }
        }
    }

    /** ٥٫٣٥: «إنشاء وحفظ» — يبني الـPDF ويحفظه في مكان الحفظ الافتراضي من الإعدادات. */
    fun buildPdfAndSave() {
        if (images.isEmpty()) return
        scope.launch {
            busy = true
            val out = withContext(Dispatchers.IO) { PdfFromImages.build(context, images, pageSize) }
            busy = false
            if (out == null) {
                ToastCompat.show(context, "تعذّر بناء ملف الـPDF", true)
            } else {
                val saved = withContext(Dispatchers.IO) { V535.savePdfToDefault(context, out) }
                if (saved != null) {
                    ToastCompat.show(context, "اتحفظ: $saved")
                } else {
                    ToastCompat.show(context, "مقدرتش أحفظ الـPDF", true)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                settings.click()
                onClose()
            }) { Text("‹ رجوع") }
            Text(
                "PDF من صور",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (busy) "بيجهّز…" else "${images.size} صورة",
                style = MaterialTheme.typography.labelMedium
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(onClick = {
                settings.click()
                try {
                    gallery.launch("image/*")
                } catch (e: Exception) {
                    ToastCompat.show(context, "مش قادر أفتح المعرض")
                }
            }) { Text("＋ من المعرض") }
            OutlinedButton(onClick = {
                settings.click()
                shoot()
            }) { Text("📷 كاميرا") }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "مقاس الصفحة:",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(end = 6.dp)
            )
            FilterChip(
                selected = pageSize == "image",
                onClick = {
                    settings.click()
                    pageSize = "image"
                    settings.setScanPdfSize("image")
                },
                label = { Text("على قد الصورة") }
            )
            Spacer(Modifier.width(6.dp))
            FilterChip(
                selected = pageSize == "a4",
                onClick = {
                    settings.click()
                    pageSize = "a4"
                    settings.setScanPdfSize("a4")
                },
                label = { Text("A4") }
            )
        }
        Text(
            if (pageSize == "image") "الصورة بتملأ الصفحة كلها بنفس أبعادها من غير هوامش."
            else "صفحة A4 والصورة بتملأ الصفحة لأقصى حد.",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
        )

        if (images.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(30.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "ضيف صور من المعرض أو الكاميرا، رتّبهم بالترتيب اللي تحبه، وبعدين اضغط «إنشاء PDF».",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(images) { index, file ->
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}.",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Spacer(Modifier.height(0.dp))
                            Text(
                                file.name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                            )
                            TextButton(
                                enabled = index > 0,
                                onClick = {
                                    val list = images.toMutableList()
                                    val item = list.removeAt(index)
                                    list.add(index - 1, item)
                                    images = list
                                }
                            ) { Text("▲") }
                            TextButton(
                                enabled = index < images.size - 1,
                                onClick = {
                                    val list = images.toMutableList()
                                    val item = list.removeAt(index)
                                    list.add(index + 1, item)
                                    images = list
                                }
                            ) { Text("▼") }
                            TextButton(onClick = {
                                images = images.filterNot { it == file }
                            }) {
                                Text("✕", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )

        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { if (images.isNotEmpty()) images = emptyList() }) {
                Text("مسح الكل", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                enabled = images.isNotEmpty() && !busy,
                onClick = {
                    settings.click()
                    buildPdf()
                }
            ) { Text(if (busy) "بيجهّز…" else "إنشاء PDF") }
            OutlinedButton(
                enabled = images.isNotEmpty() && !busy,
                onClick = {
                    settings.click()
                    buildPdfAndSave()
                }
            ) { Text(if (busy) "بيجهّز…" else "💾 إنشاء وحفظ") }
        }
    }
}
