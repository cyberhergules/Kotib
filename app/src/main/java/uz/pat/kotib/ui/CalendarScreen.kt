package uz.pat.kotib.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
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
import uz.pat.kotib.tasks.HabitOps
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.trips.WorkReport
import uz.pat.kotib.util.Holidays
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.WorkCal
import uz.pat.kotib.util.som
import java.time.LocalDate
import java.time.YearMonth

private val OffRed = Color(0xFFD92D20)
private val WorkGreen = Color(0xFF12B76A)

fun fmtMult(m: Float): String = (if (m % 1f == 0f) m.toInt().toString() else m.toString()) + "×"

@Composable
fun CalendarScreen() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()

    var month by remember { mutableStateOf(YearMonth.now()) }
    val today = LocalDate.now()
    var selected by remember { mutableStateOf(today) }
    val fromDate = month.atDay(1).toString()
    val toDate = month.plusMonths(1).atDay(1).toString()
    val days by remember(month) { dao.workDays(fromDate, toDate) }.collectAsState(initial = emptyList())
    val tasks by remember(month) { dao.tasksBetween(fromDate, toDate) }.collectAsState(initial = emptyList())
    val selTasks by remember(selected) { dao.tasksOn(selected.toString()) }.collectAsState(initial = emptyList())
    val marks by remember { dao.dayMarks() }.collectAsState(initial = emptyList())
    val cal = remember(marks) { WorkCal(marks.associateBy { it.date }, prefs.sixDayWeek) }
    val byDate = days.associateBy { it.date }
    val openByDate = tasks.filter { !it.done }.groupBy { it.date }
    // Har kungi vazifalar: oy bo'yicha belgilar
    val habits by remember { dao.habits() }.collectAsState(initial = emptyList())
    val monthChecks by remember(month) { dao.checksBetween(fromDate, toDate) }.collectAsState(initial = emptyList())
    val selChecks by remember(selected) { dao.checksBetween(selected.toString(), selected.plusDays(1).toString()) }.collectAsState(initial = emptyList())
    val checksByDate = monthChecks.groupBy { it.date }.mapValues { e -> e.value.map { it.habitId }.toSet() }

    var editWork by remember { mutableStateOf<LocalDate?>(null) }
    var editTask by remember { mutableStateOf<Task?>(null) }
    var report by remember { mutableStateOf(false) }
    var holidays by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        // ---------- Sarlavha ----------
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹", fontSize = 22.sp) }
            Text(T.monthName(month), fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { month = month.plusMonths(1) }) { Text("›", fontSize = 22.sp) }
            FilterPill("★ Bayramlar", false) { holidays = true }
        }

        // ---------- Hafta kunlari ----------
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            T.weekdaysShort.forEachIndexed { i, d ->
                Text(
                    d,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (i >= 5) OffRed else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // ---------- Oy to'ri ----------
        val offset = month.atDay(1).dayOfWeek.value - 1
        val total = month.lengthOfMonth()
        val rows = (offset + total + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).height(52.dp), contentAlignment = Alignment.Center) {
                        if (dayNum in 1..total) {
                            val date = month.atDay(dayNum)
                            val off = cal.isOff(date)
                            val isSel = date == selected
                            val nTasks = openByDate[date.toString()]?.size ?: 0
                            val hasWork = byDate.containsKey(date.toString())
                            Column(
                                Modifier.fillMaxSize().clickable { selected = date },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .background(if (isSel) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                                        .then(
                                            if (date == today && !isSel) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "$dayNum",
                                        fontSize = 15.sp,
                                        fontWeight = if (off || isSel) FontWeight.SemiBold else FontWeight.Normal,
                                        color = when {
                                            isSel -> MaterialTheme.colorScheme.surface
                                            off -> OffRed
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                                val activeH = if (date.isAfter(today)) emptyList() else habits.filter { HabitOps.isActive(it, date, cal) }
                                val doneH = checksByDate[date.toString()]?.let { set -> activeH.count { it.id in set } } ?: 0
                                Row(Modifier.height(6.dp).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    repeat(nTasks.coerceAtMost(3)) { Dot(MaterialTheme.colorScheme.primary) }
                                    if (hasWork) Dot(WorkGreen)
                                    if (activeH.isNotEmpty() && doneH > 0) {
                                        Box(
                                            Modifier.size(width = 8.dp, height = 4.dp)
                                                .background(if (doneH == activeH.size) HabitGreen else Color(0xFFF5A524), RoundedCornerShape(2.dp)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("dam / bayram", fontSize = 12.sp, color = OffRed)
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(MaterialTheme.colorScheme.primary); Text(" vazifa", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(WorkGreen); Text(" qo'shimcha ish", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (habits.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 8.dp, height = 4.dp).background(HabitGreen, RoundedCornerShape(2.dp)))
                    Text(" har kuni", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // ---------- Tanlangan kun ----------
        val selKey = selected.toString()
        val mark = marks.firstOrNull { it.date == selKey }
        val wd = byDate[selKey] ?: days.firstOrNull { it.date == selKey }
        MinimalCard(Modifier.padding(top = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(T.dayTitle(selected).replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(
                    cal.describe(selected).removePrefix("🎉 ").removePrefix("💼 "),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (cal.isOff(selected)) OffRed else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
            uz.pat.kotib.util.Payday.on(selected, cal, prefs).forEach { pay ->
                Text(
                    "💰 ${pay.title}: ${pay.amount.som()}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = androidx.compose.ui.graphics.Color(0xFFB7791F),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            val selHabits = habits.filter { HabitOps.isActive(it, selected, cal) }
            val selChecked = selChecks.map { it.habitId }.toSet()
            if (selTasks.isEmpty() && selHabits.isEmpty()) {
                Text("Vazifa yo'q", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            }
            if (selHabits.isNotEmpty()) {
                val nDone = selHabits.count { it.id in selChecked }
                Text(
                    "HAR KUNI · $nDone / ${selHabits.size}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (nDone == selHabits.size) HabitGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                selHabits.forEach { h ->
                    val isDone = h.id in selChecked
                    HabitRow(
                        h,
                        done = isDone,
                        missed = !isDone && selected.isBefore(today),
                        enabled = !selected.isAfter(today),
                        meta = null,
                        onToggle = { scope.launch { withContext(Dispatchers.IO) { HabitOps.toggle(ctx, h, selected) } } },
                        onClick = { scope.launch { withContext(Dispatchers.IO) { if (!selected.isAfter(today)) HabitOps.toggle(ctx, h, selected) } } },
                    )
                }
                if (selTasks.isNotEmpty()) Text("VAZIFALAR", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            selTasks.forEach { t ->
                TaskRow(
                    t,
                    onToggle = { scope.launch { withContext(Dispatchers.IO) { TaskOps.toggle(ctx, t) } } },
                    onClick = { editTask = t },
                    showDate = false,
                )
            }
            if (wd != null) {
                Text(
                    "Qo'shimcha ish: ${fmtHours(wd.hours)} soat" + (if (wd.amount > 0) " · ${wd.amount.som()}" else ""),
                    fontSize = 13.sp,
                    color = WorkGreen,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp).clickable { editWork = selected },
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallAction("+ Vazifa", Modifier.weight(1f)) { editTask = Task(date = selKey, title = "") }
                SmallAction(if (wd != null) "Ish soati" else "Qo'shimcha ish", Modifier.weight(1f)) { editWork = selected }
                val off = cal.isOff(selected)
                SmallAction(
                    when {
                        mark != null -> "Avtomatik"
                        off -> "Ish kuni"
                        else -> "Dam kuni"
                    },
                    Modifier.weight(1f),
                ) {
                    val type = when {
                        mark != null -> null
                        off -> DayMark.WORK
                        else -> DayMark.OFF
                    }
                    setMark(scope, ctx, selKey, type)
                }
            }
        }

        // ---------- Qo'shimcha ish xulosasi ----------
        val hours = days.sumOf { it.hours }
        val money = days.sumOf { it.amount }
        val mult = prefs.overtimeMultiplier
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Qo'shimcha ish · ${T.months[month.monthValue - 1].lowercase()}", fontSize = 12.sp, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f))
                Text("${days.size} kun · ${fmtHours(hours)} soat", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.surface)
                Text(
                    if (money > 0) "${fmtMult(mult)} hisobda: ${money.som()}" else "${fmtMult(mult)} hisobda: ${fmtHours(hours * mult)} soatlik haq",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                )
            }
            Button(
                onClick = { report = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
                shape = RoundedCornerShape(10.dp),
            ) { Text("Buxgalterga", fontSize = 13.sp) }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (holidays) HolidaysDialog(month, cal) { holidays = false }

    editTask?.let { t ->
        TaskEditDialog(
            initial = t,
            onDismiss = { editTask = null },
            onSave = { nt ->
                editTask = null
                scope.launch { withContext(Dispatchers.IO) { TaskOps.save(ctx, nt) } }
            },
            onDelete = {
                editTask = null
                scope.launch { withContext(Dispatchers.IO) { TaskOps.delete(ctx, t) } }
            },
        )
    }

    if (report) WorkReportDialog(month) { report = false }

    editWork?.let { date ->
        val existing = byDate[date.toString()]
        WorkDayDialog(
            date = date,
            existing = existing,
            rate = prefs.hourlyRate,
            multiplier = prefs.overtimeMultiplier,
            workStart = prefs.workStart,
            workEnd = prefs.workEnd,
            isOffDay = cal.isOff(date),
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

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(4.dp).background(color, CircleShape))
}

@Composable
private fun SmallAction(text: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1) }
}

/** "Bayramlar" tugmasi: shu oy va keyingi 3 oydagi bayram va ko'chirilgan kunlar */
@Composable
private fun HolidaysDialog(from: YearMonth, cal: WorkCal, onDismiss: () -> Unit) {
    val start = from.atDay(1)
    val end = from.plusMonths(4).atDay(1)
    val list = generateSequence(start) { it.plusDays(1) }.takeWhile { it.isBefore(end) }
        .mapNotNull { d -> cal.holiday(d)?.let { d to it } }.toList()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bayramlar va dam kunlari") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text("Bu davrda bayram yo'q.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                var lastMonth = -1
                list.forEach { (d, h) ->
                    if (d.monthValue != lastMonth) {
                        lastMonth = d.monthValue
                        Text(
                            T.monthName(YearMonth.from(d)).uppercase(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.size(width = 44.dp, height = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${d.dayOfMonth}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (h.off) OffRed else MaterialTheme.colorScheme.onSurface)
                            Text(T.weekdaysShort[d.dayOfWeek.value - 1], fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(h.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(
                                (if (h.off) "Dam olish" else "Ish kuni") + (if (h.approx) " · taxminiy" else ""),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    "Firmangiz qo'shimcha dam bersa — kunni tanlab \"Dam kuni\" tugmasini bosing.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Yopish") } },
    )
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

/** "1800" → "18:00", "930" → "09:30", "9" → "09:00", "18:30" → "18:30"; noto'g'ri bo'lsa null */
fun parseHm(raw: String): String? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    val (h, m) = if (t.contains(':')) {
        val p = t.split(':')
        (p[0].toIntOrNull() ?: return null) to (p.getOrNull(1)?.ifEmpty { "0" }?.toIntOrNull() ?: return null)
    } else {
        val d = t.filter { it.isDigit() }
        when (d.length) {
            1, 2 -> (d.toIntOrNull() ?: return null) to 0
            3 -> d.substring(0, 1).toInt() to d.substring(1).toInt()
            4 -> d.substring(0, 2).toInt() to d.substring(2).toInt()
            else -> return null
        }
    }
    if (h !in 0..24 || m !in 0..59 || (h == 24 && m > 0)) return null
    return T.hm(h % 24, m)
}

/** Klaviaturadan vaqt: faqat raqam; 4 ta raqam terilsa "18:00" ko'rinishiga keladi */
@Composable
private fun HmField(
    label: String,
    hint: String,
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier,
    imeAction: ImeAction,
    onIme: () -> Unit,
) {
    val parsed = parseHm(value.text)
    OutlinedTextField(
        value = value,
        onValueChange = { v ->
            val digits = v.text.filter { it.isDigit() }.take(4)
            val txt = if (digits.length == 4) digits.substring(0, 2) + ":" + digits.substring(2) else digits
            onChange(TextFieldValue(txt, TextRange(txt.length)))
        },
        label = { Text(label) },
        placeholder = { Text(hint) },
        singleLine = true,
        isError = value.text.isNotEmpty() && parsed == null,
        supportingText = {
            Text(
                when {
                    value.text.isEmpty() -> " "
                    parsed == null -> "noto'g'ri"
                    else -> "= " + WorkReport.short(parsed)
                },
                fontSize = 11.sp,
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions(onNext = { onIme() }, onDone = { onIme() }),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
        modifier = modifier,
    )
}

@Composable
private fun WorkDayDialog(
    date: LocalDate,
    existing: WorkDay?,
    rate: Long,
    multiplier: Float,
    workStart: String,
    workEnd: String,
    isOffDay: Boolean,
    onDismiss: () -> Unit,
    onSave: (WorkDay) -> Unit,
    onDelete: () -> Unit,
) {
    // Dam kunida — to'liq kun belgilangan; ish kunida — boshlanish/tugashni terasiz
    var full by remember { mutableStateOf(existing?.fullDay ?: isOffDay) }
    var startF by remember { mutableStateOf(TextFieldValue(existing?.startTime ?: "")) }
    var endF by remember { mutableStateOf(TextFieldValue(existing?.endTime ?: "")) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    val startFocus = remember { FocusRequester() }
    val endFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (existing == null && !isOffDay) startFocus.requestFocus() }

    val start = parseHm(startF.text)
    val end = parseHm(endF.text)
    val anyTyped = startF.text.isNotEmpty() || endF.text.isNotEmpty()
    val hourlyOk = start != null && end != null && WorkReport.hoursBetween(start, end) > 0
    val hourlyHours = if (hourlyOk) WorkReport.hoursBetween(start, end) else 0.0
    val fullHours = WorkReport.hoursBetween(workStart, workEnd)
    val h = (if (full) fullHours else 0.0) + hourlyHours
    val amount = if (rate > 0) (h * rate * multiplier).toLong() else 0L
    val valid = h > 0 && (!anyTyped || hourlyOk)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Qo'shimcha ish · ${T.dayTitle(date)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { full = !full }) {
                    Checkbox(checked = full, onCheckedChange = { full = it })
                    Column {
                        Text("Полный день", fontWeight = FontWeight.SemiBold)
                        Text("${WorkReport.short(workStart)} до ${WorkReport.short(workEnd)} · ${fmtHours(fullHours)} soat", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("По часу", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HmField(
                        "Boshlanish", "18:00", startF, { startF = it },
                        Modifier.weight(1f).focusRequester(startFocus), ImeAction.Next,
                    ) { endFocus.requestFocus() }
                    HmField(
                        "Tugash", "21:00", endF, { endF = it },
                        Modifier.weight(1f).focusRequester(endFocus), ImeAction.Done,
                    ) { focusManager.clearFocus() }
                }
                Text(
                    when {
                        hourlyOk -> "${fmtHours(hourlyHours)} soat" + (if (end!! < start!!) " · tugashi ertasi kuni" else "")
                        else -> "Masalan: 1800 va 2100 deb tering. Bo'sh qoldirsangiz — faqat to'liq kun."
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Izoh (faqat o'zingiz uchun)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text(
                    "Jami: ${fmtHours(h)} soat" + (if (amount > 0) " · sizga ${amount.som()} (${fmtMult(multiplier)})" else ""),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text("Summa buxgalterga yuborilmaydi.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(
                    WorkDay(
                        date = date.toString(),
                        hours = h,
                        amount = amount,
                        note = note.trim(),
                        fullDay = full,
                        startTime = if (hourlyOk) start else null,
                        endTime = if (hourlyOk) end else null,
                    ),
                )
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

/** Buxgalterga: faqat sizning odatiy shaklingiz, summasiz */
@Composable
private fun WorkReportDialog(month: YearMonth, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(month) {
        text = withContext(Dispatchers.IO) { WorkReport.load(ctx, month) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Buxgalterga · ${T.monthName(month)}") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                val t = text
                when {
                    t == null -> Text("Tayyorlanmoqda…")
                    t.isBlank() -> Text("Bu oyda qo'shimcha ish belgilanmagan.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> Text(
                        t,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !text.isNullOrBlank(), onClick = {
                text?.let { WorkReport.share(ctx, it) }
                onDismiss()
            }) { Text("Yuborish") }
        },
        dismissButton = {
            Row {
                TextButton(enabled = !text.isNullOrBlank(), onClick = {
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Hisobot", text.orEmpty()))
                    android.widget.Toast.makeText(ctx, "Nusxa olindi", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Nusxa") }
                TextButton(onClick = onDismiss) { Text("Yopish") }
            }
        },
    )
}
