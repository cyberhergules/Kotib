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
    val month = YearMonth.from(today)
    val spentToday by remember(tick) { dao.sumExpensesFlow(T.dayStart(), T.dayEnd()) }.collectAsState(initial = 0L)
    val spentMonth by remember(tick) { dao.sumExpensesFlow(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = 0L)
    val uncat by remember { dao.uncategorizedCount() }.collectAsState(initial = 0)
    val due by remember(todayKey) { dao.dueTasks(todayKey) }.collectAsState(initial = emptyList())
    val doneToday by remember(todayKey) { dao.doneOn(todayKey) }.collectAsState(initial = emptyList())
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
    val off = cal.isOff(today)
    val status = cal.describe(today).removePrefix("🎉 ").removePrefix("💼 ")
    val habits by remember { dao.habits() }.collectAsState(initial = emptyList())
    val habitChecks by remember(todayKey) { dao.checksBetween(todayKey, today.plusDays(1).toString()) }.collectAsState(initial = emptyList())
    val habitsToday = habits.filter { HabitOps.isActive(it, today, cal) }
    val checkedToday = habitChecks.map { it.habitId }.toSet()
    val habitsDone = habitsToday.count { it.id in checkedToday }
    val total = due.size + doneToday.size + habitsToday.size
    val doneCount = doneToday.size + habitsDone
    val shown = (due + doneToday).take(6)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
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
        Text(
            status,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (off) PrioHigh else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 10.dp)
                .background(
                    if (off) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(50),
                )
                .padding(horizontal = 10.dp, vertical = 5.dp),
        )

        if (missing > 0) {
            Text(
                "⚠ $missing ta ruxsat berilmagan — sozlash",
                fontSize = 13.sp,
                color = PrioHigh,
                modifier = Modifier.padding(top = 12.dp).clickable { nav(MainActivity.SCREEN_SETTINGS) },
            )
        }

        // ---------- Bugungi vazifalar ----------
        MinimalCard(Modifier.padding(top = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bugungi vazifalar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("$doneCount / $total bajarildi", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else doneCount.toFloat() / total },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).height(6.dp),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
            habitsToday.forEach { h ->
                HabitRow(
                    h,
                    done = h.id in checkedToday,
                    missed = false,
                    enabled = true,
                    meta = null,
                    onToggle = { scope.launch { withContext(Dispatchers.IO) { HabitOps.toggle(ctx, h, today) } } },
                    onClick = { nav(MainActivity.SCREEN_TASKS) },
                )
            }
            if (habitsToday.isNotEmpty() && shown.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (shown.isEmpty() && habitsToday.isEmpty()) {
                Text("Bugunga vazifa yo'q. Pastdan qo'shing.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            shown.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 44.dp), color = MaterialTheme.colorScheme.outlineVariant)
                TaskRow(
                    t,
                    onToggle = { scope.launch { withContext(Dispatchers.IO) { TaskOps.toggle(ctx, t) } } },
                    onClick = { editing = t },
                    showDate = t.date != todayKey,
                )
            }
            if (due.size + doneToday.size > shown.size) {
                TextButton(onClick = { nav(MainActivity.SCREEN_TASKS) }) { Text("Hammasini ko'rish") }
            }
            Spacer(Modifier.height(8.dp))
            QuickAddField(defaultDate = today)
        }

        // ---------- Pul ----------
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Bugun sarflandi", spentToday.som(), Modifier.weight(1f)) { nav(MainActivity.SCREEN_MONEY) }
            StatCard(T.months[today.monthValue - 1], spentMonth.som(), Modifier.weight(1f)) { nav(MainActivity.SCREEN_MONEY) }
        }
        if (uncat > 0) {
            Text(
                "$uncat ta harajatga kategoriya tanlanmagan",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 10.dp).clickable { nav(MainActivity.SCREEN_MONEY) },
            )
        }

        // ---------- Budilnik ----------
        Text(
            "⏰  " + (nextAlarm?.let { "Budilnik: $it" } ?: "Budilnik qo'yilmagan"),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp).clickable { nav(MainActivity.SCREEN_ALARMS) },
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
