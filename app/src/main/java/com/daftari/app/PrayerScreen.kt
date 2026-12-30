package com.daftari.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PrayerTab() {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var nowMinutes by remember { mutableStateOf(PrayerTimes.nowMinutes()) }
    var editing by remember { mutableStateOf(false) }
    var alarmTick by remember { mutableStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    var locationMessage by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf("") }
    var placeQuery by remember { mutableStateOf("") }
    var placeResults by remember { mutableStateOf<List<PlaceSearch.Hit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var placeMessage by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    // الأذان التجريبي مش يفضل شغّال لو المستخدم خرج من الشاشة
    DisposableEffect(Unit) {
        onDispose {
            AdhanPlayer.stop()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMinutes = PrayerTimes.nowMinutes()
            delay(1000)
        }
    }

    val method = PrayerTimes.method(settings.prayerMethod)
    val result = remember(
        settings.lat,
        settings.lng,
        settings.tzHours,
        settings.prayerMethod,
        nowMinutes
    ) {
        PrayerTimes.compute(
            settings.lat.toDouble(),
            settings.lng.toDouble(),
            settings.tzHours.toDouble(),
            method
        )
    }
    val next = result.next(nowMinutes)

    fun rescheduleAll(times: PrayerTimes.Times) {
        PrayerAlarms.syncFromTimes(context, settings, times)
        alarmTick++
    }

    /** نتيجة بحث بالاسم اتاختارت: بتتحفظ كموقع الصلاة. */
    fun applyPlace(hit: PlaceSearch.Hit) {
        settings.setLocation(
            hit.name,
            hit.lat.toFloat(),
            hit.lng.toFloat(),
            hit.tz.toFloat()
        )
        settings.setLocationSource("city")
        val fresh = PrayerTimes.compute(
            hit.lat,
            hit.lng,
            hit.tz,
            PrayerTimes.method(settings.prayerMethod)
        )
        rescheduleAll(fresh)
        placeMessage = "المكان: " + hit.name + " • " + hit.country
        ToastCompat.show(context, "المكان: " + hit.name)
    }

    /** بحث بالاسم في المدن والبلاد (Geocoder + قايمة متحزّمة). */
    fun searchPlaces() {
        val q = placeQuery.trim()
        if (q.length < 2) {
            placeMessage = "اكتب حرفين على الأقل من اسم المدينة أو البلد"
            return
        }
        settings.click()
        searching = true
        placeMessage = ""
        scope.launch {
            val hits = PlaceSearch.search(context, q)
            searching = false
            placeResults = hits
            placeMessage = if (hits.isEmpty()) {
                "مفيش نتايج — جرّب اسم مدينة أو بلد تاني، أو اختار من المدن السريعة"
            } else ""
        }
    }

    fun applyFixedLocation(loc: android.location.Location?) {
        locating = false
        if (loc == null) {
            locationMessage = "مش قادر أقرأ موقعك دلوقتي — سمّح الموقع من إعدادات النظام، أو اكتب الإحداثيات يدويًا"
            return
        }
        settings.setGpsLocation(loc.latitude, loc.longitude, LocationHelper.deviceTzHours())
        val fresh = PrayerTimes.compute(
            loc.latitude,
            loc.longitude,
            LocationHelper.deviceTzHours().toDouble(),
            PrayerTimes.method(settings.prayerMethod)
        )
        rescheduleAll(fresh)
        locationMessage = "تم تحديد موقعك وتحسبت المواقيت عليه"
        val lat = loc.latitude
        val lng = loc.longitude
        val coordText = String.format("%.2f", lat) + ", " + String.format("%.2f", lng)
        scope.launch {
            val area = PlaceSearch.reverseName(context, lat, lng)
            if (!area.isNullOrBlank()) {
                settings.setLocation(
                    area,
                    lat.toFloat(),
                    lng.toFloat(),
                    LocationHelper.deviceTzHours()
                )
                locationMessage = "موقعك: " + area + " • " + coordText
            } else {
                locationMessage = "موقعك: " + coordText +
                    " — مقدرتش أطلع اسم المنطقة (محتاج إنترنت)، الإحداثيات هي المستخدمة"
            }
        }
    }

    fun locateNow() {
        if (!LocationHelper.hasPermission(context)) {
            locationMessage = "التطبيق محتاج إذن الموقع يحسب المواقيت على مكانك"
            return
        }
        locating = true
        locationMessage = "بيدوّر على موقعك…"
        LocationHelper.requestOnce(context) { loc -> applyFixedLocation(loc) }
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it }
        if (granted) {
            locateNow()
        } else {
            locating = false
            locationMessage = "إذن الموقع مرفوض — تقدر تختار مدينتك من «تعديل» أو تكتب الإحداثيات"
        }
    }

    fun askLocation() {
        settings.click()
        if (LocationHelper.hasPermission(context)) {
            locateNow()
        } else {
            locationPermission.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val sourceLabel = when (settings.locationSource) {
        "gps" -> "موقعي الحالي (GPS)"
        "city" -> "مدينة جاهزة"
        else -> "إحداثيات مكتوبة"
    }

    val adhanFileReady = remember(settings.adhanPath) {
        settings.adhanPath.isNotBlank() &&
            File(settings.adhanPath).let { it.exists() && it.length() > 0L }
    }
    val adhanShortName = if (adhanFileReady) {
        settings.adhanName.ifBlank { File(settings.adhanPath).name }
    } else {
        "نغمة المنبه الافتراضية"
    }
    val adhanLine = when {
        adhanFileReady -> "الأذان المستخدم: " + adhanShortName
        settings.adhanPath.isNotBlank() ->
            "الملف اللي اخترته مش موجود على الجهاز — هيرنّ الافتراضي. اختار الملف تاني من الإعدادات."
        else -> "مفيش ملف أذان مخصص — الافتراضي: نغمة المنبه"
    }

    fun toggleAdhanTest() {
        settings.click()
        if (AdhanPlayer.isPlaying()) {
            AdhanPlayer.stop()
            playing = false
            testMessage = "وقّفت الأذان"
            ToastCompat.show(context, testMessage)
            return
        }
        playing = AdhanPlayer.play(context) { playing = false }
        testMessage = if (playing) {
            "بيتشغّل دلوقتي: " + adhanShortName
        } else {
            "مفيش صوت اتشغّل — اتأكد إن ملف الأذان موجود، أو اختار ملف من الإعدادات"
        }
        ToastCompat.show(context, testMessage)
    }

    fun scheduleTestAlarm() {
        settings.click()
        val testId = "test-adhan"
        // نلغي أي منبه تجريبي قديم قبل ما نجدول الجديد
        Alarms.cancelById(context, testId)
        val at = System.currentTimeMillis() + 2L * 60L * 1000L
        val pi = Alarms.pendingIntent(
            context,
            Alarms.requestCode(testId),
            "com.daftari.app.ALARM." + testId
        ) { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, testId)
            i.putExtra(AlarmReceiver.EXTRA_LABEL, "أذان تجريبي")
            i.putExtra(AlarmReceiver.EXTRA_DAILY, false)
            i.putExtra(AlarmReceiver.EXTRA_PRAYER, true)
        }
        Alarms.setAlarm(context, at, pi)
        playing = false
        testMessage = "المنبه التجريبي اتظبط: هيرنّ بعد دقيقتين بالظبط (" +
            Tools.clock(at) + ") — إشعار + أذان + اهتزاز، وفيه زرار «إيقاف الأذان»"
        ToastCompat.show(context, "المنبه التجريبي بعد دقيقتين • " + Tools.clock(at))
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "الصلاة الجاية: " + result.labelOf(next.first),
                    style = MaterialTheme.typography.titleMedium
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        Tools.hhmm(next.second),
                        style = MaterialTheme.typography.displaySmall
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        PrayerTimes.countdownText(nowMinutes, next.second),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Text(
                    Tools.date(System.currentTimeMillis()),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // ---------------------------------------------------------- الموقع
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الموقع", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(sourceLabel, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${settings.cityName} • ${String.format("%.3f", settings.lat)}, ${String.format("%.3f", settings.lng)} • UTC+${settings.tzHours}",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = { askLocation() }, enabled = !locating) {
                        Text(if (locating) "بيدوّر…" else "📍 موقعي الحالي")
                    }
                    OutlinedButton(onClick = {
                        settings.click()
                        editing = true
                    }) { Text("تعديل") }
                }
                if (locationMessage.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(locationMessage, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = placeQuery,
                    textStyle = dirTextStyle(placeQuery),
                    onValueChange = { placeQuery = it },
                    label = { Text("دوّر على مدينة أو بلد") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { searchPlaces() }, enabled = !searching) {
                        Text(if (searching) "بيدوّر…" else "🔍 بحث بالاسم")
                    }
                    if (placeResults.isNotEmpty()) {
                        Text(
                            placeResults.size.toString() + " نتيجة",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
                for (hit in placeResults) {
                    TextButton(onClick = {
                        settings.click()
                        applyPlace(hit)
                    }) {
                        Text(
                            hit.name + " • " + hit.country +
                                " (" + String.format("%.2f", hit.lat) + ", " +
                                String.format("%.2f", hit.lng) + ")",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Start
                        )
                    }
                }
                if (placeMessage.isNotBlank()) {
                    Text(placeMessage, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "مدن سريعة:",
                    style = MaterialTheme.typography.labelSmall
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("دوالا", "مكة المكرمة", "المدينة المنورة", "القاهرة", "الرياض", "دبي", "إسطنبول").forEach { name ->
                        val city = Cities.all.firstOrNull { it.name == name } ?: return@forEach
                        FilterChip(
                            selected = settings.cityName == city.name && settings.locationSource == "city",
                            onClick = {
                                settings.click()
                                settings.setLocation(city.name, city.lat.toFloat(), city.lng.toFloat(), city.tz.toFloat())
                                settings.setLocationSource("city")
                                val fresh = PrayerTimes.compute(
                                    city.lat,
                                    city.lng,
                                    city.tz,
                                    PrayerTimes.method(settings.prayerMethod)
                                )
                                rescheduleAll(fresh)
                                ToastCompat.show(
                                    context,
                                    "المدينة: " + city.name + " • الأذان: " + adhanShortName
                                )
                            },
                            label = { Text(city.name, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // ------------------------------------------------- طريقة الحساب
        Text("طريقة الحساب", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PrayerTimes.methods.forEach { m ->
                FilterChip(
                    selected = settings.prayerMethod == m.id,
                    onClick = {
                        settings.click()
                        settings.setPrayerMethod(m.id)
                    },
                    label = { Text(m.label, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // ------------------------------------------- التنبيه قبل الأذان
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("تنبيه قبل الأذان", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 5, 10, 15, 30).forEach { minutes ->
                        FilterChip(
                            selected = settings.reminderMinutes == minutes,
                            onClick = {
                                settings.click()
                                settings.setReminderMinutes(minutes)
                                rescheduleAll(result)
                            },
                            label = {
                                Text(
                                    if (minutes == 0) "بدون" else "$minutes د",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("إشعار تنبيه قبل الوقت", modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.preAlert,
                        onCheckedChange = {
                            settings.click()
                            settings.setPreAlert(it)
                            rescheduleAll(result)
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("التأجيل من الإشعار", modifier = Modifier.weight(1f))
                    listOf(5, 10, 15).forEach { m ->
                        FilterChip(
                            selected = settings.snoozeMinutes == m,
                            onClick = {
                                settings.click()
                                settings.setSnoozeMinutes(m)
                            },
                            label = { Text("$m د", style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // ------------------------------------------------- تجربة الأذان
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
            )
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("تجربة الأذان", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(adhanLine, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    "ملف الأذان واحد لكل المدن — تغيير المدينة بيغيّر المواقيت بس، مش الصوت.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { toggleAdhanTest() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (playing) "⏹ وقّف الأذان" else "🔊 جرّب الأذان دلوقتي",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { scheduleTestAlarm() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("⏰ منبه تجريبي بعد دقيقتين", style = MaterialTheme.typography.labelMedium)
                }
                if (testMessage.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(testMessage, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // ------------------------------------------------------- المواقيت
        for (item in result.list()) {
            val key = item.first
            val label = item.second
            val minutes = item.third
            val isNext = key == next.first
            val isPrayer = key != "sunrise"
            val alarmOn = remember(alarmTick, key) { PrayerAlarms.isEnabled(context, key) }

            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isNext) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (minutes >= 0) Tools.hhmm(minutes) else "--:--",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        if (isPrayer && alarmOn) {
                            Text(
                                buildString {
                                    append("منبه شغال")
                                    if (settings.reminderMinutes > 0 && settings.preAlert) {
                                        append(" • تنبيه قبل ")
                                        append(settings.reminderMinutes)
                                        append(" د")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (isPrayer) {
                        Switch(
                            checked = alarmOn,
                            onCheckedChange = { on ->
                                settings.click()
                                PrayerAlarms.save(
                                    context,
                                    PrayerAlarmItem(
                                        key = key,
                                        hour = if (minutes >= 0) minutes / 60 else 0,
                                        minute = if (minutes >= 0) minutes % 60 else 0,
                                        enabled = on && minutes >= 0
                                    )
                                )
                                alarmTick++
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        TextButton(onClick = {
            settings.click()
            rescheduleAll(result)
        }) { Text("حدّث جدولة كل المنبهات على مواقيت ٢٤ ساعة الجاية") }

        Spacer(Modifier.height(8.dp))
        Text(
            "المواقيت محسوبة فلكيًا على الجهاز من غير إنترنت. لو الموقع غلط، استخدم «موقعي الحالي» أو اكتب الإحداثيات.",
            style = MaterialTheme.typography.labelSmall
        )
        Spacer(Modifier.height(30.dp))
    }

    if (editing) {
        LocationDialog(
            settings = settings,
            onDismiss = { editing = false },
            onSave = { city, latText, lngText, tzText ->
                val lat = latText.toFloatOrNull() ?: settings.lat
                val lng = lngText.toFloatOrNull() ?: settings.lng
                val tz = tzText.toFloatOrNull() ?: settings.tzHours
                settings.setLocation(city.ifBlank { settings.cityName }, lat, lng, tz)
                if (settings.locationSource == "gps") settings.setLocationSource("manual")
                val fresh = PrayerTimes.compute(
                    lat.toDouble(),
                    lng.toDouble(),
                    tz.toDouble(),
                    PrayerTimes.method(settings.prayerMethod)
                )
                rescheduleAll(fresh)
                editing = false
            }
        )
    }
}

@Composable
private fun LocationDialog(
    settings: Settings,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var city by remember { mutableStateOf(settings.cityName) }
    var lat by remember { mutableStateOf(settings.lat.toString()) }
    var lng by remember { mutableStateOf(settings.lng.toString()) }
    var tz by remember { mutableStateOf(settings.tzHours.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("المدينة والإحداثيات") },
        text = {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = city,
                    textStyle = dirTextStyle(city),
                    onValueChange = { city = it },
                    label = { Text("المدينة") },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = lat,
                    textStyle = dirTextStyle(lat),
                    onValueChange = { lat = it },
                    label = { Text("خط العرض (lat)") },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = lng,
                    textStyle = dirTextStyle(lng),
                    onValueChange = { lng = it },
                    label = { Text("خط الطول (lng)") },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = tz,
                    textStyle = dirTextStyle(tz),
                    onValueChange = { tz = it },
                    label = { Text("فرق التوقيت عن UTC") },
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Text("مدن جاهزة — اضغط تملّي الإحداثيات", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                for (c in Cities.all) {
                    TextButton(onClick = {
                        city = c.name
                        lat = c.lat.toString()
                        lng = c.lng.toString()
                        tz = c.tz.toString()
                    }) {
                        Text(
                            "${c.name}  ·  ${String.format("%.2f", c.lat)}, ${String.format("%.2f", c.lng)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "أمثلة: مكة 21.42, 39.83, UTC+3 • القاهرة 30.04, 31.24, UTC+2 • دوالا 4.05, 9.70, UTC+1",
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Start
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(city, lat, lng, tz) }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
