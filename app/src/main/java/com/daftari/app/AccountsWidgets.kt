package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** ربط كل ويدجت بحساب معيّن (واحد لكل ويدجت — تتختار وقت الإضافة). */
object AccountWidgetBind {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_acct_widgets", Context.MODE_PRIVATE)

    fun accountOf(ctx: Context, widgetId: Int): String =
        sp(ctx).getString("w_$widgetId", "") ?: ""

    fun bind(ctx: Context, widgetId: Int, accountId: String) {
        sp(ctx).edit().putString("w_$widgetId", accountId).apply()
    }

    fun unbind(ctx: Context, widgetId: Int) {
        sp(ctx).edit().remove("w_$widgetId").apply()
    }
}

object AccountsWidgets {

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun openAccount(
        ctx: Context,
        code: Int,
        accountId: String,
        addCounter: String? = null
    ): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_SUBTAB, "accounts")
            putExtra(MainActivity.EXTRA_ACCOUNT_ID, accountId)
            if (addCounter != null) putExtra(MainActivity.EXTRA_ACCOUNT_ADD, addCounter)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun editWidget(ctx: Context, code: Int, widgetId: Int): PendingIntent {
        val i = Intent(ctx, AccountsWidgetConfigActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(AccountsWidgetConfigActivity.EXTRA_EDIT, true)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun bumpPending(
        ctx: Context,
        code: Int,
        widgetId: Int,
        accountId: String,
        counterId: String
    ): PendingIntent {
        val i = Intent(ctx, AccountsWidgetActionReceiver::class.java).apply {
            action = AccountsWidgetActionReceiver.ACTION_BUMP
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra("account_id", accountId)
            putExtra("counter_id", counterId)
        }
        return PendingIntent.getBroadcast(ctx, code, i, flags())
    }

    fun render(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_accounts)
        val accounts = AccountsStore.load(ctx)
        val bound = AccountWidgetBind.accountOf(ctx, id)
        val acc = accounts.firstOrNull { it.id == bound } ?: accounts.firstOrNull()
        val settings = Settings(ctx)
        views.setOnClickPendingIntent(R.id.wa_edit, editWidget(ctx, id * 100 + 1, id))
        if (acc == null) {
            views.setTextViewText(R.id.wa_name, "الحسابات")
            views.setViewVisibility(R.id.wa_slot0, View.GONE)
            views.setViewVisibility(R.id.wa_slot1, View.GONE)
            views.setViewVisibility(R.id.wa_month, View.GONE)
            views.setTextViewText(R.id.wa_empty, "دوس لفتح الحسابات")
            views.setViewVisibility(R.id.wa_empty, View.VISIBLE)
            views.setOnClickPendingIntent(R.id.wa_root, openAccount(ctx, id * 100 + 2, ""))
            manager.updateAppWidget(id, views)
            return
        }
        views.setViewVisibility(R.id.wa_empty, View.GONE)
        views.setTextViewText(R.id.wa_name, acc.name)
        val slotIds = intArrayOf(R.id.wa_slot0, R.id.wa_slot1)
        val nameIds = intArrayOf(R.id.wa_cname0, R.id.wa_cname1)
        val valIds = intArrayOf(R.id.wa_cval0, R.id.wa_cval1)
        val plusIds = intArrayOf(R.id.wa_plus0, R.id.wa_plus1)
        for (i in 0..1) {
            val c = acc.counters.getOrNull(i)
            if (c == null) {
                views.setViewVisibility(slotIds[i], View.GONE)
            } else {
                views.setViewVisibility(slotIds[i], View.VISIBLE)
                views.setTextViewText(nameIds[i], c.name)
                views.setTextViewText(
                    valIds[i],
                    if (c.type == "sum") AccountsStore.money(AccountsStore.valueOf(c))
                    else AccountsStore.countText(c.count)
                )
                views.setTextViewText(plusIds[i], "＋")
                if (c.type == "sum") {
                    // المبلغ يفتح شاشة الحساب وعلى طول نافذة «＋ مبلغ»
                    views.setOnClickPendingIntent(
                        plusIds[i],
                        openAccount(ctx, id * 100 + 10 + i, acc.id, c.id)
                    )
                } else {
                    // العدّاد يزيد واحد على طول من غير ما التطبيق يفتح
                    views.setOnClickPendingIntent(
                        plusIds[i],
                        bumpPending(ctx, id * 100 + 20 + i, id, acc.id, c.id)
                    )
                }
            }
        }
        if (settings.accountsShowMonth && acc.counters.any { it.type == "sum" }) {
            val sum = acc.counters.first { it.type == "sum" }
            views.setTextViewText(R.id.wa_month, "الشهر: " + AccountsStore.money(AccountsStore.monthTotal(sum)))
            views.setViewVisibility(R.id.wa_month, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.wa_month, View.GONE)
        }
        views.setOnClickPendingIntent(R.id.wa_root, openAccount(ctx, id * 100 + 2, acc.id))
        manager.updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) {
        try {
            val m = AppWidgetManager.getInstance(ctx) ?: return
            val ids = m.getAppWidgetIds(ComponentName(ctx, AccountsWidgetProvider::class.java))
            ids?.forEach { id -> render(ctx, m, id) }
        } catch (e: Exception) {
        }
    }
}

/** ويدجت «الحسابات» — لكل حساب ويدجت لوحده (أو أول حساب لو مش متحدد). */
class AccountsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) AccountsWidgets.render(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) AccountWidgetBind.unbind(context, id)
        super.onDeleted(context, ids)
    }
}

/** زر «＋» بتاع عدّاد الأرقام في الويدجت: يزيد واحد من غير ما التطبيق يفتح. */
class AccountsWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            if (intent.action == ACTION_BUMP) {
                val acc = intent.getStringExtra("account_id") ?: return
                val c = intent.getStringExtra("counter_id") ?: return
                AccountsStore.bumpCount(context, acc, c, 1.0)
                AccountsWidgets.updateAll(context)
                ToastCompat.show(context, "＋1")
            }
        } catch (e: Exception) {
        }
    }

    companion object {
        const val ACTION_BUMP = "com.daftari.app.ACCT_WIDGET_BUMP"
    }
}

/** شاشة اختيار الحساب اللي الويدجت هيعرضه — تظهر وقت إضافة الويدجت، ومن ✎ بعد كده. */
class AccountsWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val fromAdd = intent?.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        val edit = intent?.getBooleanExtra(EXTRA_EDIT, false) == true
        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED, resultIntent)
            finish()
            return
        }
        setResult(RESULT_CANCELED, resultIntent)

        setContent {
            MaterialTheme {
                val ctx = LocalContext.current
                val accounts = remember { AccountsStore.load(ctx) }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        Text("اختر حساب الويدجت", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "الحساب ده اللي هيظهر على الشاشة الرئيسية بعدّاداته وزرار ＋ بتاعته. " +
                                "تقدر تضيف ويدجت تاني لكل حساب.",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Spacer(Modifier.height(12.dp))
                        if (accounts.isEmpty()) {
                            Text(
                                "لسه مفيش حسابات — اعمل حساب من دفتري ← كل الأدوات ← الحسابات، وبعدين ضيف الويدجت تاني.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                runCatching {
                                    startActivity(
                                        Intent(ctx, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
                                            putExtra(MainActivity.EXTRA_SUBTAB, "accounts")
                                        }
                                    )
                                }
                                finish()
                            }) { Text("افتح الحسابات") }
                        }
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                            for (a in accounts) {
                                Card(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable {
                                            AccountWidgetBind.bind(ctx, widgetId, a.id)
                                            AccountsWidgets.updateAll(ctx)
                                            setResult(RESULT_OK, resultIntent)
                                            finish()
                                        },
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                ) {
                                    Column(Modifier.padding(14.dp)) {
                                        Text(a.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            a.counters.joinToString(" • ") { c ->
                                                c.name + ": " + (if (c.type == "sum")
                                                    AccountsStore.money(AccountsStore.valueOf(c))
                                                else AccountsStore.countText(c.count))
                                            }.ifBlank { "بدون عدّادات" },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (fromAdd || edit) {
                                TextButton(onClick = {
                                    setResult(RESULT_CANCELED, resultIntent)
                                    finish()
                                }) { Text("إلغاء") }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_EDIT = "edit_widget"
    }
}
