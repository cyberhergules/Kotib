package uz.pat.kotib.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.WorkDay
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun CalendarScreen() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()

    var month by remember { mutableStateOf(YearMonth.now()) }
    val days by remember(month) {
        dao.workDays(month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString())
    }.collectAsState(initial = emptyList())
    val byDate = days.associateBy { it.date }
    var editDate by remember { mutableStateOf<LocalDate?>(null) }
    var report by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Kalendar", "Qo'shimcha ishlagan kunlaringiz")
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { month = month.minusMonths(1) }) { Text("◀") }
            Text(T.monthName(month), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            TextButton(onClick = { month = month.plusMonths(1) }) { Text("▶") }
        }

        // Hafta kunlari
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            T.weekdaysShort.forEach { d ->
                Text(
                    d,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            }
        }
        val first = month.atDay(1)
        val offset = first.dayOfWeek.value - 1
        val total = month.lengthOfMonth()
        val cells = offset + total
        val rows = (cells + 6) / 7
        val today = LocalDate.now()
        Column(Modifier.padding(horizontal = 12.dp)) {
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until 7) {
                        val idx = r * 7 + c
                        val dayNum = idx - offset + 1
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).padding(3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (dayNum in 1..total) {
                                val date = month.atDay(dayNum)
                                val wd = byDate[date.toString()]
                                val bg = if (wd != null) MaterialTheme.colorScheme.primary else Color.Transparent
                                val fg = if (wd != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(bg, CircleShape)
                                        .then(
                                            if (date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier,
                                        )
                                        .clickable { editDate = date },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("$dayNum", color = fg, fontWeight = if (wd != null) FontWeight.Bold else FontWeight.Normal)
                                        if (wd != null) Text("${fmtHours(wd.hours)}s", color = fg, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val hours = days.sumOf { it.hours }
        val money = days.sumOf { it.amount }
        SectionTitle("Shu oy jami")
        Text(
            "${days.size} kun · ${fmtHours(hours)} soat" + (if (money > 0) " · ${money.som()}" else ""),
            modifier = Modifier.padding(horizontal = 16.dp),
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
        )
        androidx.compose.material3.Button(
            onClick = { report = true },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) { Text("📤 Buxgalterga yuborish (${T.monthName(month)})") }
        Text(
            "Kunni bosib qo'shimcha ishni belgilang. Soatlik stavkani Sozlamalarda kiritsangiz, summa o'zi hisoblanadi.",
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
        )
        days.forEach { w ->
            ListRow(
                title = T.dayTitle(LocalDate.parse(w.date)),
                sub = w.note.ifBlank { null },
                leading = "🛠",
                trailing = "${fmtHours(w.hours)} s" + (if (w.amount > 0) " · ${w.amount.som()}" else ""),
                onClick = { editDate = LocalDate.parse(w.date) },
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (report) ReportDialog(month, defaultWork = true, defaultTrips = true) { report = false }

    editDate?.let { date ->
        val existing = byDate[date.toString()]
        WorkDayDialog(
            date = date,
            existing = existing,
            rate = prefs.hourlyRate,
            onDismiss = { editDate = null },
            onSave = { w ->
                editDate = null
                scope.launch { withContext(Dispatchers.IO) { dao.upsertWorkDay(w) } }
            },
            onDelete = {
                editDate = null
                if (existing != null) scope.launch { withContext(Dispatchers.IO) { dao.deleteWorkDay(existing) } }
            },
        )
    }
}

@Composable
private fun WorkDayDialog(
    date: LocalDate,
    existing: WorkDay?,
    rate: Long,
    onDismiss: () -> Unit,
    onSave: (WorkDay) -> Unit,
    onDelete: () -> Unit,
) {
    var hours by remember { mutableStateOf(existing?.hours?.let { fmtHours(it) } ?: "8") }
    var amount by remember { mutableStateOf(existing?.amount?.takeIf { it > 0 }?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    val h = hours.replace(',', '.').toDoubleOrNull() ?: 0.0
    val autoAmount = if (rate > 0) (h * rate).toLong() else 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Qo'shimcha ish · ${T.dayTitle(date)}") },
        text = {
            Column {
                OutlinedTextField(
                    value = hours,
                    onValueChange = { hours = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(5) },
                    label = { Text("Soat") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it.filter { ch -> ch.isDigit() }.take(12) },
                    label = { Text(if (rate > 0) "Summa (bo'sh = ${autoAmount.som()})" else "Summa, so'm (ixtiyoriy)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Izoh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = h > 0, onClick = {
                val a = amount.toLongOrNull() ?: autoAmount
                onSave(WorkDay(date.toString(), h, a, note.trim()))
            }) { Text("Saqlash") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (existing != null) TextButton(onClick = onDelete) { Text("O'chirish", color = ExpenseRed) }
                TextButton(onClick = onDismiss) { Text("Bekor") }
            }
        },
    )
}
