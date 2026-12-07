package uz.pat.kotib.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import uz.pat.kotib.MainActivity
import uz.pat.kotib.alarm.AlarmScheduler
import kotlinx.coroutines.launch
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.signed
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import java.time.YearMonth

@Composable
fun HomeScreen(nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val month = remember { YearMonth.now() }
    val todayFlow = remember(tick) { dao.sumExpensesFlow(T.dayStart(), T.dayEnd()) }
    val monthFlow = remember(tick) { dao.sumExpensesFlow(T.monthStart(month), T.monthEnd(month)) }
    val today by todayFlow.collectAsState(initial = 0L)
    val monthSum by monthFlow.collectAsState(initial = 0L)
    val uncat by remember { dao.uncategorizedCount() }.collectAsState(initial = 0)
    val cats by remember(tick) { dao.categorySums(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())
    val work by remember { dao.workDays(month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString()) }
        .collectAsState(initial = emptyList())

    val pendingComp by remember { dao.pendingCompensation() }.collectAsState(initial = 0L)
    val debts by remember { dao.debts() }.collectAsState(initial = emptyList())
    val owedToMe = debts.groupBy { it.person.trim().lowercase() }.values
        .map { l -> l.sumOf { it.signed() } }.filter { it > 0 }.sum()
    val iOwe = debts.groupBy { it.person.trim().lowercase() }.values
        .map { l -> l.sumOf { it.signed() } }.filter { it < 0 }.sum().let { -it }

    val todayKey = remember(tick) { java.time.LocalDate.now().toString() }
    val todayTasks by remember(todayKey) { dao.tasksOn(todayKey) }.collectAsState(initial = emptyList())
    val marks by remember { dao.dayMarks() }.collectAsState(initial = emptyList())
    val dayStatus = remember(marks, tick) {
        uz.pat.kotib.util.WorkCal(marks.associateBy { it.date }, uz.pat.kotib.util.Prefs(ctx).sixDayWeek)
            .describe(java.time.LocalDate.now())
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val nextAlarm = remember(tick) { AlarmScheduler.nextAlarmText(ctx) }
    val missing = remember(tick) {
        listOf(
            Perms.sms(ctx), Perms.notifications(ctx), Perms.usage(ctx), Perms.fineLocation(ctx),
        ).count { !it }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Assalomu alaykum 👋", T.fullToday() + " · " + dayStatus)

        if (missing > 0) {
            InfoCard("$missing ta ruxsat berilmagan — ba'zi funksiyalar ishlamaydi.", "Sozlash", warn = true) {
                nav(MainActivity.SCREEN_SETTINGS)
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Bugun", today.som(), Modifier.weight(1f)) { nav(MainActivity.SCREEN_MONEY) }
            StatCard("Shu oy", monthSum.som(), Modifier.weight(1f)) { nav(MainActivity.SCREEN_MONEY) }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("⏰ Budilnik", nextAlarm ?: "qo'yilmagan", Modifier.weight(1f)) { nav(MainActivity.SCREEN_ALARMS) }
            val hours = work.sumOf { it.hours }
            StatCard("Qo'shimcha ish", "${work.size} kun · ${fmtHours(hours)} s", Modifier.weight(1f)) {
                nav(MainActivity.SCREEN_CAL)
            }
        }

        if (pendingComp > 0 || owedToMe > 0 || iOwe > 0) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("🚕 Kompensatsiya", pendingComp.som(), Modifier.weight(1f)) { nav(MainActivity.SCREEN_MONEY) }
                StatCard(
                    if (iOwe > 0 && owedToMe == 0L) "🤝 Men qarzdorman" else "🤝 Menga qarzdor",
                    (if (iOwe > 0 && owedToMe == 0L) iOwe else owedToMe).som(),
                    Modifier.weight(1f),
                ) { nav(MainActivity.SCREEN_MONEY) }
            }
        }

        if (uncat > 0) {
            InfoCard("❔ $uncat ta harajatga kategoriya tanlanmagan", "Tanlash") { nav(MainActivity.SCREEN_MONEY) }
        }

        SectionTitle("Bugungi vazifalar")
        if (todayTasks.isEmpty()) {
            Text(
                "Bugunga vazifa yo'q. Kalendar bo'limida qo'shing.",
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        todayTasks.forEach { t ->
            TaskRow(
                t,
                onToggle = {
                    scope.launch {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            dao.setTaskDone(t.id, !t.done)
                            if (!t.done) uz.pat.kotib.tasks.TaskReminders.cancel(ctx, t.id)
                        }
                    }
                },
                onClick = { nav(MainActivity.SCREEN_CAL) },
            )
        }

        SectionTitle("Shu oy qayerga ketdi")
        val total = cats.sumOf { it.total }.coerceAtLeast(1L)
        if (cats.isEmpty()) {
            Text(
                "Hozircha harajat yo'q. Karta SMS'lari kelganda o'zi shu yerda paydo bo'ladi.",
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        cats.take(6).forEach { c ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(categoryEmoji(categories, c.category) + "  " + (c.category ?: "Kategoriyasiz"), modifier = Modifier.weight(1f))
                    Text(c.total.som(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                LinearProgressIndicator(
                    progress = { c.total.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }

        SectionTitle("Bugungi maslahat")
        Text(
            dailyTip(),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(24.dp))
    }
}

fun fmtHours(h: Double): String = if (h % 1.0 == 0.0) h.toLong().toString() else String.format(java.util.Locale.US, "%.1f", h)

private val TIPS = listOf(
    "Ertalab telefonni ochishdan oldin kunning 3 ta asosiy ishini yozib qo'ying.",
    "Reels va qisqa videolarga limit qo'ying: kuniga 30 daqiqa ham haftada 3,5 soat degani.",
    "Har bir harajatga kategoriya tanlab boring — oy oxirida qayerda tejash mumkinligi ko'rinadi.",
    "Katta xariddan oldin 24 soat kuting. Ko'pincha ehtiyoj o'zi o'tib ketadi.",
    "Kun davomida 2 soatda bir marta 5 daqiqa yuring — diqqat yaxshilanadi.",
    "Kechqurun ertangi kun rejasini 5 daqiqada tuzib qo'ying.",
    "Taksi o'rniga qisqa masofani piyoda yuring: ham tejash, ham sport.",
    "Obunalaringizni tekshiring: ishlatilmayotganini o'chiring.",
    "Dam olish kunining bir qismini yangi joy ko'rishga ajrating — ko'rgazma yoki shourum.",
    "Uxlashdan 1 soat oldin telefonni chetga qo'ying.",
)

private fun dailyTip(): String = TIPS[java.time.LocalDate.now().dayOfYear % TIPS.size]
