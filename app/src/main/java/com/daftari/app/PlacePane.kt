package com.daftari.app

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** مكان محفوظ بيتنبّه لما توصل له (أو تقرب منه). */
data class PlaceAlert(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val radius: Int,
    val noteId: String,
    val noteTitle: String
)

/**
 * تنبيهات الأماكن من غير أي خدمة خارجية:
 * فحص دوري كل ١٥ دقيقة لآخر موقع معروف، ولو دخلت دايرة المكان بيوصلك إشعار بيفتح الملاحظة.
 * محتاج صلاحية الموقع، ولما تكون الشاشة مقفولة بيعتمد على آخر موقع سجّله الموبايل.
 */
object PlaceAlerts {

    private const val KEY = "places"
    private const val RC = 7601

    fun list(ctx: Context): List<PlaceAlert> {
        val o = ExtraPrefs.json(ctx, KEY)
        val arr = o.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<PlaceAlert>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            out.add(
                PlaceAlert(
                    id = item.optString("id", "p$i"),
                    name = item.optString("name", "مكان"),
                    lat = item.optDouble("lat", 0.0),
                    lng = item.optDouble("lng", 0.0),
                    radius = item.optInt("radius", 300),
                    noteId = item.optString("noteId", ""),
                    noteTitle = item.optString("noteTitle", "")
                )
            )
        }
        return out
    }

    fun save(ctx: Context, places: List<PlaceAlert>) {
        val arr = JSONArray()
        for (p in places) {
            val item = JSONObject()
            item.put("id", p.id)
            item.put("name", p.name)
            item.put("lat", p.lat)
            item.put("lng", p.lng)
            item.put("radius", p.radius)
            item.put("noteId", p.noteId)
            item.put("noteTitle", p.noteTitle)
            arr.put(item)
        }
        val o = JSONObject()
        o.put("items", arr)
        ExtraPrefs.putJson(ctx, KEY, o)
    }

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun lastLocation(ctx: Context): Pair<Double, Double>? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: android.location.Location? = null
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                val loc = lm.getLastKnownLocation(provider) ?: continue
                val current = best
                if (current == null || loc.time > current.time) best = loc
            } catch (e: SecurityException) {
                return null
            } catch (e: Exception) {
            }
        }
        val loc = best ?: return null
        return loc.latitude to loc.longitude
    }

    fun pi(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx,
        RC,
        Intent(ctx, PlaceReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** يشغّل أو يوقف الفحص الدوري حسب وجود أماكن. */
    fun sync(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pi(ctx)
        val places = list(ctx)
        if (places.isEmpty() || !hasPermission(ctx)) {
            try {
                am.cancel(intent)
            } catch (e: Exception) {
            }
            return
        }
        val every = 15 * 60 * 1000L
        try {
            am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + every,
                every,
                intent
            )
        } catch (e: Exception) {
        }
    }
}

/** كل ١٥ دقيقة: بيبص على آخر موقع ويقارنه بالأماكن المحفوظة. */
class PlaceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            val places = PlaceAlerts.list(context)
            if (places.isEmpty()) return
            val here = PlaceAlerts.lastLocation(context) ?: return
            for (p in places) {
                val dist = PlaceAlerts.distanceMeters(here.first, here.second, p.lat, p.lng)
                val inside = dist <= p.radius
                val key = "place_in_" + p.id
                val wasInside = ExtraPrefs.bool(context, key, false)
                if (inside && !wasInside) {
                    ExtraPrefs.putBool(context, key, true)
                    notifyArrive(context, p)
                } else if (!inside && wasInside) {
                    ExtraPrefs.putBool(context, key, false)
                }
            }
        } catch (e: Exception) {
        }
    }

    private fun notifyArrive(context: Context, p: PlaceAlert) {
        try {
            Notify.ensureChannels(context)
            val open = if (p.noteId.isNotBlank()) {
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
                    putExtra(MainActivity.EXTRA_OPEN_DOC, p.noteId)
                }
            } else {
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                    putExtra(MainActivity.EXTRA_SUBTAB, "place")
                }
            }
            val pi = PendingIntent.getActivity(
                context,
                7700 + (p.id.hashCode() and 0xFF),
                open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, Notify.CHANNEL_REMINDER)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle("وصلت " + p.name)
                .setContentText(
                    if (p.noteTitle.isNotBlank()) "الملاحظة: " + p.noteTitle else "اضغط تفتح دفتري"
                )
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            Notify.show(context, Notify.notifyId("place-" + p.id), notification)
        } catch (e: Exception) {
        }
    }
}

@Composable
fun PlacePane() {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var places by remember { mutableStateOf(PlaceAlerts.list(context)) }
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf("300") }
    var noteId by remember { mutableStateOf("") }
    var noteTitle by remember { mutableStateOf("") }
    var coords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var pickingNote by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.any { it }
        if (granted) {
            message = "الصلاحية تمام — اضغط «موقعي الحالي»"
        } else {
            message = "من غير صلاحية الموقع التنبيهات مش هتشتغل"
        }
    }

    ExtraScroll {
        ExtraTitle("تنبيه عند مكان", "اختار مكان محفوظ وملاحظة، ولما توصل له بيوصلك إشعار بيفتحها")

        if (!PlaceAlerts.hasPermission(context)) {
            ExtraSection("صلاحية الموقع") {
                Text(
                    "محتاجين صلاحية الموقع عشان نعرف إنت قريب من المكان.",
                    style = MaterialTheme.typography.labelSmall
                )
                TextButton(onClick = {
                    settings.click()
                    permission.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }) { Text("اسمح بالموقع") }
            }
        }

        ExtraSection("مكان جديد") {
            ExtraField("اسم المكان", name, numeric = false) { name = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    settings.click()
                    val here = PlaceAlerts.lastLocation(context)
                    if (here == null) {
                        message = "مفيش موقع متسجّل على الموبايل لسه — افتح الخرايط مرة وجرب تاني"
                    } else {
                        coords = here
                        message = "الموقع اتقرأ: ${num(here.first, 5)}, ${num(here.second, 5)}"
                    }
                }) { Text("موقعي الحالي") }
                if (coords != null) {
                    Text("✓", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row {
                Column(Modifier.weight(1f)) {
                    ExtraField("نصف القطر (متر)", radius) { radius = it }
                }
            }
            TextButton(onClick = {
                settings.click()
                pickingNote = true
            }) {
                Text(if (noteTitle.isBlank()) "＋ اربط ملاحظة" else "الملاحظة: " + noteTitle)
            }
            TextButton(onClick = {
                settings.click()
                val here = coords
                if (name.isBlank() || here == null) {
                    message = "اكتب اسم المكان واقرأ موقعك الأول"
                    return@TextButton
                }
                val list = PlaceAlerts.list(context).toMutableList()
                list.add(
                    PlaceAlert(
                        id = "p" + System.currentTimeMillis(),
                        name = name.trim(),
                        lat = here.first,
                        lng = here.second,
                        radius = (radius.toIntOrNull() ?: 300).coerceIn(100, 3000),
                        noteId = noteId,
                        noteTitle = noteTitle
                    )
                )
                PlaceAlerts.save(context, list)
                PlaceAlerts.sync(context)
                places = PlaceAlerts.list(context)
                name = ""
                noteId = ""
                noteTitle = ""
                coords = null
                message = "اتحفظ — بيتبص على موقعك كل ربع ساعة"
            }) { Text("حفظ المكان") }
            if (message.isNotBlank()) {
                Text(message, style = MaterialTheme.typography.labelSmall)
            }
        }

        for (p in places) {
            ExtraSection(p.name) {
                Text(
                    "دايرة ${p.radius} متر • ${num(p.lat, 4)}, ${num(p.lng, 4)}",
                    style = MaterialTheme.typography.labelSmall
                )
                if (p.noteTitle.isNotBlank()) {
                    Text("الملاحظة: " + p.noteTitle, style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = {
                    settings.click()
                    val list = PlaceAlerts.list(context).filter { it.id != p.id }
                    PlaceAlerts.save(context, list)
                    PlaceAlerts.sync(context)
                    places = list
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            }
        }

        if (places.isNotEmpty()) {
            TextButton(onClick = {
                settings.click()
                PlaceAlerts.sync(context)
                message = "اتعاد تشغيل الفحص"
            }) { Text("شغّل الفحص من جديد") }
        }

        ExtraNote(
            "الفحص بيستخدم آخر موقع سجّله الموبايل، فالتنبيه ممكن يتأخر شوية أو ما يوصلش لو " +
                "الموقع مقفول من إعدادات النظام. مش محتاج نت ولا خدمة خارجية."
        )
    }

    if (pickingNote) {
        val docs = Documents.list(context).take(40)
        AlertDialog(
            onDismissRequest = { pickingNote = false },
            title = { Text("اختار ملاحظة") },
            text = {
                LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                    items(docs.size) { index ->
                        val doc = docs[index]
                        TextButton(onClick = {
                            noteId = doc.id
                            noteTitle = doc.displayTitle
                            pickingNote = false
                        }) { Text(doc.displayTitle) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingNote = false }) { Text("إلغاء") }
            }
        )
    }
}
