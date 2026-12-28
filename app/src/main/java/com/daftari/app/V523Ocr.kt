package com.daftari.app

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ٥٫٢٣: القراءة التلقائية للصور (OCR) بعد ما الصورة تتضاف لملاحظة.
 * - بتشتغل في الخلفية على IO (مش بتوقف الواجهة).
 * - نفس محرك Tesseract وموديلاته: اللغة (عربي/إنجليزي/الاتنين) والدقة (عادي/أعلى دقة) من الإعدادات.
 * - الناتج بيتحفظ في خانة «نص الصورة» بتاعة الصورة نفسها (Block.ocrText) وبيظهر تحت الصورة،
 *   ويتعدّل ويتنسخ، ويدخل في البحث الشامل.
 * - لو أول مرة والموديل مش نازل: شاشة التحميل المشتركة ModelDownloads بتظهر لوحدها.
 */
object AutoOcr {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** blockId -> نسبة التقدّم (٠..١٠٠، و-1 = بيجهّز). اللي مش موجود مش شغال. */
    val running = mutableStateMapOf<String, Int>()

    fun isRunning(blockId: String): Boolean = running.containsKey(blockId)

    /**
     * يبدأ قراءة الصورة في الخلفية لو الإعداد «قراءة الصور تلقائيًا» شغال.
     * onText بيتنادى على المين ثريد لما النص يخلص.
     */
    fun start(
        context: Context,
        docId: String,
        blockId: String,
        imagePath: String,
        onText: ((String) -> Unit)? = null
    ) {
        val ctx = context.applicationContext
        val settings = Settings(ctx)
        if (!settings.autoOcr) return
        if (imagePath.isBlank()) return
        if (docId.isBlank() || blockId.isBlank()) return
        if (running.containsKey(blockId)) return
        val langs = Ocr.langsOf(settings.ocrLang)
        val quality = settings.ocrQuality
        running[blockId] = -1
        scope.launch {
            val res = try {
                Ocr.recognize(ctx, imagePath, langs, quality) { p -> running[blockId] = p }
            } catch (e: Exception) {
                Ocr.Result(false, "")
            }
            if (res.ok && res.text.isNotBlank()) {
                runCatching {
                    val doc = Documents.load(ctx, docId)
                    if (doc != null && doc.blocks.any { it.id == blockId }) {
                        val updated = doc.copy(
                            blocks = doc.blocks.map {
                                if (it.id == blockId) it.copy(ocrText = res.text) else it
                            },
                            updatedAt = System.currentTimeMillis()
                        )
                        Documents.save(ctx, updated)
                    }
                }
                withContext(Dispatchers.Main) {
                    runCatching { onText?.invoke(res.text) }
                }
            } else if (res.message.isNotBlank() && !res.message.contains("مفيش نص")) {
                withContext(Dispatchers.Main) {
                    runCatching { ToastCompat.show(ctx, res.message, true) }
                }
            }
            running.remove(blockId)
        }
    }
}
