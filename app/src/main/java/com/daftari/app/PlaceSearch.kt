package com.daftari.app

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.TimeZone

/**
 * البحث عن مكان بالاسم (مدينة أو بلد) للصلاة.
 * الطريق الأول: Geocoder بتاع أندرويد (بيحتاج إنترنت) ويرجّع لحد ١٠ نتايج بالبلد.
 * الطريق التاني: قايمة مدن متحزّمة جوه التطبيق تشتغل من غير إنترنت.
 */
object PlaceSearch {

    /** نتيجة بحث: اسم المكان، البلد، الإحداثيات، وفرق التوقيت عن UTC. */
    data class Hit(
        val name: String,
        val country: String,
        val lat: Double,
        val lng: Double,
        val tz: Double,
        val source: String
    )

    /** فرق التوقيت التقريبي لكل بلد — بيستخدم لما Geocoder مايرجّعش منطقة توقيت. */
    private val countryTz: Map<String, Double> = mapOf(
        "EG" to 2.0, "SA" to 3.0, "AE" to 4.0, "QA" to 3.0, "KW" to 3.0, "BH" to 3.0,
        "OM" to 4.0, "YE" to 3.0, "JO" to 3.0, "PS" to 3.0, "LB" to 3.0, "SY" to 3.0,
        "IQ" to 3.0, "LY" to 2.0, "TN" to 1.0, "DZ" to 1.0, "MA" to 1.0, "MR" to 0.0,
        "SD" to 2.0, "CM" to 1.0, "NG" to 1.0, "GH" to 0.0, "SN" to 0.0, "CI" to 0.0,
        "KE" to 3.0, "ET" to 3.0, "TZ" to 3.0, "UG" to 3.0, "ZA" to 2.0, "TR" to 3.0,
        "IR" to 3.5, "PK" to 5.0, "IN" to 5.5, "BD" to 6.0, "ID" to 7.0, "MY" to 8.0,
        "SG" to 8.0, "TH" to 7.0, "VN" to 7.0, "PH" to 8.0, "CN" to 8.0, "JP" to 9.0,
        "KR" to 9.0, "AU" to 10.0, "NZ" to 12.0, "GB" to 0.0, "IE" to 0.0, "FR" to 1.0,
        "DE" to 1.0, "IT" to 1.0, "ES" to 1.0, "NL" to 1.0, "BE" to 1.0, "SE" to 1.0,
        "NO" to 1.0, "DK" to 1.0, "PL" to 1.0, "RU" to 3.0, "UA" to 2.0, "GR" to 2.0,
        "PT" to 0.0, "CH" to 1.0, "AT" to 1.0, "CA" to -5.0, "US" to -5.0, "MX" to -6.0,
        "BR" to -3.0, "AR" to -3.0, "CL" to -4.0, "CO" to -5.0, "PE" to -5.0
    )

    /** مدن أساسية متحزّمة — بتشتغل من غير إنترنت، وبتكمّل نتايج Geocoder. */
    private val offline: List<Hit> = listOf(
        Hit("مكة المكرمة", "السعودية", 21.4225, 39.8262, 3.0, "offline"),
        Hit("المدينة المنورة", "السعودية", 24.4672, 39.6111, 3.0, "offline"),
        Hit("الرياض", "السعودية", 24.7136, 46.6753, 3.0, "offline"),
        Hit("جدة", "السعودية", 21.4858, 39.1925, 3.0, "offline"),
        Hit("الدمام", "السعودية", 26.4207, 50.0888, 3.0, "offline"),
        Hit("القاهرة", "مصر", 30.0444, 31.2357, 2.0, "offline"),
        Hit("الجيزة", "مصر", 30.0131, 31.2089, 2.0, "offline"),
        Hit("الإسكندرية", "مصر", 31.2001, 29.9187, 2.0, "offline"),
        Hit("المنصورة", "مصر", 31.0409, 31.3785, 2.0, "offline"),
        Hit("أسيوط", "مصر", 27.1809, 31.1837, 2.0, "offline"),
        Hit("أسوان", "مصر", 24.0889, 32.8998, 2.0, "offline"),
        Hit("بورسعيد", "مصر", 31.2653, 32.3019, 2.0, "offline"),
        Hit("الخرطوم", "السودان", 15.5007, 32.5599, 2.0, "offline"),
        Hit("دبي", "الإمارات", 25.2048, 55.2708, 4.0, "offline"),
        Hit("أبوظبي", "الإمارات", 24.4539, 54.3773, 4.0, "offline"),
        Hit("الشارقة", "الإمارات", 25.3463, 55.4209, 4.0, "offline"),
        Hit("الدوحة", "قطر", 25.2854, 51.5310, 3.0, "offline"),
        Hit("الكويت", "الكويت", 29.3759, 47.9774, 3.0, "offline"),
        Hit("المنامة", "البحرين", 26.2285, 50.5860, 3.0, "offline"),
        Hit("مسقط", "عمان", 23.5880, 58.3829, 4.0, "offline"),
        Hit("صنعاء", "اليمن", 15.3694, 44.1910, 3.0, "offline"),
        Hit("عدن", "اليمن", 12.7855, 45.0187, 3.0, "offline"),
        Hit("عمّان", "الأردن", 31.9454, 35.9284, 3.0, "offline"),
        Hit("القدس", "فلسطين", 31.7683, 35.2137, 3.0, "offline"),
        Hit("غزة", "فلسطين", 31.5017, 34.4668, 3.0, "offline"),
        Hit("بيروت", "لبنان", 33.8938, 35.5018, 3.0, "offline"),
        Hit("دمشق", "سوريا", 33.5138, 36.2765, 3.0, "offline"),
        Hit("بغداد", "العراق", 33.3152, 44.3661, 3.0, "offline"),
        Hit("الموصل", "العراق", 36.3350, 43.1189, 3.0, "offline"),
        Hit("كربلاء", "العراق", 32.6160, 44.0249, 3.0, "offline"),
        Hit("طرابلس", "ليبيا", 32.8872, 13.1913, 2.0, "offline"),
        Hit("بنغازي", "ليبيا", 32.1167, 20.0667, 2.0, "offline"),
        Hit("تونس", "تونس", 36.8065, 10.1815, 1.0, "offline"),
        Hit("الجزائر", "الجزائر", 36.7538, 3.0588, 1.0, "offline"),
        Hit("وهران", "الجزائر", 35.6971, -0.6308, 1.0, "offline"),
        Hit("الدار البيضاء", "المغرب", 33.5731, -7.5898, 1.0, "offline"),
        Hit("الرباط", "المغرب", 34.0209, -6.8416, 1.0, "offline"),
        Hit("مراكش", "المغرب", 31.6295, -7.9811, 1.0, "offline"),
        Hit("نواكشوط", "موريتانيا", 18.0735, -15.9582, 0.0, "offline"),
        Hit("دوالا", "الكاميرون", 4.0511, 9.7679, 1.0, "offline"),
        Hit("ياوندي", "الكاميرون", 3.8480, 11.5021, 1.0, "offline"),
        Hit("لاغوس", "نيجيريا", 6.5244, 3.3792, 1.0, "offline"),
        Hit("أبوجا", "نيجيريا", 9.0765, 7.3986, 1.0, "offline"),
        Hit("أكرا", "غانا", 5.6037, -0.1870, 0.0, "offline"),
        Hit("داكار", "السنغال", 14.7167, -17.4677, 0.0, "offline"),
        Hit("أديس أبابا", "إثيوبيا", 9.1450, 38.7469, 3.0, "offline"),
        Hit("نيروبي", "كينيا", -1.2921, 36.8219, 3.0, "offline"),
        Hit("إسطنبول", "تركيا", 41.0082, 28.9784, 3.0, "offline"),
        Hit("أنقرة", "تركيا", 39.9334, 32.8597, 3.0, "offline"),
        Hit("طهران", "إيران", 35.6892, 51.3890, 3.5, "offline"),
        Hit("لندن", "بريطانيا", 51.5074, -0.1278, 0.0, "offline"),
        Hit("باريس", "فرنسا", 48.8566, 2.3522, 1.0, "offline"),
        Hit("برلين", "ألمانيا", 52.5200, 13.4050, 1.0, "offline"),
        Hit("روما", "إيطاليا", 41.9028, 12.4964, 1.0, "offline"),
        Hit("مدريد", "إسبانيا", 40.4168, -3.7038, 1.0, "offline"),
        Hit("أمستردام", "هولندا", 52.3676, 4.9041, 1.0, "offline"),
        Hit("بروكسل", "بلجيكا", 50.8503, 4.3517, 1.0, "offline"),
        Hit("ستوكهولم", "السويد", 59.3293, 18.0686, 1.0, "offline"),
        Hit("أوسلو", "النرويج", 59.9139, 10.7522, 1.0, "offline"),
        Hit("كوبنهاجن", "الدنمارك", 55.6761, 12.5683, 1.0, "offline"),
        Hit("موسكو", "روسيا", 55.7558, 37.6173, 3.0, "offline"),
        Hit("كييف", "أوكرانيا", 50.4501, 30.5234, 2.0, "offline"),
        Hit("أثينا", "اليونان", 37.9838, 23.7275, 2.0, "offline"),
        Hit("لشبونة", "البرتغال", 38.7223, -9.1393, 0.0, "offline"),
        Hit("فيينا", "النمسا", 48.2082, 16.3738, 1.0, "offline"),
        Hit("كراتشي", "باكستان", 24.8607, 67.0011, 5.0, "offline"),
        Hit("لاهور", "باكستان", 31.5204, 74.3587, 5.0, "offline"),
        Hit("دلهي", "الهند", 28.6139, 77.2090, 5.5, "offline"),
        Hit("مومباي", "الهند", 19.0760, 72.8777, 5.5, "offline"),
        Hit("دكا", "بنغلاديش", 23.8103, 90.4125, 6.0, "offline"),
        Hit("جاكرتا", "إندونيسيا", -6.2088, 106.8456, 7.0, "offline"),
        Hit("كوالالمبور", "ماليزيا", 3.1390, 101.6869, 8.0, "offline"),
        Hit("سنغافورة", "سنغافورة", 1.3521, 103.8198, 8.0, "offline"),
        Hit("بانكوك", "تايلاند", 13.7563, 100.5018, 7.0, "offline"),
        Hit("بكين", "الصين", 39.9042, 116.4074, 8.0, "offline"),
        Hit("طوكيو", "اليابان", 35.6762, 139.6503, 9.0, "offline"),
        Hit("سيول", "كوريا الجنوبية", 37.5665, 126.9780, 9.0, "offline"),
        Hit("سيدني", "أستراليا", -33.8688, 151.2093, 10.0, "offline"),
        Hit("نيويورك", "أمريكا", 40.7128, -74.0060, -5.0, "offline"),
        Hit("شيكاغو", "أمريكا", 41.8781, -87.6298, -6.0, "offline"),
        Hit("لوس أنجلوس", "أمريكا", 34.0522, -118.2437, -8.0, "offline"),
        Hit("تورونتو", "كندا", 43.6532, -79.3832, -5.0, "offline"),
        Hit("مونتريال", "كندا", 45.5017, -73.5673, -5.0, "offline"),
        Hit("مكسيكو سيتي", "المكسيك", 19.4326, -99.1332, -6.0, "offline"),
        Hit("ساو باولو", "البرازيل", -23.5505, -46.6333, -3.0, "offline"),
        Hit("بوينس آيرس", "الأرجنتين", -34.6037, -58.3816, -3.0, "offline")
    )

    /** أسماء إنجليزية شائعة للمدن الأساسية عشان الكتابة بالإنجليزي تشتغل من غير إنترنت. */
    private val englishNames: Map<String, String> = mapOf(
        "cairo" to "القاهرة", "alexandria" to "الإسكندرية", "giza" to "الجيزة",
        "makkah" to "مكة المكرمة", "mecca" to "مكة المكرمة", "medina" to "المدينة المنورة",
        "riyadh" to "الرياض", "jeddah" to "جدة", "dammam" to "الدمام",
        "dubai" to "دبي", "abudhabi" to "أبوظبي", "sharjah" to "الشارقة",
        "doha" to "الدوحة", "kuwait" to "الكويت", "manama" to "المنامة", "muscat" to "مسقط",
        "sanaa" to "صنعاء", "aden" to "عدن", "amman" to "عمّان", "jerusalem" to "القدس",
        "gaza" to "غزة", "beirut" to "بيروت", "damascus" to "دمشق", "baghdad" to "بغداد",
        "mosul" to "الموصل", "karbala" to "كربلاء", "tripoli" to "طرابلس",
        "benghazi" to "بنغازي", "tunis" to "تونس", "algiers" to "الجزائر",
        "oran" to "وهران", "casablanca" to "الدار البيضاء", "rabat" to "الرباط",
        "marrakesh" to "مراكش", "nouakchott" to "نواكشوط", "douala" to "دوالا",
        "yaounde" to "ياوندي", "lagos" to "لاغوس", "abuja" to "أبوجا", "accra" to "أكرا",
        "dakar" to "داكار", "addisababa" to "أديس أبابا", "nairobi" to "نيروبي",
        "istanbul" to "إسطنبول", "ankara" to "أنقرة", "tehran" to "طهران",
        "khartoum" to "الخرطوم", "mansoura" to "المنصورة", "assiut" to "أسيوط",
        "aswan" to "أسوان", "portsaid" to "بورسعيد",
        "london" to "لندن", "paris" to "باريس", "berlin" to "برلين", "rome" to "روما",
        "madrid" to "مدريد", "amsterdam" to "أمستردام", "brussels" to "بروكسل",
        "stockholm" to "ستوكهولم", "oslo" to "أوسلو", "copenhagen" to "كوبنهاجن",
        "moscow" to "موسكو", "kyiv" to "كييف", "athens" to "أثينا", "lisbon" to "لشبونة",
        "vienna" to "فيينا", "karachi" to "كراتشي", "lahore" to "لاهور", "delhi" to "دلهي",
        "mumbai" to "مومباي", "dhaka" to "دكا", "jakarta" to "جاكرتا",
        "kualalumpur" to "كوالالمبور", "singapore" to "سنغافورة", "bangkok" to "بانكوك",
        "beijing" to "بكين", "tokyo" to "طوكيو", "seoul" to "سيول", "sydney" to "سيدني",
        "newyork" to "نيويورك", "chicago" to "شيكاغو", "losangeles" to "لوس أنجلوس",
        "toronto" to "تورونتو", "montreal" to "مونتريال", "mexicocity" to "مكسيكو سيتي",
        "saopaulo" to "ساو باولو", "buenosaires" to "بوينس آيرس"
    )

    private fun normalize(s: String): String =
        s.lowercase().replace(" ", "").replace("-", "").replace("'", "").trim()

    /** بحث محلي في القايمة المتحزّمة: بالعربي أو بالإنجليزي. */
    fun searchOffline(query: String): List<Hit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val direct = offline.filter { it.name.contains(q) || it.country.contains(q) }
        if (direct.isNotEmpty()) return direct.take(10)
        return englishIndex(q).take(10)
    }

    private fun englishIndex(query: String): List<Hit> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<Hit>()
        for ((en, ar) in englishNames) {
            if (en.startsWith(q) || en.contains(q)) {
                offline.firstOrNull { it.name == ar }?.let { hits.add(it) }
            }
        }
        return hits
    }

    private fun deviceTzHours(): Double {
        val tz = TimeZone.getDefault()
        return tz.getOffset(System.currentTimeMillis()).toDouble() / 3600000.0
    }

    private fun tzForCountry(code: String?): Double {
        val c = (code ?: "").uppercase()
        return countryTz[c] ?: deviceTzHours()
    }

    /** بحث بالاسم: Geocoder الأول (لو فيه إنترنت) وبعدين القايمة المتحزّمة. */
    suspend fun search(ctx: Context, query: String): List<Hit> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        val live = ArrayList<Hit>()
        try {
            val geocoder = Geocoder(ctx)
            if (Geocoder.isPresent()) {
                @Suppress("DEPRECATION")
                val results = geocoder.getFromLocationName(q, 10)
                if (results != null) {
                    for (a in results) {
                        if (a.latitude == 0.0 && a.longitude == 0.0) continue
                        val name = listOfNotNull(
                            a.locality, a.subAdminArea, a.adminArea
                        ).firstOrNull { it.isNotBlank() } ?: (a.featureName ?: q)
                        val country = a.countryName ?: ""
                        live.add(
                            Hit(
                                name = name,
                                country = country,
                                lat = a.latitude,
                                lng = a.longitude,
                                tz = tzForCountry(a.countryCode),
                                source = "geocoder"
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            // مفيش نت أو الخدمة مش متاحة — نكمل بالقايمة المتحزّمة
        }
        val offlineHits = searchOffline(q)
        val merged = ArrayList<Hit>()
        val seen = HashSet<String>()
        for (h in live + offlineHits) {
            val key = h.name + "|" + Math.round(h.lat * 100) + "|" + Math.round(h.lng * 100)
            if (seen.add(key)) merged.add(h)
        }
        if (merged.isEmpty()) {
            val byCountry = offline.filter { normalize(it.country).contains(normalize(q)) }
            return@withContext byCountry.take(10)
        }
        merged.take(10)
    }

    /** اسم المنطقة من الإحداثيات: المحافظة/المنطقة ثم البلد. بيرجّع null لو فشل. */
    suspend fun reverseName(ctx: Context, lat: Double, lng: Double): String? =
        withContext(Dispatchers.IO) {
            try {
                val geocoder = Geocoder(ctx)
                if (!Geocoder.isPresent()) return@withContext null
                @Suppress("DEPRECATION")
                val list = geocoder.getFromLocation(lat, lng, 1)
                val a = list?.firstOrNull() ?: return@withContext null
                val parts = ArrayList<String>()
                val area = a.locality ?: a.subAdminArea ?: a.adminArea
                if (!area.isNullOrBlank()) parts.add(area)
                val sub = a.subAdminArea
                if (!sub.isNullOrBlank() && sub != area) parts.add(sub)
                val country = a.countryName
                if (!country.isNullOrBlank()) parts.add(country)
                if (parts.isEmpty()) null else parts.joinToString("، ")
            } catch (e: Exception) {
                null
            }
        }
}
