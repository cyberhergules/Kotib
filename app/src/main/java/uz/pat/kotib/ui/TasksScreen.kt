package uz.pat.kotib.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Habit
import uz.pat.kotib.data.Task
import uz.pat.kotib.tasks.HabitOps
import uz.pat.kotib.tasks.QuickParse
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.util.T
import java.time.LocalDate

val PrioHigh = Color(0xFFD92D20)
val PrioMid = Color(0xFFF79009)

/** Bajarilganlik doirasi: rang — muhimlik */
@Composable
fun PriorityCheck(done: Boolean, priority: Int, onClick: () -> Unit) {
    val ring = when (priority) {
        2 -> PrioHigh
        1 -> PrioMid
        else -> MaterialTheme.colorScheme.outline
    }
    Box(
        Modifier
            .size(44.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .background(if (done) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                .border(2.dp, if (done) MaterialTheme.colorScheme.primary else ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Text("✓", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun TaskRow(t: Task, onToggle: () -> Unit, onClick: () -> Unit, showDate: Boolean = true) {
    val today = LocalDate.now().toString()
    val overdue = !t.done && t.date != null && t.date < today
    // O'tgan kundan qolgan vazifa — qizil va asta miltillaydi
    val blink = if (overdue) {
        val tr = androidx.compose.animation.core.rememberInfiniteTransition(label = "overdue")
        tr.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(1200),
                androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "a",
        ).value
    } else {
        1f
    }
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PriorityCheck(t.done, t.priority, onToggle)
        Column(Modifier.weight(1f).padding(vertical = 8.dp).graphicsLayer { alpha = blink }) {
            Text(
                t.title,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                color = when {
                    t.done -> MaterialTheme.colorScheme.onSurfaceVariant
                    overdue -> PrioHigh
                    else -> MaterialTheme.colorScheme.onSurface
                },
                fontWeight = if (overdue) FontWeight.SemiBold else null,
            )
            val meta = listOfNotNull(
                if (showDate) TaskOps.dateLabel(t.date, t.time).ifBlank { null } else t.time,
                TaskOps.repeatLabel(t.repeat).ifBlank { null }?.let { "↻ $it" },
                t.remind?.let { "🔔 $it" },
                attachmentSummary(uz.pat.kotib.tasks.TaskFiles.list(t.files)),
                t.note.ifBlank { null },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(meta, fontSize = 12.sp, color = if (overdue) PrioHigh else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (t.project.isNotBlank()) {
            Text(
                t.project,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** Tezkor qo'shish maydoni: "ertaga 15:00 hisobot ! #ish" */
@Composable
fun QuickAddField(defaultDate: LocalDate? = null, placeholder: String = "Vazifa qo'shish… (ertaga 15:00 hisobot)") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }

    fun submit() {
        val raw = text.trim()
        if (raw.isEmpty()) return
        val r = QuickParse.parse(raw)
        if (r.title.isBlank()) return
        text = ""
        val date = r.date ?: defaultDate
        val task = Task(
            title = r.title,
            date = date?.toString(),
            time = if (date == null) null else r.time,
            priority = r.priority,
            project = r.project,
            repeat = if (date == null) "" else r.repeat,
        )
        scope.launch {
            withContext(Dispatchers.IO) { TaskOps.save(ctx, task) }
            val where = TaskOps.dateLabel(task.date, task.time).ifBlank { "sanasiz" }
            Toast.makeText(ctx, "Qo'shildi: ${task.title} · $where", Toast.LENGTH_SHORT).show()
        }
    }

    var dialogTask by remember { mutableStateOf<Task?>(null) }

    /** "+" — to'liq oyna: yozilgan matn bo'lsa, undan sana/vaqt/muhimlik oldindan to'ldiriladi */
    fun openDialog() {
        val raw = text.trim()
        val r = if (raw.isEmpty()) null else QuickParse.parse(raw)
        val date = r?.date ?: defaultDate ?: LocalDate.now()
        dialogTask = Task(
            title = r?.title.orEmpty(),
            date = date.toString(),
            time = r?.time,
            priority = r?.priority ?: 0,
            project = r?.project.orEmpty(),
            repeat = r?.repeat.orEmpty(),
        )
    }

    dialogTask?.let { t ->
        TaskEditDialog(
            initial = t,
            onDismiss = { dialogTask = null },
            onSave = { nt ->
                dialogTask = null
                text = ""
                scope.launch { withContext(Dispatchers.IO) { TaskOps.save(ctx, nt) } }
            },
            onDelete = { dialogTask = null },
        )
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(placeholder, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = { openDialog() },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.size(52.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        ) { Text("+", fontSize = 24.sp) }
    }
}

private enum class TaskFilter(val label: String) { ALL("Hammasi"), TODAY("Bugun"), ROUTINE("↻ Har kuni"), NODATE("Sanasiz"), DONE("Tayyor") }

@Composable
fun TasksScreen() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val open by remember { dao.openTasks() }.collectAsState(initial = emptyList())
    val done by remember { dao.doneTasks() }.collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var project by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Task?>(null) }

    val today = LocalDate.now()
    val todayS = today.toString()
    val tomorrowS = today.plusDays(1).toString()
    val weekEndS = today.plusDays(7).toString()
    val projects = (open.map { it.project } + done.map { it.project }).filter { it.isNotBlank() }.distinct().sorted()

    androidx.compose.runtime.LaunchedEffect(Unit) { withContext(Dispatchers.IO) { HabitOps.convertRoutineTasks(ctx) } }

    // Har kungi vazifalar (odatlar): har kuni ro'yxatda, har kuni alohida belgilanadi
    val habits by remember { dao.habits() }.collectAsState(initial = emptyList())
    val histFrom = today.minusDays(400).toString()
    val checks by remember(todayS) { dao.checksBetween(histFrom, tomorrowS) }.collectAsState(initial = emptyList())
    val marks by remember { dao.dayMarks() }.collectAsState(initial = emptyList())
    val prefs = remember { uz.pat.kotib.util.Prefs(ctx) }
    val cal = remember(marks) { uz.pat.kotib.util.WorkCal(marks.associateBy { it.date }, prefs.sixDayWeek) }
    val checkedBy = checks.groupBy { it.habitId }.mapValues { e -> e.value.map { it.date }.toSet() }
    val habitsToday = habits.filter { HabitOps.isActive(it, today, cal) }
    val habitsDone = habitsToday.count { todayS in (checkedBy[it.id] ?: emptySet()) }
    var editingHabit by remember { mutableStateOf<Habit?>(null) }

    val base = (if (filter == TaskFilter.DONE) done else open).filter { project == null || it.project == project }
    val overdue = base.filter { it.date != null && it.date < todayS }
    val todayL = base.filter { it.date == todayS }
    val tomorrowL = base.filter { it.date == tomorrowS }
    val weekL = base.filter { it.date != null && it.date > tomorrowS && it.date <= weekEndS }
    val laterL = base.filter { it.date != null && it.date > weekEndS }
    val noDateL = base.filter { it.date == null }

    val groups: List<Pair<String, List<Task>>> = when (filter) {
        TaskFilter.ALL -> listOf(
            "Muddati o'tgan" to overdue, "Bugun" to todayL, "Ertaga" to tomorrowL,
            "Shu hafta" to weekL, "Keyinroq" to laterL, "Sanasiz" to noDateL,
        )
        TaskFilter.TODAY -> listOf("Muddati o'tgan" to overdue, "Bugun" to todayL)
        TaskFilter.ROUTINE -> emptyList()
        TaskFilter.NODATE -> listOf("Sanasiz" to noDateL)
        TaskFilter.DONE -> listOf("Bajarilgan" to base)
    }.filter { it.second.isNotEmpty() }

    fun toggle(t: Task) = scope.launch { withContext(Dispatchers.IO) { TaskOps.toggle(ctx, t) } }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalAlignment = Alignment.Bottom) {
                Text("Vazifalar", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("${open.size} ta ochiq", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                QuickAddField(placeholder = "Yozing: ertaga 15:00 hisobot !")
                Text(
                    "\"bugun\", \"ertaga\", \"juma\", \"29-dekabr\", vaqt, \"!\" (muhim), \"#ish\" (teg), \"har kuni\" — o'zi tushuniladi",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TaskFilter.entries.forEach { f ->
                    val count = when (f) {
                        TaskFilter.ALL -> open.size
                        TaskFilter.TODAY -> open.count { it.date != null && it.date <= todayS }
                        TaskFilter.ROUTINE -> habits.size
                        TaskFilter.NODATE -> open.count { it.date == null }
                        TaskFilter.DONE -> -1
                    }
                    FilterPill(if (count >= 0) "${f.label} $count" else f.label, filter == f) { filter = f }
                }
            }
        }
        if (projects.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Pill("Barcha teglar", project == null) { project = null }
                    projects.forEach { p -> Pill("#$p", project == p) { project = if (project == p) null else p } }
                }
            }
        }
        // ---- Har kuni: har kungi vazifalar (bugun qildimmi?) ----
        if (filter == TaskFilter.ALL || filter == TaskFilter.TODAY || filter == TaskFilter.ROUTINE) {
            item(key = "habit_head") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (filter == TaskFilter.ROUTINE) "HAR KUNGI VAZIFALAR" else "HAR KUNI" + if (habitsToday.isNotEmpty()) " · $habitsDone / ${habitsToday.size}" else "",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = if (habitsToday.isNotEmpty() && habitsDone == habitsToday.size) HabitGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        editingHabit = Habit(title = "", startDate = todayS)
                    }) { Text("+ Har kungi", fontSize = 13.sp) }
                }
            }
            val list = if (filter == TaskFilter.ROUTINE) habits else habitsToday
            if (list.isEmpty()) {
                item(key = "habit_empty") {
                    Text(
                        "Har kuni qilinadigan ishlar (masalan: onamga tel, sport). Qo'shishda muddatdan \"↻ Har kuni\" ni tanlang yoki \"+ Har kungi\" ni bosing.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
            items(list, key = { "hb" + it.id }) { h ->
                val set = checkedBy[h.id] ?: emptySet()
                val streak = HabitOps.streak(h, set, cal, today)
                val (mDone, mDue) = HabitOps.monthStats(h, set, cal, java.time.YearMonth.from(today), today)
                Column(Modifier.padding(start = 8.dp)) {
                    HabitRow(
                        h,
                        done = todayS in set,
                        missed = false,
                        enabled = HabitOps.isActive(h, today, cal),
                        meta = listOfNotNull(
                            if (streak >= 2) "🔥 $streak kun" else null,
                            if (filter == TaskFilter.ROUTINE) "bu oy $mDone/$mDue" else null,
                        ).joinToString(" · ").ifBlank { null },
                        onToggle = { scope.launch { withContext(Dispatchers.IO) { HabitOps.toggle(ctx, h, today) } } },
                        onClick = { editingHabit = h },
                    )
                    HorizontalDivider(Modifier.padding(start = 44.dp, end = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        if (groups.isEmpty() && filter != TaskFilter.ROUTINE && !(filter != TaskFilter.DONE && habitsToday.isNotEmpty())) {
            item {
                Text(
                    if (filter == TaskFilter.DONE) "Hali bajarilgan vazifa yo'q." else "Bu yerda vazifa yo'q. Yuqoridagi maydonga yozing — masalan: \"ertaga 10:00 hujjatlarni topshirish !\"",
                    modifier = Modifier.padding(20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        groups.forEach { (title, list) ->
            item(key = "h$title") {
                Text(
                    title.uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = if (title.startsWith("Muddati")) PrioHigh else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp),
                )
            }
            items(list, key = { "t" + it.id }) { t ->
                Column(Modifier.padding(start = 8.dp)) {
                    TaskRow(t, onToggle = { toggle(t) }, onClick = { editing = t }, showDate = title != "Bugun")
                    HorizontalDivider(Modifier.padding(start = 44.dp, end = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }

    HabitDialogHost(editingHabit, checkedBy, cal) { editingHabit = null }

    editing?.let { t ->
        TaskEditDialog(
            initial = t,
            knownProjects = projects,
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

@Composable
private fun HabitDialogHost(editing: Habit?, checkedBy: Map<Long, Set<String>>, cal: uz.pat.kotib.util.WorkCal, onClose: () -> Unit) {
    val h = editing ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val set = checkedBy[h.id] ?: emptySet()
    val stats = if (h.id == 0L) null else {
        val (d, n) = HabitOps.monthStats(h, set, cal, java.time.YearMonth.from(today), today)
        "Bu oy: $d / $n kun · ketma-ket: ${HabitOps.streak(h, set, cal, today)} kun"
    }
    HabitEditDialog(
        habit = h,
        stats = stats,
        onDismiss = onClose,
        onSave = { nh ->
            onClose()
            scope.launch { withContext(Dispatchers.IO) { HabitOps.save(ctx, nh) } }
        },
        onDelete = {
            onClose()
            scope.launch { withContext(Dispatchers.IO) { HabitOps.archive(ctx, h) } }
        },
    )
}

@Composable
fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(text, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Vazifani to'liq tahrirlash oynasi */
@Composable
fun TaskEditDialog(
    initial: Task,
    knownProjects: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (Task) -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(initial.title) }
    var note by remember { mutableStateOf(initial.note) }
    var date by remember { mutableStateOf(initial.date) }
    var time by remember { mutableStateOf(initial.time) }
    var remind by remember { mutableStateOf(initial.remind) }
    var priority by remember { mutableIntStateOf(initial.priority) }
    var project by remember { mutableStateOf(initial.project) }
    var repeat by remember { mutableStateOf(initial.repeat) }
    val tags = (listOf("Ish", "Shaxsiy", "Oila") + knownProjects).distinct()
    // Biriktirmalar: rasm, video, ovoz
    var files by remember { mutableStateOf(uz.pat.kotib.tasks.TaskFiles.list(initial.files)) }
    val added = remember { mutableListOf<String>() }
    var recording by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    /** Saqlamasdan yopilsa — shu oynada qo'shilgan fayllar o'chiriladi */
    fun cancel(then: () -> Unit) {
        val drop = added.toList()
        added.clear()
        if (drop.isNotEmpty()) {
            val app = ctx.applicationContext
            scope.launch(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { uz.pat.kotib.tasks.TaskFiles.cleanup(app, drop) }
        }
        then()
    }

    AlertDialog(
        onDismissRequest = { if (!recording) cancel(onDismiss) },
        title = { Text(if (initial.id == 0L) "Yangi vazifa" else "Vazifa") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (initial.id == 0L) {
                    VoiceHoldButton(
                        mode = uz.pat.kotib.voice.VoiceInbox.MODE_TASK,
                        hint = "«ertaga 10:00 da uchrashuv, 9:00 da eslatilsin»",
                        onQueued = { cancel(onDismiss) },
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                OutlinedTextField(title, { title = it }, label = { Text("Nima qilish kerak?") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Izoh") }, modifier = Modifier.fillMaxWidth())

                if (!HabitOps.isRoutineRepeat(repeat)) {
                    SubLabel("Qo'shimcha: rasm, video, ovoz")
                    AttachmentEditor(files = files, onFiles = { files = it }, added = added, onRecording = { recording = it })
                }

                SubLabel("Muddat")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val today = LocalDate.now()
                    val routine = HabitOps.isRoutineRepeat(repeat)
                    fun plain() { if (routine) repeat = "" }
                    Pill("Bugun", date == today.toString() && !routine) { date = today.toString(); plain() }
                    Pill("Ertaga", date == today.plusDays(1).toString() && !routine) { date = today.plusDays(1).toString(); plain() }
                    Pill("↻ Har kuni", routine) {
                        if (!routine) repeat = "DAILY"
                        date = today.toString()
                    }
                    val d = date
                    val custom = !routine && d != null && d != today.toString() && d != today.plusDays(1).toString()
                    Pill(if (custom && d != null) "📅 " + TaskOps.dateLabel(d, null) else "📅 Sana…", custom) {
                        val b = d?.let { LocalDate.parse(it) } ?: today
                        DatePickerDialog(ctx, { _, y, m, dd -> date = LocalDate.of(y, m + 1, dd).toString(); plain() }, b.year, b.monthValue - 1, b.dayOfMonth).show()
                    }
                    Pill("Sanasiz", d == null) { date = null; time = null; repeat = "" }
                }
                if (HabitOps.isRoutineRepeat(repeat)) {
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill("Har kuni", repeat == "DAILY") { repeat = "DAILY" }
                        Pill("Faqat ish kunlari", repeat == "WORKDAYS") { repeat = "WORKDAYS" }
                    }
                    Text(
                        "Har kuni ro'yxatda turadi, har kuni \"qildim\" deb belgilaysiz. Kalendarda qaysi kuni qilgan-qilmaganingiz ko'rinadi.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (date != null) {
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(time?.let { "⏰ $it" } ?: "⏰ Eslatma vaqti", time != null) {
                            val cur = time?.split(":")
                            TimePickerDialog(ctx, { _, h, m -> time = T.hm(h, m) }, cur?.getOrNull(0)?.toIntOrNull() ?: 9, cur?.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
                        }
                        if (time != null) {
                            // Vaqtidan oldin eslatish (masalan uchrashuv 10:00, eslatma 9:00)
                            Pill(remind?.let { "🔔 $it da" } ?: "🔔 Oldinroq", remind != null) {
                                val cur = (remind ?: time)?.split(":")
                                TimePickerDialog(ctx, { _, h, m -> remind = T.hm(h, m).takeIf { it != time } }, cur?.getOrNull(0)?.toIntOrNull() ?: 9, cur?.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
                            }
                            Pill("Eslatmasiz", false) {
                                time = null
                                remind = null
                            }
                        }
                    }
                }
                if (!HabitOps.isRoutineRepeat(repeat)) {
                    SubLabel("Takrorlash")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TaskOps.REPEATS.filter { !HabitOps.isRoutineRepeat(it.first) }.forEach { (k, label) ->
                            Pill(if (k.isEmpty()) label else "↻ $label", repeat == k) {
                                repeat = k
                                if (k.isNotEmpty() && date == null) date = LocalDate.now().toString()
                            }
                        }
                    }
                }

                SubLabel("Muhimlik")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Oddiy", priority == 0) { priority = 0 }
                    Pill("🟠 O'rta", priority == 1) { priority = 1 }
                    Pill("🔴 Muhim", priority == 2) { priority = 2 }
                }

                SubLabel("Teg")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Yo'q", project.isBlank()) { project = "" }
                    tags.forEach { tg -> Pill(tg, project == tg) { project = tg } }
                }
                OutlinedTextField(
                    project,
                    { project = it.take(20) },
                    label = { Text("yoki yangi teg") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !recording, onClick = {
                added.clear() // endi vazifaga tegishli
                onSave(
                    initial.copy(
                        title = title.trim(),
                        note = note.trim(),
                        date = date,
                        time = if (date == null) null else time,
                        remind = if (date == null || time == null) null else remind,
                        priority = priority,
                        project = project.trim(),
                        repeat = if (date == null) "" else repeat,
                        files = uz.pat.kotib.tasks.TaskFiles.join(files),
                    ),
                )
            }) { Text("Saqlash") }
        },
        dismissButton = {
            Row {
                if (initial.id != 0L) TextButton(enabled = !recording, onClick = { cancel(onDelete) }) { Text("O'chirish", color = ExpenseRed) }
                TextButton(onClick = { cancel(onDismiss) }) { Text("Bekor") }
            }
        },
    )
}

@Composable
private fun SubLabel(text: String) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
}
