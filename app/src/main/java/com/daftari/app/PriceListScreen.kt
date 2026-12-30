package com.daftari.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PRICE_SORTS = listOf(
    "cheap" to "الأرخص",
    "expensive" to "الأغلى",
    "alpha" to "أبجدي",
    "recent" to "الأحدث تحديثًا",
    "profit" to "أعلى ربح"
)

private fun sortLabel(key: String): String =
    PRICE_SORTS.firstOrNull { it.first == key }?.second ?: "الأحدث تحديثًا"

private fun priceNumOnly(s: String): String =
    s.filter { it.isDigit() || it == '.' }.take(12)

@Composable
fun PriceListPane(onClose: () -> Unit) {

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var lists by remember { mutableStateOf<List<PriceListData>>(emptyList()) }
    LaunchedEffect(Unit) {
        lists = withContext(Dispatchers.IO) { PriceStore.load(context) }
    }

    var listFilter by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(PricePrefs.defaultSort(context)) }
    var categoryFilter by remember { mutableStateOf("") }
    var profitOnly by remember { mutableStateOf(false) }
    var cardView by remember { mutableStateOf(PricePrefs.cardView(context)) }
    val font = PricePrefs.fontSize(context)
    val cur = PricePrefs.currency(context)
    val stepA = PricePrefs.stepA(context)
    val stepB = PricePrefs.stepB(context)
    val showUnit = PricePrefs.showUnit(context)
    val showCat = PricePrefs.showCategory(context)
    val showNote = PricePrefs.showNote(context)
    val showBuy = PricePrefs.showBuy(context)

    var addName by remember { mutableStateOf("") }
    var addSell by remember { mutableStateOf("") }
    var addBuy by remember { mutableStateOf("") }
    var addUnit by remember { mutableStateOf(PricePrefs.defaultUnit(context)) }
    var addCat by remember { mutableStateOf("") }
    var addNote by remember { mutableStateOf("") }
    var showMore by remember { mutableStateOf(false) }

    var editing by remember { mutableStateOf<Pair<String, PriceItem>?>(null) }
    var showLists by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleteTarget by remember { mutableStateOf<PriceListData?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val target = listFilter.ifBlank { lists.firstOrNull()?.id ?: "default" }
            scope.launch {
                val n = withContext(Dispatchers.IO) { PriceShare.importCsv(context, uri, target) }
                lists = withContext(Dispatchers.IO) { PriceStore.load(context) }
                ToastCompat.show(
                    context,
                    if (n > 0) "اتضاف $n صنف" else "مفيش أصناف تتعرف في الملف",
                    n == 0
                )
            }
        }
    }

    val allFlat = remember(lists) {
        lists.flatMap { l -> l.items.map { PriceFlat(l.id, l.name, it) } }
    }
    val cats = remember(lists) { PriceStore.categories(lists) }
    val qObj = remember(query) { PriceSearch.parse(query) }

    val shown = remember(lists, listFilter, query, sort, categoryFilter, profitOnly) {
        var f = allFlat
        if (listFilter.isNotBlank()) f = f.filter { it.listId == listFilter }
        if (qObj.text.isNotBlank() || qObj.exact != null || qObj.min != null) {
            f = f.filter { PriceSearch.matches(qObj, it.item, it.listName) }
        }
        if (categoryFilter.isNotBlank()) f = f.filter { it.item.category.trim() == categoryFilter }
        if (profitOnly) f = f.filter { it.item.hasProfit }
        when (sort) {
            "cheap" -> f.sortedBy { it.item.sell }
            "expensive" -> f.sortedByDescending { it.item.sell }
            "alpha" -> f.sortedBy { ArText.norm(it.item.name) }
            "profit" -> f.sortedWith(
                compareByDescending<PriceFlat> { it.item.margin ?: Double.NEGATIVE_INFINITY }
                    .thenByDescending { it.item.marginPct ?: Double.NEGATIVE_INFINITY }
            )
            else -> f.sortedByDescending { it.item.updated }
        }
    }

    val targetList = PriceStore.findList(lists, listFilter) ?: lists.firstOrNull()
    val targetId = targetList?.id ?: "default"
    val exportTitle = if (listFilter.isNotBlank()) (targetList?.name ?: "قائمتي") else "كل القوائم"

    fun quickAdd() {
        val n = addName.trim()
        val p = addSell.trim().toDoubleOrNull()
        if (n.isEmpty() || p == null) {
            ToastCompat.show(context, "الاسم والسعر مطلوبين", true)
            return
        }
        val item = PriceItem(
            id = PriceStore.newId("i"),
            name = n,
            sell = p,
            buy = addBuy.trim().toDoubleOrNull(),
            unit = addUnit.trim(),
            category = addCat.trim(),
            note = addNote.trim(),
            updated = System.currentTimeMillis()
        )
        lists = PriceStore.addItem(context, targetId, item)
        addName = ""
        addSell = ""
        addBuy = ""
        addNote = ""
        addUnit = PricePrefs.defaultUnit(context)
        addCat = ""
        ToastCompat.show(context, "اتضاف: $n")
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
                    "قائمة أسعار",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { showLists = true }) { Text("📚 القوائم") }
            }
        }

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
                            label = { Text("الصنف") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().weight(1f)
                        )
                        OutlinedTextField(
                            value = addSell,
                            textStyle = dirTextStyle(addSell),
                            onValueChange = { addSell = priceNumOnly(it) },
                            label = { Text("السعر") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.keepInViewOnFocus().width(100.dp)
                        )
                        TextButton(onClick = { quickAdd() }) { Text("حفظ") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { showMore = !showMore }) {
                            Text(if (showMore) "إخفاء الخيارات ▴" else "خيارات إضافية ▾")
                        }
                        Text(
                            "الإضافة في: " + (targetList?.name ?: "قائمتي"),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (showMore) {
                        OutlinedTextField(
                            value = addBuy,
                            textStyle = dirTextStyle(addBuy),
                            onValueChange = { addBuy = priceNumOnly(it) },
                            label = { Text("سعر الشراء (اختياري — يحسب الربح)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = addUnit,
                                textStyle = dirTextStyle(addUnit),
                                onValueChange = { addUnit = it.take(16) },
                                label = { Text("الوحدة") },
                                singleLine = true,
                                modifier = Modifier.keepInViewOnFocus().weight(1f)
                            )
                            OutlinedTextField(
                                value = addCat,
                                textStyle = dirTextStyle(addCat),
                                onValueChange = { addCat = it.take(24) },
                                label = { Text("التصنيف") },
                                singleLine = true,
                                modifier = Modifier.keepInViewOnFocus().weight(1f)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = addNote,
                            textStyle = dirTextStyle(addNote),
                            onValueChange = { addNote = it.take(80) },
                            label = { Text("ملاحظة") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = listFilter.isBlank(),
                    onClick = { listFilter = "" },
                    label = { Text("كل القوائم", style = MaterialTheme.typography.labelSmall) }
                )
                for (l in lists) {
                    FilterChip(
                        selected = listFilter == l.id,
                        onClick = { listFilter = l.id },
                        label = { Text(l.name + " (" + l.items.size + ")", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                textStyle = dirTextStyle(query),
                onValueChange = { query = it },
                label = { Text("ابحث بالاسم أو بالسعر — مثال: 20-40 أو من 20 إلى 40") },
                singleLine = true,
                modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
            )
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for ((key, label) in PRICE_SORTS) {
                    FilterChip(
                        selected = sort == key,
                        onClick = { sort = key },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = categoryFilter.isBlank(),
                    onClick = { categoryFilter = "" },
                    label = { Text("كل التصنيفات", style = MaterialTheme.typography.labelSmall) }
                )
                for (c in cats) {
                    FilterChip(
                        selected = categoryFilter == c,
                        onClick = { categoryFilter = c },
                        label = { Text(c, style = MaterialTheme.typography.labelSmall) }
                    )
                }
                FilterChip(
                    selected = profitOnly,
                    onClick = { profitOnly = !profitOnly },
                    label = { Text("فيه ربح", style = MaterialTheme.typography.labelSmall) }
                )
                FilterChip(
                    selected = cardView,
                    onClick = {
                        cardView = !cardView
                        PricePrefs.setCardView(context, cardView)
                    },
                    label = { Text(if (cardView) "عرض: كروت" else "عرض: جدول", style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    PriceShare.shareText(context, exportTitle, shown.map { it.item })
                }) { Text("📤 نص") }
                TextButton(onClick = {
                    PriceShare.shareImage(context, exportTitle, shown.map { it.item })
                }) { Text("🖼 صورة") }
                TextButton(onClick = {
                    PriceShare.shareXlsx(context, exportTitle, shown.map { it.item })
                }) { Text("📊 Excel") }
                TextButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("📥 استيراد") }
            }
        }

        item {
            Text(
                shown.size.toString() + " صنف" + (if (shown.size != allFlat.size) " (من " + allFlat.size + ")" else ""),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (!cardView) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("الصنف", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1.4f))
                    Text("السعر", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(0.8f))
                    Text("الربح", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(0.8f))
                }
            }
        }

        if (shown.isEmpty()) {
            item {
                Text(
                    if (allFlat.isEmpty()) "مفيش أصناف لسه — اكتب اسم وسعر فوق واضغط حفظ."
                    else "مفيش نتايج للبحث أو الفلتر ده.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        items(shown, key = { it.listId + "_" + it.item.id }) { flat ->
            if (cardView) {
                PriceCardRow(
                    ctx = context,
                    flat = flat,
                    font = font,
                    currency = cur,
                    showUnit = showUnit,
                    showCat = showCat,
                    showNote = showNote,
                    showBuy = showBuy,
                    showList = listFilter.isBlank(),
                    onClick = { editing = flat.listId to flat.item }
                )
            } else {
                PriceTableRow(
                    ctx = context,
                    flat = flat,
                    font = font,
                    currency = cur,
                    showBuy = showBuy,
                    onClick = { editing = flat.listId to flat.item }
                )
            }
        }
    }

    // ---------------------------------------------------- تعديل صنف
    val ed = editing
    if (ed != null) {
        val edListId = ed.first
        val edItem = ed.second
        var eName by remember(edItem.id) { mutableStateOf(edItem.name) }
        var eSell by remember(edItem.id) { mutableStateOf(num(edItem.sell, 2)) }
        var eBuy by remember(edItem.id) { mutableStateOf(edItem.buy?.let { num(it, 2) } ?: "") }
        var eUnit by remember(edItem.id) { mutableStateOf(edItem.unit) }
        var eCat by remember(edItem.id) { mutableStateOf(edItem.category) }
        var eNote by remember(edItem.id) { mutableStateOf(edItem.note) }
        var eAlert by remember(edItem.id) { mutableStateOf(edItem.alertAbove?.let { num(it, 2) } ?: "") }

        fun applySell(newVal: Double) {
            val curEd = editing ?: return
            val nv = if (newVal < 0.0) 0.0 else newVal
            val updated = PriceStore.changePrice(context, curEd.first, curEd.second, nv)
            lists = PriceStore.load(context)
            editing = curEd.first to updated
            eSell = num(nv, 2)
        }

        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("تعديل الصنف") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = eName,
                        textStyle = dirTextStyle(eName),
                        onValueChange = { eName = it.take(60) },
                        label = { Text("الاسم") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = eSell,
                        textStyle = dirTextStyle(eSell),
                        onValueChange = { eSell = priceNumOnly(it) },
                        label = { Text("سعر البيع (" + cur + ")") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = { applySell((editing?.second?.sell ?: 0.0) + stepA) }) {
                            Text("+" + num(stepA, 2))
                        }
                        TextButton(onClick = { applySell((editing?.second?.sell ?: 0.0) + stepB) }) {
                            Text("+" + num(stepB, 2))
                        }
                        TextButton(onClick = { applySell((editing?.second?.sell ?: 0.0) - 1.0) }) {
                            Text("− 1")
                        }
                        TextButton(onClick = { applySell(0.0) }) { Text("صفر") }
                    }
                    OutlinedTextField(
                        value = eBuy,
                        textStyle = dirTextStyle(eBuy),
                        onValueChange = { eBuy = priceNumOnly(it) },
                        label = { Text("سعر الشراء (اختياري)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    val liveSell = eSell.toDoubleOrNull()
                    val liveBuy = eBuy.trim().toDoubleOrNull()
                    if (liveSell != null && liveBuy != null && liveBuy > 0.0) {
                        val m = liveSell - liveBuy
                        val pct = m / liveBuy * 100.0
                        Text(
                            "الربح: " + num(m, 2) + " " + cur + " (" + num(pct, 1) + "٪)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = eUnit,
                            textStyle = dirTextStyle(eUnit),
                            onValueChange = { eUnit = it.take(16) },
                            label = { Text("الوحدة") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().weight(1f)
                        )
                        OutlinedTextField(
                            value = eCat,
                            textStyle = dirTextStyle(eCat),
                            onValueChange = { eCat = it.take(24) },
                            label = { Text("التصنيف") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().weight(1f)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = eNote,
                        textStyle = dirTextStyle(eNote),
                        onValueChange = { eNote = it.take(80) },
                        label = { Text("ملاحظة") },
                        singleLine = true,
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = eAlert,
                        textStyle = dirTextStyle(eAlert),
                        onValueChange = { eAlert = priceNumOnly(it) },
                        label = { Text("نبيهني لو السعر زاد عن (اختياري)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "سجل الأسعار (" + edItem.history.size + ")",
                        style = MaterialTheme.typography.labelMedium
                    )
                    if (edItem.history.isEmpty()) {
                        Text("لسه مفيش تغييرات على السعر", style = MaterialTheme.typography.labelSmall)
                    } else {
                        for (h in edItem.history.reversed().take(20)) {
                            Text(
                                "من " + num(h.old, 2) + " إلى " + num(h.new, 2) + " — " + Tools.stamp(h.at),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = {
                        lists = PriceStore.deleteItem(context, edListId, edItem.id)
                        editing = null
                        ToastCompat.show(context, "اتمسح الصنف")
                    }) { Text("🗑 حذف الصنف", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = eName.trim()
                    val newSell = eSell.trim().toDoubleOrNull()
                    if (n.isEmpty() || newSell == null) {
                        ToastCompat.show(context, "الاسم والسعر مطلوبين", true)
                        return@TextButton
                    }
                    val curEd = editing
                    if (curEd != null) {
                        var base = curEd.second
                        if (newSell != base.sell) {
                            base = PriceStore.changePrice(context, curEd.first, base, newSell)
                        }
                        val full = base.copy(
                            name = n,
                            buy = eBuy.trim().toDoubleOrNull(),
                            unit = eUnit.trim(),
                            category = eCat.trim(),
                            note = eNote.trim(),
                            alertAbove = eAlert.trim().toDoubleOrNull(),
                            updated = System.currentTimeMillis()
                        )
                        lists = PriceStore.updateItem(context, curEd.first, full)
                    }
                    editing = null
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text("إلغاء") }
            }
        )
    }

    // ---------------------------------------------------- إدارة القوائم
    if (showLists) {
        AlertDialog(
            onDismissRequest = { showLists = false },
            title = { Text("القوائم") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = newListName,
                            textStyle = dirTextStyle(newListName),
                            onValueChange = { newListName = it.take(30) },
                            label = { Text("قائمة جديدة") },
                            singleLine = true,
                            modifier = Modifier.keepInViewOnFocus().weight(1f)
                        )
                        TextButton(onClick = {
                            val n = newListName.trim()
                            if (n.isEmpty()) {
                                ToastCompat.show(context, "اكتب اسم القائمة", true)
                                return@TextButton
                            }
                            lists = PriceStore.addList(context, n)
                            newListName = ""
                            ToastCompat.show(context, "اتعملت قائمة: $n")
                        }) { Text("إضافة") }
                    }
                    Spacer(Modifier.height(6.dp))
                    for (l in lists) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            TextButton(onClick = {
                                listFilter = l.id
                                showLists = false
                            }) {
                                Text(
                                    "📚 " + l.name + " (" + l.items.size + ")",
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                TextButton(onClick = { renameTarget = l.id to l.name }) {
                                    Text("✏ إعادة تسمية", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = {
                                    lists = PriceStore.duplicateList(context, l.id)
                                    ToastCompat.show(context, "اتعملت نسخة من " + l.name)
                                }) {
                                    Text("⧉ نسخة", style = MaterialTheme.typography.labelSmall)
                                }
                                if (lists.size > 1) {
                                    TextButton(onClick = { deleteTarget = l }) {
                                        Text(
                                            "🗑 حذف",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLists = false }) { Text("إغلاق") }
            }
        )
    }

    val rn = renameTarget
    if (rn != null) {
        var rnText by remember(rn.first) { mutableStateOf(rn.second) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("إعادة تسمية القائمة") },
            text = {
                OutlinedTextField(
                    value = rnText,
                    textStyle = dirTextStyle(rnText),
                    onValueChange = { rnText = it.take(30) },
                    label = { Text("الاسم") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    lists = PriceStore.renameList(context, rn.first, rnText)
                    renameTarget = null
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("إلغاء") }
            }
        )
    }

    val del = deleteTarget
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف القائمة") },
            text = { Text("هتمسح «" + del.name + "» وكل الأصناف اللي فيها (" + del.items.size + " صنف). مش هينفع نرجّعها.") },
            confirmButton = {
                TextButton(onClick = {
                    lists = PriceStore.deleteList(context, del.id)
                    if (listFilter == del.id) listFilter = ""
                    deleteTarget = null
                    ToastCompat.show(context, "اتمسحت القائمة")
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun PriceCardRow(
    ctx: android.content.Context,
    flat: PriceFlat,
    font: Float,
    currency: String,
    showUnit: Boolean,
    showCat: Boolean,
    showNote: Boolean,
    showBuy: Boolean,
    showList: Boolean,
    onClick: () -> Unit
) {
    val it = flat.item
    Card(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    it.name,
                    fontSize = (font + 1f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    num(it.sell, 2) + " " + currency,
                    fontSize = (font + 2f).sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if ((showUnit && it.unit.isNotBlank()) || (showCat && it.category.isNotBlank())) {
                Row(
                    Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showCat && it.category.isNotBlank()) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(
                                    Color(PricePrefs.colorOf(ctx, it.category)),
                                    RoundedCornerShape(50)
                                )
                        )
                        Text(
                            " " + it.category + "  ",
                            fontSize = (font - 2f).sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (showUnit && it.unit.isNotBlank()) {
                        Text(
                            "الوحدة: " + it.unit,
                            fontSize = (font - 2f).sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (showBuy && it.hasProfit) {
                Text(
                    "الشراء: " + num(it.buy ?: 0.0, 2) + " — الربح: " + num(it.margin ?: 0.0, 2) +
                        " " + currency + " (" + num(it.marginPct ?: 0.0, 1) + "٪)",
                    fontSize = (font - 2f).sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (showNote && it.note.isNotBlank()) {
                Text(
                    it.note,
                    fontSize = (font - 2f).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(Modifier.padding(top = 2.dp)) {
                Text(
                    (if (showList) flat.listName + " • " else "") + Tools.stamp(it.updated),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (it.alertAbove != null) {
                    Text(
                        "🔔 " + num(it.alertAbove, 2),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PriceTableRow(
    ctx: android.content.Context,
    flat: PriceFlat,
    font: Float,
    currency: String,
    showBuy: Boolean,
    onClick: () -> Unit
) {
    val it = flat.item
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                it.name,
                fontSize = font.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1.4f)
            )
            Text(
                num(it.sell, 2) + " " + currency,
                fontSize = font.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(0.9f)
            )
            Text(
                if (showBuy && it.hasProfit) num(it.margin ?: 0.0, 2) + " (" + num(it.marginPct ?: 0.0, 0) + "٪)" else "—",
                fontSize = (font - 2f).sp,
                color = if (showBuy && it.hasProfit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.9f)
            )
        }
        if (PricePrefs.showCategory(ctx) && it.category.isNotBlank() || PricePrefs.showUnit(ctx) && it.unit.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (PricePrefs.showCategory(ctx) && it.category.isNotBlank()) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(Color(PricePrefs.colorOf(ctx, it.category)), RoundedCornerShape(50))
                    )
                    Text(" " + it.category, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (PricePrefs.showUnit(ctx) && it.unit.isNotBlank()) {
                    Text("  / " + it.unit, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** نافذة الإعدادات المصغّرة — تظهر داخل الأداة لو حبيت (الإعدادات الكاملة في الإعدادات ← قائمة أسعار). */
@Composable
private fun PriceFieldToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(onClick = { onChange(!checked) }) { Text(if (checked) "مفتوح" else "مقفول") }
    }
}
