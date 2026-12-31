package com.daftari.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.TimeZone

/** صور الملاحظات: نسخ لملفات التطبيق وعرضها. */
object Images {

    fun dir(ctx: Context): File = File(ctx.filesDir, "images").apply { mkdirs() }

    fun import(ctx: Context, uri: Uri): File? {
        val mime = try {
            ctx.contentResolver.getType(uri) ?: "image/jpeg"
        } catch (e: Exception) {
            "image/jpeg"
        }
        val ext = when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            mime.contains("gif") -> "gif"
            mime.contains("heic") || mime.contains("heif") -> "heic"
            else -> "jpg"
        }
        val out = File(dir(ctx), "img-" + System.currentTimeMillis() + "-" + (100..999).random() + "." + ext)
        return try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            if (out.exists() && out.length() > 0) out else {
                out.delete()
                null
            }
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    /** يحمّل الصورة بحجم مناسب للعرض (من غير ما يستهلك الرام). */
    fun load(path: String, maxSide: Int = 1600): Bitmap? {
        if (path.isBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = BitmapFactory.decodeFile(path, opts) ?: return null
            // ٥٫٥٣: تطبيق اتجاه التصوير (EXIF) — صور الكاميرا كانت بتفتح متدورة
            applyExif(path, raw)
        } catch (e: Exception) {
            null
        }
    }

    /** ٥٫٥٣: بيلف الصورة حسب تاج الاتجاه في EXIF (صور الكاميرا) عشان العرض والحفظ يبقوا صح. */
    private fun applyExif(path: String, bmp: Bitmap): Bitmap {
        val orientation = try {
            android.media.ExifInterface(path).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL
            )
        } catch (e: Exception) {
            android.media.ExifInterface.ORIENTATION_NORMAL
        }
        val m = android.graphics.Matrix()
        when (orientation) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.postRotate(90f)
                m.postScale(-1f, 1f)
            }
            android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.postRotate(270f)
                m.postScale(-1f, 1f)
            }
            else -> return bmp
        }
        return try {
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (out !== bmp) bmp.recycle()
            out
        } catch (e: Exception) {
            bmp
        }
    }

    /** صورة الملاحظة المعروضة: النسخة المعدّلة لو موجودة، وإلا الأصل. */
    fun loadFor(block: Block, maxSide: Int = 1200): Bitmap? {
        if (block.annotatedPath.isNotBlank()) {
            val annotated = load(block.annotatedPath, maxSide)
            if (annotated != null) return annotated
        }
        return load(block.imagePath, maxSide)
    }
}

/** ملفات الصوت اللي بيسجلها المستخدم (زي الأذان). */
object AudioFiles {

    fun dir(ctx: Context): File = File(ctx.filesDir, "audio").apply { mkdirs() }

    fun import(ctx: Context, uri: Uri, baseName: String = "audio"): File? {
        val mime = try {
            ctx.contentResolver.getType(uri) ?: "audio/mpeg"
        } catch (e: Exception) {
            "audio/mpeg"
        }
        val ext = when {
            mime.contains("wav") -> "wav"
            mime.contains("m4a") || mime.contains("mp4") -> "m4a"
            mime.contains("ogg") -> "ogg"
            mime.contains("aac") -> "aac"
            else -> "mp3"
        }
        val out = File(dir(ctx), "$baseName-" + System.currentTimeMillis() + "." + ext)
        return try {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            if (out.exists() && out.length() > 0) out else {
                out.delete()
                null
            }
        } catch (e: Exception) {
            out.delete()
            null
        }
    }

    /** اسم مقروء للملف (من غير الامتداد). */
    fun displayName(path: String): String {
        if (path.isBlank()) return ""
        val f = File(path)
        return f.nameWithoutExtension
    }
}

/** مدينة جاهزة للإحداثيات. */
data class City(val name: String, val lat: Double, val lng: Double, val tz: Double)

/** مدن جاهزة — المستخدم يقدر يختار منها أو يكتب إحداثياته. */
object Cities {

    val all: List<City> = listOf(
        City("مكة المكرمة", 21.4225, 39.8262, 3.0),
        City("المدينة المنورة", 24.4672, 39.6111, 3.0),
        City("الرياض", 24.7136, 46.6753, 3.0),
        City("جدة", 21.4858, 39.1925, 3.0),
        City("القاهرة", 30.0444, 31.2357, 2.0),
        City("الإسكندرية", 31.2001, 29.9187, 2.0),
        City("الخرطوم", 15.5007, 32.5599, 2.0),
        City("دبي", 25.2048, 55.2708, 4.0),
        City("أبوظبي", 24.4539, 54.3773, 4.0),
        City("الدوحة", 25.2854, 51.5310, 3.0),
        City("الكويت", 29.3759, 47.9774, 3.0),
        City("المنامة", 26.2285, 50.5860, 3.0),
        City("مسقط", 23.5880, 58.3829, 4.0),
        City("صنعاء", 15.3694, 44.1910, 3.0),
        City("عمّان", 31.9454, 35.9284, 3.0),
        City("القدس", 31.7683, 35.2137, 3.0),
        City("بيروت", 33.8938, 35.5018, 3.0),
        City("دمشق", 33.5138, 36.2765, 3.0),
        City("بغداد", 33.3152, 44.3661, 3.0),
        City("طرابلس", 32.8872, 13.1913, 2.0),
        City("تونس", 36.8065, 10.1815, 1.0),
        City("الجزائر", 36.7538, 3.0588, 1.0),
        City("الدار البيضاء", 33.5731, -7.5898, 1.0),
        City("نواكشوط", 18.0735, -15.9582, 0.0),
        City("دوالا", 4.0511, 9.7679, 1.0),
        City("ياوندي", 3.8480, 11.5021, 1.0),
        City("لاغوس", 6.5244, 3.3792, 1.0),
        City("داكار", 14.7167, -17.4677, 0.0),
        City("إسطنبول", 41.0082, 28.9784, 3.0),
        City("لندن", 51.5074, -0.1278, 0.0),
        City("باريس", 48.8566, 2.3522, 1.0),
        City("نيويورك", 40.7128, -74.0060, -5.0)
    )
}

/** تحديد الموقع الحالي من غير مكتبات جوجل. */
object LocationHelper {

    fun hasPermission(ctx: Context): Boolean {
        val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
        val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
        return androidx.core.content.ContextCompat.checkSelfPermission(ctx, fine) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, coarse) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun lastKnown(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: Location? = null
        try {
            for (p in lm.getProviders(true)) {
                val l = try {
                    lm.getLastKnownLocation(p)
                } catch (e: Exception) {
                    null
                }
                if (l != null && (best == null || l.time > best.time)) best = l
            }
        } catch (e: Exception) {
        }
        return best
    }

    /** محاولة واحدة سريعة: آخر موقع معروف، وإلا طلب تحديث واحد بمهلة ١٢ ثانية. */
    fun requestOnce(ctx: Context, onResult: (Location?) -> Unit) {
        if (!hasPermission(ctx)) {
            onResult(null)
            return
        }
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            onResult(null)
            return
        }
        val fallback = lastKnown(ctx)
        var finished = false
        var listener: LocationListener? = null
        val handler = Handler(Looper.getMainLooper())

        fun finish(loc: Location?) {
            if (finished) return
            finished = true
            listener?.let { l ->
                try {
                    lm.removeUpdates(l)
                } catch (e: Exception) {
                }
            }
            onResult(loc ?: fallback)
        }

        val once = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                finish(location)
            }

            override fun onProviderEnabled(provider: String) {}

            override fun onProviderDisabled(provider: String) {}

            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        listener = once

        handler.postDelayed({ finish(null) }, 12000)

        var requested = false
        for (provider in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)) {
            try {
                if (lm.isProviderEnabled(provider)) {
                    lm.requestSingleUpdate(provider, once, Looper.getMainLooper())
                    requested = true
                    break
                }
            } catch (e: Exception) {
            }
        }
        if (!requested) finish(fallback)
    }

    /** فرق التوقيت الحالي للجهاز بالساعات. */
    fun deviceTzHours(): Float {
        val offset = TimeZone.getDefault().getOffset(System.currentTimeMillis())
        return offset / 3600000f
    }
}
