package uz.pat.kotib.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Category
import uz.pat.kotib.data.Expense
import uz.pat.kotib.sms.CategoryPickerActivity
import uz.pat.kotib.sms.ExpenseRecorder
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import uz.pat.kotib.widget.KotibWidget
import java.time.YearMonth

@Composable
fun MoneyScreen(addRequest: Boolean, onAddHandled: () -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()

    var month by remember { mutableStateOf(YearMonth.now()) }
    val list by remember(month) { dao.expenses(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = emptyList())
    val spent by remember(month) { dao.sumExpensesFlow(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = 0L)
    val income by remember(month) { dao.sumIncomeFlow(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = 0L)
    val sums by remember(month) { dao.categorySums(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = emptyList())
    val uncat by remember { dao.uncategorized() }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())

    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(addRequest) {
        if (addRequest) {
            showAdd = true
            onAddHandled()
        }
    }

    fun runImport() {
        importing = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { ExpenseRecorder.importInbox(ctx, 60) }
            KotibWidget.refresh(ctx)
            importing = false
            Toast.makeText(ctx, "SMS'lardan $n ta yozuv qo'shildi", Toast.LENGTH_LONG).show()
        }
    }

    val xlsxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { uz.pat.kotib.sms.StatementImporter.import(ctx, uri) }
            importing = false
            val msg = r.error ?: buildString {
                append("Ko'chirma: ${r.added} ta yangi yozuv qo'shildi")
                if (r.duplicates > 0) append(", ${r.duplicates} tasi avval yozilgan")
                if (r.failedRows > 0) append(", ${r.failedRows} ta muvaffaqiyatsiz to'lov o'tkazib yuborildi")
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) runImport()
        else Toast.makeText(ctx, "SMS ruxsati kerak", Toast.LENGTH_SHORT).show()
    }

    var tab by remember { mutableStateOf(0) }
    LaunchedEffect(addRequest) { if (addRequest) tab = 0 }

    Column(Modifier.fillMaxSize()) {
    ScreenTitle("Pul")
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pill("💳 Harajatlar", tab == 0) { tab = 0 }
        Pill("🤝 Qarzlar", tab == 1) { tab = 1 }
        Pill("🚕 Ish yo'li", tab == 2) { tab = 2 }
    }
    Spacer(Modifier.height(4.dp))
    Box(Modifier.weight(1f).fillMaxWidth()) {
    when (tab) {
    1 -> DebtsTab()
    2 -> TripsTab()
    else -> Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { month = month.minusMonths(1) }) { Text("◀") }
                    Text(T.monthName(month), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    TextButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) { Text("▶") }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("Chiqim", spent.som(), Modifier.weight(1f))
                    StatCard("Kirim", income.som(), Modifier.weight(1f))
                }
            }
            item {
                Column {
                OutlinedButton(
                    onClick = { xlsxLauncher.launch(arrayOf("*/*")) },
                    enabled = !importing,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                ) { Text("📊 Bank ko'chirmasidan import (Excel)") }
                OutlinedButton(
                    onClick = { ctx.startActivity(android.content.Intent(ctx, uz.pat.kotib.quick.ShotImportActivity::class.java)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                ) { Text("🖼 Bank ilovasi skrinshotidan import") }
                }
            }

            if (uncat.isNotEmpty()) {
                item { SectionTitle("Kategoriya kutilmoqda (${uncat.size})") }
                items(uncat.take(20), key = { "u" + it.id }) { e ->
                    ListRow(
                        title = e.merchant,
                        sub = "${T.dayTitle(T.toDate(e.timestamp))} ${T.time(e.timestamp)} · ${prefs.cardLabel(e.card)} · bosing va tanlang",
                        leading = "❔",
                        trailing = "−" + e.amount.som(),
                        trailingColor = ExpenseRed,
                        onClick = { ctx.startActivity(CategoryPickerActivity.intent(ctx, e.id)) },
                    )
                }
            }

            if (sums.isNotEmpty()) {
                item { SectionTitle("Kategoriyalar bo'yicha") }
                items(sums, key = { "s" + (it.category ?: "-") }) { s ->
                    val pct = if (spent > 0) (s.total * 100 / spent) else 0
                    ListRow(
                        title = s.category ?: "Kategoriyasiz",
                        leading = categoryEmoji(categories, s.category),
                        trailing = s.total.som() + "  ($pct%)",
                    )
                }
            }

            item { SectionTitle("Barcha yozuvlar") }
            if (list.isEmpty()) {
                item {
                    Text(
                        "Bu oyda yozuv yo'q. Karta SMS'lari avtomatik tushadi, naqd harajatni pastdagi tugma bilan qo'shing.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val grouped = list.groupBy { T.toDate(it.timestamp) }
            grouped.forEach { (date, dayList) ->
                item(key = "d$date") {
                    val daySum = dayList.filter { !it.isIncome }.sumOf { it.amount }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp)) {
                        Text(T.dayTitle(date), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("−" + daySum.som(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
                items(dayList, key = { it.id }) { e ->
                    ListRow(
                        title = e.merchant.ifBlank { e.category ?: "Harajat" },
                        sub = listOfNotNull(
                            if (e.isIncome) "Kirim" else (e.category ?: "Kategoriyasiz"),
                            prefs.cardLabel(e.card),
                            T.time(e.timestamp),
                            e.note.ifBlank { null },
                        ).joinToString(" · "),
                        leading = if (e.isIncome) "➕" else categoryEmoji(categories, e.category),
                        trailing = (if (e.isIncome) "+" else "−") + e.amount.som(),
                        trailingColor = if (e.isIncome) IncomeGreen else ExpenseRed,
                        onClick = { editing = e },
                    )
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }

        ExtendedFloatingActionButton(
            onClick = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Harajat") }
    }
    }
    }
    }

    if (showAdd) {
        ExpenseDialog(
            initial = null,
            categories = categories,
            cards = prefs.cardMap,
            onDismiss = { showAdd = false },
            onSave = { e ->
                showAdd = false
                scope.launch {
                    withContext(Dispatchers.IO) { dao.insertExpense(e) }
                    KotibWidget.refresh(ctx)
                }
            },
            onDelete = null,
        )
    }
    editing?.let { cur ->
        ExpenseDialog(
            initial = cur,
            categories = categories,
            cards = prefs.cardMap,
            onDismiss = { editing = null },
            onSave = { e ->
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        dao.updateExpense(e)
                        if (e.category != null && e.category != cur.category) {
                            ExpenseRecorder.assignCategory(ctx, e.id, e.category, remember = cur.source == "SMS")
                        }
                    }
                    KotibWidget.refresh(ctx)
                }
            },
            onDelete = {
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) { dao.deleteExpense(cur) }
                    KotibWidget.refresh(ctx)
                }
            },
        )
    }
}

/** Harajat qo'shish / tahrirlash oynasi */
@Composable
fun ExpenseDialog(
    initial: Expense?,
    categories: List<Category>,
    cards: Map<String, String>,
    onDismiss: () -> Unit,
    onSave: (Expense) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var amount by remember { mutableStateOf(initial?.amount?.toString() ?: "") }
    var isIncome by remember { mutableStateOf(initial?.isIncome ?: false) }
    var category by remember { mutableStateOf(initial?.category) }
    var merchant by remember { mutableStateOf(initial?.merchant ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var card by remember {
        mutableStateOf(initial?.card ?: if (initial?.source == "SMS") "KARTA" else "NAQD")
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var day by remember { mutableStateOf(initial?.let { T.toDate(it.timestamp) } ?: java.time.LocalDate.now()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Yangi yozuv" else "Yozuvni tahrirlash") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                if (initial == null) {
                    VoiceHoldButton(
                        mode = uz.pat.kotib.voice.VoiceInbox.MODE_MONEY,
                        hint = "«yo'l haqqi uchun 35 ming so'm chiqim»",
                        onQueued = onDismiss,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("➖ Chiqim", !isIncome) { isIncome = false }
                    Pill("➕ Kirim", isIncome) { isIncome = true }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { v -> amount = v.filter { it.isDigit() }.take(12) },
                    label = { Text("Summa (so'm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text("Qayerga / kimdan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Izoh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text("To'lov turi", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    Pill("💵 Naqd", card == "NAQD") { card = "NAQD" }
                    cards.forEach { (last4, name) -> Pill("💳 $name", card == last4) { card = last4 } }
                    if (cards.isEmpty()) Pill("💳 Karta", card != "NAQD") { card = "KARTA" }
                }
                Spacer(Modifier.height(10.dp))
                Text("Sana", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    val today = java.time.LocalDate.now()
                    Pill("Bugun", day == today) { day = today }
                    Pill("Kecha", day == today.minusDays(1)) { day = today.minusDays(1) }
                    val custom = day != today && day != today.minusDays(1)
                    Pill(if (custom) "📅 " + T.dayTitle(day) else "📅 Sana…", custom) {
                        android.app.DatePickerDialog(ctx, { _, y, m, d -> day = java.time.LocalDate.of(y, m + 1, d) }, day.year, day.monthValue - 1, day.dayOfMonth)
                            .apply { datePicker.maxDate = System.currentTimeMillis() }
                            .show()
                    }
                }
                if (!isIncome) {
                    Spacer(Modifier.height(12.dp))
                    Text("Kategoriya", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    CategoryGrid(categories, category) { category = it.name }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = (amount.toLongOrNull() ?: 0L) > 0,
                onClick = {
                    val a = amount.toLongOrNull() ?: return@TextButton
                    val base = initial ?: Expense(amount = a)
                    onSave(
                        base.copy(
                            amount = a,
                            isIncome = isIncome,
                            category = if (isIncome) null else category,
                            merchant = merchant.trim(),
                            note = note.trim(),
                            card = if (card == "KARTA") null else card,
                            timestamp = run {
                                val orig = initial?.timestamp ?: System.currentTimeMillis()
                                if (T.toDate(orig) == day) orig
                                else day.atTime(java.time.Instant.ofEpochMilli(orig).atZone(T.zone).toLocalTime()).atZone(T.zone).toInstant().toEpochMilli()
                            },
                        ),
                    )
                },
            ) { Text("Saqlash") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("O'chirish", color = ExpenseRed) }
                TextButton(onClick = onDismiss) { Text("Bekor") }
            }
        },
    )
}
