package com.daftari.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** صف عدّاد في نافذة إنشاء/تعديل الحساب. id = null يعني عدّاد جديد. */
private data class CounterRow(val id: String?, val name: String, val type: String)

private data class EntryEditTarget(val accountId: String, val counterId: String, val entry: AcctEntry)

private data class CountEditTarget(val accountId: String, val counterId: String, val counter: AcctCounter)

@Composable
fun AccountsPane(onClose: () -> Unit = {}) {

    val context = LocalContext.current
    val settings = LocalSettings.current

    var accounts by remember { mutableStateOf<List<AcctAccount>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var canUndo by remember { mutableStateOf(false) }

    var dialogFor by remember { mutableStateOf<String?>(null) } // null | "new" | accountId (تعديل)
    var addAmountFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editEntryFor by remember { mutableStateOf<EntryEditTarget?>(null) }
    var editCountFor by remember { mutableStateOf<CountEditTarget?>(null) }
    var confirmDeleteAccount by remember { mutableStateOf<AcctAccount?>(null) }

    fun reload() {
        accounts = AccountsStore.load(context)
        canUndo = AccountsStore.canUndo(context)
        if (accounts.none { it.id == selectedId }) {
            selectedId = accounts.firstOrNull()?.id ?: ""
        }
        runCatching { AccountsWidgets.updateAll(context) }
    }

    LaunchedEffect(Unit) {
        reload()
        val pendingId = AccountsBridge.pendingAccount
        val pendingCounter = AccountsBridge.pendingAddCounter
        AccountsBridge.clear()
        if (!pendingId.isNullOrBlank()) {
            selectedId = pendingId
            if (!pendingCounter.isNullOrBlank()) addAmountFor = pendingId to pendingCounter
        }
    }

    fun saveAccountDialog(initial: AcctAccount?, newName: String, rows: List<CounterRow>) {
        if (initial == null) {
            val id = AccountsStore.addAccount(context, newName, rows.map { it.name to it.type })
            selectedId = id
        } else {
            val existing = initial.counters.associateBy { it.id }
            val counters = rows.mapNotNull { r ->
                val old = r.id?.let { existing[it] }
                if (old != null) old.copy(name = r.name)
                else AcctCounter(AccountsStore.newId("c"), r.name, r.type)
            }
            AccountsStore.updateAccount(context, initial.copy(name = newName, counters = counters))
        }
        reload()
        ToastCompat.show(context, "اتحفظ ✓")
    }

    val selected = accounts.firstOrNull { it.id == selectedId }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {

        // شريط الحسابات — تبديل بضغطة
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (a in accounts) {
                FilterChip(
                    selected = a.id == selectedId,
                    onClick = { selectedId = a.id },
                    label = { Text(a.name) }
                )
            }
            OutlinedButton(
                onClick = { dialogFor = "new" },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) { Text("＋ حساب") }
        }

        if (accounts.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(18.dp))
                Text("لسه مفيش حسابات", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "اعمل حساب وسمّي عدّاداته زي ما تحب. مثال: حساب «المحل» فيه عدّاد «الأيام» " +
                        "(بتزيده بضغطة أو تكتب 31.5) وعدّاد «المسحوبات» (كل مبلغ بيتضاف بيتجمع لوحده " +
                        "بالتاريخ والوقت).",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = { dialogFor = "new" }) { Text("＋ حساب جديد") }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 40.dp)
            ) {
                val acc = selected
                if (acc != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            acc.name,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (canUndo) {
                            TextButton(onClick = {
                                if (AccountsStore.undo(context)) {
                                    reload()
                                    ToastCompat.show(context, "رجع زي الأول ↩")
                                }
                            }) { Text("↩ تراجع") }
                        }
                        TextButton(onClick = { dialogFor = acc.id }) { Text("✎ تعديل") }
                    }

                    if (acc.counters.isEmpty()) {
                        Text(
                            "الحساب ده مفيهوش عدّادات — دوس «✎ تعديل» وأضف عدّاد بأي اسم.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(6.dp))
                    }

                    for (counter in acc.counters) {
                        if (counter.type == "sum") {
                            SumCounterCard(
                                counter = counter,
                                showMonth = settings.accountsShowMonth,
                                onAdd = { addAmountFor = acc.id to counter.id },
                                onEntry = { e -> editEntryFor = EntryEditTarget(acc.id, counter.id, e) }
                            )
                        } else {
                            CountCounterCard(
                                counter = counter,
                                onBump = { delta ->
                                    AccountsStore.bumpCount(context, acc.id, counter.id, delta)
                                    reload()
                                },
                                onEditValue = {
                                    editCountFor = CountEditTarget(acc.id, counter.id, counter)
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { dialogFor = acc.id }) { Text("✎ عدّادات الحساب") }
                        TextButton(onClick = { confirmDeleteAccount = acc }) { Text("🗑 امسح الحساب") }
                    }
                    Text(
                        "الحسابات والعدّادات كلها على الجهاز. «↩ تراجع» بيرجّع آخر تعديل.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }

    // ---- نافذة إنشاء/تعديل حساب وعدّاداته
    val editTarget = dialogFor?.takeIf { it != "new" }?.let { id -> accounts.firstOrNull { it.id == id } }
    if (dialogFor != null) {
        AccountDialog(
            initial = editTarget,
            onDismiss = { dialogFor = null },
            onSave = { name, rows ->
                dialogFor = null
                saveAccountDialog(editTarget, name, rows)
            }
        )
    }

    // ---- إضافة مبلغ
    addAmountFor?.let { (accId, counterId) ->
        val acc = accounts.firstOrNull { it.id == accId }
        val counter = acc?.counters?.firstOrNull { it.id == counterId }
        if (acc != null && counter != null) {
            AmountDialog(
                title = "＋ مبلغ — " + counter.name,
                onDismiss = { addAmountFor = null },
                onSave = { amount, note ->
                    AccountsStore.addEntry(context, accId, counterId, amount, note)
                    addAmountFor = null
                    reload()
                    ToastCompat.show(context, "اتضاف " + AccountsStore.money(amount) + " ✓")
                }
            )
        } else {
            addAmountFor = null
        }
    }

    // ---- تعديل إضافة
    editEntryFor?.let { target ->
        EditEntryDialog(
            entry = target.entry,
            onDismiss = { editEntryFor = null },
            onSave = { newAmount, newNote, newAt ->
                AccountsStore.updateEntry(
                    context, target.accountId, target.counterId,
                    target.entry.copy(amount = newAmount, note = newNote, at = newAt)
                )
                editEntryFor = null
                reload()
            },
            onDelete = {
                AccountsStore.deleteEntry(context, target.accountId, target.counterId, target.entry.id)
                editEntryFor = null
                reload()
                ToastCompat.show(context, "اتمسحت — تقدر ترجّعها بـ «↩ تراجع»")
            }
        )
    }

    // ---- كتابة قيمة العدّاد بالظبط
    editCountFor?.let { target ->
        EditCountDialog(
            counter = target.counter,
            onDismiss = { editCountFor = null },
            onSave = { v ->
                AccountsStore.setCount(context, target.accountId, target.counterId, v)
                editCountFor = null
                reload()
            }
        )
    }

    // ---- تأكيد مسح حساب
    confirmDeleteAccount?.let { acc ->
        AlertDialog(
            onDismissRequest = { confirmDeleteAccount = null },
            title = { Text("امسح الحساب؟") },
            text = { Text("هيتشال الحساب «${acc.name}» وكل عدّاداته وسجله. تقدر ترجّعه بـ «↩ تراجع» طول ما التطبيق مفتوح.") },
            confirmButton = {
                TextButton(onClick = {
                    AccountsStore.deleteAccount(context, acc.id)
                    confirmDeleteAccount = null
                    reload()
                }) { Text("امسح") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAccount = null }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun CountCounterCard(
    counter: AcctCounter,
    onBump: (Double) -> Unit,
    onEditValue: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(counter.name, style = MaterialTheme.typography.labelMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    AccountsStore.countText(counter.count),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onEditValue() }
                        .padding(vertical = 4.dp)
                )
                OutlinedButton(
                    onClick = { onBump(-1.0) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) { Text("−", fontSize = 20.sp) }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onBump(1.0) },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                ) { Text("＋", fontSize = 20.sp) }
            }
            Text(
                "＋ يزيد واحد • − ينقص واحد • دوس على الرقم تكتب قيمة بالظبط (زي 31.5)",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun SumCounterCard(
    counter: AcctCounter,
    showMonth: Boolean,
    onAdd: () -> Unit,
    onEntry: (AcctEntry) -> Unit
) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(counter.name, style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    AccountsStore.money(AccountsStore.valueOf(counter)),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onAdd,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) { Text("＋ مبلغ") }
            }
            if (showMonth) {
                Text(
                    "إجمالي الشهر: " + AccountsStore.money(AccountsStore.monthTotal(counter)),
                    style = MaterialTheme.typography.labelMedium
                )
            }
            if (counter.entries.isEmpty()) {
                Text("لسه مفيش مبالغ — دوس «＋ مبلغ».", style = MaterialTheme.typography.labelSmall)
            } else {
                Spacer(Modifier.height(4.dp))
                for (e in counter.entries.sortedByDescending { it.at }) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onEntry(e) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.note.ifBlank { "بدون ملاحظة" },
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(Tools.stamp(e.at), style = MaterialTheme.typography.labelSmall)
                        }
                        Text(
                            AccountsStore.money(e.amount),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Text("دوس على أي إضافة تعدّلها أو تمسحها", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun AccountDialog(
    initial: AcctAccount?,
    onDismiss: () -> Unit,
    onSave: (String, List<CounterRow>) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var rows by remember {
        mutableStateOf(
            if (initial != null && initial.counters.isNotEmpty()) {
                initial.counters.map { CounterRow(it.id, it.name, it.type) }
            } else {
                listOf(CounterRow(null, "", "count"))
            }
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "حساب جديد" else "تعديل الحساب") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    textStyle = dirTextStyle(name),
                    onValueChange = { name = it.take(40) },
                    label = { Text("اسم الحساب (مثال: المحل)") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("العدّادات — سمّيها زي ما تحب:", style = MaterialTheme.typography.labelMedium)
                rows.forEachIndexed { idx, row ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = row.name,
                                textStyle = dirTextStyle(row.name),
                                onValueChange = { v ->
                                    val copy = rows.toMutableList()
                                    copy[idx] = row.copy(name = v.take(30))
                                    rows = copy
                                },
                                label = {
                                    Text(if (row.type == "sum") "اسم العدّاد (مثال: المسحوبات)" else "اسم العدّاد (مثال: الأيام)")
                                },
                                singleLine = true,
                                modifier = Modifier.keepInViewOnFocus().weight(1f)
                            )
                            if (rows.size > 1) {
                                TextButton(onClick = {
                                    rows = rows.filterIndexed { i, _ -> i != idx }
                                }) { Text("✕") }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = row.type == "count",
                                enabled = row.id == null,
                                onClick = {
                                    val copy = rows.toMutableList()
                                    copy[idx] = row.copy(type = "count")
                                    rows = copy
                                },
                                label = { Text("عدّاد أرقام") }
                            )
                            FilterChip(
                                selected = row.type == "sum",
                                enabled = row.id == null,
                                onClick = {
                                    val copy = rows.toMutableList()
                                    copy[idx] = row.copy(type = "sum")
                                    rows = copy
                                },
                                label = { Text("مبالغ بتتجمع") }
                            )
                        }
                    }
                }
                TextButton(onClick = {
                    rows = rows + CounterRow(null, "", "count")
                }) { Text("＋ عدّاد تاني") }
                if (initial != null) {
                    Text(
                        "نوع العدّاد القديم ثابت عشان السجل ما يتلخبطش — تقدر تغيّر اسمه أو تمسحه.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && rows.any { it.name.isNotBlank() },
                onClick = { onSave(name.trim(), rows.filter { it.name.isNotBlank() }) }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun AmountDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: (Double, String) -> Unit
) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val parsed = AccountsStore.parseAmount(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = amount,
                    textStyle = dirTextStyle(amount),
                    onValueChange = { amount = it.take(14) },
                    label = { Text("المبلغ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    textStyle = dirTextStyle(note),
                    onValueChange = { note = it.take(80) },
                    label = { Text("ملاحظة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                if (amount.isNotBlank() && (parsed == null || parsed == 0.0)) {
                    Spacer(Modifier.height(4.dp))
                    Text("اكتب مبلغ أكبر من صفر", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed != 0.0,
                onClick = { if (parsed != null) onSave(parsed, note) }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun EditEntryDialog(
    entry: AcctEntry,
    onDismiss: () -> Unit,
    onSave: (Double, String, Long) -> Unit,
    onDelete: () -> Unit
) {
    var amount by remember { mutableStateOf(AccountsStore.countText(entry.amount)) }
    var note by remember { mutableStateOf(entry.note) }
    val parsed = AccountsStore.parseAmount(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل الإضافة") },
        text = {
            Column {
                Text(Tools.stamp(entry.at), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = amount,
                    textStyle = dirTextStyle(amount),
                    onValueChange = { amount = it.take(14) },
                    label = { Text("المبلغ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    textStyle = dirTextStyle(note),
                    onValueChange = { note = it.take(80) },
                    label = { Text("ملاحظة (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                if (amount.isNotBlank() && (parsed == null || parsed == 0.0)) {
                    Spacer(Modifier.height(4.dp))
                    Text("اكتب مبلغ أكبر من صفر", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && parsed != 0.0,
                onClick = { if (parsed != null) onSave(parsed, note, entry.at) }
            ) { Text("حفظ") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("🗑 حذف") }
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}

@Composable
private fun EditCountDialog(
    counter: AcctCounter,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    var value by remember { mutableStateOf(AccountsStore.countText(counter.count)) }
    val parsed = AccountsStore.parseAmount(value)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("قيمة «${counter.name}»") },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    textStyle = dirTextStyle(value),
                    onValueChange = { value = it.take(12) },
                    label = { Text("اكتب الرقم (زي 31.5)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.keepInViewOnFocus().fillMaxWidth()
                )
                if (value.isNotBlank() && (parsed == null || (parsed ?: 0.0) < 0.0)) {
                    Spacer(Modifier.height(4.dp))
                    Text("اكتب رقم صحيح", style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = parsed != null && (parsed ?: 0.0) >= 0.0,
                onClick = { if (parsed != null) onSave(parsed) }
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
