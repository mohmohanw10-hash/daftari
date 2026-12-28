package com.daftari.app

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.UUID

/** منبه واحد. */
data class AlarmItem(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int = 7,
    val minute: Int = 0,
    val label: String = "منبه",
    val enabled: Boolean = true,
    val daily: Boolean = true
) {
    val timeText: String get() = Tools.hhmm(hour, minute)
}

/** تخزين وجدولة المنبهات العادية ومنبهات الصلاة. */
object Alarms {

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_alarms", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<AlarmItem> {
        val raw = prefs(ctx).getString("items", "[]") ?: "[]"
        val out = ArrayList<AlarmItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    AlarmItem(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        hour = o.optInt("hour", 7),
                        minute = o.optInt("minute", 0),
                        label = o.optString("label", "منبه"),
                        enabled = o.optBoolean("enabled", true),
                        daily = o.optBoolean("daily", true)
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out.sortedWith(compareBy({ it.hour }, { it.minute }))
    }

    private fun saveAll(ctx: Context, items: List<AlarmItem>) {
        val arr = JSONArray()
        for (a in items) {
            val o = JSONObject()
            o.put("id", a.id)
            o.put("hour", a.hour)
            o.put("minute", a.minute)
            o.put("label", a.label)
            o.put("enabled", a.enabled)
            o.put("daily", a.daily)
            arr.put(o)
        }
        prefs(ctx).edit().putString("items", arr.toString()).apply()
    }

    fun upsert(ctx: Context, item: AlarmItem) {
        val items = list(ctx).toMutableList()
        val idx = items.indexOfFirst { it.id == item.id }
        if (idx >= 0) items[idx] = item else items.add(item)
        saveAll(ctx, items)
        cancel(ctx, item)
        if (item.enabled) schedule(ctx, item)
    }

    fun remove(ctx: Context, item: AlarmItem) {
        val items = list(ctx).filterNot { it.id == item.id }
        saveAll(ctx, items)
        cancel(ctx, item)
    }

    fun setEnabled(ctx: Context, item: AlarmItem, enabled: Boolean) {
        upsert(ctx, item.copy(enabled = enabled))
    }

    fun pendingIntent(
        ctx: Context,
        requestCode: Int,
        action: String,
        extras: (Intent) -> Unit
    ): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java).apply {
            this.action = action
            extras(this)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(ctx, requestCode, intent, flags)
    }

    fun nextTrigger(hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= System.currentTimeMillis() + 2000) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun setAlarm(ctx: Context, trigger: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        } catch (e: SecurityException) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            } catch (e2: Exception) {
            }
        } catch (e: Exception) {
        }
    }

    /** دقايق التنبيه قبل الوقت (من الإعدادات، وتقدر تكون صفر). */
    fun reminderMinutes(ctx: Context): Int {
        val sp = ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        return sp.getInt("reminder_minutes", 10).coerceIn(0, 120)
    }

    fun preAlertsOn(ctx: Context): Boolean {
        val sp = ctx.applicationContext.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        return sp.getBoolean("pre_alert", true)
    }

    fun schedule(ctx: Context, item: AlarmItem) {
        if (!item.enabled) return
        val mainId = item.id
        val pi = pendingIntent(ctx, requestCode(mainId), "com.daftari.app.ALARM.$mainId") { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, mainId)
            i.putExtra(AlarmReceiver.EXTRA_LABEL, item.label)
            i.putExtra(AlarmReceiver.EXTRA_HOUR, item.hour)
            i.putExtra(AlarmReceiver.EXTRA_MINUTE, item.minute)
            i.putExtra(AlarmReceiver.EXTRA_DAILY, item.daily)
            i.putExtra(AlarmReceiver.EXTRA_PRAYER, false)
        }
        val trigger = nextTrigger(item.hour, item.minute)
        setAlarm(ctx, trigger, pi)
        schedulePreAlert(
            ctx,
            mainId,
            item.label,
            trigger,
            reminderMinutes(ctx),
            preAlertsOn(ctx)
        )
    }

    /** تنبيه قبل الوقت بدقايق (إشعار من غير صوت). */
    fun schedulePreAlert(
        ctx: Context,
        mainId: String,
        label: String,
        trigger: Long,
        minutes: Int,
        enabled: Boolean
    ) {
        val preId = "$mainId-pre"
        val pi = pendingIntent(ctx, requestCode(preId), "com.daftari.app.PREALERT.$mainId") { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, mainId)
            i.putExtra(AlarmReceiver.EXTRA_LABEL, label)
            i.putExtra(AlarmReceiver.EXTRA_MINUTES, minutes)
        }
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        if (!enabled || minutes <= 0) {
            try {
                am.cancel(pi)
            } catch (e: Exception) {
            }
            pi.cancel()
            return
        }
        val at = trigger - minutes.toLong() * 60000L
        if (at <= System.currentTimeMillis()) {
            try {
                am.cancel(pi)
            } catch (e: Exception) {
            }
            pi.cancel()
            return
        }
        setAlarm(ctx, at, pi)
    }

    fun cancel(ctx: Context, item: AlarmItem) {
        cancelById(ctx, item.id)
    }

    fun cancelById(ctx: Context, id: String) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val pi = pendingIntent(ctx, requestCode(id), "com.daftari.app.ALARM.$id") { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, id)
        }
        try {
            am?.cancel(pi)
        } catch (e: Exception) {
        }
        pi.cancel()

        val preId = "$id-pre"
        val prePi = pendingIntent(ctx, requestCode(preId), "com.daftari.app.PREALERT.$id") { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, id)
        }
        try {
            am?.cancel(prePi)
        } catch (e: Exception) {
        }
        prePi.cancel()
    }

    fun rescheduleAll(ctx: Context) {
        for (a in list(ctx)) {
            if (a.enabled) schedule(ctx, a)
        }
        for (p in PrayerAlarms.list(ctx)) {
            if (p.enabled) PrayerAlarms.schedule(ctx, p)
        }
        NoteReminders.rescheduleAll(ctx)
    }

    fun requestCode(id: String): Int = (id.hashCode() and 0x00FFFFFF) + 100
}

/** منبه صلاة واحد: مفتاح الصلاة + الوقت + التفعيل. */
data class PrayerAlarmItem(
    val key: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean
)

/** منبهات الصلوات — بتتحسب من مواقيت اليوم. */
object PrayerAlarms {

    const val KEY_FAJR = "fajr"
    const val KEY_DHUHR = "dhuhr"
    const val KEY_ASR = "asr"
    const val KEY_MAGHRIB = "maghrib"
    const val KEY_ISHA = "isha"

    val keys = listOf(KEY_FAJR, KEY_DHUHR, KEY_ASR, KEY_MAGHRIB, KEY_ISHA)

    fun labelOf(key: String): String = when (key) {
        KEY_FAJR -> "الفجر"
        KEY_DHUHR -> "الظهر"
        KEY_ASR -> "العصر"
        KEY_MAGHRIB -> "المغرب"
        KEY_ISHA -> "العشاء"
        else -> key
    }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_prayer_alarms", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<PrayerAlarmItem> {
        val raw = prefs(ctx).getString("items", "[]") ?: "[]"
        val out = ArrayList<PrayerAlarmItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    PrayerAlarmItem(
                        key = o.optString("key", ""),
                        hour = o.optInt("hour", 0),
                        minute = o.optInt("minute", 0),
                        enabled = o.optBoolean("enabled", false)
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun get(ctx: Context, key: String): PrayerAlarmItem? = list(ctx).firstOrNull { it.key == key }

    fun isEnabled(ctx: Context, key: String): Boolean = get(ctx, key)?.enabled == true

    fun save(ctx: Context, item: PrayerAlarmItem) {
        val items = list(ctx).toMutableList()
        val idx = items.indexOfFirst { it.key == item.key }
        if (idx >= 0) items[idx] = item else items.add(item)
        val arr = JSONArray()
        for (a in items) {
            val o = JSONObject()
            o.put("key", a.key)
            o.put("hour", a.hour)
            o.put("minute", a.minute)
            o.put("enabled", a.enabled)
            arr.put(o)
        }
        prefs(ctx).edit().putString("items", arr.toString()).apply()
        cancel(ctx, item.key)
        if (item.enabled) schedule(ctx, item)
    }

    fun idOf(key: String): String = "prayer-$key"

    fun schedule(ctx: Context, item: PrayerAlarmItem) {
        if (!item.enabled) return
        val id = idOf(item.key)
        val label = "أذان " + labelOf(item.key)
        val pi = Alarms.pendingIntent(
            ctx,
            Alarms.requestCode(id),
            "com.daftari.app.PRAYER.${item.key}"
        ) { i ->
            i.putExtra(AlarmReceiver.EXTRA_ID, id)
            i.putExtra(AlarmReceiver.EXTRA_LABEL, label)
            i.putExtra(AlarmReceiver.EXTRA_HOUR, item.hour)
            i.putExtra(AlarmReceiver.EXTRA_MINUTE, item.minute)
            i.putExtra(AlarmReceiver.EXTRA_DAILY, true)
            i.putExtra(AlarmReceiver.EXTRA_PRAYER, true)
        }
        val trigger = Alarms.nextTrigger(item.hour, item.minute)
        Alarms.setAlarm(ctx, trigger, pi)
        Alarms.schedulePreAlert(
            ctx,
            id,
            label,
            trigger,
            Alarms.reminderMinutes(ctx),
            Alarms.preAlertsOn(ctx)
        )
    }

    fun cancel(ctx: Context, key: String) {
        Alarms.cancelById(ctx, idOf(key))
    }

    /** يجدول منبهات الصلاة النهارده حسب المواقيت المحسوبة. */
    fun syncFromTimes(ctx: Context, settings: Settings, result: PrayerTimes.Times) {
        for (key in keys) {
            val item = get(ctx, key) ?: continue
            if (!item.enabled) continue
            val minutes = result.minutesFor(key) ?: continue
            save(ctx, item.copy(hour = minutes / 60, minute = minutes % 60))
        }
    }
}

/** إشعارات التطبيق وقنواتها. */
object Notify {

    const val CHANNEL_ALARM = "azan_v3"
    const val CHANNEL_ALARM_FALLBACK = "azan_fallback_v3"
    const val CHANNEL_REMINDER = "reminders_v3"
    const val CHANNEL_BUBBLE = "bubble"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // قناة الأذان: صامتة لأن الصوت بنشغّله إحنا على مسار المنبه (أعلى وأوضح)
        val alarm = NotificationChannel(
            CHANNEL_ALARM,
            "الأذان والمنبهات",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "منبهات دفتري وأوقات الصلاة (الصوت بيتشغّل على مسار المنبه)"
            enableVibration(true)
            setSound(null, null)
            enableLights(true)
        }

        // قناة احتياطية: لو الصوت المخصص مشتغلش، الإشعار نفسه بيرنّ
        val fallback = NotificationChannel(
            CHANNEL_ALARM_FALLBACK,
            "الأذان (صوت احتياطي)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "نغمة المنبه الافتراضية لما ملف الأذان مش متاح"
            enableVibration(true)
            try {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            } catch (e: Exception) {
            }
            enableLights(true)
        }

        val reminder = NotificationChannel(
            CHANNEL_REMINDER,
            "تذكيرات الملاحظات والتنبيهات",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "تنبيه قبل الأذان وتذكيرات الملاحظات"
        }

        val bubble = NotificationChannel(
            CHANNEL_BUBBLE,
            "الفقاعة العائمة",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "إشعار ثابت طول ما الفقاعة شغالة"
            setShowBadge(false)
        }

        nm.createNotificationChannel(alarm)
        nm.createNotificationChannel(fallback)
        nm.createNotificationChannel(reminder)
        nm.createNotificationChannel(bubble)
    }

    /** يحاول يخلّي القناة تتجاوز الصامت لو المستخدم سمح بكده من النظام. */
    fun tryBypassDnd(ctx: Context, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            val ch = nm.getNotificationChannel(CHANNEL_ALARM) ?: return
            ch.setBypassDnd(enabled)
            nm.createNotificationChannel(ch)
        } catch (e: Exception) {
            // محتاج إذن سياسة الإشعارات — بنسيبه للمستخدم من إعدادات النظام
        }
    }

    fun notifyId(seed: String): Int = (seed.hashCode() and 0x0FFFFFFF) + 1

    fun openApp(ctx: Context, tab: String?, noteId: String?, requestCode: Int): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (tab != null) putExtra(MainActivity.EXTRA_TAB, tab)
            if (noteId != null) putExtra(MainActivity.EXTRA_OPEN_DOC, noteId)
        }
        return PendingIntent.getActivity(
            ctx,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun alarmNotification(
        ctx: Context,
        id: String,
        title: String,
        text: String,
        isPrayer: Boolean,
        snoozeMinutes: Int,
        loud: Boolean
    ): Notification {
        val open = openApp(
            ctx,
            if (isPrayer) MainActivity.TAB_PRAYER else MainActivity.TAB_TOOLS,
            null,
            9001
        )
        val stop = PendingIntent.getBroadcast(
            ctx,
            9002,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_STOP
                putExtra(AlarmReceiver.EXTRA_ID, id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun snooze(code: Int, minutes: Int): PendingIntent = PendingIntent.getBroadcast(
            ctx,
            code,
            Intent(ctx, AlarmReceiver::class.java).apply {
                action = AlarmReceiver.ACTION_SNOOZE
                putExtra(AlarmReceiver.EXTRA_ID, id)
                putExtra(AlarmReceiver.EXTRA_LABEL, title)
                putExtra(AlarmReceiver.EXTRA_MINUTES, minutes)
                putExtra(AlarmReceiver.EXTRA_PRAYER, isPrayer)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(
            ctx,
            if (loud) CHANNEL_ALARM_FALLBACK else CHANNEL_ALARM
        )
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(false)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_media_pause, "إيقاف الأذان", stop)
            .addAction(android.R.drawable.ic_popup_sync, "تأجيل ٥ د", snooze(9010, 5))
            .addAction(android.R.drawable.ic_popup_sync, "تأجيل $snoozeMinutes د", snooze(9011, snoozeMinutes))
            .build()
    }

    fun preAlertNotification(ctx: Context, title: String, text: String): Notification {
        val open = openApp(ctx, MainActivity.TAB_PRAYER, null, 9003)
        return NotificationCompat.Builder(ctx, CHANNEL_REMINDER)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
    }

    fun noteReminderNotification(
        ctx: Context,
        noteId: String,
        title: String,
        text: String
    ): Notification {
        val open = openApp(ctx, MainActivity.TAB_EDITOR, noteId, 9100 + (noteId.hashCode() and 0xFF))
        // ٥٫٢٣: زرارين «تأجيل» في إشعار التذكير: ساعة / بكرة ٩ صباحًا
        fun snooze(mode: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
            ctx,
            code,
            Intent(ctx, NoteReminderReceiver::class.java).apply {
                action = NoteReminderReceiver.ACTION_SNOOZE
                putExtra(NoteReminderReceiver.EXTRA_NOTE_ID, noteId)
                putExtra(NoteReminderReceiver.EXTRA_TITLE, title)
                putExtra(NoteReminderReceiver.EXTRA_MODE, mode)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val base = (noteId.hashCode() and 0x7fffffff) % 4000
        return NotificationCompat.Builder(ctx, CHANNEL_REMINDER)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("تذكير: " + title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_popup_sync, "تأجيل ساعة", snooze("hour", 9300 + base))
            .addAction(android.R.drawable.ic_popup_sync, "بكرة ٩ص", snooze("morning", 13300 + base))
            .build()
    }

    fun show(ctx: Context, id: Int, notification: Notification) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            nm.notify(id, notification)
        } catch (e: SecurityException) {
            // إذن الإشعارات مش ممنوح
        }
    }

    fun cancel(ctx: Context, id: Int) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            nm.cancel(id)
        } catch (e: Exception) {
        }
    }
}

/** مشغّل الأذان — بيشتغل على مسار المنبه (USAGE_ALARM) عشان يبان. */
object AdhanPlayer {

    private var mp: MediaPlayer? = null

    /**
     * يشغّل ملف الأذان اللي اختاره المستخدم، وإلا ملف res/raw/adhan لو موجود،
     * وإلا نغمة المنبه الافتراضية. بيرجّع false لو مفيش صوت اتشغّل خالص.
     */
    fun play(ctx: Context, prayerKey: String = "", onDone: () -> Unit = {}): Boolean {
        stop()
        val settings = ctx.applicationContext
            .getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        val global = settings.getString("adhan_path", "") ?: ""
        val perPrayer = if (prayerKey.isNotBlank()) {
            settings.getString("adhan_path_$prayerKey", "") ?: ""
        } else {
            ""
        }
        val custom = if (perPrayer.isNotBlank()) perPrayer else global

        val attrs = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ALARM)
            .build()

        val p = MediaPlayer()
        try {
            p.setAudioAttributes(attrs)
            // الأذان على البلوتوث/السماعة المتصلة لو الإعداد مفعّل
            AdhanExtras.routeToDevice(ctx, p)
            val customFile = if (custom.isNotBlank()) File(custom) else null
            if (customFile != null && customFile.exists() && customFile.length() > 0) {
                p.setDataSource(customFile.absolutePath)
            } else {
                val resId = ctx.resources.getIdentifier("adhan", "raw", ctx.packageName)
                if (resId != 0) {
                    val afd = ctx.resources.openRawResourceFd(resId) ?: return false
                    p.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                } else {
                    p.setDataSource(
                        ctx,
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            ?: return false
                    )
                }
            }
            p.setOnCompletionListener {
                stop()
                onDone()
            }
            p.setOnErrorListener { _, _, _ ->
                stop()
                onDone()
                true
            }
            p.prepare()
            p.start()
            mp = p
            // صامت تلقائي وقت الأذان (بيرجع زي ما كان بعد الأذان أو بعد ٦ دقايق)
            AdhanExtras.silenceForAdhan(ctx)
            return true
        } catch (e: Exception) {
            try {
                p.release()
            } catch (e2: Exception) {
            }
            mp = null
            return false
        }
    }

    fun isPlaying(): Boolean = try {
        mp?.isPlaying == true
    } catch (e: Exception) {
        false
    }

    fun stop() {
        AdhanExtras.restore()
        try {
            mp?.stop()
        } catch (e: Exception) {
        }
        try {
            mp?.release()
        } catch (e: Exception) {
        }
        mp = null
    }
}

/** مستقبل المنبهات: إشعار + أذان + تنبيه مسبق + تأجيل + إعادة جدولة. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        Notify.ensureChannels(context)

        when (intent.action) {
            ACTION_STOP -> {
                AdhanPlayer.stop()
                Sound.stopRing()
                Tools.stopVibration(context)
                val id = intent.getStringExtra(EXTRA_ID) ?: "alarm"
                Notify.cancel(context, Notify.notifyId(id))
                return
            }
            ACTION_SNOOZE -> {
                val id = intent.getStringExtra(EXTRA_ID) ?: "alarm"
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "منبه"
                val minutes = intent.getIntExtra(EXTRA_MINUTES, 10).coerceIn(1, 120)
                AdhanPlayer.stop()
                Sound.stopRing()
                Tools.stopVibration(context)
                Notify.cancel(context, Notify.notifyId(id))
                snooze(context, id, label, minutes)
                return
            }
            ACTION_PREALERT -> {
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "منبه"
                val minutes = intent.getIntExtra(EXTRA_MINUTES, 10)
                val id = intent.getStringExtra(EXTRA_ID) ?: "pre"
                Notify.show(
                    context,
                    Notify.notifyId("pre-$id"),
                    Notify.preAlertNotification(
                        context,
                        "قرب " + label,
                        "باقي $minutes دقيقة على " + label
                    )
                )
                return
            }
        }

        val label = intent.getStringExtra(EXTRA_LABEL) ?: "منبه"
        val id = intent.getStringExtra(EXTRA_ID) ?: "alarm"
        val hour = intent.getIntExtra(EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(EXTRA_MINUTE, -1)
        val daily = intent.getBooleanExtra(EXTRA_DAILY, true)
        val isPrayer = intent.getBooleanExtra(EXTRA_PRAYER, false)

        val prefs = context.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
        val snoozeMinutes = prefs.getInt("snooze_minutes", 10).coerceIn(1, 60)
        val alarmVibration = prefs.getBoolean("alarm_vibration", true)

        val notificationId = Notify.notifyId(id)
        val body = if (isPrayer) "حان وقت الصلاة — اضغط إيقاف الأذان لما تخلص" else "الوقت وصل"

        val played = AdhanPlayer.play(context, if (isPrayer) id.removePrefix("prayer-") else "") {
            Notify.cancel(context, notificationId)
            Tools.stopVibration(context)
        }
        Notify.show(
            context,
            notificationId,
            Notify.alarmNotification(
                context,
                id,
                label,
                body,
                isPrayer,
                snoozeMinutes,
                loud = !played
            )
        )
        if (!played) {
            // مفيش ملف صوت: نغمة المنبه من Sound كاحتياط
            Sound.startRing(context)
        }
        if (alarmVibration) {
            Tools.vibratePattern(context)
        }
        Tools.vibrate(context, 900)

        if (daily && hour in 0..23 && minute in 0..59) {
            val pi = Alarms.pendingIntent(
                context,
                Alarms.requestCode(id),
                "$ACTION_PREFIX$id"
            ) { i ->
                i.putExtra(EXTRA_ID, id)
                i.putExtra(EXTRA_LABEL, label)
                i.putExtra(EXTRA_HOUR, hour)
                i.putExtra(EXTRA_MINUTE, minute)
                i.putExtra(EXTRA_DAILY, true)
                i.putExtra(EXTRA_PRAYER, isPrayer)
            }
            val trigger = Alarms.nextTrigger(hour, minute)
            Alarms.setAlarm(context, trigger, pi)
            Alarms.schedulePreAlert(
                context,
                id,
                label,
                trigger,
                Alarms.reminderMinutes(context),
                Alarms.preAlertsOn(context)
            )
        }
    }

    private fun snooze(context: Context, id: String, label: String, minutes: Int) {
        val at = System.currentTimeMillis() + minutes.toLong() * 60000L
        val snoozeId = "$id-snooze"
        val pi = Alarms.pendingIntent(
            context,
            Alarms.requestCode(snoozeId),
            "com.daftari.app.SNOOZE.$id"
        ) { i ->
            i.putExtra(EXTRA_ID, id)
            i.putExtra(EXTRA_LABEL, "$label (مؤجل)")
            i.putExtra(EXTRA_DAILY, false)
            i.putExtra(EXTRA_PRAYER, false)
        }
        Alarms.setAlarm(context, at, pi)
        ToastCompat.show(context, "هيرنّ تاني بعد $minutes دقيقة")
    }

    companion object {
        const val EXTRA_ID = "alarm_id"
        const val EXTRA_LABEL = "alarm_label"
        const val EXTRA_HOUR = "alarm_hour"
        const val EXTRA_MINUTE = "alarm_minute"
        const val EXTRA_DAILY = "alarm_daily"
        const val EXTRA_PRAYER = "alarm_prayer"
        const val EXTRA_MINUTES = "alarm_minutes"

        const val ACTION_STOP = "com.daftari.app.STOP_ALARM"
        const val ACTION_SNOOZE = "com.daftari.app.SNOOZE_ALARM"
        const val ACTION_PREALERT = "com.daftari.app.PREALERT"
        private const val ACTION_PREFIX = "com.daftari.app.ALARM."
    }
}

/** تذكيرات الملاحظات: تذكير واحد لكل ملاحظة، بيجدوله AlarmManager. */
object NoteReminders {

    data class Item(val noteId: String, val title: String, val at: Long)

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_note_reminders", Context.MODE_PRIVATE)

    fun list(ctx: Context): List<Item> {
        val raw = prefs(ctx).getString("items", "[]") ?: "[]"
        val out = ArrayList<Item>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val noteId = o.optString("noteId", "")
                if (noteId.isBlank()) continue
                out.add(
                    Item(
                        noteId = noteId,
                        title = o.optString("title", "ملاحظة"),
                        at = o.optLong("at", 0L)
                    )
                )
            }
        } catch (e: Exception) {
        }
        return out.sortedBy { it.at }
    }

    fun forNote(ctx: Context, noteId: String): Item? = list(ctx).firstOrNull { it.noteId == noteId }

    private fun saveAll(ctx: Context, items: List<Item>) {
        val arr = JSONArray()
        for (r in items) {
            val o = JSONObject()
            o.put("noteId", r.noteId)
            o.put("title", r.title)
            o.put("at", r.at)
            arr.put(o)
        }
        prefs(ctx).edit().putString("items", arr.toString()).apply()
    }

    private fun pi(ctx: Context, noteId: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx,
            Alarms.requestCode("note-$noteId"),
            Intent(ctx, NoteReminderReceiver::class.java).apply {
                action = NoteReminderReceiver.ACTION_FIRE
                putExtra(NoteReminderReceiver.EXTRA_NOTE_ID, noteId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun save(ctx: Context, noteId: String, title: String, at: Long) {
        val items = list(ctx).filterNot { it.noteId == noteId }.toMutableList()
        items.add(Item(noteId, title, at))
        saveAll(ctx, items)
        Alarms.setAlarm(ctx, at, pi(ctx, noteId))
    }

    fun cancel(ctx: Context, noteId: String) {
        val items = list(ctx).filterNot { it.noteId == noteId }
        saveAll(ctx, items)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val p = pi(ctx, noteId)
        try {
            am?.cancel(p)
        } catch (e: Exception) {
        }
        p.cancel()
    }

    fun forget(ctx: Context, noteId: String) {
        val items = list(ctx).filterNot { it.noteId == noteId }
        saveAll(ctx, items)
    }

    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        val alive = ArrayList<Item>()
        for (r in list(ctx)) {
            if (r.at > now) {
                alive.add(r)
                Alarms.setAlarm(ctx, r.at, pi(ctx, r.noteId))
            }
        }
        saveAll(ctx, alive)
    }
}

/** إشعار تذكير الملاحظة + فتحها لما المستخدم يضغط. */
class NoteReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_FIRE -> {
                Notify.ensureChannels(context)
                val noteId = intent.getStringExtra(EXTRA_NOTE_ID) ?: return
                val item = NoteReminders.forNote(context, noteId)
                val title = item?.title?.takeIf { it.isNotBlank() } ?: "ملاحظة"
                val text = if (item != null) Tools.stamp(item.at) else "افتح الملاحظة"
                Notify.show(
                    context,
                    Notify.notifyId("note-$noteId"),
                    Notify.noteReminderNotification(context, noteId, title, text)
                )
                Tools.vibrate(context, 300)
                NoteReminders.forget(context, noteId)
            }
            // ٥٫٢٣: «تأجيل» من الإشعار — ساعة أو بكرة ٩ صباحًا
            ACTION_SNOOZE -> {
                val noteId = intent.getStringExtra(EXTRA_NOTE_ID) ?: return
                val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "ملاحظة"
                val mode = intent.getStringExtra(EXTRA_MODE) ?: "hour"
                val newAt = if (mode == "morning") tomorrowNine() else System.currentTimeMillis() + 3600_000L
                NoteReminders.save(context, noteId, title, newAt)
                runCatching { NoteTasks.rescheduleIfTask(context, noteId, newAt) }
                Notify.cancel(context, Notify.notifyId("note-$noteId"))
                runCatching { V522Widgets.refreshAll(context) }
                ToastCompat.show(context, "هنذكّرك تاني " + Tools.stamp(newAt))
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.daftari.app.NOTE_REMINDER"
        const val ACTION_SNOOZE = "com.daftari.app.NOTE_REMINDER_SNOOZE"
        const val EXTRA_NOTE_ID = "note_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_MODE = "mode"

        fun tomorrowNine(nowMs: Long = System.currentTimeMillis()): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }
}

/** إعادة الجدولة بعد إعادة تشغيل الجهاز أو تحديث التطبيق. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val a = intent.action
        if (a == Intent.ACTION_BOOT_COMPLETED ||
            a == Intent.ACTION_MY_PACKAGE_REPLACED ||
            a == Intent.ACTION_TIME_CHANGED ||
            a == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            // ٥٫٢١: إعادة جدولة المنبهات والتذكيرات والأذان وتنبيهات الأماكن وتاريخ الملاحظة وإشعار الأدوات
            ReminderCheck.rescheduleAll(context)
            try {
                IconShortcuts.publish(context)
            } catch (e: Exception) {
            }
            // 5.29: الفقاعة الدايمة ترجع لوحدها بعد الريستارت أو تحديث التطبيق
            try {
                val sp = context.getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
                if (sp.getBoolean("bubble", false) &&
                    sp.getBoolean("bubble_alive", true) &&
                    BubbleService.canDraw(context)
                ) {
                    BubbleService.start(context)
                }
            } catch (e: Exception) {
            }
        }
    }
}

/** توشت بسيط آمن. */
object ToastCompat {
    /** long = true يخلي التوشت يفضل على الشاشة مدة أطول. */
    fun show(ctx: Context, text: String, long: Boolean = false) {
        try {
            val duration =
                if (long) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT
            android.widget.Toast.makeText(ctx, text, duration).show()
        } catch (e: Exception) {
        }
    }
}

/** التطبيق نفسه. */
class DaftariApp : Application() {
    override fun onCreate() {
        // أول حاجة في العملية كلها: معالج استثناءات مباشر من غير coroutines/ServiceLoader
        installCrashHandler()
        super.onCreate()
        try {
            PdfEngine.init(this)
        } catch (t: Throwable) {
        }
        Notify.ensureChannels(this)
        try {
            ToolsNotify.applyIfOn(this)
        } catch (e: Exception) {
        }
        try {
            Notify.tryBypassDnd(
                this,
                getSharedPreferences("daftari_settings", Context.MODE_PRIVATE)
                    .getBoolean("bypass_silent", false)
            )
        } catch (e: Exception) {
        }
        try {
            ReminderCheck.rescheduleAll(this)
        } catch (e: Exception) {
        }
        try {
            IconShortcuts.publish(this)
        } catch (e: Exception) {
        }
    }

    /**
     * معالج الاستثناءات الافتراضي: Thread.setDefaultUncaughtExceptionHandler مباشرة،
     * من غير أي اعتماد على coroutines أو ServiceLoader (ده كان سبب انهيار المسبحة).
     * كل جسمه في try/catch فلو فشل ما يتسلسلش ويعمل انهيار تاني.
     */
    private fun installCrashHandler() {
        try {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    val screen = CrashLog.currentScreen
                    val where = if (screen.isNullOrBlank()) {
                        "انهيار غير متوقع"
                    } else {
                        "انهيار في شاشة: " + screen
                    }
                    CrashLog.record(this, error, where)
                } catch (inner: Throwable) {
                    // سجل الانهيارات ما يبقاش هو سبب انهيار
                }
                try {
                    previous?.uncaughtException(thread, error)
                } catch (inner: Throwable) {
                }
            }
            // نعلّم السجل إن المعالج اتركّب، فما يتركّبش تاني من الشاشات
            CrashLog.markInstalled()
        } catch (t: Throwable) {
            // مفيش معالج: التطبيق يشتغل عادي بس من غير سجل انهيارات
        }
    }
}
