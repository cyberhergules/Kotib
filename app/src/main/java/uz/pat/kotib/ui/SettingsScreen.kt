package uz.pat.kotib.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.Startup
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.Category
import uz.pat.kotib.sms.SmsParser
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.som

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        Startup.run(ctx)
    }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        tick++
        Startup.run(ctx)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Sozlamalar")

        // ---------------- Ko'rinish ----------------
        SectionTitle("Ko'rinish")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("📱 Tizim bo'yicha", ThemeState.mode == "system") { ThemeState.choose(ctx, "system") }
            Pill("☀️ Kunduzgi", ThemeState.mode == "light") { ThemeState.choose(ctx, "light") }
            Pill("🌙 Tungi (qora)", ThemeState.mode == "dark") { ThemeState.choose(ctx, "dark") }
        }

        // ---------------- Ish haftasi ----------------
        SectionTitle("Ish haftasi")
        var sixDay by remember { mutableStateOf(prefs.sixDayWeek) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("5 kunlik (Sh-Ya dam)", !sixDay) {
                sixDay = false
                prefs.sixDayWeek = false
                Startup.run(ctx)
            }
            Pill("6 kunlik (Ya dam)", sixDay) {
                sixDay = true
                prefs.sixDayWeek = true
                Startup.run(ctx)
            }
        }
        Text(
            "Kalendardagi dam olish kunlari va \"bayramda jim\" budilniklar shunga qarab hisoblanadi.",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---------------- Ruxsatlar ----------------
        SectionTitle("Ruxsatlar")
        val t = tick // holatni qayta o'qish uchun
        PermRow("💬 SMS o'qish", "Karta SMS'laridan harajat yozish", Perms.sms(ctx), t) {
            permLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
        }
        if (Build.VERSION.SDK_INT >= 33) {
            PermRow("🔔 Bildirishnomalar", "Harajat, budilnik, eslatmalar", Perms.notifications(ctx), t) {
                permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
        PermRow("📊 Foydalanish statistikasi", "Ilova limitlari uchun", Perms.usage(ctx), t) {
            Perms.open(ctx, Perms.usageIntent())
        }
        PermRow("🪟 Boshqa ilovalar ustida", "Limit tugaganda bloklash uchun", Perms.overlay(ctx), t) {
            Perms.open(ctx, Perms.overlayIntent(ctx))
        }
        PermRow("📍 Joylashuv", "Joy eslatmalari uchun", Perms.fineLocation(ctx), t) {
            permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        PermRow("📍 Joylashuv — har doim", "Ilova yopiq bo'lsa ham eslatish", Perms.bgLocation(ctx), t) {
            if (Perms.fineLocation(ctx)) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            else permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }
        PermRow("⏰ To'liq ekranli budilnik", "Qulflangan ekranda chiqishi", Perms.fullScreen(ctx), t) {
            Perms.open(ctx, Perms.fullScreenIntent(ctx))
        }
        PermRow("🔋 Batareya cheklovisiz", "Fonda to'xtab qolmasligi uchun", Perms.battery(ctx), t) {
            Perms.open(ctx, Perms.batteryIntent(ctx))
        }
        InfoCard(
            "Infinix (XOS) uchun qo'shimcha: Sozlamalar → Ilovalar → Kotib → Batareya → \"Cheklamaslik\", " +
                "hamda \"Avtomatik ishga tushish\" (Auto-start) ni yoqing. Aks holda telefon fon xizmatlarini o'chirib qo'yishi mumkin.",
            "Ilova sozlamalari",
        ) { Perms.open(ctx, Perms.appSettingsIntent(ctx)) }

        // ---------------- Kartalar ----------------
        SectionTitle("Kartalar va bank SMS'lari")
        CardsEditor(prefs)
        var senders by remember { mutableStateOf(prefs.senders) }
        OutlinedTextField(
            value = senders,
            onValueChange = { senders = it; prefs.senders = it },
            label = { Text("Bank jo'natuvchilari (ixtiyoriy)") },
            supportingText = { Text("Masalan: HUMO, UZCARD, 900. Bo'sh = hamma SMS tekshiriladi.") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        // ---------------- Tez kiritish ----------------
        SectionTitle("Tez kiritish (plitka va vidjet)")
        var defPay by remember { mutableStateOf(prefs.defaultPay) }
        Text(
            "Harajat tez kiritilganda standart to'lov turi:",
            modifier = Modifier.padding(horizontal = 16.dp),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("💵 Naqd", defPay == "NAQD") { defPay = "NAQD"; prefs.defaultPay = "NAQD" }
            prefs.cardMap.forEach { (last4, name) ->
                Pill("💳 $name", defPay == last4) { defPay = last4; prefs.defaultPay = last4 }
            }
        }
        InfoCard(
            "Telefon tepasidan pastga tortganda chiqadigan tezkor sozlamalarga \"Kotib\" plitkasini qo'shing — " +
                "bosilganda harajat yoki vazifa oynasi ochiladi. Bosh ekranga \"Kotib · tez kiritish\" vidjetini ham qo'yish mumkin.",
            "Plitkani qo'shish",
        ) { uz.pat.kotib.quick.KotibTileService.requestAdd(ctx) }

        // ---------------- Bank ilovalari ----------------
        SectionTitle("Bank ilovasi bildirishnomalari")
        Text(
            "Bank ilovasi (Uzum, Kapitalbank, TBC, Click, Payme…) to'lov haqida bildirishnoma yuborganda Kotib uni o'qib, harajatni yozadi. " +
                "Faqat siz tanlagan ilovalar o'qiladi.",
            modifier = Modifier.padding(horizontal = 16.dp),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PermRow("🔔 Bildirishnomalarni o'qish", "Ro'yxatdan \"Kotib: bank to'lovlari\" ni yoqing", Perms.notifListener(ctx), t) {
            Perms.open(ctx, Perms.notifListenerIntent())
        }
        var bankApps by remember { mutableStateOf(prefs.bankApps) }
        var pickBank by remember { mutableStateOf(false) }
        bankApps.forEach { pkg ->
            val label = remember(pkg) {
                try {
                    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🏦", fontSize = 20.sp)
                Spacer(Modifier.width(12.dp))
                Text(label, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    bankApps = bankApps - pkg
                    prefs.bankApps = bankApps
                }) { Text("✕", color = ExpenseRed) }
            }
        }
        TextButton(onClick = { pickBank = true }, modifier = Modifier.padding(start = 8.dp)) { Text("+ Bank ilovasini qo'shish") }
        if (pickBank) {
            AppPickerDialog(
                onDismiss = { pickBank = false },
                onPick = { a ->
                    pickBank = false
                    bankApps = bankApps + a.pkg
                    prefs.bankApps = bankApps
                },
                title = "Bank ilovasini tanlang",
            )
        }
        val log = remember(t) { prefs.notifLog }

        // ---------------- SMS tekshirgich ----------------
        SectionTitle("SMS / bildirishnoma tekshirish")
        var sample by remember { mutableStateOf("") }
        if (log.isNotEmpty()) {
            Text(
                "Bank ilovalaridan kelgan oxirgi bildirishnomalar (bosing — tekshirgichga tushadi):",
                modifier = Modifier.padding(horizontal = 16.dp),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        log.forEach { line ->
            val parts = line.split('|', limit = 4)
            if (parts.size == 4) {
                ListRow(
                    title = parts[3].replace('\n', ' '),
                    sub = uz.pat.kotib.util.T.time(parts[0].toLongOrNull() ?: 0L) + " · " + parts[1],
                    leading = if (parts[2] == "1") "✅" else "❌",
                    onClick = { sample = parts[3] },
                )
            }
        }
        OutlinedTextField(
            value = sample,
            onValueChange = { sample = it },
            label = { Text("SMS yoki bildirishnoma matnini shu yerga qo'ying") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            minLines = 3,
        )
        if (sample.isNotBlank()) {
            val p = SmsParser.parse(sample)
            Card(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(12.dp)) {
                    if (p == null) {
                        Text("❌ Bu SMS harajat sifatida tanilmadi.", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Shu matnni dasturchiga (Claude'ga) yuboring — formatni qo'shib beradi.",
                            fontSize = 13.sp,
                        )
                    } else {
                        Text("✅ Tanildi", fontWeight = FontWeight.SemiBold)
                        Text("Turi: " + (if (p.isIncome) "Kirim" else "Chiqim"))
                        Text("Summa: " + p.amount.som())
                        Text("Joy: " + p.merchant)
                        Text("Karta: " + (p.card?.let { "*$it (${prefs.cardLabel(it)})" } ?: "aniqlanmadi"))
                    }
                }
            }
        }

        // ---------------- Qo'shimcha ish ----------------
        SectionTitle("Qo'shimcha ish")
        var rate by remember { mutableStateOf(prefs.hourlyRate.takeIf { it > 0 }?.toString() ?: "") }
        OutlinedTextField(
            value = rate,
            onValueChange = { v ->
                rate = v.filter { it.isDigit() }.take(9)
                prefs.hourlyRate = rate.toLongOrNull() ?: 0L
            },
            label = { Text("Soatlik stavka, so'm (ixtiyoriy)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        var wStart by remember { mutableStateOf(prefs.workStart) }
        var wEnd by remember { mutableStateOf(prefs.workEnd) }
        Text(
            "To'liq ish kuni (Полный день)",
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill(uz.pat.kotib.trips.WorkReport.short(wStart), true) {
                val p = wStart.split(":")
                android.app.TimePickerDialog(ctx, { _, h, m -> wStart = uz.pat.kotib.util.T.hm(h, m); prefs.workStart = wStart }, p[0].toIntOrNull() ?: 9, p.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
            }
            Text("до")
            Pill(uz.pat.kotib.trips.WorkReport.short(wEnd), true) {
                val p = wEnd.split(":")
                android.app.TimePickerDialog(ctx, { _, h, m -> wEnd = uz.pat.kotib.util.T.hm(h, m); prefs.workEnd = wEnd }, p[0].toIntOrNull() ?: 18, p.getOrNull(1)?.toIntOrNull() ?: 0, true).show()
            }
        }
        var mult by remember { mutableStateOf(prefs.overtimeMultiplier) }
        Text(
            "Qo'shimcha ish haqi koeffitsienti",
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1f, 1.5f, 2f, 3f).forEach { m ->
                Pill(fmtMult(m), mult == m) {
                    mult = m
                    prefs.overtimeMultiplier = m
                }
            }
        }
        var empName by remember { mutableStateOf(prefs.employeeName) }
        OutlinedTextField(
            value = empName,
            onValueChange = { empName = it; prefs.employeeName = it },
            label = { Text("Ism familiyangiz (salomlashish va hisobot uchun)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        var tripsExp by remember { mutableStateOf(prefs.tripsToExpenses) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Taksi (ish yo'li) harajatlarini umumiy harajatlarga ham yozish", fontWeight = FontWeight.Medium)
                Text("Yo'l haqqi kategoriyasiga, naqd", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(checked = tripsExp, onCheckedChange = { tripsExp = it; prefs.tripsToExpenses = it })
        }

        // ---------------- Notion ----------------
        SectionTitle("Notion (kompyuter paneli bilan sinxron)")
        var nToken by remember { mutableStateOf(prefs.notionToken) }
        var nResult by remember { mutableStateOf(prefs.notionLastResult) }
        var syncing by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = nToken,
            onValueChange = { nToken = it.trim(); prefs.notionToken = nToken },
            label = { Text("Notion integratsiya kaliti (ntn_… yoki secret_…)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = nToken.isNotBlank() && !syncing, onClick = {
                syncing = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { uz.pat.kotib.sync.NotionSync.syncNow(ctx) }
                    uz.pat.kotib.sync.NotionSync.schedulePeriodic(ctx)
                    nResult = r
                    syncing = false
                }
            }) { Text(if (syncing) "Sinxronlanmoqda…" else "Hozir sinxronlash") }
            Spacer(Modifier.width(12.dp))
            Text(nResult, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        }
        Text(
            "Vazifalar Notion'dagi \"Kotib vazifalar\" bazasi bilan har 15 daqiqada va har o'zgarishda sinxronlanadi.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        // ---------------- Eslab qolingan do'konlar ----------------
        SectionTitle("Eslab qolingan do'konlar")
        val rules by remember { dao.rules() }.collectAsState(initial = emptyList())
        if (rules.isEmpty()) {
            Text(
                "Hozircha yo'q. Harajatga kategoriya tanlaganingizda Kotib do'konni eslab qoladi.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        rules.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.merchant, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("→ ${r.category}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { dao.deleteRule(r) } } }) {
                    Text("Unutish", color = ExpenseRed)
                }
            }
        }
        if (rules.isNotEmpty()) {
            TextButton(
                onClick = { scope.launch { withContext(Dispatchers.IO) { dao.clearRules() } } },
                modifier = Modifier.padding(start = 8.dp),
            ) { Text("Hammasini unutish", color = ExpenseRed) }
        }
        Text(
            "Noto'g'ri eslab qolgan bo'lsa — \"Unutish\" ni bosing yoki harajatning kategoriyasini o'zgartiring: Kotib yangisini eslab qoladi.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        // ---------------- Kategoriyalar ----------------
        SectionTitle("Kategoriyalar")
        val categories by remember { dao.categories() }.collectAsState(initial = emptyList())
        categories.forEach { c ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.emoji, fontSize = 20.sp)
                Spacer(Modifier.width(12.dp))
                Text(c.name, modifier = Modifier.weight(1f))
                TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { dao.deleteCategory(c) } } }) {
                    Text("✕", color = ExpenseRed)
                }
            }
        }
        var newEmoji by remember { mutableStateOf("🏷") }
        var newName by remember { mutableStateOf("") }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(newEmoji, { newEmoji = it.take(2) }, singleLine = true, modifier = Modifier.width(70.dp))
            OutlinedTextField(newName, { newName = it }, label = { Text("Yangi kategoriya") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Button(
            enabled = newName.isNotBlank(),
            onClick = {
                val c = Category(newName.trim(), newEmoji.ifBlank { "🏷" }, 50)
                newName = ""
                scope.launch { withContext(Dispatchers.IO) { dao.upsertCategory(c) } }
            },
            modifier = Modifier.padding(16.dp),
        ) { Text("Qo'shish") }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, @Suppress("UNUSED_PARAMETER") tick: Int, onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ok) {
            Text("✓ Berilgan", color = IncomeGreen, modifier = Modifier.padding(end = 12.dp))
        } else {
            TextButton(onClick = onFix) { Text("Berish") }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}

/** Kartalar ro'yxati: oxirgi 4 raqam + turi (Humo, Uzcard, Visa, Mastercard) + ixtiyoriy nom; Visa uchun dollar kursi */
@Composable
private fun CardsEditor(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var cards by remember { mutableStateOf(prefs.cardMap.toList()) }
    var digits by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("Humo") }
    var name by remember { mutableStateOf("") }
    val types = listOf("Humo", "Uzcard", "Visa", "Mastercard")

    fun save(list: List<Pair<String, String>>) {
        cards = list
        prefs.cards = list.joinToString(", ") { (d, n) -> "$d=$n" }
        uz.pat.kotib.sync.NotionSync.schedule(ctx)
    }

    if (cards.isEmpty()) {
        Text(
            "Karta qo'shilmagan — barcha kartalardan kelgan SMS'lar yoziladi.",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    cards.forEach { (d, n) ->
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("💳", fontSize = 20.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n, fontWeight = FontWeight.SemiBold)
                Text("•••• $d", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { save(cards.filter { it.first != d }) }) { Text("✕", color = ExpenseRed) }
        }
    }
    Text("Karta qo'shish", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        types.forEach { t -> Pill(t, type == t) { type = t } }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = digits,
            onValueChange = { v -> digits = v.filter { it.isDigit() }.takeLast(4) },
            label = { Text("Oxirgi 4 raqam") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.replace(",", " ").replace("=", " ").take(24) },
            label = { Text("Nomi (ixtiyoriy)") },
            singleLine = true,
            modifier = Modifier.weight(1.3f),
        )
    }
    Button(
        enabled = digits.length == 4,
        onClick = {
            val n = name.trim().ifBlank { type }.let { if (name.isNotBlank() && !it.contains(type, true)) "$type $it" else it }
            save(cards.filter { it.first != digits } + (digits to n))
            digits = ""
            name = ""
        },
        modifier = Modifier.padding(start = 16.dp, top = 6.dp),
    ) { Text("+ Qo'shish") }
    Text(
        "Ro'yxatdagi kartalardan kelgan SMS va bank bildirishnomalari yoziladi, boshqalari o'tkazib yuboriladi.",
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // ---- Visa / Mastercard: valyuta kursi ----
    val hasForeign = cards.any { (_, n) -> n.contains("visa", true) || n.contains("master", true) } || type == "Visa" || type == "Mastercard"
    if (hasForeign) {
        var rate by remember { mutableStateOf(prefs.fxManual("USD").takeIf { it > 0 } ?: prefs.fxCached("USD")) }
        var manual by remember { mutableStateOf(if (prefs.fxManual("USD") > 0) prefs.fxManual("USD").toLong().toString() else "") }
        var status by remember { mutableStateOf("") }
        Text("Visa / Mastercard: dollar kursi", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
        Text(
            "Dollar (yevro, rubl) da kelgan to'lov so'mga o'girib yoziladi, izohda asl summa qoladi. " +
                "Kurs har kuni Markaziy bankdan (cbu.uz) olinadi; o'z bankingiz kursini qo'lda ham kiritishingiz mumkin.",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = manual,
                onValueChange = { v ->
                    manual = v.filter { it.isDigit() }.take(6)
                    prefs.setFxManual("USD", manual.toDoubleOrNull()?.takeIf { it > 0 })
                },
                label = { Text("1 $ = … so'm (qo'lda)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                status = "olinmoqda…"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { uz.pat.kotib.util.Fx.fetch("USD") }
                    if (r != null) {
                        prefs.setFxCached("USD", r, java.time.LocalDate.now().toString())
                        rate = r
                        status = "✓ Markaziy bank"
                    } else {
                        status = "Internet yo'q"
                    }
                }
            }) { Text("Markaziy bank") }
        }
        Text(
            (if (manual.isNotBlank()) "Qo'lda: 1 $ = $manual so'm" else if (rate > 0) "Markaziy bank: 1 $ = ${String.format(java.util.Locale.US, "%,.2f", rate).replace(',', ' ')} so'm" else "Kurs hali olinmagan") +
                (if (status.isNotBlank()) " · $status" else ""),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
