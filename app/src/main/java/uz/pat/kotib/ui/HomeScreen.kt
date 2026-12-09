package uz.pat.kotib.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import uz.pat.kotib.util.short
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.MainActivity
import uz.pat.kotib.alarm.AlarmScheduler
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Task
import uz.pat.kotib.tasks.HabitOps
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.WorkCal
import uz.pat.kotib.util.som
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

@Composable
fun HomeScreen(nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val today = remember(tick) { LocalDate.now() }
    val todayKey = today.toString()
    // Tanlangan kun (hafta qatoridan)
    var selected by remember { mutableStateOf(LocalDate.now()) }
    var weekShift by remember { mutableIntStateOf(0) }
    val weekStart = today.with(java.time.DayOfWeek.MONDAY).plusWeeks(weekShift.toLong())
    val selKey = selected.toString()
    val isToday = selected == today
    val selStart = selected.atStartOfDay(T.zone).toInstant().toEpochMilli()
    val selEnd = selected.plusDays(1).atStartOfDay(T.zone).toInstant().toEpochMilli()
    val spentSel by remember(selKey, tick) { dao.sumExpensesFlow(selStart, selEnd) }.collectAsState(initial = 0L)
    val incomeSel by remember(selKey, tick) { dao.sumIncomeFlow(selStart, selEnd) }.collectAsState(initial = 0L)
    val uncat by remember { dao.uncategorizedCount() }.collectAsState(initial = 0)
    val due by remember(todayKey) { dao.dueTasks(todayKey) }.collectAsState(initial = emptyList())
    val doneToday by remember(todayKey) { dao.doneOn(todayKey) }.collectAsState(initial = emptyList())
    val dayTasks by remember(selKey) { dao.tasksOn(selKey) }.collectAsState(initial = emptyList())
    val weekTasks by remember(weekStart) { dao.tasksBetween(weekStart.toString(), weekStart.plusDays(7).toString()) }.collectAsState(initial = emptyList())
    val marks by remember { dao.dayMarks() }.collectAsState(initial = emptyList())
    val cal = remember(marks, tick) { WorkCal(marks.associateBy { it.date }, prefs.sixDayWeek) }
    val nextAlarm = remember(tick) { AlarmScheduler.nextAlarmText(ctx) }
    val missing = remember(tick) {
        listOf(Perms.sms(ctx), Perms.notifications(ctx), Perms.usage(ctx), Perms.fineLocation(ctx)).count { !it }
    }
    var editing by remember { mutableStateOf<Task?>(null) }

    val name = prefs.employeeName.trim().split(" ").firstOrNull().orEmpty()
    val hour = LocalTime.now().hour
    val greet = when (hour) {
        in 5..10 -> "Xayrli tong"
        in 11..17 -> "Xayrli kun"
        else -> "Xayrli kech"
    }
    val off = cal.isOff(selected)
    val status = cal.describe(selected).removePrefix("🎉 ").removePrefix("💼 ")
    val habits by remember { dao.habits() }.collectAsState(initial = emptyList())
    val habitChecks by remember(selKey) { dao.checksBetween(selKey, selected.plusDays(1).toString()) }.collectAsState(initial = emptyList())
    val habitsSel = habits.filter { HabitOps.isActive(it, selected, cal) }
    val checkedSel = habitChecks.map { it.habitId }.toSet()
    val habitsDone = habitsSel.count { it.id in checkedSel }
    // Bugun: muddati o'tganlar ham; boshqa kun: shu kunning vazifalari
    val tasksShown = if (isToday) due + doneToday else dayTasks.sortedWith(compareBy({ it.done }, { it.time ?: "99" }))
    val doneTasks = tasksShown.count { it.done }
    val total = tasksShown.size + habitsSel.size
    val doneCount = doneTasks + habitsDone
    val shown = tasksShown.take(8)
    val pays = remember(selKey, tick, cal) { uz.pat.kotib.util.Payday.on(selected, cal, prefs) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Text(
            "${T.weekdays[today.dayOfWeek.value - 1]}, ${today.dayOfMonth}-${T.months[today.monthValue - 1].lowercase()}",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            if (name.isNotBlank()) "$greet, $name" else greet,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (missing > 0) {
            Text(
                "⚠ $missing ta ruxsat berilmagan — sozlash",
                fontSize = 13.sp,
                color = PrioHigh,
                modifier = Modifier.padding(top = 8.dp).clickable { nav(MainActivity.SCREEN_SETTINGS) },
            )
        }

        // ---------- Hafta kunlari: Du → Ya ----------
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹",
                fontSize = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { weekShift-- }.padding(horizontal = 6.dp, vertical = 8.dp),
            )
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 7) {
                    val d = weekStart.plusDays(i.toLong())
                    val sel = d == selected
                    val dOff = cal.isOff(d)
                    val hasTasks = weekTasks.any { it.date == d.toString() && !it.done }
                    val isPay = prefs.salaryOn && uz.pat.kotib.util.Payday.on(d, cal, prefs).isNotEmpty()
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                when {
                                    sel -> MaterialTheme.colorScheme.primary
                                    d == today -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                },
                            )
                            .clickable { selected = d }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val fg = when {
                            sel -> MaterialTheme.colorScheme.onPrimary
                            dOff -> PrioHigh
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        Text(T.weekdaysShort[i], fontSize = 11.sp, color = if (sel) fg else if (dOff) PrioHigh else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(d.dayOfMonth.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = fg)
                        Text(
                            if (isPay) "💰" else if (hasTasks) "•" else " ",
                            fontSize = if (isPay) 9.sp else 12.sp,
                            color = if (sel) fg else MaterialTheme.colorScheme.primary,
                            lineHeight = 12.sp,
                        )
                    }
                }
            }
            Text(
                "›",
                fontSize = 22.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { weekShift++ }.padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }

        // ---------- Shu kunning kirimi / chiqimi: 200k / 25k ----------
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).clickable { nav(MainActivity.SCREEN_MONEY) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                status,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (off) PrioHigh else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(
                        if (off) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(50),
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            Spacer(Modifier.weight(1f))
            pays.forEach { pay ->
                Text(
                    "💰 ${pay.title} ${pay.amount.short()}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF8A5A00),
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .background(Color(0xFFFFE7B3), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MoneyGreen)) { append(incomeSel.short()) }
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(" / ") }
                    withStyle(SpanStyle(color = MoneyRed)) { append(spentSel.short()) }
                },
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // ---------- Vazifalar (tanlangan kun) ----------
        MinimalCard(Modifier.padding(top = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isToday) "Bugungi vazifalar" else "${T.weekdays[selected.dayOfWeek.value - 1]}, ${selected.dayOfMonth}-${T.months[selected.monthValue - 1].lowercase()}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text("$doneCount / $total", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else doneCount.toFloat() / total },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).height(6.dp),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
            habitsSel.forEach { h ->
                val done = h.id in checkedSel
                HabitRow(
                    h,
                    done = done,
                    missed = !done && selected.isBefore(today),
                    enabled = !selected.isAfter(today),
                    meta = null,
                    onToggle = { scope.launch { withContext(Dispatchers.IO) { HabitOps.toggle(ctx, h, selected) } } },
                    onClick = { nav(MainActivity.SCREEN_TASKS) },
                )
            }
            if (habitsSel.isNotEmpty() && shown.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (shown.isEmpty() && habitsSel.isEmpty()) {
                Text(if (isToday) "Bugunga vazifa yo'q." else "Bu kunga vazifa yo'q.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            shown.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 44.dp), color = MaterialTheme.colorScheme.outlineVariant)
                TaskRow(
                    t,
                    onToggle = { scope.launch { withContext(Dispatchers.IO) { TaskOps.toggle(ctx, t) } } },
                    onClick = { editing = t },
                    showDate = t.date != selKey,
                )
            }
            if (tasksShown.size > shown.size) {
                TextButton(onClick = { nav(MainActivity.SCREEN_TASKS) }) { Text("Hammasini ko'rish (${tasksShown.size})") }
            }
            Spacer(Modifier.height(8.dp))
            QuickAddField(defaultDate = selected)
        }

        VoiceInboxLine(Modifier.padding(top = 12.dp))

        if (uncat > 0) {
            Text(
                "$uncat ta harajatga kategoriya tanlanmagan",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp).clickable { nav(MainActivity.SCREEN_MONEY) },
            )
        }

        // ---------- Budilnik ----------
        Text(
            "⏰  " + (nextAlarm?.let { "Budilnik: $it" } ?: "Budilnik qo'yilmagan"),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp).clickable { nav(MainActivity.SCREEN_ALARMS) },
        )
        Spacer(Modifier.height(24.dp))
    }

    editing?.let { t ->
        TaskEditDialog(
            initial = t,
            onDismiss = { editing = null },
            onSave = { nt ->
                editing = null
                scope.launch { withContext(Dispatchers.IO) { TaskOps.save(ctx, nt) } }
            },
            onDelete = {
                editing = null
                scope.launch { withContext(Dispatchers.IO) { TaskOps.delete(ctx, t) } }
            },
        )
    }
}

fun fmtHours(h: Double): String = if (h % 1.0 == 0.0) h.toLong().toString() else String.format(java.util.Locale.US, "%.1f", h)
