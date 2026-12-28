package com.daftari.app

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** طريقة حساب المواقيت. */
data class PrayerMethod(
    val id: String,
    val label: String,
    val fajrAngle: Double,
    val ishaAngle: Double,
    val ishaAfterMaghribMinutes: Int = 0
)

/**
 * حساب مواقيت الصلاة فلكيًا (زوايا الشمس + معادلة الزمن + الميل).
 * كل الأوقات بترجع كدقائق من منتصف الليل بالتوقيت المحلي.
 */
object PrayerTimes {

    val methods: List<PrayerMethod> = listOf(
        PrayerMethod("mwl", "رابطة العالم الإسلامي", 18.0, 17.0),
        PrayerMethod("egypt", "الهيئة المصرية العامة للمساحة", 19.5, 17.5),
        PrayerMethod("umm", "أم القرى (مكة)", 18.5, 0.0, 90),
        PrayerMethod("isna", "ISNA (أمريكا الشمالية)", 15.0, 15.0),
        PrayerMethod("karachi", "جامعة العلوم الإسلامية كراتشي", 18.0, 18.0)
    )

    fun method(id: String): PrayerMethod =
        methods.firstOrNull { it.id == id } ?: methods[0]

    val names: List<Pair<String, String>> = listOf(
        PrayerAlarms.KEY_FAJR to "الفجر",
        "sunrise" to "الشروق",
        PrayerAlarms.KEY_DHUHR to "الظهر",
        PrayerAlarms.KEY_ASR to "العصر",
        PrayerAlarms.KEY_MAGHRIB to "المغرب",
        PrayerAlarms.KEY_ISHA to "العشاء"
    )

    data class Times(
        val fajr: Int,
        val sunrise: Int,
        val dhuhr: Int,
        val asr: Int,
        val maghrib: Int,
        val isha: Int
    ) {

        fun minutesFor(key: String): Int? = when (key) {
            PrayerAlarms.KEY_FAJR -> fajr
            PrayerAlarms.KEY_DHUHR -> dhuhr
            PrayerAlarms.KEY_ASR -> asr
            PrayerAlarms.KEY_MAGHRIB -> maghrib
            PrayerAlarms.KEY_ISHA -> isha
            "sunrise" -> sunrise
            else -> null
        }

        /** كل المواقيت بالترتيب مع الاسم. */
        fun list(): List<Triple<String, String, Int>> = listOf(
            Triple(PrayerAlarms.KEY_FAJR, "الفجر", fajr),
            Triple("sunrise", "الشروق", sunrise),
            Triple(PrayerAlarms.KEY_DHUHR, "الظهر", dhuhr),
            Triple(PrayerAlarms.KEY_ASR, "العصر", asr),
            Triple(PrayerAlarms.KEY_MAGHRIB, "المغرب", maghrib),
            Triple(PrayerAlarms.KEY_ISHA, "العشاء", isha)
        )

        /** الصلاة الجاية بعد دقيقة معيّنة (بدون الشروق). */
        fun next(nowMinutes: Int): Pair<String, Int> {
            val prayers = listOf(
                PrayerAlarms.KEY_FAJR to fajr,
                PrayerAlarms.KEY_DHUHR to dhuhr,
                PrayerAlarms.KEY_ASR to asr,
                PrayerAlarms.KEY_MAGHRIB to maghrib,
                PrayerAlarms.KEY_ISHA to isha
            )
            for (p in prayers) {
                if (p.second > nowMinutes) return p
            }
            return PrayerAlarms.KEY_FAJR to (fajr + 1440)
        }

        fun labelOf(key: String): String =
            names.firstOrNull { it.first == key }?.second ?: "الصلاة"
    }

    fun compute(
        lat: Double,
        lng: Double,
        tzHours: Double,
        method: PrayerMethod,
        cal: Calendar = Calendar.getInstance()
    ): Times {
        val jd = julianDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        val t = (jd - 2451545.0) / 36525.0

        // الموقع الظاهري للشمس
        val l0 = norm360(280.46646 + 36000.76983 * t + 0.0003032 * t * t)
        val m = norm360(357.52911 + 35999.05029 * t - 0.0001537 * t * t)
        val e = 0.016708634 - 0.000042037 * t
        val c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(Math.toRadians(m)) +
            (0.019993 - 0.000101 * t) * sin(Math.toRadians(2 * m)) +
            0.000289 * sin(Math.toRadians(3 * m))
        val trueLong = l0 + c
        val omega = 125.04 - 1934.136 * t
        val lambda = Math.toRadians(trueLong - 0.00569 - 0.00478 * sin(Math.toRadians(omega)))
        val eps = Math.toRadians(23.439291 - 0.0130042 * t)
        val dec = asin(sin(eps) * sin(lambda))

        // معادلة الزمن بالدقائق
        val y = tan(eps / 2) * tan(eps / 2)
        val l0r = Math.toRadians(l0)
        val mr = Math.toRadians(m)
        val eqTimeDeg = 4.0 * Math.toDegrees(
            y * sin(2 * l0r) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * l0r) -
                0.5 * y * y * sin(4 * l0r) - 1.25 * e * e * sin(2 * mr)
        )

        val dhuhrUtc = 12.0 - lng / 15.0 - eqTimeDeg / 60.0
        val latR = Math.toRadians(lat)
        val decCos = cos(dec)
        val decSin = sin(dec)

        fun hourAngleFor(altitudeDeg: Double): Double? {
            val denom = cos(latR) * decCos
            if (abs(denom) < 1e-9) return null
            val cosH = (sin(Math.toRadians(altitudeDeg)) - sin(latR) * decSin) / denom
            if (cosH > 1.0 || cosH < -1.0) return null
            return Math.toDegrees(acos(cosH)) / 15.0
        }

        fun localMinutes(utcHours: Double?): Int {
            if (utcHours == null || utcHours.isNaN()) return -1
            var h = utcHours + tzHours
            h = ((h % 24.0) + 24.0) % 24.0
            return Math.round(h * 60.0).toInt().coerceIn(0, 1439)
        }

        val sunriseHa = hourAngleFor(-0.833)
        val fajrHa = hourAngleFor(-method.fajrAngle)
        val asrAlt = Math.toDegrees(atan(1.0 / (1.0 + tan(abs(latR - dec)))))
        val asrHa = hourAngleFor(asrAlt)

        val sunrise = localMinutes(sunriseHa?.let { dhuhrUtc - it })
        val maghrib = localMinutes(sunriseHa?.let { dhuhrUtc + it })
        val dhuhr = localMinutes(dhuhrUtc + 1.0 / 60.0)
        val asr = localMinutes(asrHa?.let { dhuhrUtc + it })

        var fajr = localMinutes(fajrHa?.let { dhuhrUtc - it })
        var isha = if (method.ishaAfterMaghribMinutes > 0) {
            if (maghrib >= 0) (maghrib + method.ishaAfterMaghribMinutes) % 1440 else -1
        } else {
            localMinutes(hourAngleFor(-method.ishaAngle)?.let { dhuhrUtc + it })
        }

        // خطوط عرض عالية: لو الزاوية مش متحققة، نستخدم نسبة من الليل
        if (fajr < 0 && sunrise >= 0) fajr = (sunrise - 84 + 1440) % 1440
        if (isha < 0 && maghrib >= 0) isha = (maghrib + 84) % 1440
        if (sunrise < 0) {
            // شمس لا تغرب/تشرق — قيمة احتياطية عشان الشاشة متبقاش فاضية
            return Times(
                fajr = 5 * 60,
                sunrise = 6 * 60,
                dhuhr = 12 * 60,
                asr = 15 * 60,
                maghrib = 18 * 60,
                isha = 19 * 60 + 30
            )
        }

        return Times(
            fajr = if (fajr < 0) sunrise - 84 else fajr,
            sunrise = sunrise,
            dhuhr = if (dhuhr < 0) 12 * 60 else dhuhr,
            asr = if (asr < 0) dhuhr + 180 else asr,
            maghrib = maghrib,
            isha = if (isha < 0) maghrib + 84 else isha
        )
    }

    private fun norm360(v: Double): Double {
        var x = v % 360.0
        if (x < 0) x += 360.0
        return x
    }

    private fun julianDay(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    /** الوقت الحالي بالدقائق من منتصف الليل. */
    fun nowMinutes(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    /** نص العد التنازلي لصلاة جاية. */
    fun countdownText(nowMinutes: Int, target: Int): String {
        var diff = target - nowMinutes
        if (diff < 0) diff += 1440
        val h = diff / 60
        val m = diff % 60
        return when {
            h > 0 && m > 0 -> "باقي $h س $m د"
            h > 0 -> "باقي $h ساعة"
            m > 0 -> "باقي $m دقيقة"
            else -> "دلوقتي"
        }
    }
}
