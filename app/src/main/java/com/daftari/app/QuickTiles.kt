package com.daftari.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * أساس البلاطات في «الإعدادات السريعة» (٥٫١٣): أيقونة واضحة + اسم قصير جدًا،
 * والدوسة بتفتح الوجهة المطلوبة على طول.
 */
abstract class DaftariTileService : TileService() {

    abstract val shortLabel: String
    abstract val iconRes: Int
    abstract fun targetIntent(ctx: Context): Intent

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            val tile = qsTile ?: return
            tile.state = Tile.STATE_INACTIVE
            tile.label = shortLabel
            tile.icon = Icon.createWithResource(this, iconRes)
            tile.updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        runCatching {
            val intent = targetIntent(this).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(
                    this,
                    7410,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                startActivityAndCollapse(intent)
            }
        }
    }
}

/** بلاطة: ملاحظة جديدة */
class NoteTileService : DaftariTileService() {
    override val shortLabel = "ملاحظة"
    override val iconRes = android.R.drawable.ic_menu_edit
    override fun targetIntent(ctx: Context): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_EDITOR)
            putExtra(MainActivity.EXTRA_NEW_NOTE, true)
        }
}

/** بلاطة: ماسح المستندات */
class ScanTileService : DaftariTileService() {
    override val shortLabel = "ماسح"
    override val iconRes = android.R.drawable.ic_menu_camera
    override fun targetIntent(ctx: Context): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_SCANNER)
        }
}

/** بلاطة: الأذكار */
class AdhkarTileService : DaftariTileService() {
    override val shortLabel = "أذكار"
    override val iconRes = android.R.drawable.ic_menu_agenda
    override fun targetIntent(ctx: Context): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, "adhkar")
        }
}

/** بلاطة: الصلاة القادمة */
class PrayerTileService : DaftariTileService() {
    override val shortLabel = "الصلاة"
    override val iconRes = android.R.drawable.ic_lock_idle_alarm
    override fun targetIntent(ctx: Context): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_PRAYER)
        }
}

/** بلاطة: البحث الشامل */
class SearchTileService : DaftariTileService() {
    override val shortLabel = "بحث"
    override val iconRes = android.R.drawable.ic_menu_search
    override fun targetIntent(ctx: Context): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, "searchall")
        }
}
