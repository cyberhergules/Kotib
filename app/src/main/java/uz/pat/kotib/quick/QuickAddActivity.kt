package uz.pat.kotib.quick

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.R
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Category
import uz.pat.kotib.data.Debt
import uz.pat.kotib.data.DebtKind
import uz.pat.kotib.data.Expense
import uz.pat.kotib.data.Task
import uz.pat.kotib.tasks.QuickParse
import uz.pat.kotib.tasks.TaskOps
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.grouped
import uz.pat.kotib.util.som
import uz.pat.kotib.widget.KotibWidget
import java.time.LocalDate

/**
 * Tezkor kiritish: tezkor sozlamalar plitkasi, vidjet va bildirishnomadan ochiladi.
 * Harajat: kategoriya → summa (o'z raqam klaviaturasi) → to'lov turi (standart: Naqd).
 * Vazifa: bitta qator + sana/vaqt/muhimlik.
 */
class QuickAddActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_CATEGORY = "category"
        const val EXTRA_TEXT = "text"
        const val MODE_EXPENSE = "expense"
        const val MODE_TASK = "task"
        /** Kategoriyalar ichidagi maxsus "Qarz" plitkasi */
        const val DEBT = "__QARZ__"

        fun intent(ctx: Context, mode: String? = null, category: String? = null): Intent =
            Intent(ctx, QuickAddActivity::class.java)
                .apply {
                    if (mode != null) putExtra(EXTRA_MODE, mode)
                    if (category != null) putExtra(EXTRA_CATEGORY, category)
                }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val mode = intent.getStringExtra(EXTRA_MODE) ?: prefs.quickLastMode
        val cat = intent.getStringExtra(EXTRA_CATEGORY)
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty().take(300)
        setContent { KotibTheme { Sheet(mode, cat, text) { finish() } } }
    }

    @Composable
    private fun Sheet(startMode: String, startCategory: String?, startText: String, close: () -> Unit) {
        val prefs = remember { Prefs(applicationContext) }
        var mode by remember { mutableStateOf(startMode) }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x80000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 14.dp)) {
                    // tutqich
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Kotib", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Segmented(mode) {
                            mode = it
                            prefs.quickLastMode = it
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    AnimatedContent(targetState = mode, label = "mode") { m ->
                        if (m == MODE_TASK) TaskPane(startText, close) else ExpensePane(startCategory, close)
                    }
                }
            }
        }
    }

    @Composable
    private fun Segmented(mode: String, onChange: (String) -> Unit) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(3.dp),
        ) {
            listOf(MODE_EXPENSE to "Harajat", MODE_TASK to "Vazifa").forEach { (id, label) ->
                val sel = id == mode
                Text(
                    label,
                    fontSize = 14.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onChange(id) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }

    // ======================= Harajat =======================

    @Composable
    private fun ExpensePane(startCategory: String?, close: () -> Unit) {
        val dao = remember { AppDb.get(applicationContext).dao() }
        val prefs = remember { Prefs(applicationContext) }
        val categories by dao.categories().collectAsState(initial = emptyList())
        val scope = rememberCoroutineScope()

        // null — kategoriya tanlanmoqda; "" — kategoriyasiz
        var category by remember { mutableStateOf(startCategory) }
        var amount by remember { mutableStateOf("") }
        var pay by remember { mutableStateOf(prefs.defaultPay) }
        var note by remember { mutableStateOf("") }
        var day by remember { mutableStateOf(LocalDate.now()) }
        val cards = remember { prefs.cardMap }

        val cat = category
        if (cat == null) {
            Column {
                uz.pat.kotib.ui.VoiceHoldButton(
                    mode = uz.pat.kotib.voice.VoiceInbox.MODE_MONEY,
                    hint = "«yo'l haqqi uchun 35 ming so'm chiqim»",
                    onQueued = close,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                Text("Nimaga sarfladingiz?", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    CategoryTiles(categories + Category(DEBT, "🤝", 999)) { category = it.name }
                }
                TextButton(onClick = { category = "" }, modifier = Modifier.align(Alignment.End)) {
                    Text("Kategoriyasiz davom etish")
                }
            }
            return
        }

        if (cat == DEBT) {
            DebtPane(onBack = { category = null }, close = close)
            return
        }

        val c = categories.firstOrNull { it.name == cat }
        val value = amount.toLongOrNull() ?: 0L
        Column {
            // Tanlangan kategoriya (bosilsa — qayta tanlash)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { category = null },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        (c?.emoji ?: "❔") + "  " + (c?.name ?: "Kategoriyasiz") + "  ✎",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontSize = 14.sp,
                    )
                }
            }
            // Summa
            Text(
                if (value > 0) value.grouped() else "0",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                color = if (value > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                textAlign = TextAlign.Center,
            )
            Text("so'm", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            // Tez summalar
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5_000L, 10_000L, 20_000L, 50_000L, 100_000L).forEach { q ->
                    Chip(q.grouped(), false) { amount = q.toString() }
                }
            }
            Spacer(Modifier.height(8.dp))
            // To'lov turi
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("💵 Naqd", pay == "NAQD") { pay = "NAQD" }
                cards.forEach { (last4, name) -> Chip("💳 $name", pay == last4) { pay = last4 } }
                if (cards.isEmpty()) Chip("💳 Karta", pay != "NAQD") { pay = "KARTA" }
            }
            Spacer(Modifier.height(6.dp))
            DayChips(day) { day = it }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("Qayerga / izoh (ixtiyoriy)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Spacer(Modifier.height(8.dp))
            Keypad(
                onDigit = { d -> if (amount.length < 11 && !(amount.isEmpty() && d.startsWith("0"))) amount += d },
                onBack = { amount = amount.dropLast(1) },
            )
            Spacer(Modifier.height(10.dp))
            Button(
                enabled = value > 0,
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            dao.insertExpense(
                                Expense(
                                    amount = value,
                                    category = cat.ifEmpty { null },
                                    merchant = note.trim(),
                                    card = if (pay == "KARTA") null else pay,
                                    source = "MANUAL",
                                    timestamp = dayTimestamp(day),
                                ),
                            )
                        }
                        KotibWidget.refresh(applicationContext)
                        Toast.makeText(applicationContext, "✓ ${value.som()} · ${c?.name ?: "harajat"}", Toast.LENGTH_SHORT).show()
                        close()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Saqlash", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    // ======================= Qarz =======================

    @Composable
    private fun DebtPane(onBack: () -> Unit, close: () -> Unit) {
        val dao = remember { AppDb.get(applicationContext).dao() }
        val debts by dao.debts().collectAsState(initial = emptyList())
        val scope = rememberCoroutineScope()
        val focusManager = LocalFocusManager.current
        var kind by remember { mutableStateOf(DebtKind.LENT) }
        var name by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        val value = amount.toLongOrNull() ?: 0L
        val known = debts.sortedByDescending { it.timestamp }.map { it.person.trim() }
            .distinctBy { it.lowercase() }
            .filter { name.isBlank() || (it.contains(name.trim(), ignoreCase = true) && !it.equals(name.trim(), true)) }
            .take(6)

        Column {
            Surface(onClick = onBack, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("🤝  Qarz  ✎", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 14.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(DebtKind.LENT, DebtKind.BORROWED, DebtKind.GOT_BACK, DebtKind.PAID_BACK).forEach { k ->
                    Chip(DebtKind.title(k), kind == k) { kind = k }
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text(if (kind == DebtKind.LENT || kind == DebtKind.GOT_BACK) "Kimga / kim (ism)" else "Kimdan / kimga (ism)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (known.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    known.forEach { n ->
                        Chip("👤 $n", false) {
                            name = n
                            focusManager.clearFocus()
                        }
                    }
                }
            }
            Text(
                if (value > 0) value.grouped() else "0",
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                color = if (value > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                textAlign = TextAlign.Center,
            )
            Text("so'm", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Keypad(
                onDigit = { d ->
                    focusManager.clearFocus()
                    if (amount.length < 11 && !(amount.isEmpty() && d.startsWith("0"))) amount += d
                },
                onBack = { amount = amount.dropLast(1) },
            )
            Spacer(Modifier.height(10.dp))
            Button(
                enabled = value > 0 && name.isNotBlank(),
                onClick = {
                    val person = name.trim()
                    scope.launch {
                        withContext(Dispatchers.IO) { dao.insertDebt(Debt(person = person, amount = value, kind = kind)) }
                        Toast.makeText(applicationContext, "✓ ${DebtKind.title(kind)}: $person · ${value.som()}", Toast.LENGTH_SHORT).show()
                        close()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Saqlash", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }

    /** Bugun / Kecha / 📅 boshqa sana */
    @Composable
    private fun DayChips(day: LocalDate, onPick: (LocalDate) -> Unit) {
        val today = LocalDate.now()
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Bugun", day == today) { onPick(today) }
            Chip("Kecha", day == today.minusDays(1)) { onPick(today.minusDays(1)) }
            val custom = day != today && day != today.minusDays(1)
            Chip(if (custom) "📅 " + T.dayTitle(day) else "📅 Sana…", custom) {
                android.app.DatePickerDialog(this@QuickAddActivity, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, day.year, day.monthValue - 1, day.dayOfMonth)
                    .apply { datePicker.maxDate = System.currentTimeMillis() }
                    .show()
            }
        }
    }

    private fun dayTimestamp(day: LocalDate): Long =
        if (day == LocalDate.now()) System.currentTimeMillis()
        else day.atTime(java.time.LocalTime.now()).atZone(T.zone).toInstant().toEpochMilli()

    @Composable
    private fun CategoryTiles(categories: List<Category>, onPick: (Category) -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { c ->
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onPick(c) }
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(c.emoji, fontSize = 26.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(if (c.name == DEBT) "Qarz" else c.name, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    @Composable
    private fun Keypad(onDigit: (String) -> Unit, onBack: () -> Unit) {
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "000", "0", "⌫")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            keys.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { k ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { if (k == "⌫") onBack() else onDigit(k) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(k, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(50),
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 13.sp)
        }
    }

    // ======================= Vazifa =======================

    @Composable
    private fun TaskPane(startText: String, close: () -> Unit) {
        val scope = rememberCoroutineScope()
        var title by remember { mutableStateOf(startText) }
        var day by remember { mutableStateOf(0) } // 0 bugun, 1 ertaga, -1 sanasiz
        var time by remember { mutableStateOf<String?>(null) }
        var priority by remember { mutableStateOf(0) }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        var files by remember { mutableStateOf(emptyList<String>()) }
        val added = remember { mutableListOf<String>() }
        var recording by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf(false) }
        // Saqlamasdan yopilsa — qo'shilgan fayllarni o'chiramiz
        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose {
                if (!saved && added.isNotEmpty()) {
                    val drop = added.toList()
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { uz.pat.kotib.tasks.TaskFiles.cleanup(applicationContext, drop) }
                }
            }
        }

        fun save() {
            if (title.isBlank() || recording) return
            saved = true
            val p = QuickParse.parse(title)
            val today = LocalDate.now()
            val rep = p.repeat.ifEmpty { if (day == 2) "DAILY" else "" }
            val date = p.date ?: when (day) {
                0, 2 -> today
                1 -> today.plusDays(1)
                else -> if (rep.isNotEmpty()) today else null
            }
            val task = Task(
                title = p.title.ifBlank { title.trim() },
                date = date?.toString(),
                time = p.time ?: time,
                priority = maxOf(p.priority, priority),
                project = p.project,
                repeat = if (date == null) "" else rep,
                files = uz.pat.kotib.tasks.TaskFiles.join(files),
            )
            scope.launch {
                withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { TaskOps.save(applicationContext, task) }
                Toast.makeText(applicationContext, (if (rep == "DAILY" || rep == "WORKDAYS") "✓ Har kuni: " else "✓ Vazifa: ") + task.title, Toast.LENGTH_SHORT).show()
                close()
            }
        }

        Column {
            uz.pat.kotib.ui.VoiceHoldButton(
                mode = uz.pat.kotib.voice.VoiceInbox.MODE_TASK,
                hint = "«ertaga 10:00 da uchrashuv, 9:00 da eslatilsin»",
                onQueued = close,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Nima qilish kerak?") },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Bugun", day == 0) { day = 0 }
                Chip("Ertaga", day == 1) { day = 1 }
                Chip("↻ Har kuni", day == 2) { day = 2 }
                Chip("Sanasiz", day == -1) { day = -1 }
                Chip(if (time != null) "🕒 $time" else "🕒 Vaqt", time != null) {
                    val now = java.time.LocalTime.now()
                    TimePickerDialog(this@QuickAddActivity, { _, h, m -> time = T.hm(h, m) }, now.hour + 1, 0, true).show()
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Oddiy", priority == 0) { priority = 0 }
                Chip("🟠 O'rta", priority == 1) { priority = 1 }
                Chip("🔴 Muhim", priority == 2) { priority = 2 }
            }
            Text(
                if (day == 2) "Har kuni ro'yxatda turadi, har kuni \"qildim\" deb belgilaysiz." else "Matnda ham yozsa bo'ladi: \"ertaga 15:00\", \"juma\", \"!\" — muhim, \"#ish\" — teg",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (day != 2) {
                Spacer(Modifier.height(10.dp))
                uz.pat.kotib.ui.AttachmentEditor(files = files, onFiles = { files = it }, added = added, onRecording = { recording = it })
            }
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = title.isNotBlank() && !recording,
                onClick = { save() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("Vazifani qo'shish", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}
