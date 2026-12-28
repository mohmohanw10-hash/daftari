package com.daftari.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** دولة مع مفتاح الاتصال الدولي. */
data class QCountry(val code: String, val name: String, val dial: String)

/** قايمة الدول الشائعة (مصر الأولى وافتراضي). */
object QCountries {

    val all: List<QCountry> = listOf(
        QCountry("EG", "مصر", "+20"),
        QCountry("CM", "الكاميرون", "+237"),
        QCountry("JP", "اليابان", "+81"),
        QCountry("GA", "الجابون", "+241"),
        QCountry("VA", "الفاتيكان", "+379"),
        QCountry("ET", "إثيوبيا", "+251"),
        QCountry("AZ", "أذربيجان", "+994"),
        QCountry("AM", "أرمينيا", "+374"),
        QCountry("ER", "إريتريا", "+291"),
        QCountry("CV", "الرأس الأخضر", "+238"),
        QCountry("ES", "إسبانيا", "+34"),
        QCountry("AU", "أستراليا", "+61"),
        QCountry("EE", "إستونيا", "+372"),
        QCountry("IL", "إسرائيل", "+972"),
        QCountry("SZ", "إسواتيني", "+268"),
        QCountry("CF", "أفريقيا الوسطى", "+236"),
        QCountry("AF", "أفغانستان", "+93"),
        QCountry("AL", "ألبانيا", "+355"),
        QCountry("MV", "المالديف", "+960"),
        QCountry("DE", "ألمانيا", "+49"),
        QCountry("AG", "أنتيغوا وبربودا", "+1"),
        QCountry("AD", "أندورا", "+376"),
        QCountry("ID", "إندونيسيا", "+62"),
        QCountry("AO", "أنغولا", "+244"),
        QCountry("BS", "الباهاما", "+1"),
        QCountry("UY", "أوروغواي", "+598"),
        QCountry("UZ", "أوزبكستان", "+998"),
        QCountry("UG", "أوغندا", "+256"),
        QCountry("UA", "أوكرانيا", "+380"),
        QCountry("IR", "إيران", "+98"),
        QCountry("IE", "أيرلندا", "+353"),
        QCountry("IS", "آيسلندا", "+354"),
        QCountry("IT", "إيطاليا", "+39"),
        QCountry("PG", "بابوا غينيا الجديدة", "+675"),
        QCountry("PY", "باراغواي", "+595"),
        QCountry("PK", "باكستان", "+92"),
        QCountry("PW", "بالاو", "+680"),
        QCountry("BB", "بربادوس", "+1"),
        QCountry("BN", "بروناي", "+673"),
        QCountry("ME", "الجبل الأسود", "+382"),
        QCountry("BE", "بلجيكا", "+32"),
        QCountry("BG", "بلغاريا", "+359"),
        QCountry("BZ", "بليز", "+501"),
        QCountry("BD", "بنجلاديش", "+880"),
        QCountry("PA", "بنما", "+507"),
        QCountry("BJ", "بنين", "+229"),
        QCountry("BT", "بوتان", "+975"),
        QCountry("BW", "بوتسوانا", "+267"),
        QCountry("PR", "بورتوريكو", "+1"),
        QCountry("BF", "بوركينا فاسو", "+226"),
        QCountry("BI", "بوروندي", "+257"),
        QCountry("PL", "بولندا", "+48"),
        QCountry("BO", "بوليفيا", "+591"),
        QCountry("PE", "بيرو", "+51"),
        QCountry("BY", "بيلاروسيا", "+375"),
        QCountry("TH", "تايلاند", "+66"),
        QCountry("TW", "تايوان", "+886"),
        QCountry("TM", "تركمانستان", "+993"),
        QCountry("TR", "تركيا", "+90"),
        QCountry("TT", "ترينيداد وتوباغو", "+1"),
        QCountry("TD", "تشاد", "+235"),
        QCountry("CL", "تشيلي", "+56"),
        QCountry("TZ", "تنزانيا", "+255"),
        QCountry("TG", "توغو", "+228"),
        QCountry("TV", "توفالو", "+688"),
        QCountry("TN", "تونس", "+216"),
        QCountry("TO", "تونغا", "+676"),
        QCountry("TL", "تيمور الشرقية", "+670"),
        QCountry("JM", "جامايكا", "+1"),
        QCountry("KM", "جزر القمر", "+269"),
        QCountry("SB", "جزر سليمان", "+677"),
        QCountry("MH", "جزر مارشال", "+692"),
        QCountry("ZA", "جنوب أفريقيا", "+27"),
        QCountry("SS", "جنوب السودان", "+211"),
        QCountry("GE", "جورجيا", "+995"),
        QCountry("DJ", "جيبوتي", "+253"),
        QCountry("EH", "الصحراء الغربية", "+212"),
        QCountry("BH", "البحرين", "+973"),
        QCountry("DM", "دومينيكا", "+1"),
        QCountry("BR", "البرازيل", "+55"),
        QCountry("IQ", "العراق", "+964"),
        QCountry("PT", "البرتغال", "+351"),
        QCountry("AR", "الأرجنتين", "+54"),
        QCountry("JO", "الأردن", "+962"),
        QCountry("RW", "رواندا", "+250"),
        QCountry("RU", "روسيا", "+7"),
        QCountry("RO", "رومانيا", "+40"),
        QCountry("NO", "النرويج", "+47"),
        QCountry("DZ", "الجزائر", "+213"),
        QCountry("ZM", "زامبيا", "+260"),
        QCountry("ZW", "زيمبابوي", "+263"),
        QCountry("CI", "ساحل العاج", "+225"),
        QCountry("WS", "ساموا", "+685"),
        QCountry("SM", "سان مارينو", "+378"),
        QCountry("VC", "سانت فينسنت والغرينادين", "+1"),
        QCountry("KN", "سانت كيتس ونيفيس", "+1"),
        QCountry("LC", "سانت لوسيا", "+1"),
        QCountry("ST", "ساو تومي وبرينسيبي", "+239"),
        QCountry("LK", "سريلانكا", "+94"),
        QCountry("SK", "سلوفاكيا", "+421"),
        QCountry("SI", "سلوفينيا", "+386"),
        QCountry("SG", "سنغافورة", "+65"),
        QCountry("SY", "سوريا", "+963"),
        QCountry("SR", "سورينام", "+597"),
        QCountry("CH", "سويسرا", "+41"),
        QCountry("SL", "سيراليون", "+232"),
        QCountry("SC", "سيشل", "+248"),
        QCountry("CZ", "التشيك", "+420"),
        QCountry("RS", "صربيا", "+381"),
        QCountry("TJ", "طاجيكستان", "+992"),
        QCountry("OM", "عمان", "+968"),
        QCountry("SA", "السعودية", "+966"),
        QCountry("GM", "غامبيا", "+220"),
        QCountry("GH", "غانا", "+233"),
        QCountry("MA", "المغرب", "+212"),
        QCountry("GD", "غرينادا", "+1"),
        QCountry("GL", "غرينلاند", "+299"),
        QCountry("GT", "غواتيمالا", "+502"),
        QCountry("GY", "غيانا", "+592"),
        QCountry("GN", "غينيا", "+224"),
        QCountry("GQ", "غينيا الاستوائية", "+240"),
        QCountry("GW", "غينيا بيساو", "+245"),
        QCountry("VU", "فانواتو", "+678"),
        QCountry("FR", "فرنسا", "+33"),
        QCountry("PS", "فلسطين", "+970"),
        QCountry("VE", "فنزويلا", "+58"),
        QCountry("FI", "فنلندا", "+358"),
        QCountry("VN", "فيتنام", "+84"),
        QCountry("FJ", "فيجي", "+679"),
        QCountry("CY", "قبرص", "+357"),
        QCountry("QA", "قطر", "+974"),
        QCountry("KG", "قيرغيزستان", "+996"),
        QCountry("KZ", "كازاخستان", "+7"),
        QCountry("HR", "كرواتيا", "+385"),
        QCountry("MX", "المكسيك", "+52"),
        QCountry("KH", "كمبوديا", "+855"),
        QCountry("CA", "كندا", "+1"),
        QCountry("EC", "الإكوادور", "+593"),
        QCountry("CU", "كوبا", "+53"),
        QCountry("KR", "كوريا الجنوبية", "+82"),
        QCountry("KP", "كوريا الشمالية", "+850"),
        QCountry("CR", "كوستاريكا", "+506"),
        QCountry("XK", "كوسوفو", "+383"),
        QCountry("CO", "كولومبيا", "+57"),
        QCountry("KI", "كيريباتي", "+686"),
        QCountry("KE", "كينيا", "+254"),
        QCountry("LV", "لاتفيا", "+371"),
        QCountry("LA", "لاوس", "+856"),
        QCountry("US", "الولايات المتحدة", "+1"),
        QCountry("LB", "لبنان", "+961"),
        QCountry("PH", "الفلبين", "+63"),
        QCountry("SV", "السلفادور", "+503"),
        QCountry("LU", "لوكسمبورغ", "+352"),
        QCountry("LY", "ليبيا", "+218"),
        QCountry("LR", "ليبيريا", "+231"),
        QCountry("LT", "ليتوانيا", "+370"),
        QCountry("LI", "ليختنشتاين", "+423"),
        QCountry("LS", "ليسوتو", "+266"),
        QCountry("AE", "الإمارات", "+971"),
        QCountry("MO", "ماكاو", "+853"),
        QCountry("MW", "مالاوي", "+265"),
        QCountry("MT", "مالطا", "+356"),
        QCountry("ML", "مالي", "+223"),
        QCountry("MY", "ماليزيا", "+60"),
        QCountry("MG", "مدغشقر", "+261"),
        QCountry("AT", "النمسا", "+43"),
        QCountry("MK", "مقدونيا الشمالية", "+389"),
        QCountry("GB", "المملكة المتحدة", "+44"),
        QCountry("YE", "اليمن", "+967"),
        QCountry("MN", "منغوليا", "+976"),
        QCountry("MR", "موريتانيا", "+222"),
        QCountry("MU", "موريشيوس", "+230"),
        QCountry("MZ", "موزمبيق", "+258"),
        QCountry("MD", "مولدوفا", "+373"),
        QCountry("MC", "موناكو", "+377"),
        QCountry("MM", "ميانمار", "+95"),
        QCountry("FM", "ميكرونيزيا", "+691"),
        QCountry("NA", "ناميبيا", "+264"),
        QCountry("NR", "ناورو", "+674"),
        QCountry("IN", "الهند", "+91"),
        QCountry("SN", "السنغال", "+221"),
        QCountry("DK", "الدنمارك", "+45"),
        QCountry("NP", "نيبال", "+977"),
        QCountry("NG", "نيجيريا", "+234"),
        QCountry("NI", "نيكاراغوا", "+505"),
        QCountry("NZ", "نيوزيلندا", "+64"),
        QCountry("HT", "هايتي", "+509"),
        QCountry("HN", "هندوراس", "+504"),
        QCountry("HU", "هنغاريا", "+36"),
        QCountry("NL", "هولندا", "+31"),
        QCountry("HK", "هونغ كونغ", "+852"),
        QCountry("SD", "السودان", "+249"),
        QCountry("BA", "البوسنة والهرسك", "+387"),
        QCountry("SO", "الصومال", "+252"),
        QCountry("DO", "الدومينيكان", "+1"),
        QCountry("GR", "اليونان", "+30"),
        QCountry("CG", "الكونغو", "+242"),
        QCountry("CD", "الكونغو الديمقراطية", "+243"),
        QCountry("KW", "الكويت", "+965"),
        QCountry("SE", "السويد", "+46"),
        QCountry("NE", "النيجر", "+227"),
        QCountry("CN", "الصين", "+86")
    )

    fun byCode(code: String): QCountry =
        all.firstOrNull { it.code == code.trim().uppercase() } ?: all.first()

    /** علم الدولة من كود الحرفين (إيموجي). */
    fun flag(code: String): String {
        val c = code.trim().uppercase()
        if (c.length != 2) return "🏳"
        return try {
            val a = Character.toChars(0x1F1E6 + (c[0] - 'A'))
            val b = Character.toChars(0x1F1E6 + (c[1] - 'A'))
            String(a) + String(b)
        } catch (e: Exception) {
            "🏳"
        }
    }

    fun label(code: String): String {
        val c = byCode(code)
        return flag(c.code) + " " + c.name + " " + c.dial
    }
}

/** ٥٫٣٧: رقم من أرقام الجهة (لحد ٤) — مع علامة «مميز» للرقم الأهم. */
data class QPhoneNum(
    val phone: String,
    val country: String = "EG",
    val primary: Boolean = false
)

/** جهة اتصال سريعة — الاسم والرقم الدولي (وأرقام زيادة لحد ٤). */
data class QContact(
    val id: String,
    val name: String,
    val phone: String,
    val country: String = "EG",
    val note: String = "",
    val updated: Long = 0L,
    val vip: Boolean = false,
    val numbers: List<QPhoneNum> = emptyList(),
    val rawId: Long = 0L,
    val rawTarget: String = ""
)

/** ٥٫٣٧: كل أرقام الجهة — المميز الأول، وباقي الأرقام بعده. */
fun QContact.qNums(): List<QPhoneNum> {
    val base = if (numbers.isNotEmpty()) numbers.filter { it.phone.isNotBlank() }
    else if (phone.isNotBlank()) listOf(QPhoneNum(phone, country, true)) else emptyList()
    if (base.isEmpty()) return emptyList()
    val fixed = if (base.any { it.primary }) base
    else listOf(base[0].copy(primary = true)) + base.drop(1)
    return fixed.sortedByDescending { it.primary }
}

fun QContact.qMainPhone(): String = qNums().firstOrNull()?.phone ?: phone
fun QContact.qMainCountry(): String = qNums().firstOrNull()?.country ?: country

/** تحويل الأرقام: المحلية → الدولية. */
object QPhone {

    fun latin(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                ch in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun digitsOnly(raw: String): String =
        latin(raw).filter { it.isDigit() }

    /**
     * بياخد رقم محلي (01012345678) أو دولي (+20...) أو 00...
     * ويرجّعه دولي بصيغة +<مفتاح البلد><الرقم من غير الأصفار اللي في الأول>.
     */
    fun normalize(raw: String, countryCode: String): String {
        val text = latin(raw).trim()
        if (text.isBlank()) return ""
        val hasPlus = text.startsWith("+")
        val d = text.filter { it.isDigit() }
        if (d.isEmpty()) return ""
        if (hasPlus) return "+" + d
        if (d.startsWith("00") && d.length > 4) return "+" + d.drop(2)
        val local = d.trimStart('0')
        if (local.isEmpty()) return ""
        val dial = QCountries.byCode(countryCode).dial.trimStart('+')
        return "+" + dial + local
    }
}

/** إعدادات جهات الاتصال السريعة. */
object QContactPrefs {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_quickcontacts", Context.MODE_PRIVATE)

    fun defaultCountry(ctx: Context): String =
        sp(ctx).getString("default_country", "EG")?.let { c ->
            if (QCountries.all.any { it.code == c }) c else "EG"
        } ?: "EG"

    fun setDefaultCountry(ctx: Context, code: String) {
        sp(ctx).edit().putString("default_country", code).apply()
    }

    /** true = واتساب يفتح بالتطبيق على رابط wa.me؛ false = رابط الويب. */
    fun whatsappApp(ctx: Context): Boolean = sp(ctx).getBoolean("wa_app", true)

    fun setWhatsappApp(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("wa_app", v).apply()
    }

    /** آخر رقم استُخدم في ويدجت «واتساب سريع» (مش جهة اتصال محفوظة). */
    fun lastWaPhone(ctx: Context): String = sp(ctx).getString("wa_last_phone", "") ?: ""

    fun setLastWaPhone(ctx: Context, v: String) {
        sp(ctx).edit().putString("wa_last_phone", v).apply()
    }

    fun lastWaCountry(ctx: Context): String =
        sp(ctx).getString("wa_last_country", defaultCountry(ctx)) ?: defaultCountry(ctx)

    fun setLastWaCountry(ctx: Context, code: String) {
        sp(ctx).edit().putString("wa_last_country", code).apply()
    }

    /** ٥٫٣٥٫١: الحفظ التلقائي لجهة الاتصال الجديدة في جهات اتصال الهاتف (افتراضيًا مفعّل). */
    fun autoSavePhone(ctx: Context): Boolean = sp(ctx).getBoolean("auto_save_phone", true)

    fun setAutoSavePhone(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("auto_save_phone", v).apply()
    }

    /** ٥٫٣٧: مكان حفظ الجهات السريعة — "phone" أو "google:<email>". */
    fun saveTarget(ctx: Context): String =
        sp(ctx).getString("save_target", "phone")?.takeIf { it.isNotBlank() } ?: "phone"

    fun setSaveTarget(ctx: Context, v: String) {
        sp(ctx).edit().putString("save_target", v.ifBlank { "phone" }).apply()
    }
}

/** تخزين جهات الاتصال السريعة في JSON محلي. */
object QContactStore {

    private const val FILE = "quickcontacts.json"

    private fun file(ctx: Context): File = File(ctx.applicationContext.filesDir, FILE)

    fun newId(): String =
        "qc_" + System.currentTimeMillis().toString(36) +
            (100 + (Math.random() * 900).toInt()).toString(36)

    fun load(ctx: Context): List<QContact> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<QContact>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name", "")
                val phone = o.optString("phone", "")
                if (name.isBlank() && phone.isBlank()) continue
                out.add(run {
                    val nums = ArrayList<QPhoneNum>()
                    val na = o.optJSONArray("numbers")
                    if (na != null) {
                        for (j in 0 until na.length()) {
                            val no = na.optJSONObject(j) ?: continue
                            val np = no.optString("p", "")
                            if (np.isBlank()) continue
                            nums.add(
                                QPhoneNum(
                                    phone = np,
                                    country = no.optString("c", "EG"),
                                    primary = no.optBoolean("pr", false)
                                )
                            )
                        }
                    }
                    QContact(
                        id = o.optString("id", newId()),
                        name = name,
                        phone = phone,
                        country = o.optString("country", "EG"),
                        note = o.optString("note", ""),
                        updated = o.optLong("updated", 0L),
                        vip = o.optBoolean("vip", false),
                        numbers = nums,
                        rawId = o.optLong("rawId", 0L),
                        rawTarget = o.optString("rawTarget", "")
                    )
                })
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, list: List<QContact>) {
        try {
            val arr = JSONArray()
            for (c in list) {
                val o = JSONObject()
                o.put("id", c.id)
                o.put("name", c.name)
                o.put("phone", c.phone)
                o.put("country", c.country)
                o.put("note", c.note)
                o.put("updated", c.updated)
                o.put("vip", c.vip)
                if (c.rawId > 0L) o.put("rawId", c.rawId)
                if (c.rawTarget.isNotBlank()) o.put("rawTarget", c.rawTarget)
                val na = JSONArray()
                for (n in c.qNums()) {
                    val no = JSONObject()
                    no.put("p", n.phone)
                    no.put("c", n.country)
                    no.put("pr", n.primary)
                    na.put(no)
                }
                o.put("numbers", na)
                arr.put(o)
            }
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
        }
        runCatching { QContactsWidgets.updateAll(ctx) }
    }

    fun add(ctx: Context, name: String, phone: String, country: String, note: String): QContact {
        return addMulti(ctx, name, listOf(QPhoneNum(phone.trim(), country, true)), note, country)
    }

    /** ٥٫٣٧: إضافة جهة بأكتر من رقم (لحد ٤) — الرقم المميز بيبقى الأساسي. */
    fun addMulti(
        ctx: Context,
        name: String,
        numbers: List<QPhoneNum>,
        note: String,
        country: String = "EG"
    ): QContact {
        val clean = numbers.filter { it.phone.isNotBlank() }.take(4)
        val primary = clean.firstOrNull { it.primary } ?: clean.firstOrNull()
        val ordered = clean.map { it.copy(primary = it == primary || it.phone == primary?.phone) }
        val c = QContact(
            id = newId(),
            name = name.trim(),
            phone = primary?.phone ?: "",
            country = primary?.country ?: country,
            note = note.trim(),
            updated = System.currentTimeMillis(),
            numbers = ordered
        )
        save(ctx, listOf(c) + load(ctx))
        // ٥٫٣٧: الحفظ التلقائي في مكان الحفظ المختار (الهاتف/جوجل) في الخلفية — الإضافة نفسها بسرعة زي ما هي
        runCatching { QSave537.saveAsync(ctx, c) }
        return c
    }

    fun updateRaw(ctx: Context, id: String, rawId: Long, target: String) {
        val list = load(ctx)
        val cur = list.firstOrNull { it.id == id } ?: return
        if (cur.rawId == rawId && cur.rawTarget == target) return
        save(ctx, list.map { if (it.id == id) it.copy(rawId = rawId, rawTarget = target) else it })
    }

    fun update(ctx: Context, c: QContact) {
        val updated = c.copy(updated = System.currentTimeMillis())
        save(ctx, load(ctx).map { if (it.id == c.id) updated else it })
    }

    /** ٥٫٣٦: إضافة مجموعة جهات مرة واحدة (من جهات اتصال الهاتف). */
    fun addAll(ctx: Context, items: List<QContact>) {
        if (items.isEmpty()) return
        save(ctx, items + load(ctx))
        if (QContactPrefs.autoSavePhone(ctx)) {
            val app = ctx.applicationContext
            Thread { runCatching { items.forEach { QSave537.saveIfPossible(app, it) } } }.start()
        }
    }

    /** ٥٫٣٦: فولدر «جهات الاتصال الهامة جدًا» — اختيار يدوي. */
    fun setVip(ctx: Context, id: String, vip: Boolean) {
        save(ctx, load(ctx).map { if (it.id == id) it.copy(vip = vip, updated = System.currentTimeMillis()) else it })
    }

    fun delete(ctx: Context, id: String) {
        save(ctx, load(ctx).filter { it.id != id })
    }

    fun find(ctx: Context, id: String): QContact? =
        if (id.isBlank()) null else load(ctx).firstOrNull { it.id == id }
}

/** ٥٫٣٥٫١: الحفظ التلقائي لجهات الاتصال السريعة في جهات اتصال الهاتف. */
object QPhoneAuto {
    fun canWrite(ctx: Context): Boolean =
        android.content.pm.PackageManager.PERMISSION_GRANTED ==
            androidx.core.content.ContextCompat.checkSelfPermission(
                ctx, android.Manifest.permission.WRITE_CONTACTS
            )

    /** يحفظ لو الإعداد مفعّل والإذن ممنوح — غير كده يسيبها عادية من غير مشاكل. */
    fun saveIfPossible(ctx: Context, c: QContact): Boolean {
        if (!QContactPrefs.autoSavePhone(ctx)) return false
        if (!canWrite(ctx)) return false
        return QSave537.saveIfPossible(ctx, c)
    }
}

/** الاتصال والواتساب والمشاركة لجهة الاتصال. */
object QContactActions {

    /** ٥٫٢١: هل إذن الاتصال المباشر ممنوح؟ */
    fun hasCallPermission(ctx: Context): Boolean =
        try {
            android.content.pm.PackageManager.PERMISSION_GRANTED ==
                androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.CALL_PHONE
                )
        } catch (e: Exception) {
            false
        }

    /** ٥٫٢١: بدء المكالمة على طول بإذن الاتصال، وإلا فتح لوحة الاتصال بالرقم جاهز. */
    fun startCall(ctx: Context, phone: String): Boolean {
        if (phone.isBlank()) return false
        if (!hasCallPermission(ctx)) {
            dial(ctx, phone)
            return false
        }
        return try {
            val i = Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(phone)))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        } catch (e: Exception) {
            dial(ctx, phone)
            false
        }
    }

    /** فتح لوحة الاتصال بالرقم جاهز — من غير إذن CALL_PHONE. */
    fun dial(ctx: Context, phone: String) {
        if (phone.isBlank()) return
        try {
            val i = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أفتح الاتصال", true)
        }
    }

    /** فتح واتساب على الرقم الدولي برسالة فاضية. */
    fun whatsapp(ctx: Context, phone: String) {
        val digits = QPhone.digitsOnly(phone)
        if (digits.length < 5) {
            ToastCompat.show(ctx, "الرقم مش مكتمل", true)
            return
        }
        val url = if (QContactPrefs.whatsappApp(ctx)) {
            "https://wa.me/$digits"
        } else {
            "https://api.whatsapp.com/send?phone=$digits"
        }
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أفتح واتساب", true)
        }
    }

    fun share(ctx: Context, c: QContact) {
        try {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, c.name + "\n" + c.qNums().joinToString("\n") { it.phone })
            }
            ctx.startActivity(
                Intent.createChooser(i, "مشاركة جهة الاتصال")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أشارك", true)
        }
    }
}
