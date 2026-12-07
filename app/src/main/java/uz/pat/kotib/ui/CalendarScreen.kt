package uz.pat.kotib.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.alarm.AlarmScheduler
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.DayMark
import uz.pat.kotib.data.Task
import uz.pat.kotib.data.WorkDay
import uz.pat.kotib.tasks.TaskReminders
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.WorkCal
import uz.pat.kotib.util.som
import java.time.LocalDate
import java.time.YearMonth

private val OffRed = Color(0xFFE53935)

@Composable
fun CalendarScreen() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()

    var month by remember { mutableStateOf(YearMonth.now()) }
    val fromDate = month.atDay(1).toString()
    val toDate = month.plusMonths(1).atDay(1).toString()
    val days by remember(month) { dao.workDays(fromDate, toDate) }.collectAsState(initial = emptyList())
    val tasks by remember(month) { dao.tasksBetween(fromDate, toDate) }.collectAsState(initial = emptyList())
    val noDate by remember { dao.tasksNoDate() }.collectAsState(initial = emptyList())
    val marks by remember { dao.dayMarks() }.collectAsState(initial = emptyList())
    val cal = remember(marks, prefs.sixDayWeek) { WorkCal(marks.associateBy { it.date }, prefs.sixDayWeek) }
    val byDate = days.associateBy { it.date }
    val tasksByDate = tasks.groupBy { it.date }

    var openDay by remember { mutableStateOf<LocalDate?>(null) }
    var editWork by remember { mutableStateOf<LocalDate?>(null) }
    var editTask by remember { mutableStateOf<Task?>(null) }
    var report by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    fun saveTask(t: Task) = scope.launch {
        withContext(Dispatchers.IO) {
            val id = dao.upsertTask(t)
            TaskReminders.schedule(ctx, if (t.id == 0L) t.copy(id = id) else t)
        }
    }

    fun toggleTask(t: Task) = scope.launch {
        withContext(Dispatchers.IO) {
            dao.setTaskDone(t.id, !t.done)
            if (!t.done) TaskReminders.cancel(ctx, t.id) else TaskReminders.schedule(ctx, t.copy(done = false))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScreenTitle("Kalendar", cal.describe(today).let { "Bugun: $it" })
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { month = month.minusMonths(1) }) { Text("◀") }
                Text(T.monthName(month), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                TextButton(onClick = { month = month.plusMonths(1) }) { Text("▶") }
            }

            // Hafta kunlari
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                T.weekdaysShort.forEachIndexed { i, d ->
                    Text(
                        d,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        color = if (i >= 5) OffRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
            }
            val first = month.atDay(1)
            val offset = first.dayOfWeek.value - 1
            val total = month.lengthOfMonth()
            val rows = (offset + total + 6) / 7
            Column(Modifier.padding(horizontal = 12.dp)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in 0 until 7) {
                            val dayNum = r * 7 + c - offset + 1
                            Box(Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp), contentAlignment = Alignment.Center) {
                                if (dayNum in 1..total) {
                                    val date = month.atDay(dayNum)
                                    val wd = byDate[date.toString()]
                                    val off = cal.isOff(date)
                                    val isHoliday = cal.holiday(date)?.off == true
                                    val dayTasks = tasksByDate[date.toString()].orEmpty()
                                    val bg = when {
                                        wd != null -> MaterialTheme.colorScheme.primary
                                        isHoliday -> OffRed.copy(alpha = 0.18f)
                                        else -> Color.Transparent
                                    }
                                    val fg = when {
                                        wd != null -> MaterialTheme.colorScheme.onPrimary
                                        off -> OffRed
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(bg, CircleShape)
                                            .then(if (date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                            .clickable { openDay = date },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("$dayNum", color = fg, fontWeight = if (off || wd != null) FontWeight.Bold else FontWeight.Normal)
                                            val sub = when {
                                                wd != null -> "${fmtHours(wd.hours)}s"
                                                dayTasks.isNotEmpty() -> "•".repeat(dayTasks.size.coerceAtMost(3))
                                                else -> ""
                                            }
                                            if (sub.isNotEmpty()) {
                                                Text(sub, color = if (wd != null) fg else MaterialTheme.colorScheme.primary, fontSize = 10.sp, lineHeight = 10.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Legend(OffRed.copy(alpha = 0.18f), "bayram")
                Legend(Color.Transparent, "dam kuni", OffRed)
                Legend(MaterialTheme.colorScheme.primary, "qo'shimcha ish")
                Text("• vazifa", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }

            // Shu oydagi bayramlar
            val monthHolidays = (1..total).map { month.atDay(it) }.mapNotNull { d -> cal.holiday(d)?.let { d to it } }
            if (monthHolidays.isNotEmpty()) {
                SectionTitle("Shu oydagi bayram va ko'chirilgan kunlar")
                monthHolidays.forEach { (d, h) ->
                    ListRow(
                        title = h.name + (if (h.approx) " (taxminiy)" else ""),
                        sub = T.dayTitle(d),
                        leading = if (h.off) "🎉" else "💼",
                        onClick = { openDay = d },
                    )
                }
            }

            // Sanasiz vazifalar
            SectionTitle("Vazifalar ro'yxati (sanasiz)")
            if (noDate.isEmpty()) {
                Text(
                    "Bu yerga sanasi yo'q vazifalar tushadi. Kunni bossangiz, o'sha kunga vazifa yozasiz.",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            noDate.forEach { t -> TaskRow(t, onToggle = { toggleTask(t) }, onClick = { editTask = t }) }

            // Qo'shimcha ish
            val hours = days.sumOf { it.hours }
            val money = days.sumOf { it.amount }
            SectionTitle("Qo'shimcha ish — shu oy")
            Text(
                "${days.size} kun · ${fmtHours(hours)} soat" + (if (money > 0) " · ${money.som()}" else ""),
                modifier = Modifier.padding(horizontal = 16.dp),
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
            )
            Button(
                onClick = { report = true },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            ) { Text("📤 Buxgalterga yuborish (${T.monthName(month)})") }
            days.forEach { w ->
                ListRow(
                    title = T.dayTitle(LocalDate.parse(w.date)),
                    sub = w.note.ifBlank { null },
                    leading = "🛠",
                    trailing = "${fmtHours(w.hours)} s" + (if (w.amount > 0) " · ${w.amount.som()}" else ""),
                    onClick = { editWork = LocalDate.parse(w.date) },
                )
            }
            Spacer(Modifier.height(90.dp))
        }
        ExtendedFloatingActionButton(
            onClick = { editTask = Task(date = today.toString(), title = "") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Vazifa") }
    }

    // ---------- Kun oynasi ----------
    openDay?.let { date ->
        val key = date.toString()
        val mark = marks.firstOrNull { it.date == key }
        val dayTasks = tasksByDate[key].orEmpty()
        val wd = byDate[key]
        AlertDialog(
            onDismissRequest = { openDay = null },
            title = {
                Column {
                    Text(T.dayTitle(date).replaceFirstChar { it.uppercase() })
                    Text(cal.describe(date), fontSize = 14.sp, color = if (cal.isOff(date)) OffRed else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text("Bu kun men uchun:", fontWeight = FontWeight.SemiBold)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Pill("Avtomatik", mark == null) { setMark(scope, ctx, key, null) }
                        Pill("🏖 Dam kuni", mark?.type == DayMark.OFF) { setMark(scope, ctx, key, DayMark.OFF) }
                        Pill("💼 Ish kuni", mark?.type == DayMark.WORK) { setMark(scope, ctx, key, DayMark.WORK) }
                    }
                    Text(
                        "Dam kunlari \"bayramda jim\" yoqilgan budilniklar chalinmaydi.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text("Vazifalar", fontWeight = FontWeight.SemiBold)
                    if (dayTasks.isEmpty()) Text("Hali yo'q", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    dayTasks.forEach { t -> TaskRow(t, onToggle = { toggleTask(t) }, onClick = { openDay = null; editTask = t }) }
                    TextButton(onClick = { openDay = null; editTask = Task(date = key, title = "") }) { Text("+ Vazifa qo'shish") }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    OutlinedButton(onClick = { openDay = null; editWork = date }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (wd != null) "🛠 Qo'shimcha ish: ${fmtHours(wd.hours)} soat" else "🛠 Qo'shimcha ish belgilash")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { openDay = null }) { Text("Yopish") } },
        )
    }

    editTask?.let { t ->
        TaskDialog(
            initial = t,
            onDismiss = { editTask = null },
            onSave = { nt ->
                editTask = null
                saveTask(nt)
            },
            onDelete = {
                editTask = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        TaskReminders.cancel(ctx, t.id)
                        dao.deleteTask(t)
                    }
                }
            },
        )
    }

    if (report) ReportDialog(month, defaultWork = true, defaultTrips = true) { report = false }

    editWork?.let { date ->
        val existing = byDate[date.toString()]
        WorkDayDialog(
            date = date,
            existing = existing,
            rate = prefs.hourlyRate,
            onDismiss = { editWork = null },
            onSave = { w ->
                editWork = null
                scope.launch { withContext(Dispatchers.IO) { dao.upsertWorkDay(w) } }
            },
            onDelete = {
                editWork = null
                if (existing != null) scope.launch { withContext(Dispatchers.IO) { dao.deleteWorkDay(existing) } }
            },
        )
    }
}

/** Kunni dam/ish deb belgilash va budilniklarni qayta rejalash */
private fun setMark(scope: kotlinx.coroutines.CoroutineScope, ctx: android.content.Context, date: String, type: String?) {
    scope.launch {
        withContext(Dispatchers.IO) {
            val dao = AppDb.get(ctx).dao()
            if (type == null) dao.deleteDayMark(date) else dao.upsertDayMark(DayMark(date, type))
            AlarmScheduler.scheduleAll(ctx)
        }
    }
}

@Composable
private fun Legend(color: Color, text: String, textColor: Color = Color.Unspecified) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
        Text(" $text", fontSize = 12.sp, color = if (textColor == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else textColor)
    }
}

@Composable
fun TaskRow(t: Task, onToggle: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = t.done, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(
                t.title,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                color = if (t.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            val sub = listOfNotNull(t.time?.let { "⏰ $it" }, t.note.ifBlank { null }).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TaskDialog(initial: Task, onDismiss: () -> Unit, onSave: (Task) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(initial.title) }
    var note by remember { mutableStateOf(initial.note) }
    var date by remember { mutableStateOf(initial.date) }
    var time by remember { mutableStateOf(initial.time) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Yangi vazifa" else "Vazifa") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("Nima qilish kerak?") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Izoh (ixtiyoriy)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    val d = date
                    Pill(if (d == null) "📅 Sanasiz" else "📅 " + T.dayTitle(LocalDate.parse(d)), true) {
                        val base = d?.let { LocalDate.parse(it) } ?: LocalDate.now()
                        android.app.DatePickerDialog(ctx, { _, y, m, dd ->
                            date = LocalDate.of(y, m + 1, dd).toString()
                        }, base.year, base.monthValue - 1, base.dayOfMonth).show()
                    }
                    if (d != null) Pill("Sanani olib tashlash", false) { date = null; time = null }
                }
                Spacer(Modifier.height(6.dp))
                if (date != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(time?.let { "⏰ $it" } ?: "⏰ Eslatma vaqti", time != null) {
                            val cur = time?.split(":")
                            TimePickerDialog(ctx, { _, h, m ->
                                time = T.hm(h, m)
                            }, cur?.getOrNull(0)?.toIntOrNull() ?: 9, cur?.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
                        }
                        if (time != null) Pill("Eslatmasiz", false) { time = null }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave(initial.copy(title = title.trim(), note = note.trim(), date = date, time = if (date == null) null else time))
            }) { Text("Saqlash") }
        },
        dismissButton = {
            Row {
                if (initial.id != 0L) TextButton(onClick = onDelete) { Text("O'chirish", color = ExpenseRed) }
                TextButton(onClick = onDismiss) { Text("Bekor") }
            }
        },
    )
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
