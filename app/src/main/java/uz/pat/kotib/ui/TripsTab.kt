package uz.pat.kotib.ui

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.WorkTrip
import uz.pat.kotib.data.imageList
import uz.pat.kotib.trips.Ocr
import uz.pat.kotib.trips.Reports
import uz.pat.kotib.trips.TripRepo
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.som
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Skrinshotning kichik ko'rinishi */
@Composable
fun Thumb(path: String, size: Dp, onClick: (() -> Unit)? = null) {
    var bmp by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) {
        bmp = withContext(Dispatchers.IO) { TripRepo.thumb(path, 240)?.asImageBitmap() }
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Text("🖼")
    }
}

/** Rasmni to'liq ekranda ko'rish */
@Composable
fun ImageViewer(path: String, onDismiss: () -> Unit) {
    var bmp by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) { bmp = withContext(Dispatchers.IO) { TripRepo.thumb(path, 1400)?.asImageBitmap() } }
    Dialog(onDismissRequest = onDismiss) {
        Box(Modifier.fillMaxWidth().clickable { onDismiss() }, contentAlignment = Alignment.Center) {
            val b = bmp
            if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
            else Text("Yuklanmoqda…")
        }
    }
}

@Composable
fun TripsTab() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var month by remember { mutableStateOf(YearMonth.now()) }
    val trips by remember(month) { dao.trips(T.monthStart(month), T.monthEnd(month)) }.collectAsState(initial = emptyList())
    val pendingAll by remember { dao.pendingCompensation() }.collectAsState(initial = 0L)
    var editing by remember { mutableStateOf<WorkTrip?>(null) }
    var importing by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            var noAmount = 0
            withContext(Dispatchers.IO) {
                uris.forEach { uri ->
                    val path = TripRepo.copyImage(ctx, uri) ?: return@forEach
                    val time = TripRepo.imageTime(ctx, uri)
                    val amount = Ocr.amount(Ocr.text(ctx, uri)) ?: 0L
                    if (amount == 0L) noAmount++
                    TripRepo.save(
                        ctx,
                        WorkTrip(timestamp = time, amount = amount, images = path),
                        alsoExpense = prefs.tripsToExpenses && amount > 0,
                    )
                }
            }
            importing = false
            val msg = "${uris.size} ta skrinshot qo'shildi" +
                (if (noAmount > 0) ". $noAmount tasida summani o'qib bo'lmadi — bosib kiriting." else ". Summalarni tekshirib chiqing.")
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    val total = trips.sumOf { it.amount }
    val pendingMonth = trips.filter { !it.compensated }.sumOf { it.amount }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { month = month.minusMonths(1) }) { Text("◀") }
                Text(T.monthName(month), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                TextButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.now()) { Text("▶") }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("Shu oy (${trips.size} ta)", total.som(), Modifier.weight(1f))
                StatCard("Qoplanmagan", pendingMonth.som(), Modifier.weight(1f))
            }
        }
        if (pendingAll > pendingMonth) {
            item {
                Text(
                    "Barcha oylar bo'yicha qoplanmagan: ${pendingAll.som()}",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    enabled = !importing,
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                ) { Text(if (importing) "O'qilmoqda…" else "📷 Skrinshotlardan") }
                OutlinedButton(onClick = {
                    editing = WorkTrip(timestamp = System.currentTimeMillis(), amount = 0)
                }) { Text("+ Qo'lda") }
                OutlinedButton(onClick = { report = true }) { Text("📤 Buxgalterga") }
                if (pendingMonth > 0) OutlinedButton(onClick = { confirmAll = true }) { Text("✓ Hammasi qoplandi") }
            }
        }
        if (trips.isEmpty()) {
            item {
                Text(
                    "Safar yo'q",
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(trips, key = { it.id }) { t ->
            Row(
                Modifier.fillMaxWidth().clickable { editing = t }.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val img = t.imageList().firstOrNull()
                if (img != null) Thumb(img, 48.dp) else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Text("🚕", fontSize = 24.sp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${T.dayTitle(T.toDate(t.timestamp))} · ${T.time(t.timestamp)}", fontWeight = FontWeight.Medium)
                    Text(
                        listOf(t.route, if (t.compensated) "✅ Qoplangan" else "⏳ Kutilmoqda").filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    if (t.amount > 0) t.amount.som() else "summa?",
                    fontWeight = FontWeight.SemiBold,
                    color = if (t.amount > 0) MaterialTheme.colorScheme.onSurface else ExpenseRed,
                )
            }
            HorizontalDivider()
        }
        item { Spacer(Modifier.height(40.dp)) }
    }

    editing?.let { t ->
        TripDialog(
            initial = t,
            defaultAlsoExpense = if (t.id == 0L) prefs.tripsToExpenses else t.expenseId != null,
            onDismiss = { editing = null },
            onSave = { trip, also ->
                editing = null
                scope.launch { withContext(Dispatchers.IO) { TripRepo.save(ctx, trip, also) } }
            },
            onDelete = {
                editing = null
                scope.launch { withContext(Dispatchers.IO) { TripRepo.delete(ctx, t) } }
            },
        )
    }

    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Kompensatsiya olindimi?") },
            text = { Text("${T.monthName(month)} oyidagi barcha qoplanmagan safarlar (${pendingMonth.som()}) \"Qoplangan\" deb belgilanadi.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAll = false
                    val now = System.currentTimeMillis()
                    val list = trips.filter { !it.compensated }
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            list.forEach { dao.upsertTrip(it.copy(compensated = true, compensatedAt = now)) }
                        }
                    }
                }) { Text("Ha, belgilash") }
            },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Bekor") } },
        )
    }

    if (report) ReportDialog(month, defaultWork = false, defaultTrips = true) { report = false }
}

@Composable
private fun TripDialog(
    initial: WorkTrip,
    defaultAlsoExpense: Boolean,
    onDismiss: () -> Unit,
    onSave: (WorkTrip, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    var amount by remember { mutableStateOf(if (initial.amount > 0) initial.amount.toString() else "") }
    var route by remember { mutableStateOf(initial.route) }
    var note by remember { mutableStateOf(initial.note) }
    var ts by remember { mutableStateOf(initial.timestamp) }
    var images by remember { mutableStateOf(initial.imageList()) }
    var compensated by remember { mutableStateOf(initial.compensated) }
    var also by remember { mutableStateOf(defaultAlsoExpense) }
    var viewer by remember { mutableStateOf<String?>(null) }

    val addImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            TripRepo.copyImage(ctx, uri)?.let { images = images + it }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Ish safari (taksi)" else "Safarni tahrirlash") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    amount,
                    { v -> amount = v.filter { it.isDigit() }.take(9) },
                    label = { Text("Summa (so'm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                val date = T.toDate(ts)
                OutlinedButton(onClick = {
                    DatePickerDialog(ctx, { _, y, m, d ->
                        val time = Instant.ofEpochMilli(ts).atZone(T.zone).toLocalTime()
                        ts = LocalDate.of(y, m + 1, d).atTime(time).atZone(T.zone).toInstant().toEpochMilli()
                    }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("📅 ${T.dayTitle(date)} · ${T.time(ts)}")
                }
                OutlinedTextField(route, { route = it }, label = { Text("Qayerdan → qayerga") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Izoh (masalan: mijozga)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("Skrinshotlar", fontWeight = FontWeight.SemiBold)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    images.forEach { p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Thumb(p, 64.dp) { viewer = p }
                            TextButton(onClick = { images = images - p }) { Text("✕", color = ExpenseRed) }
                        }
                    }
                    OutlinedButton(onClick = {
                        addImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text("+ Rasm") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Kompensatsiya olindi", modifier = Modifier.weight(1f))
                    Switch(checked = compensated, onCheckedChange = { compensated = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Harajatlarga ham yozish")
                        Text("Yo'l haqqi, naqd", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = also, onCheckedChange = { also = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = amount.toLongOrNull() ?: 0L
                onSave(
                    initial.copy(
                        amount = a,
                        route = route.trim(),
                        note = note.trim(),
                        timestamp = ts,
                        images = images.joinToString("\n"),
                        compensated = compensated,
                        compensatedAt = if (compensated) (initial.compensatedAt ?: System.currentTimeMillis()) else null,
                    ),
                    also,
                )
            }) { Text("Saqlash") }
        },
        dismissButton = {
            Row {
                if (initial.id != 0L) TextButton(onClick = onDelete) { Text("O'chirish", color = ExpenseRed) }
                TextButton(onClick = onDismiss) { Text("Bekor") }
            }
        },
    )
    viewer?.let { ImageViewer(it) { viewer = null } }
}

/** Buxgalterga oylik hisobot yuborish oynasi */
@Composable
fun ReportDialog(month: YearMonth, defaultWork: Boolean, defaultTrips: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(prefs.employeeName) }
    var work by remember { mutableStateOf(defaultWork) }
    var trips by remember { mutableStateOf(defaultTrips) }
    var busy by remember { mutableStateOf(false) }

    fun toTelegram() {
        prefs.employeeName = name.trim()
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Reports.telegram(ctx, Reports.load(ctx, month, work, trips)) }
                Toast.makeText(ctx, "✈ Telegramga yuborildi", Toast.LENGTH_SHORT).show()
                onDismiss()
            } catch (e: Exception) {
                Toast.makeText(ctx, "Telegram: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    fun send(pdf: Boolean) {
        prefs.employeeName = name.trim()
        busy = true
        scope.launch {
            try {
                val d = withContext(Dispatchers.IO) { Reports.load(ctx, month, work, trips) }
                val file = if (pdf) withContext(Dispatchers.IO) { Reports.pdf(ctx, d) } else null
                Reports.share(ctx, d, file)
                onDismiss()
            } catch (e: Exception) {
                Toast.makeText(ctx, "Xatolik: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("📤 Hisobot · ${T.monthName(month)}") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Ism familiyangiz") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = trips, onCheckedChange = { trips = it })
                    Text("Ish yo'li harajatlari (taksi)")
                }
                androidx.compose.material3.Button(
                    enabled = !busy && (work || trips),
                    onClick = { toTelegram() },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(if (prefs.tgChat != 0L) "✈ Telegram · @${prefs.tgBot}" else "✈ Telegram") }
                if (busy) Text("Yuborilmoqda…", modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && (work || trips), onClick = { send(pdf = true) }) { Text("📄 PDF") }
        },
        dismissButton = {
            Row {
                TextButton(enabled = !busy && (work || trips), onClick = { send(pdf = false) }) { Text("💬 Matn") }
                TextButton(onClick = onDismiss) { Text("Bekor") }
            }
        },
    )
}
