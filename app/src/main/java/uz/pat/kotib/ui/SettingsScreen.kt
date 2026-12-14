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
import androidx.compose.foundation.layout.heightIn
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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

    val t = tick // holatni qayta o'qish uchun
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
        BackgroundPicker()

        // ---------------- Maosh ----------------
        Collapsible("💰 Maosh kunlari" + if (prefs.salaryOn) " · ✓" else "", false) {
            SalarySection(prefs)
        }

        // ---------------- Ish haftasi ----------------
        Collapsible("Ish haftasi · " + if (prefs.sixDayWeek) "6 kun" else "5 kun", false) {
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
        }

        // ---------------- Manzillar ----------------
        Collapsible("📍 Manzillar", false) {
            PlacesSection(prefs)
        }

        // ---------------- Ruxsatlar ----------------
        val missingPerms = listOf(Perms.sms(ctx), Perms.notifications(ctx), Perms.usage(ctx), Perms.fineLocation(ctx), Perms.battery(ctx)).count { !it }
        Collapsible("Ruxsatlar" + if (missingPerms > 0) " · $missingPerms ta yo'q" else " ✓", missingPerms > 0) {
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
        TextButton(onClick = { Perms.open(ctx, Perms.appSettingsIntent(ctx)) }, modifier = Modifier.padding(start = 8.dp)) {
            Text("Infinix: Auto-start va batareya →")
        }

        }

        // ---------------- Kartalar ----------------
        Collapsible("Kartalar", true) {
        CardsEditor(prefs)
        var senders by remember { mutableStateOf(prefs.senders) }
        OutlinedTextField(
            value = senders,
            onValueChange = { senders = it; prefs.senders = it },
            label = { Text("Bank jo'natuvchilari (ixtiyoriy)") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        }

        // ---------------- Tez kiritish ----------------
        Collapsible("Tez kiritish: standart to'lov", false) {
        var defPay by remember { mutableStateOf(prefs.defaultPay) }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("💵 Naqd", defPay == "NAQD") { defPay = "NAQD"; prefs.defaultPay = "NAQD" }
            prefs.cardMap.forEach { (last4, name) ->
                Pill("💳 $name", defPay == last4) { defPay = last4; prefs.defaultPay = last4 }
            }
        }
        TextButton(onClick = { uz.pat.kotib.quick.KotibTileService.requestAdd(ctx) }, modifier = Modifier.padding(start = 8.dp)) {
            Text("+ Tezkor panelga Kotib plitkasi")
        }

        }

        // ---------------- Bank ilovalari ----------------
        Collapsible("Bank ilovalari", false) {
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

        }

        // ---------------- SMS tekshirgich ----------------
        Collapsible("SMS tekshirgich", false) {
        val log = remember(t) { prefs.notifLog }
        var sample by remember { mutableStateOf("") }
        if (log.isNotEmpty()) {
            Text(
                "Oxirgi bildirishnomalar:",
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

        }

        // ---------------- Qo'shimcha ish ----------------
        Collapsible("Qo'shimcha ish", false) {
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
            label = { Text("Ism familiya") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        var tripsExp by remember { mutableStateOf(prefs.tripsToExpenses) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Taksini harajatlarga ham yozish", fontWeight = FontWeight.Medium)
            }
            androidx.compose.material3.Switch(checked = tripsExp, onCheckedChange = { tripsExp = it; prefs.tripsToExpenses = it })
        }

        }

        // ---------------- Notion ----------------
        Collapsible("✈ Telegram" + if (prefs.tgChat != 0L) " · ✓" else "", false) {
        var tgToken by remember { mutableStateOf(prefs.tgToken) }
        var tgBot by remember { mutableStateOf(prefs.tgBot) }
        var tgChat by remember { mutableStateOf(prefs.tgChat) }
        var tgBusy by remember { mutableStateOf(false) }
        var tgMsg by remember { mutableStateOf("") }
        OutlinedTextField(
            value = tgToken,
            onValueChange = {
                tgToken = it.trim()
                prefs.tgToken = tgToken
                tgChat = 0L
                prefs.tgChat = 0L
            },
            label = { Text("Bot kaliti") },
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = tgToken.contains(":") && !tgBusy, onClick = {
                tgBusy = true
                scope.launch {
                    try {
                        val name = withContext(Dispatchers.IO) { uz.pat.kotib.util.Telegram.botName(tgToken) }
                        tgBot = name
                        prefs.tgBot = name
                        val chat = withContext(Dispatchers.IO) { uz.pat.kotib.util.Telegram.findChat(tgToken) }
                        if (chat != null) {
                            tgChat = chat
                            prefs.tgChat = chat
                            withContext(Dispatchers.IO) { uz.pat.kotib.util.Telegram.sendText(tgToken, chat, "Kotib ulandi ✓") }
                            tgMsg = ""
                        } else {
                            tgMsg = "@$name → Start, keyin yana bosing"
                        }
                    } catch (e: Exception) {
                        tgMsg = e.message ?: "Xato"
                    } finally {
                        tgBusy = false
                    }
                }
            }) { Text(if (tgBusy) "…" else if (tgChat != 0L) "Qayta ulash" else "Ulash") }
            if (tgBot.isNotBlank() && tgChat == 0L) {
                androidx.compose.material3.OutlinedButton(onClick = {
                    Perms.open(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/$tgBot")))
                }) { Text("@$tgBot") }
            }
            if (tgChat != 0L) Text("✓ @$tgBot", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        if (tgMsg.isNotBlank()) {
            Text(tgMsg, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        }
        }

        Collapsible("Notion (kompyuter bilan)", false) {
        var nToken by remember { mutableStateOf(prefs.notionToken) }
        var nResult by remember { mutableStateOf(prefs.notionLastResult) }
        var syncing by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = nToken,
            onValueChange = { nToken = it.trim(); prefs.notionToken = nToken },
            label = { Text("Notion kaliti (ntn_…)") },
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

        }

        // ---------------- Ovozli kiritish ----------------
        Collapsible("🎙 Ovozli kiritish (Gemini)" + if (prefs.geminiKey.isBlank()) " · kalit yo'q" else " · ✓", prefs.geminiKey.isBlank()) {
        var gKey by remember { mutableStateOf(prefs.geminiKey) }
        var showVoices by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = gKey,
            onValueChange = {
                gKey = it.trim()
                prefs.geminiKey = gKey
                if (gKey.length > 20) uz.pat.kotib.voice.VoiceInbox.schedule(ctx)
            },
            label = { Text("Gemini API kaliti (AIza…)") },
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Text(
            (if (prefs.geminiModel.isNotBlank() && gKey.isNotBlank()) "Ishlayapti · ${prefs.geminiModel}. " else "") +
                "Ovoz Google'ga yuboriladi.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = {
                Perms.open(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://aistudio.google.com/apikey")))
            }) { Text("Kalit olish (bepul) →") }
            TextButton(onClick = { showVoices = true }) { Text("Ovozli buyruqlar") }
        }
        if (showVoices) {
            val voices by remember { dao.voicesFlow(System.currentTimeMillis() - 3L * 86_400_000) }.collectAsState(initial = emptyList())
            VoiceInboxDialog(voices) { showVoices = false }
        }
        }

        // ---------------- Eslab qolingan do'konlar ----------------
        Collapsible("Eslab qolingan do'konlar", false) {
        val rules by remember { dao.rules() }.collectAsState(initial = emptyList())
        if (rules.isEmpty()) {
            Text(
                "Hozircha yo'q.",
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

        }

        // ---------------- Kategoriyalar ----------------
        Collapsible("Kategoriyalar", false) {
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
        }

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
            "Karta yo'q — hamma SMS yoziladi.",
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

    // ---- Visa / Mastercard: valyuta kursi ----
    val hasForeign = cards.any { (_, n) -> n.contains("visa", true) || n.contains("master", true) } || type == "Visa" || type == "Mastercard"
    if (hasForeign) {
        var rate by remember { mutableStateOf(prefs.fxManual("USD").takeIf { it > 0 } ?: prefs.fxCached("USD")) }
        var manual by remember { mutableStateOf(if (prefs.fxManual("USD") > 0) prefs.fxManual("USD").toLong().toString() else "") }
        var status by remember { mutableStateOf("") }
        Text("Visa / Mastercard: dollar kursi", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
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

/** Yig'iladigan bo'lim: sarlavhani bosganda ochiladi */
@Composable
private fun Collapsible(title: String, initiallyOpen: Boolean, content: @Composable () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(title.substringBefore(" ·")) { mutableStateOf(initiallyOpen) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(),
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(if (open) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) content()
}

/** Sahifalar foni: rasm tanlash, olib tashlash, xiralik */
@Composable
private fun BackgroundPicker() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    BgState.load(ctx)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { BgState.set(ctx, uri) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(if (BgState.path.isBlank()) "🖼 Fon rasmi" else "🖼 Fonni almashtirish", BgState.path.isNotBlank()) {
            picker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (BgState.path.isNotBlank()) Pill("Olib tashlash", false) { BgState.clear(ctx) }
    }
    if (BgState.path.isNotBlank()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Xiralik", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.Slider(
                value = BgState.dim,
                onValueChange = { BgState.setDim(ctx, it) },
                valueRange = 0.15f..0.9f,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
        }
    }
}

/** Maosh: oylik — oyning oxirgi ish kuni, avans — 15-sana (dam kuni bo'lsa oldingi ish kuni) */
@Composable
private fun SalarySection(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(prefs.salaryOn) }
    var salary by remember { mutableStateOf(prefs.salaryAmount.toString()) }
    var advance by remember { mutableStateOf(prefs.advanceAmount.toString()) }
    var advDay by remember { mutableIntStateOf(prefs.advanceDay) }
    var nextText by remember { mutableStateOf("") }
    fun refresh() = scope.launch {
        uz.pat.kotib.util.Payday.schedule(ctx)
        val cal = withContext(Dispatchers.IO) { uz.pat.kotib.util.WorkCal.load(ctx) }
        nextText = uz.pat.kotib.util.Payday.next(java.time.LocalDate.now(), cal, prefs)?.let {
            "Keyingisi: ${it.title.lowercase()} — ${uz.pat.kotib.util.T.dayTitle(it.date)}"
        } ?: ""
    }
    androidx.compose.runtime.LaunchedEffect(on, advDay) { if (on) refresh() }

    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("💰 Maosh kunlari", fontWeight = FontWeight.SemiBold)
            Text(
                if (on) nextText.ifBlank { "Oylik — oyning oxirgi ish kuni, avans — $advDay-sana" } else "Oylik va avans kunlarida eslatadi",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        androidx.compose.material3.Switch(checked = on, onCheckedChange = {
            on = it
            prefs.salaryOn = it
            refresh()
        })
    }
    if (on) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = advance,
                onValueChange = { v -> advance = v.filter { it.isDigit() }.take(10); prefs.advanceAmount = advance.toLongOrNull() ?: 0L },
                label = { Text("Avans") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = salary,
                onValueChange = { v -> salary = v.filter { it.isDigit() }.take(10); prefs.salaryAmount = salary.toLongOrNull() ?: 0L },
                label = { Text("Oylik (oy oxiri)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(10, 15, 20, 25).forEach { d ->
                Pill("Avans $d-sana", advDay == d) {
                    advDay = d
                    prefs.advanceDay = d
                }
            }
        }
    }
}

private val KINDS = listOf("HOME" to "🏠", "WORK" to "🏢", "SITE" to "🏗", "OTHER" to "📍")

private fun kindIcon(k: String) = KINDS.firstOrNull { it.first == k }?.second ?: "📍"

/** Manzillarim (uy, ish, obyektlar) va yurgan joylar tarixi */
@Composable
private fun PlacesSection(prefs: Prefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { uz.pat.kotib.data.AppDb.get(ctx).dao() }
    val places by remember { dao.savedPlaces() }.collectAsState(initial = emptyList())
    val visits by remember { dao.visitCount() }.collectAsState(initial = 0)
    var logOn by remember { mutableStateOf(prefs.placeLog) }
    var adding by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var history by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Yurgan joylarim", fontWeight = FontWeight.Medium)
            Text(
                "$visits ta · ${String.format(java.util.Locale.US, "%.1f", visits * uz.pat.kotib.places.LocationLog.BYTES_PER_VISIT / 1024.0)} KB",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { history = true }) { Text("Tarix") }
        androidx.compose.material3.Switch(checked = logOn, onCheckedChange = {
            logOn = it
            prefs.placeLog = it
            uz.pat.kotib.places.LocationLog.schedule(ctx)
        })
    }

    // Qisqacha: 🏠 1 · 🏢 1 · 🏗 34 — ro'yxat alohida oynada (obyektlar ko'p)
    var listOpen by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = places.isNotEmpty()) { listOpen = true }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (places.isEmpty()) "—" else KINDS.mapNotNull { (k, ic) -> places.count { it.kind == k }.takeIf { it > 0 }?.let { "$ic $it" } }.joinToString("   "),
            fontSize = 15.sp,
            modifier = Modifier.weight(1f),
        )
        if (places.isNotEmpty()) Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = {
            uz.pat.kotib.places.GeoManager.currentLocation(
                ctx,
                onResult = { la, ln -> adding = la to ln },
                onError = { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() },
            )
        }) { Text("+ Hozirgi joy") }
        // Telegram botiga forward qilingan lokatsiyalarni bir yo'la olish
        TextButton(enabled = !importing, onClick = {
            if (prefs.tgToken.isBlank()) {
                Toast.makeText(ctx, "Sozlamalar → Telegram", Toast.LENGTH_SHORT).show()
                return@TextButton
            }
            importing = true
            scope.launch {
                try {
                    val (locs, next) = withContext(Dispatchers.IO) { uz.pat.kotib.util.Telegram.locations(prefs.tgToken, prefs.tgOffset) }
                    val added = withContext(Dispatchers.IO) {
                        val all = dao.savedPlacesNow().toMutableList()
                        var n = 0
                        for (l in locs) {
                            if (all.any { uz.pat.kotib.places.LocationLog.distance(it.lat, it.lng, l.lat, l.lng) < 30f }) continue
                            val sp = uz.pat.kotib.data.SavedPlace(
                                name = l.name.ifBlank { "Obyekt ${all.count { it.kind == "SITE" } + 1}" },
                                kind = "SITE",
                                lat = l.lat,
                                lng = l.lng,
                            )
                            all += sp.copy(id = dao.insertSavedPlace(sp))
                            n++
                        }
                        n
                    }
                    prefs.tgOffset = next
                    Toast.makeText(ctx, if (locs.isEmpty()) "Botda lokatsiya yo'q" else "✓ $added", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Telegram: ${e.message}", Toast.LENGTH_LONG).show()
                } finally {
                    importing = false
                }
            }
        }) { Text(if (importing) "…" else "✈ Telegramdan") }
    }
    if (listOpen) PlacesListDialog(places) { listOpen = false }

    adding?.let { (la, ln) ->
        var name by remember { mutableStateOf("") }
        var kind by remember { mutableStateOf("SITE") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { adding = null },
            title = { Text("Manzil") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, placeholder = { Text("Nomi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KINDS.forEach { (k, ic) -> Pill(ic, kind == k) { kind = k } }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    scope.launch(Dispatchers.IO) { dao.insertSavedPlace(uz.pat.kotib.data.SavedPlace(name = name.trim(), kind = kind, lat = la, lng = ln)) }
                    adding = null
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { adding = null }) { Text("Bekor") } },
        )
    }

    if (history) VisitHistoryDialog { history = false }
}

/** Barcha manzillar: qidirish, nomini o'zgartirish, xaritada ochish, o'chirish */
@Composable
private fun PlacesListDialog(places: List<uz.pat.kotib.data.SavedPlace>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { uz.pat.kotib.data.AppDb.get(ctx).dao() }
    var q by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<uz.pat.kotib.data.SavedPlace?>(null) }
    val shown = places.filter { q.isBlank() || it.name.contains(q.trim(), ignoreCase = true) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("📍 ${places.size}") },
        text = {
            Column {
                if (places.size > 8) {
                    OutlinedTextField(q, { q = it }, placeholder = { Text("Qidirish") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    shown.forEach { p ->
                        Row(Modifier.fillMaxWidth().clickable { edit = p }, verticalAlignment = Alignment.CenterVertically) {
                            Text(kindIcon(p.kind), fontSize = 18.sp)
                            Text(p.name, modifier = Modifier.weight(1f).padding(start = 10.dp, top = 12.dp, bottom = 12.dp))
                            TextButton(onClick = {
                                try {
                                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:${p.lat},${p.lng}?q=${p.lat},${p.lng}(${android.net.Uri.encode(p.name)})")))
                                } catch (_: Exception) {
                                }
                            }) { Text("🗺") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Yopish") } },
    )
    edit?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        var kind by remember(p.id) { mutableStateOf(p.kind) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { edit = null },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        KINDS.forEach { (k, ic) -> Pill(ic, kind == k) { kind = k } }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    scope.launch(Dispatchers.IO) { dao.updateSavedPlace(p.copy(name = name.trim(), kind = kind)) }
                    edit = null
                }) { Text("Saqlash") }
            },
            dismissButton = {
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) { dao.deleteSavedPlace(p) }
                    edit = null
                }) { Text("O'chirish", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

/** Oxirgi 7 kunda qayerda bo'lganim */
@Composable
private fun VisitHistoryDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { uz.pat.kotib.data.AppDb.get(ctx).dao() }
    val since = remember { System.currentTimeMillis() - 7L * 86_400_000 }
    val list by remember { dao.visitsSince(since) }.collectAsState(initial = emptyList())
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yurgan joylarim") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text("Hozircha yo'q", color = MaterialTheme.colorScheme.onSurfaceVariant)
                var lastDay = ""
                list.forEach { v ->
                    val day = uz.pat.kotib.util.T.dayTitle(uz.pat.kotib.util.T.toDate(v.start))
                    if (day != lastDay) {
                        lastDay = day
                        Text(day, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(
                            uz.pat.kotib.util.T.time(v.start) + (if (v.end - v.start >= 60_000) "–" + uz.pat.kotib.util.T.time(v.end) else ""),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(96.dp),
                        )
                        Text(v.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Yopish") } },
    )
}
