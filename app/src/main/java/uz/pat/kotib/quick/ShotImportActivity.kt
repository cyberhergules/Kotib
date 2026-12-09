package uz.pat.kotib.quick

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uz.pat.kotib.sms.ShotImport
import uz.pat.kotib.ui.IncomeGreen
import uz.pat.kotib.ui.KotibTheme
import uz.pat.kotib.ui.Pill
import uz.pat.kotib.util.Prefs
import uz.pat.kotib.util.T
import uz.pat.kotib.util.grouped

/**
 * Bank ilovasining "Tarix" skrinshotidan harajatlarni olish.
 * Rasm "Ulashish → Kotib: bank tarixi" orqali yoki Pul bo'limidagi tugmadan tanlanadi.
 */
class ShotImportActivity : ComponentActivity() {

    private var loading by mutableStateOf(true)
    private var error by mutableStateOf<String?>(null)
    private val rows = mutableStateListOf<ShotImport.Row>()
    private val checked = mutableStateListOf<Boolean>()

    private val picker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNullOrEmpty()) finish() else load(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = sharedUris()
        setContent { KotibTheme { Screen() } }
        if (savedInstanceState == null) {
            if (uris.isEmpty()) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else load(uris)
        }
    }

    @Suppress("DEPRECATION")
    private fun sharedUris(): List<Uri> = when (intent?.action) {
        Intent.ACTION_SEND -> listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM),
        )
        Intent.ACTION_SEND_MULTIPLE ->
            (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM))
                ?: emptyList()
        else -> emptyList()
    }

    private fun load(uris: List<Uri>) {
        loading = true
        lifecycleScope.launch {
            val r = try {
                withContext(Dispatchers.IO) { ShotImport.read(applicationContext, uris) }
            } catch (e: Exception) {
                error = "Rasmni o'qib bo'lmadi: ${e.message}"
                emptyList()
            }
            rows.clear()
            rows.addAll(r)
            checked.clear()
            checked.addAll(r.map { !it.duplicate })
            if (r.isEmpty() && error == null) {
                error = "Rasmdan yozuv topilmadi. Bank ilovasidagi \"Tarix\" (operatsiyalar ro'yxati) skrinshotini yuboring — " +
                    "har qatorda summa (-20 000 UZS) va vaqt (17:41) ko'rinib tursin."
            }
            loading = false
        }
    }

    @Composable
    private fun Screen() {
        val prefs = remember { Prefs(applicationContext) }
        val cards = remember { prefs.cardMap.toList() }
        var card by remember { mutableStateOf(if (cards.size == 1) cards[0].first else null) }
        val scope = rememberCoroutineScope()
        var saving by remember { mutableStateOf(false) }

        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { finish() }) { Text("← Orqaga") }
                }
                Text("Bank tarixidan import", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("Skrinshot o'qilmoqda…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    error != null && rows.isEmpty() -> Column(Modifier.padding(20.dp)) {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = { error = null; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Boshqa rasm tanlash") }
                    }
                    else -> {
                        val dups = rows.count { it.duplicate }
                        Text(
                            "${rows.size} ta yozuv topildi" + (if (dups > 0) " · $dups tasi Kotib'da allaqachon bor (belgilanmagan)" else "") +
                                ". Keraksizini olib tashlang.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                        Text("Qaysi karta?", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            cards.forEach { (d, n) -> Pill("💳 $n · $d", card == d) { card = d } }
                            Pill("Ko'rsatilmagan", card == null) { card = null }
                        }
                        LazyColumn(Modifier.weight(1f)) {
                            itemsIndexed(rows) { i, r ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { checked[i] = !checked[i] }.padding(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = checked.getOrElse(i) { false }, onCheckedChange = { checked[i] = it })
                                    Column(Modifier.weight(1f)) {
                                        Text(r.merchant, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOfNotNull(
                                                T.dayTitle(T.toDate(r.ts)) + " " + T.time(r.ts),
                                                r.category ?: r.kind.ifBlank { null },
                                                if (r.duplicate) "allaqachon bor" else null,
                                            ).joinToString(" · "),
                                            fontSize = 12.sp,
                                            color = if (r.duplicate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        (if (r.isIncome) "+" else "−") + r.amount.grouped(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (r.isIncome) IncomeGreen else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                HorizontalDivider(Modifier.padding(start = 56.dp, end = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                        val n = checked.count { it }
                        Button(
                            enabled = n > 0 && !saving,
                            onClick = {
                                saving = true
                                scope.launch {
                                    val chosen = rows.filterIndexed { i, _ -> checked.getOrElse(i) { false } }
                                    val added = withContext(Dispatchers.IO) { ShotImport.save(applicationContext, chosen, card) }
                                    Toast.makeText(applicationContext, "✓ $added ta yozuv qo'shildi", Toast.LENGTH_SHORT).show()
                                    finish()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) { Text(if (n > 0) "$n ta yozuvni qo'shish" else "Hech narsa tanlanmagan", fontSize = 16.sp) }
                    }
                }
            }
        }
    }
}
