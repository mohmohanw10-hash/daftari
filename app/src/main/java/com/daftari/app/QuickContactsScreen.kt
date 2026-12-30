package com.daftari.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** منتقي البلد (قايمة منسدلة) — بيتشارك بين الأداة والويدجت. */
@Composable
fun QCountryPicker(
    selectedCode: String,
    modifier: Modifier = Modifier,
    onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    Box(modifier) {
        OutlinedButton(onClick = {
            search = ""
            open = true
        }) {
            Text(
                QCountries.label(selectedCode),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (open) {
            val q = search.trim()
            val list = if (q.isBlank()) QCountries.all else QCountries.all.filter {
                ArText.matches(it.name, q) ||
                    it.dial.contains(q) ||
                    it.code.equals(q, ignoreCase = true) ||
                    ArText.matches(it.name + " " + it.dial, q)
            }
            AlertDialog(
                onDismissRequest = { open = false },
                title = { Text("اختر البلد") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = search,
                            textStyle = dirTextStyle(search),
                            onValueChange = { search = it.take(30) },
                            label = { Text("ابحث باسم البلد أو المفتاح") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .height(340.dp)
                        ) {
                            items(list, key = { it.code }) { c ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            QCountries.flag(c.code) + "  " + c.name + "  " + c.dial,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    onClick = {
                                        open = false
                                        onPick(c.code)
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { open = false }) { Text("إغلاق") }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickContactsPane(onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var contacts by remember { mutableStateOf<List<QContact>>(emptyList()) }
    LaunchedEffect(Unit) {
        contacts = withContext(Dispatchers.IO) { QContactStore.load(context) }
    }
    // ٥٫٣٦: فولدر «جهات الاتصال الهامة جدًا» + الاختيار من جهات اتصال الهاتف
    var filter by remember { mutableStateOf("all") }
    var showPhonePicker by remember { mutableStateOf(false) }
    var phoneList by remember { mutableStateOf<List<QPhoneContacts.PhoneContact>>(emptyList()) }
    var phonePicked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var phoneQuery by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (QContactsNav.pendingVip) {
            QContactsNav.pendingVip = false
            filter = "vip"
        }
    }

    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var addName by remember { mutableStateOf("") }
    var addNums by remember { mutableStateOf(listOf(QNumDraft("", true))) }
    var addCountry by remember { mutableStateOf(QContactPrefs.defaultCountry(context)) }
    var addNote by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<QContact?>(null) }
    var longMenu by remember { mutableStateOf<QContact?>(null) }
    var deleting by remember { mutableStateOf<QContact?>(null) }
    var explainCall by remember { mutableStateOf(false) }
    var pendingCallPhone by remember { mutableStateOf("") }

    val callPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val p = pendingCallPhone
        pendingCallPhone = ""
        if (p.isNotBlank()) {
            if (granted) {
                QContactActions.startCall(context, p)
            } else {
                ToastCompat.show(context, "من غير إذن الاتصال — فتحت لوحة الاتصال والرقم جاهز", true)
                QContactActions.dial(context, p)
            }
        }
    }

    val readContactsPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scope.launch {
                phoneList = withContext(Dispatchers.IO) { QPhoneContacts.load(context) }
                phonePicked = emptySet()
                phoneQuery = ""
                showPhonePicker = true
                if (phoneList.isEmpty()) ToastCompat.show(context, "مفيش جهات اتصال على الهاتف", true)
            }
        } else {
            ToastCompat.show(context, "من غير إذن جهات الاتصال مش هقدر أقرأ أرقام الموبايل", true)
        }
    }

    fun openPhonePicker() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.READ_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            scope.launch {
                phoneList = withContext(Dispatchers.IO) { QPhoneContacts.load(context) }
                phonePicked = emptySet()
                phoneQuery = ""
                showPhonePicker = true
                if (phoneList.isEmpty()) ToastCompat.show(context, "مفيش جهات اتصال على الهاتف", true)
            }
        } else {
            readContactsPerm.launch(android.Manifest.permission.READ_CONTACTS)
        }
    }

    fun addPickedFromPhone() {
        val chosen = phoneList.filter { phonePicked.contains(it.key) }
        if (chosen.isEmpty()) return
        val existing = QContactStore.load(context).flatMap { c -> c.qNums().map { QPhone.digitsOnly(it.phone) } }.toSet()
        val defCountry = QContactPrefs.defaultCountry(context)
        val fresh = ArrayList<QContact>()
        val seen = HashSet<String>()
        val grouped = LinkedHashMap<String, ArrayList<String>>()
        for (p in chosen) {
            val norm = QPhone.normalize(p.phone, defCountry)
            val digs = QPhone.digitsOnly(norm)
            if (digs.length < 5) continue
            if (existing.contains(digs) || !seen.add(digs)) continue
            val nm = p.name.trim().ifBlank { norm }
            grouped.getOrPut(nm) { ArrayList() }.add(norm)
        }
        for ((nm, list) in grouped) {
            val nums = list.take(4).mapIndexed { i, ph -> QPhoneNum(ph, defCountry, i == 0) }
            fresh.add(
                QContact(
                    id = QContactStore.newId(),
                    name = nm,
                    phone = nums[0].phone,
                    country = defCountry,
                    updated = System.currentTimeMillis(),
                    numbers = nums
                )
            )
            // لو الاسم له أكتر من ٤ أرقام، الزيادة تتحفظ في جهة تانية بنفس الاسم
            if (list.size > 4) {
                val rest = list.drop(4).take(4).mapIndexed { i, ph -> QPhoneNum(ph, defCountry, i == 0) }
                fresh.add(
                    QContact(
                        id = QContactStore.newId(),
                        name = nm,
                        phone = rest[0].phone,
                        country = defCountry,
                        updated = System.currentTimeMillis(),
                        numbers = rest
                    )
                )
            }
        }
        scope.launch {
            withContext(Dispatchers.IO) { QContactStore.addAll(context, fresh) }
            contacts = QContactStore.load(context)
            showPhonePicker = false
            phonePicked = emptySet()
            ToastCompat.show(context, if (fresh.isEmpty()) "كلهم موجودين عندك بالفعل" else "اتضاف ${fresh.size} جهة ✓")
        }
    }

    var pendingSaveContact by remember { mutableStateOf<QContact?>(null) }
    val saveContactPerm = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val cc = pendingSaveContact
        pendingSaveContact = null
        if (cc != null) {
            if (granted) {
                val ok = V535.saveToPhoneContacts(context, cc.name, cc.phone)
                ToastCompat.show(
                    context,
                    if (ok) "اتحفظت في جهات اتصال الهاتف ✓" else "مقدرتش أحفظ في جهات الاتصال",
                    !ok
                )
            } else {
                V535.openInsertContact(context, cc.name, cc.phone)
            }
        }
    }

    fun saveToPhone(c: QContact) {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.WRITE_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            val ok = V535.saveToPhoneContacts(context, c.name, c.phone)
            ToastCompat.show(
                context,
                if (ok) "اتحفظت في جهات اتصال الهاتف ✓" else "مقدرتش أحفظ في جهات الاتصال",
                !ok
            )
        } else {
            pendingSaveContact = c
            saveContactPerm.launch(android.Manifest.permission.WRITE_CONTACTS)
        }
    }

    fun callNow(phone: String) {
        if (QContactActions.hasCallPermission(context)) {
            QContactActions.startCall(context, phone)
        } else {
            pendingCallPhone = phone
            explainCall = true
        }
    }

    fun reload() {
        contacts = QContactStore.load(context)
    }

    fun quickAdd() {
        val n = addName.trim()
        val built = addNums.mapIndexedNotNull { idx, d ->
            if (d.phone.isBlank()) null
            else QPhoneNum(QPhone.normalize(d.phone, addCountry), addCountry, d.primary)
        }.take(4)
        val primary = built.firstOrNull { it.primary } ?: built.firstOrNull()
        if (n.isEmpty() || primary == null) {
            ToastCompat.show(context, "الاسم والرقم مطلوبين", true)
            return
        }
        val added = QContactStore.addMulti(context, n, built, addNote, addCountry)
        reload()
        addName = ""
        addNums = listOf(QNumDraft("", true))
        addNote = ""
        addCountry = QContactPrefs.defaultCountry(context)
        showAdd = false
        ToastCompat.show(context, "تم الحفظ ✓")
        // ٥٫٣٥٫١: لو الحفظ التلقائي في جهات اتصال الهاتف مفعّل ومفيش إذن لسه، نطلبه على طول ونحفظ الجهة
        if (QContactPrefs.autoSavePhone(context) && !QPhoneAuto.canWrite(context)) {
            pendingSaveContact = added
            saveContactPerm.launch(android.Manifest.permission.WRITE_CONTACTS)
        }
    }

    val qn = query.trim()
    val qdig = QPhone.digitsOnly(qn)
    val baseList = remember(contacts, filter) {
        if (filter == "vip") contacts.filter { it.vip } else contacts
    }
    val shown = remember(baseList, query) {
        if (qn.isBlank()) baseList
        else baseList.filter { c ->
            ArText.matches(c.name, qn) ||
                ArText.matches(c.phone, qn) ||
                (qdig.length >= 2 && QPhone.digitsOnly(c.phone).contains(qdig)) ||
                (qdig.length >= 2 && QPhone.digitsOnly(c.name).contains(qdig))
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClose) { Text("◀ كل الأدوات") }
                Text(
                    "جهات اتصال سريعة",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { showAdd = !showAdd },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (showAdd) "إلغاء الإضافة" else "➕ ضيف جهة اتصال")
                }
                OutlinedButton(
                    onClick = { openPhonePicker() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("📥 من جهات الهاتف")
                }
            }
        }

        if (showAdd) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = addName,
                                textStyle = dirTextStyle(addName),
                                onValueChange = { addName = it.take(60) },
                                label = { Text("الاسم") },
                                singleLine = true,
                                modifier = Modifier.keepInViewOnFocus().weight(1f)
                            )
                        }
                        for ((i, n) in addNums.withIndex()) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedTextField(
                                    value = n.phone,
                                    textStyle = dirTextStyle(n.phone),
                                    onValueChange = { v ->
                                        addNums = addNums.mapIndexed { k, it -> if (k == i) it.copy(phone = v.take(20)) else it }
                                    },
                                    label = { Text(if (i == 0) "الرقم" else "رقم ${i + 1}") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier.keepInViewOnFocus().weight(1f)
                                )
                                TextButton(onClick = {
                                    addNums = addNums.mapIndexed { k, it -> if (k == i) it.copy(primary = true) else it.copy(primary = false) }
                                }) { Text(if (n.primary) "⭐ مميز" else "☆") }
                                if (addNums.size > 1) {
                                    TextButton(onClick = {
                                        addNums = addNums.filterIndexed { k, _ -> k != i }.let { l ->
                                            if (l.any { it.primary }) l else l.mapIndexed { k, x -> if (k == 0) x.copy(primary = true) else x }
                                        }
                                    }) { Text("🗑") }
                                }
                            }
                        }
                        if (addNums.size < 4) {
                            TextButton(onClick = { addNums = addNums + QNumDraft("", false) }) { Text("＋ رقم تاني") }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QCountryPicker(
                                selectedCode = addCountry,
                                modifier = Modifier.weight(1f)
                            ) { addCountry = it }
                            TextButton(onClick = { quickAdd() }) { Text("حفظ") }
                        }
                        val preview = QPhone.normalize(addNums.firstOrNull { it.primary }?.phone ?: addNums.firstOrNull()?.phone ?: "", addCountry)
                        if (preview.isNotBlank()) {
                            Text(
                                "الرقم المميز هيتحفظ بالصيغة الدولية: $preview",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        OutlinedTextField(
                            value = addNote,
                            textStyle = dirTextStyle(addNote),
                            onValueChange = { addNote = it.take(120) },
                            label = { Text("ملاحظة (اختياري)") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                textStyle = dirTextStyle(query),
                onValueChange = { query = it },
                label = { Text("ابحث بالاسم أو الرقم") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
            )
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.FilterChip(
                    selected = filter == "all",
                    onClick = { filter = "all" },
                    label = { Text("الكل (${contacts.size})") }
                )
                androidx.compose.material3.FilterChip(
                    selected = filter == "vip",
                    onClick = { filter = "vip" },
                    label = { Text("⭐ الهام جدًا (${contacts.count { it.vip }})") }
                )
                TextButton(onClick = { QContactsWidgets.requestPinVip(context) }) {
                    Text("ثبّت ويدجت الهامين")
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                Text(
                    if (contacts.isEmpty())
                        "لسه مفيش جهات — دوس «➕ ضيف جهة اتصال» أو «📥 من جهات الهاتف»، أو اكتب الاسم والرقم (الرقم المحلي بيتحوّل تلقائي للصيغة الدولية)."
                    else if (filter == "vip" && query.isBlank())
                        "مفيش جهات في «الهام جدًا» لسه — دوس ☆ على أي جهة تتحط هنا."
                    else "مفيش جهة بالاسم أو الرقم ده.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }
        }

        items(shown, key = { it.id }) { c ->
            val nums = c.qNums()
            Card(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { QContactActions.whatsapp(context, c.qMainPhone()) },
                        onLongClick = { longMenu = c }
                    ),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        c.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    for (n in nums) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                (if (n.primary) "⭐ " else "• ") + n.phone,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { callNow(n.phone) },
                                modifier = Modifier.height(38.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("📞", fontSize = 14.sp) }
                            TextButton(
                                onClick = { QContactActions.whatsapp(context, n.phone) },
                                modifier = Modifier.height(38.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("💬", fontSize = 14.sp) }
                        }
                    }
                    if (c.note.isNotBlank()) {
                        Text(
                            c.note,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                QContactStore.setVip(context, c.id, !c.vip)
                                reload()
                                ToastCompat.show(
                                    context,
                                    if (!c.vip) "اتحطت في «الهام جدًا» ⭐" else "اتشالت من «الهام جدًا»"
                                )
                            },
                            modifier = Modifier.height(44.dp)
                        ) { Text(if (c.vip) "⭐" else "☆") }
                        TextButton(
                            onClick = { editing = c },
                            modifier = Modifier.height(44.dp)
                        ) { Text("✏️") }
                        TextButton(
                            onClick = { deleting = c },
                            modifier = Modifier.height(44.dp)
                        ) { Text("🗑") }
                        TextButton(
                            onClick = { QContactsWidgets.requestPin(context, c) },
                            modifier = Modifier.height(44.dp)
                        ) { Text("حط ويدجت") }
                        TextButton(
                            onClick = { saveToPhone(c) },
                            modifier = Modifier.height(44.dp)
                        ) { Text("📱 حفظ على الهاتف") }
                    }
                }
            }
        }

        item {
            Text(
                "دوسة على أي جهة تفتح واتساب على رقمها على طول. ولكل جهة: «📞 اتصال» (بيطلب إذن الاتصال أول مرة، ولو رفضت يفتح لوحة الاتصال والرقم جاهز)، «💬 واتساب»، «✏️» تعديل، «🗑» حذف، و«حط ويدجت» يثبّت ويدجت على الشاشة الرئيسية باسم الجهة ورقمها وفيها زرا اتصال وواتساب. " +
                    "الويدجتس التانية من الشاشة الرئيسية ← ويدجتس ← دفتري: «إضافة جهة اتصال جديدة» (يفضل فاضي دايمًا — كل دوسة تفتح نافذة إضافة جديدة)، «٤ جهات اتصال» (٢×٢)، و«واتساب سريع» (رقم جديد كل مرة من غير حفظ).",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
            )
        }
    }

    val del = deleting
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف جهة الاتصال") },
            text = { Text("تحذف «${del.name}» (${del.qNums().joinToString(" • ") { it.phone }}) من القائمة؟") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { QContactStore.delete(context, del.id) }
                        reload()
                        deleting = null
                        ToastCompat.show(context, "اتحذفت: " + del.name)
                    }
                }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("إلغاء") }
            }
        )
    }

    if (explainCall) {
        AlertDialog(
            onDismissRequest = {
                explainCall = false
                pendingCallPhone = ""
            },
            title = { Text("إذن الاتصال") },
            text = {
                Text(
                    "عشان المكالمة تبدأ على طول من غير ما تفتح لوحة الاتصال، دفتري محتاج إذن «الاتصال». " +
                        "لو رفضت هيفتح لوحة الاتصال والرقم جاهز تدوس اتصال."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explainCall = false
                    callPerm.launch(android.Manifest.permission.CALL_PHONE)
                }) { Text("سماح") }
            },
            dismissButton = {
                TextButton(onClick = {
                    explainCall = false
                    val p = pendingCallPhone
                    pendingCallPhone = ""
                    if (p.isNotBlank()) QContactActions.dial(context, p)
                }) { Text("فتح لوحة الاتصال") }
            }
        )
    }

    if (showPhonePicker) {
        val pq = phoneQuery.trim()
        val pqd = QPhone.digitsOnly(pq)
        val phoneShown = if (pq.isBlank()) phoneList else phoneList.filter {
            ArText.matches(it.name, pq) || (pqd.length >= 2 && QPhone.digitsOnly(it.phone).contains(pqd))
        }
        val counts = QPhoneContacts.accountCounts(phoneList)
        AlertDialog(
            onDismissRequest = { showPhonePicker = false },
            title = { Text("جهات اتصال الهاتف (${phoneList.size})") },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "كل الحسابات: " + counts.joinToString(" • ") { "${it.first} (${it.second})" },
                        style = MaterialTheme.typography.labelSmall
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = phoneQuery,
                        textStyle = dirTextStyle(phoneQuery),
                        onValueChange = { phoneQuery = it },
                        label = { Text("ابحث بالاسم أو الرقم") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.fillMaxWidth().height(340.dp)) {
                        items(phoneShown, key = { it.key }) { pc ->
                            val on = phonePicked.contains(pc.key)
                            TextButton(
                                onClick = {
                                    phonePicked = if (on) phonePicked - pc.key else phonePicked + pc.key
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (on) "☑" else "☐", fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.fillMaxWidth()) {
                                    Text(
                                        pc.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        pc.phone + " • " + pc.account,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addPickedFromPhone() }) {
                    Text("أضف المحددين (${phonePicked.size})")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { phonePicked = phoneShown.map { it.key }.toSet() }) {
                        Text("حدّد الكل")
                    }
                    TextButton(onClick = { showPhonePicker = false }) { Text("إلغاء") }
                }
            }
        )
    }

    val lm = longMenu
    if (lm != null) {
        AlertDialog(
            onDismissRequest = { longMenu = null },
            title = { Text(lm.name) },
            text = {
                Column {
                    TextButton(onClick = {
                        longMenu = null
                        editing = lm
                    }, modifier = Modifier.fillMaxWidth()) { Text("✏️ تعديل / ＋ ضيف رقم") }
                    TextButton(onClick = {
                        longMenu = null
                        scope.launch {
                            withContext(Dispatchers.IO) { QContactStore.setVip(context, lm.id, !lm.vip) }
                            reload()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (lm.vip) "☆ شيل من الهام جدًا" else "⭐ حط في الهام جدًا") }
                    TextButton(onClick = {
                        longMenu = null
                        saveToPhone(lm)
                    }, modifier = Modifier.fillMaxWidth()) { Text("📱 حفظ على الهاتف") }
                }
            },
            confirmButton = { TextButton(onClick = { longMenu = null }) { Text("إغلاق") } }
        )
    }

    val edit = editing
    if (edit != null) {
        QContactEditDialog(
            c = edit,
            onDismiss = { editing = null },
            onSave = { updated ->
                scope.launch {
                    withContext(Dispatchers.IO) { QContactStore.update(context, updated) }
                    reload()
                    editing = null
                    ToastCompat.show(context, "اتعدّلت: " + updated.name)
                }
            },
            onDelete = {
                scope.launch {
                    withContext(Dispatchers.IO) { QContactStore.delete(context, edit.id) }
                    reload()
                    editing = null
                    ToastCompat.show(context, "اتحذفت: " + edit.name)
                }
            },
            onShare = { QContactActions.share(context, edit) }
        )
    }
}

@Composable
private fun QContactEditDialog(
    c: QContact,
    onDismiss: () -> Unit,
    onSave: (QContact) -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit
) {
    val context = LocalContext.current
    var name by remember(c.id) { mutableStateOf(c.name) }
    var nums by remember(c.id) {
        mutableStateOf(
            c.qNums().ifEmpty { listOf(QPhoneNum("", c.country, true)) }
                .map { QNumDraft(it.phone, it.primary) }
        )
    }
    var country by remember(c.id) { mutableStateOf(c.country) }
    var note by remember(c.id) { mutableStateOf(c.note) }
    val preview = QPhone.normalize(nums.firstOrNull { it.primary }?.phone ?: nums.firstOrNull()?.phone ?: "", country)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل جهة الاتصال") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    textStyle = dirTextStyle(name),
                    onValueChange = { name = it.take(60) },
                    label = { Text("الاسم") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                for ((i, n) in nums.withIndex()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                            TextButton(onClick = {
                                nums = nums.filterIndexed { k, _ -> k != i }.let { l ->
                                    if (l.any { it.primary }) l else l.mapIndexed { k, x -> if (k == 0) x.copy(primary = true) else x }
                                }
                            }) { Text("🗑") }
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
                if (preview.isNotBlank()) {
                    Text(
                        "الرقم المميز: $preview",
                        style = MaterialTheme.typography.labelSmall
                    )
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
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onShare) { Text("مشاركة") }
                    TextButton(onClick = onDelete) { Text("حذف") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                val primaryIdx = nums.indexOfFirst { it.primary }.takeIf { it >= 0 } ?: nums.indexOfFirst { it.phone.isNotBlank() }
                val built = nums.mapIndexedNotNull { idx, d ->
                    if (d.phone.isBlank()) null
                    else QPhoneNum(QPhone.normalize(d.phone, country), country, idx == primaryIdx)
                }.take(4)
                if (n.isEmpty() || built.isEmpty()) {
                    ToastCompat.show(context, "الاسم والرقم مطلوبين", true)
                } else {
                    val primary = built.firstOrNull { it.primary } ?: built.first()
                    onSave(
                        c.copy(
                            name = n,
                            phone = primary.phone,
                            country = primary.country,
                            note = note.trim(),
                            numbers = built
                        )
                    )
                }
            }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
