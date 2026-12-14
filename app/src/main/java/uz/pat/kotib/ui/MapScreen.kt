package uz.pat.kotib.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.PlaceReminder
import uz.pat.kotib.data.SavedPlace
import uz.pat.kotib.data.Visit
import uz.pat.kotib.places.LocationLog
import uz.pat.kotib.places.PlaceImport
import uz.pat.kotib.places.addPlace
import uz.pat.kotib.util.Perms
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import java.io.File
import java.time.LocalDate
import java.util.Locale

/** Xaritada tanlangan narsa */
private sealed interface Sel {
    val lat: Double
    val lng: Double
    val name: String

    data class Saved(val p: SavedPlace) : Sel {
        override val lat get() = p.lat
        override val lng get() = p.lng
        override val name get() = p.name
    }

    data class Rem(val r: PlaceReminder) : Sel {
        override val lat get() = r.lat
        override val lng get() = r.lng
        override val name get() = r.title
    }

    data class Stop(val v: Visit) : Sel {
        override val lat get() = v.lat
        override val lng get() = v.lng
        override val name get() = v.label
    }

    data class Temp(override val lat: Double, override val lng: Double, override val name: String) : Sel
}

private data class Hit(val name: String, val lat: Double, val lng: Double, val saved: SavedPlace? = null)

private val KIND_COLOR = mapOf(
    "HOME" to 0xFF2F5FD0.toInt(),
    "WORK" to 0xFF7A4CD9.toInt(),
    "SITE" to 0xFFE0702A.toInt(),
    "OTHER" to 0xFF0E8F80.toInt(),
)

/** Manzillar xaritasi: uy, ish, obyektlar, joy eslatmalari va yurgan yo'lim */
@Composable
fun MapScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    val dao = remember { AppDb.get(ctx).dao() }
    val places by remember { dao.savedPlaces() }.collectAsState(initial = emptyList())
    val reminders by remember { dao.places() }.collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf("ALL") }
    var track by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    val from = day.atStartOfDay(T.zone).toInstant().toEpochMilli()
    val to = day.plusDays(1).atStartOfDay(T.zone).toInstant().toEpochMilli()
    val visits by remember(day) { dao.visitsBetween(from, to) }.collectAsState(initial = emptyList())
    var selected by remember { mutableStateOf<Sel?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var menu by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Sel.Temp?>(null) }
    var editing by remember { mutableStateOf<SavedPlace?>(null) }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val map = remember { createMap(ctx) }
    val events = remember {
        MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                selected = null
                results = emptyList()
                return false
            }

            // Bosib turish — shu nuqtani manzil qilib saqlash
            override fun longPressHelper(p: GeoPoint?): Boolean {
                p ?: return false
                selected = Sel.Temp(p.latitude, p.longitude, "")
                return true
            }
        })
    }
    val myLoc = remember {
        MyLocationNewOverlay(GpsMyLocationProvider(ctx), map).apply {
            // Sariq odamcha o'rniga ko'k nuqta
            val dot = meDot(ctx)
            setPersonIcon(dot)
            setDirectionIcon(dot)
            setPersonAnchor(0.5f, 0.5f)
            setDirectionAnchor(0.5f, 0.5f)
        }
    }

    // Xarita hayot sikli
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        map.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            try {
                myLoc.disableMyLocation()
            } catch (_: Exception) {
            }
            map.onPause()
            map.onDetach()
        }
    }
    LaunchedEffect(Unit) {
        if (Perms.fineLocation(ctx)) {
            try {
                myLoc.enableMyLocation()
            } catch (_: Exception) {
            }
        }
    }
    // OpenStreetMap; tungi rejimda biroz xiralashtiriladi
    LaunchedEffect(dark) {
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.overlayManager.tilesOverlay.setColorFilter(if (dark) darkFilter() else null)
    }
    // Birinchi ochilishda: uy (yoki ish) atrofi
    var centered by remember { mutableStateOf(false) }
    LaunchedEffect(places) {
        if (!centered && places.isNotEmpty()) {
            val c = places.firstOrNull { it.kind == "HOME" } ?: places.firstOrNull { it.kind == "WORK" } ?: places.first()
            map.controller.setCenter(GeoPoint(c.lat, c.lng))
            map.controller.setZoom(13.0)
            centered = true
        }
    }

    // Belgilarni chizish
    val trackColor = MaterialTheme.colorScheme.primary
    LaunchedEffect(places, reminders, visits, filter, track, selected) {
        map.overlays.clear()
        map.overlays.add(events)
        if (track) {
            val vs = visits.sortedBy { it.start }
            if (vs.size > 1) {
                map.overlays.add(
                    Polyline(map).apply {
                        setPoints(vs.map { GeoPoint(it.lat, it.lng) })
                        outlinePaint.color = android.graphics.Color.argb(200, (trackColor.red * 255).toInt(), (trackColor.green * 255).toInt(), (trackColor.blue * 255).toInt())
                        outlinePaint.strokeWidth = 5f * ctx.resources.displayMetrics.density
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                    },
                )
            }
            vs.forEachIndexed { i, v ->
                map.overlays.add(marker(map, v.lat, v.lng, pin(ctx, "${i + 1}", 0xFF16181D.toInt(), small = true)) { selected = Sel.Stop(v) })
            }
        }
        places.filter { filter == "ALL" || it.kind == filter }.forEach { p ->
            val sel = (selected as? Sel.Saved)?.p?.id == p.id
            map.overlays.add(marker(map, p.lat, p.lng, pin(ctx, kindIcon(p.kind), KIND_COLOR[p.kind] ?: 0xFF0E8F80.toInt(), big = sel)) { selected = Sel.Saved(p) })
        }
        if (filter == "ALL" || filter == "REM") {
            reminders.forEach { r ->
                val sel = (selected as? Sel.Rem)?.r?.id == r.id
                map.overlays.add(marker(map, r.lat, r.lng, pin(ctx, "🔔", 0xFFD08A00.toInt(), big = sel)) { selected = Sel.Rem(r) })
            }
        }
        (selected as? Sel.Temp)?.let { t -> map.overlays.add(marker(map, t.lat, t.lng, pin(ctx, "📍", 0xFFD92D20.toInt(), big = true)) {}) }
        map.overlays.add(myLoc)
        map.invalidate()
    }

    // Qidirish: avval o'z manzillarim, keyin xarita (Geocoder)
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(450)
        val local = places.filter { it.name.contains(q, ignoreCase = true) }.take(6).map { Hit(it.name, it.lat, it.lng, it) }
        val geo = if (q.length >= 3) withContext(Dispatchers.IO) { geocode(ctx, q) } else emptyList()
        results = local + geo
    }

    fun focus(lat: Double, lng: Double, zoom: Double = 16.0) {
        map.controller.animateTo(GeoPoint(lat, lng), zoom, 600L)
    }

    var full by remember { mutableStateOf(false) }
    val listed = places
        .filter { filter == "ALL" || it.kind == filter }
        .sortedWith(compareByDescending<SavedPlace> { it.lastSeen }.thenBy { it.name.lowercase() })

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ---- Qidirish va menyu ----
            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.weight(1f)) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("🔎") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let { h -> focus(h.lat, h.lng) } }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        trailingIcon = if (query.isNotEmpty()) {
                            { TextButton(onClick = { query = "" }) { Text("✕") } }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Surface(
                    onClick = { menu = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { Text("⋯", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // ---- Filtrlar ----
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapChip("Hammasi", filter == "ALL") { filter = "ALL" }
                KINDS.forEach { (k, ic) ->
                    val n = places.count { it.kind == k }
                    if (n > 0) MapChip("$ic $n", filter == k) { filter = if (filter == k) "ALL" else k }
                }
                if (reminders.isNotEmpty()) MapChip("🔔 ${reminders.size}", filter == "REM") { filter = if (filter == "REM") "ALL" else "REM" }
                MapChip("🕘", track) { track = !track }
            }
            if (track) {
                Row(Modifier.padding(start = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MapChip("‹", false) { day = day.minusDays(1) }
                    Text(T.dayTitle(day) + " · ${visits.size}", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp))
                    if (day.isBefore(LocalDate.now())) MapChip("›", false) { day = day.plusDays(1) }
                }
            }

            // ---- Xarita (kichik; ⤢ bilan kattalashadi) ----
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .then(if (full) Modifier.weight(1f) else Modifier.height(230.dp))
                    .clip(RoundedCornerShape(20.dp)),
            ) {
                AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())
                Surface(
                    onClick = { full = !full },
                    shape = CircleShape,
                    shadowElevation = 3.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { Text(if (full) "⤡" else "⤢", fontSize = 20.sp) }
                }
                Surface(
                    onClick = {
                        val p = myLoc.myLocation
                        if (p != null) {
                            focus(p.latitude, p.longitude)
                        } else {
                            uz.pat.kotib.places.GeoManager.currentLocation(ctx, onResult = { la, ln -> focus(la, ln) }, onError = { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() })
                        }
                    },
                    shape = CircleShape,
                    shadowElevation = 3.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) { Text("◎", fontSize = 22.sp, color = MaterialTheme.colorScheme.primary) }
                }
                // Xarita ma'lumotlari manbasi (litsenziya talabi)
                Text(
                    "© OpenStreetMap",
                    fontSize = 9.sp,
                    color = Color(0xFF3D434D),
                    modifier = Modifier.align(Alignment.BottomStart).background(Color(0xB3FFFFFF)).padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }

            // ---- Tanlangan joy ----
            selected?.let { s ->
                val me = myLoc.myLocation
                val dist = me?.let {
                    val r = FloatArray(1)
                    Location.distanceBetween(it.latitude, it.longitude, s.lat, s.lng, r)
                    if (r[0] < 1000) "${r[0].toInt()} m" else String.format(Locale.US, "%.1f km", r[0] / 1000f)
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when (s) {
                                    is Sel.Saved -> kindIcon(s.p.kind)
                                    is Sel.Rem -> "🔔"
                                    is Sel.Stop -> "🕘"
                                    is Sel.Temp -> "📍"
                                },
                                fontSize = 22.sp,
                            )
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(
                                    s.name.ifBlank { String.format(Locale.US, "%.5f, %.5f", s.lat, s.lng) },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = listOfNotNull(
                                    (s as? Sel.Saved)?.p?.lastSeen?.takeIf { it > 0 }?.let { ago(it) },
                                    (s as? Sel.Stop)?.v?.let { T.time(it.start) + (if (it.end - it.start >= 60_000) "–" + T.time(it.end) else "") },
                                    (s as? Sel.Rem)?.r?.note?.ifBlank { null },
                                    dist,
                                ).joinToString(" · ")
                                if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            when (s) {
                                is Sel.Saved -> TextButton(onClick = { editing = s.p }) { Text("✏") }
                                is Sel.Temp, is Sel.Stop -> TextButton(onClick = { naming = Sel.Temp(s.lat, s.lng, if (s is Sel.Temp) s.name else "") }) { Text("＋", fontSize = 20.sp) }
                                else -> {}
                            }
                            TextButton(onClick = { selected = null }) { Text("✕") }
                        }
                        Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MapAction("Yandex") { openYandex(ctx, s.lat, s.lng) }
                            MapAction("Google") { openGoogle(ctx, s.lat, s.lng) }
                            MapAction("🚕 Taksi") { taxi(ctx, s.lat, s.lng) }
                            MapAction("↗") { share(ctx, s.name, s.lat, s.lng) }
                        }
                    }
                }
            }

            // ---- Ro'yxat: oxirgi bo'lgan vaqt bo'yicha ----
            if (!full) {
                LazyColumn(Modifier.weight(1f).padding(top = 6.dp)) {
                    items(listed, key = { it.id }) { p ->
                        val sel = (selected as? Sel.Saved)?.p?.id == p.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = Sel.Saved(p)
                                    focus(p.lat, p.lng)
                                }
                                .background(if (sel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(kindIcon(p.kind), fontSize = 18.sp)
                            Text(p.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                            Text(
                                if (p.lastSeen > 0) ago(p.lastSeen) else "—",
                                fontSize = 13.sp,
                                color = if (System.currentTimeMillis() - p.lastSeen < 20 * 60_000L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (System.currentTimeMillis() - p.lastSeen < 20 * 60_000L) FontWeight.SemiBold else null,
                            )
                        }
                    }
                    if (places.isEmpty()) {
                        item {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MapAction("＋ Hozirgi joy") {
                                    uz.pat.kotib.places.GeoManager.currentLocation(
                                        ctx,
                                        onResult = { la, ln ->
                                            focus(la, ln)
                                            naming = Sel.Temp(la, ln, "")
                                        },
                                        onError = { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() },
                                    )
                                }
                                MapAction("✈ Telegramdan") { menu = true }
                            }
                        }
                    }
                    item { androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp)) }
                }
            }
        }

        // ---- Qidiruv natijalari (ustida) ----
        if (results.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 64.dp),
            ) {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    results.forEachIndexed { i, h ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                focus(h.lat, h.lng)
                                selected = h.saved?.let { Sel.Saved(it) } ?: Sel.Temp(h.lat, h.lng, h.name)
                                results = emptyList()
                            }.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(h.saved?.let { kindIcon(it.kind) } ?: "🔎", fontSize = 16.sp)
                            Text(h.name, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            }
        }
    }

    // ---- Menyu ----
    if (menu) {
        var logOn by remember { mutableStateOf(prefs.placeLog) }
        var importing by remember { mutableStateOf(false) }
        val visitCount by remember { dao.visitCount() }.collectAsState(initial = 0)
        var history by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { menu = false },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Yurgan joylarim", fontWeight = FontWeight.Medium)
                            Text(
                                "$visitCount · " + String.format(Locale.US, "%.1f KB", visitCount * LocationLog.BYTES_PER_VISIT / 1024.0),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = logOn, onCheckedChange = {
                            logOn = it
                            prefs.placeLog = it
                            LocationLog.schedule(ctx)
                        })
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    MenuRow("🕘  Tarix") { history = true }
                    MenuRow("＋  Hozirgi joy") {
                        uz.pat.kotib.places.GeoManager.currentLocation(
                            ctx,
                            onResult = { la, ln ->
                                menu = false
                                focus(la, ln)
                                naming = Sel.Temp(la, ln, "")
                            },
                            onError = { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show() },
                        )
                    }
                    MenuRow(if (importing) "✈  …" else "✈  Telegramdan") {
                        if (importing) return@MenuRow
                        importing = true
                        scope.launch {
                            try {
                                val (found, added) = PlaceImport.fromTelegram(ctx)
                                Toast.makeText(ctx, if (found == 0) "Botda lokatsiya yo'q" else "✓ $added", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                Toast.makeText(ctx, e.message ?: "Xato", Toast.LENGTH_LONG).show()
                            } finally {
                                importing = false
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menu = false }) { Text("Yopish") } },
        )
        if (history) VisitHistoryDialog { history = false }
    }

    // ---- Yangi manzil ----
    naming?.let { t ->
        var name by remember(t) { mutableStateOf(t.name) }
        var kind by remember(t) { mutableStateOf("SITE") }
        AlertDialog(
            onDismissRequest = { naming = null },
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
                    val p = SavedPlace(name = name.trim(), kind = kind, lat = t.lat, lng = t.lng)
                    naming = null
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            val id = dao.addPlace(p)
                            p.copy(id = id, lastSeen = dao.lastVisitNear(p.lat, p.lng) ?: 0L)
                        }
                        selected = Sel.Saved(saved)
                    }
                }) { Text("Saqlash") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Bekor") } },
        )
    }

    // ---- Tahrirlash ----
    editing?.let { p ->
        var name by remember(p.id) { mutableStateOf(p.name) }
        var kind by remember(p.id) { mutableStateOf(p.kind) }
        AlertDialog(
            onDismissRequest = { editing = null },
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
                    val np = p.copy(name = name.trim(), kind = kind)
                    editing = null
                    selected = Sel.Saved(np)
                    scope.launch(Dispatchers.IO) { dao.updateSavedPlace(np) }
                }) { Text("Saqlash") }
            },
            dismissButton = {
                TextButton(onClick = {
                    editing = null
                    selected = null
                    scope.launch(Dispatchers.IO) { dao.deleteSavedPlace(p) }
                }) { Text("O'chirish", color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

/** Oxirgi bo'lgan vaqt: "Hozir", "14:20", "Kecha", "3 kun oldin", "12-dek" */
private fun ago(ts: Long): String {
    val now = System.currentTimeMillis()
    if (now - ts < 20 * 60_000L) return "Hozir"
    val d = T.toDate(ts)
    val today = LocalDate.now()
    val days = java.time.temporal.ChronoUnit.DAYS.between(d, today)
    return when {
        days == 0L -> T.time(ts)
        days == 1L -> "Kecha"
        days < 7 -> "$days kun oldin"
        d.year == today.year -> "${d.dayOfMonth}-${T.months[d.monthValue - 1].lowercase().take(3)}"
        else -> "${d.dayOfMonth}.${d.monthValue.toString().padStart(2, '0')}.${d.year}"
    }
}

@Composable
private fun MapChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        shadowElevation = 2.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
    }
}

@Composable
private fun MapAction(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

@Composable
private fun MenuRow(text: String, onClick: () -> Unit) {
    Text(text, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp))
}

// ---------------- Xarita yordamchilari ----------------

private fun createMap(ctx: Context): MapView {
    Configuration.getInstance().apply {
        userAgentValue = ctx.packageName
        osmdroidBasePath = File(ctx.filesDir, "osmdroid")
        osmdroidTileCache = File(ctx.cacheDir, "osmdroid")
    }
    return MapView(ctx).apply {
        setMultiTouchControls(true)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        isTilesScaledToDpi = true
        minZoomLevel = 4.0
        maxZoomLevel = 19.0
        isHorizontalMapRepetitionEnabled = false
        isVerticalMapRepetitionEnabled = false
        controller.setZoom(12.0)
        controller.setCenter(GeoPoint(41.3111, 69.2797)) // Toshkent
    }
}

/**
 * Tungi xarita: biroz xiralashtirilgan va rangi sustlashtirilgan oddiy xarita.
 * (Ranglarni teskari qilish yo'llarni fon bilan qo'shib yuboradi — ko'rinmay qoladi.)
 */
private fun darkFilter(): ColorMatrixColorFilter {
    val m = ColorMatrix().apply { setSaturation(0.75f) }
    m.postConcat(ColorMatrix().apply { setScale(0.7f, 0.7f, 0.72f, 1f) })
    return ColorMatrixColorFilter(m)
}

/** Mening joyim: oq hoshiyali ko'k nuqta */
private fun meDot(ctx: Context): Bitmap {
    val d = ctx.resources.displayMetrics.density
    val size = (22 * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = size / 2f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = 0x40000000
    c.drawCircle(r, r + d, r - d, p)
    p.color = android.graphics.Color.WHITE
    c.drawCircle(r, r, r - d, p)
    p.color = 0xFF1A73E8.toInt()
    c.drawCircle(r, r, r - 4 * d, p)
    return bmp
}

private fun marker(map: MapView, lat: Double, lng: Double, icon: BitmapDrawable, onClick: () -> Unit) =
    Marker(map).apply {
        position = GeoPoint(lat, lng)
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        this.icon = icon
        setOnMarkerClickListener { _, _ ->
            onClick()
            true
        }
    }

private val pinCache = HashMap<String, BitmapDrawable>()

/** Dumaloq belgi: rangli doira, oq hoshiya, o'rtasida belgi yoki raqam */
private fun pin(ctx: Context, label: String, color: Int, big: Boolean = false, small: Boolean = false): BitmapDrawable {
    val key = "$label|$color|$big|$small"
    pinCache[key]?.let { return it }
    val d = ctx.resources.displayMetrics.density
    val size = ((if (big) 46 else if (small) 24 else 36) * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = size / 2f
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = 0x33000000
    c.drawCircle(r, r + d, r - d, p)
    p.color = android.graphics.Color.WHITE
    c.drawCircle(r, r, r - d, p)
    p.color = color
    c.drawCircle(r, r, r - 3 * d, p)
    p.color = android.graphics.Color.WHITE
    p.textAlign = Paint.Align.CENTER
    p.textSize = size * (if (small) 0.5f else 0.46f)
    p.isFakeBoldText = small
    c.drawText(label, r, r - (p.descent() + p.ascent()) / 2, p)
    return BitmapDrawable(ctx.resources, bmp).also { pinCache[key] = it }
}

@Suppress("DEPRECATION")
private fun geocode(ctx: Context, q: String): List<Hit> = try {
    if (!Geocoder.isPresent()) {
        emptyList()
    } else {
        // O'zbekiston chegarasida qidiramiz
        Geocoder(ctx, Locale("uz")).getFromLocationName(q, 6, 37.1, 55.9, 45.6, 73.2).orEmpty().map { a ->
            val name = listOfNotNull(a.featureName, a.thoroughfare, a.subLocality ?: a.locality).distinct().joinToString(", ")
                .ifBlank { a.getAddressLine(0) ?: q }
            Hit(name, a.latitude, a.longitude)
        }
    }
} catch (_: Exception) {
    emptyList()
}

private fun start(ctx: Context, uri: String, fallback: String? = null) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        if (fallback != null) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }
}

/** Yandex Xaritalar: shu yergacha yo'l */
private fun openYandex(ctx: Context, lat: Double, lng: Double) =
    start(ctx, "yandexmaps://maps.yandex.ru/?rtext=~$lat,$lng&rtt=auto", "https://yandex.uz/maps/?rtext=~$lat%2C$lng&rtt=auto")

/** Google Maps: shu yergacha yo'l */
private fun openGoogle(ctx: Context, lat: Double, lng: Double) =
    start(ctx, "https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")

/** Yandex Go: shu manzilga taksi */
private fun taxi(ctx: Context, lat: Double, lng: Double) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("yandextaxi://route?end-lat=$lat&end-lon=$lng")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(ctx, "Yandex Go o'rnatilmagan", Toast.LENGTH_SHORT).show()
    }
}

/** Lokatsiyani Telegram va boshqalarga ulashish */
private fun share(ctx: Context, name: String, lat: Double, lng: Double) {
    val text = listOfNotNull(
        name.ifBlank { null },
        "https://yandex.uz/maps/?pt=$lng,$lat&z=17&l=map",
        "https://maps.google.com/?q=$lat,$lng",
    ).joinToString("\n")
    try {
        ctx.startActivity(
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) {
    }
}
