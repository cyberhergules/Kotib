package uz.pat.kotib.ui

import android.Manifest
import uz.pat.kotib.util.Prefs
import androidx.core.content.ContextCompat
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
        ListRow("Ijtimoiy tarmoqlar", "Pauza, uyqu vaqti, kunlik limitlar", "📵", onClick = { nav(MainActivity.SCREEN_LIMITS) })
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
            item { WakeCheckCard() }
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
            item { ScreenTitle("Ijtimoiy tarmoqlar", "Diqqat, uyqu vaqti va kunlik limitlar") }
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
            item { FocusSection(usage, tick) }
            item { SectionTitle("Kunlik limitlar") }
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

// ======================= Diqqat: ijtimoiy tarmoqlardan uzoqlashish =======================

@Composable
private fun FocusSection(usage: Map<String, Long>, tick: Int) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var apps by remember { mutableStateOf(prefs.focusApps) }
    var bedOn by remember { mutableStateOf(prefs.bedOn) }
    var bedStart by remember { mutableStateOf(prefs.bedStart) }
    var bedEnd by remember { mutableStateOf(prefs.bedEnd) }
    var pauseOn by remember { mutableStateOf(prefs.pauseOn) }
    var pauseSec by remember { mutableIntStateOf(prefs.pauseSeconds) }
    var session by remember { mutableIntStateOf(prefs.sessionMinutes) }
    var breakOn by remember { mutableStateOf(prefs.breakOn) }
    var breakStart by remember { mutableStateOf(prefs.breakStart) }
    var breakEnd by remember { mutableStateOf(prefs.breakEnd) }
    var breakEvery by remember { mutableIntStateOf(prefs.breakEvery) }
    var breakLen by remember { mutableIntStateOf(prefs.breakLen) }
    var picking by remember { mutableStateOf(false) }
    var night by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(tick, apps) {
        if (Perms.usage(ctx)) night = withContext(Dispatchers.Default) { uz.pat.kotib.limits.Focus.lastNightMinutes(ctx, prefs) }
    }
    // O'rnatilgan ijtimoiy tarmoqlar — birinchi marta o'zi taklif qilinadi
    LaunchedEffect(Unit) {
        if (apps.isEmpty() && prefs.once("focus_suggest_v1")) {
            val installed = uz.pat.kotib.limits.Focus.SUGGESTED.filter {
                try { ctx.packageManager.getApplicationInfo(it, 0); true } catch (_: Exception) { false }
            }.toSet()
            if (installed.isNotEmpty()) {
                apps = installed
                prefs.focusApps = installed
            }
        }
    }
    fun restart() = UsageCalc.start(ctx)
    val todayMin = apps.sumOf { usage[it] ?: 0L } / 60_000L

    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            StatCard("Bugun ijtimoiy tarmoqlarda", uz.pat.kotib.limits.Focus.format(todayMin), Modifier.weight(1f))
            StatCard("Kecha tunda (${prefs.bedStart} dan)", night?.let { uz.pat.kotib.limits.Focus.format(it) } ?: "—", Modifier.weight(1f))
        }
        Text("Chalg'ituvchi ilovalar", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            apps.forEach { pkg ->
                val name = remember(pkg) { uz.pat.kotib.limits.Focus.label(ctx, pkg) }
                Pill("$name  ✕", true) {
                    apps = apps - pkg
                    prefs.focusApps = apps
                }
            }
            Pill("+ Ilova", false) { picking = true }
        }

        // ---- Uyqu vaqti ----
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("🌙 Uyqu vaqti", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    "Shu vaqtda yuqoridagi ilovalar ochilmaydi. 30 soniya kutib, kechasiga 2 marta 5 daqiqa ruxsat olish mumkin. 30 daqiqa oldin eslatadi.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = bedOn, onCheckedChange = { bedOn = it; prefs.bedOn = it; restart() })
        }
        if (bedOn) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                Pill("Boshlanishi $bedStart", false) {
                    val t = bedStart.split(":")
                    TimePickerDialog(ctx, { _, h, m -> bedStart = T.hm(h, m); prefs.bedStart = bedStart }, t[0].toInt(), t[1].toInt(), true).show()
                }
                Pill("Tugashi $bedEnd", false) {
                    val t = bedEnd.split(":")
                    TimePickerDialog(ctx, { _, h, m -> bedEnd = T.hm(h, m); prefs.bedEnd = bedEnd }, t[0].toInt(), t[1].toInt(), true).show()
                }
            }
        }

        // ---- Tungi tanaffus ----
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("⏳ Tanaffus", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("$breakStart–$breakEnd · har $breakEvery daq → $breakLen daq", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = breakOn, onCheckedChange = { breakOn = it; prefs.breakOn = it; restart() })
        }
        if (breakOn) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                Pill(breakStart, false) {
                    val t = breakStart.split(":")
                    TimePickerDialog(ctx, { _, h, m -> breakStart = T.hm(h, m); prefs.breakStart = breakStart }, t[0].toInt(), t[1].toInt(), true).show()
                }
                Pill(breakEnd, false) {
                    val t = breakEnd.split(":")
                    TimePickerDialog(ctx, { _, h, m -> breakEnd = T.hm(h, m); prefs.breakEnd = breakEnd }, t[0].toInt(), t[1].toInt(), true).show()
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 15, 20).forEach { v -> Pill("$v daq", breakEvery == v) { breakEvery = v; prefs.breakEvery = v } }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 2, 3, 5).forEach { v -> Pill("⏸ $v daq", breakLen == v) { breakLen = v; prefs.breakLen = v } }
            }
        }

        // ---- Pauza ----
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("⏸ Ochishdan oldin pauza", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    "Ilovani ochganingizda $pauseSec soniya nafas oling, keyin \"Rostdan ham kerakmi?\" deb so'raydi. " +
                        "Ochsangiz, $session daqiqadan keyin yana so'raydi.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = pauseOn, onCheckedChange = { pauseOn = it; prefs.pauseOn = it; restart() })
        }
        if (pauseOn) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 20).forEach { v -> Pill("$v soniya", pauseSec == v) { pauseSec = v; prefs.pauseSeconds = v } }
                listOf(10, 15, 30).forEach { v -> Pill("$v daq sessiya", session == v) { session = v; prefs.sessionMinutes = v } }
            }
        }
        Text(
            "💡 Qo'shimcha maslahat: telefonni kechasi karavotdan uzoqda zaryadlang, ertalab budilnik uchun esa uni o'chirishga turishga majbur bo'lasiz.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
    }

    if (picking) {
        AppPickerDialog(
            onDismiss = { picking = false },
            onPick = { app ->
                picking = false
                apps = apps + app.pkg
                prefs.focusApps = apps
                restart()
            },
            title = "Chalg'ituvchi ilova",
        )
    }
}

// ======================= Budilnik: uyg'onish nazorati =======================

@Composable
private fun WakeCheckCard() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var on by remember { mutableStateOf(prefs.wakeCheck) }
    var minutes by remember { mutableIntStateOf(prefs.wakeMinutes) }
    var stage2 by remember { mutableStateOf(prefs.wakeSecondStage) }
    var stepsOk by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { stepsOk = it }

    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("☀️ Uyg'onish nazorati", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    "Budilnikni o'chirgach, $minutes daqiqa ichida turganingizni tekshiradi: telefonni ishlatish, qulfdan ochish, internet, " +
                        "qadamlar va qimirlash. Belgi bo'lmasa — budilnik yana chaladi (ko'pi bilan 2 marta).",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = on, onCheckedChange = { on = it; prefs.wakeCheck = it })
        }
        if (on) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                listOf(3, 5, 10).forEach { m -> Pill("$m daqiqa", minutes == m) { minutes = m; prefs.wakeMinutes = m } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Qayta uxlab qolmaslik", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Turganingizdan keyin yana 10 daqiqa kuzatadi: telefon jim yotsa va qimirlamasangiz — yana chaladi.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = stage2, onCheckedChange = { stage2 = it; prefs.wakeSecondStage = it })
            }
            if (!stepsOk) {
                InfoCard("Qadamlarni sanash uchun \"Jismoniy faollik\" ruxsatini bering — shunda yurganingiz ham hisobga olinadi.", "Ruxsat") {
                    launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                }
            }
            if (!Perms.usage(ctx)) {
                InfoCard("Ilovalardan foydalanganingizni sezish uchun \"Foydalanish ma'lumotlari\" ruxsati kerak.", "Ochish") {
                    Perms.open(ctx, Perms.usageIntent())
                }
            }
        }
    }
}
