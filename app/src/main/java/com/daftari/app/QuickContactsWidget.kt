package com.daftari.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** ربط الويدجتس بجهات الاتصال. */
object QWidgetBind {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("daftari_qc_widgets", Context.MODE_PRIVATE)

    fun contactOf(ctx: Context, widgetId: Int): String =
        sp(ctx).getString("w_$widgetId", "") ?: ""

    fun bind(ctx: Context, widgetId: Int, contactId: String) {
        sp(ctx).edit().putString("w_$widgetId", contactId).apply()
    }

    fun unbind(ctx: Context, widgetId: Int) {
        sp(ctx).edit().remove("w_$widgetId").apply()
    }

    // ٥٫٣٤: جهة الاتصال اللي طلب المستخدم «حط ويدجت» ليها — بتتقرأ في شاشة الربط
    fun pendingContact(ctx: Context): String =
        sp(ctx).getString("pending_contact", "") ?: ""

    fun setPendingContact(ctx: Context, contactId: String) {
        sp(ctx).edit().putString("pending_contact", contactId).apply()
    }

    fun clearPending(ctx: Context) {
        sp(ctx).edit().remove("pending_contact").apply()
    }

    fun slotOf(ctx: Context, widgetId: Int, slot: Int): String =
        sp(ctx).getString("s_${widgetId}_$slot", "") ?: ""

    fun bindSlot(ctx: Context, widgetId: Int, slot: Int, contactId: String) {
        val e = sp(ctx).edit()
        if (contactId.isBlank()) e.remove("s_${widgetId}_$slot") else e.putString("s_${widgetId}_$slot", contactId)
        e.apply()
    }
}

/** رسم وتحديث ويدجتس جهات الاتصال وواتساب السريع. */
object QContactsWidgets {

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    internal fun quickEditPending(ctx: Context, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_QC_EDIT, true)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    internal fun vipOpenPending(ctx: Context, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TOOLS)
            putExtra(MainActivity.EXTRA_QC_VIP, true)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    internal fun dialPending(ctx: Context, code: Int, phone: String): PendingIntent {
        // ٥٫٢١: الاتصال بضغطة واحدة — QuickCallActivity بتطلب إذن الاتصال أول مرة وبعدها تتصل على طول
        val i = Intent(ctx, QuickCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickCallActivity.EXTRA_PHONE, phone)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun editSinglePending(ctx: Context, code: Int, widgetId: Int, contactId: String): PendingIntent {
        val i = Intent(ctx, QuickContactWidgetActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickContactWidgetActivity.EXTRA_WIDGET_ID, widgetId)
            putExtra(QuickContactWidgetActivity.EXTRA_CONTACT_ID, contactId)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun pickPending(ctx: Context, code: Int, widgetId: Int, slot: Int): PendingIntent {
        val i = Intent(ctx, QuickContactPickActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickContactPickActivity.EXTRA_WIDGET_ID, widgetId)
            putExtra(QuickContactPickActivity.EXTRA_SLOT, slot)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun waOpenPending(ctx: Context, code: Int): PendingIntent {
        // ٥٫٢٨: الضغط على الويدجت يفتح خانة الرقم فاضية وجاهزة لكتابة رقم جديد
        val i = Intent(ctx, QuickWhatsAppActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickWhatsAppActivity.EXTRA_OPEN_NOW, false)
            putExtra(QuickWhatsAppActivity.EXTRA_BLANK, true)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun waEditPending(ctx: Context, code: Int): PendingIntent {
        val i = Intent(ctx, QuickWhatsAppActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickWhatsAppActivity.EXTRA_OPEN_NOW, false)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    private fun boundPickPending(ctx: Context, code: Int, widgetId: Int): PendingIntent {
        val i = Intent(ctx, QuickContactWidgetConfigActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    // ٥٫٣٤: فتح واتساب على رقم جهة الاتصال على طول (من ويدجت الجهة)
    internal fun waDirectPending(ctx: Context, code: Int, phone: String): PendingIntent {
        val i = Intent(ctx, QuickWhatsAppActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(QuickWhatsAppActivity.EXTRA_DIRECT_PHONE, phone)
        }
        return PendingIntent.getActivity(ctx, code, i, flags())
    }

    fun renderSingle(ctx: Context, manager: AppWidgetManager, id: Int) {
        // ٥٫٣٤: ويدجت «إضافة جهة اتصال جديدة» يفضل دايمًا فاضي «+ جهة اتصال / دوس للكتابة»
        // — ما بيتحوّلش أبدًا لجهة محفوظة، وكل ضغطة تفتح نافذة إضافة فاضية.
        if (QWidgetBind.contactOf(ctx, id).isNotBlank()) QWidgetBind.unbind(ctx, id)
        val views = RemoteViews(ctx.packageName, R.layout.widget_quick_contact)
        views.setTextViewText(R.id.qc_name, "＋ جهة اتصال")
        views.setTextViewText(R.id.qc_number, "دوس للكتابة")
        views.setViewVisibility(R.id.qc_call, View.GONE)
        views.setViewVisibility(R.id.qc_edit, View.GONE)
        views.setOnClickPendingIntent(R.id.qc_root, editSinglePending(ctx, id * 100 + 1, id, ""))
        manager.updateAppWidget(id, views)
    }

    // ٥٫٣٤: ويدجت مربوطة بجهة محفوظة — الاسم والرقم + زر اتصال + زر واتساب
    fun renderBound(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_quick_contact_bound)
        val c = QContactStore.find(ctx, QWidgetBind.contactOf(ctx, id))
        if (c == null) {
            views.setTextViewText(R.id.qb_name, "＋ جهة اتصال")
            views.setTextViewText(R.id.qb_number, "دوس للاختيار")
            views.setViewVisibility(R.id.qb_call, View.GONE)
            views.setViewVisibility(R.id.qb_wa, View.GONE)
            views.setOnClickPendingIntent(R.id.qb_root, boundPickPending(ctx, id * 100 + 70, id))
        } else {
            views.setTextViewText(R.id.qb_name, c.name)
            views.setTextViewText(R.id.qb_number, c.qNums().joinToString(" • ") { it.phone })
            views.setViewVisibility(R.id.qb_call, View.VISIBLE)
            views.setViewVisibility(R.id.qb_wa, View.VISIBLE)
            views.setOnClickPendingIntent(R.id.qb_root, waDirectPending(ctx, id * 100 + 71, c.qMainPhone()))
            views.setOnClickPendingIntent(R.id.qb_call, dialPending(ctx, id * 100 + 72, c.qMainPhone()))
            views.setOnClickPendingIntent(R.id.qb_wa, waDirectPending(ctx, id * 100 + 73, c.qMainPhone()))
        }
        manager.updateAppWidget(id, views)
    }

    // ٥٫٣٦: طلب تثبيت ويدجت «جهات الاتصال الهامة جدًا»
    fun requestPinVip(ctx: Context) {
        try {
            val mgr = AppWidgetManager.getInstance(ctx)
            val comp = ComponentName(ctx, VipContactsWidgetProvider::class.java)
            if (mgr == null || !mgr.isRequestPinAppWidgetSupported) {
                ToastCompat.show(
                    ctx,
                    "تثبيت الويدجت على طول مش متاح — ضيف ويدجت «دفتري: الهام جدًا» من الشاشة الرئيسية",
                    true
                )
                return
            }
            mgr.requestPinAppWidget(comp, null, null)
        } catch (e: Exception) {
            ToastCompat.show(ctx, "مش قادر أطلب تثبيت الويدجت", true)
        }
    }

    // ٥٫٣٤: طلب تثبيت ويدجت مربوطة بجهة محفوظة (requestPinAppWidget)
    fun requestPin(ctx: Context, c: QContact) {
        try {
            val mgr = AppWidgetManager.getInstance(ctx)
            val comp = ComponentName(ctx, QuickContactBoundWidgetProvider::class.java)
            if (mgr == null || !mgr.isRequestPinAppWidgetSupported) {
                ToastCompat.show(
                    ctx,
                    "تثبيت الويدجت على طول مش متاح على الجهاز ده — ضيف ويدجت «دفتري: جهة اتصال» من الشاشة الرئيسية",
                    true
                )
                return
            }
            QWidgetBind.setPendingContact(ctx, c.id)
            val extras = Bundle()
            extras.putString(QuickContactWidgetConfigActivity.EXTRA_CONTACT_ID, c.id)
            val ok = mgr.requestPinAppWidget(comp, extras, null)
            if (!ok) {
                QWidgetBind.clearPending(ctx)
                ToastCompat.show(ctx, "مش قادر أطلب تثبيت الويدجت", true)
            }
        } catch (e: Exception) {
            QWidgetBind.clearPending(ctx)
            ToastCompat.show(ctx, "مش قادر أطلب تثبيت الويدجت", true)
        }
    }

    fun renderGrid(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_quick_contacts4)
        // ٥٫٣٦: اختصار فولدر «جهات الاتصال الهامة جدًا» جوه الويدجت
        views.setOnClickPendingIntent(R.id.q4_vip, vipOpenPending(ctx, id * 100 + 90))
        views.setOnClickPendingIntent(R.id.q4_editbtn, quickEditPending(ctx, id * 100 + 91))
        val cellIds = intArrayOf(R.id.q4_cell0, R.id.q4_cell1, R.id.q4_cell2, R.id.q4_cell3)
        val nameIds = intArrayOf(R.id.q4_name0, R.id.q4_name1, R.id.q4_name2, R.id.q4_name3)
        val numIds = intArrayOf(R.id.q4_num0, R.id.q4_num1, R.id.q4_num2, R.id.q4_num3)
        val callIds = intArrayOf(R.id.q4_call0, R.id.q4_call1, R.id.q4_call2, R.id.q4_call3)
        val editIds = intArrayOf(R.id.q4_edit0, R.id.q4_edit1, R.id.q4_edit2, R.id.q4_edit3)
        for (slot in 0..3) {
            val c = QContactStore.find(ctx, QWidgetBind.slotOf(ctx, id, slot))
            if (c == null) {
                views.setTextViewText(nameIds[slot], "＋")
                views.setTextViewText(numIds[slot], "اختر جهة")
                views.setViewVisibility(callIds[slot], View.GONE)
                views.setOnClickPendingIntent(cellIds[slot], pickPending(ctx, id * 100 + 10 + slot, id, slot))
                views.setOnClickPendingIntent(editIds[slot], pickPending(ctx, id * 100 + 20 + slot, id, slot))
            } else {
                views.setTextViewText(nameIds[slot], c.name)
                views.setTextViewText(numIds[slot], c.qMainPhone())
                views.setViewVisibility(callIds[slot], View.VISIBLE)
                views.setOnClickPendingIntent(cellIds[slot], dialPending(ctx, id * 100 + 30 + slot, c.qMainPhone()))
                views.setOnClickPendingIntent(callIds[slot], dialPending(ctx, id * 100 + 40 + slot, c.qMainPhone()))
                views.setOnClickPendingIntent(editIds[slot], pickPending(ctx, id * 100 + 50 + slot, id, slot))
            }
        }
        manager.updateAppWidget(id, views)
    }

    fun renderWhatsApp(ctx: Context, manager: AppWidgetManager, id: Int) {
        val views = RemoteViews(ctx.packageName, R.layout.widget_quick_whatsapp)
        val last = QContactPrefs.lastWaPhone(ctx)
        views.setTextViewText(R.id.qw_title, "واتساب سريع")
        views.setTextViewText(R.id.qw_number, "رقم جديد • دوس للكتابة")
        // ٥٫٢٨: الضغط العادي = خانة فاضية لرقم جديد، والقلم ✎ = الرقم القديم جاهز للتعديل
        views.setOnClickPendingIntent(R.id.qw_root, waOpenPending(ctx, id * 100 + 61))
        views.setOnClickPendingIntent(R.id.qw_edit, waEditPending(ctx, id * 100 + 62))
        manager.updateAppWidget(id, views)
    }

    fun updateAll(ctx: Context) {
        try {
            val m = AppWidgetManager.getInstance(ctx) ?: return
            val single = m.getAppWidgetIds(ComponentName(ctx, QuickContactWidgetProvider::class.java))
            single?.forEach { id -> renderSingle(ctx, m, id) }
            val grid = m.getAppWidgetIds(ComponentName(ctx, QuickContacts4WidgetProvider::class.java))
            grid?.forEach { id -> renderGrid(ctx, m, id) }
            val wa = m.getAppWidgetIds(ComponentName(ctx, QuickWhatsAppWidgetProvider::class.java))
            wa?.forEach { id -> renderWhatsApp(ctx, m, id) }
            val bound = m.getAppWidgetIds(ComponentName(ctx, QuickContactBoundWidgetProvider::class.java))
            bound?.forEach { id -> renderBound(ctx, m, id) }
            val vip = m.getAppWidgetIds(ComponentName(ctx, VipContactsWidgetProvider::class.java))
            vip?.forEach { id -> QVipWidget.render(ctx, m, id) }
        } catch (e: Exception) {
        }
    }
}

/** ويدجت جهة اتصال واحدة (١×١ أو ٢×١). */
class QuickContactWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) QContactsWidgets.renderSingle(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) QWidgetBind.unbind(context, id)
        super.onDeleted(context, ids)
    }
}

/** ٥٫٣٤: ويدجت مربوطة بجهة محفوظة — الاسم والرقم وزر اتصال وزر واتساب. */
class QuickContactBoundWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) QContactsWidgets.renderBound(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) QWidgetBind.unbind(context, id)
        super.onDeleted(context, ids)
    }
}

/** ويدجت ٢×٢ فيه ٤ خانات. */
class QuickContacts4WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) QContactsWidgets.renderGrid(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) {
            for (slot in 0..3) QWidgetBind.bindSlot(context, id, slot, "")
        }
        super.onDeleted(context, ids)
    }
}

/** ويدجت «واتساب سريع»: بلد + رقم يفتح واتساب من غير حفظ. */
class QuickWhatsAppWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) QContactsWidgets.renderWhatsApp(context, manager, id)
    }
}

/** نموذج جهة الاتصال (الاسم + لحد ٤ أرقام مع «مميز» + البلد + ملاحظة اختيارية). */
@Composable
private fun QContactFormCard(
    title: String,
    initialName: String,
    initialNumbers: List<QPhoneNum>,
    initialCountry: String,
    initialNote: String,
    confirmLabel: String,
    autoFocus: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String, List<QPhoneNum>, String, String) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    var name by remember { mutableStateOf(initialName) }
    var nums by remember {
        mutableStateOf(
            (if (initialNumbers.isEmpty()) listOf(QPhoneNum("", initialCountry, true)) else initialNumbers)
                .map { QNumDraft(it.phone, it.primary) }
        )
    }
    var country by remember { mutableStateOf(initialCountry) }
    var note by remember { mutableStateOf(initialNote) }

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            delay(140)
            runCatching { focusRequester.requestFocus() }
            delay(160)
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    textStyle = dirTextStyle(name),
                    onValueChange = { name = it.take(60) },
                    label = { Text("الاسم") },
                    singleLine = true,
                    modifier = Modifier.focusRequester(focusRequester).keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                for ((i, n) in nums.withIndex()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = n.phone,
                            textStyle = dirTextStyle(n.phone),
                            onValueChange = { v ->
                                nums = nums.mapIndexed { k, it -> if (k == i) it.copy(phone = v.take(20)) else it }
                            },
                            label = { Text(if (i == 0) "الرقم" else "رقم ${i + 1}") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.weight(1f).keepInViewOnFocus()
                        )
                        TextButton(onClick = {
                            nums = nums.mapIndexed { k, it -> if (k == i) it.copy(primary = true) else it.copy(primary = false) }
                        }) { Text(if (n.primary) "⭐" else "☆") }
                        if (nums.size > 1) {
                            TextButton(onClick = { nums = nums.filterIndexed { k, _ -> k != i }.let { l -> if (l.any { it.primary }) l else l.mapIndexed { k, x -> if (k == 0) x.copy(primary = true) else x } } }) {
                                Text("🗑")
                            }
                        }
                    }
                }
                if (nums.size < 4) {
                    TextButton(onClick = { nums = nums + QNumDraft("", false) }) { Text("＋ رقم تاني") }
                } else {
                    Text("أقصى ٤ أرقام للجهة الواحدة", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(4.dp))
                QCountryPicker(selectedCode = country) { country = it }
                val preview = QPhone.normalize(nums.firstOrNull()?.phone ?: "", country)
                if (preview.isNotBlank()) {
                    Text("الصيغة الدولية: $preview", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = note,
                    textStyle = dirTextStyle(note),
                    onValueChange = { note = it.take(120) },
                    label = { Text("ملاحظة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onDismiss) { Text("إلغاء") }
                    TextButton(onClick = {
                        val clean = nums.filter { it.phone.isNotBlank() }
                        val primaryIdx = nums.indexOfFirst { it.primary }.takeIf { it >= 0 } ?: nums.indexOfFirst { it.phone.isNotBlank() }
                        val built = nums.mapIndexedNotNull { idx, d ->
                            if (d.phone.isBlank()) null
                            else QPhoneNum(QPhone.normalize(d.phone, country), country, idx == primaryIdx)
                        }.take(4)
                        onConfirm(name.trim(), built, country, note.trim())
                    }) { Text(confirmLabel) }
                }
            }
        }
    }
}

/** ٥٫٣٤: إضافة جهة اتصال جديدة من ويدجت «+ جهة اتصال» — نافذة فاضية جاهزة للكتابة. */
class QuickContactWidgetActivity : ComponentActivity() {

    companion object {
        const val EXTRA_WIDGET_ID = "widget_id"
        const val EXTRA_CONTACT_ID = "contact_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.35f)
        }
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
        val contactId = intent.getStringExtra(EXTRA_CONTACT_ID) ?: ""
        val existing = if (contactId.isNotBlank()) QContactStore.find(this, contactId) else null
        val defaultCountry = existing?.country ?: QContactPrefs.defaultCountry(this)

        setContent {
            // ٥٫٣٥٫١: لو الحفظ التلقائي في جهات الاتصال مفعّل ومفيش إذن، نطلبه أول ما النافذة تفتح
            val autoPhonePerm = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(Unit) {
                if (QContactPrefs.autoSavePhone(this@QuickContactWidgetActivity) &&
                    !QPhoneAuto.canWrite(this@QuickContactWidgetActivity)
                ) {
                    runCatching { autoPhonePerm.launch(android.Manifest.permission.WRITE_CONTACTS) }
                }
            }
            MaterialTheme {
                Surface(color = Color.Transparent) {
                    QContactFormCard(
                        title = if (existing == null) "إضافة جهة اتصال جديدة" else "تعديل جهة الاتصال",
                        initialName = existing?.name ?: "",
                        initialNumbers = existing?.qNums() ?: emptyList(),
                        initialCountry = defaultCountry,
                        initialNote = existing?.note ?: "",
                        confirmLabel = "حفظ",
                        autoFocus = existing == null,
                        onDismiss = { finish() },
                        onConfirm = { name, numbers, country, note ->
                            if (name.isBlank() || numbers.isEmpty()) {
                                ToastCompat.show(this, "الاسم والرقم مطلوبين", true)
                            } else {
                                if (existing != null) {
                                    val primary = numbers.firstOrNull { it.primary } ?: numbers.first()
                                    QContactStore.update(
                                        this,
                                        existing.copy(
                                            name = name,
                                            phone = primary.phone,
                                            country = primary.country,
                                            note = note,
                                            numbers = numbers
                                        )
                                    )
                                } else {
                                    // ٥٫٣٤: بنحفظ بس — الويدجت بيفضل فاضي في وضع الإضافة وما ينربطش بجهة
                                    QContactStore.addMulti(this, name, numbers, note, country)
                                }
                                QContactsWidgets.updateAll(this)
                                ToastCompat.show(this, "تم الحفظ ✓")
                                finish()
                            }
                        }
                    )
                }
            }
        }
    }
}

/** ٥٫٣٤: شاشة ربط ويدجت «جهة اتصال» بجهة محفوظة (من زر «حط ويدجت» أو من قائمة الويدجتس). */
class QuickContactWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED, resultIntent)
            finish()
            return
        }
        setResult(RESULT_CANCELED, resultIntent)
        val directId = intent?.getStringExtra(EXTRA_CONTACT_ID)?.takeIf { it.isNotBlank() }
            ?: QWidgetBind.pendingContact(this).takeIf { it.isNotBlank() }
            ?: QWidgetBind.contactOf(this, widgetId).takeIf { it.isNotBlank() }
        val direct = QContactStore.find(this, directId ?: "")
        if (direct != null) {
            QWidgetBind.bind(this, widgetId, direct.id)
            QWidgetBind.clearPending(this)
            QContactsWidgets.updateAll(this)
            setResult(RESULT_OK, resultIntent)
            finish()
            return
        }
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    QBoundPickScreen(
                        onPicked = { c ->
                            QWidgetBind.bind(this, widgetId, c.id)
                            QWidgetBind.clearPending(this)
                            QContactsWidgets.updateAll(this)
                            setResult(RESULT_OK, resultIntent)
                            finish()
                        },
                        onCancel = {
                            QWidgetBind.clearPending(this)
                            setResult(RESULT_CANCELED, resultIntent)
                            finish()
                        }
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_CONTACT_ID = "contact_id"
    }
}

@Composable
private fun QBoundPickScreen(onPicked: (QContact) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var contacts by remember { mutableStateOf<List<QContact>>(emptyList()) }
    LaunchedEffect(Unit) {
        contacts = withContext(Dispatchers.IO) { QContactStore.load(context) }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "اختر جهة الاتصال للويدجت",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onCancel) { Text("إلغاء") }
        }
        if (contacts.isEmpty()) {
            Text(
                "لسه مفيش جهات محفوظة — ضيفها من «كل الأدوات» ← «جهات اتصال سريعة».",
                style = MaterialTheme.typography.bodySmall
            )
        }
        for (c in contacts) {
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clickable { onPicked(c) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(c.name, style = MaterialTheme.typography.bodyMedium)
                    Text(c.phone, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** اختيار جهة لخانة من خانات ويدجت ٢×٢ (مع إضافة سريعة). */
class QuickContactPickActivity : ComponentActivity() {

    companion object {
        const val EXTRA_WIDGET_ID = "widget_id"
        const val EXTRA_SLOT = "slot"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, -1)
        val slot = intent.getIntExtra(EXTRA_SLOT, 0)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    QPickSlotScreen(
                        widgetId = widgetId,
                        slot = slot,
                        onDone = { finish() }
                    )
                }
            }
        }
    }
}

@Composable
private fun QPickSlotScreen(widgetId: Int, slot: Int, onDone: () -> Unit) {
    val context = LocalContext.current
    // ٥٫٣٥٫١: طلب إذن جهات الاتصال مرة واحدة لو الحفظ التلقائي مفعّل عشان الإضافة تتحفظ في الهاتف على طول
    val autoPhonePerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (QContactPrefs.autoSavePhone(context) && !QPhoneAuto.canWrite(context)) {
            runCatching { autoPhonePerm.launch(android.Manifest.permission.WRITE_CONTACTS) }
        }
    }
    var contacts by remember { mutableStateOf<List<QContact>>(emptyList()) }
    LaunchedEffect(Unit) {
        contacts = withContext(Dispatchers.IO) { QContactStore.load(context) }
    }
    var query by remember { mutableStateOf("") }
    var addName by remember { mutableStateOf("") }
    var addPhone by remember { mutableStateOf("") }
    var addCountry by remember { mutableStateOf(QContactPrefs.defaultCountry(context)) }

    val qn = query.trim()
    val shown = if (qn.isBlank()) contacts else contacts.filter {
        ArText.matches(it.name, qn) || QPhone.digitsOnly(it.phone).contains(QPhone.digitsOnly(qn))
    }

    fun pick(c: QContact) {
        if (widgetId >= 0) QWidgetBind.bindSlot(context, widgetId, slot, c.id)
        QContactsWidgets.updateAll(context)
        onDone()
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "اختر جهة للخانة " + (slot + 1),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDone) { Text("إلغاء") }
        }
        if (QWidgetBind.slotOf(context, widgetId, slot).isNotBlank()) {
            TextButton(onClick = {
                QWidgetBind.bindSlot(context, widgetId, slot, "")
                QContactsWidgets.updateAll(context)
                onDone()
            }) { Text("مسح الخانة") }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = addName,
                textStyle = dirTextStyle(addName),
                onValueChange = { addName = it.take(60) },
                label = { Text("اسم جديد") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().weight(1f)
            )
            OutlinedTextField(
                value = addPhone,
                textStyle = dirTextStyle(addPhone),
                onValueChange = { addPhone = it.take(20) },
                label = { Text("الرقم") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.keepInViewOnFocus().weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            QCountryPicker(selectedCode = addCountry, modifier = Modifier.weight(1f)) { addCountry = it }
            TextButton(onClick = {
                val n = addName.trim()
                val p = QPhone.normalize(addPhone, addCountry)
                if (n.isBlank() || p.isBlank()) {
                    ToastCompat.show(context, "الاسم والرقم مطلوبين", true)
                } else {
                    val c = QContactStore.add(context, n, p, addCountry, "")
                    contacts = QContactStore.load(context)
                    addName = ""
                    addPhone = ""
                    pick(c)
                }
            }) { Text("إضافة وحفظ") }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = query,
            textStyle = dirTextStyle(query),
            onValueChange = { query = it },
            label = { Text("ابحث بالاسم أو الرقم") },
            singleLine = true,
            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        if (shown.isEmpty()) {
            Text("مفيش جهات محفوظة — اكتب اسم ورقم فوق وأضفها.", style = MaterialTheme.typography.bodySmall)
        }
        for (c in shown) {
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clickable { pick(c) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(c.name, style = MaterialTheme.typography.bodyMedium)
                    Text(c.phone, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** ويدجت «واتساب سريع»: رقم مؤقت مش محفوظ كجهة. */
class QuickWhatsAppActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_NOW = "open_now"
        const val EXTRA_BLANK = "blank_new_number"
        const val EXTRA_DIRECT_PHONE = "direct_phone"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ٥٫٣٤: من ويدجت الجهة المحفوظة — يفتح واتساب على الرقم على طول
        val directPhone = intent.getStringExtra(EXTRA_DIRECT_PHONE) ?: ""
        if (directPhone.isNotBlank()) {
            QContactActions.whatsapp(this, directPhone)
            finish()
            return
        }
        val blank = intent.getBooleanExtra(EXTRA_BLANK, false)
        if (intent.getBooleanExtra(EXTRA_OPEN_NOW, false) && !blank) {
            val last = QContactPrefs.lastWaPhone(this)
            if (last.isNotBlank()) {
                QContactActions.whatsapp(this, last)
                finish()
                return
            }
        }
        runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0.35f)
        }
        val startCountry = QContactPrefs.lastWaCountry(this)
        val startPhone = if (blank) "" else QContactPrefs.lastWaPhone(this)
        setContent {
            MaterialTheme {
                Surface(color = Color.Transparent) {
                    QWhatsAppCard(
                        initialPhone = startPhone,
                        initialCountry = startCountry,
                        autoFocus = blank,
                        onDismiss = { finish() },
                        onOpen = { phone, country ->
                            if (phone.isBlank()) {
                                ToastCompat.show(this, "اكتب الرقم الأول", true)
                            } else {
                                QContactPrefs.setLastWaPhone(this, phone)
                                QContactPrefs.setLastWaCountry(this, country)
                                QContactsWidgets.updateAll(this)
                                QContactActions.whatsapp(this, phone)
                                finish()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QWhatsAppCard(
    initialPhone: String,
    initialCountry: String,
    autoFocus: Boolean = false,
    onDismiss: () -> Unit,
    onOpen: (String, String) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    var phone by remember { mutableStateOf(initialPhone) }
    var country by remember { mutableStateOf(initialCountry) }
    val preview = QPhone.normalize(phone, country)

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            delay(140)
            runCatching { focusRequester.requestFocus() }
            delay(160)
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("💬 واتساب سريع", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "اكتب الرقم المحلي والبلد يتحدّد المفتاح الدولي تلقائي — الرقم مش هيتحفظ كجهة اتصال.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                QCountryPicker(selectedCode = country) { country = it }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = phone,
                    textStyle = dirTextStyle(phone),
                    onValueChange = { phone = it.take(20) },
                    label = { Text("الرقم") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.focusRequester(focusRequester).keepInViewOnFocus().fillMaxWidth()
                )
                if (preview.isNotBlank()) {
                    Text("الصيغة الدولية: $preview", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onDismiss) { Text("إلغاء") }
                    TextButton(onClick = { onOpen(QPhone.normalize(phone, country), country) }) {
                        Text("فتح واتساب")
                    }
                }
            }
        }
    }
}
