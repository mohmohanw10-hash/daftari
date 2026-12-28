package com.daftari.app

import android.app.NotificationManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

/**
 * حاجات الأذان اللي بره مشغّل الصوت نفسه:
 * - توجيه الأذان على البلوتوث أو السماعة المتصلة.
 * - الصامت التلقائي وقت الأذان (بإذن وضع عدم الإزعاج) والرجوع بعده.
 */
object AdhanExtras {

    private const val PREF_BT = "adhan_bt"
    private const val PREF_SILENT = "adhan_auto_silent"
    private const val RESTORE_AFTER_MS = 6 * 60 * 1000L

    private var appCtx: Context? = null
    private var silenced = false
    private var savedFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    private val handler = Handler(Looper.getMainLooper())
    private val restoreTask = Runnable { restore() }

    fun bluetoothOn(ctx: Context): Boolean = ExtraPrefs.bool(ctx, PREF_BT, true)

    fun setBluetoothOn(ctx: Context, on: Boolean) = ExtraPrefs.putBool(ctx, PREF_BT, on)

    fun autoSilentOn(ctx: Context): Boolean = ExtraPrefs.bool(ctx, PREF_SILENT, false)

    fun setAutoSilentOn(ctx: Context, on: Boolean) = ExtraPrefs.putBool(ctx, PREF_SILENT, on)

    fun canSilence(ctx: Context): Boolean {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return try {
            nm.isNotificationPolicyAccessGranted
        } catch (e: Exception) {
            false
        }
    }

    /** أول جهاز صوت خارجي متصل: بلوتوث (A2DP/SCO/LE) أو سماعة USB. */
    fun externalDevice(ctx: Context): AudioDeviceInfo? {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val devices = try {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (e: Exception) {
            return null
        }
        val order = listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE
        )
        for (type in order) {
            devices.firstOrNull { it.type == type }?.let { return it }
        }
        return null
    }

    fun deviceName(dev: AudioDeviceInfo): String = try {
        dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "البلوتوث"
    } catch (e: Exception) {
        "البلوتوث"
    }

    /** يوجّه صوت الأذان للجهاز المتصل لو الإعداد مفعّل. بيرجّع اسم الجهاز أو null. */
    fun routeToDevice(ctx: Context, player: MediaPlayer): String? {
        if (!bluetoothOn(ctx)) return null
        val dev = externalDevice(ctx) ?: return null
        return try {
            player.setPreferredDevice(dev)
            deviceName(dev)
        } catch (e: Exception) {
            null
        }
    }

    /** يحوّل الجهاز لوضع «صامت إلا المنبه» طول الأذان. بيرجّع true لو اشتغل. */
    fun silenceForAdhan(ctx: Context): Boolean {
        if (!autoSilentOn(ctx)) return false
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        if (!canSilence(ctx)) return false
        return try {
            appCtx = ctx.applicationContext
            if (!silenced) {
                savedFilter = nm.currentInterruptionFilter
                silenced = true
            }
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
            handler.removeCallbacks(restoreTask)
            handler.postDelayed(restoreTask, RESTORE_AFTER_MS)
            true
        } catch (e: Exception) {
            silenced = false
            false
        }
    }

    /** يرجّع وضع الإشعارات زي ما كان. */
    fun restore() {
        handler.removeCallbacks(restoreTask)
        if (!silenced) return
        val ctx = appCtx ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            nm.setInterruptionFilter(savedFilter)
        } catch (e: Exception) {
        }
        silenced = false
        savedFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    }
}
