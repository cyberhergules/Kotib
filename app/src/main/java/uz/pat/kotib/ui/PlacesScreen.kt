package uz.pat.kotib.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.PlaceReminder
import uz.pat.kotib.places.GeoManager
import uz.pat.kotib.util.Perms
import java.util.Locale

@Composable
fun PlacesScreen(nav: (String) -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val places by remember { dao.places() }.collectAsState(initial = emptyList())
    var showAdd by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val fine = remember(tick) { Perms.fineLocation(ctx) }
    val bg = remember(tick) { Perms.bgLocation(ctx) }

    fun reRegister() = scope.launch { withContext(Dispatchers.IO) { GeoManager.registerAll(ctx) } }

    val fineLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        tick++
        reRegister()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { ScreenTitle("Joy eslatmalari", "Biror joyga borganingizda eslatadi") }
            if (!fine) {
                item {
                    InfoCard("Joylashuv ruxsati kerak.", "Ruxsat berish", warn = true) {
                        fineLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                }
            } else if (!bg) {
                item {
                    InfoCard(
                        "Eslatma ilova yopiq bo'lganda ham ishlashi uchun joylashuvga \"Har doim ruxsat\" (Allow all the time) bering.",
                        "Ochish",
                        warn = true,
                    ) { bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
                }
            }
            if (places.isEmpty()) {
                item {
                    Text(
                        "Misol: \"Korzinka — sut, non olish\" yoki \"Ofis — hujjatlarni olish\". " +
                            "Joyga yetib borganingizda telefoningiz eslatadi.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(places, key = { it.id }) { p ->
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        ListRow(
                            title = p.title,
                            sub = (p.note.ifBlank { "" } + "  · ${p.radius.toInt()} m").trim(' ', '·'),
                            leading = "📍",
                        )
                    }
                    Switch(checked = p.active, onCheckedChange = { on ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                dao.upsertPlace(p.copy(active = on))
                                GeoManager.registerAll(ctx)
                            }
                        }
                    })
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                dao.deletePlace(p)
                                GeoManager.registerAll(ctx)
                            }
                        }
                    }) { Text("✕") }
                }
            }
            item {
                Text(
                    "💡 Infinix telefonlarda eslatma kechikmasligi uchun Sozlamalarda batareya cheklovini o'chiring.",
                    modifier = Modifier.padding(16.dp),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                TextButton(onClick = { nav(MainActivity.SCREEN_SETTINGS) }, modifier = Modifier.padding(start = 8.dp)) {
                    Text("Sozlamalarga o'tish")
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
        ExtendedFloatingActionButton(
            onClick = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Text("+ Eslatma") }
    }

    if (showAdd) {
        AddPlaceDialog(
            onDismiss = { showAdd = false },
            onSave = { p ->
                showAdd = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        dao.upsertPlace(p)
                        GeoManager.registerAll(ctx)
                    }
                    if (!Perms.bgLocation(ctx)) {
                        Toast.makeText(ctx, "Saqlandi. Ishlashi uchun \"Har doim\" joylashuv ruxsatini bering.", Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}

@Composable
private fun AddPlaceDialog(onDismiss: () -> Unit, onSave: (PlaceReminder) -> Unit) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var coordsText by remember { mutableStateOf("") }
    var radius by remember { mutableIntStateOf(150) }
    var status by remember { mutableStateOf<String?>(null) }
    var resolved by remember { mutableStateOf<uz.pat.kotib.places.PlaceResolver.Point?>(null) }
    var searching by remember { mutableStateOf(false) }
    // Yandex / Google havolasi yoki ulashilgan matn — koordinata o'zi qidiriladi
    androidx.compose.runtime.LaunchedEffect(coordsText) {
        resolved = null
        if (coordsText.contains("http") || coordsText.contains("geo:")) {
            kotlinx.coroutines.delay(500)
            searching = true
            val shared = uz.pat.kotib.places.PlaceResolver.parseShared(coordsText)
            resolved = withContext(Dispatchers.IO) { uz.pat.kotib.places.PlaceResolver.resolve(ctx.applicationContext, shared) }
            searching = false
            if (title.isBlank() && shared.name.isNotBlank()) title = shared.name
        }
    }
    val coords = (if (coordsText.contains("http")) null else GeoManager.parseCoords(coordsText)) ?: resolved?.let { it.lat to it.lng }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yangi joy eslatmasi") },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("Joy nomi (masalan: Korzinka)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Nimani eslatay?") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    status = "Joylashuv aniqlanmoqda…"
                    GeoManager.currentLocation(
                        ctx,
                        onResult = { lat, lng ->
                            coordsText = String.format(Locale.US, "%.6f, %.6f", lat, lng)
                            status = "✓ Hozirgi joyingiz olindi"
                        },
                        onError = { status = it },
                    )
                }, modifier = Modifier.fillMaxWidth()) { Text("📍 Hozir shu yerdaman") }
                OutlinedTextField(
                    coordsText,
                    { coordsText = it },
                    label = { Text("yoki Yandex / Google Maps havolasi, koordinata") },
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (searching) Text("Joy xaritadan qidirilmoqda…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                resolved?.let {
                    Text(
                        "✓ " + String.format(Locale.US, "%.5f, %.5f", it.lat, it.lng) + " · " + it.how,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (coordsText.isNotBlank() && coords == null && !searching) {
                    Text(
                        "Joy topilmadi. Maslahat: Yandex/Google Maps'da joyni oching → \"Ulashish\" → Kotib. Yoki joyga borganingizda \"Hozir shu yerdaman\" ni bosing.",
                        fontSize = 12.sp,
                        color = ExpenseRed,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Radius", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    listOf(100, 150, 300, 500).forEach { r -> Pill("$r m", radius == r) { radius = r } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && coords != null, onClick = {
                val c = coords ?: return@TextButton
                onSave(PlaceReminder(title = title.trim(), note = note.trim(), lat = c.first, lng = c.second, radius = radius.toFloat()))
            }) { Text("Saqlash") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Bekor") } },
    )
}
