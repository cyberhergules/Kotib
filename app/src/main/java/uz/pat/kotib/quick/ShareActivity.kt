package uz.pat.kotib.quick

import uz.pat.kotib.places.addPlace

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.R
import uz.pat.kotib.data.AppDb
import uz.pat.kotib.data.PlaceReminder
import uz.pat.kotib.places.GeoManager
import uz.pat.kotib.places.PlaceResolver
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.ui.Pill
import uz.pat.kotib.util.Perms
import java.util.Locale

/**
 * "Ulashish" menyusidagi Kotib: Yandex/Google Maps'dan joy ulashilsa — joy eslatmasi oynasi
 * (koordinata o'zi topiladi), boshqa matn ulashilsa — vazifa sifatida.
 */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            Intent.ACTION_VIEW -> intent.dataString.orEmpty()
            else -> ""
        }
        val subject = intent?.getStringExtra(Intent.EXTRA_SUBJECT)
        if (text.isBlank()) {
            finish()
            return
        }
        if (!PlaceResolver.isPlace(text)) {
            // Joy emas — vazifa sifatida
            startActivity(QuickAddActivity.intent(this, QuickAddActivity.MODE_TASK).putExtra(QuickAddActivity.EXTRA_TEXT, (subject?.let { "$it " } ?: "") + text))
            finish()
            return
        }
        val shared = PlaceResolver.parseShared(text, subject)
        setContent { KotibTheme { PlaceSheet(shared) { finish() } } }
    }

    @Composable
    private fun PlaceSheet(shared: PlaceResolver.Shared, close: () -> Unit) {
        val scope = rememberCoroutineScope()
        var title by remember { mutableStateOf(shared.name) }
        var note by remember { mutableStateOf("") }
        var radius by remember { mutableIntStateOf(150) }
        var point by remember { mutableStateOf<PlaceResolver.Point?>(null) }
        var searching by remember { mutableStateOf(true) }
        var manual by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            point = withContext(Dispatchers.IO) { PlaceResolver.resolve(applicationContext, shared) }
            searching = false
            focus.requestFocus()
        }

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
                Column(Modifier.navigationBarsPadding().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("📍 Joy eslatmasi", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(title, { title = it }, label = { Text("Joy nomi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (shared.address.isNotBlank()) {
                        Text(shared.address, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                    OutlinedTextField(
                        note,
                        { note = it },
                        label = { Text("Nimani eslatay? (masalan: sut, non olish)") },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(focus),
                    )
                    Spacer(Modifier.height(10.dp))
                    val p = point
                    when {
                        searching -> Text("Joy xaritadan qidirilmoqda…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        p != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "✓ " + String.format(Locale.US, "%.5f, %.5f", p.lat, p.lng) + " · " + p.how,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lng}?q=${p.lat},${p.lng}(${Uri.encode(title)})")))
                                } catch (_: Exception) {
                                }
                            }) { Text("Xaritada") }
                        }
                        else -> Column {
                            Text(
                                "Havoladan joyni aniqlab bo'lmadi. Joyga yetib borganingizda \"Hozir shu yerdaman\" ni bosing yoki koordinatani kiriting.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error,
                            )
                            OutlinedTextField(
                                manual,
                                { v ->
                                    manual = v
                                    GeoManager.parseCoords(v)?.let { point = PlaceResolver.Point(it.first, it.second, "qo'lda") }
                                },
                                label = { Text("41.31, 69.27") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextButton(onClick = {
                                GeoManager.currentLocation(
                                    applicationContext,
                                    onResult = { la, ln -> point = PlaceResolver.Point(la, ln, "hozirgi joyingiz") },
                                    onError = { Toast.makeText(applicationContext, it, Toast.LENGTH_SHORT).show() },
                                )
                            }) { Text("📍 Hozir shu yerdaman") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(100, 150, 300, 500).forEach { r -> Pill("$r m", radius == r) { radius = r } }
                    }
                    if (!Perms.bgLocation(applicationContext)) {
                        Text(
                            "Eslatma ishlashi uchun Kotib → Yana → Joy eslatmalari'da joylashuvga \"Har doim\" ruxsat bering.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        enabled = title.isNotBlank() && point != null,
                        onClick = {
                            val pt = point ?: return@Button
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    AppDb.get(applicationContext).dao().upsertPlace(
                                        PlaceReminder(title = title.trim(), note = note.trim(), lat = pt.lat, lng = pt.lng, radius = radius.toFloat()),
                                    )
                                    GeoManager.registerAll(applicationContext)
                                }
                                Toast.makeText(applicationContext, "✓ Joy eslatmasi: ${title.trim()}", Toast.LENGTH_SHORT).show()
                                close()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) { Text("Saqlash", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                    // Eslatmasiz — faqat manzillarim ro'yxatiga (obyekt)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("SITE" to "🏗 Obyekt", "WORK" to "🏢 Ish", "HOME" to "🏠 Uy").forEach { (k, l) ->
                            androidx.compose.material3.OutlinedButton(
                                enabled = title.isNotBlank() && point != null,
                                onClick = {
                                    val pt = point ?: return@OutlinedButton
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            AppDb.get(applicationContext).dao().addPlace(
                                                uz.pat.kotib.data.SavedPlace(name = title.trim(), kind = k, lat = pt.lat, lng = pt.lng),
                                            )
                                        }
                                        Toast.makeText(applicationContext, "✓ ${title.trim()}", Toast.LENGTH_SHORT).show()
                                        close()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text(l, fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
    }
}
