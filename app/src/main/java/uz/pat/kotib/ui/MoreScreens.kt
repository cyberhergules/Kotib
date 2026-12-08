package uz.pat.kotib.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.MainActivity
import uz.pat.kotib.alarm.AlarmScheduler
import uz.pat.kotib.data.Alarm
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.AppLimit
import uz.pat.kotib.limits.UsageCalc
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.T
import uz.pat.kotib.widget.KotibWidget

// ======================= "Yana" menyusi =======================

@Composable
fun MoreScreen(nav: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Yana")
        ListRow("Budilnik", "Uyg'otish va eslatmalar", "⏰", onClick = { nav(MainActivity.SCREEN_ALARMS) })
        HorizontalDivider()
        ListRow("Joy eslatmalari", "Biror joyga borganda eslatish", "📍", onClick = { nav(MainActivity.SCREEN_PLACES) })
        HorizontalDivider()
        ListRow("Ilova limitlari", "Reels va o'yinlarga vaqt chegarasi", "📵", onClick = { nav(MainActivity.SCREEN_LIMITS) })
        HorizontalDivider()
        ListRow("Dam olish tavsiyalari", "Kino, ko'rgazma, shourumlar", "🎬", onClick = { nav(MainActivity.SCREEN_RECS) })
        HorizontalDivider()
        ListRow("Sozlamalar", "Ruxsatlar, kartalar, kategoriyalar", "⚙️", onClick = { nav(MainActivity.SCREEN_SETTINGS) })
        HorizontalDivider()
        Spacer(Modifier.height(24.dp))
        Text(
            "Kotib v0.1 · faqat sizning telefoningizda ishlaydi, ma'lumotlar hech qayerga yuborilmaydi.",
            modifier = Modifier.padding(16.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ======================= Budilnik =======================

private fun daysText(mask: Int): String = when (mask) {
    0 -> "Bir marta"
    127 -> "Har kuni"
    31 -> "Ish kunlari"
    96 -> "Dam olish kunlari"
    else -> T.weekdaysShort.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(", ")
}

@Composable
fun AlarmsScreen() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val alarms by remember { dao.alarms() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Alarm?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val fullScreenOk = remember(tick) { Perms.fullScreen(ctx) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val notifOk = remember(tick) { Perms.notifications(ctx) }

    fun save(a: Alarm) = scope.launch {
        withContext(Dispatchers.IO) {
            val id = dao.upsertAlarm(a)
            val saved = if (a.id == 0L) a.copy(id = id) else a
            AlarmScheduler.schedule(ctx, saved)
        }
        KotibWidget.refresh(ctx)
    }

    fun pickTime(initial: Alarm?) {
        val h = initial?.hour ?: 7
        val m = initial?.minute ?: 0
        TimePickerDialog(ctx, { _, hh, mm ->
            editing = (initial ?: Alarm(hour = hh, minute = mm, days = 127, skipOffDays = true)).copy(hour = hh, minute = mm)
        }, h, m, true).show()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { ScreenTitle("Budilnik") }
            if (!notifOk && Build.VERSION.SDK_INT >= 33) {
                item {
                    InfoCard("Budilnik ko'rinishi uchun bildirishnoma ruxsati kerak.", "Ruxsat", warn = true) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            if (!fullScreenOk) {
                item {
                    InfoCard("Qulflangan ekranda budilnik to'liq chiqishi uchun ruxsat bering.", "Ochish", warn = true) {
                        Perms.open(ctx, Perms.fullScreenIntent(ctx))
                    }
                }
            }
            if (alarms.isEmpty()) {
                item {
                    Text(
                        "Hali budilnik yo'q. Pastdagi tugma bilan qo'shing.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(alarms, key = { it.id }) { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { editing = a }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(T.hm(a.hour, a.minute), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Text(
                            listOf(daysText(a.days), if (a.skipOffDays) "bayramda jim" else "", a.label).filter { it.isNotBlank() }.joinToString(" · "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = a.enabled, onCheckedChange = { on -> save(a.copy(enabled = on)) })
                }
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { pickTime(null) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Budilnik") }
    }

    editing?.let { a ->
        var label by remember(a) { mutableStateOf(a.label) }
        var days by remember(a) { mutableIntStateOf(a.days) }
        var skipOff by remember(a) { mutableStateOf(a.skipOffDays) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = {
                Text(
                    "⏰ " + T.hm(a.hour, a.minute),
                    modifier = Modifier.clickable { pickTime(a) },
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column {
                    Text("Vaqtni o'zgartirish uchun soatni bosing", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(label, { label = it }, label = { Text("Nomi (masalan: Ishga)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Text("Takrorlash", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 6.dp)) {
                        T.weekdaysShort.forEachIndexed { i, d ->
                            val bit = 1 shl i
                            Pill(d, days and bit != 0) { days = days xor bit }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Pill("Bir marta", days == 0) { days = 0 }
                        Pill("Har kuni", days == 127) { days = 127 }
                        Pill("Ish kunlari", days == 31) { days = 31 }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Dam olish va bayram kunlari jim", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Kalendarda dam deb belgilangan kunlar, bayramlar va ko'chirilgan dam olish kunlarida chalinmaydi",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = skipOff, onCheckedChange = { skipOff = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    save(a.copy(label = label.trim(), days = days, enabled = true, skipOffDays = skipOff))
                    editing = null
                }) { Text("Saqlash") }
            },
            dismissButton = {
                Row {
                    if (a.id != 0L) {
                        TextButton(onClick = {
                            editing = null
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    AlarmScheduler.cancel(ctx, a)
                                    dao.deleteAlarm(a)
                                }
                                KotibWidget.refresh(ctx)
                            }
                        }) { Text("O'chirish", color = ExpenseRed) }
                    }
                    TextButton(onClick = { editing = null }) { Text("Bekor") }
                }
            },
        )
    }
}

// ======================= Ilova limitlari =======================

data class AppInfo(val pkg: String, val label: String)

@Composable
fun LimitsScreen(nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val limits by remember { dao.limits() }.collectAsState(initial = emptyList())
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val usageOk = remember(tick) { Perms.usage(ctx) }
    val overlayOk = remember(tick) { Perms.overlay(ctx) }
    var usage by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AppLimit?>(null) }

    LaunchedEffect(tick, usageOk) {
        if (usageOk) usage = withContext(Dispatchers.Default) { UsageCalc.today(ctx).first }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { ScreenTitle("Ilova limitlari", "Ortiqcha vaqt sarflashdan asraydi") }
            if (!usageOk) {
                item {
                    InfoCard("\"Foydalanish ma'lumotlariga kirish\" ruxsati kerak. Ro'yxatdan Kotib'ni toping va yoqing.", "Ochish", warn = true) {
                        Perms.open(ctx, Perms.usageIntent())
                    }
                }
            }
            if (!overlayOk) {
                item {
                    InfoCard("Bloklash ishlashi uchun \"Boshqa ilovalar ustidan ko'rsatish\" ruxsati kerak.", "Ochish", warn = true) {
                        Perms.open(ctx, Perms.overlayIntent(ctx))
                    }
                }
            }
            if (limits.isEmpty()) {
                item {
                    Text(
                        "Masalan: Instagram — kuniga 30 daqiqa, limit tugasa bloklash. YouTube — 60 daqiqa, faqat ogohlantirish.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(limits, key = { it.packageName }) { l ->
                val usedMin = (usage[l.packageName] ?: 0L) / 60_000L
                ListRow(
                    title = l.label,
                    sub = (if (l.block) "⛔ Bloklash" else "🔔 Ogohlantirish") + " · bugun $usedMin / ${l.minutesPerDay} daq",
                    leading = if (usedMin >= l.minutesPerDay) "🔴" else "🟢",
                    onClick = { editing = l },
                )
                HorizontalDivider()
            }
            item {
                Text(
                    "💡 Limitlar kuzatilishi uchun Kotib fonda ishlaydi (yuqorida doimiy bildirishnoma ko'rinadi). " +
                        "Infinix'da Sozlamalar → Batareya → Kotib uchun \"Cheklamaslik\" ni tanlang.",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                TextButton(onClick = { nav(MainActivity.SCREEN_SETTINGS) }, modifier = Modifier.padding(start = 8.dp)) { Text("Sozlamalar") }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { picking = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Ilova") }
    }

    if (picking) {
        AppPickerDialog(
            onDismiss = { picking = false },
            onPick = { app ->
                picking = false
                editing = AppLimit(app.pkg, app.label, 30, true)
            },
        )
    }

    editing?.let { l ->
        var minutes by remember(l) { mutableStateOf(l.minutesPerDay.toString()) }
        var block by remember(l) { mutableStateOf(l.block) }
        val exists = limits.any { it.packageName == l.packageName }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(l.label) },
            text = {
                Column {
                    Text("Kunlik limit (daqiqa)", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        listOf(15, 30, 60, 120).forEach { m -> Pill("$m", minutes == m.toString()) { minutes = m.toString() } }
                    }
                    OutlinedTextField(
                        minutes,
                        { minutes = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("Daqiqa") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Limit tugaganda bloklash", fontWeight = FontWeight.SemiBold)
                            Text(
                                if (block) "Ilova ochilsa, ustidan to'siq chiqadi" else "Faqat ogohlantirish yuboriladi",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = block, onCheckedChange = { block = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = (minutes.toIntOrNull() ?: 0) > 0, onClick = {
                    val m = minutes.toIntOrNull() ?: return@TextButton
                    editing = null
                    scope.launch {
                        withContext(Dispatchers.IO) { dao.upsertLimit(l.copy(minutesPerDay = m, block = block)) }
                        UsageCalc.start(ctx)
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = {
                Row {
                    if (exists) {
                        TextButton(onClick = {
                            editing = null
                            scope.launch { withContext(Dispatchers.IO) { dao.deleteLimit(l) } }
                        }) { Text("O'chirish", color = ExpenseRed) }
                    }
                    TextButton(onClick = { editing = null }) { Text("Bekor") }
                }
            },
        )
    }
}

@Composable
fun AppPickerDialog(onDismiss: () -> Unit, onPick: (AppInfo) -> Unit, title: String = "Ilovani tanlang") {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                .filter { it.pkg != ctx.packageName }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }
        }
    }
    val shown = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Qidirish") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                if (apps.isEmpty()) Text("Yuklanmoqda…")
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown, key = { it.pkg }) { a ->
                        Text(
                            a.label,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Bekor") } },
    )
}
