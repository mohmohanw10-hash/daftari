package com.daftari.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** حساب اتجاه القبلة من الإحداثيات المحفوظة. */
object Qibla {

    private const val KAABA_LAT = 21.4225
    private const val KAABA_LNG = 39.8262

    fun bearing(lat: Double, lng: Double): Double {
        val p1 = Math.toRadians(lat)
        val p2 = Math.toRadians(KAABA_LAT)
        val dl = Math.toRadians(KAABA_LNG - lng)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        val deg = Math.toDegrees(atan2(y, x))
        return (deg + 360.0) % 360.0
    }

    /**
     * انحراف المجال المغناطيسي عن الشمال الحقيقي (WMM) بحساب أندرويد نفسه
     * من الإحداثيات والتاريخ — من غير أي مكتبة خارجية.
     */
    fun declination(lat: Double, lng: Double): Float = try {
        android.hardware.GeomagneticField(
            lat.toFloat(),
            lng.toFloat(),
            0f,
            System.currentTimeMillis()
        ).declination
    } catch (e: Exception) {
        0f
    }

    fun directionLabel(bearing: Double): String = when {
        bearing < 22.5 || bearing >= 337.5 -> "الشمال"
        bearing < 67.5 -> "شمال شرق"
        bearing < 112.5 -> "الشرق"
        bearing < 157.5 -> "جنوب شرق"
        bearing < 202.5 -> "الجنوب"
        bearing < 247.5 -> "جنوب غرب"
        bearing < 292.5 -> "الغرب"
        else -> "شمال غرب"
    }
}

/** تبويب القبلة: بوصلة حيّة بالسهم ناحية مكة. */
@Composable
fun QiblaPane() {

    val ctx = LocalContext.current
    val settings = LocalSettings.current

    var azimuth by remember { mutableFloatStateOf(0f) }
    var hasSensor by remember { mutableStateOf(true) }

    val lat = settings.lat.toDouble()
    val lng = settings.lng.toDouble()
    val qibla = remember(lat, lng) { Qibla.bearing(lat, lng) }
    val declination = remember(lat, lng) { Qibla.declination(lat, lng) }

    DisposableEffect(lat, lng) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sm == null || sensor == null) {
            hasSensor = false
            onDispose { }
        } else {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    try {
                        val r = FloatArray(9)
                        SensorManager.getRotationMatrixFromVector(r, event.values)
                        val o = FloatArray(3)
                        SensorManager.getOrientation(r, o)
                        val deg = Math.toDegrees(o[0].toDouble()).toFloat()
                        azimuth = (((deg + declination) % 360f) + 360f) % 360f
                    } catch (e: Exception) {
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            try {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            } catch (e: Exception) {
                hasSensor = false
            }
            onDispose { sm.unregisterListener(listener) }
        }
    }

    val delta = ((qibla - azimuth + 540.0) % 360.0) - 180.0

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("اتجاه القبلة", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            settings.cityName + "  •  " + String.format(Locale.US, "%.0f", qibla) + "° من الشمال (" +
                Qibla.directionLabel(qibla) + ")",
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(310.dp)
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = minOf(cx, cy) - 26f

            drawCircle(Color(0x1490A89B), radius = radius, center = Offset(cx, cy))
            drawCircle(
                Color(0xFF17754F),
                radius = radius,
                center = Offset(cx, cy),
                style = Stroke(width = 4f)
            )

            for (i in 0 until 12) {
                val a = Math.toRadians(i * 30.0)
                val outer = radius - 6f
                val inner = if (i % 3 == 0) radius - 30f else radius - 18f
                drawLine(
                    Color(0x66809B8C),
                    Offset(cx + (sin(a) * inner).toFloat(), cy - (cos(a) * inner).toFloat()),
                    Offset(cx + (sin(a) * outer).toFloat(), cy - (cos(a) * outer).toFloat()),
                    strokeWidth = if (i % 3 == 0) 4f else 2f
                )
            }

            rotate(degrees = delta.toFloat(), pivot = Offset(cx, cy)) {
                drawLine(
                    Color(0xFFC0392B),
                    Offset(cx, cy),
                    Offset(cx, cy - radius + 26f),
                    strokeWidth = 9f,
                    cap = StrokeCap.Round
                )
                drawCircle(Color(0xFFC0392B), radius = 12f, center = Offset(cx, cy - radius + 26f))
            }
            drawCircle(Color(0xFF17754F), radius = 8f, center = Offset(cx, cy))
        }

        Spacer(Modifier.height(6.dp))
        Text(
            if (!hasSensor) {
                "الموبايل مش فيه مستشعر اتجاه — استخدم الزاوية المكتوبة فوق مع بوصلة عادية."
            } else if (abs(delta) < 4.0) {
                "تمام — الموبايل متجه للقبلة 🕋"
            } else if (delta > 0) {
                "لف الموبايل يمين حوالي " + String.format(Locale.US, "%.0f", abs(delta)) + "°"
            } else {
                "لف الموبايل شمال حوالي " + String.format(Locale.US, "%.0f", abs(delta)) + "°"
            },
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "السهم بيحسب اتجاه القبلة من الموقع المحفوظ في تبويب الصلاة، ومظبوط بانحراف المجال المغناطيسي في مكانك. لو غيّرت مكانك، حدّث الموقع من هناك.",
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(30.dp))
    }
}
